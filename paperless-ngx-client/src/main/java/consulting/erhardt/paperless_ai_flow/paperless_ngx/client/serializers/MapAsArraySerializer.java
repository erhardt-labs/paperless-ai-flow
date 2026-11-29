package consulting.erhardt.paperless_ai_flow.paperless_ngx.client.serializers;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

import java.util.Map;

public class MapAsArraySerializer extends ValueSerializer<Map<Integer, String>> {

  @Override
  public void serialize(Map<Integer, String> value, JsonGenerator gen, SerializationContext serializers) {
    gen.writeStartArray();
    for (var entry : value.entrySet()) {
      gen.writeStartObject();
      gen.writeNumberProperty("field", entry.getKey());
      gen.writeStringProperty("value", entry.getValue());
      gen.writeEndObject();
    }
    gen.writeEndArray();
  }
}


