package ua.conference;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import ua.conference.config.AppConfig;
import ua.conference.model.Event;
import ua.conference.model.EventCategory;
import ua.conference.model.Venue;
import ua.conference.repository.VenueRepository;
import ua.conference.storage.DataLoader;
import ua.conference.storage.FileStorage;
import ua.conference.storage.LoadResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class Lab6StorageValidationTest {

    private static Validator validator;

    @BeforeAll
    static void initValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    @DisplayName("1. JSON storage: save and load return equal list")
    void testJsonSaveAndLoad(@TempDir Path tempDir) throws IOException {
        FileStorage<Venue> storage = new FileStorage<>(Venue.class);
        Path jsonFile = tempDir.resolve("venues.json");

        List<Venue> original = List.of(
                Venue.of("V-01", "Alpha Hall", 150),
                Venue.of("V-02", "Beta Arena", 500)
        );

        storage.save(jsonFile, original);
        List<Venue> loaded = storage.load(jsonFile);

        assertEquals(original, loaded);
    }

    @Test
    @DisplayName("2. YAML storage: save and load return equal list")
    void testYamlSaveAndLoad(@TempDir Path tempDir) throws IOException {
        FileStorage<Event> storage = new FileStorage<>(Event.class);
        Path yamlFile = tempDir.resolve("events.yaml");

        Venue venue = Venue.of("V-01", "Alpha Hall", 150);
        LocalDate start = LocalDate.now().plusDays(5);
        List<Event> original = List.of(
                new Event("EV-01", "Java Days", venue, EventCategory.TECH, start, start.plusDays(2))
        );

        storage.save(yamlFile, original);
        List<Event> loaded = storage.load(yamlFile);

        assertEquals(original, loaded);
    }

    @Test
    @DisplayName("3. Saved file writes dates as ISO strings rather than numeric arrays")
    void testDatesSerializedAsIsoStrings(@TempDir Path tempDir) throws IOException {
        FileStorage<Event> storage = new FileStorage<>(Event.class);
        Path jsonFile = tempDir.resolve("events.json");

        Venue venue = Venue.of("V-01", "Alpha Hall", 150);
        LocalDate start = LocalDate.of(2026, 12, 15);
        LocalDate end = LocalDate.of(2026, 12, 17);
        Event event = new Event("EV-01", "ISO Date Conf", venue, EventCategory.TECH, start, end);

        storage.save(jsonFile, List.of(event));
        String content = Files.readString(jsonFile);

        assertTrue(content.contains("\"2026-12-15\""));
        assertTrue(content.contains("\"2026-12-17\""));
        assertFalse(content.contains("[ 2026, 12, 15 ]"));
    }

    @Test
    @DisplayName("4. Unsupported file extension throws IllegalArgumentException")
    void testUnsupportedFileExtensionThrows(@TempDir Path tempDir) {
        FileStorage<Venue> storage = new FileStorage<>(Venue.class);
        Path txtFile = tempDir.resolve("venues.txt");

        assertThrows(IllegalArgumentException.class, () -> storage.load(txtFile));
        assertThrows(IllegalArgumentException.class, () -> storage.save(txtFile, List.of()));
    }

    @ParameterizedTest(name = "[{index}] {0} -> expected field ''{1}''")
    @MethodSource("provideInvalidVenues")
    @DisplayName("5a. Parameterized validation of Venue annotations (@NotBlank, @Pattern, @Size, @Positive, @Max)")
    void testStandardVenueAnnotations(String description, String expectedField, Venue invalidVenue) {
        Set<ConstraintViolation<Venue>> violations = validator.validate(invalidVenue);

        assertFalse(violations.isEmpty(), "Expected violation for: " + description);
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals(expectedField)));
    }

    static Stream<Arguments> provideInvalidVenues() {
        return Stream.of(
                Arguments.of("Null venueCode (@NotBlank)", "venueCode", Venue.of(null, "Valid Name", 100)),
                Arguments.of("Blank venueCode (@NotBlank)", "venueCode", Venue.of("   ", "Valid Name", 100)),
                Arguments.of("Invalid venueCode pattern (@Pattern)", "venueCode", Venue.of("bad_code", "Valid Name", 100)),
                Arguments.of("Null name (@NotBlank)", "name", Venue.of("V-01", null, 100)),
                Arguments.of("Short name (@Size)", "name", Venue.of("V-01", "AB", 100)),
                Arguments.of("Negative capacity (@Positive)", "capacity", Venue.of("V-01", "Valid Name", -5)),
                Arguments.of("Too large capacity (@Max)", "capacity", Venue.of("V-01", "Valid Name", 99999))
        );
    }

    @ParameterizedTest(name = "[{index}] {0} -> expected path ''{1}''")
    @MethodSource("provideInvalidEvents")
    @DisplayName("5b. Parameterized validation of Event annotations (@NotBlank, @Pattern, @Size, @NotNull, @FutureOrPresent, @ValidDateRange)")
    void testEventAnnotations(String description, String expectedPath, Event invalidEvent) {
        Set<ConstraintViolation<Event>> violations = validator.validate(invalidEvent);

        assertFalse(violations.isEmpty(), "Expected violation for: " + description);
        assertTrue(
                violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals(expectedPath)),
                () -> "Expected violation on path '" + expectedPath + "', but got: " + violations
        );
    }

    static Stream<Arguments> provideInvalidEvents() {
        Venue validVenue = Venue.of("V-01", "Valid Hall", 200);
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDate nextWeek = LocalDate.now().plusDays(7);

        return Stream.of(
                Arguments.of("Null eventCode (@NotBlank)", "eventCode",
                        new Event(null, "Valid Event", validVenue, EventCategory.TECH, tomorrow, nextWeek)),
                Arguments.of("Invalid eventCode (@Pattern)", "eventCode",
                        new Event("ev_01", "Valid Event", validVenue, EventCategory.TECH, tomorrow, nextWeek)),
                Arguments.of("Null title (@NotBlank)", "title",
                        new Event("EV-01", null, validVenue, EventCategory.TECH, tomorrow, nextWeek)),
                Arguments.of("Short title (@Size)", "title",
                        new Event("EV-01", "AI", validVenue, EventCategory.TECH, tomorrow, nextWeek)),
                Arguments.of("Null venue (@NotNull)", "venue",
                        new Event("EV-01", "Valid Event", null, EventCategory.TECH, tomorrow, nextWeek)),
                Arguments.of("Null category (@NotNull)", "category",
                        new Event("EV-01", "Valid Event", validVenue, null, tomorrow, nextWeek)),
                Arguments.of("Null startDate (@NotNull)", "startDate",
                        new Event("EV-01", "Valid Event", validVenue, EventCategory.TECH, null, nextWeek)),
                Arguments.of("Past startDate (@FutureOrPresent)", "startDate",
                        new Event("EV-01", "Valid Event", validVenue, EventCategory.TECH, LocalDate.now().minusDays(1), nextWeek)),
                Arguments.of("Null endDate (@NotNull)", "endDate",
                        new Event("EV-01", "Valid Event", validVenue, EventCategory.TECH, tomorrow, null)),
                Arguments.of("EndDate before startDate (@ValidDateRange)", "",
                        new Event("EV-01", "Valid Event", validVenue, EventCategory.TECH, nextWeek, tomorrow))
        );
    }

    @Test
    @DisplayName("6. Custom @ValidDateRange annotation passes valid dates and rejects endDate < startDate")
    void testCustomDateRangeAnnotation() {
        Venue venue = Venue.of("V-01", "Valid Hall", 200);
        LocalDate start = LocalDate.now().plusDays(10);

        Event validEvent = new Event("EV-01", "Valid Event", venue, EventCategory.TECH, start, start.plusDays(1));
        assertTrue(validator.validate(validEvent).isEmpty());

        Event invalidEvent = new Event("EV-02", "Invalid Event", venue, EventCategory.TECH, start, start.minusDays(1));
        Set<ConstraintViolation<Event>> violations = validator.validate(invalidEvent);
        assertFalse(violations.isEmpty());
    }

    @Test
    @DisplayName("7. DataLoader counts rejected records (1 RejectedRecord per invalid record with all violations)")
    void testDataLoaderRejectsInvalidRecords(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("mixed_venues.json");
        String json = """
                [
                  { "venueCode": "V-01", "name": "Valid Hall", "capacity": 200 },
                  { "venueCode": "bad", "name": "Bad Code", "capacity": 200 },
                  { "venueCode": "V-02", "name": "No", "capacity": -10 }
                ]
                """;
        Files.writeString(file, json);

        VenueRepository repo = new VenueRepository();
        DataLoader loader = new DataLoader();
        LoadResult result = loader.loadInto(file, new FileStorage<>(Venue.class), repo);

        assertEquals(3, result.totalRead());
        assertEquals(1, result.addedCount());
        assertEquals(1, repo.size());
        assertEquals(2, result.rejectedCount());
        assertEquals(2, result.rejected().size());
        assertEquals(2, result.rejected().get(1).violations().size());
    }

    @Test
    @DisplayName("8. DataLoader catches duplicate identity and puts it into rejected list instead of throwing")
    void testDataLoaderRejectsDuplicates(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("dup_venues.json");
        String json = """
                [
                  { "venueCode": "V-01", "name": "First Hall", "capacity": 200 },
                  { "venueCode": "V-01", "name": "Duplicate Hall", "capacity": 300 }
                ]
                """;
        Files.writeString(file, json);

        VenueRepository repo = new VenueRepository();
        DataLoader loader = new DataLoader();
        LoadResult result = loader.loadInto(file, new FileStorage<>(Venue.class), repo);

        assertEquals(2, result.totalRead());
        assertEquals(1, result.addedCount());
        assertEquals(1, result.rejectedCount());
        assertTrue(result.rejected().get(0).violations().get(0).contains("[identity]"));
    }

    @Test
    @DisplayName("9. Syntactically broken or missing file does not crash DataLoader")
    void testBrokenAndMissingFilesDoNotCrash(@TempDir Path tempDir) throws IOException {
        Path brokenFile = tempDir.resolve("broken.json");
        Files.writeString(brokenFile, "{ broken json [");
        Path missingFile = tempDir.resolve("does_not_exist.yaml");

        VenueRepository repo = new VenueRepository();
        FileStorage<Venue> storage = new FileStorage<>(Venue.class);
        DataLoader loader = new DataLoader();

        LoadResult brokenRes = loader.loadInto(brokenFile, storage, repo);
        assertEquals(0, brokenRes.addedCount());
        assertEquals(1, brokenRes.rejectedCount());

        LoadResult missingRes = loader.loadInto(missingFile, storage, repo);
        assertEquals(0, missingRes.addedCount());
        assertEquals(1, missingRes.rejectedCount());
    }

    @Test
    @DisplayName("10. Missing key in AppConfig throws exception containing the key name")
    void testMissingPropertyKeyThrowsWithKeyName() {
        AppConfig config = new AppConfig("app.properties");
        String missingKey = "non.existent.config.key";

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> config.getRequiredProperty(missingKey)
        );
        assertTrue(ex.getMessage().contains(missingKey));
    }
}