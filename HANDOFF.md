# Handoff prompts

## 1. Start prompt for Kilo Code (after Matt's M1 device test)

You're continuing Thunder Resample, a native Android app (Kotlin + Jetpack Compose) that records device playback audio and exports WAV samples for Thunder Plus. Claude has already built M0 (scaffold + CI) and M1 (the capture core). Read PLAN.md, AGENTS.md, docs/PROGRESS.md and docs/DECISIONS.md completely before writing code.

M1 device-test notes from Matt: <paste notes>

Continue with M2 → M5 from PLAN.md §6. Use one branch and one PR into `main` per milestone, and keep the existing IDM pink & green look (ui/Theme.kt, ui/Widgets.kt). Don't restructure `capture/`. Add to it only what M2 needs (retro buffer, threshold trigger, the notification GRAB action), and follow PLAN.md §4 exactly.

Permissions: you may create branches, commit, push, open PRs and merge them yourself once CI checks pass, and edit CI/Gradle config, all without asking. Make your own call on anything the plan leaves open and log it in docs/DECISIONS.md.

Keep docs/PROGRESS.md current, with the rolling APK link at the top. Put a short what-to-check list in each PR. If a problem survives two fix attempts (especially in `capture/` or anything on the audio thread), stop and write it under "ESCALATE" in docs/PROGRESS.md.

## 3. Bring it back to Claude (review / finish)

Open a new Claude chat with the repo attached:

> Review matthettich/thunder-resample-. Read PLAN.md, AGENTS.md, docs/PROGRESS.md and docs/DECISIONS.md, then review all merged work against the plan, with the most attention on `capture/` and the audio thread (PLAN.md §4). Fix what's wrong directly. You may branch, push, open and merge PRs when checks pass. Then do M6: final fixes, a signed release build, and an updated test checklist. My device-test notes: <paste>.
