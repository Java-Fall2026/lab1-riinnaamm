package ua.conference.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import ua.conference.model.Event;

public class DateRangeValidator implements ConstraintValidator<ValidDateRange, Event> {

    @Override
    public boolean isValid(Event event, ConstraintValidatorContext context) {
        if (event == null || event.startDate() == null || event.endDate() == null) {
            return true; // Nulls are handled by @NotNull on fields
        }
        return !event.endDate().isBefore(event.startDate());
    }
}