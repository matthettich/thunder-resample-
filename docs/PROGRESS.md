# Progress

**Rolling test APK (main):** https://github.com/matthettich/thunder-resample-/releases/download/test-build/thunder-resample-debug.apk

## Status
- M0 scaffold + CI: done (Claude)
- M1 capture proof: done, verified on the Z Fold 8 (9 Dec). Capture works; MIRROR stays off by default.
- M2 recorder UX: **merged to main** (GRAB, threshold trigger, notification GRAB).
- M3 editor + chop: **merged to main**.
- M4 export: **merged to main**.
- M5 polish + Fold: **merged to main** (Settings screen, two-pane layout).
- Layout fixes from the emulator pass: merged to main.
- Export through the SAF picker (24-bit, MONO, 32F, chopped set) checked in an emulator: fixed a name clash and a folder label.
- M6 fixes: stop off the main thread, the recording take hidden, unique REC names, error kept, playback end, stale hints (10 Dec).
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
7. Set the export folder to the Thunder Plus sample folder, export 24-bit, load it in Thunder Plus. (The 24-bit and MONO files are already proven valid in an emulator; this step tests Thunder Plus reading them.)
8. SETTINGS: TONE self-test still records at about −12 dBFS.
9. Force-stop the app mid-record, reopen: is the take listed and playable?

## Emulator check (10 Dec, API 30 x86_64)
The merged build ran in an Android emulator before Matt's device test:
- Recorder, editor and settings render in the folded layout (411 dp and 360 dp) and in the two-pane layout at 1280 dp.
- No launch crash and no FATAL EXCEPTION in logcat while switching screens, resizing the display and opening a take.
- Screenshots: `docs/screenshots/`.
- Three layout bugs found and fixed: the app title was drawn twice in the two-pane header, the wide header's button said "THUNDER+" instead of SETTINGS, and NORMALIZE wrapped onto two lines at 360 dp.
- Not covered: capture itself (an emulator has no app playback to record), MediaProjection consent, and the Fold's real panel sizes.

## Export check through the system folder picker (10 Dec, API 30 x86_64)
The export path ran end to end in the emulator, with the real system folder picker:
- Picked a new folder through the picker and granted access (the app asks for write access once and keeps it).
- Exported the test take at 24-bit stereo and again with MONO: `take_20261210_120000_01.wav` (748 844 bytes) and `take_20261210_120000_01_2.wav` (374 444 bytes).
- Both files open correctly outside the app: RIFF/WAVE, PCM (tag 1), 48 000 Hz, 24-bit, 124 800 frames (2.600 s), correct byte rate, block align and RIFF size.
- MONO equals the average of the two channels to within half a 24-bit step.
- The exported mono file also loads back into the app's own editor (2.600 s, 124 800 frames, peak −9.6 dBFS).
- No crash and no FATAL EXCEPTION in logcat during pick, export or reload.
- Two bugs found and fixed: a second export to the same folder was renamed by the provider to `name.wav (1)`, which loses the extension — the app now picks `name_2.wav` itself; and the folder label showed the document id (`primary:Export`) instead of `Export`.
- Screenshot: `docs/screenshots/wide-export-mono.png`.

### 32-bit float and chopped sets (same day)
- 32F export: `take_20261210_120000_01.wav`, 998 458 bytes, IEEE float (tag 3), stereo, 48 000 Hz, 124 800 frames. Chunks are `fmt ` (18), `fact` (4), `data`. The samples are bit-identical to the source take.
- Chopped set: **BY SILENCE** found 3 chops (0.000–0.620, 0.980–1.620, 1.980–2.600 s). **EXPORT 3 CHOP(S)** at 24-bit wrote three files of 178 604, 184 364 and 178 604 bytes. Each is a valid 24-bit stereo WAV, and each matches the source at its own offset to within one 24-bit step.
- Both the 32F file and a chop load back into the app: 2.600 s / 124 800 frames and 0.620 s / 29 760 frames, peaks as expected, waveform drawn, IN/OUT at 0.620 s.
- No crash and no FATAL EXCEPTION in logcat.
- Chop numbering is set-wide: a chop set exported into a folder that already holds a name from the set gets the same copy marker on every file. Checked in the emulator: whole take first, then chops gives `_01_2`, `_02_2`, `_03_2`; a clean folder gives `_01`, `_02`, `_03`; a second set gives `_01_2`, `_02_2`, `_03_2`.
- Not covered: a real SD card or Google Drive provider (the emulator has internal storage only), and Thunder Plus reading the files.
- Screenshot: `docs/screenshots/wide-export-chops.png`.

## M6 review: `capture/` and the audio thread (10 Dec)
Checked `capture/CaptureEngine`, `CaptureService`, `CaptureState`, and the audio classes they drive (`RingBuffer`, `RetroBuffer`, `Trigger`, `Segmenter`, `WavWriter`), plus the permission and consent path in `MainActivity`, against PLAN.md §4.

Already right, no change:
- §4.1 and §4.3 order: RECORD_AUDIO and POST_NOTIFICATIONS are asked at runtime before the consent dialog; whole-screen consent on API 34+ (`createConfigForDefaultDisplay`); the single-use consent Intent goes straight to the service; `startForeground(..., MEDIA_PROJECTION)` runs before `getMediaProjection`; the callback's `onStop` is handled.
- §4.5: 48 kHz stereo float, 16-bit fallback, buffer of `max(4 × min, 200 ms)`.
- §4.6: dedicated thread at `THREAD_PRIORITY_URGENT_AUDIO`, `READ_BLOCKING`, preallocated buffers; the loop allocates, locks, logs and writes nothing.
- §4.7: header patched every 2 s and on close; RIFF word pad handled.

Fixed in this review:
1. **Trigger marks drifted after a disk overrun.** The trigger counted every frame read, but the ring drops frames when the disk falls behind, so the file was shorter and every later hit was cut at the wrong place. The trigger now counts only the frames that reached the ring.
2. **Trigger close raced the capture thread.** `stop()` closed the open hit before joining that thread. It now closes it after the join, so a hit can't be closed twice or read while it is written.
3. **The audio record could be released under a blocked read.** After a 1 s join timeout `stop()` released it anyway, which throws on the capture thread. It now keeps the device open and reports an error; the read loop also catches read exceptions and reports them.
4. **A dead stream spun the audio thread at full speed.** `READ_BLOCKING` returning 0 forever is now detected after about 1 s and reported as "No audio arrived from the capture stream".
5. **A second START left the UI on STARTING.** It now returns to RECORDING.
6. **Revoking screen sharing was silent.** The status-bar chip stop now says the take was saved.

### Storage guard (10 Dec)
- **REC refuses to start under 200 MB free.** The check runs before the permissions and the consent dialog, so the user sees the reason instead of a take that breaks mid-write. 200 MB is about nine minutes of stereo float, plus room for the system.
- **The takes list shows size.** Each row shows the duration and the file size, and the list header shows the total, so it is clear what fills the disk.
- The sizing maths (`data/Storage`) is unit-tested on the JVM: bytes per minute, whole minutes that fit, readable sizes, and the refusal boundary (just under and exactly at the reserve).
- Not covered: the check runs at REC only. GRAB during a session, or a session that starts with 200 MB free and runs past nine minutes, can still fill the disk.
- Checked in the emulator at 360 dp and at 1280 dp (two panes): the size line stays on one line, and the list total fits. At 360 dp a take name now wraps to a second line, because one line hid the end of every name and the three takes looked the same. Screenshots: `docs/screenshots/narrow360-takes.png`, `docs/screenshots/wide-takes.png`.

Checked with `./gradlew testDebugUnitTest assembleDebug`. The storage check and the size line can be tried on any device: with the disk nearly full, REC must refuse and say how much is free. Not verified on hardware: every audio fix is inside the audio thread or the projection callback, which an emulator cannot drive. The device test that covers them: record, let the disk fall behind or stop from the status-bar chip, and check that the takes are still right.

## M6 review of M2–M5 (Claude, 10 Dec)
Fixed:
1. **Library playback playhead and ending** (regression from M3): playing a take from the list no longer set its length, so the playhead stuck and the end could be clipped. The loop preview's playhead also stuck at the end after the first pass.
2. **Editor −10 ms / +10 ms moved OUT the wrong way.**
3. **Trigger's click filter never fired**: the 100 ms pre-roll counted toward the 20 ms minimum.
4. **Full-window GRAB race**: the oldest frames could be overwritten mid-copy. A 100 ms guard fixes it.
5. **Overlapping exports shared one temp file**; a failed copy now also removes the empty file from the sample folder.
6. **Re-chopping a take overwrote the first chop set**, and two GRABs in one second overwrote each other.
7. **Save/export could write a half-edited mix** if an edit was tapped while it ran.
8. **WavWriter doubled memory** on big writes.
9. TONE could crash the app if the device refused its audio track (Claude's M1 code).
10. A date test failed outside UTC.

Still open: Stop can block the UI up to 4 s if a capture thread hangs; the take being recorded can be deleted; MainActivity (800 lines) should be split.

Device checks for this build: play a take from the list (playhead moves, end isn't clipped); LOOP preview playhead wraps; OUT −10 ms moves left; trigger mode ignores a single short click; chop the same take twice (both sets kept).

## M6 fixes: stop, recording take, names, playback end (10 Dec)
Fixed:
1. **Stop no longer blocks the UI.** The stop work, including both thread joins (up to 4 s), runs on a `resample-stop` thread. The state update and the trigger split follow on the main thread. A START that races the stop is refused until the service is gone. `session`, `stopping` and `finishReported` became one flag, `finished`.
2. **A second `finish()` cannot overwrite an error.** The projection's `onStop` used to run `finish(null, "Screen sharing stopped…")` after a failure, which set the status back to IDLE and replaced the real error. Only the first `finish()` now reports.
3. **The take that is recording is hidden from the library.** `CaptureState.recordingTake` carries the master file and `refreshTakes()` drops it. A GRAB during a session used to list the half-written take, and deleting it lost the recording without a message.
4. **A new REC gets a unique name.** `take_<second>.wav` goes through `WavExport.uniqueName`, so stop then REC inside one second cannot truncate the previous take.
5. **Playback ends when the sound ends.** `Player` waited for `progress()` to reach the end after `stop()`, but `AudioTrack` resets its playback head to zero in `stop()`, so the wait always ran the full 2 s. It now waits for the queued audio (`bufferSizeInFrames`, at most 500 ms) and then stops.
6. **No stale hints on idle.** `overruns` and `silentMs` reset when a session ends, so "disk fell behind" and the silence hint no longer stay on the idle screen.

### What Matt should check for this build
1. Record, tap GRAB while recording: the list shows the grab but not the take still being written. Stop: the take appears once, with its full length.
2. Stop a long recording and keep tapping: the screen stays responsive and REC comes back when the take is closed.
3. Stop, then tap REC again straight away, then again a second later: every take is in the list and none is cut short.
4. Play a take from the list, then LOOP in the editor: sound, the ▶/■ button and the playhead all end together, and the last fraction of a second is not cut.
5. Start a recording and stop screen sharing from the status-bar chip: the take is saved and playable.
6. If a capture error shows (for example no audio arrived), it stays on screen; it must not change to "Screen sharing stopped. The take was saved."

Checked here with `./gradlew testDebugUnitTest assembleDebug` (JDK 17 and SDK 35 installed locally): 99 tests, 0 failures, debug APK built. Not verified on a device: the stop thread, the hidden take and the end of playback need the checks above.

## Next
- Claude: M6 full diff review, audio-thread audit, fixes, signed release build, updated checklist.
- Process note: this session had no GitHub credentials, so the four milestone branches were merged into `main` with merge commits instead of PR pages. Branch names: `m2-recorder`, `m3-editor`, `m4-export`, `m5-polish`.

## Blockers / ESCALATE
Nothing escalated. Open questions for Matt, not blockers:
- Which synth apps record silent? Try each app's audio settings (turn off low-latency / exclusive / AAudio, or pick OpenSL / compatibility mode) and a YouTube video as a control.
- MIRROR is not needed on the Fold 8 (tone records with it off). It is off by default and lives in SETTINGS.
- TONE lives in SETTINGS now.
