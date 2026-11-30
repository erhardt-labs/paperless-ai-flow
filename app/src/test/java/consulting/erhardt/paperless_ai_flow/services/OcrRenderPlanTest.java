package consulting.erhardt.paperless_ai_flow.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Dimension;
import java.util.function.DoubleFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OcrRenderPlanTest {

  @Test
  void keepsPreferredResolutionWhenWithinBudget() {
    var plan = OcrRenderPlan.select(300, 150, 30000, dimensions(595, 842));
    assertThat(plan.getDpi()).isEqualTo(300f);
    assertThat(plan.getWidth()).isEqualTo(2479);
    assertThat(plan.getHeight()).isEqualTo(3508);
  }

  @ParameterizedTest
  @CsvSource({
    "1440, 1440, 30000",
    "1000, 1800, 18000",
    "1, 400000, 30000",
    "400000, 1, 30000",
    "1536, 1536, 30000"
  })
  void findsHighestFittingResolutionWithExactPatchCeilings(double width, double height, int maximum) {
    var dimensions = dimensions(width, height);
    var plan = OcrRenderPlan.select(300, 150, maximum, dimensions);
    assertThat(plan.getDpi()).isBetween(150f, Math.nextDown(300f));
    assertThat(plan.patches()).isLessThanOrEqualTo(maximum);
    assertThat(plan.getWidth()).isEqualTo(dimensions.apply(plan.getDpi()).width);
    assertThat(plan.getHeight()).isEqualTo(dimensions.apply(plan.getDpi()).height);

    var next = dimensions.apply(Math.nextUp(plan.getDpi()));
    assertThat(OcrRenderPlan.patches(next.width, next.height)).isGreaterThan(maximum);
  }

  @Test
  void acceptsAnImageExactlyAtBudgetWithoutReducingDpi() {
    var plan = OcrRenderPlan.select(288, 144, 30000, dimensions(1600, 1200));
    assertThat(plan.getDpi()).isEqualTo(288f);
    assertThat(plan.patches()).isEqualTo(30000);
  }

  @Test
  void acceptsMinimumDpiWhenItIsTheOnlyFittingResolution() {
    DoubleFunction<Dimension> dimensions = dpi ->
      new Dimension(dpi <= 150 ? 320 : 321, 320);
    var plan = OcrRenderPlan.select(300, 150, 100, dimensions);
    assertThat(plan.getDpi()).isEqualTo(150f);
    assertThat(plan.patches()).isEqualTo(100);
  }

  @Test
  void failsWhenMinimumDpiExceedsBudget() {
    assertThatThrownBy(() -> OcrRenderPlan.select(300, 150, 30000, dimensions(3000, 3000)))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("preferred DPI 300", "minimum DPI 150", "38416 patches", "maximum 30000");
  }

  @Test
  void countsLargeRasterDimensionsWithoutIntegerOverflow() {
    assertThat(OcrRenderPlan.patches(Integer.MAX_VALUE, Integer.MAX_VALUE))
      .isEqualTo(4503599627370496L);
    assertThat(OcrRenderPlan.patches(32, 32)).isEqualTo(1);
    assertThat(OcrRenderPlan.patches(33, 32)).isEqualTo(2);
  }

  private DoubleFunction<Dimension> dimensions(double widthPoints, double heightPoints) {
    return dpi -> new Dimension((int) (widthPoints * dpi / 72), (int) (heightPoints * dpi / 72));
  }
}
