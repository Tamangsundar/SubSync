package com.subsync.servlet;

import com.subsync.dao.ReminderHistoryDAO;
import com.subsync.util.DBConnection;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;

@WebServlet("/ReminderServlet")
public class ReminderServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        Integer userId = authenticatedUserId(request, response);
        if (userId == null) return;

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        try {
            ensureReminderSchema();

            String filter = request.getParameter("filter") == null ? "all" : request.getParameter("filter");
            int page = parsePositive(request.getParameter("page"), 1);
            int pageSize = parsePositive(request.getParameter("pageSize"), 10);

            ReminderHistoryDAO dao = new ReminderHistoryDAO();
            boolean enabled = dao.getEmailReminderEnabled(userId);
            ReminderHistoryDAO.Page result = dao.findByUser(userId, filter, page, pageSize);

            StringBuilder json = new StringBuilder();
            json.append("{\"enabled\":").append(enabled)
                .append(",\"filter\":\"").append(escape(normalizeFilter(filter))).append("\"")
                .append(",\"page\":").append(result.page())
                .append(",\"pageSize\":").append(result.pageSize())
                .append(",\"totalRecords\":").append(result.totalRecords())
                .append(",\"totalPages\":").append(result.totalPages())
                .append(",\"history\":[");

            boolean first = true;
            for (ReminderHistoryDAO.ReminderHistory item : result.records()) {
                if (!first) json.append(',');
                first = false;
                json.append('{')
                    .append("\"id\":").append(item.id())
                    .append(',').append("\"type\":\"").append(escape(item.type())).append("\"")
                    .append(',').append("\"itemType\":\"").append(escape(item.itemType())).append("\"")
                    .append(',').append("\"title\":\"").append(escape(item.title())).append("\"")
                    .append(',').append("\"amount\":").append(item.amount())
                    .append(',').append("\"dueDate\":\"").append(item.dueDate()).append("\"")
                    .append(',').append("\"status\":\"").append(escape(item.status())).append("\"")
                    .append(',').append("\"sentAt\":").append(jsonTimestamp(item.sentAt()))
                    .append(',').append("\"attemptedAt\":").append(jsonTimestamp(item.attemptedAt()))
                    .append(',').append("\"error\":\"").append(escape(item.errorDetails())).append("\"")
                    .append('}');
            }
            json.append("]}");
            response.getWriter().print(json);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not load reminder history\"}");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        Integer userId = authenticatedUserId(request, response);
        if (userId == null) return;

        boolean enabled = "true".equalsIgnoreCase(request.getParameter("enabled"));
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        try {
            ensureReminderSchema();
            new ReminderHistoryDAO().setEmailReminderEnabled(userId, enabled);
            response.getWriter().printf("{\"enabled\":%s}", enabled);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not update reminder settings\"}");
        }
    }

    private static Integer authenticatedUserId(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }
        return (Integer) session.getAttribute("user_id");
    }

    private static void ensureReminderSchema() throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "ALTER TABLE users ADD COLUMN IF NOT EXISTS email_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE")) {
                statement.executeUpdate();
            }
            String createHistory = "CREATE TABLE IF NOT EXISTS notification_history ("
                    + "notification_id BIGINT AUTO_INCREMENT PRIMARY KEY,user_id INT NOT NULL,sub_id INT NOT NULL,"
                    + "notification_type VARCHAR(30) NOT NULL,due_date DATE NOT NULL,email_address VARCHAR(100) NOT NULL,"
                    + "sent_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',sent_at TIMESTAMP NULL DEFAULT NULL,"
                    + "attempted_at TIMESTAMP NULL DEFAULT NULL,error_details TEXT NULL,item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription',"
                    + "UNIQUE KEY uq_reminder (user_id,sub_id,notification_type,due_date),"
                    + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,"
                    + "FOREIGN KEY (sub_id) REFERENCES subscriptions(sub_id) ON DELETE CASCADE)";
            try (PreparedStatement statement = connection.prepareStatement(createHistory)) {
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "ALTER TABLE notification_history ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription'")) {
                statement.executeUpdate();
            }
        }
    }

    private static String jsonTimestamp(java.sql.Timestamp timestamp) {
        return timestamp == null ? "null" : "\"" + timestamp.toInstant().toString() + "\"";
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "\\r").replace("\t", "\\t");
    }

    private int parsePositive(String value, int defaultValue) {
        if (value == null) return defaultValue;
        try {
            int intValue = Integer.parseInt(value);
            return intValue > 0 ? intValue : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private String normalizeFilter(String filter) {
        if (filter == null) return "all";
        switch (filter.trim().toLowerCase()) {
            case "subscription":
            case "bill":
            case "success":
            case "failed":
                return filter.trim().toLowerCase();
            default:
                return "all";
        }
    }
}
