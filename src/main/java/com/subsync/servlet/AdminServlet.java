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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

@WebServlet("/AdminServlet")
public class AdminServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (!isAdmin(request, response)) return;
        String section = request.getParameter("section");
        if (section == null) section = "dashboard";

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        try (Connection conn = DBConnection.getConnection()) {
            switch (section) {
                case "users" -> writeUsers(conn, response);
                case "subscriptions" -> writeSubscriptions(conn, response);
                case "payments" -> writePayments(conn, response);
                case "alerts" -> writeAlerts(conn, response);
                case "reports" -> writeReports(conn, response, request);
                default -> writeDashboard(conn, response);
            }
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"database_error\"}");
            e.printStackTrace();
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (!isAdmin(request, response)) return;
        request.setCharacterEncoding("UTF-8");
        String action = request.getParameter("action");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        try (Connection conn = DBConnection.getConnection()) {
            if ("updateUser".equals(action)) {
                String sql = "UPDATE users SET fullname=?, email=?, role=? WHERE user_id=?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, request.getParameter("fullname").trim());
                    ps.setString(2, request.getParameter("email").trim().toLowerCase());
                    ps.setString(3, request.getParameter("role").trim().toUpperCase());
                    ps.setInt(4, Integer.parseInt(request.getParameter("id")));
                    ps.executeUpdate();
                }
            } else if ("deleteUser".equals(action)) {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE user_id=?")) {
                    ps.setInt(1, Integer.parseInt(request.getParameter("id")));
                    ps.executeUpdate();
                }
            } else if ("toggleSubscription".equals(action)) {
                try (PreparedStatement ps = conn.prepareStatement("UPDATE subscriptions SET status=IF(status='Active','Paused','Active') WHERE sub_id=?")) {
                    ps.setInt(1, Integer.parseInt(request.getParameter("id")));
                    ps.executeUpdate();
                }
            } else if ("deleteSubscription".equals(action)) {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM subscriptions WHERE sub_id=?")) {
                    ps.setInt(1, Integer.parseInt(request.getParameter("id")));
                    ps.executeUpdate();
                }
            } else if ("deletePayment".equals(action)) {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM payments WHERE payment_id=?")) {
                    ps.setInt(1, Integer.parseInt(request.getParameter("id")));
                    ps.executeUpdate();
                }
            } else {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter().print("{\"error\":\"invalid_action\"}");
                return;
            }
            response.getWriter().print("{\"success\":true}");
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"operation_failed\"}");
            e.printStackTrace();
        }
    }

    private boolean isAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        Object role = session.getAttribute("role");
        if (!"ADMIN".equalsIgnoreCase(String.valueOf(role))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    private void writeDashboard(Connection conn, HttpServletResponse response) throws Exception {
        StringBuilder json = new StringBuilder("{");
        json.append("\"totalUsers\":").append(count(conn, "SELECT COUNT(*) FROM users"));
        json.append(",\"totalSubscriptions\":").append(count(conn, "SELECT COUNT(*) FROM subscriptions"));
        json.append(",\"totalBills\":").append(count(conn, "SELECT COUNT(*) FROM subscriptions WHERE status='Active'"));
        json.append(",\"expiredSubscriptions\":").append(count(conn, "SELECT COUNT(*) FROM subscriptions WHERE due_date < CURDATE() AND status='Active'"));
        json.append(",\"upcomingSubscriptions\":").append(count(conn, "SELECT COUNT(*) FROM subscriptions WHERE due_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 30 DAY) AND status='Active'"));
        json.append(",\"totalPayments\":").append(count(conn, "SELECT COUNT(*) FROM payments"));
        json.append(",\"paymentValue\":").append(decimalCount(conn, "SELECT COALESCE(SUM(paid_amount),0) FROM payments"));
        json.append("}");
        response.getWriter().print(json);
    }

    private void writeUsers(Connection conn, HttpServletResponse response) throws Exception {
        StringBuilder json = new StringBuilder("{\"users\":[");
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT user_id, fullname, email, role, created_at FROM users ORDER BY created_at DESC, user_id DESC")) {
            boolean first = true;
            while (rs.next()) {
                if (!first) json.append(','); first = false;
                json.append('{').append("\"id\":").append(rs.getInt("user_id"));
                appendJson(json, "fullname", rs.getString("fullname"));
                appendJson(json, "email", rs.getString("email"));
                appendJson(json, "role", rs.getString("role"));
                appendJson(json, "createdAt", rs.getTimestamp("created_at").toLocalDateTime().toLocalDate().toString());
                json.append('}');
            }
        }
        json.append("]}");
        response.getWriter().print(json);
    }

    private void writeSubscriptions(Connection conn, HttpServletResponse response) throws Exception {
        StringBuilder json = new StringBuilder("{\"subscriptions\":[");
        String sql = "SELECT s.sub_id,s.title,s.category,s.amount,s.billing_cycle,s.due_date,s.status,u.fullname,u.email "
                   + "FROM subscriptions s JOIN users u ON u.user_id=s.user_id ORDER BY s.due_date ASC";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            boolean first = true;
            while (rs.next()) {
                if (!first) json.append(','); first = false;
                json.append('{').append("\"id\":").append(rs.getInt("sub_id"));
                appendJson(json, "title", rs.getString("title"));
                appendJson(json, "category", rs.getString("category"));
                appendJson(json, "amount", rs.getString("amount"));
                appendJson(json, "cycle", rs.getString("billing_cycle"));
                appendJson(json, "dueDate", rs.getDate("due_date").toString());
                appendJson(json, "status", rs.getString("status"));
                appendJson(json, "fullname", rs.getString("fullname"));
                appendJson(json, "email", rs.getString("email"));
                json.append('}');
            }
        }
        json.append("]}");
        response.getWriter().print(json);
    }

    private void writePayments(Connection conn, HttpServletResponse response) throws Exception {
        StringBuilder json = new StringBuilder("{\"payments\":[");
        String sql = "SELECT p.payment_id,p.paid_amount,p.payment_date,p.method,s.title,u.fullname,u.email "
                   + "FROM payments p JOIN subscriptions s ON s.sub_id=p.sub_id JOIN users u ON u.user_id=p.user_id "
                   + "ORDER BY p.payment_date DESC,p.payment_id DESC";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            boolean first = true;
            while (rs.next()) {
                if (!first) json.append(','); first = false;
                json.append('{').append("\"id\":").append(rs.getInt("payment_id"));
                appendJson(json, "title", rs.getString("title"));
                appendJson(json, "amount", rs.getString("paid_amount"));
                appendJson(json, "date", rs.getDate("payment_date").toString());
                appendJson(json, "method", rs.getString("method"));
                appendJson(json, "fullname", rs.getString("fullname"));
                appendJson(json, "email", rs.getString("email"));
                json.append('}');
            }
        }
        json.append("]}");
        response.getWriter().print(json);
    }

    private void writeAlerts(Connection conn, HttpServletResponse response) throws Exception {
        StringBuilder json = new StringBuilder("{\"alerts\":[");
        String sql = "SELECT s.sub_id,s.title,s.category,s.amount,s.due_date,s.status,u.fullname,u.email "
                   + "FROM subscriptions s JOIN users u ON u.user_id=s.user_id "
                   + "WHERE s.status='Active' AND s.due_date <= DATE_ADD(CURDATE(), INTERVAL 30 DAY) "
                   + "ORDER BY s.due_date ASC";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            boolean first = true;
            while (rs.next()) {
                if (!first) json.append(','); first = false;
                json.append('{').append("\"id\":").append(rs.getInt("sub_id"));
                appendJson(json, "title", rs.getString("title"));
                appendJson(json, "category", rs.getString("category"));
                appendJson(json, "amount", rs.getString("amount"));
                appendJson(json, "dueDate", rs.getDate("due_date").toString());
                appendJson(json, "status", rs.getString("status"));
                appendJson(json, "fullname", rs.getString("fullname"));
                appendJson(json, "email", rs.getString("email"));
                json.append('}');
            }
        }
        json.append("]}");
        response.getWriter().print(json);
    }

    private void writeReports(Connection conn, HttpServletResponse response, HttpServletRequest request) throws Exception {
        String period = request.getParameter("period");
        boolean yearly = "yearly".equalsIgnoreCase(period);
        String sql = yearly
            ? "SELECT YEAR(payment_date) label, COUNT(*) billCount, COALESCE(SUM(paid_amount),0) total FROM payments GROUP BY YEAR(payment_date) ORDER BY label DESC"
            : "SELECT DATE_FORMAT(payment_date,'%Y-%m') label, COUNT(*) billCount, COALESCE(SUM(paid_amount),0) total FROM payments GROUP BY DATE_FORMAT(payment_date,'%Y-%m') ORDER BY label DESC";
        StringBuilder json = new StringBuilder("{\"reports\":[");
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            boolean first = true;
            while (rs.next()) {
                if (!first) json.append(','); first = false;
                json.append('{');
                appendJson(json, "label", rs.getString("label"));
                json.append("\"bills\":").append(rs.getInt("billCount"));
                json.append(',').append("\"total\":").append(rs.getBigDecimal("total"));
                json.append('}');
            }
        }
        json.append("],\"period\":\"" + (yearly ? "yearly" : "monthly") + "\"}");
        response.getWriter().print(json);
    }

    private int count(Connection conn, String sql) throws Exception {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private double decimalCount(Connection conn, String sql) throws Exception {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getDouble(1) : 0;
        }
    }

    private static void appendJson(StringBuilder json, String key, String value) {
        json.append(',').append('"').append(key).append("\":\"").append(escape(value)).append('"');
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
}
