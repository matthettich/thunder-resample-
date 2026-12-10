# Decisions

- Capture state is a process-wide StateFlow on CaptureService's companion instead of a bound service: same process, less code. (Claude, M1)
- Takes are stored as 32-bit float WAV in app-private `files/takes/`; export (M4) converts to 16/24/32f. (Claude, M1)
- Previews play through AudioTrack (float), not MediaPlayer, whose float WAV support varies by device. The manifest's `allowAudioPlaybackCapture=false` keeps previews out of new takes. (Claude, M1)
- Toolchain pinned to known-good versions (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compile/target SDK 35). Bump in a separate PR if needed. (Claude, M0)
- Skin colours and font come from thunder-plus `index.html` (`data-skin="idmpg"`, JetBrains Mono, OFL licence in docs/). (Claude, M0)
- UI is a single screen for now; a two-pane layout for the unfolded Fold comes in M5. (Claude, M1)
- GRAB reads a preallocated last-N-seconds buffer that the capture thread fills in place; the copy runs on a GRAB thread, so the audio loop never allocates or locks. (M2)
- Threshold mode marks hit start/end frames in the continuous take and the service cuts them into separate files on Stop; opening files on the audio thread is not allowed. Hits get 100 ms pre-roll, a 100 ms tail and a 20 ms minimum length. (M2)
- A GRAB during recording saves an extra take and leaves the session take running, so a riff stays in both places. (M2)
- Trigger mode keeps the full take when no hit crossed the threshold, so a failed arm can still be inspected. When hits exist the master file is deleted after splitting. (M2)
- Settings live in SharedPreferences behind `data/Settings` instead of DataStore: no new dependency, same one-screen read/write. (M2)
