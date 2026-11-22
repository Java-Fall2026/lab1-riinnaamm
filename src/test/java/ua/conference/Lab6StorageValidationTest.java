package ua.conference;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest(name = "Invalid field ''{3}'' with code=''{0}'', name=''{1}'', cap={2}")
    @CsvSource({
            "'', Valid Name, 100, venueCode",
            "bad_code, Valid Name, 100, venueCode",
            "V-01, AB, 100, name",
            "V-01, Valid Name, -5, capacity",
            "V-01, Valid Name, 99999, capacity"
    })
    @DisplayName("5. Standard validation annotations catch invalid Venue field values")
    void testStandardVenueAnnotations(String code, String name, int capacity, String expectedField) {
        Venue invalidVenue = Venue.of(code, name, capacity);
        Set<ConstraintViolation<Venue>> violations = validator.validate(invalidVenue);

        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals(expectedField)));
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
    @DisplayName("7. DataLoader loads only valid items into repository and reports rejected count")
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
        // Record 2 has 1 violation (venueCode), Record 3 has 2 violations (name + capacity) -> 3 rejected entries
        assertEquals(3, result.rejected().size());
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
        assertEquals(1, result.rejected().size());
        assertEquals("identity", result.rejected().get(0).field());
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
        assertEquals(1, brokenRes.rejected().size());

        LoadResult missingRes = loader.loadInto(missingFile, storage, repo);
        assertEquals(0, missingRes.addedCount());
        assertEquals(1, missingRes.rejected().size());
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