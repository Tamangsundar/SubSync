package com.subsync.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class DBConnection {
    private static final String DEFAULT_URL = "jdbc:mysql://localhost:3306/subsync_db";
    private static final Properties TOMCAT_DB_CONFIG = loadTomcatDbConfig();

    public static Connection getConnection() throws ClassNotFoundException, SQLException {
        Class.forName("com.mysql.cj.jdbc.Driver");
        return DriverManager.getConnection(
                setting("subsync.db.url", "SUBSYNC_DB_URL", DEFAULT_URL),
                setting("subsync.db.user", "SUBSYNC_DB_USER", "root"),
                password());
    }

    private static String setting(String property, String environment, String fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) value = TOMCAT_DB_CONFIG.getProperty(property);
        if (value == null || value.isBlank()) value = System.getenv(environment);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String password() throws SQLException {
        String value = System.getProperty("subsync.db.password");
        if (value != null && !value.isBlank()) return value;

        String passwordFile = System.getProperty("subsync.db.password.file");
        if (passwordFile == null || passwordFile.isBlank()) {
            passwordFile = TOMCAT_DB_CONFIG.getProperty("subsync.db.password.file");
        }
        if (passwordFile == null || passwordFile.isBlank()) {
            passwordFile = System.getenv("SUBSYNC_DB_PASSWORD_FILE");
        }
        if (passwordFile != null && !passwordFile.isBlank()) {
            try {
                return Files.readString(Path.of(passwordFile.trim()), StandardCharsets.UTF_8).trim();
            } catch (IOException | RuntimeException e) {
                throw new SQLException("Unable to read the configured SubSync database password file.", e);
            }
        }

        value = System.getenv("SUBSYNC_DB_PASSWORD");
        return value == null ? "" : value.trim();
    }

    private static Properties loadTomcatDbConfig() {
        Properties properties = new Properties();
        String catalinaBase = System.getProperty("catalina.base");
        if (catalinaBase == null || catalinaBase.isBlank()) return properties;

        Path configPath = Path.of(catalinaBase, "conf", "subsync-db.properties");
        if (!Files.isRegularFile(configPath)) return properties;
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
            return properties;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
