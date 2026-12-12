# Project State (version 0.9.1)

0.9.1 recorder fix (no false launch, better tap names): written, NOT yet verified.

0.9.0 safety rules (AI settings box) in agent mode: written, NOT yet verified. Not yet applied to scripts.

0.8.0 touch-layer recorder: written, NOT yet verified. Limits: scrolls move after the finger lifts; system back gestures are not seen (use the panel).

0.7.0 recording failed on device. 0.7.1 fix written, NOT yet verified.

0.7.0 tap recording (Script tab): written, NOT yet verified. Typed text is never recorded. Adaptive replay is still pending.

Latest: agent WLAN goal reported working (0.6.1). 0.6.2 return-to-app after dialogs is written, NOT yet verified. Limit: the after-approval check compares the app, not the exact page.

## Completed and verified on device
- Phase 1 Foundation; Phase 2 Action engine + task runner; Phase 3 Task graph + live tree + pause/skip/retry
- Phase 4 AI planner (verified with 0.4.4): Test connection, Make a plan -> Run, vague request asks a question
- Permanent debug signing (0.4.5): updates install over older builds (reported OK)
- Script library (0.6.0/0.6.1): Save, My scripts, Load (reported OK)

## Written, NOT yet verified
- Phase 5a Agent mode (0.5.0): switch + consent, Start agent, live log, approve/question dialogs, overlay "ANSWER IN AURA", repeat blocking, 25-step limit. First test: Settings opened but Wi-Fi was not clicked (phone may say WLAN); free quota ran out before diagnosis.
- "Save as script" after a finished agent run (0.6.0)
- Chat-app backup (0.4.4) was not specifically confirmed

## Pending
- Phase 6b: recording the user's taps, adaptive replay
- Phase 5b: plan + agent hybrid, AI decision nodes
- Phase 7 memory (Room), Phase 8 studios, Phase 9 plugin SDK (voice, extra providers)

## Known limitations / bugs
- Agent mode uses one AI request per step; free quotas run out quickly. Saved scripts replay without AI.
- Planner (plan mode) cannot see the screen.
- Bringing AURA to the front from the background may be blocked by Android (overlay button is the fallback).
- Enter key needs Android 11+. Free-tier models can return 503/429.
- The vivo installer gives a generic "Check the APK" error for any install problem.

## Build status
0.6.1 built by CI and installed. 0.6.0 had a compile error (fixed in 0.6.1).

## File structure
See AURA-HANDOFF.md section 6.

## Next steps
1. Retest Agent mode when quota is back and diagnose the Wi-Fi/WLAN click; verify the dialogs, overlay button and Save as script.
2. Phase 6b recording + adaptive replay.
