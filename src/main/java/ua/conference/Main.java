package ua.conference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.conference.config.AppConfig;
import ua.conference.model.Event;
import ua.conference.model.Venue;
import ua.conference.repository.EventRepository;
import ua.conference.repository.VenueRepository;
import ua.conference.storage.DataLoader;
import ua.conference.storage.FileStorage;
import ua.conference.storage.LoadResult;
import ua.conference.web.ApiServer;

import java.io.IOException;
import java.nio.file.Path;

public class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) throws Exception {
        AppConfig config = new AppConfig("app.properties");
        int serverPort = config.getInt("server.port");
        Path venuesPath = config.getPath("data.venues.path");
        Path eventsPath = config.getPath("data.events.path");
        Path savedVenuesPath = config.getPath("data.venues.saved.path");
        Path savedEventsPath = config.getPath("data.events.saved.path");

        VenueRepository venueRepository = new VenueRepository();
        EventRepository eventRepository = new EventRepository();

        FileStorage<Venue> venueStorage = new FileStorage<>(Venue.class);
        FileStorage<Event> eventStorage = new FileStorage<>(Event.class);
        DataLoader dataLoader = new DataLoader();

        LoadResult venueResult = dataLoader.loadInto(venuesPath, venueStorage, venueRepository);
        printLoadSummary("VenueRepository", venueResult);

        LoadResult eventResult = dataLoader.loadInto(eventsPath, eventStorage, eventRepository);
        printLoadSummary("EventRepository", eventResult);

        ApiServer server = new ApiServer(serverPort, venueRepository, eventRepository);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\nЗупинка сервера та збереження стану репозиторіїв...");
            try {
                server.stop();
            } catch (Exception e) {
                log.error("Помилка під час зупинки сервера: {}", e.getMessage());
            }
            try {
                venueStorage.save(savedVenuesPath, venueRepository.findAll());
                eventStorage.save(savedEventsPath, eventRepository.findAll());
                System.out.println("Дані збережено у '" + savedVenuesPath + "' та '" + savedEventsPath + "'.");
            } catch (IOException e) {
                log.error("Помилка збереження репозиторіїв при завершенні роботи: {}", e.getMessage());
            }
        }, "api-shutdown-hook"));

        server.start();
        System.out.println("REST API сервер запущено: http://localhost:" + server.port());
        System.out.println("Доступні ендпоінти: /api/venues та /api/events (натисніть Ctrl+C для зупинки)");
    }

    private static void printLoadSummary(String label, LoadResult result) {
        System.out.printf("[%s] Прочитано: %d | Додано: %d | Відкинуто: %d%n",
                label, result.totalRead(), result.addedCount(), result.rejected().size());
        if (!result.rejected().isEmpty()) {
            for (LoadResult.RejectedRecord rejected : result.rejected()) {
                System.out.println("  - " + rejected);
            }
        }
    }
}