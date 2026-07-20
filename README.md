# Fun Interface Implementation Marker Plugin

An IntelliJ IDEA / Android Studio plugin that adds gutter icons beside Kotlin `fun interface` declarations and their implementations, making it easy to spot which interfaces are wired up — and to navigate between declaration and implementation in one click.

## Features

- **Two-state declaration icon** — distinct gutter icons for fun interfaces that *have* implementations vs. those that don't yet. Catches dead / stale APIs at a glance.
- **Implementation icon** — icon beside named functions that are used as fun interface implementations via `::functionName`.
- **Bidirectional navigation** — click a declaration icon to jump to implementations, or an implementation icon to jump to the interface.
- **Smart detection** — lambdas, function references, property references, SAM conversions, and fun interface used as a function return type.
- **Quick action** — press `Ctrl+Alt+F` (Windows/Linux) or `Cmd+Alt+F` (macOS) to list implementations at the caret.
- **Responsive on large projects** — reference searches are dispatched via IntelliJ's slow-line-marker pipeline, so highlighting never blocks the editor.

## Supported Patterns

### 1. Lambda argument
```kotlin
fun interface OnClickListener {
    fun onClick(view: View)
}

val listener = OnClickListener { view -> println("Clicked") }   // lambda → impl icon
```

### 2. Function reference
```kotlin
internal fun handleClick(view: View) { … }                      // fn ref → impl icon on handleClick

val listener = OnClickListener(::handleClick)
```

### 3. SAM conversion via property type
```kotlin
val listener: OnClickListener = { view -> println("Clicked") }  // lambda → impl icon
val listener2: OnClickListener = ::handleClick                  // fn ref  → impl icon
```

### 4. Property reference into a fun-interface constructor (DI-style)
```kotlin
fun interface IsGdprExperienceUseCase : () -> Boolean

internal interface AppConfigRepository {
    val isGdprEnabled: Boolean
}

@Provides
fun provideIsGdprExperienceUseCase(
    repo: AppConfigRepository
): IsGdprExperienceUseCase = IsGdprExperienceUseCase(repo::isGdprEnabled)   // property ref → impl
```

### 5. Fun interface as a function return type
```kotlin
fun provide(): IsGdprExperienceUseCase = ::computeFlag           // SAM at return site
```

## Installation

### From Disk (Development)
1. Build the plugin: `./gradlew buildPlugin`
2. In IntelliJ IDEA: **Settings** → **Plugins** → ⚙️ → **Install Plugin from Disk…**
3. Select `build/distributions/fun-interface-marker-plugin-1.1.1.zip`
4. Restart the IDE

### From JetBrains Marketplace
*Coming soon — search for "Fun Interface Implementation Marker".*

## Usage

### Declaration-side gutter
Every `fun interface` gets an icon on its name identifier.

- **Has implementations** → coloured icon; click shows a picker (or jumps directly when there's only one).
- **No implementations yet** → greyed-out icon with "No implementations" tooltip.

### Implementation-side gutter
Named functions passed to a fun interface via `::functionName` get an icon on their name identifier. Click navigates to the fun interface; if the function is used for multiple interfaces, a picker appears.

Lambdas deliberately do **not** get a second gutter icon — they're visually tied to their call site already, and doubling up would just clutter the margin.

### Keyboard Shortcut (`Ctrl+Alt+F` / `Cmd+Alt+F`)
Behaviour is caret-aware:
- On a `fun interface` → list all its implementations.
- On a named function → list every fun interface that function implements.
- Elsewhere → list every implementation project-wide.

## Requirements

- **IntelliJ IDEA 2024.1+** / **Android Studio Jellyfish (2023.3.1) or newer** (builds 241 – 261.*)
- Kotlin plugin enabled
- Java 17+

## Compatibility

| Aspect          | Supported                                        |
| --------------- | ------------------------------------------------ |
| IDE build range | 241 – 261.* (IntelliJ 2024.1 – 2025.3)           |
| Languages       | Kotlin only (Java SAM interfaces are not marked) |
| Kotlin mode     | Both the legacy compiler and K2                  |
| Scope           | Production sources (test roots excluded)         |

## Configuration

No configuration required — the plugin works out of the box. Gutter icons can be toggled globally under **Settings → Editor → General → Gutter Icons** (categories "Fun interface declarations" and "Fun interface implementations").

## Development

### Building from source
```bash
git clone https://code.corp.indeed.com/atregub/kofin.git
cd kofin

./gradlew buildPlugin    # produces build/distributions/*.zip
./gradlew runIde         # opens a sandbox IDE for manual testing
```

### Project structure
```
src/main/
├── kotlin/com/funinterface/plugin/
│   ├── analysis/    — fun-interface detection and implementation search
│   ├── actions/     — Ctrl+Alt+F editor action
│   ├── icons/       — icon constants
│   └── markers/     — gutter-icon providers (declaration + implementation)
└── resources/
    ├── META-INF/plugin.xml
    └── icons/       — SVGs (light + _dark variants)
```

## Known Limitations

- Only detects direct call-site and type-reference usages (no tracking through variable reassignment).
- Kotlin only — Java SAM interfaces and Java callers are not marked.
- The "no implementations" state reflects production sources only; impls that live exclusively in test sources are treated as absent.

## Contributing

Pull requests are welcome!

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/thing`)
3. Commit your changes
4. Push and open a Pull Request

## License

Apache License 2.0 — see `LICENSE`.

## Support

Issues and suggestions: open a GitLab issue or contact `support@example.com`.

## Changelog

### 1.1.1
- Fixes multi-second IDE freezes: the gutter-marker search no longer holds a non-cancellable read lock while the EDT waits for the write lock.
- Marker collection now runs sequentially on the daemon thread (previously `parallelStream()` on the fork-join common pool, where `ProgressManager.checkCanceled()` was a no-op and the read lock was never released).
- Reverse lookup (function → fun interface) now uses a single cached project-wide index instead of a per-declaration project-wide reference search, so a per-file highlight pass is O(1) per declaration instead of O(declarations × project size).

### 1.1.0
- Distinct icon for fun interfaces with no implementations yet.
- Detects property-reference SAM conversions (`::someVal`) — fixes the DI `@Provides` factory pattern.
- Detects fun interface used as a function return type (`fun provide(): Foo = …`).
- Gutter icons computed off the EDT via `collectSlowLineMarkers` — large files stay responsive.
- Search scope restricted to Kotlin production sources; test roots excluded.
- Plugin no longer requires the Android plugin; works in plain IntelliJ IDEA Community.
- Bumped supported range to IntelliJ 2024.1 – 2025.3 (builds 241 – 253.*).
- Removed legacy tool window, orphaned icon references, and dead code.

### 1.0.0
- Initial release — gutter icons for fun interfaces and implementations, bidirectional navigation, `Ctrl+Alt+F` action, support for lambdas, function references, and SAM conversions.

---

Made for the Kotlin community.
