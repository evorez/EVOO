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
| 2 | Unified decision model with reasons; error-stream responses; top-context fallback | DONE (CI 53157020921) |
| 3 | Compact lists: curated VIA baseline (benchmark rules excluded), deduped; existing download pipeline kept | DONE |
| 4 | Real interception: verify client/SW/main-frame; response semantics per type | DONE (measured per type; see EVIDENCE) |
| 5 | JS document-start guard (fetch/XHR/beacon/WebSocket) + narrow fetch bridge on static-set miss (measured necessity: network 403 resolves fetch) | DONE |
| 6 | YouTube filtering preserved (8db28d1) | PRESERVED (compactBaselineKeepsVideoAndContentRequests green) |
| 7 | Controlled fixture gate (server-hit assertions, shield on/off, JS-visible outcomes) | DONE (shieldcheck + fetchdiag + workerdiag) |
| 8 | External benchmarks in CI emulator test (assume-skip when unreachable; API 29+ leg enforces 80% floor) | DONE (TurtleCute ≥80% pass; Super ≥300-probe tally ≥80% pass on API 36) |
| 9 | Perf: no linear scans added to hot path; JS set capped; compile stays background | DONE (bridge only on fetch static-miss; token-indexed engine unchanged) |
| 10 | Preserve features/UI ("Blocked on this page" stays) | PRESERVED (full suite green both APIs) |
| 11 | CI regression gate (unit + instrumented fixtures) | DONE (CI 53157020921 all jobs green) |
| 12 | Release legacy.5 vc32 signed APK via tag workflow | DONE (tag v0.6.0-legacy.5, release run 53176248461; SHA-256 in EVIDENCE/report) |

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
