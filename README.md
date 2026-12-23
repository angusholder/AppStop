# AppStop

AppStop limits screen time on Android. The [androidApp](./androidApp) module contains the app and its tests.

The [Kotlin Toolchain](https://kotlin-toolchain.org/latest/) wrapper downloads the pinned toolchain on first use. Run these commands from the project root.

- Build a debug APK with `./kotlin build`.
- Launch the app with `./kotlin run -m androidApp`.
- Run tests with `./kotlin test`.
