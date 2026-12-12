# AURA HANDOFF - read this fully before replying

Last updated: version 0.9.1 (versionCode 18). Every phase delivery MUST update this file (see section 11).

## How to use this file
Start a NEW chat and attach the current source zip of this repo (it contains this file at the top level, so nothing else is required). The original "PROJECT AURA" specification is optional: its rules are summarised in section 2. Then paste this first message:

> You are continuing the project AURA from the attached zip. Unzip it and read AURA-HANDOFF.md completely, then PROJECT_STATE.md, ROADMAP.md, ARCHITECTURE.md and the source. Do NOT redesign or regenerate the project; the code in the zip is the truth. Then reply in max 8 lines of easy English: current phase, what is verified, what is not, and the single next step. Wait for my "go". Follow the Working agreement and Delivery method in AURA-HANDOFF.md exactly.

To make a fresh source zip (run in Termux, then attach the file):
```
pkg install zip
cd ~
zip -r ~/storage/downloads/"Saved shares"/AURA-source.zip AURA -x "AURA/.git/*" "*/build/*" "AURA/.gradle/*"
```

---

## 1. Who I am and how to talk to me
- I work only on an Android phone (vivo, Android 16). No PC. Tools: Termux, git, GitHub CLI (`gh`, logged in), GitHub Actions for builds. No Python in Termux: use sed, printf, cat heredocs and shell only.
- Repo: hacker-pandey46490/AURA (private), local ~/AURA, branch main, remote origin. (A copy "AURA-clone" with remote "clone" may exist and is OLDER: ask which one I use before giving push commands.)
- No money for paid APIs. I use Google AI Studio's free Gemini tier through AURA's OpenAI-compatible provider. Free tiers hit 503 (busy) and 429 (daily quota used up).
- I want SIMPLE language, short numbered steps, exact copy-paste commands, a simple main UI (advanced things in other tabs). Voice and other extras come LAST as plugins (Phase 9).
- All my downloaded files go to `/storage/emulated/0/Download/Saved shares/`, which in Termux is `~/storage/downloads/"Saved shares"/` (note the space: always quote it).
- Never claim something works until I have tested it. Say "written, not yet tested" when it is not verified. I cannot compile in chat: I paste CI error lines and you fix them.
- Never ask me to paste secrets (API keys, keystores) in chat.

## 2. Working agreement
- Work in phases. Each phase: short design, list of files, complete working code with exact paths, Termux commands, test steps.
- Never silently remove functionality; never replace working code with placeholders. Keep modules decoupled: depend on interfaces in `core`, no hardcoded AI provider.
- Safety (from the spec): user-authorised accessibility only, visible STOP control, confirm before send/pay/delete, never log typed text or clipboard, never put keys in source, no untrusted plugin code.
- Privacy: screen text goes to a cloud model only in Agent mode, which is opt-in with a consent dialog; password fields are never read; text typed into input fields is not sent.

## 3. Delivery method (keep using it exactly)
Deliver a ZIP with ONLY new/changed files (paths relative to repo root, no top-level folder), named like AURA-<name><version>.zip. I put it in "Saved shares" and run:
```
cd ~/AURA
ZIP="$(ls -t ~/storage/downloads/"Saved shares"/AURA-<name>*.zip | head -1)"; echo "Using: $ZIP"; [ -n "$ZIP" ] && unzip -o "$ZIP"
grep -c "<a symbol that only exists in the new code>" <the file>
```
ALWAYS include that safety grep (once an unzip silently failed and CI built an old version). Only if it passes:
```
git add -A && git commit -m "<version>: <what>" && git push
sleep 10 && gh run watch
```
If CI fails I run this and paste the output (fix the errors and ship a small patch zip with a bumped version):
```
gh run view $(gh run list -L1 --json databaseId -q '.[0].databaseId') --log-failed | grep -iE "^e: |FAILED|wrong" | head -40
```
Install (ALWAYS bump versionCode/versionName and use a new file name):
```
RUN=$(gh run list -L1 --json databaseId -q '.[0].databaseId')
rm -rf ~/apk && mkdir ~/apk
gh run download $RUN -n aura-debug-apk -D ~/apk
cp ~/apk/app-debug.apk ~/storage/downloads/"Saved shares"/aura-X.Y.Z.apk
cp ~/storage/downloads/"Saved shares"/aura-X.Y.Z.apk ~/storage/downloads/aura-X.Y.Z.apk
```
Then I tap the APK in the Files app (Download) and choose Update. Do NOT use termux-open (it caused trouble). Fallback when the vivo installer only says "Installation failed / Check the APK": uninstall any old AURA (also check App clone / dual apps), or install with adb over wireless debugging (`pkg install android-tools`, `adb pair`, `adb connect`, `adb install -r file.apk`) to get the real error code.

Permanent debug signing (0.4.5): CI signs debug builds with one keystore stored as GitHub secret `AURA_DEBUG_KEYSTORE_BASE64` (store password `android`, alias `androiddebugkey`, key password `android`). So new builds install OVER the old one and keep API key, settings and the accessibility permission. A backup of the keystore is in `Saved shares/aura-debug.keystore.bak`. Never commit it. If the secret is lost, create a new keystore (`keytool -genkeypair ...`), set the secret again, and uninstall once.
First-run on a fresh install: App info -> menu -> "Allow restricted settings", then enable "AURA Agent" in Accessibility, then re-enter AI settings.

## 4. Current status (version 0.9.1)
| Phase | What | Status |
|---|---|---|
| 1 | Skeleton, CI, accessibility service, UI-tree dump, STOP overlay | verified on my phone |
| 2 | Action engine, verified task runner, script parser, sensitivity guard | verified |
| 3 | Task graph, GraphRunner, live task tree, pause/skip/retry, floating panel | verified |
| 4 | AI planner (Ask tab), Anthropic + OpenAI-compatible providers, AI settings, `enter`, 503/429 auto-retry, thinking timer + Cancel, time estimate, chat-app backup | verified with 0.4.4: Test connection, Make a plan -> Run, vague request asks a question ("all working"). The chat-app backup was not specifically confirmed. |
| 4.5 | Permanent debug signing key in CI | built; I installed later versions over older ones and reported it fine |
| 5a | Agent mode: observe -> decide -> act loop, consent dialog, approve/question dialogs, agent log | built as 0.5.0. NOT verified: first test opened Settings but could not click "Wi-Fi" (my phone may call it WLAN; the log was not inspected) and my free daily quota ran out |
| 6a | Script library (Save / My scripts / Load / Delete, encrypted) and "Save as script" after a finished agent run | 0.6.0 failed to compile (my code landed in the wrong function), fixed in 0.6.1. I installed 0.6.1 and reported "all right"; the library works per my report, "Save as script" after an agent run is NOT yet tested |

Update: on 0.6.1 I reported the agent test "Open Settings and open WLAN" worked. 0.6.2 (written, not yet tested) fixes: after Allow/Send, AURA stayed in front; now it returns to the previous app, and an approved step is not run if another app is in front.

0.7.0 recording failed my test (opening an app recorded nothing; a retry gave a wrong, short script). 0.7.1 still missed scrolls, navigation and in-app buttons. The user confirmed android-agent is their own project and allowed reuse. 0.8.0 recorder test: it worked but added a wrong "launch Google" and missed naming one tap; 0.9.1 fixes both (written, not tested). 0.9.0 adds SafetyRules (deny/ask/allow lines + money-app check) to the agent loop only, not yet to scripts; written, not tested. 0.8.0 records through a touch layer with BACK/HOME panel buttons: written, not yet tested. I suggested github.com/Fox-Islam/android-agent as a resource: not read yet, check its licence before reusing code. I asked to move on while AI quota is out; 0.6.2 dialog tests are still pending. I reported Save and Load work.

Not yet verified on device: the whole agent loop end to end, the agent's question/approve dialogs, the overlay button "ANSWER IN AURA" (Android may refuse to open AURA from the background; the overlay button is the backup), saving an agent run as a script, repeat blocking, the 25-step limit.

## 5. Tech facts (do not change without a reason)
- Modules: `:app` (Compose), `:automation` (Android library), `:core` (pure Kotlin/JVM, unit tests run in CI).
- AGP 8.10.1, Kotlin 2.1.0, Gradle 8.11.1 via gradle/actions/setup-gradle (NO wrapper), JDK 17, compileSdk/targetSdk 36, minSdk 29, Compose BOM 2024.12.01, coroutines 1.9.0, security-crypto 1.0.0.
- CI `.github/workflows/build.yml`: checkout, setup-java 17, preinstalled Android SDK with sdkmanager called by FULL PATH (do NOT use android-actions/setup-android), optional permanent debug key step, setup-gradle, `gradle :core:test assembleDebug`, artifact `aura-debug-apk`. `release.yml` = optional signed release (secrets AURA_KEYSTORE_BASE64, AURA_KEYSTORE_PASSWORD, AURA_KEY_ALIAS, AURA_KEY_PASSWORD). Node 20 / setup-java v4 warnings are harmless.
- AI via free Gemini: provider "OpenAI-compatible", Server URL `https://generativelanguage.googleapis.com/v1beta/openai` (must end in /openai), a Flash model name copied from AI Studio, my own key. AI request timeout 90s; 503/429 retried 2x (2s, 4s).

## 6. Code map
core/src/main/kotlin/com/aura/core/
- model/: UiNode, Action, Selector, UiNodeSearch, Task (Expectation, TaskStep, StepState...), ExpectationCheck, TaskRunner, TaskScriptParser (parseStepLine is internal and reused by the agent), SensitivityGuard, TreeFormatter, Recorder (automation/TapRecorder feeds it)
- api/Interfaces.kt: ScreenObserver, ActionExecutor
- graph/: GraphModel, RunControl, GraphRunner, GraphScriptParser
- brain/: ModelProvider, PlannerPrompt, Planner (PlannerSession), AgentModel.kt (AgentDecision, AgentReplyParser, ScreenView, AgentPrompt), AgentLoop.kt (AgentLoop, AgentHooks, AgentEvent, AgentOutcome, successfulSteps)
- tests: core/src/test/kotlin/... (PlannerTest, ManualPromptTest, AgentLoopTest, GraphRunnerTest, parsers, TaskRunnerTest, TreeFormatterTest)
automation/src/main/kotlin/com/aura/automation/: AuraAccessibilityService (returnToApp after dialogs; startDemo/startTask/startGraph/startAgent/stopAutomation, askInAura/openAura), AccessibilityActionExecutor, NodeMapper (passwords redacted), StopOverlay (modes RUNNING/PAUSED/DECISION/ASK; buttons incl. "ANSWER IN AURA"), AuraRuntime (StateFlows; AgentPrompt; agentLog; agentScript; requestAgentInput/answerAgent), AgentFactory (composition root), ModelProviders (AnthropicProvider, OpenAiCompatibleProvider).
app/src/main/kotlin/com/aura/app/: MainActivity, HomeScreen (tabs Ask / Script / Demo; Agent switch + consent; AgentPromptDialog; NameDialog; My scripts dialog; ChatBackupDialog; AiSettingsDialog; plan review; task tree), AiSettings (encrypted; also estimateMs, agentConsent), ChatBackup, ScriptStore (encrypted saved scripts).

## 7. Task script language
One node per line, `#` comment. `launch <app>`, `wait <ms>`, `click|tap <selector>`, `longclick`, `doubletap`, `type <selector> = text` / `type = text`, `enter`, `scroll forward|backward`, `swipe up|down|left|right`, `back`, `home`, `verify <check>`, `optional <step>`, `repeat N ... end`, `if <check> ... else ... end`, `group Name ... end`. Selectors `text:`, `desc:`, `id:` (bare word = text:). Checks after `=>`: `changed`, `text:`, `pkg:`.
Retry policy: a failed ACTION is re-executed (maxRetries 2); an action that succeeded but whose check is not true yet is only re-verified (a click never happens twice). A failed non-optional node stops or (switch "Ask me") waits for Retry/Skip/Stop. Plans from the AI never auto-run (review dialog; risky steps flagged).
Agent mode reply format (one line): `ACT: <step>` | `DONE: <summary>` | `ASK: <question>` | `FAIL: <reason>`. Each request is self-contained (goal + last 15 progress lines + current screen text, max ~3500 chars). Max 25 steps; same step on the same screen blocked on the 3rd time and the run fails on the 4th; risky steps need approval.

## 8. Lessons learned
- My Settings app: `desc:Search settings` works; ids like `vigour_search_edit` are ROM-specific (prefer text/desc). Labels may differ from stock Android (Wi-Fi may be "WLAN").
- A scrollable list already at its end rejects another scroll: use `optional scroll`.
- Agent mode costs one AI request per step, so the free daily quota disappears fast. Plan mode is 1 request per task; saved scripts replay with 0 requests.
- Editing code with search/replace scripts: always verify the anchor is unique and the block landed in the right function (0.6.0 broke because of this). Check brace balance and grep after editing.
- The vivo installer shows a generic error for any install problem; use the Files app, remove old/clone copies, or use adb for the real message.

## 9. Next steps (in this order)
0. Test 0.8.0 recording; get the wrong script if it repeats (no AI needed), then Phase 6b part 2: adaptive replay. Run the pending agent dialog tests when quota is back.
1. Install 0.6.2 and test the question and approve dialogs. Remaining from the earlier plan (WLAN goal now works): retest Agent mode with a simple goal ("Open Settings and open WLAN"), then a question goal ("Call someone") and a risky one. Ask me for the agent log lines if it fails and fix the agent prompt/selectors (the Wi-Fi click failure is the first thing to diagnose). Then confirm: overlay "ANSWER IN AURA", approve/question dialogs, "Save as script" after DONE, replay of that script from My scripts.
2. Phase 6b: recording by watching my own taps (accessibility event config + Recorder -> script text, skip password fields), adaptive replay (re-find elements by text/desc/id when the screen differs).
3. Phase 5b: plan + agent hybrid (AI decision nodes inside scripts).
4. Phase 7 multi-app workflows + Room memory; Phase 8 dashboard/studios (edit future instructions, workflow editor); Phase 9 plugin SDK (out-of-process, signed, permissioned) with voice commands and extra providers as plugins.
5. Keep the main UI simple (Ask tab); advanced tools stay in other tabs.
Free-AI alternatives if Gemini quota is a problem (check current limits first, never paste keys in chat): another Flash/Flash-Lite model name, or an OpenAI-compatible free tier such as Groq or OpenRouter.

## 10. Do not
- Do not paste or commit secrets. Do not start a new phase before I confirm the previous one works unless I explicitly say so. Do not give long explanations: give exact commands and what I should see.

## 11. Rule: keep the handoff current at EVERY phase
Every delivery zip must include updated: AURA-HANDOFF.md (header version line, section 4 status table, section 6 code map, section 9 next steps), PROJECT_STATE.md, CHANGELOG.md, ROADMAP.md (and README/ARCHITECTURE when relevant). Mark things "verified" only after I report a successful device test. Remind me to refresh AURA-source.zip (command above) when I may switch chats.
