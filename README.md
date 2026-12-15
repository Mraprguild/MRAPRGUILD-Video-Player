# MRAPRGUILD Video Player Pro
Native Android Media3 player, v2.4.0 Cinema Edition.

UI redesign (red/black cinema theme): splash with loader, Home (Videos/Audio/Online/Favorites tiles, Recently Played with resume progress), Videos list with All/Movies/Series/Clips chips, thumbnails and 4K/FHD/HD badges, grouped Settings, landscape player overlay (brightness and volume sliders, lock, double-tap and 10 s seek, PiP, rotate), 10-band-style equalizer card with presets (uses the device's real band count), and a real-time audio/video info card.

Player controls (v2.4.0): swipe up/down on the left half for brightness and on the right half for volume with an on-screen percentage, swipe sideways to seek, double-tap to skip 10 s, tap the sun/speaker icons for auto brightness / mute. Player Settings panel (speed, screen mode, subtitle size/colour/background, gesture switches) and 5 design styles under Settings.

Notes: Movies/Series/Clips are a file-name and duration heuristic. HDR badge appears only when the stream reports HDR10/HLG. Brightness acts on this app's window only.

Features: local document picker, HTTPS and RTSP streams, HLS/DASH, playback progress and estimated bandwidth, audio/video/subtitle track selection, external subtitles, device equalizer, speed, resume, sleep timer, cinema mode (long press video to exit), PiP and seek controls.

Device codec support determines resolution, HDR and surround output. No guaranteed Dolby/DTS decoding. HTTP cleartext is disabled. Only play authorized sources.

Build: Java 17, Gradle 8.9, Android SDK 35. Run gradle testDebugUnitTest lintDebug assembleDebug. GitHub Actions provides APK artifacts; manually dispatch with publish enabled for v1.0.0 after verification.

Not yet implemented: LibVLC fallback, Compose UI, 30 themes, Tamil localization, SMB/WebDAV, IPTV playlist parsing, background media service, custom headers, library indexing, audio/subtitle sync and gesture controls. Device testing and production signing remain pending.

Dependencies: AndroidX Media3 (Apache-2.0), AndroidX Activity (Apache-2.0), Kotlin (Apache-2.0), JUnit (EPL-1.0).
