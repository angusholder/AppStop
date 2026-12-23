# Instructions for Coding Agents

This project uses the [Kotlin Toolchain](https://kotlin-toolchain.org/) (a dedicated build tool for Kotlin) through
the `./kotlin` wrapper.
Run `./kotlin --help` to see the available commands, or `./kotlin <command> --help` to see command-specific options.

## Kotlin conventions

- Prefer descriptive names, explicit control flow and readable blocks. Declare types where inference hides meaning, especially for delegated properties, Android services and nontrivial return values.
- Use `java.time` for dates, times and durations. The app's minimum SDK is 28, configured under `settings.android.minSdk` in `androidApp/module.yaml`.
- Use `kotlinx.serialization` with JSON for persistence. Preserve existing serialized field names and stored usage keys when refactoring.
- Run `kempt format` from the repository root after making Kotlin changes.
