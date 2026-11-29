package ua.conference.storage;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.conference.exception.DuplicateIdentityException;
import ua.conference.repository.GenericRepository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class DataLoader {
    private static final Logger log = LoggerFactory.getLogger(DataLoader.class);
    private final Validator validator;

    public DataLoader() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        this.validator = factory.getValidator();
    }

    public <T> LoadResult loadInto(Path file, FileStorage<T> storage, GenericRepository<T> repository) {
        List<LoadResult.RejectedRecord> rejected = new ArrayList<>();
        List<T> items;

        try {
            items = storage.load(file);
        } catch (IOException | IllegalArgumentException e) {
            log.error("Failed to read data file '{}': {}", file, e.getMessage());
            rejected.add(new LoadResult.RejectedRecord(0, List.of("[FILE]: Cannot read file: " + e.getMessage())));
            return new LoadResult(0, 0, List.copyOf(rejected));
        }

        int addedCount = 0;
        for (int i = 0; i < items.size(); i++) {
            int recordNumber = i + 1;
            T item = items.get(i);

            if (item == null) {
                rejected.add(new LoadResult.RejectedRecord(recordNumber, List.of("[OBJECT]: Record is null")));
                log.warn("File '{}', record #{}: rejected because object is null", file, recordNumber);
                continue;
            }

            Set<ConstraintViolation<T>> violations = validator.validate(item);
            if (!violations.isEmpty()) {
                List<String> messages = new ArrayList<>();
                for (ConstraintViolation<T> v : violations) {
                    String field = v.getPropertyPath().toString();
                    if (field.isBlank()) {
                        field = item.getClass().getSimpleName();
                    }
                    String msg = v.getMessage();
                    messages.add("[" + field + "]: " + msg);
                    log.warn("File '{}', record #{} rejected -> field '{}': {}", file, recordNumber, field, msg);
                }
                rejected.add(new LoadResult.RejectedRecord(recordNumber, List.copyOf(messages)));
                continue;
            }

            try {
                repository.add(item);
                addedCount++;
            } catch (DuplicateIdentityException e) {
                rejected.add(new LoadResult.RejectedRecord(recordNumber, List.of("[identity]: " + e.getMessage())));
                log.warn("File '{}', record #{} rejected -> duplicate identity: {}", file, recordNumber, e.getMessage());
            }
        }

        log.info("Finished loading '{}': read={}, added={}, rejected={}",
                file, items.size(), addedCount, rejected.size());

        return new LoadResult(items.size(), addedCount, List.copyOf(rejected));
    }
}