package com.subsync.servlet;

import com.subsync.util.DBConnection;
import com.subsync.util.PasswordUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;

@WebServlet("/RegisterServlet")
public class RegisterServlet extends HttpServlet {
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            request.setCharacterEncoding("UTF-8");

            String fullname = request.getParameter("fullname");
            String email = request.getParameter("email");
            String password = request.getParameter("password");

            if (fullname == null || fullname.trim().isEmpty()
                    || email == null || email.trim().isEmpty()
                    || password == null || password.isEmpty()) {
                response.sendRedirect("register.html?error=missing_fields");
                return;
            }
            if (password.length() < 8 || fullname.trim().length() > 100 || email.trim().length() > 100) {
                response.sendRedirect("register.html?error=invalid_fields");
                return;
            }

            String sql = "INSERT INTO users (fullname, email, password) VALUES (?, ?, ?)";

            try (Connection conn = DBConnection.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {

                ps.setString(1, fullname.trim());
                ps.setString(2, email.trim().toLowerCase());
                ps.setString(3, PasswordUtil.hash(password));
                ps.executeUpdate();

                response.sendRedirect("login.html?msg=registered");
            }
        } catch (java.sql.SQLIntegrityConstraintViolationException e) {
            response.sendRedirect("register.html?error=email_exists");
        } catch (Exception e) {
            e.printStackTrace();
            response.sendRedirect("register.html?error=failed");
        }
    }
}
