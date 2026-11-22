package ua.conference.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = DateRangeValidator.class)
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidDateRange {
    String message() default "Дата завершення події не може бути раніше дати початку";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}