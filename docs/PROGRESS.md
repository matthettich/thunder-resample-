# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: built (Claude). **Capture verified on the Z Fold 8 (9 Dec):** the TONE self-test records at -12 dBFS (float, 48 kHz, mirror on). Earlier silent takes came from the synth apps themselves (PLAN.md R1/R2), not the capture path. M2 may start.

## What exists
- `capture/CaptureService` (foreground, type mediaProjection, startForeground → getMediaProjection order, projection onStop handled, notification Stop action)
- `capture/CaptureEngine` (AudioRecord playback capture, float with 16-bit fallback, capture thread → RingBuffer → writer thread, header patched every 2 s, silence/overrun/clip tracking)
- `audio/` RingBuffer (SPSC), WavWriter (16/24/32f), WavReader, Levels, Player (AudioTrack preview); JVM tests for all but Player
- UI: one screen (REC/STOP, timer, L/R meter, hints, takes list with play/share/delete), IDM pink & green skin, JetBrains Mono

## Next
- M2 (Kilo) after device test: retro GRAB buffer, threshold trigger, notification GRAB action, silence hint already present.

## Blockers / ESCALATE
Resolved: capture path works (tone self-test). Open questions for Matt, not blockers:
- Which synth apps record silent? Try each app's audio settings (turn off low-latency / exclusive / AAudio, or pick OpenSL / compatibility mode) and a YouTube video as a control.
- MIRROR is not needed on the Fold 8 (tone records with it off). Keep it off by default; it can move into Settings in M5.
- Keep the TONE button (move it into Settings in M5).
