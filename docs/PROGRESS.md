# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: built (Claude), **BLOCKED on device: takes record silence on the Z Fold 8.** Do not start M2 until fixed. Paused 9 Dec.

## What exists
- `capture/CaptureService` (foreground, type mediaProjection, startForeground → getMediaProjection order, projection onStop handled, notification Stop action)
- `capture/CaptureEngine` (AudioRecord playback capture, float with 16-bit fallback, capture thread → RingBuffer → writer thread, header patched every 2 s, silence/overrun/clip tracking)
- `audio/` RingBuffer (SPSC), WavWriter (16/24/32f), WavReader, Levels, Player (AudioTrack preview); JVM tests for all but Player
- UI: one screen (REC/STOP, timer, L/R meter, hints, takes list with play/share/delete), IDM pink & green skin, JetBrains Mono

## Next
- M2 (Kilo) after device test: retro GRAB buffer, threshold trigger, notification GRAB action, silence hint already present.

## Blockers / ESCALATE
**Silent capture on Galaxy Z Fold 8 (Claude owns this, not Kilo).**
- Symptom: REC → consent (entire screen) → recording runs, but the WAV is silent (waveform flat / SILENT).
- Tried, all silent per Matt: default (float), 16-BIT on, MIRROR (2×2 virtual display) on.
- Added for the next test (build after aee215e): TONE self-test (440 Hz, ALLOW_CAPTURE_BY_ALL) and a live line "reads N · frames N · max X dB".
  - reads stay 0 → AudioRecord never gets data (projection/policy issue).
  - reads climb, max SILENT, tone missing → mix delivers zeros (device/One UI policy; check Separate app sound, Dolby, Android 16 projection changes).
  - tone recorded but synth silent → the synth app blocks capture or plays via MMAP exclusive; capture works.
- Next step if still unclear: a fresh session with the top model, adb logcat from the Fold (`adb logcat -s AudioPolicyManager AudioFlinger MediaProjection`).
