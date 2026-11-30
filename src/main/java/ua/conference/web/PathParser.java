package ua.conference.web;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

public final class PathParser {

    public enum RouteType {
        COLLECTION,
        STATS,
        ITEM
    }

    public record ParsedPath(RouteType type, String id) {
    }

    private PathParser() {
    }

    public static ParsedPath parse(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/") || pathInfo.isEmpty()) {
            return new ParsedPath(RouteType.COLLECTION, null);
        }

        String trimmed = pathInfo.substring(1);
        if (trimmed.isEmpty()) {
            return new ParsedPath(RouteType.COLLECTION, null);
        }

        if (trimmed.contains("/")) {
            throw ApiException.notFound("Nested path is not supported: " + request.getRequestURI(), "Ресурс не знайдено");
        }

        String decoded = URLDecoder.decode(trimmed, StandardCharsets.UTF_8);
        if ("stats".equals(decoded)) {
            return new ParsedPath(RouteType.STATS, null);
        }

        return new ParsedPath(RouteType.ITEM, decoded);
    }
}