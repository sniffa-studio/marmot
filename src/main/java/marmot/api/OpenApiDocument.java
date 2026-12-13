package marmot.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;

final class OpenApiDocument {
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    private OpenApiDocument() {}

    static JsonNode parse(byte[] yaml) {
        try {
            return YAML.readTree(yaml);
        } catch (IOException e) {
            throw new IllegalStateException("the OpenAPI document is not valid YAML", e);
        }
    }

    static byte[] json(byte[] yaml) {
        try {
            return new ObjectMapper().writeValueAsBytes(parse(yaml));
        } catch (IOException e) {
            throw new IllegalStateException("could not turn the OpenAPI document into JSON", e);
        }
    }
}
