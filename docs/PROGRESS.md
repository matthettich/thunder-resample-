# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: built (Claude). **M1 READY FOR DEVICE TEST.** Matt tests on the Fold, then Kilo continues with M2.

## What exists
- `capture/CaptureService` (foreground, type mediaProjection, startForeground → getMediaProjection order, projection onStop handled, notification Stop action)
- `capture/CaptureEngine` (AudioRecord playback capture, float with 16-bit fallback, capture thread → RingBuffer → writer thread, header patched every 2 s, silence/overrun/clip tracking)
- `audio/` RingBuffer (SPSC), WavWriter (16/24/32f), WavReader, Levels, Player (AudioTrack preview); JVM tests for all but Player
- UI: one screen (REC/STOP, timer, L/R meter, hints, takes list with play/share/delete), IDM pink & green skin, JetBrains Mono

## Next
- M2 (Kilo) after device test: retro GRAB buffer, threshold trigger, notification GRAB action, silence hint already present.

## Blockers / ESCALATE
(none)
