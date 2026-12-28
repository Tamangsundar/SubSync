package com.subsync.dao;

import com.subsync.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class ReminderHistoryDAO {

    public record ReminderHistory(int id, String type, String itemType, String title,
                                  double amount, java.sql.Date dueDate, String status,
                                  Timestamp sentAt, Timestamp attemptedAt, String errorDetails) {
    }

    public record Page(List<ReminderHistory> records, int totalRecords, int page, int pageSize, int totalPages) {
    }

    public Page findByUser(int userId, String filter, int page, int pageSize) throws Exception {
        if (page < 1) page = 1;
        if (pageSize < 1) pageSize = 10;
        if (pageSize > 50) pageSize = 50;

        String normalizedFilter = normalizeFilter(filter);
        String conditions = "h.user_id=?";
        if ("subscription".equals(normalizedFilter)) conditions += " AND LOWER(h.item_type)='subscription'";
        else if ("bill".equals(normalizedFilter)) conditions += " AND LOWER(h.item_type)='bill'";
        else if ("success".equals(normalizedFilter)) conditions += " AND h.sent_status='SUCCESS'";
        else if ("failed".equals(normalizedFilter)) conditions += " AND h.sent_status='FAILED'";

        int totalRecords;
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM notification_history h WHERE " + conditions)) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                totalRecords = result.getInt(1);
            }
        }

        int totalPages = Math.max(1, (int) Math.ceil(totalRecords / (double) pageSize));
        if (page > totalPages) page = totalPages;

        List<ReminderHistory> records = new ArrayList<>();
        String sql = "SELECT h.notification_id,h.notification_type,h.due_date,h.sent_status,"
                + "h.sent_at,h.attempted_at,h.error_details,h.item_type,s.title,s.amount "
                + "FROM notification_history h JOIN subscriptions s ON s.sub_id=h.sub_id "
                + "WHERE " + conditions
                + " ORDER BY COALESCE(h.sent_at,h.attempted_at) DESC,h.notification_id DESC LIMIT ? OFFSET ?";

        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setInt(2, pageSize);
            statement.setInt(3, (page - 1) * pageSize);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    records.add(new ReminderHistory(
                            result.getInt("notification_id"),
                            result.getString("notification_type"),
                            result.getString("item_type"),
                            result.getString("title"),
                            result.getDouble("amount"),
                            result.getDate("due_date"),
                            result.getString("sent_status"),
                            result.getTimestamp("sent_at"),
                            result.getTimestamp("attempted_at"),
                            result.getString("error_details")
                    ));
                }
            }
        }

        return new Page(records, totalRecords, page, pageSize, totalPages);
    }

    public boolean getEmailReminderEnabled(int userId) throws Exception {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT email_reminders_enabled FROM users WHERE user_id=?")) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean("email_reminders_enabled");
            }
        }
    }

    public void setEmailReminderEnabled(int userId, boolean enabled) throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE users SET email_reminders_enabled=? WHERE user_id=?")) {
                statement.setBoolean(1, enabled);
                statement.setInt(2, userId);
                statement.executeUpdate();
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE reminder_settings SET enabled=? WHERE user_id=?")) {
                statement.setBoolean(1, enabled);
                statement.setInt(2, userId);
                statement.executeUpdate();
            }
        }
    }

    private static String normalizeFilter(String filter) {
        if (filter == null) return "all";
        return switch (filter.trim().toLowerCase()) {
            case "subscription", "bill", "success", "failed" -> filter.trim().toLowerCase();
            default -> "all";
        };
    }
}
