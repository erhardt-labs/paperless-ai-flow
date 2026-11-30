package consulting.erhardt.paperless_ai_flow.ai.models;

import tools.jackson.databind.ObjectMapper;
import consulting.erhardt.paperless_ai_flow.ai.dtos.TitleExtraction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TitleExtractionModelTest {

  @Mock
  private OpenAiChatModel openAiChatModel;

  @Mock
  private ObjectMapper objectMapper;

  private TitleExtractionModel titleExtractionModel;

  @BeforeEach
  void setUp() {
    titleExtractionModel = new TitleExtractionModel(openAiChatModel, objectMapper, "test-extraction");
  }

  @Test
  void getUserPrompt_shouldReturnPromptWithDocumentContent() {
    // Given
    var documentContent = "Sample invoice document content with important information";

    // When
    var result = titleExtractionModel.getUserPrompt(documentContent);

    // Then
    assertThat(result).isNotNull();
    assertThat(result).contains("### Document content:");
    assertThat(result).contains("```");
    assertThat(result).contains(documentContent);
    assertThat(result).endsWith("```\n");
  }

  @Test
  void getUserPrompt_shouldHandleEmptyContent() {
    // Given
    var documentContent = "";

    // When
    var result = titleExtractionModel.getUserPrompt(documentContent);

    // Then
    assertThat(result).isNotNull();
    assertThat(result).contains("### Document content:");
    assertThat(result).contains("```");
  }

  @Test
  void getUserPrompt_shouldHandleNullContent() {
    // Given
    String documentContent = null;

    // When & Then - Should throw NullPointerException due to @NonNull annotation
    org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class, () -> {
      titleExtractionModel.getUserPrompt(documentContent);
    });
  }

  @Test
  void process_shouldRequestStructuredOutputAndDeserializeResponse() throws Exception {
    var response = mock(ChatResponse.class);
    var generation = mock(Generation.class);
    var message = mock(AssistantMessage.class);
    var expected = new TitleExtraction("Invoice");
    when(openAiChatModel.call(any(Prompt.class))).thenReturn(response);
    when(response.getResult()).thenReturn(generation);
    when(generation.getOutput()).thenReturn(message);
    when(message.getText()).thenReturn("{\"title\":\"Invoice\"}");
    when(objectMapper.readValue("{\"title\":\"Invoice\"}", TitleExtraction.class)).thenReturn(expected);

    assertThat(titleExtractionModel.process("Invoice contents", null, null)).isEqualTo(expected);

    var prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(openAiChatModel).call(prompt.capture());
    var options = (OpenAiChatOptions) prompt.getValue().getOptions();
    assertThat(options.getModel()).isEqualTo("test-extraction");
    assertThat(options.getResponseFormat().getType()).isEqualTo(OpenAiChatModel.ResponseFormat.Type.JSON_SCHEMA);
    assertThat(options.getResponseFormat().getJsonSchema()).isEqualTo(titleExtractionModel.getJsonSchema());
    assertThat(prompt.getValue().getInstructions().getLast().getText()).contains("Invoice contents");
  }
}
