package com.subsync.servlet;

import com.subsync.util.DBConnection;
import com.subsync.util.PasswordUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

@WebServlet("/LoginServlet")
public class LoginServlet extends HttpServlet {
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            request.setCharacterEncoding("UTF-8");

            String email = request.getParameter("email");
            String password = request.getParameter("password");

            if (email == null || email.trim().isEmpty()
                    || password == null || password.isEmpty()) {
                response.sendRedirect("login.html?error=missing");
                return;
            }

            String sql = "SELECT user_id, fullname, role, password FROM users WHERE email = ?";

            try (Connection conn = DBConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {

                ps.setString(1, email.trim().toLowerCase());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && PasswordUtil.verify(password, rs.getString("password"))) {
                        HttpSession session = request.getSession(false);
                        if (session != null) session.invalidate();
                        session = request.getSession(true);
                        String role = rs.getString("role");
                        if (role == null || role.trim().isEmpty()) role = "USER";

                        session.setAttribute("user_id", rs.getInt("user_id"));
                        session.setAttribute("fullname", rs.getString("fullname"));
                        session.setAttribute("role", role.toUpperCase());

                        String storedPassword = rs.getString("password");
                        if (!PasswordUtil.isHashed(storedPassword)) {
                            try (PreparedStatement upgrade = conn.prepareStatement("UPDATE users SET password=? WHERE user_id=?")) {
                                upgrade.setString(1, PasswordUtil.hash(password));
                                upgrade.setInt(2, rs.getInt("user_id"));
                                upgrade.executeUpdate();
                            }
                        }

                        if ("ADMIN".equalsIgnoreCase(role)) {
                            response.sendRedirect("admin.html");
                        } else {
                            String fullname = rs.getString("fullname");
                            response.sendRedirect("index.html?fullname=" + URLEncoder.encode(fullname, StandardCharsets.UTF_8));
                        }
                    } else {
                        response.sendRedirect("login.html?error=invalid");
                    }
                }
            }
        } catch (Exception e) {
            getServletContext().log("Login failed because of a server error.", e);
            response.sendRedirect("login.html?error=server");
        }
    }

}
