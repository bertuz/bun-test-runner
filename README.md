# Bun Test Runner

An IntelliJ plugin that runs `bun test` from the editor gutter and shows the results in the test tree.

- Gutter icons for `describe`, `test` and `it`, with modifiers such as `.only`, `.skipIf()` and `.each()`
- Run a single test, a block, a file or a directory
- Live results in the test tree
- Debugging with breakpoints, if the JetBrains Bun plugin and Node.js are installed
- Navigation from a result or a stack trace to the source

## How it works

```mermaid
flowchart TD
    gutter[BunTestLineMarkerContributor] -->|"offers to run"| producer[BunTestConfigurationProducer]
    producer -->|"creates"| config[BunTestConfiguration]
    config -->|"starts"| handler[BunTestProcessHandler]
    handler -->|"runs"| bun["bun test --inspect-wait --reporter=junit"]
    bun -->|"sends live events"| client[BunInspectorClient]
    client -->|"passes messages"| events[BunInspectorEvents]
    events -->|"adds, starts and finishes tests"| tree[BunTestTree]
    bun -->|"writes a report on exit"| report[BunJUnitReport]
    report -->|"supplies missing results"| tree
    tree -->|"publishes service messages"| ide[Test tree of the IDE]
```

The live events come from the `TestReporter` domain of the Bun inspector. They are not sufficient on their own:

- Bun can exit before it sends all the events.
- Bun sends no events with `--parallel`.
- Some failures, such as a timeout, have no error event.

The JUnit report contains these results, so `BunTestTree` uses it to complete the tree when Bun exits.

A file is a Bun test file when it imports `bun:test`. A file without that import also qualifies when it has a Bun
test name, belongs to a project with `bun.lock`, `bun.lockb` or `bunfig.toml`, and does not import another framework.

The working directory is the nearest directory with a `package.json` or a `bunfig.toml`.

## Debugging

The debug support is optional. It wraps the debug adapter of the
[JetBrains Bun plugin](https://plugins.jetbrains.com/plugin/25668), which runs on Node.js.

```mermaid
sequenceDiagram
    participant P as This plugin
    participant B as bun test --inspect-wait --timeout=0
    participant A as JetBrains debug adapter
    P->>B: starts and subscribes to the test events
    P->>A: starts after the connection to Bun
    A->>B: attaches and sets the breakpoints
    A->>B: starts the tests
    B-->>P: sends the test events
    B-->>A: sends the pauses
```

The adapter ends the session if Bun does not listen yet, so the plugin starts it only after its own connection.
The option `--timeout=0` is necessary because the time at a breakpoint counts as test time.

The adapter uses the `intellij.platform.dap` API, which can change between IDE versions.

## Limitations

- With `--parallel`, the tree fills when the run ends.
- If you stop a run, the tree keeps only the results that Bun already sent.
- There is no coverage or "Rerun Failed Tests" support.
- A debug session does not support `--parallel`.

## Development

Requires JDK 25 and an IDE of version 2026.3 or later. The tests also need Bun and Node.js.

```sh
./gradlew runIde       # starts a separate IDE with the plugin
./gradlew test
./gradlew buildPlugin  # writes the zip to build/distributions
```

Gradle downloads IntelliJ IDEA. To use an installed IDE instead, add this option:

```sh
-PlocalIdePath="/Applications/IntelliJ IDEA.app"
```

To install the plugin, use **Settings | Plugins | ⚙ | Install Plugin from Disk** and select the zip.

## License

Copyright (C) 2026 Matteo Bertamini

This program is free software: you can redistribute it and/or modify it under the terms of the
[GNU Affero General Public License](LICENSE), either version 3 of the License, or (at your option) any later version.

---

<p align="center">
  <a href="https://www.bertamini.net"><img src=".github/assets/signature.svg" width="48" alt="Matteo Bertamini's signature: a hand-drawn smiley face"></a>
</p>
