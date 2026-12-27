package com.subsync.servlet;

import com.subsync.util.EmailReminderScheduler;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

@WebServlet("/EmailReminderTriggerServlet")
public class EmailReminderTriggerServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        Object role = session.getAttribute("role");
        if (!"ADMIN".equalsIgnoreCase(String.valueOf(role))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        boolean enabled = "true".equalsIgnoreCase(System.getenv("EMAIL_MANUAL_TRIGGER_ENABLED"));
        if (!enabled) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Manual reminder trigger is disabled");
            return;
        }

        EmailReminderScheduler.ReminderResult result = new EmailReminderScheduler().runNow();
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().printf("{\"sent\":%d,\"failed\":%d,\"skipped\":%d}",
                result.sent(), result.failed(), result.skipped());
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Use POST to trigger reminders.");
    }
}
