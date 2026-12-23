# AppStop

AppStop limits screen time on Android. The [androidApp](./androidApp) module contains the app and its tests.

The [Kotlin Toolchain](https://kotlin-toolchain.org/latest/) wrapper downloads the pinned toolchain on first use. Run these commands from the project root.

- Build a debug APK with `./kotlin build`.
- Launch the app with `./kotlin run -m androidApp`.
- Run tests with `./kotlin test`.

## Release signing

- Run `./kotlin build -v release` to create the signed APK at `build/tasks/_androidApp_buildAndroidRelease/gradle-project-release.apk`.
- Run `./kotlin package` to create the signed bundle at `build/tasks/_androidApp_bundleAndroid/gradle-project-release.aab`.

The toolchain reads `androidApp/keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep this file and the keystore private. Back up both securely. On another machine restore both files and update `storeFile` to the absolute path of the restored keystore. Use the same signing key to update existing release installations.
