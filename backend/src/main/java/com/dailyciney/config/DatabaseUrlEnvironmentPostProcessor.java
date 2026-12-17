package com.dailyciney.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Lets DailyCiney run on Postgres (Neon in the cloud) from one setting: DATABASE_URL, a connection string such as
 * {@code postgresql://user:password@ep-example.ap-southeast-1.aws.neon.tech/neondb?sslmode=require}.
 *
 * <p>Without DATABASE_URL nothing changes: the PC keeps using the H2 file in backend/data. The settings made here
 * win over application.yml, including a datasource in backend/config/application.yml.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "dailycineyDatabaseUrl";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String raw = environment.getProperty("DATABASE_URL");
        if (raw == null || raw.isBlank()) return;
        Map<String, Object> props = toSpringProperties(raw.trim());
        environment.getPropertySources().addFirst(new MapPropertySource(SOURCE_NAME, props));
    }

    /** Turns a postgres:// or postgresql:// connection string into Spring datasource settings. */
    static Map<String, Object> toSpringProperties(String raw) {
        if (!raw.startsWith("postgres://") && !raw.startsWith("postgresql://")) {
            throw new IllegalArgumentException(
                    "DATABASE_URL must be a Postgres connection string starting with postgresql://");
        }
        URI uri = URI.create(raw.replaceFirst("^postgres(ql)?://", "http://"));
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("DATABASE_URL has no host name");
        }
        String database = uri.getPath() == null || uri.getPath().length() <= 1 ? "postgres" : uri.getPath().substring(1);

        String user = null;
        String password = null;
        String userInfo = uri.getRawUserInfo();
        if (userInfo != null) {
            int colon = userInfo.indexOf(':');
            user = decode(colon < 0 ? userInfo : userInfo.substring(0, colon));
            password = colon < 0 ? null : decode(userInfo.substring(colon + 1));
        }

        // Keep the connection options pgjdbc understands; libpq-only ones (channel_binding) are left out.
        StringJoiner query = new StringJoiner("&");
        boolean ssl = false;
        if (uri.getRawQuery() != null) {
            for (String pair : uri.getRawQuery().split("&")) {
                if (pair.isBlank()) continue;
                String name = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
                if (name.equals("sslmode")) {
                    query.add(pair);
                    ssl = true;
                } else if (name.equals("options") || name.equals("connect_timeout") || name.equals("application_name")) {
                    query.add(name.equals("connect_timeout") ? pair.replace("connect_timeout", "connectTimeout")
                            : name.equals("application_name") ? pair.replace("application_name", "ApplicationName") : pair);
                }
            }
        }
        if (!ssl && !isLocal(host)) query.add("sslmode=require");
        // A pooled (PgBouncer) address can't keep server-side prepared statements between transactions.
        if (host.contains("-pooler")) query.add("prepareThreshold=0");

        String jdbc = "jdbc:postgresql://" + host + (uri.getPort() > 0 ? ":" + uri.getPort() : "") + "/" + database
                + (query.length() > 0 ? "?" + query : "");

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("spring.datasource.url", jdbc);
        props.put("spring.datasource.driver-class-name", "org.postgresql.Driver");
        props.put("spring.datasource.username", user == null ? "" : user);
        props.put("spring.datasource.password", password == null ? "" : password);
        // Neon's free database sleeps after 5 idle minutes; holding no idle connections lets it, and a closed
        // connection is simply opened again when the next request needs one.
        props.put("spring.datasource.hikari.maximum-pool-size", 5);
        props.put("spring.datasource.hikari.minimum-idle", 0);
        props.put("spring.datasource.hikari.idle-timeout", 60_000);
        props.put("spring.datasource.hikari.max-lifetime", 600_000);
        props.put("spring.datasource.hikari.connection-timeout", 30_000);
        props.put("spring.jpa.properties.hibernate.jdbc.batch_size", 100);
        return props;
    }

    private static boolean isLocal(String host) {
        return host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1");
    }

    private static String decode(String s) {
        return URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
