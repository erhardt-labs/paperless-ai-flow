package consulting.erhardt.paperless_ai_flow.configs;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

public class OpenAiStartupFailureAnalyzer extends AbstractFailureAnalyzer<OpenAiStartupValidationException> {

  @Override
  protected FailureAnalysis analyze(Throwable rootFailure, OpenAiStartupValidationException cause) {
    // The default reporter logs the supplied cause as a stack trace at DEBUG.
    return new FailureAnalysis(cause.getMessage(), null, null);
  }
}
