# Paperless-AI Pipeline

<div align="center">

[![Java](https://img.shields.io/badge/Java-25-orange.svg)](https://openjdk.java.net/projects/jdk/25/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Maven](https://img.shields.io/badge/Maven-4.0-blue.svg)](https://maven.apache.org/)
[![License](https://img.shields.io/badge/License-GPL--3.0--only-blue.svg)](LICENSE)

*AI-powered document processing pipeline for Paperless-ngx*

[Features](#-features) • [Quick Start](#-quick-start) • [Configuration](#-configuration) • [API](#-api-reference) • [Contributing](#-contributing)

</div>

## 📋 Overview

**Paperless-AI Pipeline** is a production-ready, headless service that automatically enriches documents in [Paperless-ngx](https://github.com/paperless-ngx/paperless-ngx) using AI-powered metadata extraction. Unlike existing tools, it supports multi-step processing pipelines with configurable OCR and AI providers, all managed through declarative YAML configuration.

### Why Paperless-AI Pipeline?

- **🚀 Complete Automation**: Scheduled polling finds documents, extracts text via OCR, enriches metadata with AI, and updates Paperless-ngx
- **🔧 YAML Configuration**: Define multiple processing pipelines with different rules, providers, and outputs
- **⚡ Parallel Processing**: AI metadata extraction runs in parallel for optimal performance
- **🔒 Production Ready**: Document-level locking, comprehensive error handling, and reactive architecture
- **🎯 Extensible**: Clean provider interfaces for easy integration of additional OCR and LLM services

## ✨ Features

### Core Capabilities
- **📊 AI Metadata Extraction**: Parallel extraction of titles, tags, correspondents, custom fields, and dates
- **🔍 OCR Processing**: PDF-to-text conversion with configurable providers (OpenAI GPT-4V ready)
- **📋 Multi-Pipeline Support**: Configure different processing rules for different document types
- **🔄 Automatic Polling**: Scheduled document discovery based on tag selectors
- **⚙️ Field Patching**: Apply tags, set correspondents, and update custom fields automatically

### Technical Highlights
- **☁️ Cloud-Native**: Stateless design, Docker containerization, horizontal scaling ready
- **⚡ Reactive Architecture**: Non-blocking I/O with Spring WebFlux and Project Reactor
- **🔐 Secure**: Token-based authentication, environment variable configuration
- **🧪 Tested**: Comprehensive unit and integration tests with WireMock
- **📈 Observable**: Structured logging and error handling throughout the pipeline

## 🚀 Quick Start

### Prerequisites

- Java 25+
- Paperless-ngx instance with API access
- OpenAI API key (or compatible API endpoint)

### Run with Docker

```bash
docker run -d \
  -e PAIF_PAPERLESS_BASE_URL=https://your-paperless-instance.com \
  -e PAIF_PAPERLESS_TOKEN=your-api-token \
  -e PAIF_OPENAI_API_KEY=your-provider-key \
  -v $(pwd)/config.yml:/app/config/application.yaml \
  ghcr.io/erhardt-labs/paperless-ai-flow:latest
```

### Build from Source

```bash
git clone https://github.com/erhardt-labs/paperless-ai-flow.git
cd paperless-ai-flow
./mvnw clean package
java -jar app/target/paperless-ai-flow-*.jar
```

### Container Builds and Releases

Images are built natively for AMD64 and ARM64. A push to `main` publishes
`main` and `latest-dev`; pull requests build both architectures without publishing.
Releases publish the version tag and `latest`, and create a GitHub Release.

To release, select **Actions → Release → Run workflow** on `main`. No version
input is required. Alternatively, run `./scripts/release.sh` locally on a clean
`main` synchronized with its upstream. The script requires Java 25, Python 3,
Git push access and atomic-push support. It chooses the next `YYYY.MM.N` tag
from local and remote tags using the local system month, updates all Maven
module versions, then commits and pushes `main` and the tag together. The
GitHub-hosted release uses the runner's UTC clock.

The GitHub workflow token must be allowed to push to `main` and create tags;
branch protection may require an appropriate bypass. If a local atomic push
fails, the release commit and tag remain local for inspection.

### Configuration

Create an `application.yaml` file:

```yaml
spring:
  ai:
    openai:
      api-key: ${PAIF_OPENAI_API_KEY}
      chat:
        base-url: ${PAIF_OPENAI_URL:https://api.openai.com/v1}

paperless:
  api:
    base-url: ${PAIF_PAPERLESS_BASE_URL}
    token: ${PAIF_PAPERLESS_TOKEN}
    ocr:
      patches_max: ${PAIF_OCR_PATCHES_MAX:30000}
  defaults:
    dpi: ${PAIF_OCR_DPI:300}
    minimum_dpi: ${PAIF_OCR_MINIMUM_DPI:150}
    models:
      ocr: ${PAIF_OCR_MODEL:gpt-6.1-terra}
      extraction: ${PAIF_EXTRACTION_MODEL:gpt-6-luna}
  pipelines:
    - name: invoices_processing
      selector:
        required-tags: ["inbox", "invoice"]
      polling:
        interval: 60s
        enabled: true
      extraction:
        title: true
        correspondent: true
        tags: true
        customFields: true
        createdDate: true
      patches:
        - action: add
          type: tag
          name: processed
        - action: drop
          type: tag
          name: inbox
```

**Upgrading:** Rename `OPENAI_API_KEY`, `PAPERLESS_BASE_URL`, and `PAPERLESS_TOKEN` by adding the
`PAIF_` prefix. The old names are no longer supported. The default provider is now OpenAI.
To keep using OpenRouter, set `PAIF_OPENAI_URL=https://openrouter.ai/api/v1`, supply an OpenRouter
key, and select model IDs supported by OpenRouter for both stages. Use the full versioned API root,
not the `/chat/completions` endpoint.

At startup the application sends an authenticated `GET /models` to the configured API root and
checks every global model and pipeline model override, including disabled pipelines. The provider
must expose an OpenAI-compatible model catalog and be reachable at startup. Startup fails on a
timeout, an authentication error, an invalid or paginated response, or a missing model; check the reported
model and its configuration. Expected validation failures are reported without a stack trace.
The validator uses Spring AI's effective chat connection settings. The same checks apply to every
provider; no provider-specific API root is enforced. A successful
catalog request does not verify chat completions, and a catalog entry does not guarantee image input
or structured output support; choose models that support the processing stages in which they are used.

Failed AI completion logs include the HTTP status and the provider's error, if available.
Provider errors are logged without filtering and may contain document data or credentials;
protect access to logs accordingly. OpenRouter can also report errors in an HTTP 200 response.

Move `paif.ocr-model` and `paif.parsing-model` to `paperless.defaults.models.ocr` and
`paperless.defaults.models.extraction`, rename `PAIF_PARSING_MODEL` to `PAIF_EXTRACTION_MODEL`,
and move pipeline `ocr.model` to `models.ocr`. The old model keys are no longer supported.

## 📖 How It Works

### Processing Pipeline

```mermaid
graph LR
    A[Document Polling] --> B[PDF Download]
    B --> C[OCR Processing]
    C --> D[AI Metadata Extraction]
    D --> E[Field Patching]
    E --> F[Update Paperless-ngx]
    F --> G[Mark Complete]
```

1. **Document Discovery**: Polls Paperless-ngx for documents matching tag selectors
2. **OCR Processing**: Downloads PDFs, converts to images, extracts text using AI
3. **Metadata Extraction**: Parallel AI processing extracts structured metadata:
   - **Title**: Generates meaningful document titles
   - **Tags**: Suggests relevant tags based on content
   - **Correspondent**: Identifies senders/organizations
   - **Custom Fields**: Extracts structured data (amounts, dates, etc.)
   - **Created Date**: Finds document creation/issue dates
4. **Field Patching**: Applies pipeline-specific updates (add/drop tags, set fields)
5. **Document Update**: Saves all enriched metadata back to Paperless-ngx

### AI Models

Each extraction type uses specialized AI models with:
- **Template Method Pattern**: Consistent processing across all extraction types
- **JSON Schema Validation**: Structured, validated outputs from AI models
- **Resource-Based Prompts**: Maintainable prompt templates in `src/main/resources/prompts/`
- **Error Recovery**: Graceful degradation when AI processing fails

## 🔧 Configuration

### Pipeline Structure

```yaml
paperless:
  pipelines:
    - name: "pipeline-name"              # Unique pipeline identifier
      selector:
        required-tags: ["tag1", "tag2"] # Documents must have ALL these tags
      polling:
        interval: 30s                   # How often to poll for documents
        enabled: true                   # Enable/disable this pipeline
      models:
        ocr: "gpt-6.2-sol"             # Optional: overrides the global OCR model
        extraction: "gpt-6.2-terra"    # Optional: overrides the global extraction model
      ocr:
        prompt: "custom prompt..."      # Optional: Custom OCR prompt
      extraction:                       # Configure which AI extractions to perform
        title: true
        createdDate: true
        correspondent: true
        tags: true
        customFields: true
      patches:                          # Apply these changes to documents
        - action: add                   # add, drop, or set
          type: tag                     # tag, correspondent, or custom_field
          name: "processed"
          value: "optional value"       # For custom fields
      removeInboxTags: false           # Remove inbox-style tags after processing
```

Each omitted pipeline model independently inherits its corresponding global default.

Boolean custom fields accept `true` or `false` (case-insensitive) from extraction
or patch configuration and are sent to Paperless as JSON booleans. Invalid
boolean values fail the document save rather than being silently converted.
Document-link values use a JSON array of document IDs encoded as a string in
the extraction response and are sent to Paperless as an array. Select values
must use a configured option ID; available options are included in the prompt.
Paperless HTTP save errors are logged with the document, pipeline, status and
custom-field IDs and types; response bodies are not included.

### OCR Resolution and Patch Budget

Each PDF page is rendered at `paperless.defaults.dpi` (default: `300`) unless
its pixel dimensions would exceed `paperless.api.ocr.patches_max` (default: `30000`).
Before rendering or sending the page, the application calculates
`ceil(width / 32) * ceil(height / 32)` and selects the highest fitting resolution,
never below `paperless.defaults.minimum_dpi` (default: `150`). Fractional effective
DPI preserves as much detail as the budget allows. These settings apply globally.

If even the minimum DPI exceeds the budget, processing fails with document/page
context and the required patch count; no partial OCR result is saved. The document
remains eligible for a later poll. All three settings must be positive integers,
and minimum DPI must not exceed preferred DPI; invalid settings fail startup.

[Patches](https://developers.openai.com/api/docs/guides/images-vision) are 32-by-32
pixel image regions, not compressed bytes. JPEG quality stays at `0.9`: stronger
JPEG compression would not reduce patches and could damage small text. Lower DPI
can also affect small-text recognition; the minimum DPI is an explicit quality floor.
The maximum is a local budget, not an increase to the provider's actual limit.
Model-specific preprocessing and other provider limits can still reject an image.

### Environment Variables

| Variable | Description | Required |
|----------|-------------|----------|
| `PAIF_PAPERLESS_BASE_URL` | Paperless-ngx API base URL | Yes |
| `PAIF_PAPERLESS_TOKEN` | Paperless-ngx API token | Yes |
| `PAIF_OPENAI_API_KEY` | API key for the selected AI provider | Yes |
| `PAIF_OPENAI_URL` | API root for both AI stages (default: `https://api.openai.com/v1`) | No |
| `PAIF_OCR_MODEL` | Default image-to-text model (`gpt-6.1-terra`) | No |
| `PAIF_EXTRACTION_MODEL` | Default model for all five metadata extractors (`gpt-6-luna`) | No |
| `PAIF_OCR_DPI` | Preferred OCR rendering DPI (`300`) | No |
| `PAIF_OCR_MINIMUM_DPI` | Minimum permitted OCR rendering DPI (`150`) | No |
| `PAIF_OCR_PATCHES_MAX` | Maximum calculated patches per OCR page (`30000`) | No |

### Advanced Configuration

#### Custom Prompts

Override default prompts for specific extractions:

```yaml
extraction:
  title: true
  titlePrompt: |
    Extract a concise title for this document.
    Format: [Type] [Company] [Date]
```

#### Multiple Pipelines

Configure different processing rules for different document types:

```yaml
pipelines:
  - name: invoices
    selector:
      required-tags: ["invoice", "inbox"]
    extraction:
      correspondent: true
      customFields: true
  - name: contracts  
    selector:
      required-tags: ["contract", "inbox"]
    extraction:
      title: true
      createdDate: true
```

## 🏗️ Architecture

### Multi-Module Structure

```
paperless-ai-flow/
├── app/                           # Main application module
│   ├── ai/                        # AI extraction models
│   ├── config/                    # Configuration management
│   ├── integration/               # Spring Integration pipeline
│   ├── ocr/                       # OCR processing
│   └── service/                   # Business logic services
└── paperless-ngx-client/         # External API client module
    ├── dtos/                      # Business domain objects
    ├── entities/                  # API response entities
    ├── mappers/                   # Entity-to-DTO conversion
    └── services/                  # Reactive API services
```

### Key Components

- **DocumentPollingIntegrationConfig**: Spring Integration pipeline orchestration
- **AbstractAiModel<T>**: Template pattern for consistent AI processing
- **DocumentMetadataExtractionService**: Parallel AI metadata extraction
- **PaperlessNgxApiClient**: Reactive Paperless-ngx API client
- **PdfOcrService**: PDF-to-image conversion and OCR processing

### Technology Stack

- **Java 25**: Modern language features and performance
- **Spring Boot 4.2**: Production-ready application framework
- **Spring Integration**: Pipeline orchestration and message processing
- **Spring AI 2.1**: Integration with OpenAI and other AI providers
- **Project Reactor**: Reactive programming for non-blocking I/O
- **Apache PDFBox**: PDF processing and image conversion

## 📚 API Reference

### Health Endpoints

| Endpoint | Description |
|----------|-------------|
| `/actuator/health` | Application health status |
| `/actuator/info` | Application information |

### Configuration Properties

See [Configuration](#-configuration) section for complete YAML structure.

### Logging

Structured logging with correlation IDs for traceability:

```
2024-01-20T10:30:00.123 INFO  [pipeline:invoices] [doc:12345] Starting metadata extraction
2024-01-20T10:30:02.456 DEBUG [pipeline:invoices] [doc:12345] Title extracted: 'Invoice Amazon 2024-01-20'
2024-01-20T10:30:05.789 INFO  [pipeline:invoices] [doc:12345] Document processing completed
```

## 🧪 Development

### Build Requirements

- Java 25+
- Maven 3.9+

### Build Commands

```bash
# Build all modules
./mvnw clean compile

# Run tests
./mvnw test

# Package application
./mvnw clean package

# Run locally
./mvnw spring-boot:run -pl app
```

### Testing

Comprehensive test coverage with:
- **Unit Tests**: All AI models and service components
- **Integration Tests**: WireMock for external API testing
- **Reactive Testing**: StepVerifier for async operations

```bash
# Run all tests
./mvnw verify

# Run specific module tests
./mvnw test -pl paperless-ngx-client
./mvnw test -pl app
```

### Docker Development

```bash
# Build image
docker build -t paperless-ai-flow .

# Run with local configuration
docker run --rm \
  -v $(pwd)/config:/app/config \
  -e PAIF_PAPERLESS_BASE_URL=http://localhost:8000 \
  -e PAIF_PAPERLESS_TOKEN=your-token \
  -e PAIF_OPENAI_API_KEY=your-key \
  paperless-ai-flow
```

## 📊 Monitoring

### Metrics

The application provides structured logging for monitoring:

- Document processing counts and durations
- AI extraction success/failure rates
- OCR processing performance
- Pipeline execution statistics

### Error Handling

Comprehensive error recovery:
- **Graceful Degradation**: Failed AI extractions don't stop processing
- **Document Locking**: Prevents concurrent processing of same document
- **Retry Logic**: Automatic retry for transient failures
- **Error Logging**: Detailed error information with correlation IDs

## 🤝 Contributing

We welcome contributions! Please see our [Contributing Guidelines](CONTRIBUTING.md) for details.

### Development Workflow

1. Fork the repository
2. Create a feature branch
3. Make your changes with tests
4. Run the test suite
5. Submit a pull request

### Code Style

- Follow existing Java conventions
- Use Lombok for reducing boilerplate
- Write comprehensive tests
- Document public APIs

## 📄 License

This project is licensed under the GNU General Public License v3.0 only - see the [LICENSE](LICENSE) file for details.

## 🙏 Acknowledgments

- [Paperless-ngx](https://github.com/paperless-ngx/paperless-ngx) for the excellent document management system
- [Spring AI](https://spring.io/projects/spring-ai) for seamless AI integration
- [OpenAI](https://openai.com/) for powerful AI models

---

<div align="center">

**[⬆ Back to Top](#paperless-ai-pipeline)**

Made with ❤️ by [Erhardt Labs](https://github.com/erhardt-labs)

</div>
