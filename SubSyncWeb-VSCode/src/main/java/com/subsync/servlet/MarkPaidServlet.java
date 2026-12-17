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
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

@WebServlet("/MarkPaidServlet")
public class MarkPaidServlet extends HttpServlet {
    private static final Set<String> SUPPORTED_PAYMENT_METHODS = Set.of(
            "Cash", "Card", "Bank Transfer", "eSewa", "Khalti", "IME Pay", "UPI",
            "Mobile Banking", "QR Payment", "Google Pay", "Apple Pay", "PayPal", "Cheque", "Other"
    );

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        int subId;
        try {
            subId = Integer.parseInt(request.getParameter("id"));
        } catch (Exception e) {
            response.sendRedirect("index.html?error=invalid_payment");
            return;
        }

        String method = normalize(request.getParameter("method"));
        if (method == null || !SUPPORTED_PAYMENT_METHODS.contains(method)) {
            response.sendRedirect("index.html?error=payment_method_required");
            return;
        }

        int sessionUserId = (Integer) session.getAttribute("user_id");

        try (Connection conn = DBConnection.getConnection()) {
            ensurePaymentsMethodColumn(conn);
            conn.setAutoCommit(false);
            try {
                String selectSql = "SELECT amount, billing_cycle, due_date FROM subscriptions WHERE sub_id = ? AND user_id = ? FOR UPDATE";
                try (PreparedStatement selectPs = conn.prepareStatement(selectSql)) {
                    selectPs.setInt(1, subId);
                    selectPs.setInt(2, sessionUserId);
                    try (ResultSet rs = selectPs.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            response.sendRedirect("index.html?error=payment_not_found");
                            return;
                        }
                        double amount = rs.getDouble("amount");
                        String cycle = rs.getString("billing_cycle");
                        LocalDate currentDue = rs.getDate("due_date").toLocalDate();
                        LocalDate nextDue = "Quarterly".equalsIgnoreCase(cycle) ? currentDue.plusMonths(3)
                                : "Yearly".equalsIgnoreCase(cycle) ? currentDue.plusYears(1) : currentDue.plusMonths(1);

                        String paySql = "INSERT INTO payments (sub_id, user_id, paid_amount, payment_date, method) VALUES (?, ?, ?, ?, ?)";
                        try (PreparedStatement payPs = conn.prepareStatement(paySql)) {
                            payPs.setInt(1, subId);
                            payPs.setInt(2, sessionUserId);
                            payPs.setDouble(3, amount);
                            payPs.setDate(4, Date.valueOf(LocalDate.now(ZoneId.of("Asia/Kathmandu"))));
                            payPs.setString(5, method);
                            payPs.executeUpdate();
                        }

                        try (PreparedStatement updatePs = conn.prepareStatement(
                                "UPDATE subscriptions SET due_date = ?, status = 'Active' WHERE sub_id = ? AND user_id = ?")) {
                            updatePs.setDate(1, Date.valueOf(nextDue));
                            updatePs.setInt(2, subId);
                            updatePs.setInt(3, sessionUserId);
                            if (updatePs.executeUpdate() != 1) throw new IllegalStateException("Subscription could not be updated");
                        }
                    }
                }
                conn.commit();
                response.sendRedirect("index.html?msg=paid&tab=list");
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("index.html?error=pay_failed");
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Use the payment confirmation form.");
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        if (normalized.isEmpty() || !SUPPORTED_PAYMENT_METHODS.contains(normalized)) return null;
        return normalized;
    }

    private static void ensurePaymentsMethodColumn(Connection conn) throws Exception {
        try (ResultSet rs = conn.getMetaData().getColumns(null, null, "payments", "method")) {
            if (!rs.next()) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "ALTER TABLE payments ADD COLUMN method VARCHAR(50) DEFAULT 'Other'")) {
                    ps.executeUpdate();
                }
            }
        }
    }
}
