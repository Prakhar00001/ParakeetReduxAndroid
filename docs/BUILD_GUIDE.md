# Build Guide

## Toolchain Versions (Verified)
- **JDK**: OpenJDK 17 (`17.0.21.1`)
- **Gradle**: `8.9`
- **Android Gradle Plugin (AGP)**: `8.7.3`
- **Kotlin**: `2.0.21` (with Compose Compiler plugin + KSP `2.0.21-1.0.28`)
- **Android SDK**: `compileSdk = 34`, `targetSdk = 34`, `minSdk = 28`
- **Android NDK**: `29.0.14206865`
- **CMake**: `3.22.1`
- **LiteRT C API & Runtime**: `2.3.0` (`litert_cc_sdk.zip` + `litert-2.3.0.aar` `jni/arm64-v8a/libLiteRt.so`)

## Build Commands
```bash
# Run JVM unit tests
./gradlew testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug

# Build Release APK (unsigned unless keystore.properties is configured)
./gradlew assembleRelease
```

## Output Locations
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release-unsigned.apk`
