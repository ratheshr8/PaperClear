# PaperClear

A private Android document scanner that turns phone photos into **print-ready** pages — without cloud uploads, accounts, ads, or tracking.

Many Play Store scanners route pages through remote servers. PaperClear does not. It declares **no `INTERNET` permission**, processes images on-device, and saves PDFs/PNGs to your phone.

## What it does

1. **Capture** a page with the camera (or import from the gallery)
2. **Adjust corners** (auto-detect or drag handles) for perspective correction
3. **Enhance** for print: Color, Grayscale, or high-contrast Print B&W
4. **Stack pages** into one scan session
5. **Export** a printable PDF to `Downloads/PaperClear`, or a PNG to `Pictures/PaperClear`
6. **Share** the PDF or page image to WhatsApp, Drive, Email, and other apps via the system share sheet

## Privacy guarantees (code-level)

| Claim | Where to verify |
| --- | --- |
| No internet permission | `app/src/main/AndroidManifest.xml` |
| On-device warp + enhancement | `app/src/main/java/.../processing/DocumentProcessor.kt` |
| Local PDF/PNG export only | `app/src/main/java/.../export/DocumentExporter.kt` |
| No analytics / ads SDKs | `app/build.gradle.kts` dependencies |

Camera permission is used only to photograph documents.

## Requirements

- Android Studio Ladybug+ (or SDK 35 command-line tools)
- JDK 17
- Android device or emulator, API 26+

## Build & install

```bash
# From the project root
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release build (minified):

```bash
./gradlew :app:assembleRelease
```

Create `local.properties` if Android Studio does not generate it:

```properties
sdk.dir=/path/to/Android/sdk
```

## Tips for sharp printable scans

- Use even, bright light; avoid mixed yellow/white lamps
- Fill the on-screen frame; keep the phone parallel to the page
- Prefer **Print B&W** for text contracts and forms
- Use **Color** for receipts with stamps or highlighted marks
- Export PDF when you need multiple pages in one file

## Stack

- Kotlin
- Jetpack Compose + Material 3
- CameraX
- Android `PdfDocument` / `MediaStore` (no third-party scan cloud)
