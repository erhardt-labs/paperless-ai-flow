package consulting.erhardt.paperless_ai_flow.services;

import lombok.Value;

import java.awt.Dimension;
import java.util.function.DoubleFunction;

@Value
class OcrRenderPlan {
  float dpi;
  int width;
  int height;

  long patches() {
    return patches(width, height);
  }

  static long patches(int width, int height) {
    return ((width + 31L) / 32) * ((height + 31L) / 32);
  }

  static OcrRenderPlan select(int preferredDpi, int minimumDpi, int patchesMax,
                              DoubleFunction<Dimension> dimensionsAtDpi) {
    var preferred = atDpi(preferredDpi, dimensionsAtDpi);
    if (preferred.patches() <= patchesMax) {
      return preferred;
    }

    var fitting = atDpi(minimumDpi, dimensionsAtDpi);
    if (fitting.patches() > patchesMax) {
      throw new IllegalStateException(
        "OCR patch budget cannot be met: preferred DPI %d, minimum DPI %d requires %d patches (%dx%d), maximum %d"
          .formatted(preferredDpi, minimumDpi, fitting.patches(), fitting.width, fitting.height, patchesMax));
    }

    var upper = (float) preferredDpi;
    // Search the actual renderer dimensions: patch ceilings and float scales have step boundaries.
    for (var iteration = 0; iteration < 64; iteration++) {
      var middle = fitting.dpi + (upper - fitting.dpi) / 2f;
      if (middle == fitting.dpi || middle == upper) {
        break;
      }
      var candidate = atDpi(middle, dimensionsAtDpi);
      if (candidate.patches() <= patchesMax) {
        fitting = candidate;
      } else {
        upper = middle;
      }
    }
    return fitting;
  }

  private static OcrRenderPlan atDpi(float dpi, DoubleFunction<Dimension> dimensionsAtDpi) {
    var dimensions = dimensionsAtDpi.apply(dpi);
    return new OcrRenderPlan(dpi, Math.max(1, dimensions.width), Math.max(1, dimensions.height));
  }
}
