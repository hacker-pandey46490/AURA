# Project State

## Completed phases
- Phase 1 - Foundation (verified on device)
- Phase 2 - Action engine and manual task runner (verified on device)
- Phase 3 - Task graph and live task tree (verified on device)

## Current phase
Phase 4 - AI planner. Source is at 0.4.4. "Test connection" with Gemini worked on 0.4.1.
The full flow Make a plan -> review -> Run with a real model is NOT yet verified.

## Implemented, NOT yet verified on device
- 0.4.1: auto-retry (2s, 4s) for HTTP 503/429 in both providers
- 0.4.2: thinking timer + Cancel button
- 0.4.3: AI timeout 90s
- 0.4.4: estimated response time + progress bar; Chat app backup (ChatBackup.kt, ChatBackupDialog, PlannerPrompt.manualPrompt)
- PlannerSession (ask / plan / auto-fix loop) with unit tests using a fake provider
- `enter` action

## Pending features
- Permanent debug signing key (so updates install in place)
- Screen-aware planning and re-planning (Phase 5)
- Recording/replay (6), memory (7), studios (8), plugin SDK incl. voice (9)

## Known limitations
- Planner cannot see the screen; plans are guesses verified at run time.
- Enter key needs Android 11+.
- Free-tier models can return 503 (busy) or 429 (quota used up); switch model or key.
- Each CI debug build uses a different signing key, so Android needs an uninstall first (this erases settings and the accessibility permission).

## Build status
0.4.4 source present; CI result for 0.4.4 not yet confirmed.

## Next development steps
1. Build 0.4.4, install, test Make a plan -> Run with a free Gemini Flash model (or the chat app backup).
2. Permanent debug keystore via GitHub secret.
3. Phase 5: observe-decide loop (opt-in, passwords never sent).
