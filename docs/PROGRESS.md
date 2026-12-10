# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: done, verified on the Z Fold 8 (9 Dec). Capture works; MIRROR stays off by default.
- M2 recorder UX: built, in review (`m2-recorder`). Needs a device test: GRAB, threshold trigger, notification GRAB.
- M3 editor + chop: in progress (`m3-editor`).
- M4 export: next.
- M5 polish + Fold: next.

## What exists
- `capture/CaptureService` (foreground, type mediaProjection, startForeground → getMediaProjection order, projection onStop handled, notification **GRAB** + **Stop** actions)
- `capture/CaptureEngine` (AudioRecord playback capture, float with 16-bit fallback, capture thread → RingBuffer → writer thread, header patched every 2 s, silence/overrun/clip tracking, retro buffer feed, trigger feed)
- `audio/` RingBuffer (SPSC), RetroBuffer (last-N GRAB window, allocation-free), Trigger (threshold gate, allocation-free), Segmenter (cuts hits into takes), WavWriter (16/24/32f), WavReader (+`readRange`), Levels, Waveform, Player (AudioTrack preview), TestTone; JVM tests for all but Player/TestTone
- `data/Settings` (SharedPreferences store for capture options)
- UI: one screen (REC/STOP, ARM, GRAB, timer, L/R meter, hints, takes list with play/share/delete), IDM pink & green skin, JetBrains Mono

## M2 what to check on the phone
1. Record, play a riff, tap **GRAB**. A new take appears and holds the last 60 s.
2. Switch **TRIGGER** on, arm, play 5 notes with gaps. After Stop you get 5 takes.
3. While recording, pull the notification down and tap **GRAB** there. Same result as the in-app button.
4. A silent synth app shows the hint that names low-latency/exclusive/AAudio settings.

## Next
- M3 editor + chop, then M4 export, then M5 polish + Settings screen.

## Blockers / ESCALATE
Nothing escalated. Open questions for Matt, not blockers:
- Which synth apps record silent? Try each app's audio settings (turn off low-latency / exclusive / AAudio, or pick OpenSL / compatibility mode) and a YouTube video as a control.
- MIRROR is not needed on the Fold 8 (tone records with it off). Keep it off; it moves into Settings in M5.
- Keep the TONE button (moves into Settings in M5).
