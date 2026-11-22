package ua.conference.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import ua.conference.util.ConferenceUtils;

import java.util.Comparator;
import java.util.Objects;

public class Venue implements Comparable<Venue> {

    @NotBlank(message = "Код локації не може бути порожнім")
    @Pattern(regexp = "^[A-Z0-9-]+$", message = "Код локації має містити лише великі латинські літери, цифри та дефіс")
    private String venueCode;

    @NotBlank(message = "Назва локації є обов'язковою")
    @Size(min = 3, max = 100, message = "Назва локації повинна містити від 3 до 100 символів")
    private String name;

    @Positive(message = "Місткість локації має бути більшою за 0")
    @Max(value = 50000, message = "Місткість локації не може перевищувати 50 000 місць")
    private int capacity;

    public Venue() {
    }

    @JsonCreator
    public Venue(
            @JsonProperty("venueCode") String venueCode,
            @JsonProperty("name") String name,
            @JsonProperty("capacity") int capacity
    ) {
        setVenueCode(venueCode);
        setName(name);
        setCapacity(capacity);
    }

    public static Venue of(String venueCode, String name, int capacity) {
        return new Venue(venueCode, name, capacity);
    }

    public String getVenueCode() {
        return venueCode;
    }

    public void setVenueCode(String venueCode) {
        this.venueCode = venueCode != null ? ConferenceUtils.normalizeString(venueCode) : null;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name != null ? ConferenceUtils.normalizeString(name) : null;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    @Override
    public int compareTo(Venue other) {
        if (other == null) {
            return 1;
        }
        return Comparator.comparing(Venue::getVenueCode, Comparator.nullsLast(String::compareTo))
                .compare(this, other);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Venue venue = (Venue) o;
        return Objects.equals(venueCode, venue.venueCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(venueCode);
    }

    @Override
    public String toString() {
        return "Venue{" +
                "venueCode='" + venueCode + '\'' +
                ", name='" + name + '\'' +
                ", capacity=" + capacity +
                '}';
    }
}