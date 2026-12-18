package cloud.changlu.agentforge.desktop.modules.account.filter;

import cloud.changlu.agentforge.desktop.modules.account.context.AccountTokenContext;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * 从客户端请求头提取平台账号 Token，写入请求级上下文，结束后清理避免线程复用串号。
 *
 * @author changlu
 * @date 2026-12-16
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AccountTokenFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = "";
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            token = header.substring(BEARER_PREFIX.length()).trim();
        }
        AccountTokenContext.set(token);
        try {
            filterChain.doFilter(request, response);
        } finally {
            AccountTokenContext.clear();
        }
    }
}
