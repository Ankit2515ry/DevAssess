package dev.devassess.platform.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The first contract tests (design 05 §14). Each event type has a JSON Schema, and the record that
 * writes and reads the event must match it. Whoever changes one without the other breaks the build,
 * not the service on the other side of Kafka.
 */
class EventContractTest {

    private final JsonMapper json = new JsonMapper();

    static Stream<Class<?>> events() throws IOException {
        try (var files = Files.list(Path.of("target/classes/dev/devassess/platform/events"))) {
            return files.map(f -> f.getFileName().toString()).filter(n -> n.matches("\\w+V\\d+\\.class")).sorted()
                    .<Class<?>>map(n -> {
                        try {
                            return Class.forName("dev.devassess.platform.events." + n.replace(".class", ""));
                        } catch (ClassNotFoundException e) {
                            throw new IllegalStateException(e);
                        }
                    }).filter(Class::isRecord).toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("events")
    void recordAndSchemaMatch(Class<?> event) throws Exception {
        JsonNode schema = json.readTree(text(event));
        assertThat(names(schema.get("properties"))).containsExactly(
                Arrays.stream(event.getRecordComponents()).map(RecordComponent::getName).toArray(String[]::new));

        Object example = example(event);
        String written = json.writeValueAsString(example);
        assertThat(validate(event, written)).as(written).isEmpty();
        assertThat(json.readValue(written, event)).isEqualTo(example);
        // A producer that forgets a required field is noticed
        ObjectNode broken = (ObjectNode) json.readTree(written);
        broken.remove(schema.get("required").get(0).asString());
        assertThat(validate(event, broken.toString())).isNotEmpty();
    }

    @Test
    void everySchemaBelongsToAnEvent() throws Exception {
        try (var files = Files.list(Path.of("src/main/resources/schemas"))) {
            assertThat(files.map(f -> f.getFileName().toString())).containsExactlyInAnyOrderElementsOf(
                    events().map(EventContractTest::file).toList());
        }
    }

    private static List<String> validate(Class<?> event, String data) throws IOException {
        Schema schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(text(event), InputFormat.JSON);
        return schema.validate(data, InputFormat.JSON).stream().map(Object::toString).toList();
    }

    /** SessionCreatedV1 has the schema SessionCreated.v1.json. */
    private static String file(Class<?> event) {
        return event.getSimpleName().replaceFirst("V(\\d+)$", ".v$1.json");
    }

    private static String text(Class<?> event) throws IOException {
        try (var in = EventContractTest.class.getResourceAsStream("/schemas/" + file(event))) {
            assertThat(in).as("schemas/" + file(event)).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String[] names(JsonNode node) {
        return node.propertyNames().toArray(String[]::new);
    }

    /** Fields that allow only certain words. */
    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("mode", "PRACTICE"),
            Map.entry("kind", "FINAL"), Map.entry("source", "USER"), Map.entry("phase", "build"),
            Map.entry("outcome", "COMPLETED"), Map.entry("status", "PASSED"),
            Map.entry("GradingJobRequestedV1.mode", "BLACK_BOX"), Map.entry("GradingCompletedV1.status", "PASSED"),
            Map.entry("ActivityRecordedV1.type", "EDIT"));

    private static Object example(Class<?> type) throws ReflectiveOperationException {
        RecordComponent[] parts = type.getRecordComponents();
        Object[] values = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            Class<?> outer = type.getEnclosingClass();
            String word = WORDS.get((outer == null ? "" : outer.getSimpleName() + ".") + parts[i].getName());
            if (type == ActivityRecordedV1.class && parts[i].getName().equals("source")) {
                word = "EDITOR";
            }
            values[i] = word != null ? word : value(parts[i].getName(), parts[i].getGenericType());
        }
        Class<?>[] types = Arrays.stream(parts).map(RecordComponent::getType).toArray(Class[]::new);
        return type.getDeclaredConstructor(types).newInstance(values);
    }

    private static Object value(String name, Type type) throws ReflectiveOperationException {
        if (type instanceof ParameterizedType list && list.getRawType() == List.class) {
            return List.of(value("", list.getActualTypeArguments()[0]));
        }
        if (type instanceof ParameterizedType map) {
            return map.getActualTypeArguments()[1] == String.class ? Map.of("title", "text") : Map.of("build", 12L);
        }
        if (type == String.class) {
            return name.toLowerCase().endsWith("sha256") ? "a".repeat(64) : "text";
        }
        if (type == UUID.class) {
            return UuidV7.create();
        }
        if (type == Instant.class) {
            return Instant.parse("2027-03-14T10:15:30.123Z");
        }
        if (type == BigDecimal.class) {
            return new BigDecimal("97.5");
        }
        if (type == int.class) {
            return 1;
        }
        if (type == long.class) {
            return 1L;
        }
        if (type == boolean.class || type == Boolean.class) {
            return true;
        }
        return example((Class<?>) type);
    }
}
