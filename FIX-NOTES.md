# BirchOS Firestick 0.5.6 (build 28)

Based on source commit 3d6e8e9d298bbc8fcbff7747349719328198d41b.

Audio now combines unique languages from discovered movie/TV sources, embedded tracks, and small background HLS master-playlist scans. Selecting a language switches tracks or sources and retains playback position. Unlabelled audio remains selectable; missing languages are not invented. Slower providers continue discovery for up to 30 seconds, updating the menu without restarting playback.

First available source starts immediately. Initial VOD buffer threshold is 1 second; recovery is 3 seconds, with up to 50 seconds retained. Live-TV buffering is unchanged. Remote provider/network speed is outside the app’s control.

Merge the ZIP contents into chickneboinki/birchos-firestick, retaining that repository’s signing secrets. Its existing workflow builds/signs the APK. No push or release was performed here. This is source code, not an installable APK.

Only focused Kotlin checks were used, not a full Android build or Firestick playback test. Providers that time out or omit language metadata cannot contribute verified languages. Third-party embed players do not expose their private audio tracks to the custom player.


## 0.5.7 (build 29): Firestick MegaPlay anime correction
Anime-tab items now retain their anime identity through details, episode queues and native playback. Anime films retain movie lookup coordinates. MegaPlay direct HLS enters the existing ExoPlayer custom player; no web player changes are included. Subtitle parsing accepts the backend's src key and legacy url key. The fallback origin is the confirmed BirchOS deployment, not birchostvv22. Automatic native retries do not silently substitute Japanese Sub when English Dub is selected; unavailable audio shows a message, and the Audio menu can explicitly select the other stream. Existing cross-source audio and buffer improvements remain.

Previously saved Continue Watching entries typed SERIES/MOVIE retain their old type; reopen that title from the Anime tab to refresh its playback identity.

Verification for 0.5.7: six focused JVM/Kotlin regression tests passed (anime series/film identity, ordinary media identity, Dub-first selection, subtitle src/legacy url parsing, and no automatic Sub substitution). No full Android build or Firestick device playback was run.
