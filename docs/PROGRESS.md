# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: done, verified on the Z Fold 8 (9 Dec). Capture works; MIRROR stays off by default.
- M2 recorder UX: **merged to main** (GRAB, threshold trigger, notification GRAB).
- M3 editor + chop: **merged to main**.
- M4 export: **merged to main**.
- M5 polish + Fold: **merged to main** (Settings screen, two-pane layout).
- Next: M6 review, audio-thread audit, signed release build (Claude).

CI on `main` is green and the rolling `test-build` release carries the merged APK.

## What exists
- `capture/CaptureService` (foreground, type mediaProjection, startForeground → getMediaProjection order, projection onStop handled, notification **GRAB** + **Stop** actions, cuts trigger hits into takes on stop)
- `capture/CaptureEngine` (AudioRecord playback capture, float with 16-bit fallback, capture thread → RingBuffer → writer thread, header patched every 2 s, silence/overrun/clip tracking, retro buffer feed, trigger feed; the capture loop still allocates nothing and does no I/O)
- `audio/` RingBuffer (SPSC), RetroBuffer (last-N GRAB window), Trigger (threshold gate), Segmenter (cut hits / chops into takes), WavWriter (16/24/32f), WavReader (+`readRange`), WavExport (export + naming), Dsp (trim, fades, normalize, DC, reverse, zero crossing, silence/transient chop), Pitch (YIN + note names), Levels, Waveform, Player (AudioTrack preview, file and in-memory), TestTone
- `data/Settings` (SharedPreferences store), `export/Exporter` (SAF), `ui/` (Recorder, Editor, Settings, TabBar, two-pane layout at 720 dp)
- JVM tests for every DSP and file-format function; Player, Exporter and the screens are Android-only and untested on the JVM

## Matt's test list (M2–M5)
1. Record, play a riff, tap **GRAB**. A take appears and holds the last 60 s.
2. Switch **TRIGGER** on, arm, play 5 notes with gaps. After Stop you get 5 takes.
3. Unfold the Fold: recorder left, editor right. Fold it: the three tabs still work.
4. EDIT a take: tap the wave for IN/OUT, pinch to zoom, **TRIM**, **FADE IN 50**, **NORMALIZE**, play the selection.
5. **BY SILENCE** on a riff with gaps; check the chop ranges.
6. **DETECT NOTE** on a held bass note; is the note name right?
7. Set the export folder to the Thunder Plus sample folder, export 24-bit, load it in Thunder Plus.
8. SETTINGS: TONE self-test still records at about −12 dBFS.
9. Force-stop the app mid-record, reopen: is the take listed and playable?

## Next
- Claude: M6 full diff review, audio-thread audit, fixes, signed release build, updated checklist.
- Process note: this session had no GitHub credentials, so the four milestone branches were merged into `main` with merge commits instead of PR pages. Branch names: `m2-recorder`, `m3-editor`, `m4-export`, `m5-polish`.

## Blockers / ESCALATE
Nothing escalated. Open questions for Matt, not blockers:
- Which synth apps record silent? Try each app's audio settings (turn off low-latency / exclusive / AAudio, or pick OpenSL / compatibility mode) and a YouTube video as a control.
- MIRROR is not needed on the Fold 8 (tone records with it off). It is off by default and lives in SETTINGS.
- TONE lives in SETTINGS now.
