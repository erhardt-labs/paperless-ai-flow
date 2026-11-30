package consulting.erhardt.paperless_ai_flow.configs;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAutoConfigurationUtil;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiCommonProperties;
import org.springframework.ai.model.openai.autoconfigure.OpenAiConnectionDetails;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OpenAiStartupValidator {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final PipelineConfiguration pipelineConfiguration;
  private final OpenAiConnectionDetails connectionDetails;
  private final OpenAiCommonProperties commonProperties;
  private final OpenAiChatProperties chatProperties;
  private final ObjectMapper objectMapper;

  @PostConstruct
  public void validate() {
    var settings = OpenAiAutoConfigurationUtil.resolveCommonProperties(connectionDetails, commonProperties, chatProperties);
    var uri = modelsUri(settings.getBaseUrl());
    if (settings.getApiKey() == null || settings.getApiKey().isBlank()) {
      throw new IllegalStateException("OpenAI model catalog validation requires a configured API key.");
    }

    var clientBuilder = HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER);
    if (settings.getProxy() != null && settings.getProxy().type() != Proxy.Type.DIRECT) {
      if (settings.getProxy().type() != Proxy.Type.HTTP || !(settings.getProxy().address() instanceof InetSocketAddress address)) {
        throw new IllegalStateException("OpenAI model catalog validation requires an HTTP proxy.");
      }
      clientBuilder.proxy(ProxySelector.of(address));
    }

    var requestBuilder = HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET();
    try {
      settings.getCustomHeaders().forEach(requestBuilder::header);
      if (settings.getOrganizationId() != null && !settings.getOrganizationId().isBlank()) {
        requestBuilder.setHeader("OpenAI-Organization", settings.getOrganizationId());
      }
      requestBuilder.setHeader("Authorization", "Bearer " + settings.getApiKey());
      var response = clientBuilder.build().send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
      validateResponse(response);
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("OpenAI model catalog request has an invalid HTTP header; check the provider configuration.");
    } catch (IOException e) {
      throw new IllegalStateException("OpenAI model catalog request failed or timed out; check the API URL and network connectivity.");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("OpenAI model catalog request was interrupted.");
    }
  }

  private URI modelsUri(String baseUrl) {
    try {
      var base = URI.create(baseUrl);
      if (!base.isAbsolute() || base.getHost() == null ||
        !("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme())) ||
        base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null) {
        throw new IllegalArgumentException();
      }
      var path = base.getRawPath();
      if ("openrouter.ai".equalsIgnoreCase(base.getHost()) &&
        !"/api/v1".equals(path.replaceAll("/+$", ""))) {
        throw new IllegalStateException("Invalid OpenRouter API base URL: use https://openrouter.ai/api/v1.");
      }
      return URI.create(base.toString().replaceAll("/+$", "") + "/models");
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new IllegalStateException("Invalid OpenAI API base URL; configure an absolute HTTP(S) API root without credentials, query, or fragment.");
    }
  }

  private void validateResponse(HttpResponse<String> response) {
    var status = response.statusCode();
    if (status != 200) {
      var hint = switch (status) {
        case 401, 403 -> "Check the API key and provider permissions.";
        case 404 -> "Check the API base URL and whether the provider supports /models; OpenRouter requires https://openrouter.ai/api/v1.";
        default -> "Check provider availability and API configuration.";
      };
      throw new IllegalStateException("OpenAI model catalog request returned HTTP " + status + ". " + hint);
    }

    var available = new HashSet<String>();
    try {
      var root = objectMapper.readTree(response.body());
      if (root == null) {
        throw new IllegalStateException("OpenAI model catalog response is empty.");
      }
      if (root.path("has_more").asBoolean(false)) {
        throw new IllegalStateException("OpenAI model catalog is incomplete; the provider returned a paginated response.");
      }
      var data = root.path("data");
      if (!data.isArray()) {
        throw new IllegalStateException("OpenAI model catalog response has no data array.");
      }
      for (var entry : data) {
        var id = entry.path("id");
        if (!id.isString() || id.asString().isBlank()) {
          throw new IllegalStateException("OpenAI model catalog contains an invalid model ID.");
        }
        available.add(id.asString());
      }
    } catch (tools.jackson.core.JacksonException e) {
      throw new IllegalStateException("OpenAI model catalog response is not valid JSON.");
    }

    var configured = configuredModels();
    var missing = configured.entrySet().stream()
      .filter(entry -> !available.contains(entry.getKey()))
      .map(entry -> entry.getKey() + " (" + String.join(", ", entry.getValue()) + ")")
      .toList();
    if (!missing.isEmpty()) {
      throw new IllegalStateException("OpenAI model catalog does not contain configured models: " + String.join("; ", missing));
    }
  }

  private Map<String, List<String>> configuredModels() {
    var models = new LinkedHashMap<String, List<String>>();
    var defaults = pipelineConfiguration.getDefaults();
    if (defaults == null || defaults.getModels() == null) {
      throw new IllegalStateException("Configure paperless.defaults.models.ocr and paperless.defaults.models.extraction.");
    }
    addModel(models, defaults.getModels().getOcr(), "paperless.defaults.models.ocr", true);
    addModel(models, defaults.getModels().getExtraction(), "paperless.defaults.models.extraction", true);
    for (var pipeline : pipelineConfiguration.getPipelines()) {
      addModel(models, pipeline.getModels().getOcr(), "pipeline '" + pipeline.getName() + "' models.ocr", false);
      addModel(models, pipeline.getModels().getExtraction(), "pipeline '" + pipeline.getName() + "' models.extraction", false);
    }
    return models;
  }

  private void addModel(Map<String, List<String>> models, String model, String property, boolean required) {
    if (model == null && !required) {
      return;
    }
    if (model == null || model.isBlank()) {
      throw new IllegalStateException("Empty model configured at " + property + ".");
    }
    models.computeIfAbsent(model, ignored -> new ArrayList<>()).add(property);
  }
}
