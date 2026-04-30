# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this package is

Thin React Native bridge around the native Android IRIS SDK (on-device shelf analysis). Ships **source-only** TypeScript (`package.json` `main`/`types`/`react-native` → `src/index.ts`) plus an Android library module under `android/`. No JS build step, no test suite, no linter, no Gradle wrapper here — the host app's Gradle build consumes `android/` as a sub-project, and Metro consumes `src/index.ts` directly.

Autolinking is wired via `react-native.config.js` at the package root. iOS is not implemented (`platforms.ios = null`).

## Build / run

No standalone build commands. Verification happens inside a host RN app:

1. `npm install iris-sdk-react-native` in the host app.
2. Autolinking picks up `react-native.config.js` → `IrisSdkPackage` is registered automatically; no `MainApplication` / `settings.gradle` edits needed.
3. Rebuild Android. The AAR at `android/libs/iris-sdk-1.0.0.aar` is consumed via `implementation files(...)` — repo-agnostic, so it survives `dependencyResolutionManagement { repositoriesMode = FAIL_ON_PROJECT_REPOS }` in modern RN templates.

Toolchain pinned in `android/build.gradle`: AGP 8.9.1, Kotlin 2.1.0, JDK 17, `minSdk 24`, `compileSdk 36`. `*.onnx` assets are kept uncompressed (`androidResources.noCompress`).

## Architecture

Three layers, top to bottom:

- **`src/index.ts`** — TypeScript surface. Promises wrap `NativeModules.IrisSdk`. `downloadModels` attaches an `IrisSdkProgress` listener via `NativeEventEmitter` and removes it in `.finally()`, so callers don't manage the subscription. Throws at import time if the native module is missing.
- **`android/src/main/kotlin/.../IrisSdkModule.kt`** — `ReactContextBaseJavaModule` named `"IrisSdk"`. Owns a `SupervisorJob`-scoped `CoroutineScope` cancelled in `onCatalystInstanceDestroy`. `analyze` is serialized by `analyzeMutex` (one inference at a time). Progress callbacks from the native SDK are marshalled to the JS thread via `RCTDeviceEventEmitter` under event name `"IrisSdkProgress"`. `addListener` / `removeListeners` are required no-op stubs for the RN event-emitter contract.
- **`com.onedge.iris:iris-sdk:1.0.0`** (vendored AAR, not in this repo's source) — does the actual ML work. ONNX Runtime 1.20.0 is a transitive concern declared here so the host app links it.

### Bitmap lifecycle in `analyze` (load-bearing)

The native SDK's `analyze()` may return an `annotatedBitmap` that **aliases the input bitmap**. Order matters and is enforced by commit `dae767d`:

1. Decode input bitmap from the URI.
2. Call `IrisSdk.analyze(input)`.
3. **Copy** `annotatedBitmap` into `annotatedCopy` *before* anything is recycled.
4. Encode `annotatedCopy` to base64 JPEG.
5. In `finally`, recycle `annotatedCopy` then `inputBitmap`.

Do not recycle the input before the copy — that crashes when the SDK aliased it.

## Conventions worth preserving

- Native module name `"IrisSdk"` and event name `"IrisSdkProgress"` are part of the public contract — renaming requires a host-app update.
- Promise rejection codes (`INIT_FAILED`, `DOWNLOAD_FAILED`, `ANALYZE_FAILED`, `CLEAR_FAILED`) are stable; reuse them rather than introducing new codes.
- Keep `analyze` mutually exclusive (`analyzeMutex`) — the underlying SDK is not safe for concurrent inference.
