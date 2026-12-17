package com.subsync.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DBConnection {
    private static final String DEFAULT_URL = "jdbc:mysql://localhost:3306/subsync_db";

    public static Connection getConnection() throws ClassNotFoundException, SQLException {
        Class.forName("com.mysql.cj.jdbc.Driver");
        return DriverManager.getConnection(
                setting("subsync.db.url", "SUBSYNC_DB_URL", DEFAULT_URL),
                setting("subsync.db.user", "SUBSYNC_DB_USER", "root"),
                setting("subsync.db.password", "SUBSYNC_DB_PASSWORD", ""));
    }

    private static String setting(String property, String environment, String fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) value = System.getenv(environment);
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
