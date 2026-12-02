package com.wholesale.oms.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;

/**
 * Application configuration loaded from classpath properties, optional properties file,
 * optional local .env file, and environment variables (highest precedence).
 */
public record AppConfig(
        String dbUrl,
        String dbUser,
        String dbPassword,
        int maxPoolSize,
        String actor,
        boolean seedOnStartup
) {

    public static AppConfig load() {
        return load(null, System::getenv);
    }

    public static AppConfig load(Path externalPropertiesPath) {
        return load(externalPropertiesPath, System::getenv);
    }

    public static AppConfig load(Path externalPropertiesPath, Function<String, String> envLookup) {
        Properties props = new Properties();
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load classpath application.properties", e);
        }

        if (externalPropertiesPath != null && Files.isRegularFile(externalPropertiesPath)) {
            try (InputStream in = Files.newInputStream(externalPropertiesPath)) {
                props.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to load configuration file: " + externalPropertiesPath, e);
            }
        }

        Map<String, String> dotEnv = loadDotEnv(Path.of(".env"));

        String dbUrl = resolve("OMS_DB_URL", "oms.db.url", props, dotEnv, envLookup,
                "jdbc:mysql://localhost:3306/wholesale_oms?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
        String dbUser = resolve("OMS_DB_USER", "oms.db.user", props, dotEnv, envLookup, "");
        String dbPassword = resolve("OMS_DB_PASSWORD", "oms.db.password", props, dotEnv, envLookup, "");
        String poolRaw = resolve("OMS_DB_POOL_SIZE", "oms.db.pool.size", props, dotEnv, envLookup, "10");
        String actor = resolve("OMS_ACTOR", "oms.actor", props, dotEnv, envLookup, "staff-operator");
        String seedRaw = resolve("OMS_SEED_ON_STARTUP", "oms.seed.on.startup", props, dotEnv, envLookup, "false");

        int poolSize;
        try {
            poolSize = Integer.parseInt(poolRaw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid OMS_DB_POOL_SIZE: " + poolRaw);
        }
        if (poolSize < 1 || poolSize > 100) {
            throw new IllegalArgumentException("OMS_DB_POOL_SIZE must be between 1 and 100");
        }

        if (dbUrl.isBlank()) {
            throw new IllegalStateException("OMS_DB_URL must not be blank");
        }
        if (dbUser.isBlank()) {
            throw new IllegalStateException("OMS_DB_USER environment variable is required");
        }

        return new AppConfig(
                dbUrl.trim(),
                dbUser.trim(),
                dbPassword,
                poolSize,
                actor.isBlank() ? "staff-operator" : actor.trim(),
                Boolean.parseBoolean(seedRaw.trim())
        );
    }

    private static String resolve(
            String envKey,
            String propKey,
            Properties props,
            Map<String, String> dotEnv,
            Function<String, String> envLookup,
            String defaultVal
    ) {
        String envVal = envLookup.apply(envKey);
        if (envVal != null && !envVal.isBlank()) {
            return envVal;
        }
        String dotEnvVal = dotEnv.get(envKey);
        if (dotEnvVal != null && !dotEnvVal.isBlank()) {
            return dotEnvVal;
        }
        String propVal = props.getProperty(propKey);
        if (propVal != null && !propVal.isBlank()) {
            return propVal;
        }
        return defaultVal;
    }

    private static Map<String, String> loadDotEnv(Path dotEnvPath) {
        Map<String, String> map = new HashMap<>();
        if (!Files.isRegularFile(dotEnvPath)) {
            return map;
        }
        try {
            for (String rawLine : Files.readAllLines(dotEnvPath, StandardCharsets.UTF_8)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if ((value.startsWith("\"") && value.endsWith("\"")) ||
                        (value.startsWith("'") && value.endsWith("'"))) {
                    if (value.length() >= 2) {
                        value = value.substring(1, value.length() - 1);
                    }
                }
                map.put(key, value);
            }
        } catch (IOException ignored) {
            // Do not fail startup if optional .env cannot be read; rely on env/properties.
        }
        return map;
    }

    @Override
    public String toString() {
        return "AppConfig[dbUrl=%s, dbUser=%s, dbPassword=***, maxPoolSize=%d, actor=%s, seedOnStartup=%s]"
                .formatted(dbUrl, dbUser, maxPoolSize, actor, seedOnStartup);
    }
}
