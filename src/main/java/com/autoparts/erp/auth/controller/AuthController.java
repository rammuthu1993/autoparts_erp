
package com.autoparts.erp.auth.controller;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

import com.autoparts.erp.auth.dto.ChangePasswordRequest;
import com.autoparts.erp.auth.dto.ForgotPasswordOtpRequest;
import com.autoparts.erp.auth.dto.GenericMessageResponse;
import com.autoparts.erp.auth.dto.LoginRequest;
import com.autoparts.erp.auth.dto.LoginResponse;
import com.autoparts.erp.auth.dto.RefreshTokenRequest;
import com.autoparts.erp.auth.dto.ResetPasswordRequest;
import com.autoparts.erp.auth.dto.VerifyEmailRequest;
import com.autoparts.erp.auth.dto.VerifyOtpRequest;
import com.autoparts.erp.auth.dto.VerifyOtpResponse;
import com.autoparts.erp.auth.security.CurrentUserService;
import com.autoparts.erp.auth.service.AuthService;
import com.autoparts.erp.auth.service.PasswordRecoveryService;
import com.autoparts.erp.auth.service.RefreshTokenCookieService;
import com.autoparts.erp.auth.service.RefreshTokenService;
import com.autoparts.erp.security.ratelimit.ClientIpResolver;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;
	private final RefreshTokenService refreshTokenService;
	private final RefreshTokenCookieService refreshTokenCookieService;
	private final PasswordRecoveryService passwordRecoveryService;
	private final CurrentUserService currentUserService;
	private final ClientIpResolver clientIpResolver;

	public AuthController(AuthService authService, RefreshTokenService refreshTokenService,
			RefreshTokenCookieService refreshTokenCookieService, PasswordRecoveryService passwordRecoveryService,
			CurrentUserService currentUserService, ClientIpResolver clientIpResolver) {
		this.authService = authService;
		this.refreshTokenService = refreshTokenService;
		this.refreshTokenCookieService = refreshTokenCookieService;
		this.passwordRecoveryService = passwordRecoveryService;
		this.currentUserService = currentUserService;
		this.clientIpResolver = clientIpResolver;
	}

	@SecurityRequirements
	@PostMapping("/login")
	public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
			HttpServletRequest servletRequest) {
		LoginResponse loginResponse = authService.login(request, servletRequest.getHeader("User-Agent"),
				clientIpResolver.resolveClientIp(servletRequest));
		ResponseCookie cookie = refreshTokenCookieService.buildRefreshTokenCookie(loginResponse.refreshToken(),
				loginResponse.refreshExpiresInSeconds());
		LoginResponse body = new LoginResponse(loginResponse.accessToken(), null, loginResponse.tokenType(),
				loginResponse.expiresInSeconds(), loginResponse.refreshExpiresInSeconds(), loginResponse.username(),
				loginResponse.absoluteExpiresAt(), loginResponse.idleExpiresAt());
		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(body);
	}

	@SecurityRequirements
	@PostMapping("/refresh")
	public ResponseEntity<LoginResponse> refresh(@RequestBody(required = false) RefreshTokenRequest request,
			HttpServletRequest servletRequest) {
		String cookieToken = refreshTokenCookieService.extractRefreshToken(servletRequest).orElse(null);
		if (cookieToken != null) {
			refreshTokenCookieService.validateCookieRequestOrigin(servletRequest);
		}
		String rawRefreshToken = cookieToken != null ? cookieToken : (request != null ? request.refreshToken() : null);

		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			ResponseCookie clearedCookie = refreshTokenCookieService.clearRefreshTokenCookie();
			return ResponseEntity.status(401).header(HttpHeaders.SET_COOKIE, clearedCookie.toString()).build();
		}

		RefreshTokenService.RotatedTokens tokens = refreshTokenService.refresh(rawRefreshToken,
				servletRequest.getHeader("User-Agent"), clientIpResolver.resolveClientIp(servletRequest)).orElse(null);

		if (tokens == null) {
			ResponseCookie clearedCookie = refreshTokenCookieService.clearRefreshTokenCookie();
			return ResponseEntity.status(401).header(HttpHeaders.SET_COOKIE, clearedCookie.toString()).build();
		}

		ResponseCookie rotatedCookie = refreshTokenCookieService.buildRefreshTokenCookie(tokens.refreshToken(),
				tokens.refreshExpiresInSeconds());

		LoginResponse response = new LoginResponse(tokens.accessToken(),
				cookieToken != null ? null : tokens.refreshToken(), "Bearer", tokens.expiresInSeconds(),
				tokens.refreshExpiresInSeconds(), tokens.username(), tokens.absoluteExpiresAt(), tokens.idleExpiresAt());

		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, rotatedCookie.toString()).body(response);
	}

	/** Records genuine foreground user activity; background token refresh does not call this endpoint. */
	@PostMapping("/session/activity")
	public ResponseEntity<Void> recordSessionActivity() {
		return ResponseEntity.noContent().build();
	}

	@SecurityRequirements
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@RequestBody(required = false) RefreshTokenRequest request,
			HttpServletRequest servletRequest) {
		String cookieToken = refreshTokenCookieService.extractRefreshToken(servletRequest).orElse(null);
		if (cookieToken != null) {
			refreshTokenCookieService.validateCookieRequestOrigin(servletRequest);
		}
		String rawRefreshToken = cookieToken != null ? cookieToken : (request != null ? request.refreshToken() : null);

		if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
			refreshTokenService.revokeRefreshToken(rawRefreshToken);
		}

		ResponseCookie clearedCookie = refreshTokenCookieService.clearRefreshTokenCookie();
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearedCookie.toString()).build();
	}

	@PostMapping("/change-password")
	public ResponseEntity<GenericMessageResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
		Long currentUserId = currentUserService.getCurrentUserId();
		passwordRecoveryService.changePassword(currentUserId, request);
		return ResponseEntity.ok(new GenericMessageResponse("Password changed successfully."));
	}

	@SecurityRequirements
	@PostMapping("/forgot-password/request-otp")
	public ResponseEntity<GenericMessageResponse> requestPasswordResetOtp(
			@Valid @RequestBody ForgotPasswordOtpRequest request, HttpServletRequest servletRequest) {
		String clientIp = servletRequest.getRemoteAddr();
		passwordRecoveryService.requestPasswordResetOtp(request, clientIp);
		return ResponseEntity.ok(new GenericMessageResponse(
				"If the email is registered and verified, a password reset code has been sent."));
	}

	@SecurityRequirements
	@PostMapping("/forgot-password/verify-otp")
	public ResponseEntity<VerifyOtpResponse> verifyPasswordResetOtp(@Valid @RequestBody VerifyOtpRequest request) {
		VerifyOtpResponse response = passwordRecoveryService.verifyPasswordResetOtp(request);
		return ResponseEntity.ok(response);
	}

	@SecurityRequirements
	@PostMapping("/forgot-password/reset")
	public ResponseEntity<GenericMessageResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		passwordRecoveryService.resetPassword(request);
		return ResponseEntity.ok(new GenericMessageResponse(
				"Password has been reset successfully. Please log in with your new password."));
	}

	@PostMapping("/verify-email/request")
	public ResponseEntity<GenericMessageResponse> requestEmailVerification() {
		Long currentUserId = currentUserService.getCurrentUserId();
		passwordRecoveryService.requestEmailVerification(currentUserId);
		return ResponseEntity.ok(new GenericMessageResponse("Verification code sent to your email."));
	}

	@SecurityRequirements
	@PostMapping("/verify-email/confirm")
	public ResponseEntity<GenericMessageResponse> confirmEmailVerification(
			@Valid @RequestBody VerifyEmailRequest request) {
		passwordRecoveryService.confirmEmailVerification(request);
		return ResponseEntity.ok(new GenericMessageResponse("Email has been verified successfully."));
	}
}
