package com.rolelens.api.support;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks that a schema file and the Java types that read the model's answer say the same thing. */
public final class SchemaAssertions {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private SchemaAssertions() {
    }

    /** The same fields on both sides, and the schema asks for all of them. */
    public static void assertSameFields(JsonNode objectSchema, Class<? extends Record> type) {
        List<String> fields = Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).toList();
        assertThat(objectSchema.path("properties").propertyNames()).containsExactlyInAnyOrderElementsOf(fields);
        assertThat(strings(objectSchema.path("required"))).containsExactlyInAnyOrderElementsOf(fields);
    }

    public static void assertSameValues(JsonNode schemaValues, Enum<?>[] constants) {
        List<String> values = Arrays.stream(constants).map(c -> MAPPER.valueToTree(c).asString()).toList();
        assertThat(strings(schemaValues)).containsExactlyInAnyOrderElementsOf(values);
    }

    private static List<String> strings(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }
}
