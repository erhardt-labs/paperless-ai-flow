package consulting.erhardt.paperless_ai_flow.ai.ocr;

import consulting.erhardt.paperless_ai_flow.configs.PipelineConfiguration;
import consulting.erhardt.paperless_ai_flow.utils.FileUtils;
import lombok.NonNull;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

@Slf4j
@Service
public class OcrExtractionModel implements OcrClient {

  private final OpenAiChatModel openAiChatModel;
  private final String defaultModel;

  public OcrExtractionModel(OpenAiChatModel openAiChatModel, @Value("${paperless.defaults.models.ocr}") String defaultModel) {
    this.openAiChatModel = openAiChatModel;
    this.defaultModel = defaultModel;
  }

  public Mono<String> extractText(PipelineConfiguration.PipelineDefinition pipelineDefinition, Media media) {
    return Mono.fromCallable(() -> {
      var model = Objects.requireNonNullElse(pipelineDefinition.getModels().getOcr(), defaultModel);
      var prompt = Objects.requireNonNullElse(
        pipelineDefinition.getOcr().getPrompt(),
        FileUtils.readFileFromResources("prompts/ocr.txt")
      );

      log.debug("Processing OCR with model {}", model);
      var options = getChatOptions(model);

      return process(media, prompt, options);
    })
    .subscribeOn(Schedulers.boundedElastic());
  }

  @SneakyThrows
  private String process(@NonNull Media media, @NonNull String promptText, @NonNull OpenAiChatOptions options) {
    var userMessage = UserMessage.builder()
      .text(promptText)
      .media(media)
      .build();

    var prompt = new Prompt(userMessage, options);
    var response = openAiChatModel.call(prompt);

    return response.getResult().getOutput().getText();
  }

  private OpenAiChatOptions getChatOptions(@NonNull String model) {
    return OpenAiChatOptions.builder()
      .model(model)
      .build();
  }
}
