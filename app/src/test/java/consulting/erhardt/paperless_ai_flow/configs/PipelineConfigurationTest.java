package consulting.erhardt.paperless_ai_flow.configs;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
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
    assertThat(env.getProperty("paperless.defaults.models.ocr")).isEqualTo("gpt-6.1-terra");
    assertThat(env.getProperty("paperless.defaults.models.extraction")).isEqualTo("gpt-6-luna");
    assertThat(env.getProperty("spring.ai.openai.chat.base-url")).isEqualTo("https://api.openai.com/v1");

    env.setProperty("PAIF_OCR_MODEL", "provider/vision");
    env.setProperty("PAIF_EXTRACTION_MODEL", "provider/extraction");
    assertThat(env.getProperty("paperless.defaults.models.ocr")).isEqualTo("provider/vision");
    assertThat(env.getProperty("paperless.defaults.models.extraction")).isEqualTo("provider/extraction");
    assertThat(env.getProperty("paif.ocr-model")).isNull();
    assertThat(env.getProperty("paif.parsing-model")).isNull();
  }

  @Test
  void bindsDefaultModelsAndIndependentPipelineOverrides() throws IOException {
    var env = packagedEnvironment();
    env.setProperty("PAIF_PAPERLESS_BASE_URL", "http://localhost");
    env.setProperty("PAIF_PAPERLESS_TOKEN", "test-token");
    env.setProperty("paperless.pipelines[0].name", "ocr-only");
    env.setProperty("paperless.pipelines[0].models.ocr", "custom-ocr");
    env.setProperty("paperless.pipelines[1].name", "extraction-only");
    env.setProperty("paperless.pipelines[1].models.extraction", "custom-extraction");
    env.setProperty("paperless.pipelines[2].name", "defaults");
    for (var index = 0; index < 3; index++) {
      env.setProperty("paperless.pipelines[" + index + "].selector.required-tags[0]", "inbox");
    }

    var config = Binder.get(env).bind("paperless", Bindable.of(PipelineConfiguration.class)).get();
    assertThat(config.getDefaults().getModels().getOcr()).isEqualTo("gpt-6.1-terra");
    assertThat(config.getDefaults().getModels().getExtraction()).isEqualTo("gpt-6-luna");
    assertThat(config.getPipelines().get(0).getModels().getOcr()).isEqualTo("custom-ocr");
    assertThat(config.getPipelines().get(0).getModels().getExtraction()).isNull();
    assertThat(config.getPipelines().get(1).getModels().getOcr()).isNull();
    assertThat(config.getPipelines().get(1).getModels().getExtraction()).isEqualTo("custom-extraction");
    assertThat(config.getPipelines().get(2).getModels().getOcr()).isNull();
    assertThat(config.getPipelines().get(2).getModels().getExtraction()).isNull();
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
    var models = PipelineConfiguration.ModelsConfiguration.builder().build();

    // The OCR client resolves the global model when the pipeline has no override.
    assertThat(models.getOcr()).isNull();
    assertThat(models.getExtraction()).isNull();
  }
}
