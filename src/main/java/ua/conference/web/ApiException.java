package ua.conference.web;

import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

public class ApiException extends RuntimeException {
    private final int status;
    private final String error;
    private final String userMessage;
    private final List<ApiError.Violation> violations;

    public ApiException(int status, String error, String internalMessage, String userMessage, List<ApiError.Violation> violations) {
        super(internalMessage);
        this.status = status;
        this.error = error;
        this.userMessage = userMessage;
        this.violations = violations != null ? List.copyOf(violations) : List.of();
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }

    public String getUserMessage() {
        return userMessage;
    }

    public List<ApiError.Violation> getViolations() {
        return violations;
    }

    public static ApiException badRequest(String internalMessage, String userMessage) {
        return new ApiException(HttpServletResponse.SC_BAD_REQUEST, "Bad Request", internalMessage, userMessage, List.of());
    }

    public static ApiException validationFailed(List<ApiError.Violation> violations) {
        return new ApiException(
                HttpServletResponse.SC_BAD_REQUEST,
                "Bad Request",
                "Request body validation failed with " + violations.size() + " violation(s)",
                "Тіло запиту не пройшло валідацію",
                violations
        );
    }

    public static ApiException notFound(String internalMessage, String userMessage) {
        return new ApiException(HttpServletResponse.SC_NOT_FOUND, "Not Found", internalMessage, userMessage, List.of());
    }

    public static ApiException methodNotAllowed(String method, String path) {
        return new ApiException(
                HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                "Method Not Allowed",
                "HTTP method " + method + " is not allowed for path " + path,
                "Метод " + method + " не підтримується для цього маршруту",
                List.of()
        );
    }

    public static ApiException unsupportedMediaType(String contentType) {
        return new ApiException(
                HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
                "Unsupported Media Type",
                "Unsupported Content-Type: " + contentType,
                "Очікується заголовок Content-Type: application/json",
                List.of()
        );
    }
}