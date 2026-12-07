# Project State

## Completed phases
- Phase 1 - Foundation (verified on device)
- Phase 2 - Action engine and manual task runner (verified on device)
- Phase 3 - Task graph and live task tree (verified on device)
- Phase 4 - AI planner (verified on device with 0.4.4)

## Current phase
Between Phase 4 (done) and Phase 5. 0.4.5 adds permanent debug signing (written, not yet verified).

## Verified on device in 0.4.4
- 0.4.1: auto-retry (2s, 4s) for HTTP 503/429 in both providers
- 0.4.2: thinking timer + Cancel button
- 0.4.3: AI timeout 90s
- 0.4.4: estimated response time + progress bar; Chat app backup (ChatBackup.kt, ChatBackupDialog, PlannerPrompt.manualPrompt)
- PlannerSession (ask / plan / auto-fix loop) with unit tests using a fake provider
- `enter` action

## Pending features
- Screen-aware planning and re-planning (Phase 5)
- Recording/replay (6), memory (7), studios (8), plugin SDK incl. voice (9)

## Known limitations
- Planner cannot see the screen; plans are guesses verified at run time.
- Enter key needs Android 11+.
- Free-tier models can return 503 (busy) or 429 (quota used up); switch model or key.
- Each CI debug build uses a different signing key, so Android needs an uninstall first (this erases settings and the accessibility permission).

## Build status
0.4.4 built and installed. 0.4.5 not built yet.

## Next development steps
1. Create the debug keystore secret, build 0.4.5, install once (uninstall old), then confirm updates install in place.
2. Phase 5: observe-decide loop (opt-in, passwords never sent).
