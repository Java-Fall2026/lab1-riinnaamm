package ua.conference.storage;

import java.util.List;

public record LoadResult(
        int totalRead,
        int addedCount,
        List<RejectedRecord> rejected
) {
    public int rejectedCount() {
        return rejected.size();
    }

    public record RejectedRecord(int recordIndex, List<String> violations) {
        @Override
        public String toString() {
            return "Запис #" + recordIndex + " -> " + String.join("; ", violations);
        }
    }
}