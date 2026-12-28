package com.subsync.dao;

import com.subsync.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

public class ReminderSettingsDAO {

    public record Settings(boolean enabled, boolean reminder7Days, boolean reminder3Days,
                           boolean reminder1Day, boolean reminderDueToday,
                           boolean subscriptionReminders, boolean billReminders) {
        public static Settings defaults() {
            return new Settings(true, true, true, true, true, true, true);
        }
    }

    public Settings getOrCreate(int userId) throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            ensureTable(connection);
            String insert = "INSERT IGNORE INTO reminder_settings "
                    + "(user_id,enabled,reminder_7_days,reminder_3_days,reminder_1_day,reminder_due_today,subscription_reminders,bill_reminders) "
                    + "VALUES (?,TRUE,TRUE,TRUE,TRUE,TRUE,TRUE,TRUE)";
            try (PreparedStatement statement = connection.prepareStatement(insert)) {
                statement.setInt(1, userId);
                statement.executeUpdate();
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT enabled,reminder_7_days,reminder_3_days,reminder_1_day,reminder_due_today,"
                    + "subscription_reminders,bill_reminders FROM reminder_settings WHERE user_id=?")) {
                statement.setInt(1, userId);
                try (ResultSet result = statement.executeQuery()) {
                    if (result.next()) {
                        return new Settings(result.getBoolean("enabled"), result.getBoolean("reminder_7_days"),
                                result.getBoolean("reminder_3_days"), result.getBoolean("reminder_1_day"),
                                result.getBoolean("reminder_due_today"), result.getBoolean("subscription_reminders"),
                                result.getBoolean("bill_reminders"));
                    }
                }
            }
        }
        return Settings.defaults();
    }

    public void update(int userId, Settings settings) throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            ensureTable(connection);
            connection.setAutoCommit(false);
            try {
                String sql = "INSERT INTO reminder_settings "
                        + "(user_id,enabled,reminder_7_days,reminder_3_days,reminder_1_day,reminder_due_today,subscription_reminders,bill_reminders) "
                        + "VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE "
                        + "enabled=VALUES(enabled),reminder_7_days=VALUES(reminder_7_days),"
                        + "reminder_3_days=VALUES(reminder_3_days),reminder_1_day=VALUES(reminder_1_day),"
                        + "reminder_due_today=VALUES(reminder_due_today),"
                        + "subscription_reminders=VALUES(subscription_reminders),bill_reminders=VALUES(bill_reminders)";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setInt(1, userId);
                    statement.setBoolean(2, settings.enabled());
                    statement.setBoolean(3, settings.reminder7Days());
                    statement.setBoolean(4, settings.reminder3Days());
                    statement.setBoolean(5, settings.reminder1Day());
                    statement.setBoolean(6, settings.reminderDueToday());
                    statement.setBoolean(7, settings.subscriptionReminders());
                    statement.setBoolean(8, settings.billReminders());
                    statement.executeUpdate();
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE users SET email_reminders_enabled=? WHERE user_id=?")) {
                    statement.setBoolean(1, settings.enabled());
                    statement.setInt(2, userId);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (Exception e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private void ensureTable(Connection connection) throws Exception {
        String sql = "CREATE TABLE IF NOT EXISTS reminder_settings ("
                + "user_id INT PRIMARY KEY,enabled BOOLEAN NOT NULL DEFAULT TRUE,"
                + "reminder_7_days BOOLEAN NOT NULL DEFAULT TRUE,reminder_3_days BOOLEAN NOT NULL DEFAULT TRUE,"
                + "reminder_1_day BOOLEAN NOT NULL DEFAULT TRUE,reminder_due_today BOOLEAN NOT NULL DEFAULT TRUE,"
                + "subscription_reminders BOOLEAN NOT NULL DEFAULT TRUE,bill_reminders BOOLEAN NOT NULL DEFAULT TRUE,"
                + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE users ADD COLUMN IF NOT EXISTS email_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE")) {
            statement.executeUpdate();
        }
    }
}
