package ua.conference.storage;

import java.util.List;

public record LoadResult(
        int totalRead,
        int addedCount,
        List<RejectedRecord> rejected
) {
    public record RejectedRecord(
            int recordNumber,
            String field,
            String reason
    ) {
        @Override
        public String toString() {
            return "Запис #" + recordNumber + " [" + field + "]: " + reason;
        }
    }
}