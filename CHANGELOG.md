# Changelog

## 0.1.4 (2026-12-25)

- Translate each grid pane as a single layer between changes to the visible row and column ranges.
- Reuse the measured window across more of a scroll gesture, with a smaller reserve for dense grids.
- Skip empty text layouts in the demo while preserving cell selection and resize handles.

## 0.1.3 (2026-12-24)

- The library and the demo are now for ARM64 (`arm64-v8a`) phones and tablets only. x86-64 emulators are no longer supported.
- The Rust engine is built with fat link-time optimization.
- Fixed: the demo's row-number column cut off the last digit of row 10,000,000.
- The project is now licensed under Apache 2.0, and the Maven package names the licence.
- New README animation, install steps and build steps.
