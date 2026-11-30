package consulting.erhardt.paperless_ai_flow.ai.models;

import tools.jackson.databind.ObjectMapper;
import consulting.erhardt.paperless_ai_flow.ai.dtos.CustomFieldsExtraction;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.services.CustomFieldsService;
import consulting.erhardt.paperless_ai_flow.utils.FileUtils;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;

@Service
public class CustomFieldExtractionModel extends AbstractAiModel<CustomFieldsExtraction> {
  private final CustomFieldsService service;

  public CustomFieldExtractionModel(
    OpenAiChatModel openAiChatModel,
    ObjectMapper objectMapper,
    @Value("${paperless.defaults.models.extraction}") String extractionModel,
    CustomFieldsService service
  ) {
    super(openAiChatModel, objectMapper, extractionModel);

    this.service = service;
  }

  @Override
  protected String getDefaultSystemPrompt() throws IOException {
    return FileUtils.readFileFromResources("prompts/custom-fields.txt");
  }

  @Override
  protected String getJsonSchema() throws IOException {
    return FileUtils.readFileFromResources("schemas/custom-fields.json");
  }

  @Override
  protected Class<CustomFieldsExtraction> getResponseClass() {
    return CustomFieldsExtraction.class;
  }

  @Override
  protected String getUserPrompt(String content) {
    return service.getAll()
      .subscribeOn(Schedulers.boundedElastic())
      .map(available -> {
        var prompt = new StringBuilder();

        // add custom fields
        prompt.append("### Available custom fields:\n");
        for (var customField : available) {
          prompt
            .append("- ID: ")
            .append(customField.getId())
            .append(", Name: \"")
            .append(customField.getName())
            .append("\"")
            .append(", Type: ")
            .append(customField.getDataType());
          if ("select".equals(customField.getDataType()) && customField.getExtraData() != null) {
            prompt.append(", Options: ").append(customField.getExtraData().get("select_options"));
          }
          prompt.append("\n");
        }
        prompt.append("\n");

        // add content
        addDocumentContent(prompt, content);

        return prompt.toString();
      })
      .block();
  }
}
