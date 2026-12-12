package kz.narxoz.purchase.handler;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {
    static String clean(String raw) {
        // Strict ASCII allowlist also blocks control characters and log injection.
        return raw != null && raw.matches("[A-Za-z0-9_.-]{1,64}")
                ? raw : UUID.randomUUID().toString();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String id = clean(request.getHeader("X-Correlation-Id"));
        response.setHeader("X-Correlation-Id", id);
        MDC.put("correlationId", id);
        try { chain.doFilter(request, response); }
        finally { MDC.remove("correlationId"); }
    }
}
