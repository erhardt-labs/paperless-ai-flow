package consulting.erhardt.paperless_ai_flow.configs;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test for PipelineConfiguration to ensure default prompt handling
 */
class PipelineConfigurationTest {

  @Test
  void packagedConfigurationResolvesIndependentProviderDefaultsAndOverrides() throws IOException {
    var env = packagedEnvironment();
    assertThat(env.getProperty("paif.ocr-model")).isEqualTo("gpt-6.1-terra");
    assertThat(env.getProperty("paif.parsing-model")).isEqualTo("gpt-6-luna");
    assertThat(env.getProperty("spring.ai.openai.chat.base-url")).isEqualTo("https://api.openai.com/v1");

    env.setProperty("PAIF_OCR_MODEL", "provider/vision");
    assertThat(env.getProperty("paif.ocr-model")).isEqualTo("provider/vision");
    assertThat(env.getProperty("paif.parsing-model")).isEqualTo("gpt-6-luna");
  }

  @Test
  void oldEnvironmentNamesDoNotSupplyRequiredSettings() throws IOException {
    var env = packagedEnvironment();
    var settings = java.util.Map.of("OPENAI_API_KEY", "spring.ai.openai.api-key",
      "PAPERLESS_BASE_URL", "paperless.api.base-url", "PAPERLESS_TOKEN", "paperless.api.token");
    settings.forEach((oldName, property) -> {
      env.setProperty(oldName, "old-value");
      assertThatThrownBy(() -> env.getRequiredProperty(property))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PAIF_" + oldName);
      env.setProperty("PAIF_" + oldName, "new-value");
      assertThat(env.getRequiredProperty(property)).isEqualTo("new-value");
    });
  }

  private MockEnvironment packagedEnvironment() throws IOException {
    var env = new MockEnvironment();
    new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yaml"))
      .forEach(env.getPropertySources()::addLast);
    return env;
  }

  @Test
  void shouldProvideDefaultPromptWhenNotConfigured() {
    // Given: OCR configuration without explicit prompt
    var ocrConfig = PipelineConfiguration.OcrConfiguration.builder()
      .model("openai/gpt-4o")
      // No prompt set - configuration should return null, service handles default
      .build();

    // When: Get the prompt
    var prompt = ocrConfig.getPrompt();

    // Then: Should be null - the PdfOcrService handles loading the default from prompts/ocr.md
    assertThat(prompt).isNull();
  }

  @Test
  void shouldUseConfiguredPromptWhenProvided() {
    // Given: OCR configuration with explicit prompt
    var customPrompt = "Custom OCR prompt for testing";
    var ocrConfig = PipelineConfiguration.OcrConfiguration.builder()
      .model("openai/gpt-4o")
      .prompt(customPrompt)
      .build();

    // When: Get the prompt
    var prompt = ocrConfig.getPrompt();

    // Then: Should use the configured prompt
    assertThat(prompt).isEqualTo(customPrompt);
  }

  @Test
  void shouldLeavePipelineModelUnsetWhenNotConfigured() {
    // Given: OCR configuration with defaults
    var ocrConfig = PipelineConfiguration.OcrConfiguration.builder().build();

    // When: Get model and prompt
    var model = ocrConfig.getModel();
    var prompt = ocrConfig.getPrompt();

    // The OCR client resolves the global model when the pipeline has no override.
    assertThat(model).isNull();
    assertThat(prompt).isNull();
  }
}
