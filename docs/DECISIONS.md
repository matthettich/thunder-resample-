# Decisions

- Capture state is a process-wide StateFlow on CaptureService's companion instead of a bound service: same process, less code. (Claude, M1)
- Takes are stored as 32-bit float WAV in app-private `files/takes/`; export (M4) converts to 16/24/32f. (Claude, M1)
- Previews play through AudioTrack (float), not MediaPlayer, whose float WAV support varies by device. The manifest's `allowAudioPlaybackCapture=false` keeps previews out of new takes. (Claude, M1)
- Toolchain pinned to known-good versions (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compile/target SDK 35). Bump in a separate PR if needed. (Claude, M0)
- Skin colours and font come from thunder-plus `index.html` (`data-skin="idmpg"`, JetBrains Mono, OFL licence in docs/). (Claude, M0)
- UI is a single screen for now; a two-pane layout for the unfolded Fold comes in M5. (Claude, M1)
