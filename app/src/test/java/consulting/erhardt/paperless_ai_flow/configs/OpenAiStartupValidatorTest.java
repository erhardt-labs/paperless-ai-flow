package consulting.erhardt.paperless_ai_flow.configs;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import consulting.erhardt.paperless_ai_flow.integration.DocumentPollingIntegrationConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiCommonProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiConnectionDetails;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.DependsOn;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiStartupValidatorTest {

  @RegisterExtension
  static final WireMockExtension PROVIDER = WireMockExtension.newInstance()
    .options(wireMockConfig().dynamicPort()).build();

  private OpenAiCommonProperties common;
  private OpenAiChatProperties chat;

  @BeforeEach
  void setUp() {
    PROVIDER.resetAll();
    common = new OpenAiCommonProperties();
    chat = new OpenAiChatProperties();
    common.setBaseUrl("http://unused.example/v1");
    common.setApiKey("common-key");
    chat.setBaseUrl(PROVIDER.getRuntimeInfo().getHttpBaseUrl() + "/api/v1");
    chat.setApiKey("chat-key");
  }

  @Test
  void validatesAllDefaultsAndOverridesUsingEffectiveChatConnection() {
    stubCatalog("""
      {"data":[{"id":"global-ocr"},{"id":"global-extraction"},
               {"id":"pipeline-ocr"},{"id":"pipeline-extraction"}]}
      """);
    validator(configuration()).validate();
    PROVIDER.verify(1, getRequestedFor(urlEqualTo("/api/v1/models"))
      .withHeader("Authorization", equalTo("Bearer chat-key")));
  }

  @Test
  void usesCommonKeyWhenNoChatKeyIsConfigured() {
    chat.setApiKey(null);
    stubCatalog("""
      {"data":[{"id":"global-ocr"},{"id":"global-extraction"},
               {"id":"pipeline-ocr"},{"id":"pipeline-extraction"}]}
      """);
    validator(configuration()).validate();
    PROVIDER.verify(getRequestedFor(urlEqualTo("/api/v1/models"))
      .withHeader("Authorization", equalTo("Bearer common-key")));
  }

  @Test
  void reportsMissingModelsAndEveryConfigurationLocation() {
    stubCatalog("{\"data\":[{\"id\":\"global-ocr\"}]}");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("global-extraction")
      .hasMessageContaining("paperless.defaults.models.extraction")
      .hasMessageContaining("pipeline 'disabled' models.extraction")
      .hasMessageContaining("pipeline-ocr")
      .hasMessageContaining("pipeline-extraction");
  }

  @Test
  void rejectsIncorrectOpenRouterPathWithoutSendingARequest() {
    chat.setBaseUrl("https://openrouter.ai/api");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .hasMessageContaining("https://openrouter.ai/api/v1");
    PROVIDER.verify(0, anyRequestedFor(anyUrl()));
  }

  @Test
  void reportsHttpErrorsWithoutProviderResponseOrCredentials() {
    for (var status : List.of(401, 403, 404, 500, 302)) {
      PROVIDER.resetAll();
      PROVIDER.stubFor(get(urlEqualTo("/api/v1/models"))
        .willReturn(aResponse().withStatus(status).withBody("private-provider-response")));
      assertThatThrownBy(() -> validator(configuration()).validate())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("HTTP " + status)
        .hasMessageNotContaining("private-provider-response")
        .hasMessageNotContaining("chat-key");
    }
  }

  @Test
  void rejectsInvalidCatalogs() {
    for (var body : List.of("", "not-json", "{}", "{\"data\":[{}]}")) {
      PROVIDER.resetAll();
      stubCatalog(body);
      assertThatThrownBy(() -> validator(configuration()).validate())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("catalog");
    }
  }

  @Test
  void rejectsIncompleteCatalog() {
    stubCatalog("{\"data\":[],\"has_more\":true}");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .hasMessageContaining("incomplete").hasMessageContaining("paginated");
  }

  @Test
  void doesNotFollowRedirects() {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models"))
      .willReturn(aResponse().withStatus(302).withHeader("Location", "/redirected")));
    assertThatThrownBy(() -> validator(configuration()).validate()).hasMessageContaining("HTTP 302");
    PROVIDER.verify(0, getRequestedFor(urlEqualTo("/redirected")));
  }

  @Test
  void pollingConfigurationDependsOnSuccessfulValidation() {
    assertThat(DocumentPollingIntegrationConfig.class.getAnnotation(DependsOn.class).value())
      .contains("openAiStartupValidator");
  }

  @Test
  void rejectsUnreachableProviderWithoutExposingConnectionDetails() {
    chat.setBaseUrl("http://127.0.0.1:1/v1");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("network")
      .hasMessageNotContaining("chat-key");
  }

  @Test
  void rejectsInvalidHeadersWithoutExposingTheirValues() {
    chat.setApiKey("private\ninvalid");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("invalid HTTP header")
      .hasMessageNotContaining("private");
  }

  @Test
  void abortsOnRequestTimeout() {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models"))
      .willReturn(okJson("{\"data\":[]}").withFixedDelay(11_000)));
    assertThatThrownBy(() -> validator(configuration()).validate())
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("timed out");
  }

  @Test
  void failedValidationPreventsDependentProcessingBeanFromStarting() {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models")).willReturn(aResponse().withStatus(404)));
    var started = new AtomicInteger();
    try (var context = new AnnotationConfigApplicationContext()) {
      context.registerBean("openAiStartupValidator", OpenAiStartupValidator.class, () -> validator(configuration()));
      context.registerBean(ProcessingMarker.class, () -> new ProcessingMarker(started));
      assertThatThrownBy(context::refresh).hasRootCauseMessage(
        "OpenAI model catalog request returned HTTP 404. Check the API base URL and whether the provider supports /models; OpenRouter requires https://openrouter.ai/api/v1.");
      assertThat(started).hasValue(0);
    }
  }

  @DependsOn("openAiStartupValidator")
  static class ProcessingMarker {
    ProcessingMarker(AtomicInteger started) {
      started.incrementAndGet();
    }
  }

  private void stubCatalog(String body) {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models")).willReturn(okJson(body)));
  }

  private OpenAiStartupValidator validator(PipelineConfiguration configuration) {
    OpenAiConnectionDetails details = new OpenAiConnectionDetails() {
      @Override public String getBaseUrl() { return common.getBaseUrl(); }
      @Override public String getApiKey() { return common.getApiKey(); }
    };
    return new OpenAiStartupValidator(configuration, details, common, chat, new ObjectMapper());
  }

  private PipelineConfiguration configuration() {
    var selector = PipelineConfiguration.SelectorConfiguration.builder().build();
    var defaults = PipelineConfiguration.ModelsConfiguration.builder()
      .ocr("global-ocr").extraction("global-extraction").build();
    var disabled = PipelineConfiguration.PipelineDefinition.builder()
      .name("disabled").selector(selector)
      .polling(PipelineConfiguration.PollingConfiguration.builder().enabled(false).build())
      .models(PipelineConfiguration.ModelsConfiguration.builder().ocr("pipeline-ocr").extraction("global-extraction").build())
      .build();
    var other = PipelineConfiguration.PipelineDefinition.builder()
      .name("other").selector(selector)
      .models(PipelineConfiguration.ModelsConfiguration.builder().extraction("pipeline-extraction").build())
      .build();
    return PipelineConfiguration.builder()
      .api(PipelineConfiguration.ApiConfiguration.builder().baseUrl("http://localhost").token("placeholder").build())
      .defaults(PipelineConfiguration.DefaultsConfiguration.builder().models(defaults).build())
      .pipelines(List.of(disabled, other)).build();
  }
}
