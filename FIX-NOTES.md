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


## 0.5.8 (build 30): Up Next and episode controls
The native custom player shows a next-episode card in the final 90 seconds of a known episode. The countdown follows playback position (pauses and buffering freeze it). Play Now jumps immediately; Cancel or Back dismisses the card and disables automatic advancement for that episode, including at its end. The existing Next Ep toggle still controls automatic advancement. The old early outro jump is replaced by this cancellable countdown, so post-credits are not silently cut off.

The last known episode offers Back to Episodes rather than inventing a next-season episode. Select another season from the details screen. Episode stills are passed alongside the queue; the show poster is the fallback. The accompanying BirchOS catalog change exposes TMDB episode stills; publish that change for actual episode thumbnails (older catalog versions still work with poster fallback).

Next-source resolution runs in the background when the card appears. Prepared sources match episode/type/selected anime audio and expire after two minutes. Missing/unfinished preparation uses normal resolution. Anime remains on selected MegaPlay Dub/Sub. Preparation does not prebuffer video or guarantee instant playback.

A floating Skip Intro button is available in the opening window when the intro has not already been skipped. Press Up to focus it, then Select. Existing Skip Intro On still automatically skips using the configured duration; turn it Off for manual control. No intro timestamps are invented or detected; configured skip length is used.

Verification: six focused Kotlin/JUnit countdown, cancellation, finale, audio-cache and intro-window tests passed. Archive integrity checked. No full Android build or Firestick remote/playback test performed. This is a source ZIP, not an APK; it has not been pushed to the Android repository.
