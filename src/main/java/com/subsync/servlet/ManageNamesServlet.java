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

@WebServlet("/ManageNamesServlet")
public class ManageNamesServlet extends HttpServlet {
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        request.setCharacterEncoding("UTF-8");
        Integer userId = (Integer) session.getAttribute("user_id");
        String action = request.getParameter("action");
        String value = normalize(request.getParameter("value"));

        if (value == null) {
            response.sendRedirect("index.html?error=missing_name");
            return;
        }

        try (Connection conn = DBConnection.getConnection()) {
            if ("category".equals(action)) {
                if (value.length() > 50) {
                    response.sendRedirect("index.html?error=invalid_length");
                    return;
                }
                ensureCategoriesTable(conn);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT IGNORE INTO categories (user_id, name) VALUES (?, ?)")) {
                    ps.setInt(1, userId);
                    ps.setString(2, value);
                    ps.executeUpdate();
                }
            } else if ("bill_name".equals(action)) {
                if (value.length() > 100) {
                    response.sendRedirect("index.html?error=invalid_length");
                    return;
                }
                ensureBillNamesTable(conn);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT IGNORE INTO bill_names (user_id, name) VALUES (?, ?)")) {
                    ps.setInt(1, userId);
                    ps.setString(2, value);
                    ps.executeUpdate();
                }
            } else {
                response.sendRedirect("index.html?error=invalid_action");
                return;
            }

            response.sendRedirect("index.html?msg=name_added&tab=add");
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("index.html?error=name_add_failed");
        }
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String normalized = value.trim().replaceAll("\\s+", " ");
        return normalized.isEmpty() ? null : normalized;
    }

    private static void ensureCategoriesTable(Connection conn) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "CREATE TABLE IF NOT EXISTS categories ("
                        + "category_id INT AUTO_INCREMENT PRIMARY KEY, "
                        + "user_id INT NOT NULL, name VARCHAR(50) NOT NULL, "
                        + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                        + "UNIQUE KEY uq_user_category (user_id, name), "
                        + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)")) {
            ps.executeUpdate();
        }
    }

    private static void ensureBillNamesTable(Connection conn) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "CREATE TABLE IF NOT EXISTS bill_names ("
                        + "bill_name_id INT AUTO_INCREMENT PRIMARY KEY, "
                        + "user_id INT NOT NULL, name VARCHAR(100) NOT NULL, "
                        + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                        + "UNIQUE KEY uq_user_bill_name (user_id, name), "
                        + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)")) {
            ps.executeUpdate();
        }
    }
}
