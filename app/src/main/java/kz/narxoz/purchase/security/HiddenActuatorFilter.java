package kz.narxoz.purchase.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kz.narxoz.purchase.handler.ApiError;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** Conceals management routes other than the two deliberately exposed endpoints. */
final class HiddenActuatorFilter extends OncePerRequestFilter {
    private final ObjectMapper json;
    HiddenActuatorFilter(ObjectMapper json) { this.json = json; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(req);
        if ((path.equals("/actuator") || path.startsWith("/actuator/"))
                && !path.equals("/actuator/health") && !path.equals("/actuator/info")) {
            res.setStatus(404);
            res.setContentType("application/json");
            json.writeValue(res.getOutputStream(), ApiError.forRequest("NOT_FOUND", "resource not found", req));
            return;
        }
        chain.doFilter(req, res);
    }
}
