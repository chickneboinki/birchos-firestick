# BirchOS Firestick 0.5.6 (build 28)

Based on source commit 3d6e8e9d298bbc8fcbff7747349719328198d41b.

Audio now combines unique languages from discovered movie/TV sources, embedded tracks, and small background HLS master-playlist scans. Selecting a language switches tracks or sources and retains playback position. Unlabelled audio remains selectable; missing languages are not invented. Slower providers continue discovery for up to 30 seconds, updating the menu without restarting playback.

First available source starts immediately. Initial VOD buffer threshold is 1 second; recovery is 3 seconds, with up to 50 seconds retained. Live-TV buffering is unchanged. Remote provider/network speed is outside the app’s control.

Merge the ZIP contents into chickneboinki/birchos-firestick, retaining that repository’s signing secrets. Its existing workflow builds/signs the APK. No push or release was performed here. This is source code, not an installable APK.

Only focused Kotlin checks were used, not a full Android build or Firestick playback test. Providers that time out or omit language metadata cannot contribute verified languages. Third-party embed players do not expose their private audio tracks to the custom player.
