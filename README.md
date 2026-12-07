# YT Transcript

A simple, lightweight Android app that extracts transcripts from YouTube videos—no API key or external server required.

## Preview

## Features

* **Pure AMOLED Dark UI:** Built with `#000000` black backgrounds for OLED screens, including a matching black splash screen.

* **One-Tap YouTube Share:** Share any video directly from the YouTube app to **YT Transcript** to fetch captions automatically.

* **Language Switcher:** Pick between manual, auto-generated, or translated English captions from a dropdown menu.

* **Instant Timestamps:** Toggle `[00:00]` timestamps on or off without re-downloading the transcript.

* **Quick Export:** Copy to clipboard, save as a `.txt` file, or share the transcript to any other app.

* **Lightweight APK:** Pure native Android with R8 shrinking (\~3–5 MB release APK).

## Tech Used

* **Language:** Kotlin (100% native Android)

* **UI:** Jetpack Compose + Material 3 + custom Canvas vector icons

* **Concurrency:** Kotlin Coroutines (`Dispatchers.IO`) & `StateFlow`

* **Networking & Parsing:** Built-in Android libraries only (`HttpURLConnection`, `org.json`, `javax.xml.parsers`) — zero third-party network libraries

* **Build:** Gradle Kotlin DSL + R8 code & resource shrinking

* **Reference:** Pure Kotlin port of [`jdepoix/youtube-transcript-api`](https://github.com/jdepoix/youtube-transcript-api)

## Major Files

| File | What It Does | 
| ----- | ----- | 
| `app/src/main/java/com/example/yttranscript/data/YouTubeTranscriptApi.kt` | Core transcript engine. Extracts the video ID, queries YouTube's InnerTube player endpoint, and parses the caption XML. | 
| `app/src/main/java/com/example/yttranscript/MainViewModel.kt` | Runs transcript fetches in the background and holds app state (loading, language list, timestamps, and errors). | 
| `app/src/main/java/com/example/yttranscript/MainActivity.kt` | Single-screen Jetpack Compose AMOLED UI, custom vector icons, YouTube Share intent handler, and Copy/Save/Share actions. | 
| `app/src/main/AndroidManifest.xml` | Grants `INTERNET` permission and registers the app in Android's `ACTION_SEND` Share menu. | 
| `app/src/main/res/values/themes.xml` | Configures the pure `#000000` AMOLED startup splash screen and system bars. | 
| `app/src/main/res/drawable/ic_launcher_foreground.xml` | Adaptive red document vector launcher icon. | 

## How to Build

1. Clone this repository and open it in **Android Studio**.

2. Wait for Gradle Sync to finish.

3. Click **Run (▶)** to test on an emulator or Android phone (Android 8.0 / API 26+).

4. To build a release APK: **Build → Generate Signed App Bundle / APK → APK → release**.
