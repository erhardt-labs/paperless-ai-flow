package consulting.erhardt.paperless_ai_flow.services;

import consulting.erhardt.paperless_ai_flow.ai.ocr.OcrClient;
import consulting.erhardt.paperless_ai_flow.configs.PipelineConfiguration;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.dtos.Document;
import consulting.erhardt.paperless_ai_flow.paperless_ngx.client.services.DocumentService;
import org.icepdf.core.pobjects.PDimension;
import org.icepdf.core.pobjects.Page;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.content.Media;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PdfOcrServiceTest {

  @ParameterizedTest
  @CsvSource({
    "144, 144, 100, 320, 320",
    "144, 72, 100, 448, 224",
    "72, 144, 30000, 300, 600"
  })
  void sendsBudgetedJpegAndPreservesPageOrder(float widthPoints, float heightPoints,
                                             int patchesMax, int expectedWidth, int expectedHeight) {
    var documentService = mock(DocumentService.class);
    var ocrClient = mock(OcrClient.class);
    var service = spy(new PdfOcrService(documentService, ocrClient, configuration(300, 150, patchesMax)));
    var pdf = pdf(widthPoints, heightPoints);
    var pipeline = pipeline();
    var document = Document.builder().id(1691).build();
    when(documentService.downloadById(1691)).thenReturn(Mono.just(new byte[]{1}));
    doAnswer(invocation -> Flux.defer(() -> Flux.just(
      service.renderPageToImage(pdf, 0, 1691, pipeline.getName()),
      service.renderPageToImage(pdf, 1, 1691, pipeline.getName()))))
      .when(service).convertPdfToImages(any(), eq(1691), eq("test"));

    var sizes = new ArrayList<BufferedImage>();
    when(ocrClient.extractText(eq(pipeline), any(Media.class))).thenAnswer(invocation -> {
      var media = invocation.getArgument(1, Media.class);
      var image = ImageIO.read(new ByteArrayInputStream(media.getDataAsByteArray()));
      sizes.add(image);
      return Mono.just("text-" + sizes.size());
    });

    StepVerifier.create(service.processDocument(document, pipeline))
      .expectNext("# Page 1\n\ntext-1\n\n# Page 2\n\ntext-2").verifyComplete();
    assertThat(sizes).hasSize(2).allSatisfy(image -> {
      assertThat(image.getWidth()).isEqualTo(expectedWidth);
      assertThat(image.getHeight()).isEqualTo(expectedHeight);
      assertThat(OcrRenderPlan.patches(image.getWidth(), image.getHeight())).isLessThanOrEqualTo(patchesMax);
    });
    verify(ocrClient, times(2)).extractText(eq(pipeline), any());
  }

  @Test
  void rendersAnInBudgetPageAtConfiguredPreferredDpi() {
    var service = new PdfOcrService(mock(DocumentService.class), mock(OcrClient.class),
      configuration(240, 150, 30000));
    var image = service.renderPageToImage(pdf(72, 144), 0, 1691, "test");
    assertThat(image.getWidth()).isEqualTo(240);
    assertThat(image.getHeight()).isEqualTo(480);
    image.flush();
  }

  @Test
  void doesNotCallOcrOrReturnPartialTextWhenALaterPageCannotFitAtMinimumDpi() {
    var documentService = mock(DocumentService.class);
    var ocrClient = mock(OcrClient.class);
    var service = spy(new PdfOcrService(documentService, ocrClient, configuration(300, 150, 100)));
    var pdf = pdf(144, 144);
    when(pdf.getPageTree().getPage(1).getSize(anyInt(), anyFloat(), anyFloat()))
      .thenAnswer(invocation -> new PDimension(1000f * invocation.<Float>getArgument(2),
        1000f * invocation.<Float>getArgument(2)));
    when(documentService.downloadById(1691)).thenReturn(Mono.just(new byte[]{1}));
    doAnswer(invocation -> Flux.defer(() -> Flux.just(
      service.renderPageToImage(pdf, 0, 1691, "test"),
      service.renderPageToImage(pdf, 1, 1691, "test"))))
      .when(service).convertPdfToImages(any(), eq(1691), eq("test"));

    StepVerifier.create(service.processDocument(Document.builder().id(1691).build(), pipeline()))
      .expectErrorSatisfies(error -> assertThat(error)
        .hasMessageContaining("document 1691", "pipeline 'test'", "page 2",
          "minimum DPI 150", "maximum 100"))
      .verify();
    verifyNoInteractions(ocrClient);
  }

  private org.icepdf.core.pobjects.Document pdf(float widthPoints, float heightPoints) {
    var pdf = mock(org.icepdf.core.pobjects.Document.class, RETURNS_DEEP_STUBS);
    for (var index = 0; index < 2; index++) {
      var page = mock(Page.class);
      when(pdf.getPageTree().getPage(index)).thenReturn(page);
      when(page.getSize(anyInt(), anyFloat(), anyFloat())).thenAnswer(invocation -> {
        var scale = invocation.<Float>getArgument(2);
        return new PDimension(widthPoints * scale, heightPoints * scale);
      });
    }
    return pdf;
  }

  private PipelineConfiguration configuration(int dpi, int minimumDpi, int patchesMax) {
    return PipelineConfiguration.builder()
      .api(PipelineConfiguration.ApiConfiguration.builder().baseUrl("http://localhost").token("test-token")
        .ocr(PipelineConfiguration.OcrApiConfiguration.builder().patchesMax(patchesMax).build()).build())
      .defaults(PipelineConfiguration.DefaultsConfiguration.builder().dpi(dpi).minimumDpi(minimumDpi).build())
      .build();
  }

  private PipelineConfiguration.PipelineDefinition pipeline() {
    return PipelineConfiguration.PipelineDefinition.builder().name("test")
      .selector(PipelineConfiguration.SelectorConfiguration.builder().build()).build();
  }
}
