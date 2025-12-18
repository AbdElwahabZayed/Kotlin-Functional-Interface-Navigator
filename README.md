# Fun Interface Implementation Marker Plugin

An IntelliJ IDEA / Android Studio plugin that adds gutter icons beside Kotlin fun interface declarations and their implementations, making it easy to navigate between fun interfaces and the code that implements them.

## Features

- **Gutter Icons**: Visual markers beside fun interface declarations and implementations
- **Navigation**: Click icons to navigate between fun interfaces and their implementations
- **Internal Function Detection**: Special highlighting for internal functions used as implementations
- **Tool Window**: Overview of all fun interfaces and implementations in your project
- **Quick Action**: Press `Ctrl+Alt+F` to find implementations at cursor

## Supported Patterns

The plugin detects the following fun interface implementation patterns:

### 1. Lambda Expressions
```kotlin
fun interface OnClickListener {
    fun onClick(view: View)
}

// Lambda implementation - shows icon
val listener = OnClickListener { view ->
    println("Clicked")
}
```

### 2. Function References
```kotlin
// Function reference - shows icon
internal fun handleClick(view: View) {
    println("Handled")
}

val listener = OnClickListener(::handleClick)
```

### 3. SAM Conversion
```kotlin
// SAM conversion - shows icon
val listener: OnClickListener = { view ->
    println("SAM conversion")
}
```

## Installation

### From Disk (Development)
1. Build the plugin: `./gradlew buildPlugin`
2. In IntelliJ IDEA: **Settings** → **Plugins** → ⚙️ → **Install Plugin from Disk**
3. Select `build/distributions/fun-interface-marker-plugin-1.0.0.zip`
4. Restart IDE

### From JetBrains Marketplace (Coming Soon)
Search for "Fun Interface Implementation Marker" in the plugin marketplace.

## Usage

### Gutter Icons

**Fun Interface Declaration**:
- Icon appears beside `fun interface` declarations
- Click to see all implementations
- Shows count of implementations in tooltip

**Implementations**:
- Icon appears beside lambdas and function references
- Click to navigate to fun interface declaration
- Internal functions are specially marked

### Tool Window

Open the **Fun Interface Implementations** tool window (typically on the right sidebar):
- Tree view of all fun interfaces
- Expandable list of implementations per interface
- Double-click to navigate to source
- Refresh button to update the view

### Keyboard Shortcut

Press `Ctrl+Alt+F` (Windows/Linux) or `Cmd+Alt+F` (macOS):
- On fun interface: Shows all implementations
- On function: Shows which fun interfaces it implements
- Elsewhere: Shows all implementations in project

## Requirements

- IntelliJ IDEA 2023.2+ or Android Studio Hedgehog+
- Kotlin plugin enabled
- Java 17+

## Configuration

The plugin works out-of-the-box with no configuration needed.

## Compatibility

- **Platform**: IntelliJ IDEA 2023.2 - 2024.1.*
- **Language**: Kotlin only (Java SAM interfaces not supported)
- **Detection**: Direct implementations only (call-site detection)

## Development

### Building from Source

```bash
# Clone the repository
git clone https://github.com/yourusername/fun-interface-marker-plugin.git
cd fun-interface-marker-plugin

# Build the plugin
./gradlew buildPlugin

# Run in IDE sandbox for testing
./gradlew runIde
```

### Project Structure

```
src/main/kotlin/com/funinterface/plugin/
├── icons/              # Icon loading
├── markers/            # Line marker providers (gutter icons)
├── analysis/           # PSI analysis and implementation detection
├── navigation/         # Navigation handlers
├── toolwindow/         # Tool window implementation
└── actions/            # Keyboard actions
```

### Running Tests

```bash
./gradlew test
```

## Known Limitations

- Only detects direct implementations (call-site)
- Does not track implementations through variable reassignments
- Kotlin fun interfaces only (Java SAM interfaces not supported)
- Performance may degrade on very large projects (10K+ files)

## Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

1. Fork the repository
2. Create your feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

## License

This project is licensed under the Apache License 2.0 - see the LICENSE file for details.

## Support

If you encounter any issues or have suggestions:
- Open an issue on GitHub
- Contact: support@example.com

## Changelog

### 1.0.0 (Initial Release)
- Gutter icons for fun interfaces and implementations
- Bidirectional navigation
- Tool window with tree view
- Ctrl+Alt+F find action
- Support for lambdas, function references, and SAM conversions
- Internal function detection and marking

## Screenshots

*Coming soon - add screenshots of the plugin in action*

---

Made with ❤️ for the Kotlin community
