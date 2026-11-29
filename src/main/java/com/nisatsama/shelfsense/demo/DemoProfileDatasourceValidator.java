package com.nisatsama.shelfsense.demo;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * Enforces Option A physical database isolation: when the {@code demo} profile is active,
 * startup fails unless an explicit, independent PostgreSQL database (canonical host, port, and
 * database name — never merely a separate schema inside the operational database) and distinct
 * JWT secret are configured. Credentials are never logged or included in exceptions.
 */
@Configuration
@Profile("demo")
public class DemoProfileDatasourceValidator implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final String DEFAULT_OPERATIONAL_URL = "jdbc:postgresql://localhost:5432/shelfsense";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (environment == null) {
            return;
        }
        String jndiName = environment.getProperty("spring.datasource.jndi-name");
        if (StringUtils.hasText(jndiName)) {
            throw new IllegalStateException(
                    "Demo profile does not permit spring.datasource.jndi-name; explicit Option A JDBC datasource properties are required."
            );
        }

        String demoUrl = environment.getProperty("spring.datasource.url");
        String configuredDemoEnvUrl = environment.getProperty("SHELF_SENSE_DEMO_DATASOURCE_URL");
        String hikariUrl = environment.getProperty("spring.datasource.hikari.jdbc-url");
        String flywayUrl = environment.getProperty("spring.flyway.url");
        String demoUsername = environment.getProperty("spring.datasource.username");
        String demoPassword = environment.getProperty("spring.datasource.password");
        String jwtSecret = environment.getProperty("shelfsense.security.jwt.secret");

        if (!StringUtils.hasText(demoUrl) || !StringUtils.hasText(demoUsername) || !StringUtils.hasText(demoPassword)) {
            throw new IllegalStateException(
                    "Demo profile requires SHELF_SENSE_DEMO_DATASOURCE_URL, SHELF_SENSE_DEMO_DATASOURCE_USERNAME, "
                            + "and SHELF_SENSE_DEMO_DATASOURCE_PASSWORD; operational database fallback is disabled."
            );
        }

        JdbcIdentity demoIdentity = parsePostgresIdentity(demoUrl);

        if (StringUtils.hasText(configuredDemoEnvUrl)) {
            JdbcIdentity configuredDemoIdentity = parsePostgresIdentity(configuredDemoEnvUrl);
            if (!demoIdentity.equals(configuredDemoIdentity)) {
                throw new IllegalStateException(
                        "Demo profile spring.datasource.url was overridden away from SHELF_SENSE_DEMO_DATASOURCE_URL."
                );
            }
        }

        if (StringUtils.hasText(hikariUrl)) {
            JdbcIdentity hikariIdentity = parsePostgresIdentity(hikariUrl);
            if (!demoIdentity.equals(hikariIdentity)) {
                throw new IllegalStateException(
                        "Demo profile spring.datasource.hikari.jdbc-url must match spring.datasource.url database identity."
                );
            }
        }

        if (StringUtils.hasText(flywayUrl)) {
            JdbcIdentity flywayIdentity = parsePostgresIdentity(flywayUrl);
            if (!demoIdentity.equals(flywayIdentity)) {
                throw new IllegalStateException(
                        "Demo profile spring.flyway.url must match spring.datasource.url database identity."
                );
            }
        }

        List<String> operationalCandidates = new ArrayList<>();
        addIfPresent(operationalCandidates, environment.getProperty("SPRING_DATASOURCE_URL"));
        addIfPresent(operationalCandidates, environment.getProperty("spring.datasource.operational-url"));
        addIfPresent(operationalCandidates, environment.getProperty("SHELF_SENSE_OPERATIONAL_DATASOURCE_URL"));
        operationalCandidates.add(DEFAULT_OPERATIONAL_URL);

        for (String opUrl : operationalCandidates) {
            JdbcIdentity opIdentity = parsePostgresIdentity(opUrl);
            if (demoIdentity.equals(opIdentity)) {
                throw new IllegalStateException(
                        "Demo datasource target matches an operational PostgreSQL database ("
                                + opIdentity.describeWithoutCredentials()
                                + "); configure a physically separate demo database (a separate schema in the same database is not permitted)."
                );
            }
        }

        if (!StringUtils.hasText(jwtSecret)) {
            throw new IllegalStateException(
                    "Demo profile requires SHELF_SENSE_DEMO_JWT_SECRET to isolate demo JWT signatures."
            );
        }

        byte[] decodedSecret;
        try {
            decodedSecret = Base64.getDecoder().decode(jwtSecret.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Demo profile JWT secret must be valid Base64.");
        }
        if (decodedSecret.length < 32) {
            throw new IllegalStateException("Demo profile JWT secret must contain at least 256 bits.");
        }

        String operationalJwtSecret = environment.getProperty("SHELF_SENSE_JWT_SECRET");
        if (StringUtils.hasText(operationalJwtSecret) && jwtSecret.trim().equals(operationalJwtSecret.trim())) {
            throw new IllegalStateException(
                    "Demo profile requires SHELF_SENSE_DEMO_JWT_SECRET distinct from operational SHELF_SENSE_JWT_SECRET."
            );
        }
    }

    private static void addIfPresent(List<String> target, String value) {
        if (StringUtils.hasText(value)) {
            target.add(value.trim());
        }
    }

    static JdbcIdentity parsePostgresIdentity(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new IllegalStateException("Demo datasource URL must not be blank.");
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("jdbc:postgresql://")) {
            throw new IllegalStateException(
                    "Demo profile requires an explicit jdbc:postgresql:// datasource URL."
            );
        }
        String remainder = trimmed.substring("jdbc:postgresql://".length());
        int qIdx = remainder.indexOf('?');
        String authorityAndDb = qIdx >= 0 ? remainder.substring(0, qIdx) : remainder;

        int slashIdx = authorityAndDb.indexOf('/');
        if (slashIdx <= 0 || slashIdx == authorityAndDb.length() - 1) {
            throw new IllegalStateException("Demo datasource URL must include both host and database name.");
        }

        String hostsPart = authorityAndDb.substring(0, slashIdx);
        // Strip embedded credentials before comparing host identity and never include them in messages
        int atIdx = hostsPart.lastIndexOf('@');
        if (atIdx >= 0) {
            hostsPart = hostsPart.substring(atIdx + 1);
        }
        String dbName = authorityAndDb.substring(slashIdx + 1).trim();
        while (dbName.endsWith("/")) {
            dbName = dbName.substring(0, dbName.length() - 1);
        }
        if (dbName.isEmpty()) {
            throw new IllegalStateException("Demo datasource URL must specify a non-empty database name.");
        }

        List<String> normalizedHosts = Arrays.stream(hostsPart.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(DemoProfileDatasourceValidator::normalizeHostPort)
                .sorted()
                .toList();
        if (normalizedHosts.isEmpty()) {
            throw new IllegalStateException("Demo datasource URL must specify at least one valid host.");
        }

        // Deliberately omit currentSchema and connection query parameters: physical Option A isolation
        // requires a distinct database identity (hosts + port + database name), not merely a separate schema.
        return new JdbcIdentity(normalizedHosts, dbName.toLowerCase(Locale.ROOT));
    }

    private static String normalizeHostPort(String hostPort) {
        String host = hostPort;
        int port = 5432;
        if (hostPort.startsWith("[")) {
            int close = hostPort.indexOf(']');
            if (close < 0) {
                throw new IllegalStateException("Malformed IPv6 host in demo datasource URL.");
            }
            host = hostPort.substring(1, close);
            if (close + 1 < hostPort.length() && hostPort.charAt(close + 1) == ':') {
                port = parsePort(hostPort.substring(close + 2));
            }
        } else {
            int colon = hostPort.lastIndexOf(':');
            if (colon > 0) {
                host = hostPort.substring(0, colon);
                port = parsePort(hostPort.substring(colon + 1));
            }
        }
        String canonicalHost = canonicalHost(host);
        return canonicalHost + ":" + port;
    }

    private static int parsePort(String rawPort) {
        try {
            return Integer.parseInt(rawPort.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("Invalid port in demo datasource URL.");
        }
    }

    private static String canonicalHost(String host) {
        String lower = host.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("127.0.0.1") || lower.equals("::1") || lower.equals("0:0:0:0:0:0:0:1")) {
            return "localhost";
        }
        try {
            String parsed = URI.create("http://" + lower).getHost();
            if (parsed != null) {
                return parsed.toLowerCase(Locale.ROOT);
            }
        } catch (IllegalArgumentException ignored) {
        }
        return lower;
    }

    record JdbcIdentity(List<String> hosts, String database) {
        String describeWithoutCredentials() {
            return String.join(",", hosts) + "/" + database;
        }
    }
}
