package consulting.erhardt.paperless_ai_flow.configs;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import consulting.erhardt.paperless_ai_flow.integration.DocumentPollingIntegrationConfig;
import lombok.Value;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiCommonProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiConnectionDetails;
import org.springframework.boot.SpringApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.DependsOn;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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
  void usesEffectiveSpringAiOrganizationAndCustomHeaders() {
    common.setOrganizationId("common-org");
    chat.setOrganizationId("chat-org");
    chat.setCustomHeaders(Map.of("X-Provider-Header", "provider-value"));
    stubCatalog("""
      {"data":[{"id":"global-ocr"},{"id":"global-extraction"},
               {"id":"pipeline-ocr"},{"id":"pipeline-extraction"}]}
      """);
    validator(configuration()).validate();
    PROVIDER.verify(getRequestedFor(urlEqualTo("/api/v1/models"))
      .withHeader("OpenAI-Organization", equalTo("chat-org"))
      .withHeader("X-Provider-Header", equalTo("provider-value")));
  }

  @Test
  void reportsMissingModelsOnceAcrossDefaultsAndOverrides() {
    stubCatalog("{\"data\":[{\"id\":\"global-ocr\"}]}");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Missing models 'global-extraction', 'pipeline-ocr', 'pipeline-extraction'. Please check config.");
  }

  @Test
  void doesNotSpecialCaseOpenRouterPaths() {
    chat.setBaseUrl("https://openrouter.ai/api");
    chat.setApiKey("");
    common.setApiKey("");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .hasMessageContaining("configured API key");
    PROVIDER.verify(0, anyRequestedFor(anyUrl()));
  }

  @Test
  void checksAnyConfiguredApiRoot() {
    chat.setBaseUrl(PROVIDER.getRuntimeInfo().getHttpBaseUrl() + "/custom/root/");
    PROVIDER.stubFor(get(urlEqualTo("/custom/root/models"))
      .willReturn(okJson("""
        {"data":[{"id":"global-ocr"},{"id":"global-extraction"},
                 {"id":"pipeline-ocr"},{"id":"pipeline-extraction"}]}
        """)));
    validator(configuration()).validate();
    PROVIDER.verify(1, getRequestedFor(urlEqualTo("/custom/root/models")));
  }

  @Test
  void redactsUnsafeInvalidBaseUrls() {
    for (var url : List.of("http://user:password@example.org/v1", "http://example.org/v1?token=private",
      "http://example.org/v1#private", "invalid private url")) {
      chat.setBaseUrl(url);
      assertThatThrownBy(() -> validator(configuration()).validate())
        .hasMessage("Invalid OpenAI API base URL (Value: <redacted>). Please check config.");
    }
    chat.setBaseUrl("ftp://example.org");
    assertThatThrownBy(() -> validator(configuration()).validate())
      .hasMessage("Invalid OpenAI API base URL (Value: ftp://example.org). Please check config.");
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
        "OpenAI model catalog request returned HTTP 404. Check the API base URL and whether the provider supports /models.");
      assertThat(started).hasValue(0);
    }
  }

  @Test
  void expectedFailureStopsRealSpringBootProcessWithoutStackTrace() throws Exception {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models")).willReturn(okJson("{\"data\":[]}")));
    var result = startApplication("expected");
    assertThat(result.getExitCode()).isNotZero();
    assertThat(result.getOutput())
      .contains("Missing models 'global-ocr', 'global-extraction', 'pipeline-ocr', 'pipeline-extraction'. Please check config.")
      .doesNotContain("\tat ", "PROCESSING STARTED", "APPLICATION STARTED", "chat-key");
  }

  @Test
  void invalidBaseUrlStopsRealSpringBootProcessWithoutStackTrace() throws Exception {
    var result = startApplication("expected", "ftp://example.org");
    assertThat(result.getExitCode()).isNotZero();
    assertThat(result.getOutput())
      .contains("Invalid OpenAI API base URL (Value: ftp://example.org). Please check config.")
      .doesNotContain("\tat ", "PROCESSING STARTED", "APPLICATION STARTED");
  }

  @Test
  void httpFailureStopsRealSpringBootProcessWithoutStackTrace() throws Exception {
    PROVIDER.stubFor(get(urlEqualTo("/api/v1/models"))
      .willReturn(aResponse().withStatus(404).withBody("private-provider-response")));
    var result = startApplication("expected");
    assertThat(result.getExitCode()).isNotZero();
    assertThat(result.getOutput())
      .contains("OpenAI model catalog request returned HTTP 404.")
      .doesNotContain("\tat ", "PROCESSING STARTED", "APPLICATION STARTED", "private-provider-response", "chat-key");
  }

  @Test
  void unexpectedFailureStillIncludesStackTrace() throws Exception {
    var result = startApplication("unexpected");
    assertThat(result.getExitCode()).isNotZero();
    assertThat(result.getOutput()).contains("unexpected startup failure", "\tat ");
  }

  private StartupResult startApplication(String failure) throws Exception {
    return startApplication(failure, PROVIDER.getRuntimeInfo().getHttpBaseUrl() + "/api/v1");
  }

  private StartupResult startApplication(String failure, String baseUrl) throws Exception {
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    var process = new ProcessBuilder(java, "-cp", classpath, StartupFixture.class.getName(),
      baseUrl, failure).redirectErrorStream(true).start();
    try {
      assertThat(process.waitFor(30, TimeUnit.SECONDS)).isTrue();
      return new StartupResult(process.exitValue(), new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
      }
    }
  }

  @Value
  private static class StartupResult {
    int exitCode;
    String output;
  }

  @Configuration(proxyBeanMethods = false)
  static class StartupFixture {
    private static String baseUrl;
    private static String failure;

    public static void main(String[] args) {
      baseUrl = args[0];
      failure = args[1];
      var application = new SpringApplication(StartupFixture.class);
      application.setDefaultProperties(Map.of(
        "spring.config.location", "optional:classpath:/nonexistent-test-configuration/",
        "spring.main.web-application-type", "none",
        "spring.main.banner-mode", "off",
        "logging.level.org.springframework.boot.diagnostics.LoggingFailureAnalysisReporter", "DEBUG"));
      application.run();
      System.out.println("APPLICATION STARTED");
    }

    @Bean
    OpenAiStartupValidator openAiStartupValidator() {
      if ("unexpected".equals(failure)) {
        throw new IllegalStateException("unexpected startup failure");
      }
      var common = new OpenAiCommonProperties();
      common.setBaseUrl(baseUrl);
      common.setApiKey("chat-key");
      var chat = new OpenAiChatProperties();
      OpenAiConnectionDetails details = new OpenAiConnectionDetails() {
        @Override public String getBaseUrl() { return common.getBaseUrl(); }
        @Override public String getApiKey() { return common.getApiKey(); }
      };
      return new OpenAiStartupValidator(configuration(), details, common, chat, new ObjectMapper());
    }

    @Bean
    @DependsOn("openAiStartupValidator")
    Object processingMarker() {
      System.out.println("PROCESSING STARTED");
      return new Object();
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

  private static PipelineConfiguration configuration() {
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
