package ua.conference.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.conference.model.Venue;
import ua.conference.repository.SortOrder;
import ua.conference.repository.VenueRepository;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class VenueServlet extends HttpServlet {
    private static final String BASE_PATH = "/api/venues";
    private static final Set<String> ALLOWED_PARAMS = Set.of(
            "name", "minCapacity", "maxCapacity", "sort", "order", "limit", "offset"
    );
    private static final Map<String, Comparator<Venue>> COMPARATORS = Map.of(
            "venueCode", Comparator.comparing(Venue::getVenueCode, Comparator.nullsLast(String::compareTo)),
            "name", Comparator.comparing(Venue::getName, Comparator.nullsLast(String::compareTo)),
            "capacity", Comparator.comparingInt(Venue::getCapacity)
    );

    private final VenueRepository repository;
    private final JsonSupport json;

    public VenueServlet(VenueRepository repository, JsonSupport json) {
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

        Venue created = json.readValid(req, Venue.class);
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

        Venue updated = json.readValid(req, Venue.class);
        String bodyIdentity = repository.identityOf(updated);
        if (!route.id().equals(bodyIdentity)) {
            throw ApiException.badRequest(
                    "Path id '" + route.id() + "' does not match body venueCode '" + bodyIdentity + "'",
                    "Ідентифікатор у тілі запиту не збігається зі шляхом"
            );
        }

        if (!repository.replace(updated)) {
            throw ApiException.notFound(
                    "Venue with id '" + route.id() + "' not found for update",
                    "Локацію з кодом '" + route.id() + "' не знайдено"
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
                    "Venue with id '" + route.id() + "' not found for deletion",
                    "Локацію з кодом '" + route.id() + "' не знайдено"
            );
        }

        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private void handleGetById(String id, HttpServletResponse resp) throws IOException {
        Venue venue = repository.findByIdentity(id)
                .orElseThrow(() -> ApiException.notFound(
                        "Venue with id '" + id + "' not found",
                        "Локацію з кодом '" + id + "' не знайдено"
                ));
        json.write(resp, HttpServletResponse.SC_OK, venue);
    }

    private void handleGetStats(HttpServletResponse resp) throws IOException {
        Map<String, Object> stats = Map.of(
                "totalVenues", repository.size(),
                "averageCapacity", repository.getAverageCapacity()
        );
        json.write(resp, HttpServletResponse.SC_OK, stats);
    }

    private void handleGetCollection(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        validateAllowedParameters(req);

        String nameFilter = req.getParameter("name");
        Integer minCapacity = parseOptionalInt(req.getParameter("minCapacity"), "minCapacity", 0);
        Integer maxCapacity = parseOptionalInt(req.getParameter("maxCapacity"), "maxCapacity", 0);
        if (minCapacity != null && maxCapacity != null && minCapacity > maxCapacity) {
            throw ApiException.badRequest("minCapacity > maxCapacity", "Параметр minCapacity не може перевищувати maxCapacity");
        }

        String sortField = req.getParameter("sort");
        SortOrder sortOrder = parseSortOrder(req.getParameter("order"));
        Integer limit = parseOptionalInt(req.getParameter("limit"), "limit", 1);
        Integer offset = parseOptionalInt(req.getParameter("offset"), "offset", 0);

        List<Venue> result;
        if (sortField != null) {
            Comparator<Venue> comparator = COMPARATORS.get(sortField);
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

        if (nameFilter != null && !nameFilter.isBlank()) {
            Set<Venue> matchedByName = Set.copyOf(repository.findByNameContaining(nameFilter));
            result = result.stream().filter(matchedByName::contains).toList();
        }

        if (minCapacity != null || maxCapacity != null) {
            int min = minCapacity != null ? minCapacity : 0;
            int max = maxCapacity != null ? maxCapacity : Integer.MAX_VALUE;
            Set<Venue> matchedByRange = Set.copyOf(repository.findByCapacityRange(min, max));
            result = result.stream().filter(matchedByRange::contains).toList();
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