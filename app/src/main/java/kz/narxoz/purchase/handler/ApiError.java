package kz.narxoz.purchase.handler;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

public record ApiError(String code, String message, String correlationId) {
    public static String correlationId(HttpServletRequest request) {
        String id = MDC.get("correlationId");
        return id == null || id.isBlank() ? "missing" : id;
    }

    public static ApiError forRequest(String code, String message, HttpServletRequest request) {
        return new ApiError(code, message, correlationId(request));
    }
}
