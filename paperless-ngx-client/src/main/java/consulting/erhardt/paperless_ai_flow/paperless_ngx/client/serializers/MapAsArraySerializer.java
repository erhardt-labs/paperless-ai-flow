package consulting.erhardt.paperless_ai_flow.paperless_ngx.client.serializers;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

import java.util.Map;
import java.util.List;

public class MapAsArraySerializer extends ValueSerializer<Map<Integer, ?>> {

  @Override
  public void serialize(Map<Integer, ?> value, JsonGenerator gen, SerializationContext serializers) {
    gen.writeStartArray();
    for (var entry : value.entrySet()) {
      gen.writeStartObject();
      gen.writeNumberProperty("field", entry.getKey());
      if (entry.getValue() == null) {
        gen.writeNullProperty("value");
      } else if (entry.getValue() instanceof Boolean booleanValue) {
        gen.writeBooleanProperty("value", booleanValue);
      } else if (entry.getValue() instanceof String stringValue) {
        gen.writeStringProperty("value", stringValue);
      } else if (entry.getValue() instanceof List<?> ids) {
        gen.writeName("value");
        gen.writeStartArray();
        for (var id : ids) {
          if (!(id instanceof Integer documentId)) {
            throw new IllegalArgumentException("Unsupported custom field value for field ID " + entry.getKey());
          }
          gen.writeNumber(documentId);
        }
        gen.writeEndArray();
      } else {
        throw new IllegalArgumentException("Unsupported custom field value for field ID " + entry.getKey());
      }
      gen.writeEndObject();
    }
    gen.writeEndArray();
  }
}


