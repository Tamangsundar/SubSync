package com.subsync.servlet;

import com.subsync.dao.ReminderSettingsDAO;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

@WebServlet("/ReminderSettingsServlet")
public class ReminderSettingsServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        Integer userId = authenticatedUserId(request, response);
        if (userId == null) return;

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            ReminderSettingsDAO.Settings settings = new ReminderSettingsDAO().getOrCreate(userId);
            response.getWriter().print(settingsJson(settings));
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not load reminder settings\"}");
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

        try {
            boolean enabled = checkbox(request, "enabled");
            boolean reminder7Days = checkbox(request, "reminder7Days");
            boolean reminder3Days = checkbox(request, "reminder3Days");
            boolean reminder1Day = checkbox(request, "reminder1Day");
            boolean reminderDueToday = checkbox(request, "reminderDueToday");
            boolean subscriptionReminders = checkbox(request, "subscriptionReminders");
            boolean billReminders = checkbox(request, "billReminders");

            if (enabled) {
                if (!reminder7Days && !reminder3Days && !reminder1Day && !reminderDueToday) {
                    badRequest(response, "Select at least one reminder interval.");
                    return;
                }
                if (!subscriptionReminders && !billReminders) {
                    badRequest(response, "Select at least one reminder type.");
                    return;
                }
            }

            ReminderSettingsDAO.Settings settings = new ReminderSettingsDAO.Settings(
                    enabled, reminder7Days, reminder3Days, reminder1Day, reminderDueToday,
                    subscriptionReminders, billReminders);
            new ReminderSettingsDAO().update(userId, settings);

            response.getWriter().print(settingsJson(settings));
        } catch (IllegalArgumentException e) {
            badRequest(response, e.getMessage());
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("{\"error\":\"Could not save reminder settings\"}");
        }
    }

    private static boolean checkbox(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        if (value == null) return false;
        if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")
                && !value.equalsIgnoreCase("on") && !value.isEmpty()) {
            throw new IllegalArgumentException("Invalid value for " + name);
        }
        return value.equalsIgnoreCase("true") || value.equalsIgnoreCase("on");
    }

    private static void badRequest(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.getWriter().printf("{\"error\":\"%s\"}", escape(message));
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

    private static String settingsJson(ReminderSettingsDAO.Settings settings) {
        return "{\"enabled\":" + settings.enabled()
                + ",\"reminder7Days\":" + settings.reminder7Days()
                + ",\"reminder3Days\":" + settings.reminder3Days()
                + ",\"reminder1Day\":" + settings.reminder1Day()
                + ",\"reminderDueToday\":" + settings.reminderDueToday()
                + ",\"subscriptionReminders\":" + settings.subscriptionReminders()
                + ",\"billReminders\":" + settings.billReminders() + "}";
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
