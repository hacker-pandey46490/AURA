# Changelog
## 0.4.1 (unreleased)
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
