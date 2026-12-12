package com.agentforge.backend.config;

import static com.agentforge.backend.common.platform.Values.row;

import com.agentforge.backend.common.platform.PlatformException;
import com.agentforge.backend.domain.common.ResponseResult;
import com.agentforge.backend.modules.auth.service.IAuthService;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.*;

import javax.servlet.*;
import javax.servlet.http.*;

@Component
public class PlatformSecurity extends OncePerRequestFilter {
    private final IAuthService p;
    private final ObjectMapper json;

    public PlatformSecurity(IAuthService p, ObjectMapper json) {
        this.p = p;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain chain)
            throws ServletException, IOException {
        String path = r.getRequestURI();
        boolean gateway = path.startsWith("/v1/");
        boolean admin = path.startsWith("/admin/api/");
        boolean open = path.startsWith("/open/v1/");
        boolean login = path.equals("/admin/api/auth/login") || path.equals("/open/v1/auth/login");
        if (!"OPTIONS".equals(r.getMethod()) && !login) {
            try {
                if (gateway)
                    r.setAttribute("platform.keyUser", p.keyUser(r.getHeader("Authorization")));
                else if (admin || open)
                    r.setAttribute(
                            "platform.user", p.authenticate(r.getHeader("Authorization"), admin));
            } catch (PlatformException e) {
                s.setStatus(e.status);
                s.setContentType("application/json;charset=UTF-8");
                json.writeValue(
                        s.getOutputStream(),
                        gateway
                                ? row(
                                        "error",
                                        row(
                                                "message",
                                                e.getMessage(),
                                                "type",
                                                e.code,
                                                "code",
                                                e.code))
                                : ResponseResult.error(e.status, e.getMessage()));
                return;
            }
        }
        chain.doFilter(r, s);
    }
}
