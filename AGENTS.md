# Instructions for coding agents

Read `PLAN.md` first. It is the spec. Section 4 ("Platform rules") is mandatory.

## Permissions (you do not need to ask)
- Create branches, commit, push.
- Open PRs into `main` and **merge them yourself when CI checks pass**.
- Edit CI workflows, Gradle config, and the committed debug keystore setup.
- Make reasonable decisions on anything the plan leaves open. Log each one in `docs/DECISIONS.md` (one line: what you chose and why).

## Not allowed
- Changing the platform rules in PLAN.md §4 or the milestone order.
- Adding native (C/C++) code, ads, analytics, network calls or new permissions beyond PLAN.md.
- Starting M2 before the M1 checkpoint is signed off (see below).

## Workflow
- One branch per milestone: `m0-scaffold`, `m1-capture`, …. Smaller PRs inside a milestone are fine.
- Keep `docs/PROGRESS.md` updated: milestone, what's done, what's next, any blockers. Update it before you stop for any reason, so the next session can pick up.
- Every DSP or file-format function gets a JVM unit test. CI runs `./gradlew testDebugUnitTest assembleDebug`.
- After each merge to `main`, confirm the rolling `test-build` release has the new APK, and put its link at the top of `docs/PROGRESS.md`.
- You can't test on the phone. Write what Matt should check for each PR in the PR description (short list, most important first).

## M1 checkpoint
After M1 merges, **stop**. In `docs/PROGRESS.md`, write "M1 READY FOR DEVICE TEST" with the APK link. Do not continue until told.

## When stuck
If the same problem survives two fix attempts, especially anything in `capture/` (MediaProjection, the foreground service, AudioRecord, the read loop), stop. Write the symptoms, logs and what you tried in `docs/PROGRESS.md` under "ESCALATE", and leave it for the lead (Claude).

## Style
Kotlin official style, no wildcard imports. Keep `audio/` free of Android imports where possible. Comments explain *why*, not what.
