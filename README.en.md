<img src="docs/brand/wordmark.svg" alt="DramaViewer" width="360">

[Русский](README.md) · **English** · [简体中文](README.zh-CN.md)

# DramaViewer for Android

Search for short dramas by their Russian titles, save bookmarks and resume playback. **Короткий метр** (Short films) includes complete films you can keep on your phone. The interface is in Russian. Requires Android 8.0 or newer.

## Install and update

1. Sign in to GitHub with access to the [private repository](https://github.com/Headcrab/DramaViewer). Open [Releases](https://github.com/Headcrab/DramaViewer/releases).
2. Pick a stable release with a signed `DramaViewer-*.apk` under **Assets**. Source archives are not Android installers. If a new version has no APK, use the [latest stable release](https://github.com/Headcrab/DramaViewer/releases/latest).
3. Open the APK on the phone and, if prompted, allow installation only from the app used to open this file.

Install over the existing app. Both the package ID and signing certificate must match. **Do not uninstall to resolve a signature mismatch.** Uninstalling deletes local downloads, history and bookmarks.

## Find and watch

- **Каталог** (Catalog) opens on **Короткий метр** (Short films) on first launch. Scroll the source strip horizontally or switch between poster and list views. Search covers multiple catalogs. Clear the query to return to the selected one.
- **Смотреть** (Watch) and unlocked episode numbers play inside DramaViewer using Media3. Title pages and player errors no longer launch browsers or other streaming apps. Episode selectors show 30 numbers per page.
- **A padlock** means no compatible in-app video is available. If you have a permitted copy, tap its number and **Выбрать видео** (Choose video), or **Выбрать свой файл** for the suggested episode. Select a local video such as an MP4 in the Android document picker.
- **Загрузки → Видео с устройства** (Downloads → Device videos) lists linked titles. Use the file icon in the player to replace or unlink a video without deleting the original. Re-select files after moving them. Codec support depends on the device.
- **Player.** Tap for pause or full-screen controls, double-tap either edge to seek ten seconds, hold for 2× or swipe vertically to switch episodes. Optional auto-next does not switch from local playback to a network stream.
- **Progress.** Resume from the home screen. Hold an episode number to mark or unmark it. Hold a poster or use the bookmark icon to save a title. Clearing history resets progress without removing bookmarks, downloads or linked videos.

## Catalogs and availability

| Catalog | Coverage |
| --- | --- |
| [Короткий метр](docs/open-films.md) | Four titles, six Blender Foundation videos with native playback and verified downloads. |
| VibeShort | Requires an explicit free flag and a compatible first-party media address, rechecked at playback. Availability is not guaranteed. |
| Иви, Сторис, ShortMax, MoboReels, DramaWave | Catalogs and episode indexes, not native streams. You may associate a device video with a known episode. |
| ReelShort | Eight manually indexed titles with 519 numbered episodes. No automated page collection or native streams from this provider. |

**An episode number does not grant playback rights.** Where a total is published, the index includes numbers beyond the preview. Index-only cards are labeled **Список серий**. The app does not bypass payments, logins or regional controls. A Russian title does not imply Russian audio. Streaming and downloading still require a network.

## Offline viewing and data

1. Open **Каталог → Короткий метр → Каминандес** and tap **Скачать сериал полностью** (Download the entire series). This appears only for multi-episode titles with a verified download for every episode. For single films or individual episodes, use the adjacent download icon.
2. Review the count, total size (three episodes, 300.0 MB), saved and queued files, remaining bytes and network policy. Confirm with **Скачать**. The app checks free space including existing jobs, skips saved files and avoids duplicate jobs.
3. New jobs default to unmetered networks, usually Wi-Fi. The **Только безлимитные сети** switch under **Загрузки** affects new jobs. Follow individual progress, cancel, retry or discard partial files. Resume requires an exact HTTP range response.
4. Wait for **Сериал скачан полностью** (Series downloaded) or **Скачано** on an episode. In airplane mode, open **Загрузки → Смотреть офлайн**. The file becomes playable only after length and SHA-256 verification. Use the trash icon to delete the downloaded copy from private storage.

Only [six CC BY files](docs/open-films.md) are downloadable. The two Internet Archive addresses for each file refer to the same edition. Catalog cache: 5 MiB, seven days, refresh after 30 minutes. Streaming cache: 512 MiB, seven idle days. **Cache is not a download.** Next-episode preloading runs on unmetered networks.

The app needs internet and network state for catalogs and video, and `RECEIVE_BOOT_COMPLETED` for persisted Android jobs. Search terms may reach providers. Progress, bookmarks, history and file associations stay on the device. A linked document is read-only; it is neither copied nor uploaded. Clearing cache leaves verified downloads intact.

## Build and verify

Use JDK 17 or 21, Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` or select the SDK in Android Studio. The Gradle 8.11.1 Wrapper verifies its distribution checksum. On Windows use `gradlew.bat`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew assembleRelease assembleDebugAndroidTest
```

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Its locally generated key may not match an installed app.
- Unsigned production APK: `app/build/outputs/apk/release/app-release-unsigned.apk`. Follow [signing and release checks](docs/releasing.md) before distribution.
- Live tests: `./gradlew -PverifySources testDebugUnitTest`. These need network access and download a 35 MB film. Provider responses may change.
- Use a disposable Android device or emulator for `./gradlew connectedDebugAndroidTest`. Instrumented tests also require a network.

[Release notes](docs/releases/0.21.1.md) · [Technical notes](memory/docs/project.md) · [Credits](docs/open-films.md)
