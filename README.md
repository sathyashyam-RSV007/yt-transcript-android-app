# YT Transcript

A simple, lightweight Android app that extracts captions from YouTube videos. No API key or external server is required.

## Preview

Add your mobile screenshot to `screenshots/yt-transcript.png`.

![YT Transcript app screenshot](screenshots/app-ui.png)

## Features

- **AMOLED dark theme:** Pure black (`#000000`) interface and splash screen.
- **Share from YouTube:** Share a video directly to YT Transcript.
- **Choose captions:** Select manual, auto-generated, or translated English captions when available.
- **Timestamps:** Show or hide timestamps instantly.
- **Export:** Copy, save as a `.txt` file, or share the transcript.
- **Small APK:** Release build uses R8 shrinking. Expected size: around 3–5 MB.

## Tech Used

| Area | Technology |
| --- | --- |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Background work | Kotlin Coroutines, `StateFlow` |
| Network | `HttpURLConnection` |
| Parsing | `org.json`, `javax.xml.parsers` |
| Build | Gradle Kotlin DSL, R8 |

The transcript logic is a pure Kotlin port inspired by [`youtube-transcript-api`](https://github.com/jdepoix/youtube-transcript-api).

## Major Files

| File | Purpose |
| --- | --- |
| `data/YouTubeTranscriptApi.kt` | Gets the video ID, requests YouTube captions, and parses the transcript XML. |
| `MainViewModel.kt` | Fetches transcripts in the background and manages app state. |
| `MainActivity.kt` | Displays the Compose UI and handles YouTube sharing, copy, save, and share actions. |
| `AndroidManifest.xml` | Adds internet permission and registers the app in Android's share menu. |
| `res/values/themes.xml` | Sets the black splash screen and system bar theme. |
| `res/drawable/ic_launcher_foreground.xml` | Contains the launcher icon vector. |

Full source paths are under `app/src/main/`.

## Build

1. Clone this repository.
2. Open the project in **Android Studio**.
3. Wait for Gradle Sync to finish.
4. Click **Run** to install it on an emulator or Android phone.
5. For a release APK, select **Build → Generate Signed App Bundle / APK → APK**.

**Minimum Android version:** Android 8.0 (API 26).

