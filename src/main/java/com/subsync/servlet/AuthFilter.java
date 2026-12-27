package com.subsync.servlet;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

@WebFilter("/*")
public class AuthFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String uri = httpRequest.getRequestURI();
        String contextPath = httpRequest.getContextPath();
        String path = uri.substring(contextPath.length());

        boolean publicResource = path.equals("/")
                || path.equals("/index.html")
                || path.equals("/login.html")
                || path.equals("/register.html")
                || path.equals("/LoginServlet")
                || path.equals("/RegisterServlet")
                || path.equals("/LogoutServlet")
                || path.startsWith("/css/")
                || path.endsWith(".js")
                || path.endsWith(".png")
                || path.endsWith(".ico");

        if (publicResource) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = httpRequest.getSession(false);
        if (session == null || session.getAttribute("user_id") == null) {
            if (path.endsWith("Servlet") || path.equals("/SubscriptionsServlet") || path.equals("/UserServlet") || path.equals("/AdminServlet")) {
                httpResponse.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            } else {
                httpResponse.sendRedirect(contextPath + "/login.html");
            }
            return;
        }

        boolean adminResource = path.equals("/admin.html") || path.equals("/AdminServlet");
        if (adminResource) {
            Object role = session.getAttribute("role");
            if (!"ADMIN".equalsIgnoreCase(String.valueOf(role))) {
                httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        }

        chain.doFilter(request, response);
    }
}
