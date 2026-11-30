package consulting.erhardt.paperless_ai_flow.configs;

import lombok.extern.slf4j.Slf4j;
import okhttp3.Interceptor;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;

@Configuration
@Slf4j
public class AiProviderErrorLoggingConfig {

  @Bean
  OpenAiHttpClientBuilderCustomizer aiProviderErrorLoggingCustomizer(ObjectMapper objectMapper) {
    return builder -> builder.interceptor(providerErrorInterceptor(objectMapper));
  }

  private Interceptor providerErrorInterceptor(ObjectMapper objectMapper) {
    return chain -> {
      var request = chain.request();
      var response = chain.proceed(request);
      if (!request.method().equals("POST") || !request.url().encodedPath().endsWith("/chat/completions")) {
        return response;
      }
      var contentType = response.header("Content-Type", "");
      if (contentType.toLowerCase(Locale.ROOT).startsWith("text/event-stream")) {
        return response;
      }
      var body = response.peekBody(Long.MAX_VALUE).string();
      try {
        var json = objectMapper.readTree(body);
        if (json == null) {
          if (!response.isSuccessful()) {
            log.error("AI completion provider returned HTTP {}; error details unavailable", response.code());
          }
          return response;
        }
        var logged = logError(response.code(), json.path("error"));
        var choices = json.path("choices");
        if (choices.isArray()) {
          for (var choice : choices) {
            if (logError(response.code(), choice.path("error"))) {
              logged = true;
            }
          }
        }
        if (!logged && !response.isSuccessful()) {
          log.error("AI completion provider returned HTTP {}: {}", response.code(), body);
        }
      } catch (tools.jackson.core.JacksonException e) {
        if (!response.isSuccessful()) {
          log.error("AI completion provider returned HTTP {}: {}", response.code(), body);
        }
      }
      return response;
    };
  }

  private boolean logError(int status, JsonNode error) {
    if (error.isMissingNode() || error.isNull()) {
      return false;
    }
    log.error("AI completion provider returned HTTP {}: {}", status, error);
    return true;
  }
}
