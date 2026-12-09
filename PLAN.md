# Thunder Resample — Android loopback sampler

**Thunder Resample**. A native Android app that records whatever other apps on the phone are playing (synth apps, mostly), lets you trim/chop it fast, and exports clean WAVs for Thunder Plus's sampler.

- Repo: `matthettich/thunder-resample-` 
- Package: `xyz.matthettich.resample`
- Target device: Galaxy Z Fold 8 (folded + unfolded layouts), should run on any Android 10+ phone
- Owner: Matt. Lead/reviewer: Claude (built M0–M1). Builder for M2–M5: Kilo Code, working from this file and `AGENTS.md`.

---

## 1. Why native (not a web app)

Browsers on Android can't capture system audio: Chrome Android has no `getDisplayMedia`. The only route is Android's **AudioPlaybackCapture** API (Android 10 / API 29+), which needs a MediaProjection consent and a foreground service. So this is a small Kotlin app.

## 2. What it does (v1 scope)

**Capture**
- One-tap **Record / Stop** of all device playback (media, game and unknown audio usages).
- **Retro buffer ("GRAB")**: always listening while armed, keeping the last N seconds (default 60 s, max 120 s). Tap GRAB to save what you just played, like Ableton's Capture. This is the headline feature for jamming on synth apps.
- **Threshold trigger**: arm, then recording starts when the signal crosses a threshold (default −50 dBFS) and stops after X ms of silence (default 1500 ms). Each hit becomes its own take. Good for one-shots.
- Live peak meter with clip indicator, plus elapsed time.
- Persistent notification with **Stop** and **GRAB** buttons so you can stay in the synth app. Quick Settings tile is a nice-to-have.
- Optional **source filter** (one app only) if the device allows it. See risk R3.

**Edit (per take)**
- Waveform with pinch-zoom. Trim start/end handles with zero-crossing snap (toggle).
- Fade in / fade out (ms). Normalize (target −0.3 dBFS, setting). DC offset removal. Reverse.
- Play selection / loop preview.
- **Auto-chop**: split by silence (threshold plus minimum gap) or by transients, preview the chops, then keep or delete each.
- Rename. Optional root-note detection (YIN pitch) that adds the note to the name, e.g. `bass_C2_01.wav`.

**Export**
- WAV at the capture sample rate (normally 48 kHz). Bit depth 24-bit by default, with 16-bit and 32-bit float options.
- Stereo, or sum to mono (per export, default remembered).
- Saves to a **user-chosen folder** via the Storage Access Framework (remembered), e.g. the folder Thunder Plus loads samples from. Also supports Share to another app.
- Batch export of all chops from a take.
- Naming pattern setting: `{name}_{note}_{n}` and `{date}` tokens.

**Library**
- List of takes (newest first) with duration, a mini waveform, play, and delete. Takes are stored in app-private storage until exported.

**Look**
- Match Thunder Plus's **IDM skin**: pull colours and fonts from the `thunder-plus` repo's skin definitions. Two-pane layout when unfolded (library left, editor right). Single pane when folded.

### Out of scope for v1 (roadmap)
1. **Auto-sampler**: send MIDI notes over Android MIDI to a synth app, capture each note, auto-chop, and export a multisample set for Thunder Plus. This is a big win for building sampler instruments.
2. Resampling or conversion to 44.1 kHz.
3. A "Resample device audio" source inside Thunder Plus's native Android app, reusing this capture code.
4. Mic input or mixing mic with device audio.

## 3. Architecture

```
app/
  ui/            Jetpack Compose screens: Recorder, Library, Editor, Settings
  capture/       CaptureService (foreground, type mediaProjection)
                 CaptureEngine (AudioRecord read loop, ring buffer, trigger)
  audio/         WavWriter, WavReader, RingBuffer, Dsp (fade, normalize, DC, reverse,
                 zero-crossing, silence/transient chop, YIN pitch), Player (AudioTrack)
  data/          Take repository (Room or JSON index), Settings (DataStore)
  export/        SAF folder picker + exporter, share intent
```

- Kotlin, Jetpack Compose (Material 3, themed to the IDM skin), Gradle Kotlin DSL, version catalog.
- `minSdk 29`, `targetSdk`/`compileSdk` = latest stable.
- No native code in v1. Kotlin with `FloatArray` is fine for this workload. Keep `audio/` free of Android imports where possible so it can be unit-tested on the JVM and ported later.
- State: a single `CaptureState` StateFlow exposed by the service through a bound connection, observed by the UI.

## 4. Platform rules the builder MUST follow (the hard part)

These are where cheap implementations usually break. Follow them exactly.

1. **Permissions** in the manifest: `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `POST_NOTIFICATIONS`. Request `RECORD_AUDIO` and `POST_NOTIFICATIONS` at runtime before asking for projection consent. Playback capture needs RECORD_AUDIO even though no mic is used.
2. **Service** declared with `android:foregroundServiceType="mediaProjection"`.
3. **Order on Android 14+**:
   1. Launch `MediaProjectionManager.createScreenCaptureIntent(...)` from the Activity. On API 34+, pass `MediaProjectionConfig.createConfigForDefaultDisplay()` (whole screen), unless the user picked the single-app source filter (R3).
   2. On RESULT_OK, start `CaptureService` and pass it the resultCode and data Intent.
   3. Inside the service, call `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)` **before** `getMediaProjection(...)`.
   4. The consent Intent is **single-use**. Never cache it or reuse it. Each new session asks again.
4. Register a `MediaProjection.Callback`. `onStop` (the user tapped the status-bar chip, or the projection was revoked) must close the WAV cleanly and stop the service.
5. **AudioRecord**:
   - `AudioPlaybackCaptureConfiguration.Builder(projection)` with `addMatchingUsage(USAGE_MEDIA)`, `USAGE_GAME` and `USAGE_UNKNOWN`.
   - Format: 48000 Hz, `CHANNEL_IN_STEREO`, `ENCODING_PCM_FLOAT`. If `AudioRecord` fails to initialise, fall back to `ENCODING_PCM_16BIT` and convert to float internally.
   - Buffer: at least 4× `getMinBufferSize`.
6. **Read loop**: a dedicated thread with `Process.THREAD_PRIORITY_URGENT_AUDIO`, using `read(..., READ_BLOCKING)`. **No allocation, locking, disk I/O or logging inside the loop.** The loop writes into the ring buffer. A separate writer thread drains it to disk.
7. **WAV writing**: write the header with placeholder sizes, then patch the RIFF and data sizes on stop **and every ~2 s while recording**, so a crash leaves a playable file.
8. Debug signing: commit a dedicated `debug.keystore` to the repo (debug-only, not secret) and point the debug signingConfig at it. That way CI builds install over each other without uninstalling.

## 5. Risks and unknowns (verify on the Fold early, in M1)

- **R1. Apps that opt out.** Apps with `allowAudioPlaybackCapture=false`, or whose audio usage is voice or communication, are silent to us. If ~3 s of digital silence arrives while the user expects sound, show a hint: "This app may block capture."
- **R2. Low-latency exclusive (MMAP) streams.** Some pro synth apps use AAudio/Oboe exclusive mode, which can bypass the system mixer and therefore capture. Test with several synth apps. Workaround: the synth app's "compatibility / non-exclusive / higher latency" audio setting, if it has one.
- **R3. Single-app sharing (Android 14+).** If the user picks "one app" in the consent dialog, capture may be limited to that app. That might be a feature (a source filter) or a bug. Test both choices and decide.
- **R4. Samsung specifics.** Check that One UI's "Separate app sound" and Dolby Atmos don't affect capture.

## 6. Milestones

Each milestone gets its own branch and PR into `main`. CI must pass. Every PR attaches a debug APK, and `main` updates the rolling test build.

| # | Milestone | Who | Exit criteria |
|---|---|---|---|
| M0 | Scaffold + CI | **Claude** ✅ | Empty Compose app builds. Actions: build + unit tests on PR (APK artifact). On push to `main`, upload `thunder-resample-debug.apk` to a rolling release tagged `test-build`. Committed debug keystore. |
| M1 | **Capture proof** | **Claude** ✅ → **CHECKPOINT** | Record/Stop writes a playable 48 k stereo WAV of a synth app's audio. Meter moves. Stopping via the status-bar chip closes the file cleanly. Unit tests for WavWriter and RingBuffer. **Stop here.** Matt tests the APK, and Claude reviews before M2. |
| M2 | Recorder UX | agent | Retro buffer GRAB, threshold trigger with auto-stop, notification actions, takes list, silence hint (R1). |
| M3 | Editor + chop | agent | Waveform/zoom, trim + zero-crossing, fades, normalize, DC, reverse, loop preview, auto-chop (silence + transient), optional pitch naming. JVM unit tests for every DSP function. |
| M4 | Export | agent | SAF folder (remembered), 16/24/32f, mono sum, naming pattern, batch export, share. Round-trip test: export, read back, compare samples. |
| M5 | Polish + Fold | agent, Claude reviews | IDM skin, two-pane unfolded layout, settings screen, edge cases (rotation, app killed mid-record, storage full). |
| M6 | Review + finish | **Claude** | Full diff review, audio-thread audit, fixes, final test checklist, signed release build. |

## 7. Matt's test checklist (per APK)

Most important first.
1. Record 20 s from a synth app. Does the file play back right (pitch, no crackles, both channels)?
2. Try 3–4 different synth apps (note any that come out silent, which is R1/R2).
3. Stop from the status-bar chip, and stop by swiping the app away. Is the file still OK?
4. Play a riff, then tap GRAB. Does it hold the last 60 s?
5. Threshold mode: play 5 separate notes. Do you get 5 takes?
6. Trim + fade + export to the Thunder Plus sample folder, then load it in Thunder Plus.
7. Fold/unfold mid-record.
