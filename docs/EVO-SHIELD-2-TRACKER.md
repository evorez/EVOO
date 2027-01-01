# EVO Shield 2.0 — Hybrid adblock engine tracker

Problem: legacy.4 scores ~5% on real-device benchmarks (TurtleCute
6/130, Super AdBlock Test 23/482, "459 reachable") while emulator/CI
tests pass. Owner's original EVO (github.com/evorez/Evo @ ae4c1d0)
reportedly blocks ~100%. Reference files read from that commit
(AdBlockEngine.kt, BrowserActivity.kt, AdBlockUpdateWorker.kt,
via_simple_filters.txt). Drive copies unavailable from sandbox;
GitHub originals used (same content).

Evidence rules carried over: rule counts != blocking; counters != reachability;
a simulated response is not a blocked request — the destination server
must never receive it.

| Phase | Item | Status |
|---|---|---|
| 0 | Skills/docs routing (adblock-engineering, webview-footguns), this tracker + evidence | DONE |
| 1 | Forensic comparison EVO vs EVOO (see EVIDENCE) | DONE |
| 2 | Unified decision model with reasons; error-stream responses; top-context fallback | IMPLEMENTING |
| 3 | Compact lists: curated VIA baseline (benchmark rules excluded), deduped; existing download pipeline kept | IMPLEMENTING |
| 4 | Real interception: verify client/SW/main-frame; response semantics per type | IMPLEMENTING |
| 5 | JS document-start guard (fetch/XHR/beacon/WebSocket), compact host set, no per-request bridge | IMPLEMENTING |
| 6 | YouTube filtering preserved (8db28d1) | PRESERVED |
| 7 | Controlled fixture gate (server-hit assertions, shield on/off, JS-visible outcomes) | IMPLEMENTING |
| 8 | External benchmarks in CI emulator test (assume-skip when unreachable) | IMPLEMENTING |
| 9 | Perf: no linear scans added to hot path; JS set capped; compile stays background | IMPLEMENTING |
| 10 | Preserve features/UI ("Blocked on this page" stays) | PRESERVED |
| 11 | CI regression gate (unit + instrumented fixtures) | IMPLEMENTING |
| 12 | Release legacy.5 vc32 signed APK via tag workflow | PENDING |

Root causes (details in EVIDENCE):
1. Blocked subresources returned HTTP 200 empty/GIF — fetch resolves,
   img/script fire load events: benchmarks count them reachable.
   Original EVO returns 403 + IOException stream (ERR_FAILED).
2. decide() allowed requests unchecked when page context was unknown
   (topFor null), and SW interception allowed referer-less requests.
3. No JS-layer early rejection for fetch/XHR/beacon/WebSocket.
4. Missing compact VIA host/path coverage (3.1k hosts).

Rejected from original: per-request synchronous JS bridge decisions
(perf + attack surface), 45k-host truncation updater (our pipeline
validates + keeps last-known-good), hardcoded benchmark rule.
