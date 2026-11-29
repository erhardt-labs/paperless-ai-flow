package consulting.erhardt.paperless_ai_flow.serializers;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.ValueDeserializer;

import java.util.LinkedHashMap;
import java.util.Map;

public class MapAsArrayDeserializer extends ValueDeserializer<Map<Integer, String>> {

  @Override
  public Map<Integer, String> deserialize(JsonParser p, DeserializationContext ctx) {
    var node = ctx.readTree(p);

    if (!node.isArray()) {
      throw DatabindException.from(p, "Expected an array for customFields");
    }

    var result = new LinkedHashMap<Integer, String>();
    for (var element : node) {
      var keyNode = element.get("key");
      var valueNode = element.get("value");

      if (keyNode == null || valueNode == null) {
        throw DatabindException.from(p, "Each element must have 'key' and 'value'");
      }

      var key = keyNode.asInt();
      var value = valueNode.asText();
      result.put(key, value);
    }

    return result;
  }
}
