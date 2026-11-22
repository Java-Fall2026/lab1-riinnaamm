package ua.conference.storage;

import java.nio.file.Path;

public enum DataFormat {
    JSON,
    YAML;

    public static DataFormat fromPath(Path path) {
        if (path == null || path.getFileName() == null) {
            throw new IllegalArgumentException("File path cannot be null");
        }
        String fileName = path.getFileName().toString().toLowerCase();
        if (fileName.endsWith(".json")) {
            return JSON;
        }
        if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
            return YAML;
        }
        throw new IllegalArgumentException("Unsupported file extension for file: " + fileName);
    }
}