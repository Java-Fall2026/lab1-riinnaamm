package ua.conference.storage;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class FileStorage<T> {
    private final Class<T> type;
    private final ObjectMapper jsonMapper;
    private final ObjectMapper yamlMapper;

    public FileStorage(Class<T> type) {
        if (type == null) {
            throw new IllegalArgumentException("Entity type cannot be null");
        }
        this.type = type;
        this.jsonMapper = createMapper(new ObjectMapper());
        this.yamlMapper = createMapper(new ObjectMapper(new YAMLFactory()));
    }

    private ObjectMapper createMapper(ObjectMapper mapper) {
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        return mapper;
    }

    private ObjectMapper mapperFor(Path file) {
        DataFormat format = DataFormat.fromPath(file);
        return switch (format) {
            case JSON -> jsonMapper;
            case YAML -> yamlMapper;
        };
    }

    public List<T> load(Path file) throws IOException {
        ObjectMapper mapper = mapperFor(file);
        if (!Files.exists(file)) {
            throw new IOException("File does not exist: " + file);
        }
        JavaType listType = mapper.getTypeFactory().constructCollectionType(List.class, type);
        List<T> result = mapper.readValue(file.toFile(), listType);
        return result != null ? result : List.of();
    }

    public void save(Path file, List<T> items) throws IOException {
        ObjectMapper mapper = mapperFor(file);
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        mapper.writeValue(file.toFile(), items);
    }
}