package com.subsync.servlet;

import com.subsync.util.DBConnection;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.util.Set;

@WebServlet("/AddSubscriptionServlet")
public class AddSubscriptionServlet extends HttpServlet {
    private static final Set<String> BILLING_CYCLES = Set.of("Monthly", "Quarterly", "Yearly");
    private static final Set<String> STATUSES = Set.of("Active", "Paused");
    private static final Set<Integer> ALERT_DAYS = Set.of(1, 3, 7);
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        Integer userId = (Integer) session.getAttribute("user_id");

        try {
            request.setCharacterEncoding("UTF-8");

            String title = titleParam(request.getParameter("title"));
            String category = titleParam(request.getParameter("category"));
            String amountText = request.getParameter("amount");
            String billingCycle = request.getParameter("billing_cycle");
            String dueDateText = request.getParameter("due_date");
            String alertText = request.getParameter("alert_days");
            String status = request.getParameter("status");
            String itemType = request.getParameter("item_type");
            String notes = request.getParameter("notes");

            if (title == null || title.trim().isEmpty()
                    || category == null || category.trim().isEmpty()
                    || amountText == null || amountText.trim().isEmpty()
                    || billingCycle == null || dueDateText == null || dueDateText.trim().isEmpty()) {
                response.sendRedirect("index.html?error=missing_fields");
                return;
            }

            double amount = Double.parseDouble(amountText.trim());
            Date dueDate = Date.valueOf(dueDateText.trim());
            int alertDays = alertText == null ? 3 : Integer.parseInt(alertText.trim());
            billingCycle = billingCycle.trim();
            status = status == null || status.isBlank() ? "Active" : status.trim();
            itemType = "Bill".equalsIgnoreCase(itemType == null ? "" : itemType.trim()) ? "Bill" : "Subscription";
            notes = notes == null ? "" : notes.trim();

            if (!Double.isFinite(amount) || amount <= 0 || amount > 99_999_999.99) {
                response.sendRedirect("index.html?error=invalid_amount");
                return;
            }

            if (title.length() > 100 || category.length() > 50 || notes.length() > 5000
                    || !BILLING_CYCLES.contains(billingCycle) || !STATUSES.contains(status)
                    || !ALERT_DAYS.contains(alertDays)) {
                response.sendRedirect("index.html?error=invalid_length");
                return;
            }

            String categorySql = "CREATE TABLE IF NOT EXISTS categories ("
                    + "category_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "user_id INT NOT NULL, name VARCHAR(50) NOT NULL, "
                    + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                    + "UNIQUE KEY uq_user_category (user_id, name), "
                    + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)";
            String insertCategorySql = "INSERT IGNORE INTO categories (user_id, name) VALUES (?, ?)";
            String subscriptionSql = "INSERT INTO subscriptions (user_id, title, category, amount, billing_cycle, due_date, alert_days, status, notes, item_type) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

            try (Connection conn = DBConnection.getConnection()) {
                conn.setAutoCommit(false);
                try (PreparedStatement createCategories = conn.prepareStatement(categorySql);
                     PreparedStatement categoryPs = conn.prepareStatement(insertCategorySql);
                     PreparedStatement subscriptionPs = conn.prepareStatement(subscriptionSql);
                     PreparedStatement upgradeItemType = conn.prepareStatement(
                             "ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription'")) {

                    upgradeItemType.executeUpdate();
                    createCategories.executeUpdate();

                    categoryPs.setInt(1, userId);
                    categoryPs.setString(2, category);
                    categoryPs.executeUpdate();

                    subscriptionPs.setInt(1, userId);
                    subscriptionPs.setString(2, title);
                    subscriptionPs.setString(3, category);
                    subscriptionPs.setDouble(4, amount);
                    subscriptionPs.setString(5, billingCycle);
                    subscriptionPs.setDate(6, dueDate);
                    subscriptionPs.setInt(7, alertDays);
                    subscriptionPs.setString(8, status == null ? "Active" : status);
                    subscriptionPs.setString(9, notes);
                    subscriptionPs.setString(10, itemType);
                    subscriptionPs.executeUpdate();

                    conn.commit();
                    response.sendRedirect("index.html?msg=added");
                } catch (Exception e) {
                    conn.rollback();
                    throw e;
                } finally {
                    conn.setAutoCommit(true);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("index.html?error=add_failed");
        }
    }

    private static String titleParam(String param) {
        if (param == null) return null;
        String normalized = param.trim().replaceAll("\\s+", " ");
        return normalized.isEmpty() ? null : normalized;
    }
}
