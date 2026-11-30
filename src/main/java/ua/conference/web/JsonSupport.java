package ua.conference.web;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

public class JsonSupport {
    private static final String JSON_MEDIA_TYPE = "application/json";
    private static final String JSON_CONTENT_TYPE_UTF8 = "application/json; charset=UTF-8";

    private final ObjectMapper mapper;
    private final Validator validator;

    public JsonSupport(ObjectMapper mapper, Validator validator) {
        if (mapper == null) {
            throw new IllegalArgumentException("ObjectMapper cannot be null");
        }
        if (validator == null) {
            throw new IllegalArgumentException("Validator cannot be null");
        }
        this.mapper = mapper;
        this.validator = validator;
    }

    public <T> T readValid(HttpServletRequest request, Class<T> type) throws IOException {
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase().startsWith(JSON_MEDIA_TYPE)) {
            throw ApiException.unsupportedMediaType(contentType);
        }

        byte[] bodyBytes = request.getInputStream().readAllBytes();
        if (bodyBytes.length == 0) {
            throw ApiException.badRequest("Request body is empty", "Тіло запиту не може бути порожнім");
        }

        T parsed;
        try {
            parsed = mapper.readValue(bodyBytes, type);
        } catch (ValueInstantiationException e) {
            throw ApiException.badRequest(
                    "Domain constructor rejected input: " + e.getOriginalMessage(),
                    "Некоректні дані у тілі запиту"
            );
        } catch (JacksonException e) {
            throw ApiException.badRequest(
                    "Malformed JSON or invalid field type: " + e.getOriginalMessage(),
                    "Некоректний формат JSON або невідповідний тип даних"
            );
        }

        if (parsed == null) {
            throw ApiException.badRequest("Parsed JSON object is null", "Тіло запиту не може бути null");
        }

        Set<ConstraintViolation<T>> violations = validator.validate(parsed);
        if (!violations.isEmpty()) {
            List<ApiError.Violation> errorDetails = violations.stream()
                    .map(v -> {
                        String field = v.getPropertyPath().toString();
                        if (field.isBlank()) {
                            field = type.getSimpleName();
                        }
                        return new ApiError.Violation(field, v.getMessage());
                    })
                    .toList();
            throw ApiException.validationFailed(errorDetails);
        }

        return parsed;
    }

    public <T> void write(HttpServletResponse response, int status, T body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(JSON_CONTENT_TYPE_UTF8);
        mapper.writeValue(response.getOutputStream(), body);
    }
}