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

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        System.out.println(" 1. Читання конфігурації з app.properties ");
        AppConfig config = new AppConfig("app.properties");
        Path venuesPath = config.getPath("data.venues.path");
        Path eventsPath = config.getPath("data.events.path");
        Path brokenPath = config.getPath("data.broken.path");
        Path savedVenuesPath = config.getPath("data.venues.saved.path");

        System.out.println("Шлях до локацій: " + venuesPath);
        System.out.println("Шлях до подій: " + eventsPath);
        System.out.println("Шлях до пошкодженого файлу: " + brokenPath);

        VenueRepository venueRepository = new VenueRepository();
        EventRepository eventRepository = new EventRepository();

        FileStorage<Venue> venueStorage = new FileStorage<>(Venue.class);
        FileStorage<Event> eventStorage = new FileStorage<>(Event.class);
        DataLoader dataLoader = new DataLoader();

        System.out.println("\n 2. Завантаження локацій із валідацією та відбраковкою");
        LoadResult venueResult = dataLoader.loadInto(venuesPath, venueStorage, venueRepository);
        printLoadSummary("VenueRepository", venueResult);

        System.out.println("\n 3. Завантаження подій із валідацією та відбраковкою");
        LoadResult eventResult = dataLoader.loadInto(eventsPath, eventStorage, eventRepository);
        printLoadSummary("EventRepository", eventResult);

        System.out.println("\n 4. Спроба завантажити broken.json ===");
        LoadResult brokenResult = dataLoader.loadInto(brokenPath, venueStorage, venueRepository);
        printLoadSummary("BrokenJSON", brokenResult);

        System.out.println("\n 5. Зміна вмісту репозиторію та збереження у новий файл");
        venueRepository.add(Venue.of("V-900", "Newly Added VIP Hall", 750));
        System.out.println("Додано нову локацію V-900. Поточний розмір репозиторію: " + venueRepository.size());

        try {
            venueStorage.save(savedVenuesPath, venueRepository.findAll());
            System.out.println("Збережено оновлений список локацій у файл: " + savedVenuesPath);

            System.out.println("\n 6. Повторне завантаження збереженого файлу");
            List<Venue> reloadedVenues = venueStorage.load(savedVenuesPath);
            System.out.println("Завантажено записів зі збереженого файлу: " + reloadedVenues.size());
            System.out.println("Вміст повністю збігається з репозиторієм: " + venueRepository.findAll().equals(reloadedVenues));
        } catch (IOException e) {
            log.error("Помилка при збереженні або повторному читанні файлу: {}", e.getMessage());
        }
    }

    private static void printLoadSummary(String label, LoadResult result) {
        System.out.printf("[%s] Прочитано: %d | Додано: %d | Відкинуто: %d%n",
                label, result.totalRead(), result.addedCount(), result.rejected().size());
        if (!result.rejected().isEmpty()) {
            System.out.println("Відкинуті записи:");
            for (LoadResult.RejectedRecord rejected : result.rejected()) {
                System.out.println("  - " + rejected);
            }
        }
    }
}