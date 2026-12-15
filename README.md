# MRAPRGUILD Video Player Pro
Native Android Media3 player, v1.0.0 initial implementation.

Features: local document picker, HTTPS and RTSP streams, HLS/DASH, playback progress and estimated bandwidth, audio/video/subtitle track selection, external subtitles, device equalizer, speed, resume, sleep timer, cinema mode (long press video to exit), PiP and seek controls.

Device codec support determines resolution, HDR and surround output. No guaranteed Dolby/DTS decoding. HTTP cleartext is disabled. Only play authorized sources.

Build: Java 17, Gradle 8.9, Android SDK 35. Run gradle testDebugUnitTest lintDebug assembleDebug. GitHub Actions provides APK artifacts; manually dispatch with publish enabled for v1.0.0 after verification.

Not yet implemented: LibVLC fallback, Compose UI, 30 themes, Tamil localization, SMB/WebDAV, IPTV playlist parsing, background media service, custom headers, library indexing, audio/subtitle sync and gesture controls. Device testing and production signing remain pending.

Dependencies: AndroidX Media3 (Apache-2.0), AndroidX Activity (Apache-2.0), Kotlin (Apache-2.0), JUnit (EPL-1.0).
