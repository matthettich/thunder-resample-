# Handoff prompts

## 1. Start prompt (paste into Freebuff / Kilo Code, opened on the repo)

You're building Thunder Resample, a native Android app (Kotlin + Jetpack Compose) that records device playback audio and exports WAV samples. The full spec is in PLAN.md and your rules are in AGENTS.md. Read both completely before writing code.

Do milestones M0 then M1 from PLAN.md §6, each on its own branch with a PR into `main`. Follow PLAN.md §4 (platform rules) exactly. That's where this kind of app usually breaks.

Permissions: you may create branches, commit, push, open PRs and merge them yourself once CI checks pass, and edit CI/Gradle config, all without asking. Make your own call on anything the plan leaves open, and log it in docs/DECISIONS.md.

Keep docs/PROGRESS.md current. After M1 merges, stop and mark "M1 READY FOR DEVICE TEST" with the rolling APK link. If a capture problem survives two fix attempts, stop and write it under "ESCALATE" in docs/PROGRESS.md.

## 2. Continue prompt (after the M1 device test passes)

M1 passed device testing. Notes from testing: <paste Matt's notes>. Continue with M2 → M5 from PLAN.md, same rules as AGENTS.md: one branch/PR per milestone, merge on green CI, keep docs/PROGRESS.md current, and put the APK link plus a what-to-check list in each PR. Permissions are unchanged (branch, push, open and merge PRs when checks pass, without asking). Escalate under "ESCALATE" if stuck twice on the same issue.

## 3. Bring it back to Claude (review / finish)

Open a new Claude chat with the repo attached:

> Review matthettich/thunder-resample-. Read PLAN.md, AGENTS.md, docs/PROGRESS.md and docs/DECISIONS.md, then review all merged work against the plan, with the most attention on `capture/` and the audio thread (PLAN.md §4). Fix what's wrong directly. You may branch, push, open and merge PRs when checks pass. Then do M6: final fixes, a signed release build, and an updated test checklist. My device-test notes: <paste>.
