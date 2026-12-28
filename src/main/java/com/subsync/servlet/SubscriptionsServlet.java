package com.subsync.servlet;

import com.subsync.util.BillPriorityService;
import com.subsync.util.DBConnection;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@WebServlet("/SubscriptionsServlet")
public class SubscriptionsServlet extends HttpServlet {
    private static final ZoneId NEPAL_ZONE = ZoneId.of("Asia/Kathmandu");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        Integer userId = (Integer) session.getAttribute("user_id");

        String search = normalize(request.getParameter("q"));
        String selectedCategory = normalize(request.getParameter("category"));
        LocalDate today = LocalDate.now(NEPAL_ZONE);

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        PrintWriter out = response.getWriter();
        try (Connection conn = DBConnection.getConnection()) {

            Set<String> titles = new LinkedHashSet<>();

            String categoryTableSql = "CREATE TABLE IF NOT EXISTS categories ("
                    + "category_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "user_id INT NOT NULL, name VARCHAR(50) NOT NULL, "
                    + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                    + "UNIQUE KEY uq_user_category (user_id, name), "
                    + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)";
            try (PreparedStatement ps = conn.prepareStatement(categoryTableSql)) {
                ps.executeUpdate();
            }

            String seedCategorySql = "INSERT IGNORE INTO categories (user_id, name) VALUES (?, ?)";
            String[] defaultCategories = {"Streaming", "Internet", "Electricity", "Water", "Software / Cloud", "Membership"};
            try (PreparedStatement ps = conn.prepareStatement(seedCategorySql)) {
                for (String category : defaultCategories) {
                    ps.setInt(1, userId);
                    ps.setString(2, category);
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            StringBuilder json = new StringBuilder("{\"subscriptions\":[");
            boolean first = true;
            double activeMonthlyCost = 0;
            double utilityCost = 0;
            double digitalCost = 0;
            int activeCount = 0;
            int dueCount = 0;
            double dueAmount = 0;

            BillPriorityService priorityService = new BillPriorityService();
            List<BillPriorityService.Bill> allBills = new ArrayList<>();
            Map<Integer, PrioritySubscription> subscriptionsById = new HashMap<>();

            String subscriptionsSql = "SELECT sub_id, title, category, amount, billing_cycle, due_date, alert_days, status, "
                    + "COALESCE(item_type,'Subscription') AS item_type FROM subscriptions WHERE user_id = ?";

            if (search != null) {
                subscriptionsSql += " AND title LIKE ?";
            }
            if (selectedCategory != null && !"all".equalsIgnoreCase(selectedCategory)) {
                subscriptionsSql += " AND category = ?";
            }
            subscriptionsSql += " ORDER BY sub_id ASC";

            try (PreparedStatement ps = conn.prepareStatement(subscriptionsSql)) {
                int parameterIndex = 1;
                ps.setInt(parameterIndex++, userId);
                if (search != null) {
                    ps.setString(parameterIndex++, "%" + search + "%");
                }
                if (selectedCategory != null && !"all".equalsIgnoreCase(selectedCategory)) {
                    ps.setString(parameterIndex++, selectedCategory);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int subId = rs.getInt("sub_id");
                        String title = rs.getString("title");
                        String category = rs.getString("category");
                        double amount = rs.getDouble("amount");
                        String cycle = rs.getString("billing_cycle");
                        LocalDate dueDate = rs.getDate("due_date").toLocalDate();
                        int alertDays = rs.getInt("alert_days");
                        String status = rs.getString("status");
                        String itemType = rs.getString("item_type");

                        titles.add(title);
                        PrioritySubscription prioritySubscription = new PrioritySubscription(
                                subId, title, category, amount, cycle, dueDate, alertDays, status,
                                itemType);
                        subscriptionsById.put(subId, prioritySubscription);
                        allBills.add(new BillPriorityService.Bill(
                                subId, title, category, dueDate, status, amount));

                        if ("Active".equalsIgnoreCase(status)) {
                            activeCount++;
                            double monthlyAmount = monthlyAmount(amount, cycle);
                            activeMonthlyCost += monthlyAmount;

                            if (category.equalsIgnoreCase("Internet") || category.equalsIgnoreCase("Electricity")
                                    || category.equalsIgnoreCase("Water") || category.equalsIgnoreCase("Utility")) {
                                utilityCost += monthlyAmount;
                            } else {
                                digitalCost += monthlyAmount;
                            }

                            long daysUntilDue = ChronoUnit.DAYS.between(today, dueDate);
                            if (daysUntilDue >= 0 && daysUntilDue <= 7) {
                                dueCount++;
                                dueAmount += amount;
                            }
                        }
                    }
                }
            }

            List<BillPriorityService.Bill> prioritizedBills = priorityService.prioritize(allBills);

            for (BillPriorityService.Bill bill : prioritizedBills) {
                PrioritySubscription item = subscriptionsById.get(bill.id());
                if (item != null) {
                    if (!first) json.append(',');
                    first = false;
                    json.append('{')
                        .append("\"id\":").append(item.id)
                        .append(',').append("\"title\":\"").append(escape(item.title)).append("\"")
                        .append(',').append("\"category\":\"").append(escape(item.category)).append("\"")
                        .append(',').append("\"amount\":").append(item.amount)
                        .append(',').append("\"cycle\":\"").append(escape(item.cycle)).append("\"")
                        .append(',').append("\"dueDate\":\"").append(item.dueDate).append("\"")
                        .append(',').append("\"alertDays\":").append(item.alertDays)
                        .append(',').append("\"status\":\"").append(escape(item.status)).append("\"")
                        .append(',').append("\"itemType\":\"").append(escape(item.itemType)).append("\"")
                        .append('}');
                }
            }

            json.append("],\"prioritizedBills\":[");
            boolean firstPrioritized = true;
            for (BillPriorityService.Bill bill : prioritizedBills) {
                PrioritySubscription item = subscriptionsById.get(bill.id());
                if (item == null) continue;
                BillPriorityService.DuePriority duePriority = priorityService.calculateDuePriority(bill.dueDate(), today);
                long remainingDays = priorityService.calculateRemainingDays(bill.dueDate(), today);
                if (!firstPrioritized) json.append(',');
                firstPrioritized = false;
                json.append('{')
                    .append("\"id\":").append(bill.id())
                    .append(',').append("\"name\":\"").append(escape(bill.name())).append("\"")
                    .append(',').append("\"category\":\"").append(escape(bill.category())).append("\"")
                    .append(',').append("\"dueDate\":\"").append(bill.dueDate()).append("\"")
                    .append(',').append("\"remainingDays\":").append(remainingDays)
                    .append(',').append("\"priorityLevel\":").append(duePriority.getLevel())
                    .append(',').append("\"priority\":\"").append(duePriority.getLabel()).append("\"")
                    .append(',').append("\"status\":\"").append(escape(bill.status())).append("\"")
                    .append(',').append("\"amount\":").append(bill.amount())
                    .append('}');
            }

            json.append("],\"payments\":[");
            boolean firstPayment = true;
            String paymentsSql = "SELECT p.payment_id, s.title, p.paid_amount, p.payment_date, p.method "
                    + "FROM payments p JOIN subscriptions s ON s.sub_id = p.sub_id "
                    + "WHERE p.user_id = ? ORDER BY p.payment_date DESC, p.payment_id DESC";

            try (PreparedStatement ps = conn.prepareStatement(paymentsSql)) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (!firstPayment) json.append(',');
                        firstPayment = false;
                        json.append('{')
                            .append("\"id\":").append(rs.getInt("payment_id"))
                            .append(',').append("\"title\":\"").append(escape(rs.getString("title"))).append("\"")
                            .append(',').append("\"amount\":").append(rs.getDouble("paid_amount"))
                            .append(',').append("\"date\":\"").append(rs.getDate("payment_date")).append("\"")
                            .append(',').append("\"method\":\"").append(escape(rs.getString("method"))).append("\"")
                            .append('}');
                    }
                }
            }

            json.append("],\"categories\":[");
            boolean firstCategory = true;
            String savedCategoriesSql = "SELECT name FROM categories WHERE user_id = ? ORDER BY name ASC";
            try (PreparedStatement ps = conn.prepareStatement(savedCategoriesSql)) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (!firstCategory) json.append(',');
                        firstCategory = false;
                        json.append("\"").append(escape(rs.getString("name"))).append("\"");
                    }
                }
            }
            json.append("],\"titles\":[");
            boolean firstTitle = true;
            for (String title : titles) {
                if (!firstTitle) json.append(',');
                firstTitle = false;
                json.append("\"").append(escape(title)).append("\"");
            }
            json.append("],\"summary\":")
                .append('{')
                .append("\"activeMonthlyCost\":").append(activeMonthlyCost)
                .append(',').append("\"activeCount\":").append(activeCount)
                .append(',').append("\"utilityCost\":").append(utilityCost)
                .append(',').append("\"digitalCost\":").append(digitalCost)
                .append(',').append("\"dueCount\":").append(dueCount)
                .append(',').append("\"dueAmount\":").append(dueAmount)
                .append("}}");

            out.print(json);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            e.printStackTrace();
            out.print("{\"error\":\"database_error\"}");
        }
    }

    private static double monthlyAmount(double amount, String cycle) {
        if ("Quarterly".equalsIgnoreCase(cycle)) return amount / 3.0;
        if ("Yearly".equalsIgnoreCase(cycle)) return amount / 12.0;
        return amount;
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static class PrioritySubscription {
        final int id;
        final String title;
        final String category;
        final double amount;
        final String cycle;
        final LocalDate dueDate;
        final int alertDays;
        final String status;
        final String itemType;

        PrioritySubscription(int id, String title, String category, double amount, String cycle,
                             LocalDate dueDate, int alertDays, String status, String itemType) {
            this.id = id;
            this.title = title;
            this.category = category;
            this.amount = amount;
            this.cycle = cycle;
            this.dueDate = dueDate;
            this.alertDays = alertDays;
            this.status = status;
            this.itemType = itemType == null ? "Subscription" : itemType;
        }

    }

    @Override
    public void init() throws ServletException {
        super.init();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement upgrade = conn.prepareStatement(
                     "ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription'")) {
            upgrade.executeUpdate();
        } catch (Exception e) {
            throw new ServletException("Failed to upgrade database schema", e);
        }
    }
}
