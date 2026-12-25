# SwipeClean

A native Android photo cleaner built with **Kotlin**, **Jetpack Compose**, and **Material 3** using Google's recommended modern Android architecture.

## Features

- **Monthly Timeline** — Photos automatically batched by month (e.g., `2026 December`, `2026 November`) with 2×2 collage previews, folder chips, storage size, and review progress.
- **Android Folder / Album Gallery** — Tapping a month opens detected device folders (`Camera`, `WhatsApp Images`, `Snapchat`, `Screenshots`, `Downloads`, etc.) via `MediaStore` (`BUCKET_ID` / `BUCKET_DISPLAY_NAME`).
- **Tinder-Style Swipe Deck** — Drag left to **mark for deletion** or right to **keep**, with dynamic `DELETE`/`KEEP` overlays, **First to Last** / **Last to First** sort toggle, **Undo**, and an automatic completion card.
- **In-Memory Deletion Queue** — Photos are never deleted immediately when swiped. Review staged items anytime or after finishing a folder.
- **Folder-Grouped Review Bin** — Expandable/collapsible by `Folder · Month`, with `Keep all` per folder and a full-screen preview modal to inspect metadata and **Remove from deletion list**.
- **Safe Batch Deletion** — Uses Android 11+ (API 30+) `MediaStore.createDeleteRequest` for a single OS confirmation dialog (with legacy fallback for API 26–29).

## Tech Stack

- **Language:** Kotlin 2.0.21
- **UI:** Jetpack Compose + Material 3 (Edge-to-Edge, Dynamic Color)
- **Architecture:** Single-Activity, Navigation Compose, `ViewModel` + `StateFlow` (UDF)
- **Media:** `MediaStore` + Scoped Storage (`READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED`)
- **Images:** Coil (`coil-compose`)

## Download APK

Grab the ready-to-install APK from the **[GitHub Releases](https://github.com/sidharthtripathi/SwipeClean/releases/latest)** page:

1. Download `SwipeClean-v1.0.0.apk` on your Android phone.
2. Open it and allow **Install unknown apps** if prompted.
3. Launch **SwipeClean** and grant photo access.

## Build

Open the project in Android Studio, or run from the terminal:

```bash
gradle :app:assembleDebug
```
