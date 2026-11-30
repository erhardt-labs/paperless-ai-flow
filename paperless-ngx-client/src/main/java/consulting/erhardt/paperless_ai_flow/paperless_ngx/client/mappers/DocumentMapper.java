package consulting.erhardt.paperless_ai_flow.paperless_ngx.client.mappers;

import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Correspondent;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.CustomField;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Document;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Tag;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.entities.DocumentPatchRequest;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.entities.DocumentResponse;
import lombok.NonNull;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;

import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.stream.Collectors;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface DocumentMapper {
  @Mapping(target = "id", source = "response.id")
  @Mapping(target = "title", source = "response.title")
  @Mapping(target = "createdDate", source = "response.createdDate")
  @Mapping(target = "content", source = "response.content")
  @Mapping(target = "correspondent", source = "correspondent")
  @Mapping(target = "customFields", source = "customFields")
  @Mapping(target = "tags", source = "tags")
  Document toDto(@NonNull DocumentResponse response, Correspondent correspondent, @NonNull List<CustomField> customFields, @NonNull List<Tag> tags);

  @Mapping(target = "title", source = "document.title")
  @Mapping(target = "created", source = "document.createdDate")
  @Mapping(target = "content", source = "document.content")
  @Mapping(target = "correspondentId", source = "document.correspondent", qualifiedByName = "mapCorrespondent")
  @Mapping(target = "customFields", source = "document.customFields", qualifiedByName = "mapCustomFields")
  @Mapping(target = "tagIds", source = "document.tags", qualifiedByName = "mapTagIds")
  @Mapping(target = "removeInboxTags", source = "removeInboxTags")
  DocumentPatchRequest toPatchRequest(@NonNull Document document, boolean removeInboxTags);

  default DocumentPatchRequest toPatchRequest(@NonNull Document document) {
    return toPatchRequest(document, false);
  }

  @Named("mapCorrespondent")
  default Integer mapCorrespondent(Correspondent correspondent) {
    if (correspondent == null) {
      return null;
    }

    return correspondent.getId();
  }

  @Named("mapCustomFields")
  default Map<Integer, ?> mapCustomFields(List<CustomField> customFields) {
    if (customFields == null) {
      return null;
    }

    return customFields.stream()
      .filter(cf -> cf.getValue() != null)
      .collect(Collectors.toMap(
        CustomField::getId,
        this::mapCustomFieldValue,
        (a, b) -> a
      ));
  }

  default Object mapCustomFieldValue(CustomField field) {
    if ("documentlink".equals(field.getDataType())) {
      var value = field.getValue();
      if (!value.matches("\\[\\s*(?:[1-9][0-9]*(?:\\s*,\\s*[1-9][0-9]*)*)?\\s*\\]")) {
        throw new IllegalArgumentException("Invalid document link value for custom field ID " + field.getId());
      }
      var ids = value.substring(1, value.length() - 1).trim();
      if (ids.isEmpty()) {
        return List.of();
      }
      try {
        return Arrays.stream(ids.split(","))
          .map(String::trim)
          .map(Integer::valueOf)
          .toList();
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("Invalid document link value for custom field ID " + field.getId());
      }
    }

    if (!"boolean".equals(field.getDataType())) {
      return field.getValue();
    }

    if ("true".equalsIgnoreCase(field.getValue())) {
      return true;
    }
    if ("false".equalsIgnoreCase(field.getValue())) {
      return false;
    }
    throw new IllegalArgumentException("Invalid boolean value for custom field ID " + field.getId());
  }

  @Named("mapTagIds")
  default List<Integer> mapTagIds(List<Tag> tags) {
    if (tags == null) {
      return null;
    }

    return tags.stream()
      .map(Tag::getId)
      .toList();
  }
}
