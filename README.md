# LazyMatrix

<p align="center">
  <img src="docs/lazymatrix-hero.webp" alt="Animated 3D grid. A white frame moves across it, and only the cells inside the frame rise and light up" width="100%">
</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.kishore-bot/lazymatrix"><img src="https://img.shields.io/maven-central/v/io.github.kishore-bot/lazymatrix?style=for-the-badge&logo=apachemaven&logoColor=white&label=Maven%20Central" alt="Latest LazyMatrix version on Maven Central"></a>
  <img src="https://img.shields.io/badge/version-0.1.4-2563eb?style=for-the-badge" alt="Version 0.1.4">
  <img src="https://img.shields.io/badge/Android%20ARM64-API%2024%2B-15803d?style=for-the-badge&logo=android&logoColor=white" alt="Android ARM64, API 24 or later">
  <img src="https://img.shields.io/badge/Jetpack-Compose-7c3aed?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Kotlin-library-be185d?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin library">
  <img src="https://img.shields.io/badge/Rust-engine-c2410c?style=for-the-badge&logo=rust&logoColor=white" alt="Rust engine">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache%202.0-0f766e?style=for-the-badge" alt="Apache 2.0 license"></a>
</p>

<p align="center">
  <a href="#-demo">🎬 Demo</a> ·
  <a href="#-install">📦 Install</a> ·
  <a href="#-public-api">🧩 API</a> ·
  <a href="#-scroll-to-a-cell-or-offset">🧭 Scrolling</a> ·
  <a href="#-build-from-source">🔨 Build</a>
</p>

**Huge grids for Jetpack Compose.** LazyMatrix only prepares the cells in and around the viewport, so a sheet with 10 million rows and 1,000 columns stays small in memory. You supply the composable for each cell, and Rust works out sizes and positions.

| | |
| --- | --- |
| 🪟 **Only what you see** | At most 4,096 cells are prepared per pane, whatever the size of the grid. |
| 🧊 **Frozen headers** | Separate X, Y and XY panes share one scroll state and stay aligned. |
| 📐 **Any cell size** | Give single rows or columns their own height or width, and change it while running. |
| 🧭 **Jump or animate** | Go to a cell or a pixel offset. The position is restored with the screen. |
| 🦀 **Rust engine** | 64-bit positions and binary search, called through Mozilla UniFFI. |

## 🎬 Demo

The Android demo opens **Inventory.csv**, a CSV-style sheet with sample inventory data in a **10-million-row × 1,000-column** grid. Column letters and row numbers stay frozen and aligned as you scroll. **Home** and **End** jump to the first and last cells.

<img src="docs/lazymatrix-csv-demo.png" width="360" alt="Inventory.csv with cell A1 selected and both bottom resize handles visible" />

| In the demo | Gesture |
| --- | --- |
| Select a cell | Tap it to highlight it and reveal both bottom resize handles. |
| Widen its column | Hold either bottom corner, then drag outward. Drag inward to narrow it. |
| Increase its row height | Hold either bottom corner, then drag down. Drag up to reduce the height. |
| Resize both axes | Hold a bottom corner and drag diagonally. The changes apply when you release. |

The resize handles update the selected cell's **whole row and column** through the shared size maps. The demo bounds widths to 64–640 dp and heights to 42–320 dp. The body and frozen headers use the same geometry, so their boundaries stay aligned. The demo generates its sample values on demand from row and column indices.

[Demo screen](app/src/main/kotlin/bot/demo/xy/ui/GridScreen.kt) · [Selection and size state](app/src/main/kotlin/bot/demo/xy/ui/GridViewModel.kt)

## 📦 Install

<p align="center">
  <img src="docs/install.svg" alt="One line to install, a 0.4 MB package, Android 7 or later on ARM64, for Jetpack Compose" width="100%">
</p>

**Add LazyMatrix from Maven Central** in `build.gradle.kts`:

```kotlin
implementation("io.github.kishore-bot:lazymatrix:0.1.4")
```

🧩 **Nothing else to add.** It brings in Compose and JNA by itself.<br>
📱 **Works on** ARM64 devices with Android 7.0 (API 24) or later.<br>
🎬 **Try the demo first:** download the demo APK from the [releases](../../releases/latest).

## 🧩 Public API

| API | Purpose |
| --- | --- |
| `LazyMatrixX`, `LazyMatrixY`, `LazyMatrixXY` | Horizontal, vertical, or two-axis scrolling with a caller-supplied `cellContent` composable |
| `rememberGridScrollState`, `GridScrollState` | Shared sizing and saveable pixel offsets. Configure default sizes or sparse overrides |
| `GridScrollState.scrollTo`, `animateScrollTo`, `scrollToCell` | Jump or animate to pixel offsets, or jump to a cell |
| `GridLayoutInfo`, `onLayoutInfo` | Read the visible row and column ranges for a pane |
| `FlingBehavior`, `prefetchPadding`, `onPrefetch` | Customize flings, control the padded compose window, and receive updates when its indices change |

Import the grid APIs from `bot.lazymatrix`. The native bindings are implementation details. All cell indices and size override keys are zero-based `Long` values.

```kotlin
@Composable
fun MySheet() {
    val state = rememberGridScrollState(
        rowCount = 10_000,
        columnCount = 200,
        rowHeightOverrides = mapOf(2L to 68.dp),
        columnWidthOverrides = mapOf(0L to 180.dp)
    )
    LazyMatrixXY(state, Modifier.fillMaxSize()) { row, column ->
        Box(
            Modifier.fillMaxSize().background(
                if (row % 2L == 0L) Color(0xFFE8E5FF) else Color.White
            ),
            contentAlignment = Alignment.Center
        ) {
            Text("Row $row · Column $column", color = Color.Black)
        }
    }
}
```

Give every pane a bounded width and height. To build frozen headers, pass the same state to `LazyMatrixX` above the body and `LazyMatrixY` beside it. Match the pane sizes along each shared axis.

Zero rows or columns render an empty pane.

## 📐 Custom row heights and column widths

`rowHeightOverrides` and `columnWidthOverrides` are both `Map<Long, Dp>` with **zero-based** keys. Use `rowHeight` and `columnWidth` for the defaults. Each map entry changes the size of one entire row or column. In the example above, `2L to 68.dp` makes the third row 68 dp tall, and `0L to 180.dp` makes column A 180 dp wide.

Keep the maps in observable UI state and pass them to `rememberGridScrollState`. To resize an axis from your own UI, assign a new map with the updated entry. For example, `columnWidths = columnWidths + (columnIndex to newWidth)` updates one column. Removing an entry restores that axis's default size. Keys must be within the corresponding axis, and sizes must resolve to positive pixel values.

Share the resulting scroll state across the body and frozen panes to apply the new sizes everywhere. Geometry changes preserve the current pixel offsets and clamp them to the new scroll bounds.

## 🧭 Scroll to a cell or offset

Use `scrollToCell` when you know the row and column. To go to the 250th row and 8th column, pass `249L` and `7L`. Rows and columns are zero-based.

```kotlin
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import bot.lazymatrix.GridScrollState
import kotlinx.coroutines.launch

@Composable
fun SheetNavigation(state: GridScrollState) {
    val scope = rememberCoroutineScope()

    Row {
        TextButton(enabled = state.isReady, onClick = { state.scrollToCell(249L, 7L) }) {
            Text("Go to row 250, column 8")
        }
        TextButton(enabled = state.isReady, onClick = { state.scrollTo(x = 0L, y = 0L) }) {
            Text("Home")
        }
        TextButton(
            enabled = state.isReady,
            onClick = { scope.launch { state.animateScrollTo(x = 480L, y = 1_200L) } }
        ) {
            Text("Animate to offset")
        }
    }
}
```

Place `SheetNavigation(state)` beside the grid that uses the same state. Wait for `isReady` before issuing a scroll command. Pixel offsets are `Long` values in physical pixels, measured from the grid origin. The grid clamps them to the measured bounds on each participating axis. Any pane that shares the state follows the movement on its own axis.

`animateScrollTo` is a suspending function and accepts an optional Compose `animationSpec`. A drag, jump, or newer animation can interrupt it. A jump, animation, or drag in another linked pane cancels an active fling. Read `state.scrollX` and `state.scrollY` for the current offsets. `rememberGridScrollState` restores those offsets when Compose restores the screen's saved state.

## 👀 Observe the viewport and prefetch range

```kotlin
LazyMatrixXY(
    state = state,
    modifier = Modifier.fillMaxSize(),
    prefetchPadding = 120.dp,
    onLayoutInfo = { info ->
        // info.visibleRows and info.visibleColumns describe this pane.
        // info.viewportSize is in pixels.
    },
    onPrefetch = { range ->
        // Load or cache cell data for range.rows and range.columns.
    }
) { row, column ->
    Text("$row, $column")
}
```

Use `state.layoutInfo` to read the primary pane's latest layout, or `onLayoutInfo` to observe a specific pane. The prefetch callback includes visible and buffered cells and runs when the padded range changes. Set `prefetchPadding = 0.dp` to prepare just the viewport. Pass `flingBehavior` to any of the three grid composables to override Compose's default fling behavior.

Each pane can prepare up to 4,096 cells. The grid reduces padding as needed to stay within that budget. If the visible cells alone exceed the budget, increase the cell sizes or reduce the pane size.

## 🔨 Build from source

Build on Linux or WSL with JDK 17 or newer, Android SDK Platform 37.2, Android NDK r30 (30.0.16248370) and Rust 1.100.0 with the `aarch64-linux-android` target. With `rustup` on PATH, the right version and target are chosen from `rust-toolchain.toml`. A plain `rust` package from a Linux distribution usually lacks the Android target. Set `JAVA_HOME` and `ANDROID_HOME` to your installations.

```bash
cargo test --locked --manifest-path rust/Cargo.toml
bash gradlew :lazymatrix:publishReleasePublicationToBuildRepository
bash gradlew :app:assembleDebug :app:assembleRelease
```

The Maven repository is generated at `lazymatrix/build/maven`. To install into your local Maven repository instead, run `:lazymatrix:publishReleasePublicationToMavenLocal` and use `mavenLocal()` in the consumer's settings.

The build is for ARM64 (`arm64-v8a`) phones and tablets only. It does not run on x86 emulators.

The Android build of the Rust engine uses optimization level 3, fat link-time optimization and one codegen unit. The demo release uses R8.

### R8 and ProGuard

The demo release enables R8 and resource shrinking. The library AAR bundles consumer rules that preserve the native method names, structure metadata, and callback methods that UniFFI and JNA use. Android Gradle Plugin applies those rules when it shrinks a consuming app. Keep the generated release mapping file to retrace obfuscated stack traces. [Consumer rules](lazymatrix/consumer-rules.pro)

## ⚙️ Implementation

- The Rust engine uses 64-bit positions, sparse size overrides, binary search for variable-size axes, and a single pass over visible spans. [Rust engine](rust/src/lib.rs)
- Compose LazyLayout reuses caller-provided cells by stable row and column keys within a padded viewport. Scrolling translates each pane's content layer, and changes to the visible row or column range update cell placement. [Grid composables](lazymatrix/src/main/kotlin/bot/lazymatrix/LazyMatrix.kt)
- Compose saves the shared offsets and restores them as panes are measured. Grid bounds and per-pane viewport metadata stay in the library. [Scroll state](lazymatrix/src/main/kotlin/bot/lazymatrix/GridScrollState.kt)
- The animation at the top is made with [Sculta](https://github.com/wrong-nebula/sculta), a 3D modeling engine written in Rust.

## 🤝 Contributing and license

Bug reports and small, focused changes are welcome. See [Contributing](CONTRIBUTING.md), the [Code of conduct](CODE_OF_CONDUCT.md), the [Security policy](SECURITY.md) and the [Changelog](CHANGELOG.md).

LazyMatrix is licensed under the [Apache License 2.0](LICENSE). The [third-party notices](THIRD_PARTY_NOTICES.md) list the projects it uses.
