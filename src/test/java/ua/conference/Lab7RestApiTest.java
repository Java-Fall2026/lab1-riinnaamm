package ua.conference;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.conference.model.Event;
import ua.conference.model.EventCategory;
import ua.conference.model.Venue;
import ua.conference.repository.EventRepository;
import ua.conference.repository.VenueRepository;
import ua.conference.storage.ObjectMapperFactory;
import ua.conference.web.ApiError;
import ua.conference.web.ApiServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class Lab7RestApiTest {

    private VenueRepository venueRepo;
    private EventRepository eventRepo;
    private ApiServer server;
    private HttpClient client;
    private ObjectMapper mapper;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        venueRepo = new VenueRepository();
        eventRepo = new EventRepository();

        Venue v1 = Venue.of("V-101", "Alpha Hall", 150);
        Venue v2 = Venue.of("V-102", "Beta Arena", 500);
        Venue v3 = Venue.of("V-103", "Gamma Room", 80);
        venueRepo.addAll(List.of(v1, v2, v3));

        LocalDate tomorrow = LocalDate.now().plusDays(1);
        eventRepo.add(new Event("EV-101", "Java Conference", v1, EventCategory.TECH, tomorrow, tomorrow.plusDays(2)));
        eventRepo.add(new Event("EV-102", "Science Meetup", v2, EventCategory.SCIENCE, tomorrow.plusDays(5), tomorrow.plusDays(6)));

        server = new ApiServer(0, venueRepo, eventRepo);
        server.start();
        baseUrl = "http://localhost:" + server.port();

        client = HttpClient.newHttpClient();
        mapper = ObjectMapperFactory.createJsonMapper();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @DisplayName("1. GET collection returns 200, JSON array of expected size, and UTF-8 Content-Type")
    void testGetCollection() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(200, resp.statusCode());
        String contentType = resp.headers().firstValue("Content-Type").orElse("");
        assertTrue(contentType.contains("application/json"));
        assertTrue(contentType.toLowerCase().contains("charset=utf-8"));

        List<Venue> venues = mapper.readValue(resp.body(), new TypeReference<>() {});
        assertEquals(3, venues.size());
    }

    @Test
    @DisplayName("2. GET by identity returns 200 for existing item and 404 ApiError for missing item")
    void testGetByIdFoundAndNotFound() throws Exception {
        HttpRequest foundReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-101")).GET().build();
        HttpResponse<String> foundResp = client.send(foundReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, foundResp.statusCode());
        Venue venue = mapper.readValue(foundResp.body(), Venue.class);
        assertEquals("Alpha Hall", venue.getName());

        HttpRequest missingReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/UNKNOWN-99")).GET().build();
        HttpResponse<String> missingResp = client.send(missingReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, missingResp.statusCode());
        ApiError error = mapper.readValue(missingResp.body(), ApiError.class);
        assertEquals(404, error.status());
        assertEquals("Not Found", error.error());
        assertTrue(error.violations().isEmpty());
    }

    @Test
    @DisplayName("3. POST valid object returns 201, Location header, and GET at Location returns the object")
    void testPostValidAndFollowLocation() throws Exception {
        String body = """
                { "venueCode": "V-200", "name": "Grand Auditorium", "capacity": 1200 }
                """;
        HttpRequest postReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(201, postResp.statusCode());
        String location = postResp.headers().firstValue("Location").orElse("");
        assertEquals("/api/venues/V-200", location);

        HttpRequest getReq = HttpRequest.newBuilder(URI.create(baseUrl + location)).GET().build();
        HttpResponse<String> getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, getResp.statusCode());
        Venue created = mapper.readValue(getResp.body(), Venue.class);
        assertEquals("Grand Auditorium", created.getName());
        assertEquals(4, venueRepo.size());
    }

    @Test
    @DisplayName("4. POST invalid Event returns 400 with all violations including custom @ValidDateRange")
    void testPostInvalidEventReturnsAllViolations() throws Exception {
        int initialSize = eventRepo.size();
        LocalDate start = LocalDate.now().plusDays(10);
        LocalDate endBeforeStart = LocalDate.now().plusDays(5);

        String invalidEventJson = """
                {
                  "eventCode": "bad_code",
                  "title": "No",
                  "venue": { "venueCode": "V-101", "name": "Alpha Hall", "capacity": 150 },
                  "category": "TECH",
                  "startDate": "%s",
                  "endDate": "%s"
                }
                """.formatted(start, endBeforeStart);

        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/events"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(invalidEventJson))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());

        ApiError error = mapper.readValue(resp.body(), ApiError.class);
        assertEquals(400, error.status());
        assertEquals(3, error.violations().size());
        assertTrue(error.violations().stream().anyMatch(v -> v.field().equals("Event")));
        assertEquals(initialSize, eventRepo.size());
    }

    @Test
    @DisplayName("5. POST duplicate identity returns 409 Conflict and does not change repository size")
    void testPostDuplicateReturns409() throws Exception {
        int initialSize = venueRepo.size();
        String dupJson = """
                { "venueCode": "V-101", "name": "Duplicate Hall", "capacity": 300 }
                """;
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(dupJson))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(409, resp.statusCode());
        ApiError error = mapper.readValue(resp.body(), ApiError.class);
        assertEquals("Conflict", error.error());
        assertEquals(initialSize, venueRepo.size());
    }

    @Test
    @DisplayName("6. POST syntactically malformed JSON returns 400 Bad Request, not 500")
    void testPostMalformedJsonReturns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{ broken json ["))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
        ApiError error = mapper.readValue(resp.body(), ApiError.class);
        assertEquals(400, error.status());
    }

    @Test
    @DisplayName("7. POST with Content-Type text/plain returns 415 Unsupported Media Type")
    void testPostWrongContentTypeReturns415() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("plain text"))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(415, resp.statusCode());
        ApiError error = mapper.readValue(resp.body(), ApiError.class);
        assertEquals("Unsupported Media Type", error.error());
    }

    @Test
    @DisplayName("8. PUT updates existing item (200), returns 404 for missing, and 400 for mismatched identity")
    void testPutScenarios() throws Exception {

        String validUpdate = """
                { "venueCode": "V-101", "name": "Alpha Hall Updated", "capacity": 250 }
                """;
        HttpRequest okReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-101"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(validUpdate))
                .build();
        HttpResponse<String> okResp = client.send(okReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, okResp.statusCode());
        assertEquals("Alpha Hall Updated", venueRepo.findByIdentity("V-101").orElseThrow().getName());

        String missingUpdate = """
                { "venueCode": "V-999", "name": "Ghost Hall", "capacity": 100 }
                """;
        HttpRequest missingReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-999"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(missingUpdate))
                .build();
        assertEquals(404, client.send(missingReq, HttpResponse.BodyHandlers.ofString()).statusCode());

        String mismatchUpdate = """
                { "venueCode": "V-102", "name": "Wrong ID", "capacity": 100 }
                """;
        HttpRequest mismatchReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-101"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(mismatchUpdate))
                .build();
        assertEquals(400, client.send(mismatchReq, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    @DisplayName("9. DELETE removes item with 204 and subsequent GET returns 404")
    void testDeleteReturns204Then404() throws Exception {
        HttpRequest delReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-103")).DELETE().build();
        HttpResponse<String> delResp = client.send(delReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(204, delResp.statusCode());
        assertTrue(delResp.body().isEmpty());

        HttpRequest getReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-103")).GET().build();
        assertEquals(404, client.send(getReq, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    @DisplayName("10. Unsupported HTTP method returns 405 Method Not Allowed in ApiError format")
    void testMethodNotAllowedReturns405ApiError() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues")).DELETE().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(405, resp.statusCode());
        ApiError error = mapper.readValue(resp.body(), ApiError.class);
        assertEquals(405, error.status());
        assertEquals("Method Not Allowed", error.error());
    }

    @Test
    @DisplayName("11. Sorting with order=ASC and order=DESC returns mutually reversed lists; unknown sort returns 400")
    void testSortingAscDescAndInvalidSort() throws Exception {
        HttpRequest ascReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues?sort=capacity&order=ASC")).GET().build();
        List<Venue> ascList = mapper.readValue(
                client.send(ascReq, HttpResponse.BodyHandlers.ofString()).body(),
                new TypeReference<>() {}
        );

        HttpRequest descReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues?sort=capacity&order=DESC")).GET().build();
        List<Venue> descList = mapper.readValue(
                client.send(descReq, HttpResponse.BodyHandlers.ofString()).body(),
                new TypeReference<>() {}
        );

        List<Venue> reversedDesc = new ArrayList<>(descList);
        Collections.reverse(reversedDesc);
        assertEquals(ascList, reversedDesc);

        HttpRequest badSortReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues?sort=unknownField")).GET().build();
        assertEquals(400, client.send(badSortReq, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    @DisplayName("12. Range filter combined with pagination returns expected subset")
    void testRangeFilterAndPagination() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(
                URI.create(baseUrl + "/api/venues?minCapacity=100&maxCapacity=600&sort=capacity&order=ASC&limit=1&offset=1")
        ).GET().build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        List<Venue> subset = mapper.readValue(resp.body(), new TypeReference<>() {});
        assertEquals(1, subset.size());
        assertEquals("V-102", subset.get(0).getVenueCode());
    }

    @Test
    @DisplayName("13. Ukrainian Cyrillic text survives POST and subsequent GET without corruption")
    void testUkrainianTextPreserved() throws Exception {
        String ukrainianJson = """
                { "venueCode": "V-UA1", "name": "Велика Конференц-Зала Київ", "capacity": 450 }
                """;
        HttpRequest postReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(ukrainianJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> postResp = client.send(postReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(201, postResp.statusCode());

        HttpRequest getReq = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues/V-UA1")).GET().build();
        HttpResponse<String> getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        Venue fetched = mapper.readValue(getResp.body(), Venue.class);
        assertEquals("Велика Конференц-Зала Київ", fetched.getName());
    }

    @Test
    @DisplayName("14. Concurrent POST requests with identical identity produce exactly one 201 and the rest 409")
    void testConcurrentPostWithSameIdentity() throws Exception {
        int threads = 8;
        String payload = """
                { "venueCode": "V-RACE", "name": "Concurrent Hall", "capacity": 300 }
                """;

        List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/venues"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            futures.add(client.sendAsync(req, HttpResponse.BodyHandlers.ofString()));
        }

        List<Integer> statuses = futures.stream()
                .map(CompletableFuture::join)
                .map(HttpResponse::statusCode)
                .toList();

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        long conflictCount = statuses.stream().filter(s -> s == 409).count();

        assertEquals(1, createdCount);
        assertEquals(threads - 1, conflictCount);
        assertTrue(venueRepo.findByIdentity("V-RACE").isPresent());
    }

    @Test
    @DisplayName("15. Aggregation endpoint /api/events/stats returns category counts")
    void testEventsStatsEndpoint() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/events/stats")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, resp.statusCode());
        Map<String, Object> stats = mapper.readValue(resp.body(), new TypeReference<>() {});
        assertEquals(2, stats.get("totalEvents"));
        assertNotNull(stats.get("countByCategory"));
    }
}