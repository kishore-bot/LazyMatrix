# Contributing

Thank you for helping. Small, focused changes are the easiest to review.

## Before you send a change

~~~sh
cargo fmt --check --manifest-path rust/Cargo.toml
cargo clippy --locked --all-targets --manifest-path rust/Cargo.toml -- -D warnings
cargo test --locked --manifest-path rust/Cargo.toml
bash gradlew :app:connectedDebugAndroidTest
~~~

The last command needs an ARM64 phone or tablet connected with USB debugging. The [README](README.md#-build-from-source) lists the tools you need.

## Rules for the grid

- Positions and indices stay 64-bit.
- A pane never prepares more than 4,096 cells.
- Frozen panes and the body share one scroll state and stay aligned.
- For speed claims, name the device, the Android version and how you measured.

## Licence

Contributions are accepted under the [Apache License 2.0](LICENSE). If code comes from another project, name it in the [third-party notices](THIRD_PARTY_NOTICES.md).
