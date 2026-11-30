package com.autoparts.erp.ai.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import javax.sql.DataSource;

/**
 * Separates the application's primary datasource from the datasource used by
 * AI business tools. The AI datasource is intentionally constrained and should
 * be backed by a dedicated PostgreSQL role with SELECT-only grants.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DataSourceProperties.class)
public class AiToolJdbcConfiguration {

    private static final String POSTGRES_DRIVER = "org.postgresql.Driver";
    private static final String AI_POOL_NAME = "ai-tool-readonly-pool";

    @Bean(name = "dataSource", destroyMethod = "close")
    @Primary
    @ConfigurationProperties(prefix = "spring.datasource.hikari")
    public HikariDataSource applicationDataSource(DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
    }

    @Bean(name = "aiToolDataSource", destroyMethod = "close")
    @Profile("prod")
    public HikariDataSource productionReader(
            @Value("${app.ai.datasource.url}") String url,
            @Value("${app.ai.datasource.username}") String username,
            @Value("${app.ai.datasource.password}") String password,
            @Value("${spring.datasource.username}") String applicationUsername,
            @Value("${app.ai.datasource.pool.maximum-size:3}") int maximumPoolSize,
            @Value("${app.ai.datasource.pool.minimum-idle:0}") int minimumIdle,
            @Value("${app.ai.datasource.pool.connection-timeout-ms:5000}") long connectionTimeoutMs,
            @Value("${app.ai.datasource.pool.validation-timeout-ms:3000}") long validationTimeoutMs,
            @Value("${app.ai.datasource.pool.max-lifetime-ms:1500000}") long maxLifetimeMs) {

        requireDifferentProductionAccounts(username, applicationUsername);
        return createReader(
                url, username, password, maximumPoolSize, minimumIdle,
                connectionTimeoutMs, validationTimeoutMs, maxLifetimeMs
        );
    }

    @Bean(name = "aiToolDataSource", destroyMethod = "close")
    @Profile("!prod")
    public HikariDataSource nonProductionReader(
            @Value("${app.ai.datasource.url}") String url,
            @Value("${app.ai.datasource.username}") String username,
            @Value("${app.ai.datasource.password}") String password,
            @Value("${app.ai.datasource.pool.maximum-size:3}") int maximumPoolSize,
            @Value("${app.ai.datasource.pool.minimum-idle:0}") int minimumIdle,
            @Value("${app.ai.datasource.pool.connection-timeout-ms:5000}") long connectionTimeoutMs,
            @Value("${app.ai.datasource.pool.validation-timeout-ms:3000}") long validationTimeoutMs,
            @Value("${app.ai.datasource.pool.max-lifetime-ms:1500000}") long maxLifetimeMs) {

        return createReader(
                url, username, password, maximumPoolSize, minimumIdle,
                connectionTimeoutMs, validationTimeoutMs, maxLifetimeMs
        );
    }

    @Bean(name = "namedParameterJdbcTemplate")
    @Primary
    public NamedParameterJdbcTemplate primaryNamedParameterJdbcTemplate(
            @Qualifier("dataSource") DataSource dataSource) {
        return new NamedParameterJdbcTemplate(dataSource);
    }

    @Bean(name = "jdbcTemplate")
    @Primary
    public JdbcTemplate primaryJdbcTemplate(
            @Qualifier("dataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean(name = "aiToolJdbcTemplate")
    public JdbcTemplate aiToolJdbcTemplate(
            @Qualifier("aiToolDataSource") DataSource dataSource,
            @Value("${app.ai.datasource.query-timeout-seconds:15}") int queryTimeoutSeconds,
            @Value("${app.ai.datasource.max-rows:500}") int maxRows) {

        if (queryTimeoutSeconds < 1) {
            throw new IllegalArgumentException(
                    "app.ai.datasource.query-timeout-seconds must be at least 1"
            );
        }
        if (maxRows < 1) {
            throw new IllegalArgumentException(
                    "app.ai.datasource.max-rows must be at least 1"
            );
        }

        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.setQueryTimeout(queryTimeoutSeconds);
        jdbcTemplate.setMaxRows(maxRows);
        return jdbcTemplate;
    }

    @Bean(name = "aiToolNamedParameterJdbcTemplate")
    public NamedParameterJdbcTemplate aiToolNamedParameterJdbcTemplate(
            @Qualifier("aiToolJdbcTemplate") JdbcTemplate jdbcTemplate) {
        return new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    private static HikariDataSource createReader(
            String url,
            String username,
            String password,
            int maximumPoolSize,
            int minimumIdle,
            long connectionTimeoutMs,
            long validationTimeoutMs,
            long maxLifetimeMs) {

        requireText(url, "app.ai.datasource.url");
        requireText(username, "app.ai.datasource.username");
        requireText(password, "app.ai.datasource.password");

        if (!url.startsWith("jdbc:postgresql://")) {
            throw new IllegalStateException(
                    "The AI reader datasource must use a PostgreSQL JDBC URL."
            );
        }
        if (maximumPoolSize < 1 || minimumIdle < 0 || minimumIdle > maximumPoolSize) {
            throw new IllegalArgumentException("Invalid AI datasource pool sizing.");
        }
        if (connectionTimeoutMs < 250 || validationTimeoutMs < 250
                || validationTimeoutMs >= connectionTimeoutMs || maxLifetimeMs < 30_000) {
            throw new IllegalArgumentException("Invalid AI datasource pool timeouts.");
        }

        HikariConfig config = new HikariConfig();
        config.setPoolName(AI_POOL_NAME);
        config.setDriverClassName(POSTGRES_DRIVER);
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(maximumPoolSize);
        config.setMinimumIdle(minimumIdle);
        config.setConnectionTimeout(connectionTimeoutMs);
        config.setValidationTimeout(validationTimeoutMs);
        config.setMaxLifetime(maxLifetimeMs);

        // A JDBC read-only hint plus PostgreSQL's per-connection default.
        // Neither replaces SELECT-only database grants for the reader role.
        config.setReadOnly(true);
        config.setConnectionInitSql("SET default_transaction_read_only = on");

        return new HikariDataSource(config);
    }

    private static void requireDifferentProductionAccounts(
            String readerUsername,
            String applicationUsername) {

        requireText(applicationUsername, "spring.datasource.username");
        if (readerUsername != null
                && applicationUsername.trim().equalsIgnoreCase(readerUsername.trim())) {
            throw new IllegalStateException(
                    "Production AI tools must use a dedicated read-only database account."
            );
        }
    }

    private static void requireText(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(propertyName + " must not be blank.");
        }
    }
}
