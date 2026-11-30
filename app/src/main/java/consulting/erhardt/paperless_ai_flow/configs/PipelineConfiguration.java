package consulting.erhardt.paperless_ai_flow.configs;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.List;

@Value
@Builder
@ConfigurationProperties(prefix = "paperless")
public class PipelineConfiguration {

  @NonNull
  ApiConfiguration api;

  @Builder.Default
  DefaultsConfiguration defaults = DefaultsConfiguration.builder().build();

  @NonNull
  @Builder.Default
  List<PipelineDefinition> pipelines = List.of();

  public PipelineConfiguration(@NonNull ApiConfiguration api, DefaultsConfiguration defaults,
                               List<PipelineDefinition> pipelines) {
    this.api = api;
    this.defaults = defaults != null ? defaults : DefaultsConfiguration.builder().build();
    this.pipelines = pipelines != null ? pipelines : List.of();
  }

  @Value
  @Builder
  public static class ApiConfiguration {
    @NonNull
    String baseUrl;

    @NonNull
    String token;

    @Builder.Default
    OcrApiConfiguration ocr = OcrApiConfiguration.builder().build();

    public ApiConfiguration(@NonNull String baseUrl, @NonNull String token, OcrApiConfiguration ocr) {
      this.baseUrl = baseUrl;
      this.token = token;
      this.ocr = ocr != null ? ocr : OcrApiConfiguration.builder().build();
    }
  }

  @Value
  public static class OcrApiConfiguration {
    int patchesMax;

    @Builder
    public OcrApiConfiguration(Integer patchesMax) {
      this.patchesMax = patchesMax != null ? patchesMax : 30000;
      Assert.isTrue(this.patchesMax > 0, "paperless.api.ocr.patches_max must be positive");
    }
  }

  @Value
  public static class DefaultsConfiguration {
    ModelsConfiguration models;
    int dpi;
    int minimumDpi;

    @Builder
    public DefaultsConfiguration(ModelsConfiguration models, Integer dpi, Integer minimumDpi) {
      this.models = models;
      this.dpi = dpi != null ? dpi : 300;
      this.minimumDpi = minimumDpi != null ? minimumDpi : 150;
      Assert.isTrue(this.dpi > 0, "paperless.defaults.dpi must be positive");
      Assert.isTrue(this.minimumDpi > 0, "paperless.defaults.minimum_dpi must be positive");
      Assert.isTrue(this.minimumDpi <= this.dpi,
        "paperless.defaults.minimum_dpi must not exceed paperless.defaults.dpi");
    }
  }

  @Value
  @Builder
  public static class ModelsConfiguration {
    String ocr;
    String extraction;
  }

  @Value
  @Builder
  public static class PipelineDefinition {
    @NonNull
    String name;

    @NonNull
    SelectorConfiguration selector;

    @NonNull
    @Builder.Default
    ModelsConfiguration models = ModelsConfiguration.builder().build();

    @NonNull
    @Builder.Default
    PollingConfiguration polling = PollingConfiguration.builder()
      .interval(Duration.ofSeconds(60))
      .enabled(true)
      .build();

    @NonNull
    @Builder.Default
    OcrConfiguration ocr = OcrConfiguration.builder().build();

    @Builder.Default
    ExtractionConfiguration extraction = ExtractionConfiguration.builder().build();

    @NonNull
    @Builder.Default
    List<PatchConfiguration> patches = List.of();

    @Builder.Default
    boolean removeInboxTags = false;

    public PipelineDefinition(
      @NonNull String name,
      @NonNull SelectorConfiguration selector,
      ModelsConfiguration models,
      PollingConfiguration polling,
      OcrConfiguration ocr,
      ExtractionConfiguration extraction,
      List<PatchConfiguration> patches,
      Boolean removeInboxTags
    ) {
      this.name = name;
      this.selector = selector;
      this.models = (models != null) ? models : ModelsConfiguration.builder().build();
      this.polling = (polling != null) ? polling : PollingConfiguration.builder()
        .interval(Duration.ofSeconds(60))
        .enabled(true)
        .build();
      this.ocr = (ocr != null) ? ocr : OcrConfiguration.builder().build();
      this.extraction = (extraction != null) ? extraction : ExtractionConfiguration.builder().build();
      this.patches = (patches != null) ? patches : List.of();
      this.removeInboxTags = (removeInboxTags != null) ? removeInboxTags : false;
    }
  }

  @Value
  @Builder
  public static class SelectorConfiguration {
    @NonNull
    @Builder.Default
    List<String> requiredTags = List.of();
  }

  @Value
  @Builder
  public static class PollingConfiguration {
    @NonNull
    @Builder.Default
    Duration interval = Duration.ofSeconds(60);

    @Builder.Default
    boolean enabled = true;
  }

  @Value
  @Builder
  public static class OcrConfiguration {
    String prompt;
  }

  @Value
  @Builder
  public static class ExtractionConfiguration {
    @Builder.Default
    Boolean title = true;
    String titlePrompt;

    @Builder.Default
    Boolean createdDate = true;
    String createdDatePrompt;

    @Builder.Default
    Boolean correspondent = true;
    String correspondentPrompt;

    @Builder.Default
    Boolean tags = true;
    String tagsPrompt;

    @Builder.Default
    Boolean customFields = true;
    String customFieldsPrompt;
  }

  @Value
  @Builder
  public static class PatchConfiguration {
    @NonNull
    PatchAction action;

    @NonNull
    PatchType type;

    @NonNull
    String name;

    String value;
  }

  public enum PatchAction {
    ADD,
    DROP,
    SET
  }

  public enum PatchType {
    TAG,
    CORRESPONDENT,
    CUSTOM_FIELD
  }
}
