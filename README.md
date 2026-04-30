# iris-sdk-react-native

React Native bridge for the **IRIS** on-device shelf-analysis SDK (Android only).

The package wraps the native `com.onedge.iris:iris-sdk` Android library and exposes a small Promise-based JavaScript API for initializing the SDK, downloading per-company ML models from Azure Blob Storage, and running image analysis fully on-device.

> **Platform support:** Android only. iOS is not implemented.
> **Module type:** Source-only TypeScript (`main` / `types` / `react-native` → `src/index.ts`). No JS build step.
> **Autolinking:** ✅ supported (RN ≥ 0.60).

---

## Requirements

| | |
|---|---|
| React | `>= 18` |
| React Native | `>= 0.72` |
| Android `minSdk` | `24` |
| Android `compileSdk` | `36` |
| JDK | `17` |
| Kotlin | `2.1.0` |
| Android Gradle Plugin | `8.9.1` |

The vendored IRIS SDK AAR ships inside the package at `android/libs/iris-sdk-1.0.0.aar`. ONNX Runtime (`com.microsoft.onnxruntime:onnxruntime-android:1.20.0`) is pulled transitively from Maven Central.

---

## Installation

### 1. Install the package

```bash
npm install iris-sdk-react-native
# or
yarn add iris-sdk-react-native
```

### 2. That's it — autolinking handles the rest

The package ships a `react-native.config.js`, so on RN ≥ 0.60 the Android library is registered automatically:

- `settings.gradle` — auto-included.
- `app/build.gradle` — dependency auto-added.
- `MainApplication` — `IrisSdkPackage` registered via `PackageList(this).packages`.

No manual edits to `MainApplication`, `settings.gradle`, or `app/build.gradle` are required.

### 3. Verify host app toolchain

Your host app must be on the toolchain in the table above. In a typical RN project, set these in `android/build.gradle`:

```gradle
buildscript {
    ext {
        kotlinVersion = "2.1.0"
        compileSdkVersion = 36
        minSdkVersion = 24
        targetSdkVersion = 35
    }
    dependencies {
        classpath("com.android.tools.build:gradle:8.9.1")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
    }
}
```

### 4. Rebuild

```bash
cd android && ./gradlew clean && cd ..
npx react-native run-android
```

### Manual linking (escape hatch)

If autolinking is disabled in your project, wire it up manually:

**`android/settings.gradle`**

```gradle
include ':iris-sdk-react-native'
project(':iris-sdk-react-native').projectDir = new File(
    rootProject.projectDir,
    '../node_modules/iris-sdk-react-native/android'
)
```

**`android/app/build.gradle`**

```gradle
dependencies {
    implementation project(':iris-sdk-react-native')
}
```

**`MainApplication.kt`**

```kotlin
import com.onedge.irissdk.IrisSdkPackage

override fun getPackages(): List<ReactPackage> =
    PackageList(this).packages.apply {
        add(IrisSdkPackage())
    }
```

---

## Usage

```ts
import {
  initialize,
  isReady,
  companyId,
  downloadModels,
  analyze,
  clearModels,
} from 'iris-sdk-react-native';
```

### Initialize the SDK

Call once at app startup, before any other API. The SAS token must grant **read + list** on the Azure container that holds the per-company model folders.

```ts
await initialize({
  azureAccount:   'your-storage-account',
  azureContainer: 'your-container',
  azureSasToken:  'sv=2022-11-02&ss=b&...',
});
```

### Check readiness

`isReady()` returns `true` once models for the current company have been downloaded and loaded into memory.

```ts
if (!(await isReady())) {
  const cid = await companyId();
  if (cid) await downloadModels(cid);
}
```

### Download models

Models live under `<container>/<companyId>/...` in Azure. Pass the company id to fetch and cache them locally. The optional `onProgress` callback fires on the JS thread for every file chunk; the listener is auto-removed when the Promise settles.

```ts
await downloadModels('acme-co', (p) => {
  console.log(
    `[${p.fileIndex + 1}/${p.totalFiles}] ${p.fileName} — ${p.filePct}%`
  );
});
```

`ModelDownloadProgress`:

```ts
{
  fileName: string;
  filePct: number;          // 0..100 for the current file
  fileIndex: number;        // 0-based index of the current file
  totalFiles: number;
  bytesDownloaded: number;  // cumulative bytes across all files
}
```

### Analyze an image

`analyze(imageUri)` accepts anything Android's `ContentResolver.openInputStream` can resolve — `file://`, `content://`, or an absolute filesystem path. Pass the URI returned by your camera/picker directly.

```ts
const result = await analyze(photo.uri); // e.g. 'file:///data/.../IMG_0001.jpg'

console.log(`Analysis took ${result.totalMs} ms`);
console.log(`Detected ${result.detections.length} objects`);

// Render the annotated image (returned as a JPEG, base64-encoded, no data-URI prefix)
<Image source={{ uri: `data:image/jpeg;base64,${result.annotatedImageBase64}` }} />
```

`IrisAnalysisResult`:

```ts
{
  annotatedImageBase64: string;                // JPEG, base64 (no prefix)
  sos: Record<string, number>;                 // share-of-shelf per class
  detections: Array<{
    confidence: number;
    className: string;
    bbox: [number, number, number, number];    // [left, top, right, bottom] in pixels
  }>;
  totalMs: number;
}
```

`analyze()` is serialized internally — concurrent calls queue up rather than running in parallel. The native side is not safe for concurrent inference.

### Clear models

Wipes the on-device model cache. Useful when switching companies or forcing a re-download.

```ts
await clearModels();
```

---

## Full example

```tsx
import React, { useEffect, useState } from 'react';
import { Button, Image, Text, View } from 'react-native';
import { launchCamera } from 'react-native-image-picker';
import {
  initialize,
  isReady,
  companyId,
  downloadModels,
  analyze,
  IrisAnalysisResult,
} from 'iris-sdk-react-native';

export default function ShelfScreen() {
  const [ready, setReady] = useState(false);
  const [progress, setProgress] = useState<string>('');
  const [result, setResult] = useState<IrisAnalysisResult | null>(null);

  useEffect(() => {
    (async () => {
      await initialize({
        azureAccount:   'mystorage',
        azureContainer: 'iris-models',
        azureSasToken:  '<SAS>',
      });

      if (!(await isReady())) {
        const cid = await companyId();
        if (!cid) return;
        await downloadModels(cid, (p) =>
          setProgress(`${p.fileName} ${p.filePct}%`)
        );
      }
      setReady(true);
    })();
  }, []);

  const onCapture = async () => {
    const r = await launchCamera({ mediaType: 'photo' });
    const uri = r.assets?.[0]?.uri;
    if (!uri) return;
    setResult(await analyze(uri));
  };

  if (!ready) return <Text>Preparing… {progress}</Text>;

  return (
    <View>
      <Button title="Capture shelf" onPress={onCapture} />
      {result && (
        <>
          <Image
            style={{ width: 360, height: 480 }}
            source={{ uri: `data:image/jpeg;base64,${result.annotatedImageBase64}` }}
          />
          <Text>{result.detections.length} detections — {result.totalMs} ms</Text>
        </>
      )}
    </View>
  );
}
```

---

## API reference

| Function | Returns | Description |
|---|---|---|
| `initialize(config)` | `Promise<void>` | Configure Azure credentials. Call once at startup. |
| `isReady()` | `Promise<boolean>` | `true` if models for the current company are loaded. |
| `companyId()` | `Promise<string \| null>` | Currently bound company id, or `null` before login/sync. |
| `downloadModels(cid, onProgress?)` | `Promise<void>` | Fetch and cache models for the given company. |
| `analyze(imageUri)` | `Promise<IrisAnalysisResult>` | Run on-device shelf analysis on a local image URI. |
| `clearModels()` | `Promise<void>` | Wipe the on-device model cache. |

---

## Error codes

Promises reject with one of the following codes; the `message` carries the underlying Java/Kotlin exception message:

| Code | Source |
|---|---|
| `INIT_FAILED` | `initialize` |
| `DOWNLOAD_FAILED` | `downloadModels` |
| `ANALYZE_FAILED` | `analyze` |
| `CLEAR_FAILED` | `clearModels` |

---

## Troubleshooting

**`IrisSdk native module not found`**
Autolinking did not run, or the host app was not rebuilt. Run `npx react-native config` to confirm the module is detected, then `cd android && ./gradlew clean` and rebuild.

**Gradle: `Could not find :iris-sdk-1.0.0:`**
The bundled AAR is missing from `node_modules/iris-sdk-react-native/android/libs/`. Reinstall the package — the AAR is shipped inside the npm tarball.

**Gradle: `Build was configured to prefer settings repositories over project repositories`**
Should not happen with v1.0.0+ (the package uses `implementation files(...)` for the AAR, which is repo-agnostic). If it does, you are on an older version — upgrade.

**`DOWNLOAD_FAILED` immediately**
Almost always an expired or under-permissioned SAS token. The token needs **read + list** on the container.

**OOM during `analyze`**
Inputs decode as `ARGB_8888`. Downscale very large captures on the JS side (e.g. via `react-native-image-resizer`) before passing the URI.

**Kotlin / AGP version mismatch**
The library is compiled with Kotlin 2.1.0 / AGP 8.9.1 / JDK 17. If your host app pins lower versions, bump them — the IRIS AAR will not load on older toolchains.

---

## Versioning

This package follows semver. The native AAR version is pinned alongside the JS surface — bumping the AAR is always at least a minor bump.

---

## License

See [`LICENSE`](./LICENSE). Proprietary; use is governed by a separate written agreement with FieldAssist.
