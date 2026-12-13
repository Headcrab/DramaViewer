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

- **Что посмотреть** (Watch now) contains supported in-app films and your linked videos. The app remembers your selected shelf. Clear search to return to it.
- **Episodes.** VibeShort, ReelShort, DramaWave, MoboReels and ShortMax again use one continuous grid, as in 0.20.4. A `$` identifies a confirmed paid episode on its original platform. Missing price data is not a promise of free viewing. As before, DramaWave and MoboReels have no dollar markers.
- **Иви and Сторис.** Public episode numbers load from official pages and are cached. **Смотреть на …** opens the official site. Иви uses an individual episode link when one is published; otherwise, select the number on the title page.
- **Your videos.** Tap a number without video and confirm the file selection. Alternatively, tap **Добавить своё видео** and enter the number. Choose your own local file in the Android picker. Codec support depends on the device. Linked videos appear under **Что посмотреть** and **Загрузки → Видео с устройства**. The file icon lets you replace or unlink the video without deleting the original.
- **Controls.** Tap to toggle playback or reveal fullscreen controls. Double-tap near an edge to seek 10 seconds, hold for 2× speed, or swipe vertically to move between episodes. Optional auto-next will not start streaming after a local video.
- **Progress.** Only playable numbers enter the queue. If only 5 and 91 have video, swiping and auto-next move from 5 straight to 91. Hold a playable number to toggle its watched status. Clearing history resets positions and watched status while retaining bookmarks, local links and downloads.

## Catalogs and availability

| Shelf | Access |
| --- | --- |
| [Короткий метр](docs/open-films.md) | Four titles, six Blender Foundation videos. In-app streaming and verified downloads. |
| VibeShort, ShortMax | Episode counts for three and six manually checked Russian titles respectively. Retains cached search and bookmarks. Pricing is incomplete. |
| ReelShort | Nine verified selections, 586 episodes excluding trailers. Paid boundaries from the matching Russian FAQs. |
| DramaWave, MoboReels | Network metadata by title ID, with support for legacy Narto bookmarks and official MoboReels catalog entries. |
| [Иви](https://www.ivi.tv/shorts), [Сторис](https://stories.show/app/serials/collections/teper-besplatno) | Complete public number lists with caching. Manually open the official viewing page or link your own files. |

**Publishing a number does not grant playback.** Some old bookmarks do not have a verified list. Numbers without video do not open the in-app player or count as watched. External navigation requires an explicit tap and applies only to Иви and Сторис; the five original catalogs do not create it. Only the six licensed films and your own files can play in the app. No streams from the other seven providers are connected. This does not restore all catalog entries or pricing data from 0.20.4. Russian titles do not guarantee Russian audio.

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

[Release 0.21.4 notes](docs/releases/0.21.4.md) · [Technical notes](memory/docs/project.md) · [Credits](docs/open-films.md)
