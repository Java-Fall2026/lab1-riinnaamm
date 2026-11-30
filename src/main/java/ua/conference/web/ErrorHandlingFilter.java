package ua.conference.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.conference.exception.DuplicateIdentityException;

import java.io.IOException;

public class ErrorHandlingFilter implements Filter {
    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);
    private final JsonSupport json;

    public ErrorHandlingFilter(JsonSupport json) {
        this.json = json;
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;
        String path = request.getRequestURI();

        try {
            chain.doFilter(request, response);

            // Convert unmapped Jetty 404/405 responses (e.g., /api/unknown) to ApiError JSON
            if (!response.isCommitted()) {
                int status = response.getStatus();
                if (status == HttpServletResponse.SC_NOT_FOUND) {
                    json.write(response, 404, ApiError.of(404, "Not Found", "Маршрут не знайдено", path));
                } else if (status == HttpServletResponse.SC_METHOD_NOT_ALLOWED) {
                    json.write(response, 405, ApiError.of(405, "Method Not Allowed", "Метод не підтримується для цього маршруту", path));
                }
            }
        } catch (ApiException e) {
            ApiError error = new ApiError(
                    e.getStatus(),
                    e.getError(),
                    e.getUserMessage(),
                    path,
                    e.getViolations()
            );
            json.write(response, e.getStatus(), error);
        } catch (DuplicateIdentityException e) {
            ApiError error = ApiError.of(
                    HttpServletResponse.SC_CONFLICT,
                    "Conflict",
                    "Об'єкт із таким ідентифікатором уже існує",
                    path
            );
            json.write(response, HttpServletResponse.SC_CONFLICT, error);
        } catch (IllegalArgumentException e) {
            ApiError error = ApiError.of(
                    HttpServletResponse.SC_BAD_REQUEST,
                    "Bad Request",
                    "Некоректний запит або параметри",
                    path
            );
            json.write(response, HttpServletResponse.SC_BAD_REQUEST, error);
        } catch (Exception e) {
            log.error("Unhandled server error while processing {} {}", request.getMethod(), path, e);
            ApiError error = ApiError.of(
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Internal Server Error",
                    "Внутрішня помилка сервера",
                    path
            );
            json.write(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, error);
        }
    }
}