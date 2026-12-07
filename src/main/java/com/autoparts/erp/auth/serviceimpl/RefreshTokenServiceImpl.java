
package com.autoparts.erp.auth.serviceimpl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.autoparts.erp.auth.model.RefreshToken;
import com.autoparts.erp.auth.repository.RefreshTokenRepository;
import com.autoparts.erp.auth.service.RefreshTokenService;
import com.autoparts.erp.security.JwtService;
import com.autoparts.erp.security.CustomUserDetailsService;

@Service
public class RefreshTokenServiceImpl implements RefreshTokenService {

	private final RefreshTokenRepository refreshTokenRepository;
	private final CustomUserDetailsService userDetailsService;
	private final JwtService jwtService;

	private final SecureRandom secureRandom = new SecureRandom();
	private final Duration refreshTokenLifetime;
	private final Duration idleTimeout;
	private final Duration absoluteSessionLifetime;

	@Autowired
	public RefreshTokenServiceImpl(RefreshTokenRepository refreshTokenRepository,
			CustomUserDetailsService userDetailsService, JwtService jwtService,
			@Value("${app.security.refresh-token.expiration-seconds}") long expirationSeconds,
			@Value("${app.security.session.idle-timeout-seconds:172800}") long idleTimeoutSeconds,
			@Value("${app.security.session.absolute-timeout-seconds:518400}") long absoluteTimeoutSeconds) {

		if (expirationSeconds <= 0 || idleTimeoutSeconds <= 0 || absoluteTimeoutSeconds <= 0
				|| idleTimeoutSeconds > absoluteTimeoutSeconds) {
			throw new IllegalArgumentException("Refresh and session timeout configuration must be positive; idle timeout cannot exceed absolute lifetime.");
		}

		this.refreshTokenRepository = refreshTokenRepository;
		this.userDetailsService = userDetailsService;
		this.jwtService = jwtService;
		this.refreshTokenLifetime = Duration.ofSeconds(expirationSeconds);
		this.idleTimeout = Duration.ofSeconds(idleTimeoutSeconds);
		this.absoluteSessionLifetime = Duration.ofSeconds(absoluteTimeoutSeconds);
	}

	/** Backward-compatible constructor for unit tests and existing direct instantiation. */
	public RefreshTokenServiceImpl(RefreshTokenRepository repository, CustomUserDetailsService userDetailsService,
			JwtService jwtService, long expirationSeconds) {
		this(repository, userDetailsService, jwtService, expirationSeconds, 172800, 518400);
	}

	/**
	 * Creates the initial refresh token after login.
	 */
	@Override
	@Transactional
	public IssuedRefreshToken createRefreshToken(Long userId) {
		return createRefreshToken(userId, null, null);
	}

	@Override
	@Transactional
	public IssuedRefreshToken createRefreshToken(Long userId, String userAgent, String ipAddress) {

		String rawToken = generateSecureToken();
		String tokenHash = hashToken(rawToken);

		UUID tokenFamily = UUID.randomUUID();

		Instant now = Instant.now();
		Instant absoluteExpiresAt = now.plus(absoluteSessionLifetime);
		Instant expiresAt = min(now.plus(refreshTokenLifetime), absoluteExpiresAt);

		refreshTokenRepository.insertSession(userId, tokenHash, tokenFamily, expiresAt, now, absoluteExpiresAt,
				sanitizeUserAgent(userAgent), sanitizeIpAddress(ipAddress));

		return new IssuedRefreshToken(rawToken, Duration.between(now, expiresAt).toSeconds(), tokenFamily,
				absoluteExpiresAt, now.plus(idleTimeout));
	}

	/**
	 * Rotates the refresh token.
	 */
	@Override
	@Transactional
	public Optional<RotatedTokens> refresh(String rawToken) {
		return refresh(rawToken, null, null);
	}

	@Override
	@Transactional
	public Optional<RotatedTokens> refresh(String rawToken, String userAgent, String ipAddress) {

		if (rawToken == null || rawToken.isBlank() || rawToken.length() > 256) {
			return Optional.empty();
		}

		String tokenHash = hashToken(rawToken);

		Optional<RefreshToken> optionalToken = refreshTokenRepository.findByTokenHashForUpdate(tokenHash);

		if (optionalToken.isEmpty()) {
			return Optional.empty();
		}

		RefreshToken existingToken = optionalToken.get();

		Instant now = Instant.now();

		// Reuse of a revoked token: revoke the entire token family.
		if (existingToken.revokedAt() != null) {

			refreshTokenRepository.revokeTokenFamily(existingToken.tokenFamily(), now);

			return Optional.empty();
		}

		// Enforce refresh expiry, fixed absolute login lifetime, and idle timeout.
		if (!existingToken.expiresAt().isAfter(now)
				|| !existingToken.absoluteExpiresAt().isAfter(now)
				|| !existingToken.lastActivityAt().plus(idleTimeout).isAfter(now)) {

			refreshTokenRepository.revokeTokenFamily(existingToken.tokenFamily(), now);

			return Optional.empty();
		}

		UserDetails userDetails;

		try {

			userDetails = userDetailsService.loadUserByUsername(existingToken.username());

		} catch (UsernameNotFoundException exception) {

			refreshTokenRepository.revokeTokenFamily(existingToken.tokenFamily(), now);

			return Optional.empty();
		}

		// Do not issue tokens for disabled or locked accounts.
		if (!userDetails.isEnabled() || !userDetails.isAccountNonLocked()) {

			refreshTokenRepository.revokeTokenFamily(existingToken.tokenFamily(), now);

			return Optional.empty();
		}

		// Generate the next refresh token.
		String newRawToken = generateSecureToken();
		String newTokenHash = hashToken(newRawToken);

		// Revoke the previous token and link its replacement.
		int updated = refreshTokenRepository.revokeAndReplace(existingToken.id(), now, newTokenHash);

		if (updated != 1) {
			return Optional.empty();
		}

		// Keep the same token family during rotation.
		Instant newExpiresAt = min(now.plus(refreshTokenLifetime), existingToken.absoluteExpiresAt());

		refreshTokenRepository.insertSession(existingToken.userId(), newTokenHash, existingToken.tokenFamily(),
				newExpiresAt, existingToken.lastActivityAt(), existingToken.absoluteExpiresAt(),
				sanitizeUserAgent(userAgent), sanitizeIpAddress(ipAddress));

		Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(userDetails, null,
				userDetails.getAuthorities());

		String newAccessToken = jwtService.generateAccessToken(authentication, existingToken.tokenFamily());
		long refreshRemaining = Math.max(0, Duration.between(now, newExpiresAt).toSeconds());

		return Optional.of(new RotatedTokens(newAccessToken, newRawToken, jwtService.getExpirationSeconds(),
				refreshRemaining, userDetails.getUsername(), existingToken.tokenFamily(),
				existingToken.absoluteExpiresAt(), existingToken.lastActivityAt().plus(idleTimeout)));
	}

	/**
	 * Logout: revoke the complete token family.
	 */
	@Override
	@Transactional
	public void revokeRefreshToken(String rawToken) {

		if (rawToken == null || rawToken.isBlank() || rawToken.length() > 256) {
			return;
		}

		String tokenHash = hashToken(rawToken);

		refreshTokenRepository.revokeTokenFamilyByTokenHash(tokenHash, Instant.now());
	}

	/**
	 * Revoke every active refresh token belonging to a user.
	 *
	 * Used when an administrator disables a user or resets their password.
	 */
	@Override
	@Transactional
	public void revokeAllForUser(Long userId) {

		if (userId == null) {
			throw new IllegalArgumentException("User ID is required.");
		}

		refreshTokenRepository.revokeAllActiveByUserId(userId);
	}

	private static Instant min(Instant first, Instant second) { return first.isBefore(second) ? first : second; }

	private String generateSecureToken() {

		byte[] randomBytes = new byte[32];

		secureRandom.nextBytes(randomBytes);

		return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
	}

	private String hashToken(String rawToken) {

		try {

			MessageDigest digest = MessageDigest.getInstance("SHA-256");

			byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));

			return java.util.HexFormat.of().formatHex(hash);

		} catch (NoSuchAlgorithmException exception) {

			throw new IllegalStateException("SHA-256 algorithm is unavailable.", exception);
		}
	}

	private String sanitizeUserAgent(String userAgent) {
		if (userAgent == null || userAgent.isBlank()) {
			return null;
		}
		String trimmed = userAgent.trim();
		return trimmed.length() > 255 ? trimmed.substring(0, 255) : trimmed;
	}

	private String sanitizeIpAddress(String ipAddress) {
		if (ipAddress == null || ipAddress.isBlank()) {
			return null;
		}
		String trimmed = ipAddress.trim();
		return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
	}
}
