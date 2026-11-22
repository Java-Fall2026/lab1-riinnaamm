package ua.conference.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ua.conference.util.ConferenceUtils;
import ua.conference.validation.ValidDateRange;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.Objects;

@ValidDateRange
public record Event(
        @NotBlank(message = "Код події не може бути порожнім")
        @Pattern(regexp = "^[A-Z0-9-]+$", message = "Код події має містити лише великі латинські літери, цифри та дефіс")
        String eventCode,

        @NotBlank(message = "Назва події є обов'язковою")
        @Size(min = 3, max = 150, message = "Назва події має містити від 3 до 150 символів")
        String title,

        @NotNull(message = "Локація проведення події є обов'язковою")
        @Valid
        Venue venue,

        @NotNull(message = "Категорія події не може бути порожньою")
        EventCategory category,

        @NotNull(message = "Дата початку є обов'язковою")
        @FutureOrPresent(message = "Дата початку не може бути в минулому")
        LocalDate startDate,

        @NotNull(message = "Дата завершення є обов'язковою")
        LocalDate endDate
) implements Comparable<Event> {

    private static final Comparator<Event> NATURAL_ORDER_COMPARATOR =
            Comparator.comparing(Event::eventCode, Comparator.nullsLast(String::compareTo));

    public Event {
        eventCode = eventCode != null ? ConferenceUtils.normalizeString(eventCode) : null;
        title = title != null ? ConferenceUtils.normalizeString(title) : null;
    }

    @Override
    public int compareTo(Event other) {
        if (other == null) {
            return 1;
        }
        return NATURAL_ORDER_COMPARATOR.compare(this, other);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Event event)) return false;
        return Objects.equals(eventCode, event.eventCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eventCode);
    }
}