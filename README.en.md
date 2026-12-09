# DramaViewer

[Русский](README.md) · **English** · [简体中文](README.zh-CN.md)

An Android app for finding and watching short dramas. Search by title, bookmark shows, and pick up from your watch history. The app interface is in Russian.

## Install

1. On your phone, sign in to GitHub with an account that has access to the private repository. [Open the latest release](https://github.com/Headcrab/DramaViewer/releases/latest)
2. Under **Assets**, download and open `DramaViewer-*.apk`. The app requires Android 8.0 or later. On first install, Android may ask you to allow installs from the app you opened the APK with.

To update, install the new APK over the previous version from this repository's releases. Your bookmarks, watch history, and watched markers carry over.

Starting with **0.20.3**, BlinkDrama, SEZOOON, and FlexTV are removed from the catalog and search. Their bookmarks and history stay on your device and are hidden in the app.

## Use the app

- **Find a show.** Search by title across VibeShort, ReelShort, DramaWave, MoboReels, and ShortMax. To browse one catalog, clear the search box and select its tab.
- **Switch episodes.** Swipe up on the video for the next episode or down for the previous one. The player remembers your autoplay setting.
- **Control playback.** Tap the expand icon for full screen. Press and hold the video to play at 2×, then release to return to normal speed. The screen stays on during playback.
- **Track what you watched.** An episode gets a check mark when it finishes. Use the icons above the search box to open bookmarks and watch history.

Available episodes play in DramaViewer. A **$** means the source lists an episode as paid. Playback availability depends on the source. Swipe sideways across the tabs to see more sources.

ShortMax shows the provider's dubbing labels. A Russian title may come with audio in another language.

## Cache and data usage

| What is stored | How it works |
| --- | --- |
| Catalogs | The last downloaded selection opens offline. When you open a catalog more than 30 minutes after its last refresh, the app updates it in the background. Up to 5 MiB total, kept for up to 7 days. |
| Video | Previously loaded portions can be reused. Up to 512 MiB, with portions removed after 7 days without use. Opening an episode still requires an internet connection to get the playback link. |
| Next episode | While you watch, the app can preload about 10 seconds of the next episode. Preloading runs only on unmetered networks. |

## Build from source

Install JDK 17 or newer and Android SDK Platform 35. Set the SDK location in Android Studio or through `ANDROID_HOME`. Run this from the repository root.

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. On Windows, use `gradlew.bat assembleDebug`.

To run instrumented tests, connect a device or start an emulator, then run `./gradlew connectedDebugAndroidTest`. Network tests depend on source availability. [Technical notes in Russian](memory/docs/project.md)
