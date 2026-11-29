# GitHub Copilot Instructions for Java Development

## Session Startup and Memory Workflow (Mandatory)

Before starting any task in a new session:

1. Read `AGENTS.md`.
2. Read `.github/instructions/memory-bank.instructions.md`.
3. Read `.github/instructions/self-improvement.instructions.md`, then review learnings:
    - `.github/memory/self-improvement/consolidated_learnings.md`
    - recent notes in `.github/memory/self-improvement/raw_reflection_log.md` (local-only)
4. Read all core memory files in `.github/memory/`:
    - `projectbrief.md`
    - `productContext.md`
    - `activeContext.md`
    - `systemPatterns.md`
    - `techContext.md`
    - `progress.md`
5. Read local task notes in `.github/memory/tasks/`:
    - `_index.md` (local-only)
    - current task file (s), if they exist

After finishing any task:

1. Update `.github/memory/activeContext.md`.
2. Update `.github/memory/progress.md`.
3. Update `.github/memory/tasks/_index.md` (local-only).
4. Create or update the related task file in `.github/memory/tasks/` (local-only).
5. Append a reflection to `.github/memory/self-improvement/raw_reflection_log.md`, then consolidate durable insights
   into `.github/memory/self-improvement/consolidated_learnings.md` (pruning the raw log). See
   `.github/instructions/self-improvement.instructions.md`.

Repository-specific rule:

- Use `.github/memory/` only; do not create `.github/memory-bank/`.
- Keep `.github/memory/tasks/` local-only and untracked except `.gitkeep`.
- `consolidated_learnings.md` is committed; `raw_reflection_log.md` is local-only.

## Code Style Guidelines

- **Always use Java 25 features** when applicable (virtual threads, pattern matching, record patterns, string templates, etc.)
- **Write clean and simple code** - prefer readability over cleverness
- **Use `var` for local variable declarations** whenever type inference is clear and improves readability
- **Write all comments in English** - use clear, concise explanations
- **Prefer Stream API** for data processing and collection operations whenever possible

## Commit Workflow

- Commit completed work regularly in small, coherent, reviewable slices.
- After every completed independently validated implementation unit, inspect the working-tree diff and explicitly assess
  whether it forms a coherent commit slice before starting the next task.
- Propose the commit immediately when it is coherent; otherwise document the dependency that makes deferring the commit
  necessary and reassess after the next completed unit.
- Keep each commit focused on one independently understandable concern; do not mix refactoring, behavior changes,
  generated files, and unrelated cleanup.
- Run the smallest relevant validation before committing and include tests with the change they protect.
- Use clear imperative commit messages that describe the resulting change.
- Extract a `NEON-XXXX` ticket identifier from the current branch name when one is present and prefix the commit subject
  with
  `<type>(<ticket>):`, for example `feature(NEON-1474): extract document query service`.
- When no `NEON-XXXX` identifier is present in the branch name, use the standard `<type>:` prefix instead.

## Framework Requirements

### Lombok Usage

- **Always use Lombok annotations** for boilerplate code reduction
- **Prefer `@Value`** for immutable data classes instead of Java records
- **Use `@Builder`** for complex object construction
- **Use `@RequiredArgsConstructor`** for dependency injection
- **Apply `@Slf4j`** for logging instead of manual logger declarations
- **Utilize `@Data`, `@AllArgsConstructor`, `@NoArgsConstructor`** as appropriate

### MapStruct Usage

- **Always use MapStruct** for object mapping between different types
- **Create dedicated mapper interfaces** with `@Mapper` annotation
- **Use `componentModel = "spring"` for Spring integration**
- **Leverage mapping annotations** like `@Mapping`, `@Mappings` for field customization

## Examples

### Good:

```java
// Use Lombok @Value instead of records
@Value
@Builder
public class UserDto {
    String name;
    String email;
    boolean active;
}

// Use Lombok for service classes
@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;

    // Process data using streams with var
    public List<UserDto> getActiveUsers() {
        var activeUsers = userRepository.findAll().stream()
                .filter(User::isActive)
                .map(userMapper::toDto)
                .toList();

        log.info("Found {} active users", activeUsers.size());
        return activeUsers;
    }
}

// Use MapStruct for mapping
@Mapper(componentModel = "spring")
public interface UserMapper {
    UserDto toDto(User user);

    @Mapping(target = "id", ignore = true)
    User toEntity(UserDto userDto);

    List<UserDto> toDtoList(List<User> users);
}
```

### Avoid:

```java
// Don't use Java records - prefer Lombok @Value
public record UserDto(String name, String email, boolean active) {
}

// Don't write manual constructors/getters when Lombok can generate them
public class UserService {
    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }
}

// Don't write manual mapping logic - use MapStruct
public UserDto mapToDto(User user) {
    return UserDto.builder()
            .name(user.getName())
            .email(user.getEmail())
            .active(user.isActive())
            .build();
}
```

## Additional Notes
* Leverage Java 25 pattern matching with Lombok classes
* Use virtual threads for concurrent operations
* Apply enhanced instanceof with pattern variables
* Combine Lombok builders with Stream operations for fluent APIs
* Use MapStruct's advanced features like custom mapping methods and qualifiers
