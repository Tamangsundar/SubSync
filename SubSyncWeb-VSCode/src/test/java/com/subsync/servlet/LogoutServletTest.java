package com.subsync.servlet;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

class LogoutServletTest {

    @Test
    void invalidatesExistingSessionAndRedirectsToLogin() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);

        new LogoutServlet().doGet(request, response);

        verify(session).invalidate();
        verify(response).sendRedirect("login.html");
    }

    @Test
    void redirectsToLoginWhenSessionDoesNotExist() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getSession(false)).thenReturn(null);

        new LogoutServlet().doGet(request, response);

        verify(request, never()).getSession();
        verify(response).sendRedirect("login.html");
    }
}
