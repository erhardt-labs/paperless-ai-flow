package consulting.erhardt.paperless_ai_flow;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import consulting.erhardt.paperless_ai_flow.ai.models.TitleExtractionModel;
import consulting.erhardt.paperless_ai_flow.ai.ocr.OcrExtractionModel;
import consulting.erhardt.paperless_ai_flow.configs.PipelineConfiguration;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Document;
import consulting.erhardt.paperless_ai_flow.services.DocumentMetadataExtractionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.MimeTypeUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(
  classes = PaperlessAiFlowApplication.class,
  properties = {
    "paperless.api.base-url=http://localhost:8000",
    "paperless.api.token=test-token",
    "spring.ai.openai.api-key=test-key",
    "spring.ai.openai.max-retries=0",
    "spring.integration.poller.default.fixed-delay=1000",
    "paperless.pipelines[0].name=test-pipeline",
    "paperless.pipelines[0].selector.required-tags[0]=inbox",
    "paperless.pipelines[0].polling.interval=PT10S",
    "paperless.pipelines[0].polling.enabled=false",
    "paperless.pipelines[0].models.extraction=test/pipeline-extraction",
    "paperless.pipelines[0].extraction.title=true",
    "paperless.pipelines[0].extraction.created-date=false",
    "paperless.pipelines[0].extraction.tags=false",
    "paperless.pipelines[0].extraction.correspondent=false",
    "paperless.pipelines[0].extraction.custom-fields=false",
    "paperless.pipelines[1].name=ocr-override",
    "paperless.pipelines[1].selector.required-tags[0]=inbox",
    "paperless.pipelines[1].polling.interval=PT10S",
    "paperless.pipelines[1].polling.enabled=false",
    "paperless.pipelines[1].models.ocr=test/pipeline-ocr",
    "paperless.pipelines[1].extraction.title=true",
    "paperless.pipelines[1].extraction.created-date=false",
    "paperless.pipelines[1].extraction.tags=false",
    "paperless.pipelines[1].extraction.correspondent=false",
    "paperless.pipelines[1].extraction.custom-fields=false",
    "PAIF_EXTRACTION_MODEL=test/extraction",
    "paperless.defaults.models.ocr=test/ocr",
    "paperless.pipelines[0].ocr.prompt=Extract text from this document"
  }
)
class PaperlessAiFlowApplicationTests {

  @RegisterExtension
  static final WireMockExtension OPENAI = WireMockExtension.newInstance()
    .options(wireMockConfig().dynamicPort())
    .build();

  @DynamicPropertySource
  static void registerOpenAiUrl(DynamicPropertyRegistry registry) {
    OPENAI.stubFor(get(urlEqualTo("/api/v1/models"))
      .willReturn(okJson("""
        {"data":[{"id":"test/ocr"},{"id":"test/extraction"},
                 {"id":"test/pipeline-ocr"},{"id":"test/pipeline-extraction"}]}
        """)));
    registry.add("PAIF_OPENAI_URL", () -> OPENAI.getRuntimeInfo().getHttpBaseUrl() + "/api/v1");
  }

  @Autowired
  TitleExtractionModel titleModel;

  @Autowired
  OcrExtractionModel ocrModel;

  @Autowired
  PipelineConfiguration pipelineConfiguration;

  @Autowired
  DocumentMetadataExtractionService metadataService;

  @BeforeEach
  void resetOpenAi() {
    OPENAI.resetAll();
  }

  @Test
  void contextLoads() {
  }

  @Test
  void titleExtractionSendsStructuredOutputSchema() throws Exception {
    stubChatCompletion("{\\\"title\\\":\\\"Invoice\\\"}");

    assertThat(titleModel.process("Invoice contents", null, null).getTitle()).isEqualTo("Invoice");

    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.response_format.type", equalTo("json_schema")))
      .withRequestBody(matchingJsonPath("$.response_format.json_schema.schema.properties.title.type", equalTo("string")))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/extraction"))));
  }

  @Test
  void concurrentExtractionRequestsUseTheirOwnModels() {
    stubChatCompletion("{\\\"title\\\":\\\"Invoice\\\"}");
    var first = Mono.fromCallable(() -> titleModel.process("First", null, "custom/first"))
      .subscribeOn(Schedulers.boundedElastic());
    var second = Mono.fromCallable(() -> titleModel.process("Second", null, "custom/second"))
      .subscribeOn(Schedulers.boundedElastic());
    assertThat(Mono.zip(first, second).block()).isNotNull();

    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("custom/first"))));
    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("custom/second"))));
  }

  @Test
  void boundPipelineOverrideReachesMetadataRequest() {
    stubChatCompletion("{\\\"title\\\":\\\"Invoice\\\"}");
    var pipeline = pipelineConfiguration.getPipelines().getFirst();
    var document = Document.builder().id(1).content("Invoice contents").build();

    assertThat(metadataService.extractMetadata(pipeline, document).block().getTitle()).isEqualTo("Invoice");
    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/pipeline-extraction"))));
  }

  @Test
  void boundPipelineWithoutOcrOverrideUsesGlobalModel() {
    stubChatCompletion("Extracted text");
    var pipeline = pipelineConfiguration.getPipelines().getFirst();
    var media = new Media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(new byte[]{1, 2, 3}));

    assertThat(ocrModel.extractText(pipeline, media).block()).isEqualTo("Extracted text");
    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/ocr"))));
  }

  @Test
  void boundPipelineWithoutExtractionOverrideUsesGlobalModel() {
    stubChatCompletion("{\\\"title\\\":\\\"Invoice\\\"}");
    var pipeline = pipelineConfiguration.getPipelines().get(1);
    var document = Document.builder().id(1).content("Invoice contents").build();

    assertThat(metadataService.extractMetadata(pipeline, document).block().getTitle()).isEqualTo("Invoice");
    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/extraction"))));
  }

  @Test
  void ocrSendsImageAndConfiguredModel() {
    stubChatCompletion("Extracted text");
    var pipeline = PipelineConfiguration.PipelineDefinition.builder()
      .name("test")
      .selector(PipelineConfiguration.SelectorConfiguration.builder().build())
      .build();
    var media = new Media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(new byte[]{1, 2, 3}));

    assertThat(ocrModel.extractText(pipeline, media).block()).isEqualTo("Extracted text");

    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/ocr")))
      .withRequestBody(matchingJsonPath("$.messages[0].content[?(@.type == 'image_url')]")));
  }

  @Test
  void ocrUsesPipelineOverride() {
    stubChatCompletion("Extracted text");
    var pipeline = pipelineConfiguration.getPipelines().get(1);
    var media = new Media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(new byte[]{1, 2, 3}));

    assertThat(ocrModel.extractText(pipeline, media).block()).isEqualTo("Extracted text");
    OPENAI.verify(postRequestedFor(urlEqualTo("/api/v1/chat/completions"))
      .withRequestBody(matchingJsonPath("$.model", equalTo("test/pipeline-ocr"))));
  }

  @Test
  void logsProviderDetailsForHttp400(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
        .withBody("""
          {"error":{"code":400,"message":"Unsupported parameter: image_url"}}
          """)));
    var pipeline = pipelineConfiguration.getPipelines().getFirst();
    var media = new Media(MimeTypeUtils.IMAGE_JPEG, new ByteArrayResource(new byte[]{1, 2, 3}));

    assertThatThrownBy(() -> ocrModel.extractText(pipeline, media).block())
      .isInstanceOf(com.openai.errors.OpenAIServiceException.class);
    assertThat(output).contains("HTTP 400", "\"code\":400", "Unsupported parameter: image_url");
  }

  @Test
  void logsProviderErrorInHttp200ForMetadata(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(okJson("""
        {"error":{"code":503,"message":"No endpoints found for image input"}}
        """)));

    assertThatThrownBy(() -> titleModel.process("Invoice contents", null, null)).isInstanceOf(RuntimeException.class);
    assertThat(output).contains("HTTP 200", "\"code\":503", "No endpoints found for image input");
  }

  @Test
  void logsChoiceErrorWithoutChangingSuccessfulCompletion(CapturedOutput output) throws Exception {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(okJson("""
        {"id":"chatcmpl-test","object":"chat.completion","created":0,"model":"test-model",
         "choices":[{"index":0,"message":{"role":"assistant","content":"{\\"title\\":\\"Invoice\\"}"},
         "finish_reason":"stop","error":{"code":502,"message":"rate limit exceeded"}}]}
        """)));

    assertThat(titleModel.process("Invoice contents", null, null).getTitle()).isEqualTo("Invoice");
    assertThat(output).contains("HTTP 200", "\"code\":502", "rate limit exceeded");
  }

  @Test
  void logsUnfilteredProviderMessagesAndMetadata(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(aResponse().withStatus(403).withHeader("Content-Type", "application/json")
        .withBody("""
          {"error":{"code":403,"message":"Provider rejected request: custom diagnostic","metadata":{"provider_name":"example-provider"}}}
          """)));

    assertThatThrownBy(() -> titleModel.process("Invoice contents", null, null))
      .isInstanceOf(com.openai.errors.OpenAIServiceException.class);
    assertThat(output).contains("HTTP 403", "Provider rejected request: custom diagnostic", "example-provider");
  }

  @Test
  void reportsMissingErrorDetails(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(aResponse().withStatus(400).withBody("not-json")));

    assertThatThrownBy(() -> titleModel.process("Invoice contents", null, null))
      .isInstanceOf(com.openai.errors.OpenAIServiceException.class);
    assertThat(output).contains("HTTP 400", "not-json");
  }

  @Test
  void reportsLargeProviderErrors(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
        .withBody("{\"error\":{\"message\":\"" + "diagnostic-value".repeat(5000) + "\"}}")));

    assertThatThrownBy(() -> titleModel.process("Invoice contents", null, null))
      .isInstanceOf(com.openai.errors.OpenAIServiceException.class);
    assertThat(output).contains("diagnostic-value".repeat(5000));
  }

  @Test
  void metadataProviderFailureKeepsExistingTitle(CapturedOutput output) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
        .withBody("{\"error\":{\"code\":400,\"message\":\"model not found\"}}")));
    var pipeline = pipelineConfiguration.getPipelines().getFirst();
    var document = Document.builder().id(1).title("Existing title").content("Invoice contents").build();

    assertThat(metadataService.extractMetadata(pipeline, document).block().getTitle()).isEqualTo("Existing title");
    assertThat(output).contains("HTTP 400", "model not found");
  }

  private void stubChatCompletion(String content) {
    OPENAI.stubFor(post(urlEqualTo("/api/v1/chat/completions"))
      .willReturn(okJson("""
        {"id":"chatcmpl-test","object":"chat.completion","created":0,"model":"test-model",
         "choices":[{"index":0,"message":{"role":"assistant","content":"%s"},"finish_reason":"stop"}]}
        """.formatted(content))));
  }
}
