package com.subsync.servlet;

import com.subsync.dao.BillDAO;
import com.subsync.model.Bill;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@WebServlet("/BillServlet")
public class BillServlet extends HttpServlet {
    private final BillDAO dao = new BillDAO();
    private static final Set<String> PAYMENT_METHODS = Set.of(
            "Cash", "Bank Transfer", "eSewa", "Khalti", "Mobile Banking", "Card", "Other");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        Integer userId = authenticatedUserId(request, response);
        if (userId == null) return;
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            String action = request.getParameter("action");
            if ("paymentHistory".equalsIgnoreCase(action)) {
                int billId = parseInt(request.getParameter("billId"), 0);
                List<BillDAO.BillPayment> payments = dao.payments(userId, billId);
                StringBuilder history = new StringBuilder("[" );
                boolean firstPayment = true;
                for (BillDAO.BillPayment payment : payments) {
                    if (!firstPayment) history.append(',');
                    firstPayment = false;
                    history.append("{\"paymentId\":").append(payment.paymentId())
                            .append(",\"billId\":").append(payment.billId())
                            .append(",\"billName\":\"").append(escape(payment.billName())).append("\"")
                            .append(",\"providerName\":\"").append(escape(payment.providerName())).append("\"")
                            .append(",\"amount\":").append(payment.amount())
                            .append(",\"paymentDate\":\"").append(payment.paymentDate()).append("\"")
                            .append(",\"paymentMethod\":\"").append(escape(payment.paymentMethod())).append("\"")
                            .append(",\"transactionReference\":\"").append(escape(payment.transactionReference())).append("\"")
                            .append(",\"paymentStatus\":\"").append(escape(payment.paymentStatus())).append("\"}");
                }
                response.getWriter().print(history.append(']'));
                return;
            }
            List<Bill> bills = dao.findAll(userId, request.getParameter("q"), request.getParameter("category"),
                    request.getParameter("status"), request.getParameter("dueFilter"));
            BillDAO.BillSummary summary = dao.summary(userId);
            StringBuilder json = new StringBuilder();
            json.append("{\"summary\":{\"totalBills\":").append(summary.totalBills())
                    .append(",\"totalAmount\":").append(summary.totalAmount())
                    .append(",\"paidAmount\":").append(summary.paidAmount())
                    .append(",\"unpaidAmount\":").append(summary.unpaidAmount())
                    .append(",\"overdueAmount\":").append(summary.overdueAmount()).append("},\"bills\":[");
            boolean first = true;
            for (Bill bill : bills) {
                if (!first) json.append(',');
                first = false;
                json.append("{\"billId\":").append(bill.getBillId())
                        .append(",\"billName\":\"").append(escape(bill.getBillName())).append("\"")
                        .append(",\"category\":\"").append(escape(bill.getCategory())).append("\"")
                        .append(",\"providerName\":\"").append(escape(bill.getProviderName())).append("\"")
                        .append(",\"customerId\":\"").append(escape(bill.getCustomerId())).append("\"")
                        .append(",\"amount\":").append(bill.getAmount())
                        .append(",\"billingDate\":\"").append(bill.getBillingDate()).append("\"")
                        .append(",\"dueDate\":\"").append(bill.getDueDate()).append("\"")
                        .append(",\"description\":\"").append(escape(bill.getDescription())).append("\"")
                        .append(",\"paymentStatus\":\"").append(escape(bill.getPaymentStatus())).append("\"}");
            }
            response.getWriter().print(json.append("]}"));
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not load bills\"}");
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        Integer userId = authenticatedUserId(request, response);
        if (userId == null) return;
        request.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        String action = normalize(request.getParameter("action"));
        if (action == null) action = "create";

        try {
            if ("delete".equalsIgnoreCase(action)) {
                int billId = requiredInt(request.getParameter("billId"), "Bill ID");
                if (!dao.delete(userId, billId)) {
                    badRequest(response, "Bill not found or access denied.");
                    return;
                }
                response.getWriter().print("{\"success\":true}");
                return;
            }

            if ("pay".equalsIgnoreCase(action)) {
                int billId = requiredInt(request.getParameter("billId"), "Bill ID");
                double amount = requiredAmount(request.getParameter("amount"));
                String method = required(request.getParameter("paymentMethod"), "Payment method", 50);
                if (!PAYMENT_METHODS.contains(method)) {
                    throw new IllegalArgumentException("Invalid payment method.");
                }
                String reference = normalize(request.getParameter("transactionReference"));
                if (reference != null && reference.length() > 100) {
                    throw new IllegalArgumentException("Transaction reference is too long.");
                }
                if (!dao.recordPayment(userId, billId, amount, method, reference)) {
                    badRequest(response, "Bill not found or access denied.");
                    return;
                }
                response.getWriter().print("{\"success\":true}");
                return;
            }

            Bill bill = billFromRequest(request);
            if ("update".equalsIgnoreCase(action)) {
                int billId = requiredInt(request.getParameter("billId"), "Bill ID");
                if (!dao.update(userId, billId, bill)) {
                    badRequest(response, "Bill not found or access denied.");
                    return;
                }
                response.getWriter().print("{\"success\":true,\"billId\":" + billId + "}");
                return;
            }

            int billId = dao.create(userId, bill);
            response.getWriter().print("{\"success\":true,\"billId\":" + billId + "}");
        } catch (IllegalArgumentException e) {
            badRequest(response, e.getMessage());
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not save bill\"}");
        }
    }

    private Bill billFromRequest(HttpServletRequest request) {
        String billName = required(request.getParameter("billName"), "Bill name", 100);
        String category = required(request.getParameter("category"), "Category", 50);
        String providerName = required(request.getParameter("providerName"), "Provider name", 100);
        String customerId = required(request.getParameter("customerId"), "Customer ID", 100);
        double amount = requiredAmount(request.getParameter("amount"));
        LocalDate billingDate = requiredDate(request.getParameter("billingDate"), "Billing date");
        LocalDate dueDate = requiredDate(request.getParameter("dueDate"), "Due date");
        if (dueDate.isBefore(billingDate)) throw new IllegalArgumentException("Due date cannot be before billing date.");
        String description = normalize(request.getParameter("description"));
        if (description != null && description.length() > 2000) throw new IllegalArgumentException("Description is too long.");
        return new Bill(0, 0, billName, category, providerName, customerId, amount, billingDate, dueDate, description, "UNPAID");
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

    private static String required(String value, String name, int max) {
        String normalized = normalize(value);
        if (normalized == null) throw new IllegalArgumentException(name + " is required.");
        if (normalized.length() > max) throw new IllegalArgumentException(name + " is too long.");
        return normalized;
    }

    private static double requiredAmount(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Amount is required.");
        try {
            double amount = Double.parseDouble(value.trim());
            if (amount <= 0 || !Double.isFinite(amount)) throw new IllegalArgumentException("Amount must be greater than zero.");
            if (amount > 99999999.99) throw new IllegalArgumentException("Amount is too large.");
            return amount;
        } catch (NumberFormatException e) { throw new IllegalArgumentException("Amount must be a valid number."); }
    }

    private static LocalDate requiredDate(String value, String name) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException(name + " is required.");
        try { return LocalDate.parse(value.trim()); }
        catch (Exception e) { throw new IllegalArgumentException(name + " is invalid."); }
    }

    private static int requiredInt(String value, String name) {
        try { int parsed = Integer.parseInt(value); if (parsed > 0) return parsed; } catch (Exception ignored) {}
        throw new IllegalArgumentException(name + " is invalid.");
    }

    private static int parseInt(String value, int defaultValue) {
        try { return Integer.parseInt(value); } catch (Exception e) { return defaultValue; }
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().replaceAll("\\s+", " ");
        return normalized.isEmpty() ? null : normalized;
    }

    private static void badRequest(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.getWriter().printf("{\"error\":\"%s\"}", escape(message));
    }

    private static String escape(String value) {
        if (value == null) return "";
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (ch < 0x20) escaped.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) ch));
                    else escaped.append(ch);
                }
            }
        }
        return escaped.toString();
    }

}
