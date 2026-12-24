## What changes

## Why

## Checks

- [ ] `cargo fmt --check --manifest-path rust/Cargo.toml`
- [ ] `cargo clippy --locked --all-targets --manifest-path rust/Cargo.toml -- -D warnings`
- [ ] `cargo test --locked --manifest-path rust/Cargo.toml`
- [ ] `bash gradlew :app:connectedDebugAndroidTest` on an ARM64 device
- [ ] `CHANGELOG.md` is updated, if users will notice the change

Not run, and why:
