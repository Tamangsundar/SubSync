package com.subsync.servlet;

import com.subsync.util.DBConnection;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Properties;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@WebServlet("/PaymentGatewayServlet")
public class PaymentGatewayServlet extends HttpServlet {
    private static final Properties GATEWAY_CONFIG = loadGatewayConfig();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        int userId = (Integer) session.getAttribute("user_id");
        int subId;
        try {
            subId = Integer.parseInt(request.getParameter("id"));
        } catch (Exception e) {
            response.sendRedirect("index.html?error=invalid_payment");
            return;
        }

        String provider = normalize(request.getParameter("provider"));
        if (provider == null) {
            response.sendRedirect("index.html?error=payment_provider_required");
            return;
        }

        if (!"eSewa".equals(provider) && !"Khalti".equals(provider)) {
            response.sendRedirect("index.html?error=payment_provider_required");
            return;
        }

        try (Connection conn = DBConnection.getConnection()) {
            Subscription subscription = findSubscription(conn, subId, userId);
            if (subscription == null) {
                response.sendRedirect("index.html?error=payment_not_found");
                return;
            }

            if ("eSewa".equals(provider)) {
                initiateEsewa(request, response, subscription, userId);
            } else {
                initiateKhalti(request, response, subscription, userId);
            }
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("index.html?error=payment_gateway_failed");
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String provider = normalize(request.getParameter("provider"));
        if (provider == null) {
            response.sendRedirect("index.html?error=payment_provider_required");
            return;
        }

        if (!"eSewa".equals(provider) && !"Khalti".equals(provider)) {
            response.sendRedirect("index.html?error=payment_provider_required");
            return;
        }

        try {
            if ("eSewa".equals(provider)) {
                verifyEsewa(request, response);
            } else {
                verifyKhalti(request, response);
            }
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("index.html?error=payment_gateway_failed");
        }
    }

    private void initiateEsewa(HttpServletRequest request, HttpServletResponse response,
                               Subscription subscription, int userId) throws Exception {
        String productCode = env("ESEWA_PRODUCT_CODE", "EPAYTEST");
        String secretKey = env("ESEWA_SECRET_KEY", "");
        if (isPlaceholder(secretKey)) {
            response.sendRedirect("index.html?error=esewa_not_configured");
            return;
        }
        String environment = env("ESEWA_ENV", "sandbox");
        String gatewayUrl = "sandbox".equalsIgnoreCase(environment)
                ? "https://rc-epay.esewa.com.np/api/epay/main/v2/form"
                : "https://epay.esewa.com.np/api/epay/main/v2/form";

        String transactionUuid = "SUB-" + subscription.id + "-" + userId + "-" + UUID.randomUUID();
        String amount = twoDecimals(subscription.amount);
        String signedFieldNames = "total_amount,transaction_uuid,product_code";
        String signedData = "total_amount=" + amount
                + ",transaction_uuid=" + transactionUuid
                + ",product_code=" + productCode;
        String signature = hmacSha256(secretKey, signedData);
        String baseUrl = appBaseUrl(request);
        String successUrl = baseUrl + "/PaymentGatewayServlet?provider=eSewa";
        String failureUrl = baseUrl + "/PaymentGatewayServlet?provider=eSewa&status=FAILURE";

        response.setContentType("text/html");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().printf("<!DOCTYPE html><html><body><form id='pay' method='POST' action='%s'>"
                + "<input name='amount' value='%s'>"
                + "<input name='tax_amount' value='0.00'>"
                + "<input name='total_amount' value='%s'>"
                + "<input name='transaction_uuid' value='%s'>"
                + "<input name='product_code' value='%s'>"
                + "<input name='product_service_charge' value='0.00'>"
                + "<input name='product_delivery_charge' value='0.00'>"
                + "<input name='success_url' value='%s'>"
                + "<input name='failure_url' value='%s'>"
                + "<input name='signed_field_names' value='%s'>"
                + "<input name='signature' value='%s'>"
                + "</form><script>document.getElementById('pay').submit();</script></body></html>",
                escapeHtml(gatewayUrl), escapeHtml(amount), escapeHtml(amount), escapeHtml(transactionUuid),
                escapeHtml(productCode), escapeHtml(successUrl), escapeHtml(failureUrl),
                escapeHtml(signedFieldNames), escapeHtml(signature));
    }

    private void initiateKhalti(HttpServletRequest request, HttpServletResponse response,
                                Subscription subscription, int userId) throws Exception {
        String secretKey = env("KHALTI_SECRET_KEY", "");
        if (isPlaceholder(secretKey)) {
            response.sendRedirect("index.html?error=khalti_not_configured");
            return;
        }

        String environment = env("KHALTI_ENV", "sandbox");
        String apiBase = "sandbox".equalsIgnoreCase(environment)
                ? "https://dev.khalti.com/api/v2/epayment"
                : "https://khalti.com/api/v2/epayment";
        String purchaseOrderId = "SUB_" + subscription.id + "_" + userId + "_" + UUID.randomUUID();
        String baseUrl = appBaseUrl(request);
        long amountPaisa = subscription.amount.movePointRight(2).longValueExact();
        if (amountPaisa < 1000) {
            response.sendRedirect("index.html?error=khalti_minimum_amount");
            return;
        }

        String json = "{"
                + "\"return_url\":\"" + jsonEscape(baseUrl + "/PaymentGatewayServlet?provider=Khalti") + "\","
                + "\"website_url\":\"" + jsonEscape(baseUrl) + "\","
                + "\"amount\":" + amountPaisa + ","
                + "\"purchase_order_id\":\"" + jsonEscape(purchaseOrderId) + "\","
                + "\"purchase_order_name\":\"" + jsonEscape(subscription.title) + "\""
                + "}";

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
        HttpRequest apiRequest = HttpRequest.newBuilder(URI.create(apiBase + "/initiate/"))
                .header("Authorization", "Key " + secretKey)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> apiResponse = client.send(apiRequest, HttpResponse.BodyHandlers.ofString());
        if (apiResponse.statusCode() >= 400) {
            response.sendRedirect("index.html?error=khalti_gateway_failed");
            return;
        }

        String paymentUrl = jsonStringValue(apiResponse.body(), "payment_url");
        if (paymentUrl == null || paymentUrl.isBlank()) {
            response.sendRedirect("index.html?error=khalti_gateway_failed");
            return;
        }
        response.sendRedirect(paymentUrl);
    }

    private void verifyEsewa(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if ("FAILURE".equalsIgnoreCase(request.getParameter("status"))) {
            response.sendRedirect("index.html?error=payment_cancelled");
            return;
        }

        String encodedData = normalize(request.getParameter("data"));
        if (encodedData == null) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        String payload;
        try {
            payload = new String(Base64.getDecoder().decode(encodedData.replace(' ', '+')), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }

        String status = jsonStringValue(payload, "status");
        String transactionUuid = jsonStringValue(payload, "transaction_uuid");
        String totalAmount = jsonStringValue(payload, "total_amount");
        String productCode = jsonStringValue(payload, "product_code");
        String signedFieldNames = jsonStringValue(payload, "signed_field_names");
        String signature = jsonStringValue(payload, "signature");
        if (!"COMPLETE".equalsIgnoreCase(status) || blank(transactionUuid)
                || blank(totalAmount) || blank(signature) || blank(signedFieldNames)) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }

        String secretKey = env("ESEWA_SECRET_KEY", "");
        if (isPlaceholder(secretKey)) {
            response.sendRedirect("index.html?error=esewa_not_configured");
            return;
        }
        String expectedProductCode = env("ESEWA_PRODUCT_CODE", "EPAYTEST");
        if (!expectedProductCode.equals(productCode)) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }

        java.util.Map<String, String> fields = new java.util.LinkedHashMap<>();
        for (String field : signedFieldNames.split(",")) {
            String name = field.trim();
            if (!java.util.Set.of("transaction_code", "status", "total_amount", "transaction_uuid",
                    "product_code", "signed_field_names").contains(name)) {
                response.sendRedirect("index.html?error=payment_verification_failed");
                return;
            }
            fields.put(name, jsonStringValue(payload, name));
        }
        if (!fields.keySet().containsAll(java.util.Set.of("status", "total_amount", "transaction_uuid", "product_code"))
                || fields.values().stream().anyMatch(PaymentGatewayServlet::blank)) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        String signedData = String.join(",", fields.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue()).toList());
        if (!java.security.MessageDigest.isEqual(
                hmacSha256(secretKey, signedData).getBytes(StandardCharsets.US_ASCII),
                signature.getBytes(StandardCharsets.US_ASCII))) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }

        TransactionRef ref = parseTransactionRef(transactionUuid);
        if (ref == null) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        recordGatewayPayment(ref, new BigDecimal(totalAmount.replace(",", "")), "eSewa", transactionUuid);
        response.sendRedirect("index.html?msg=paid&tab=history");
    }

    private void verifyKhalti(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String pidx = normalize(request.getParameter("pidx"));
        String purchaseOrderId = normalize(request.getParameter("purchase_order_id"));
        if (pidx == null) {
            response.sendRedirect("index.html?error=payment_cancelled");
            return;
        }

        String secretKey = env("KHALTI_SECRET_KEY", "");
        if (isPlaceholder(secretKey)) {
            response.sendRedirect("index.html?error=khalti_not_configured");
            return;
        }
        String environment = env("KHALTI_ENV", "sandbox");
        String apiBase = "sandbox".equalsIgnoreCase(environment)
                ? "https://dev.khalti.com/api/v2/epayment"
                : "https://khalti.com/api/v2/epayment";
        String json = "{\"pidx\":\"" + jsonEscape(pidx) + "\"}";
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
        HttpRequest lookupRequest = HttpRequest.newBuilder(URI.create(apiBase + "/lookup/"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Key " + secretKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> lookup = client.send(lookupRequest, HttpResponse.BodyHandlers.ofString());
        if (lookup.statusCode() >= 400) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }

        String status = jsonStringValue(lookup.body(), "status");
        String purchaseId = jsonStringValue(lookup.body(), "purchase_order_id");
        if (!"Completed".equalsIgnoreCase(status) || blank(purchaseId)
                || (purchaseOrderId != null && !purchaseOrderId.equals(purchaseId))) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        TransactionRef ref = parseTransactionRef(purchaseId);
        if (ref == null) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        long amountPaisa = jsonLongValue(lookup.body(), "total_amount");
        if (amountPaisa <= 0) {
            response.sendRedirect("index.html?error=payment_verification_failed");
            return;
        }
        BigDecimal amount = BigDecimal.valueOf(amountPaisa).movePointLeft(2);
        recordGatewayPayment(ref, amount, "Khalti", pidx);
        response.sendRedirect("index.html?msg=paid&tab=history");
    }

    private Subscription findSubscription(Connection conn, int subId, int userId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT sub_id, title, amount, billing_cycle, due_date FROM subscriptions WHERE sub_id=? AND user_id=?")) {
            ps.setInt(1, subId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Subscription(rs.getInt("sub_id"), rs.getString("title"),
                        rs.getBigDecimal("amount"), rs.getString("billing_cycle"),
                        rs.getDate("due_date").toLocalDate());
            }
        }
    }

    private void recordGatewayPayment(TransactionRef ref, BigDecimal amount, String method,
                                      String transactionRef) throws Exception {
        try (Connection conn = DBConnection.getConnection()) {
            ensureGatewayColumns(conn);
            Subscription subscription = findSubscription(conn, ref.subId, ref.userId);
            if (subscription == null) throw new IllegalArgumentException("subscription not found");
            if (subscription.amount.compareTo(amount) != 0) {
                throw new IllegalArgumentException("amount mismatch");
            }

            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT payment_id FROM payments WHERE gateway_ref=? LIMIT 1")) {
                check.setString(1, transactionRef);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) return;
                }
            }

            conn.setAutoCommit(false);
            try {
                try (PreparedStatement insert = conn.prepareStatement(
                        "INSERT INTO payments (sub_id,user_id,paid_amount,payment_date,method,gateway_ref) VALUES (?,?,?,?,?,?)")) {
                    insert.setInt(1, ref.subId);
                    insert.setInt(2, ref.userId);
                    insert.setBigDecimal(3, amount);
                    insert.setDate(4, Date.valueOf(LocalDate.now(ZoneId.of("Asia/Kathmandu"))));
                    insert.setString(5, method);
                    insert.setString(6, transactionRef);
                    insert.executeUpdate();
                }

                LocalDate nextDue;
                if ("Quarterly".equalsIgnoreCase(subscription.cycle)) {
                    nextDue = subscription.dueDate.plusMonths(3);
                } else if ("Yearly".equalsIgnoreCase(subscription.cycle)) {
                    nextDue = subscription.dueDate.plusYears(1);
                } else {
                    nextDue = subscription.dueDate.plusMonths(1);
                }
                try (PreparedStatement update = conn.prepareStatement(
                        "UPDATE subscriptions SET due_date=?, status='Active' WHERE sub_id=? AND user_id=?")) {
                    update.setDate(1, Date.valueOf(nextDue));
                    update.setInt(2, ref.subId);
                    update.setInt(3, ref.userId);
                    update.executeUpdate();
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    private static void ensureGatewayColumns(Connection conn) throws Exception {
        if (!hasColumn(conn, "payments", "gateway_ref")) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "ALTER TABLE payments ADD COLUMN gateway_ref VARCHAR(255) NULL")) {
                ps.executeUpdate();
            }
        }
        if (!hasColumn(conn, "payments", "method")) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "ALTER TABLE payments ADD COLUMN method VARCHAR(50) DEFAULT 'Other'")) {
                ps.executeUpdate();
            }
        }
    }

    private static boolean hasColumn(Connection conn, String table, String column) throws Exception {
        try (ResultSet rs = conn.getMetaData().getColumns(null, null, table, column)) {
            return rs.next();
        }
    }

    private static TransactionRef parseTransactionRef(String value) {
        if (value == null) return null;
        String[] parts = value.split("-");
        if (parts.length < 3 || !"SUB".equals(parts[0])) return null;
        try {
            return new TransactionRef(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (Exception e) {
            return null;
        }
    }

    private static String hmacSha256(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getEncoder().encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }

    private static String appBaseUrl(HttpServletRequest request) {
        String configured = env("APP_BASE_URL", "");
        if (!blank(configured)) return configured.replaceAll("/$", "");
        String contextPath = request.getContextPath();
        return request.getScheme() + "://" + request.getServerName()
                + ((request.getServerPort() == 80 || request.getServerPort() == 443) ? "" : ":" + request.getServerPort())
                + contextPath;
    }

    private static String env(String name, String fallback) {
        String propertyName = name.toLowerCase(java.util.Locale.ROOT).replace('_', '.');
        String value = System.getProperty("subsync.gateway." + propertyName);
        if (isPlaceholder(value)) value = null;
        if (blank(value)) {
            value = System.getenv(name);
            if (isPlaceholder(value)) value = null;
        }
        if (blank(value)) value = GATEWAY_CONFIG.getProperty(propertyName);
        return blank(value) ? fallback : value.trim();
    }

    private static Properties loadGatewayConfig() {
        Properties properties = new Properties();
        String catalinaBase = System.getProperty("catalina.base");
        if (blank(catalinaBase)) return properties;

        Path configPath = Path.of(catalinaBase, "conf", "subsync-gateway.properties");
        if (!Files.isRegularFile(configPath)) return properties;
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
            return properties;
        } catch (IOException e) {
            throw new ExceptionInInitializerError("Unable to load payment gateway configuration: " + e.getMessage());
        }
    }

    private static boolean isPlaceholder(String value) {
        return blank(value) || value.toLowerCase(java.util.Locale.ROOT).contains("your_")
                || value.toLowerCase(java.util.Locale.ROOT).contains("replace_with");
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String twoDecimals(BigDecimal amount) {
        return amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String jsonStringValue(String json, String key) {
        String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]*)\"";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(pattern).matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static long jsonLongValue(String json, String key) {
        String pattern = "\"" + key + "\"\\s*:\\s*(-?[0-9]+)";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(pattern).matcher(json);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : 0;
    }

    private record Subscription(int id, String title, BigDecimal amount, String cycle, LocalDate dueDate) {}
    private record TransactionRef(int subId, int userId) {}
}
