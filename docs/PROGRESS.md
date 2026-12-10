# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: done, verified on the Z Fold 8 (9 Dec). Capture works; MIRROR stays off by default.
- M2 recorder UX: built, in review (`m2-recorder`). Needs a device test: GRAB, threshold trigger, notification GRAB.
- M3 editor + chop: built, in review (`m3-editor`, stacked on `m2-recorder`). Needs a device test: trim/fade/normalize, auto-chop.
- M4 export: built, in review (`m4-export`, stacked on `m3-editor`).
- M5 polish + Fold: built, in review (`m5-polish`, stacked on `m4-export`).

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

## M3 what to check on the phone
1. Open a take, tap **EDIT**. Drag/tap the waveform to set IN/OUT, pinch to zoom. Does IN and OUT land where you expect?
2. **TRIM**, then **FADE IN 50**, **NORMALIZE**. Play the selection: any clicks at the edges?
3. **BY SILENCE** on a riff with gaps. Do the chop count and ranges look right?
4. **DETECT NOTE** on a held bass note. Is the note name right?
5. **SAVE**, go back to RECORDER, play the take. Does it match what you edited? (RELOAD must undo everything.)

## M4 what to check on the phone
1. In EDITOR, **CHOOSE** the folder Thunder Plus loads samples from, then **EXPORT WAV**. Load the file in Thunder Plus. Right pitch, no clicks, both channels?
2. Export the same take as **16** and as **32F**, and once with **MONO**. Do all three load?
3. Export again with **MONO**. Is the level close to the stereo file, and the image centre (we average the channels, see DECISIONS)?
4. Auto-chop a riff, then **EXPORT n CHOP(S)**. One WAV per kept chop, named by the pattern?
5. Set the pattern to `{name}_{note}_{n}`, detect a note, export. Is the file called e.g. `bass_C2_01.wav`?

## M5 what to check on the phone
1. **Unfold** the Fold: recorder left, editor right. Does the editor show the take you pick on the left?
2. **Fold** it: the three tabs (RECORDER / EDITOR / SETTINGS) still work?
3. SETTINGS: TONE self-test records at about -12 dBFS, and 16-BIT / MIRROR are there.
4. Start a recording, then force-stop the app or swipe it away mid-record. Reopen: is the take in the list and playable?
5. Rotate mid-record. Recording and the meter keep going?

## Next
- Claude: M6 review, audio-thread audit, signed release build.

## Blockers / ESCALATE
Nothing escalated. Open questions for Matt, not blockers:
- Which synth apps record silent? Try each app's audio settings (turn off low-latency / exclusive / AAudio, or pick OpenSL / compatibility mode) and a YouTube video as a control.
- MIRROR is not needed on the Fold 8 (tone records with it off). Keep it off; it moves into Settings in M5.
- Keep the TONE button (moves into Settings in M5).
