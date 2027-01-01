# MyCar Custom Fork — Context Map

Concise map for token-efficient sessions. Keep updated when features or releases change.

## Project & Branch
- **Fork:** `https://github.com/anhkfv2024/MyCar` (upstream `sirionero/mycar`, AGPL-3.0 — keep `ui/AboutLinks.kt` `SOURCE` pointing upstream).
- **Active branch:** `custom/youtube-signin-vi` (**never** commit or push to `main`).
- **Latest release:** `v1.2.36` (`versionCode = 99` in `app/build.gradle.kts`).

## Token-Efficiency Rules
- **NEVER read `CLAUDE.md` (283 KB) in full.** Use `rg -n` and ranged `view_file` (`StartLine`–`EndLine`) on large files.
- Run Gradle quietly: `./gradlew ... -q --no-daemon`.
- **NEVER use `gh run watch`** (prints thousands of TUI redraw lines). Poll quietly instead:
  `while [ "$(gh run view $ID -R anhkfv2024/MyCar --json status -q .status)" != "completed" ]; do sleep 20; done && gh run view $ID -R anhkfv2024/MyCar`
- Stage specific paths (`git add <paths>`); never commit symlinks or scratch files in repo root.

## Custom Feature & File Index
All Kotlin paths below are under `app/src/main/java/io/github/sirionero/mycar/`:
- **Shizuku, VirtualDisplay, Split-Screen, Launcher & Dock:**
  - `shizuku/ShizukuHelper.kt` (`selectedApps`), `shizuku/ShizukuVirtualDisplay.kt` (`Slot.PRIMARY`/`SECONDARY`, `openInSlot`), `shizuku/ShizukuDisplayService.kt`, `shizuku/ShizukuDisplayFlags.kt`
  - `ui/ShizukuSettings.kt`, `car/PhoneAppsScreen.kt`, `car/ShizukuEntries.kt` (`SHIZUKU_PREFIX = "shizuku:"`), `car/CarLauncher.kt`, `car/NavApps.kt`
- **External Wallpapers (Gallery / URL / Bing HD + Dim & Blur):**
  - `car/design/ExternalWallpaper.kt`, `car/design/Wallpapers.kt`, `car/WallpaperPicker.kt`, `ui/CarScreenSettings.kt`
- **Vietnamese UI & Voice Assistant:**
  - `AppLanguage.kt`, `app/src/main/res/values-vi/strings*.xml`
  - `speech/VoiceLanguage.kt` (`VI`), `speech/SpeechModels.kt` (`VIET_ASR` = `VI` 82 MB int8 Zipformer2, `WHISPER` = `ZH, VI`)
  - `car/AssistantVietnamese.kt` (`VietnamesePhrases`), `car/AssistantLanguage.kt`, `car/ReplyWords.kt`, `car/AssistantCommands.kt`
- **Web Music (YouTube Cookie Import, Zing MP3, NhacCuaTui) & Cinema VN IPTV:**
  - `webmusic/WebMusic.kt` (`zing-mp3`, `nhaccuatui`), `webmusic/WebMusicMediaService.kt`, `app/src/main/AndroidManifest.xml`
  - `webmusic/CookieImport.kt`, `webmusic/CookieImporter.kt`, `ui/MusicSettings.kt`, `ui/CinemaSettings.kt`, `ui/CinemaSources.kt` (iptv-org VN presets)
- **Dashboard, Vietmap Live Feed & Vehicle Profiles Editor:**
  - `car/CarDashboardScreen.kt` (offline VN Lunar calendar + GPS/VM Feed speed/limit/alerts), `car/LunarCalendar.kt`
  - `vmfeed/VmFeed.kt` (`org.ungoogled.VM_FEED` broadcast receiver, `VmFeedPrefs`, `VmIconCache`), `car/VmAlertBubble.kt` (draggable floating bubble over apps & Shizuku), `MyCarApplication.kt`
  - `VehicleProfile.kt`, `ui/VehicleProfilesSettings.kt` (`vehicles.json` editor)
- **Custom Unit Tests** (`app/src/test/java/io/github/sirionero/mycar/`):
  - `car/AssistantVietnameseTest.kt`, `car/LunarCalendarTest.kt`, `car/design/ExternalWallpaperTest.kt`, `shizuku/ShizukuDisplayFlagsTest.kt`, `webmusic/CookieImportTest.kt`, `vmfeed/VmFeedTest.kt`

## Build, Localization & Release Rules
- **10-locale string parity:** Any edit in `app/src/main/res/values*` must match all 10 locales (`values`, `values-{it,es,de,fr,pt,el,ru,zh,vi}`), escape `'` → `\'` and `"` → `\"`, preserve placeholders, and pass `python3 tools/check_strings.py`.
- **Codebase quirks:**
  - `AppSettings` only supports `getString` / `putString`.
  - Native mGBA requires `git submodule update --init --depth 1`.
  - Unit tests run on JVM (`isReturnDefaultValues = true`).
  - `update/UpdateChecker.kt` points to `anhkfv2024/MyCar` (keep it pointing to the fork).
- **Releases & Signing:**
  - Signed via 4 GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_STORE_PASSWORD`, `KEYSTORE_KEY_ALIAS`, `KEYSTORE_KEY_PASSWORD`.
  - **Never** upload binary APKs from the VM — GitHub Actions `.github/workflows/release.yml` builds & attaches `myCar-release.apk` and `myCar-vX.Y.Z-mapping.txt`.
  - To release `vX.Y.Z`:
    1. Bump `versionCode` & `versionName` in `app/build.gradle.kts`.
    2. Update `.github/release-notes.md` (and `CUSTOM.md` latest release line).
    3. Verify `bash .github/release-kind.sh vX.Y.Z app/build.gradle.kts` and `python3 tools/check_workflows.py` (+ `python3 tools/check_strings.py` if strings changed).
    4. Commit & push `custom/youtube-signin-vi`, then `git tag vX.Y.Z && git push origin vX.Y.Z`.

## Smart features (1–6)
- Location links from messages → navigate: `notify/LocationLinkExtractor.kt`, `car/LocationNavigator.kt`, Shizuku `launchUri`.
- OTT calls on car screen: `call/OttCallNotification.kt`, `CarCalls.kt`.
- Cinema floating PiP: `car/CinemaPip.kt` (rebinds WebView callbacks, resets field focus tracking on expand, rebuilds WebView when VirtualDisplay changes across Car Preview restarts, and pins `<video>` to 100% viewport).
- Vietnamese Telex/VNI: `car/VietnameseIme.kt`, `CarKeyboard.kt`.
- Floating/karaoke lyrics: `car/LyricsOverlay.kt`, `MediaScreen.kt`.
- Gemini assistant: `car/GeminiBrain.kt` (key, **Automatic** live `/v1beta/models` discovery/failover, Google Search grounding with JSON-mode 400 fallback, thought-part JSON parsing, expanded actions `search_video`/`search_web`/`call`/`stop_navigation`/bilingual app+Cinema+WebMusic+Shizuku dispatch, and AI reply voice mode in Settings > Assistant; car quick pickers in `CarSettingsScreen.kt`; `BrowserRequests` in `WebApp.kt`/`CarApps.kt`). Strings in `strings_smart.xml` translated across all 10 locales.
- Smart local TTS & reply language detection: `speech/TtsLocaleHelper.kt`, `speech/VoiceLanguages.kt` (avoids Chinese OEM TTS engines reading Vietnamese/English replies; switches to Google TTS when installed, falls back to Gemini TTS).
- Quick questions list on mic tap: `car/QuickQuestions.kt` (customizable list in Settings > Assistant, defaults VI/EN, rendered as tappable chips in `car/AssistantOverlay.kt`).
- Live web search: `car/LiveWebSearch.kt` (optional Tavily API key in Settings > Assistant — sends query text only, never GPS/notifications/history — with Google News RSS fallback sorted newest-first and source-deduped; summarized by Gemini regular chat quota or spoken directly if chat quota is exhausted).
- Tests: `notify/LocationLinkExtractorTest.kt`, `car/VietnameseImeTest.kt`, `car/GeminiResponseParserTest.kt`, `car/GeminiPolicyAndSwitchTest.kt`, `car/LiveWebSearchTest.kt`, `car/QuickQuestionsTest.kt`, `speech/TtsLocaleHelperTest.kt`.
