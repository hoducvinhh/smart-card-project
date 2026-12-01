package smart.card.smart_card_project.controller;

import jakarta.servlet.http.HttpServletRequest;

final class RequestIpResolver {

    private RequestIpResolver() {
    }

    static String resolve(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
