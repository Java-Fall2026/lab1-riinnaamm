package ua.conference.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.conference.model.Event;
import ua.conference.repository.EventRepository;
import ua.conference.repository.SortOrder;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class EventServlet extends HttpServlet {
    private static final String BASE_PATH = "/api/events";
    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "title", "from", "to", "sort", "order", "limit", "offset"
    );
    private static final Map<String, Comparator<Event>> COMPARATORS = Map.of(
            "eventCode", Comparator.comparing(Event::eventCode, Comparator.nullsLast(String::compareTo)),
            "title", Comparator.comparing(Event::title, Comparator.nullsLast(String::compareTo)),
            "startDate", Comparator.comparing(Event::startDate, Comparator.nullsLast(Comparator.naturalOrder())),
            "endDate", Comparator.comparing(Event::endDate, Comparator.nullsLast(Comparator.naturalOrder()))
    );

    private final EventRepository repository;
    private final JsonSupport json;

    public EventServlet(EventRepository repository, JsonSupport json) {
        if (repository == null || json == null) {
            throw new IllegalArgumentException("Repository and JsonSupport cannot be null");
        }
        this.repository = repository;
        this.json = json;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        PathParser.ParsedPath route = PathParser.parse(req);
        switch (route.type()) {
            case COLLECTION -> handleGetCollection(req, resp);
            case STATS -> handleGetStats(resp);
            case ITEM -> handleGetById(route.id(), resp);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        PathParser.ParsedPath route = PathParser.parse(req);
        if (route.type() != PathParser.RouteType.COLLECTION) {
            throw ApiException.methodNotAllowed("POST", req.getRequestURI());
        }

        Event created = json.readValid(req, Event.class);
        repository.add(created);

        resp.setHeader("Location", BASE_PATH + "/" + repository.identityOf(created));
        json.write(resp, HttpServletResponse.SC_CREATED, created);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        PathParser.ParsedPath route = PathParser.parse(req);
        if (route.type() != PathParser.RouteType.ITEM) {
            throw ApiException.methodNotAllowed("PUT", req.getRequestURI());
        }

        Event updated = json.readValid(req, Event.class);
        String bodyIdentity = repository.identityOf(updated);
        if (!route.id().equals(bodyIdentity)) {
            throw ApiException.badRequest(
                    "Path id '" + route.id() + "' does not match body eventCode '" + bodyIdentity + "'",
                    "Ідентифікатор у тілі запиту не збігається зі шляхом"
            );
        }

        if (!repository.replace(updated)) {
            throw ApiException.notFound(
                    "Event with id '" + route.id() + "' not found for update",
                    "Подію з кодом '" + route.id() + "' не знайдено"
            );
        }

        json.write(resp, HttpServletResponse.SC_OK, updated);
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) {
        PathParser.ParsedPath route = PathParser.parse(req);
        if (route.type() != PathParser.RouteType.ITEM) {
            throw ApiException.methodNotAllowed("DELETE", req.getRequestURI());
        }

        if (!repository.removeByIdentity(route.id())) {
            throw ApiException.notFound(
                    "Event with id '" + route.id() + "' not found for deletion",
                    "Подію з кодом '" + route.id() + "' не знайдено"
            );
        }

        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private void handleGetById(String id, HttpServletResponse resp) throws IOException {
        Event event = repository.findByIdentity(id)
                .orElseThrow(() -> ApiException.notFound(
                        "Event with id '" + id + "' not found",
                        "Подію з кодом '" + id + "' не знайдено"
                ));
        json.write(resp, HttpServletResponse.SC_OK, event);
    }

    private void handleGetStats(HttpServletResponse resp) throws IOException {
        Map<String, Object> stats = Map.of(
                "totalEvents", repository.size(),
                "countByCategory", repository.countByCategory()
        );
        json.write(resp, HttpServletResponse.SC_OK, stats);
    }

    private void handleGetCollection(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        validateAllowedParameters(req);

        String titleFilter = req.getParameter("title");
        LocalDate fromDate = parseOptionalDate(req.getParameter("from"), "from");
        LocalDate toDate = parseOptionalDate(req.getParameter("to"), "to");
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw ApiException.badRequest("from > to", "Дата 'from' не може бути пізнішою за 'to'");
        }

        String sortField = req.getParameter("sort");
        SortOrder sortOrder = parseSortOrder(req.getParameter("order"));
        Integer limit = parseOptionalInt(req.getParameter("limit"), "limit", 1);
        Integer offset = parseOptionalInt(req.getParameter("offset"), "offset", 0);

        List<Event> result;
        if (sortField != null) {
            Comparator<Event> comparator = COMPARATORS.get(sortField);
            if (comparator == null) {
                throw ApiException.badRequest(
                        "Unknown sort field: " + sortField,
                        "Невідоме поле сортування '" + sortField + "'. Доступні: " + COMPARATORS.keySet()
                );
            }
            if (sortOrder == SortOrder.DESC) {
                comparator = comparator.reversed();
            }
            result = repository.findAllSorted(comparator);
        } else if (sortOrder != null) {
            result = repository.findAllSortedByIdentity(sortOrder);
        } else if (sortOrder != null) {
            result = repository.findAllSortedByIdentity(sortOrder);
        } else {
            result = repository.findAllSortedByIdentity(SortOrder.ASC);
        }

        if (titleFilter != null && !titleFilter.isBlank()) {
            Set<Event> matchedByTitle = Set.copyOf(repository.findByTitleContaining(titleFilter));
            result = result.stream().filter(matchedByTitle::contains).toList();
        }

        if (fromDate != null || toDate != null) {
            LocalDate effectiveFrom = fromDate != null ? fromDate : LocalDate.MIN;
            LocalDate effectiveTo = toDate != null ? toDate : LocalDate.MAX;
            Set<Event> matchedByDates = Set.copyOf(repository.findByDateRange(effectiveFrom, effectiveTo));
            result = result.stream().filter(matchedByDates::contains).toList();
        }

        if (offset != null && offset > 0) {
            result = result.stream().skip(offset).toList();
        }
        if (limit != null) {
            result = result.stream().limit(limit).toList();
        }

        json.write(resp, HttpServletResponse.SC_OK, result);
    }

    private void validateAllowedParameters(HttpServletRequest req) {
        for (String paramName : req.getParameterMap().keySet()) {
            if (!ALLOWED_PARAMS.contains(paramName)) {
                throw ApiException.badRequest(
                        "Unknown query parameter: " + paramName,
                        "Невідомий параметр запиту: '" + paramName + "'"
                );
            }
        }
    }

    private LocalDate parseOptionalDate(String rawDate, String paramName) {
        if (rawDate == null) {
            return null;
        }
        try {
            return LocalDate.parse(rawDate.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest(
                    "Invalid ISO date for " + paramName + ": " + rawDate,
                    "Параметр '" + paramName + "' має бути датою у форматі YYYY-MM-DD"
            );
        }
    }

    private SortOrder parseSortOrder(String rawOrder) {
        if (rawOrder == null) {
            return null;
        }
        try {
            return SortOrder.valueOf(rawOrder.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest(
                    "Invalid sort order: " + rawOrder,
                    "Некоректне значення параметра order: '" + rawOrder + "'. Очікується ASC або DESC"
            );
        }
    }

    private Integer parseOptionalInt(String rawValue, String paramName, int minAllowed) {
        if (rawValue == null) {
            return null;
        }
        try {
            int value = Integer.parseInt(rawValue.trim());
            if (value < minAllowed) {
                throw ApiException.badRequest(
                        paramName + " must be >= " + minAllowed,
                        "Параметр '" + paramName + "' має бути не меншим за " + minAllowed
                );
            }
            return value;
        } catch (NumberFormatException e) {
            throw ApiException.badRequest(
                    "Invalid integer for " + paramName + ": " + rawValue,
                    "Параметр '" + paramName + "' має бути цілим числом"
            );
        }
    }
}