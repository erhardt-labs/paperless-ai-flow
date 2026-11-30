package consulting.erhardt.paperless_ai_flow.services;

import consulting.erhardt.paperless_ai_flow.ai.dtos.CreatedDateExtraction;
import consulting.erhardt.paperless_ai_flow.ai.dtos.TitleExtraction;
import consulting.erhardt.paperless_ai_flow.ai.models.*;
import consulting.erhardt.paperless_ai_flow.configs.PipelineConfiguration;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Correspondent;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.CustomField;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Document;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Tag;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.services.CorrespondentService;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.services.CustomFieldsService;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.services.TagService;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Service for extracting document metadata using parallel AI processing
 * Coordinates title, tags, correspondent, and custom field extraction
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentMetadataExtractionService {

  private final TitleExtractionModel titleModel;
  private final TagExtractionModel tagModel;
  private final CorrespondentExtractionModel correspondentModel;
  private final CustomFieldExtractionModel customFieldModel;
  private final TagService tagService;
  private final CorrespondentService correspondentService;
  private final CustomFieldsService customFieldsService;
  private final CreatedDateExtractionModel createdDateExtractionModel;

  /**
   * Extract metadata from document content using parallel AI processing
   */
  public Mono<Document> extractMetadata(
    @NonNull PipelineConfiguration.PipelineDefinition pipeline,
    @NonNull Document document
  ) {
    var extraction = pipeline.getExtraction();
    var model = pipeline.getModels().getExtraction();
    var content = document.getContent();
    log.info("Starting parallel metadata extraction for document content (length: {})", content.length());

    // Run AI extractions in parallel when enabled
    var titleMono = extraction.getTitle() ?
      extractTitle(content, extraction, model) : Mono.just(Optional.empty());
    var createdDateMono = extraction.getCreatedDate() ?
      extractCreatedDate(content, extraction, model) : Mono.just(Optional.empty());
    var tagsMono = extraction.getTags() ?
      extractTags(content, extraction, model) : Mono.just(Optional.empty());
    var correspondentMono = extraction.getCorrespondent() ?
      extractCorrespondent(content, extraction, model) : Mono.just(Optional.empty());
    var customFieldsMono = extraction.getCustomFields() ?
      extractCustomFields(content, extraction, model) : Mono.just(Optional.empty());

    return Mono.zip(titleMono, createdDateMono, tagsMono, correspondentMono, customFieldsMono)
      .map(results -> {
        var title = (Optional<String>) results.getT1();
        var createdDate = (Optional<LocalDate>) results.getT2();
        var tagsOpt = (Optional<List<Tag>>) results.getT3();
        var correspondentOpt = (Optional<Correspondent>) results.getT4();
        var customFieldsOpt = (Optional<List<CustomField>>) results.getT5();

        // create builder object
        var documentBuilder = document.toBuilder();
        title.ifPresent(t -> {
          log.info("Document {}: extracted title: '{}'", document.getId(), t);
          documentBuilder.title(t);
        });
        createdDate.ifPresent(cd -> {
          log.info("Document {}: extracted created date: '{}'", document.getId(), cd);
          documentBuilder.createdDate(cd);
        });
        correspondentOpt.ifPresent(c -> {
          log.info("Document {}: extracted correspondent: '{}'", document.getId(), c.getName());
          documentBuilder.correspondent(c);
        });
        tagsOpt.ifPresent(t -> {
          log.info("Document {}: extracted tags: '{}'", document.getId(), t.stream().map(Tag::getName).toList());
          documentBuilder.tags(t);
        });
        customFieldsOpt.ifPresent(cfs -> {
          log.info("Document {}: extracted custom fields: '{}'", document.getId(), cfs.stream().map(cf -> cf.getName() + " -> " + cf.getValue()).toList());
          documentBuilder.customFields(cfs);
        });

        // build
        var updatedDocument = documentBuilder.build();
        log.info("Document {}: Metadata extraction completed", document.getId());

        return updatedDocument;
      });
  }

  private Mono<Optional<LocalDate>> extractCreatedDate(@NonNull String content, @NonNull PipelineConfiguration.ExtractionConfiguration extraction, String model) {
    return Mono.fromCallable(() -> {
        var result = createdDateExtractionModel.process(content, extraction.getCreatedDatePrompt(), model);
        return Optional.ofNullable(result)
          .map(CreatedDateExtraction::getCreatedDate);
      })
      .subscribeOn(Schedulers.boundedElastic())
      .doOnSubscribe(sub -> log.debug("Starting created date extraction"))
      .doOnSuccess(opt -> opt.ifPresent(t -> log.debug("Created date extracted: '{}'", t)))
      .onErrorResume(error -> {
        log.error("Title extraction failed: {}", error.getMessage(), error);
        return Mono.just(Optional.empty());
      })
      .switchIfEmpty(Mono.just(Optional.empty()));
  }

  private Mono<Optional<String>> extractTitle(@NonNull String content, @NonNull PipelineConfiguration.ExtractionConfiguration extraction, String model) {
    return Mono.fromCallable(() -> {
        var result = titleModel.process(content, extraction.getTitlePrompt(), model);
        return Optional.ofNullable(result)
          .map(TitleExtraction::getTitle);
      })
      .subscribeOn(Schedulers.boundedElastic())
      .doOnSubscribe(sub -> log.debug("Starting title extraction"))
      .doOnSuccess(opt -> opt.ifPresent(t -> log.debug("Title extracted: '{}'", t)))
      .onErrorResume(error -> {
        log.error("Title extraction failed: {}", error.getMessage(), error);
        return Mono.just(Optional.empty());
      })
      .switchIfEmpty(Mono.just(Optional.empty()));
  }

  private Mono<Optional<List<Tag>>> extractTags(@NonNull String content, @NonNull PipelineConfiguration.ExtractionConfiguration extraction, String model) {
    return Mono.fromCallable(() -> Optional.ofNullable(tagModel.process(content, extraction.getTagsPrompt(), model)))
      .subscribeOn(Schedulers.boundedElastic())
      .doOnSubscribe(s -> log.debug("Starting tags extraction"))
      .flatMap(optDto -> optDto
        .map(dto -> {
          var ids = dto.getTagIds();

          return Flux.fromIterable(ids)
            .flatMapSequential(id ->
                tagService.getById(id)
                  .doOnNext(tag -> log.debug("Resolved tag id {} -> {}", id, tag))
                  .doOnError(e -> log.error("Failed to resolve tag id {}: {}", id, e.getMessage(), e))
                  .onErrorResume(e -> Mono.empty()),
              Math.clamp(ids.size(), 1, 8)
            )
            .collectList()
            .map(Optional::of)
            .doOnNext(opt -> log.debug("Tags extracted (resolved): {}", opt))
            .onErrorResume(e -> {
              log.error("Tags resolution failed: {}", e.getMessage(), e);
              return Mono.just(Optional.empty());
            });
        })
        .orElse(Mono.just(Optional.empty()))
      )
      .switchIfEmpty(Mono.just(Optional.empty()));
  }

  private Mono<Optional<Correspondent>> extractCorrespondent(@NonNull String content, @NonNull PipelineConfiguration.ExtractionConfiguration extraction, String model) {
    return Mono.fromCallable(() -> Optional.ofNullable(correspondentModel.process(content, extraction.getCorrespondentPrompt(), model)))
      .subscribeOn(Schedulers.boundedElastic())
      .flatMap(opt -> opt
        .map(dto -> correspondentService.getById(dto.getCorrespondentId())
          .map(Optional::of)
          .onErrorResume(e -> {
            log.error("Correspondent getById failed: {}", e.getMessage(), e);

            return Mono.just(Optional.empty());
          })
        )
        .orElse(Mono.just(Optional.empty()))
      )
      .doOnSubscribe(s -> log.debug("Starting correspondent extraction"))
      .onErrorResume(e -> {
        log.error("Correspondent extraction failed: {}", e.getMessage(), e);
        return Mono.just(Optional.empty());
      })
      .switchIfEmpty(Mono.just(Optional.empty()));
  }

  private Mono<Optional<List<CustomField>>> extractCustomFields(@NonNull String content, @NonNull PipelineConfiguration.ExtractionConfiguration extraction, String model) {
    return Mono.fromCallable(() -> Optional.ofNullable(customFieldModel.process(content, extraction.getCustomFieldsPrompt(), model))) // may be null
      .subscribeOn(Schedulers.boundedElastic())
      .doOnSubscribe(s -> log.debug("Starting custom fields extraction"))
      .flatMap(optDto -> optDto
        .map(dto -> {
          var customFields = dto.getCustomFields();

          final List<Map.Entry<Integer, String>> entries = customFields.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .toList();

          return Flux.fromIterable(entries)
            .flatMapSequential(entry -> customFieldsService.getById(entry.getKey())
                .map(customField -> (CustomField) customField.toBuilder()
                  .value(entry.getValue())
                  .build()
                )
                .doOnNext(customField -> log.debug("Resolved custom field id {} -> {}", customField.getName(), customField.getValue()))
                .doOnError(e -> log.error("Failed to resolve custom field id {}: {}", entry.getKey(), e.getMessage(), e))
                .onErrorResume(e -> Mono.empty()),
              Math.clamp(entries.size(), 1, 8)
            )
            .collectList()
            .map(Optional::of)
            .doOnNext(opt -> log.debug("Custom fields extracted (resolved): {}", opt))
            .onErrorResume(e -> {
              log.error("Tags resolution failed: {}", e.getMessage(), e);
              return Mono.just(Optional.empty());
            });
        })
        .orElse(Mono.just(Optional.empty()))
      )
      .switchIfEmpty(Mono.just(Optional.empty()));
  }
}
