package com.subsync.servlet;

import com.subsync.util.DBConnection;
import com.subsync.util.EmailService;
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

@WebServlet("/EmailTestServlet")
public class EmailTestServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Integer userId = (Integer) session.getAttribute("user_id");
        EmailService emailService = new EmailService();

        if (!emailService.isConfigured()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            writeJson(response, "error", "Gmail SMTP is not configured on the server.");
            return;
        }

        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT fullname, email FROM users WHERE user_id=?")) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND, "User account not found");
                    return;
                }

                String name = result.getString("fullname");
                String email = result.getString("email");
                if (!emailService.sendTestEmail(email, name)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    writeJson(response, "error", "The account email address is invalid.");
                    return;
                }

                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.getWriter().printf("{\"success\":true,\"recipient\":\"%s\",\"smtp\":\"%s\"}",
                        escape(email), escape(emailService.configurationSummary()));
            }
        } catch (EmailService.EmailDeliveryException e) {
            response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
            writeJson(response, "error", e.getMessage());
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            writeJson(response, "error", "Could not send the Gmail SMTP test email.");
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Use POST to send a test email.");
    }

    private static void writeJson(HttpServletResponse response, String key, String value) throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().printf("{\"%s\":\"%s\"}", key, escape(value));
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }
}
