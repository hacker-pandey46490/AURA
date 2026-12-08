# Project State

## Completed phases
- Phase 1 - Foundation (verified on device)
- Phase 2 - Action engine and manual task runner (verified on device)
- Phase 3 - Task graph and live task tree (verified on device)
- Phase 4 - AI planner (verified on device with 0.4.4)

## Current phase
Phase 5a - Agent mode (observe -> decide -> act), built as 0.5.0. First on-device test: Settings opened but the Wi-Fi click failed (possibly the phone says WLAN); daily free quota ran out, so not verified. Source is now 0.6.0.
0.4.5 (permanent debug signing) built; in-place update still to be confirmed by installing 0.5.0 over it.

## Verified on device in 0.4.4
- 0.4.1: auto-retry (2s, 4s) for HTTP 503/429 in both providers
- 0.4.2: thinking timer + Cancel button
- 0.4.3: AI timeout 90s
- 0.4.4: estimated response time + progress bar; Chat app backup (ChatBackup.kt, ChatBackupDialog, PlannerPrompt.manualPrompt)
- PlannerSession (ask / plan / auto-fix loop) with unit tests using a fake provider
- `enter` action

## Phase 6a (0.6.0, unverified)
- Script library (ScriptStore) in the Script tab: Save, My scripts (Load / Delete)
- "Save as script" after a finished agent run
- Recording by watching the user's own taps is NOT built yet (planned 0.6.1)

## Phase 5a checklist (unverified)
- Agent switch + consent dialog in the Ask tab; Start agent; live log
- Approve / Question dialogs; overlay "ANSWER IN AURA" (bringing AURA forward from the background is untested)
- Risky-step approval, repeat blocking, 25-step limit

## Pending features
- Phase 5b: plan + agent hybrid, AI decision nodes inside scripts
- Recording/replay (6), memory (7), studios (8), plugin SDK incl. voice (9)

## Known limitations
- Planner cannot see the screen; plans are guesses verified at run time.
- Enter key needs Android 11+.
- Free-tier models can return 503 (busy) or 429 (quota used up); switch model or key.
- Each CI debug build uses a different signing key, so Android needs an uninstall first (this erases settings and the accessibility permission).

## Build status
0.4.5 built. 0.5.0 built and installed. 0.6.0 failed to compile (misplaced code); 0.6.1 fixes it, not built yet.

## Next development steps
1. Build 0.5.0, install over 0.4.5 (should keep settings), test Agent mode.
2. Phase 5b, then Phase 6 recording/replay.
