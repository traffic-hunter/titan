# Contributing to Titan

Titan is a community project.
We welcome contributions from everyone.

By submitting a contribution, you confirm that you have the right to provide
it and agree that it may be distributed under the project's
[Apache License 2.0](../../LICENSE).

- Environment: Java 21

## Code Style

- Titan generally uses JSpecify for nullness annotations. Avoid `Optional` unless it clearly improves the API, and prefer explicit nullness control.
- Every main package outside the benchmarks and `test-support` is `@NullMarked`, and NullAway fails the build when a value that may be null reaches code that expects non-null. A new package gets a `package-info.java` with `@NullMarked`. Mark what may be null with `@Nullable`. Tests are not checked.
- Add a space before control-flow parentheses such as `if` and `while`.
```java
class Foo {
    
    // OK
    void bar() {
        if (true) {
            // do something
        }
    }
    
    // NO
    void bar() {
        if(true) {
            // do something
        }
    }
}
```

- Order class members as static fields, instance fields, constructors, then methods. Nested interfaces, enums, and classes go last. The logger comes first, followed by a blank line.
  IntelliJ IDEA picks up this order from `.idea/codeStyles`; run `Code > Rearrange Code` before committing.
- Checkstyle enforces the space after control-flow keywords, unused or redundant imports, tabs, the trailing newline, modifier order, member order, and the logger position. The rules live in `config/checkstyle/checkstyle.xml` and run as part of `./gradlew build`.
- The Checker Framework's Resource Leak Checker runs on every compile and fails the build when a `Buffer` can go unreleased. A method that takes over a buffer marks the parameter `@Owning`; an accessor that hands out a borrowed buffer marks its return `@NotOwning`. The checker cannot follow a buffer into a collection, a lambda, or a field released later in `close()`. In those places, add `@SuppressWarnings("resourceleak")` with a one-line comment saying who releases the buffer.
- Tests are not checked at compile time. Instead they run with Netty leak detection at the paranoid level, and a test class fails when a buffer it allocated is garbage-collected without being released. A test releases every buffer it allocates. A mock that stands in for a channel releases the buffers it is handed, as a real channel would.
- Avoid blocking API calls inside event-loop code. If blocking work is unavoidable, discuss it with a maintainer first.
- When a method has four or more parameters, place each parameter on its own line. Use the same style for three parameters when the parameter names are long.
```java

public void foo(
        String a, 
        String b, 
        String c
) {
    // do something
}
```

## Contribution Convention

Keep each contribution small enough to review with confidence.
If a change touches unrelated behavior, split it into separate commits or separate pull requests.

Use branch names that describe the work area and intent.
For example, `feature-monitor`, `feature-destination-backup`, or `release/0.7.2`.

Write commit messages as short imperative sentences.
Do not use prefixes such as `feat:`, `fix:`, or `test:`.
Good examples:

- `Add destination backup system`
- `Propagate connect failure during finish connect`
- `Document file buffer ownership`

Before opening a pull request, run the smallest meaningful verification command for the change.
For shared core behavior, prefer a broader test command.

Common validation commands:

```bash
./gradlew test
./gradlew checkstyleMain checkstyleTest
./gradlew :core:test
./gradlew :titan-stomp:test
./gradlew :titan-spring-client:test
./gradlew checkApiCompatibility
cd titan-cli && go test ./...
```

## API Compatibility

Titan compares every Maven-published module with the configured released API
baseline, which defaults to `0.9.2`. The report covers public and protected
bytecode and source signatures in `titan-bootstrap`, `titan-core`, `titan-stomp`,
`titan-client`, `titan-spring-client`, `titan-dispatch`, and `titan-monitor`.

Run the check before changing a public type, constructor, method, field, or
implemented interface:

```bash
./gradlew checkApiCompatibility
```

Reports are written to `<module>/build/reports/japicmp/`. A different released
version can be inspected locally with
`-PapiBaselineVersion=<version>`.

Titan does not guarantee compatibility between `0.x` releases. Before 1.0, the
task reports API changes without failing the build. Use strict mode only when
checking a compatibility promise against an accepted stable baseline:

```bash
./gradlew checkApiCompatibility -PapiCompatibilityStrict=true
```

The bytecode check does not cover YAML keys or documented runtime behavior.
Treat changes to `titan-env.yml`, `spring.titan`, delivery semantics, and default
values as public contract changes and include migration notes when they change.

Open pull requests as drafts while the design is still changing.
Mark the pull request ready only after the implementation, tests, and documentation are aligned.

Use the repository pull request template.
Keep the sections focused:

- `Motivation`: explain the problem or reason for the change.
- `Modification`: describe what changed in the code.
- `Result`: describe the outcome and include validation commands.

Do not include local editor files, generated caches, secrets, or unrelated formatting changes.
If a change requires follow-up work, mention it clearly in the pull request body instead of hiding it in the diff.
