# BirchOS TV — standalone Android TV / Firestick client

This is a separate native Android project, not part of the TanStack website. It uses the website's public, read-only TV directory, stream metadata and real schedules. No account, TMDB key, private credential or subscription is needed for Live TV.

## Get the APK

1. Open this repository's **Actions → Build Firestick APK**. The main-branch push starts a build automatically. You can also select **Run workflow**.
2. After the green check, download **BirchOS-Firestick-debug** from that run's Artifacts and unzip it. The APK is `app-debug.apk`.
3. Enable installing unknown apps on your Firestick for your chosen installer, then sideload the APK. With an already paired Android debugging tool: `adb install -r app-debug.apk`.
4. Launch **BirchOS TV**. Enter your published BirchOS HTTPS website address and choose **Connect**. A Lovable editor/preview URL may require access that this native client does not have; use your published site.

The website is not published yet. Publish it in Lovable before connecting. No guessed live address is baked into the app. Optionally set repository Actions variable `BIRCHOS_BASE_URL` or pass `base_url` when running the workflow; the same address can be changed inside the app.

## Included

- Native landscape interface with focusable D-pad controls, channel/category search and paginated channel browsing (60 channels per page).
- Media3/ExoPlayer HLS playback, embedded captions when supplied by the broadcaster, media remote controls and Back to the guide.
- Read-only now/next listings from the real EPG; unavailable schedules and unverified feed status are explicit.
- HTTPS-only service and stream URLs; no arbitrary stream proxy, unlocker or paid-channel restreams.
- Stops playback and releases player/session resources when leaving the app.

This first client is **Live TV only**. Website movies, anime, accounts and watch parties are not ported. Directory membership never guarantees stream availability, country access or playback rights. The original server-side restrictions remain authoritative.

## Build details

Java 17, Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, SDK 35, minimum Android 6/API 23 and Media3 1.5.1. GitHub installs tools and runs only three endpoint-policy unit tests plus the debug APK build. Locally with Android SDK and Gradle installed: `gradle :app:testDebugUnitTest :app:assembleDebug`.

The debug APK is automatically debug-signed and intended for sideload testing, not Amazon Appstore distribution. GitHub-hosted runners may regenerate the debug signing key; uninstall the previous testing build before installing if Android reports a signature conflict. Stable release signing and an Amazon store submission are not configured. The workflow uses the GitHub account's Actions allowance; check its Actions billing settings if GitHub reports a usage limit.

A real Firestick check is still required for remote focus, decoder compatibility and audio/video playback. Source/package validation is not a successful APK build.
