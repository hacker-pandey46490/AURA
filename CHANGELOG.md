# Changelog
## 0.9.1
- Recorder: launch only when an app opens after a home screen tap, home screen swipes skipped, tap naming tries every element under the finger. Not yet tested

## 0.9.0
- Safety rules (allow/ask/deny per step kind, app and text) and a money-app check in agent mode. Not yet tested

## 0.8.0
- Recorder rebuilt with a touch layer: in-app taps, long presses, swipes; BACK and HOME on the panel. Not yet tested

## 0.7.1
- Recording: opening an app is recorded; better names for taps; no launch lines for system popups. Not yet tested

## 0.7.0
- Script tab: Record my taps -> script (no typed text, keyboard, password fields or PIN digits). Not yet tested on device

## 0.6.2
- Agent dialogs: after Allow/Send, return to the app the agent was using; an approved step is not run if another app is in front (not yet tested on device)

## docs (after 0.6.1)
- AURA-HANDOFF.md rewritten for a new chat to continue from the repo zip; PROJECT_STATE and ROADMAP updated; rule: update the handoff every phase

## 0.6.1
- Fix build error: Script tab save/library dialogs were inserted in the wrong function (0.6.0 did not compile)

## 0.6.0
- My scripts: save the Script tab text, load and delete saved scripts (stored encrypted on the phone)
- After a successful agent run, "Save as script" keeps the steps that worked so the task can be replayed without the AI (no quota)

## 0.5.0
- Phase 5a: Agent mode. The AI looks at the screen after every step, picks the next step, handles popups, asks you when unsure
- Opt-in with a consent dialog; password fields never read, text typed in input fields never sent; risky steps need approval
- Agent log in the Ask tab; overlay shows "ANSWER IN AURA" when the agent needs you
- AgentLoop, AgentReplyParser, ScreenView with unit tests (core)

## 0.4.5
- CI can sign debug builds with one permanent key (GitHub secret AURA_DEBUG_KEYSTORE_BASE64) so updates install in place
- Phase 4 verified on device (Make a plan, Run, vague-request question)

## 0.4.4
- Ask tab: estimated response time and progress bar (average stored in AiSettingsStore)
- Chat app backup: share request + planner prompt to ChatGPT / Claude / Gemini, paste the script back, check, review, run

## 0.4.3
- AI request timeout raised to 90s (0.4.2 used 40s and caused timeouts)

## 0.4.2
- Thinking timer and Cancel button in the Ask tab

## 0.4.1
- Auto-retry (2 retries, waiting 2s then 4s) for HTTP 503 and 429 in both model providers
- Clearer messages for exhausted quota (429) and overloaded server (503)

## 0.4.0
- AI planner: natural-language request -> task script -> reviewed and run (PlannerSession, ModelProvider)
- Providers: Anthropic and OpenAI-compatible (cloud or local server)
- Ask tab with clarification questions, AI settings (API key stored encrypted), connection test
- New `enter` action (Android 11+)
- Tabs reorganised: Ask (simple), Script (advanced), Demo
- Internet permission; HTTPS-only network policy (localhost excepted)

## 0.3.0
- Task graph, GraphRunner, live task tree, pause/resume/skip/retry, floating control panel

## 0.2.0
- Action engine, task runner, script parser, sensitivity guard

## 0.1.0
- Skeleton, accessibility service, UI tree capture, STOP overlay, GitHub Actions
