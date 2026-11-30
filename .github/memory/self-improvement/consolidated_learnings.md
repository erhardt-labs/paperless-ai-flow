# Consolidated Learnings

## Release Workflow Testing
- Normalize copied POM versions to a non-release baseline in release-script test
  fixtures. Hard-coded prior tags become stale after each real release and can
  make the computed version equal the copied POM version, leaving the mocked
  Maven update with nothing to commit before the test reaches its target behavior.

## GHCR Container Metadata
- Add `org.opencontainers.image.source`, `org.opencontainers.image.description`,
  and `org.opencontainers.image.licenses` as build labels. For multi-platform
  images, mirror the OCI metadata as index annotations with Buildx
  `imagetools create --annotation index:org.opencontainers.image.description=...`;
  per-platform labels alone do not set metadata on the index. Determine the SPDX
  license identifier from `LICENSE`, not a potentially stale README badge.

## Memory Bank Creation & Management

### Memory Bank Structure Pattern
**Core Principle:** Memory bank files follow a hierarchical relationship with clear separation of concerns.

**File Hierarchy:**
1. `projectbrief.md` - Foundation document (requirements, features, success criteria)
2. `productContext.md` - Product rationale (problems solved, user value, market gap)
3. `systemPatterns.md` - Architecture and design patterns
4. `techContext.md` - Technology stack and technical decisions
5. `activeContext.md` - Current work state and decisions
6. `progress.md` - Status tracking and implementation roadmap

**Implementation Guidelines:**
- Each file focuses on its specific purpose without duplicating content
- Content builds upon previous files in the hierarchy
- Maintain actionable, decision-ready information throughout
- Use consistent formatting and section organization

### Documentation as Persistent Knowledge
**Pattern: Memory Bank as Single Source of Truth**
- Memory resets require complete reliance on documented knowledge
- Every architectural decision must include rationale for future reference
- Active context bridges sessions by capturing current work state and open decisions
- Technical context captures not just "what" but "why" for technology choices

**Rationale:** Ensures continuity across sessions and provides complete context for implementation decisions.

## Project Analysis & Documentation

### Structured Project Breakdown Pattern
**Approach:** Systematic decomposition of complex project descriptions into organized documentation components.

**Process:**
1. Extract core requirements and constraints
2. Identify key architectural patterns and decisions
3. Document technology choices with trade-offs
4. Capture current state and next steps
5. Create implementation roadmap with priorities

**Benefits:** Enables comprehensive understanding and provides clear implementation guidance.

### Technical Decision Documentation
**Pattern: Decision Context + Rationale + Trade-offs**
- Document not just the decision but the reasoning behind it
- Capture alternatives considered and why they were rejected
- Include future considerations and potential evolution paths
- Link decisions to specific project constraints or requirements

**Example Applications:**
- Lombok vs Records decision with team consistency rationale
- Provider pattern for vendor lock-in prevention
- Stateless design for horizontal scaling enablement

## API Integration & External Dependencies

### Paperless Custom Field Values
- Keep LLM custom-field output as strings, but serialize boolean values as JSON booleans and document links as JSON arrays of document IDs for Paperless; reject invalid inputs before sending.
- Select fields require option IDs, not labels. Include their available options in the extraction prompt.
- A Paperless 500 may have several causes; server-side traceback and version are needed to confirm a diagnosis.

### API Documentation Integration Pattern
**Approach:** Create dedicated reference files for critical external APIs that directly impact implementation decisions.

**Structure:**
- **Overview** - API purpose and relevance to project
- **Authentication methods** - with recommendations for project context
- **Core endpoints** - organized by usage priority for the project
- **Integration points** - specific implementation guidance
- **Implementation priorities** - high/medium/low based on project needs

**Benefits:** Centralizes API knowledge, informs architecture decisions, enables accurate implementation planning.

### External API Impact on Architecture
**Pattern: API-Driven Design Decisions**
- API capabilities directly influence idempotency strategy (custom fields for state storage)
- Authentication methods determine service architecture (token-based for headless)
- Bulk operations availability affects performance optimization approaches
- API versioning requirements impact compatibility and error handling design

**Implementation Guidelines:**
- Review API documentation before finalizing architecture patterns
- Update activeContext when API knowledge changes implementation approach
- Document API-specific constraints in technical decision rationale

## Multi-Module Architecture & Reactive Programming

### Multi-Module Maven Pattern
**Core Principle:** Split external integrations into dedicated client modules for better maintainability, testability, and reuse.

**Structure:**
- **Application module:** Business logic, domain services, pipeline orchestration
- **Client modules:** External API integration, response mapping, configuration
- **Dependency flow:** Application depends on clients, never the reverse

**Benefits:**
- Independent testing and development of integration vs business logic
- Clear boundaries prevent coupling between external APIs and domain logic
- Client modules can be versioned and reused across projects
- Compilation boundaries enforce architectural constraints

**Implementation Guidelines:**
- Keep API response entities separate from business domain DTOs using dedicated mappers
- Isolate WebClient configuration and authentication in client modules
- Use proper Maven scope (compile vs runtime) for shared dependencies

### Reactive-First Architecture Pattern
**Core Principle:** Use Mono/Flux throughout the entire stack, not just at HTTP boundaries, for consistent non-blocking I/O.

**Implementation Strategy:**
- **Service Layer:** All methods return Mono<T> or Flux<T> for async operations
- **Data Access:** Use reactive repository patterns and WebClient for all I/O
- **Error Handling:** Leverage reactive error operators (onErrorMap, onErrorResume)
- **Testing:** Use reactor-test StepVerifier for async testing

**Benefits:**
- Consistent programming model across all layers
- Better resource utilization through non-blocking I/O
- Natural backpressure handling for streaming operations
- Improved scalability under high concurrent load

**Key Patterns:**
- **AbstractReactivePagedService:** Reusable pattern for handling paginated API responses with backpressure
- **Reactive Composition:** Chain operations using flatMap, map, and filter operators
- **Error Propagation:** Maintain meaningful error context through reactive chains

### Client Module Separation Pattern
**Pattern: Dedicated External Integration Modules**
- **Purpose:** Isolate external API concerns from business logic
- **Structure:** Complete client with entities, DTOs, mappers, services, and configuration
- **Testing:** Independent test suite with WireMock for external API mocking
- **Configuration:** Self-contained configuration classes and properties

**Rationale:** Enables independent evolution of integration logic without affecting core business functionality. Facilitates testing, maintenance, and potential reuse in other projects.

## AI Processing & Spring AI Integration

### Spring AI 2 OpenAI-compatible Requests
- `OpenAiHttpClientBuilderCustomizer` can register an OkHttp interceptor on the SDK-backed client; OpenRouter completion errors may appear in HTTP 200 JSON responses.
- `OpenAiChatModel` requires `OpenAiChatOptions` for model-specific options; generic `ChatOptions` can fail at runtime.
- The configured OpenAI base URL is the API root. Include `/v1` for OpenRouter (`https://openrouter.ai/api/v1`) and verify request paths with WireMock.
- Resolve effective chat connection settings with `OpenAiAutoConfigurationUtil.resolveCommonProperties`; chat-level URL and key override common connection details.
- Spring AI 2.1's OpenAI SDK model page reports no next page unconditionally, and its transport builder lacks redirect controls; catalog validation must preserve these safeguards separately.
- Model catalog membership does not establish vision or structured-output capability.
- Configure Lombok `lombok.jacksonized.jacksonVersion += 3` so generated builders work with Jackson 3.

### Template Method Pattern for AI Processing
**Core Principle:** Consistent AI processing flow with customizable extraction logic using AbstractAiModel<T> template method pattern.

**Structure:**
```java
AbstractAiModel<T> {
  // Template method - consistent processing flow
  process(String content): T
  
  // Abstract methods for customization
  getSystemPrompt(): String
  getUserPrompt(String content): String  
  getJsonSchema(): String
  getResponseClass(): Class<T>
  getDefaultModel(): String
}

// Concrete implementations for each metadata type
TitleExtractionModel extends AbstractAiModel<TitleDto>
TagExtractionModel extends AbstractAiModel<TagsDto>
CorrespondentExtractionModel extends AbstractAiModel<CorrespondentDto>
CustomFieldExtractionModel extends AbstractAiModel<CustomFieldsDto>
```

**Benefits:**
- **Consistency:** All AI processing follows identical pattern
- **Extensibility:** New extraction types require minimal implementation
- **Maintainability:** Changes to core processing logic affect all implementations
- **Testability:** Abstract template enables consistent mocking and testing

### Parallel AI Processing Pattern
**Core Principle:** Optimize AI metadata extraction performance through parallel reactive processing.

**Implementation with Mono.zip():**
```java
// Run AI extractions in parallel when enabled
var titleMono = extraction.isTitle() ? 
  extractTitle(content) : Mono.just(Optional.empty());
var tagsMono = extraction.isTags() ?
  extractTags(content) : Mono.just(Optional.empty());
var correspondentMono = extraction.isCorrespondent() ?
  extractCorrespondent(content) : Mono.just(Optional.empty());
var customFieldsMono = extraction.isCustomFields() ?
  extractCustomFields(content) : Mono.just(Optional.empty());

return Mono.zip(titleMono, tagsMono, correspondentMono, customFieldsMono)
  .map(results -> buildDocumentMetadata(results));
```

**Benefits:**
- **Performance:** Parallel AI calls reduce total processing time significantly
- **Fault tolerance:** Individual extraction failures don't break entire process
- **Configuration-driven:** Boolean flags enable selective processing
- **Resource efficiency:** Schedulers.boundedElastic() optimizes blocking AI calls

### Resource-Based Configuration Pattern
**Core Principle:** Externalize AI prompts and JSON schemas for maintainability and version control.

**Structure:**
```
src/main/resources/
├── prompts/                    # AI prompt templates (Markdown)
│   ├── title.md               # Title extraction prompt
│   ├── tags.md                # Tag extraction prompt
│   ├── correspondent.md       # Correspondent extraction prompt
│   └── custom-fields.md       # Custom fields extraction prompt
└── schemas/                   # JSON Schema definitions
    ├── title.json             # Title response schema
    ├── tags.json              # Tags response schema
    ├── correspondent.json     # Correspondent response schema
    └── custom-fields.json     # Custom fields response schema
```

**Implementation:**
- **FileUtils.readFileFromResources()** for loading prompt templates and schemas
- **JSON Schema enforcement** via OpenAI ResponseFormat for structured output
- **Version control friendly:** Plain text files enable collaborative prompt engineering
- **Environment separation:** Different prompts per environment possible

**Benefits:**
- **Maintainability:** Non-developers can edit prompts without code changes
- **Version control:** Track prompt changes alongside code changes
- **Testing:** Easy to create test-specific prompts and schemas
- **Flexibility:** Runtime prompt loading enables A/B testing

### Spring AI Structured Output Pattern
**Core Principle:** Leverage Spring AI framework with JSON Schema for reliable, structured AI responses.

**Implementation:**
```java
OpenAiChatOptions.builder()
  .model(getDefaultModel())                     // Configurable model selection
  .responseFormat(new ResponseFormat(           // Structured output
    ResponseFormat.Type.JSON_SCHEMA, 
    getJsonSchema()))
  .build();

Prompt prompt = new Prompt(                     // Message composition
  List.of(systemMessage, userMessage), 
  chatOptions);
```

**Benefits:**
- **Reliability:** JSON Schema validation ensures consistent response format
- **Framework integration:** Spring AI abstracts provider-specific details
- **Model flexibility:** Easy switching between OpenAI models (gpt-4, gpt-4o-mini, etc.)
- **Error handling:** Structured responses enable predictable error processing

### Configuration-Driven AI Processing
**Pattern: Boolean Flag Control for Selective Extraction**
- **Purpose:** Enable/disable specific AI extractions based on pipeline requirements
- **Configuration:** extraction.title, extraction.tags, extraction.correspondent, extraction.customFields boolean flags
- **Performance benefit:** Skip unnecessary AI calls when metadata type not needed
- **Cost optimization:** Reduce API usage by processing only required extractions

**Implementation Guidelines:**
- Use Optional.empty() for disabled extractions to maintain consistent return types
- Parallel processing structure remains consistent regardless of enabled extractions
- Configuration changes require no code modifications

## Spring Integration & Message-Driven Architecture

### Spring Integration Pipeline Pattern
**Core Principle:** Use channel-based message flow for document processing orchestration with proper error isolation.

**Architecture:**
```java
@Configuration
@EnableIntegration
@IntegrationComponentScan
@EnableScheduling
public class DocumentPollingIntegrationConfig {
  
  @Scheduled(fixedRate = 30000)           // Automated polling
  @ServiceActivator(                      // Processing steps
    inputChannel = "pollingChannel",
    outputChannel = "metadataExtractChannel"
  )
}
```

**Channel Flow Design:**
- **pollingChannel (QueueChannel):** Buffering for document intake with capacity management
- **metadataExtractChannel (DirectChannel):** Immediate OCR processing without buffering
- **metadataResultChannel (DirectChannel):** Immediate AI processing and final handling

**Benefits:**
- **Decoupling:** Each processing step is independent and testable
- **Error isolation:** Failures in one document don't affect others in the pipeline
- **Scalability:** Message channels provide natural backpressure handling
- **Message context:** Pipeline headers maintain context across processing steps

### Message Context Pattern
**Pattern: Pipeline Context via Message Headers**
- **Purpose:** Maintain processing context (pipeline definition, name) across integration steps
- **Implementation:** MessageBuilder.withPayload().setHeader() for context propagation
- **Error handling:** Return null from service activators to terminate message flow on errors
- **Type safety:** Cast message headers to appropriate types (PipelineDefinition, String)

**Rationale:** Enables stateless processing while maintaining necessary context for logging and configuration decisions.

### Channel Type Selection Strategy
**Pattern: QueueChannel for Buffering, DirectChannel for Processing**
- **QueueChannel:** Use for intake channels where buffering and flow control needed (pollingChannel with 100 capacity)
- **DirectChannel:** Use for immediate processing steps where instant handoff desired
- **Configuration separation:** Dedicated ChannelConfig class for Spring Integration infrastructure

**Benefits:** Optimized flow control based on processing characteristics and resource requirements.

## Reactive Utility Patterns

### PatchOps Conditional Operation Pattern
**Core Principle:** Provide elegant reactive composition for conditional value application.

**Implementation:**
```java
@UtilityClass
public class PatchOps {
  public <T, M> Mono<M> applyIfPresent(
    @NonNull Mono<M> current,
    @NonNull Mono<T> source,
    @NonNull BiFunction<M, T, M> applier
  ) {
    return current.flatMap(cur -> source
      .map(val -> applier.apply(cur, val))
      .defaultIfEmpty(cur)
    );
  }
}
```

**Benefits:**
- **Type safety:** Generic types ensure compile-time correctness for conditional operations
- **Readability:** More expressive than nested flatMap/map chains for conditional logic
- **Reusability:** Common conditional reactive pattern extracted to utility class
- **Null safety:** Lombok @NonNull ensures parameter validation at method boundaries

**Usage Guidelines:**
- Use for conditional document enrichment where source value may be Optional/empty
- BiFunction pattern enables clean transformation of current value with source value
- defaultIfEmpty ensures original value returned when source is empty

## Refactoring Strategies

### Reactive Migration Pattern
**Approach:** Systematic conversion from blocking to reactive programming model.

**Migration Steps:**
1. **Identify I/O boundaries** - all network calls, database access, file operations
2. **Convert return types** - methods return Mono<T> instead of T, Flux<T> instead of List<T>
3. **Replace blocking calls** - WebClient instead of RestTemplate, reactive repositories
4. **Update composition** - use flatMap, map instead of imperative control flow
5. **Error handling** - convert try/catch to reactive error operators

**Critical Considerations:**
- Ensure proper error propagation through reactive chains
- Maintain meaningful error messages and context
- Convert all synchronous service calls to reactive composition patterns
- Test reactive flows with StepVerifier and reactor-test

## Document Update & API Integration Patterns

### Document Update Pattern with Custom Serialization
**Core Principle:** Handle external API compatibility requirements through custom Jackson serializers while maintaining type safety.

**Implementation:**
```java
@Jacksonized
@Builder
@Value
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DocumentPatchRequest {
  @JsonProperty("custom_fields")
  @JsonSerialize(using = MapAsArraySerializer.class)
  Map<Integer, ?> customFields;
  
  @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
  LocalDate created;
  
  @NonNull
  @Builder.Default
  Boolean removeInboxTags = false;
}
```

**Key Features:**
- **@JsonInclude(NON_NULL):** Only serialize non-null fields for efficient partial updates
- **Custom serialization:** Handle external API format requirements (e.g., Map to Array conversion)
- **@JsonFormat:** Ensure proper date/time serialization for API compatibility
- **Builder defaults:** Provide sensible defaults with @Builder.Default annotation
- **Immutable design:** @Value with @Builder for thread-safe operations

**Benefits:**
- **API compatibility:** Meet external system requirements without compromising internal type safety
- **Partial updates:** PATCH operations only include changed fields
- **Type safety:** Compile-time validation prevents serialization errors
- **Testability:** Easy to create test instances and verify serialization behavior

### Custom Serialization Pattern for External API Compatibility
**Core Principle:** When external APIs require specific JSON formats that don't match Java object models, implement custom Jackson serializers.

**MapAsArraySerializer Example:**
The serializer writes `{field, value}` entries with typed values, including
booleans and document-ID arrays, instead of treating every value as a string.

**Implementation Guidelines:**
- **Understand target format:** Analyze external API documentation to determine exact JSON structure required
- **Implement ValueSerializer<T>:** Create a Jackson 3 serializer for specific type transformations
- **Use @JsonSerialize annotation:** Apply serializer to specific fields needing custom handling
- **Test thoroughly:** Validate both serialization output and API compatibility

**Rationale:** Enables seamless integration with external APIs that have non-standard JSON requirements while maintaining clean, type-safe internal models.

### Immutable Entity Pattern with Lombok
**Core Principle:** Create thread-safe, predictable API request/response entities using Lombok's immutable patterns.

**Pattern Implementation:**
```java
@Jacksonized           // Jackson integration with Lombok
@Builder              // Builder pattern for flexible object creation
@Value                // Immutable class with automatic getters
@JsonInclude(JsonInclude.Include.NON_NULL)  // Conditional serialization
public class ApiRequestEntity {
  @JsonProperty("field_name")
  String fieldValue;
  
  @NonNull
  @Builder.Default
  Boolean defaultField = false;
}
```

**Key Annotations:**
- **@Jacksonized:** Enables Jackson deserialization with Lombok @Builder
- **@Builder:** Provides fluent API for object creation with optional fields
- **@Value:** Creates immutable class with final fields and automatic getters
- **@JsonProperty:** Maps Java field names to external API field names
- **@NonNull with @Builder.Default:** Enforces non-null constraints with sensible defaults

**Benefits:**
- **Thread safety:** Immutable objects safe for concurrent use
- **Predictability:** Objects cannot be modified after creation, reducing bugs
- **Builder flexibility:** Easy to create objects with optional fields
- **Jackson compatibility:** Seamless JSON serialization/deserialization
- **Compile-time validation:** @NonNull prevents null pointer exceptions

### Integration Testing Pattern with External API Validation
**Core Principle:** Use WireMock with JSON Schema validation to ensure comprehensive external API compatibility testing.

**Testing Structure:**
```java
@SpringBootTest
@ExtendWith(WireMockExtension.class)
class ExternalApiIntegrationTest {
  
  @BeforeEach
  void setupMocks() {
    // Mock external API responses with exact format matching
    stubFor(patch(urlEqualTo("/api/documents/123"))
      .withRequestBody(matchingJsonPath("$.custom_fields[*].field"))
      .willReturn(aResponse().withStatus(200)));
  }
  
  @Test
  void testApiCompatibility() {
    // Test actual request serialization matches expected format
    var request = DocumentPatchRequest.builder()
      .customFields(Map.of(1, "value"))
      .build();
      
    // Verify request serialization
    var json = objectMapper.writeValueAsString(request);
    assertThat(json).matches(jsonSchemaFromResource("schemas/request.json"));
  }
}
```

**Key Components:**
- **WireMock:** Mock external API endpoints with realistic responses
- **JSON Schema validation:** Validate request/response structure compatibility
- **RequestBody matching:** Verify outgoing requests match expected format
- **Integration scope:** Test complete serialization/deserialization cycle

**Benefits:**
- **API compatibility assurance:** Catch breaking changes before production
- **Realistic testing:** Mock responses match actual external API behavior
- **Regression prevention:** Automated validation prevents compatibility issues
- **Documentation:** Tests serve as executable API compatibility documentation

## Build & Testing

### GitHub Actions Release Pushes
- Pushes made with `GITHUB_TOKEN` do not start other workflows. The manual release
  workflow explicitly calls the shared continuous and release builds after pushing.
- Reusable workflows in the same run share an artifact namespace; include the
  build mode and architecture in digest artifact names.

### Maven Multi-Module Build Rule (Critical)
- **Never use `-pl`** (e.g. `mvn test -pl app`): `app` depends on `paperless-ngx-client`, and isolated module builds break reactor order, dependency resolution and Lombok/MapStruct annotation processing.
- Always run from the project root: `./mvnw test`, `./mvnw test verify`, `./mvnw clean install`.

### Docker Build Context and Lombok
- Copy each applicable `lombok.config` into the Docker build stage before compiling; otherwise Lombok may generate code using defaults that differ from local and CI builds.
- The root config selects Jackson 3 annotations for `@Jacksonized`; the app config also carries annotation-copy settings.

### Unit Testing Strategy
- Quick coverage wins: test object creation, configuration validation, pipeline setup and error handling with simple mocks.
- Avoid unnecessary Mockito stubbing (strict stubs fail); rely on existing WireMock tests for client HTTP behavior.
- Do not let tests process real PDFs in `PdfOcrService` (can hang) - mock dependencies; test OCR configuration/pipeline instead.
- Use JaCoCo reports to find the lowest-coverage areas and prioritize them.
- Watch DTO differences: `Document` vs `DocumentResponse` use different field names (`createdDate` vs `created`); Spring AI `Media` needs a `Resource`, not a byte array.

## Document Processing Pipeline

### Capacity-Aware Queue Polling
- `DocumentPollingIntegrationConfig` uses a fixed-capacity `QueueChannel` (25) for backpressure.
- Poll with `take(queue.remainingCapacity())` and send non-blocking via `send(message, 0)`.
- Lock documents with `IdLockRegistryService.tryLock`; always unlock when the queue is full or processing fails to avoid lock leaks.
- Keep pipeline context (definition, name) in message headers throughout the flow.

## PDF Processing (ICEpdf)
- PDF-to-image uses ICEpdf (`org.icepdf.os:icepdf-core`) instead of PDFBox for better OCR quality.
- ICEpdf baseline is 72 DPI: rendering scale is selected DPI / 72f. Preferred DPI and its quality floor are configured globally; use the actual `Page.getSize` calculation for budget selection so float rounding matches rendering.
- Image patches depend on pixel dimensions (`ceil(width / 32) * ceil(height / 32)`), not JPEG byte size. Enforce the configured budget before raster allocation and fail if minimum DPI cannot fit.
- Always `dispose()` ICEpdf `Document` in `finally`; handle `PDFSecurityException` for encrypted PDFs.
- Run blocking rendering on `Schedulers.boundedElastic()`.

## Constructor-Bound Configuration Defaults
- Lombok builder defaults do not supply missing constructor-bound Spring properties. Resolve absent boxed constructor arguments and nested objects explicitly; test omitted and partially populated sections with `Binder`, as well as environment-placeholder overrides.
