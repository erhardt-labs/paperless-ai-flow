package consulting.erhardt.paperless_ai_flow.ai.ocr;

import consulting.erhardt.paperless_ai_flow.configs.PipelineConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.util.MimeTypeUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OcrExtractionModelTest {

    @Mock
    private OpenAiChatModel openAiChatModel;

    private OcrExtractionModel ocrExtractionModel;

    @BeforeEach
    void setUp() {
        ocrExtractionModel = new OcrExtractionModel(openAiChatModel, "global-ocr");
    }

    @Test
    void shouldCreatePipelineDefinitionWithModel() {
        // Given
        var model = "gpt-4-vision-preview";
        var customPrompt = "Extract text from this image";

        // When
        var pipelineDefinition = createPipelineDefinition(model, customPrompt);

        // Then
        assertThat(pipelineDefinition).isNotNull();
        assertThat(pipelineDefinition.getOcr()).isNotNull();
        assertThat(pipelineDefinition.getModels().getOcr()).isEqualTo(model);
        assertThat(pipelineDefinition.getOcr().getPrompt()).isEqualTo(customPrompt);
    }

    @Test
    void shouldCreatePipelineDefinitionWithNullPrompt() {
        // Given
        var model = "gpt-4o";

        // When
        var pipelineDefinition = createPipelineDefinition(model, null);

        // Then
        assertThat(pipelineDefinition).isNotNull();
        assertThat(pipelineDefinition.getOcr()).isNotNull();
        assertThat(pipelineDefinition.getModels().getOcr()).isEqualTo(model);
        assertThat(pipelineDefinition.getOcr().getPrompt()).isNull();
    }

    @Test
    void shouldCreateTestMedia() {
        // When
        var media = createTestMedia();

        // Then
        assertThat(media).isNotNull();
        assertThat(media.getMimeType()).isEqualTo(MimeTypeUtils.IMAGE_JPEG);
    }

    @Test
    void shouldCreateOcrExtractionModel() {
        // When
        var model = new OcrExtractionModel(openAiChatModel, "global-ocr");

        // Then
        assertThat(model).isNotNull();
    }

    @Test
    void shouldRequireNonNullPipelineDefinition() {
        // Given
        var media = createTestMedia();

        // When & Then
        var result = ocrExtractionModel.extractText(null, media);

        // Should fail due to null pipeline definition
        assertThrows(NullPointerException.class, () -> {
            result.block();
        });
    }

    @Test
    void shouldRequireNonNullMedia() {
        // Given
        var pipelineDefinition = createPipelineDefinition("gpt-4o", "test");

        // When & Then
        var result = ocrExtractionModel.extractText(pipelineDefinition, null);

        // Should fail due to null media
        assertThrows(NullPointerException.class, () -> {
            result.block();
        });
    }

    @Test
    void shouldSendConfiguredPromptAndImageToModel() {
        var response = mock(ChatResponse.class);
        var generation = mock(Generation.class);
        var message = mock(AssistantMessage.class);
        when(openAiChatModel.call(any(Prompt.class))).thenReturn(response);
        when(response.getResult()).thenReturn(generation);
        when(generation.getOutput()).thenReturn(message);
        when(message.getText()).thenReturn("Extracted text");
        var media = createTestMedia();

        assertThat(ocrExtractionModel.extractText(createPipelineDefinition("gpt-4o", "Read this"), media).block())
                .isEqualTo("Extracted text");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(openAiChatModel).call(prompt.capture());
        assertThat(prompt.getValue().getOptions().getModel()).isEqualTo("gpt-4o");
        var userMessage = (UserMessage) prompt.getValue().getInstructions().getFirst();
        assertThat(userMessage.getText()).isEqualTo("Read this");
        assertThat(userMessage.getMedia()).containsExactly(media);
    }

    private PipelineConfiguration.PipelineDefinition createPipelineDefinition(String model, String prompt) {
        var ocr = PipelineConfiguration.OcrConfiguration.builder()
                .prompt(prompt)
                .build();

        var selector = PipelineConfiguration.SelectorConfiguration.builder()
                .build();

        return PipelineConfiguration.PipelineDefinition.builder()
                .name("test-pipeline")
                .selector(selector)
                .ocr(ocr)
                .models(PipelineConfiguration.ModelsConfiguration.builder().ocr(model).build())
                .build();
    }

    private Media createTestMedia() {
        return new Media(MimeTypeUtils.IMAGE_JPEG, new org.springframework.core.io.ByteArrayResource("test-image-data".getBytes()));
    }
}
