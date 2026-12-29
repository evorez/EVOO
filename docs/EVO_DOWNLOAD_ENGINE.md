# EVO Download Engine — audit & design (FIX-07, FIX-02, FIX-11)

## A. Existing implementation audit
TBD — filled in P2: networking library, connection handling, buffering,
resume support, storage, background execution, retry, persistence,
bottlenecks. Repair-vs-replace decision recorded with justification.

## B. Segmented downloading design
- Connection setting: Auto / 1 / 4 / 8 / 16 / 32 (32 is a ceiling).
- Adaptive default: parallelism derived from size/throughput observation.
- Range capability probed; 206 + Content-Range strictly validated;
  non-overlapping concurrent writes via positioned file writes; adaptive
  chunk sizing; dynamic work redistribution; per-host concurrency cap;
  single-stream fallback whenever Range is unproven or rejected.
- Server throttling respected (429/503 + Retry-After backoff).
- A server that ignores Range (200 to a Range request) must never corrupt
  the file: segment mode aborts to single-stream restart for that download.

## C. Smart retry
Configurable count; exponential backoff with jitter; per-segment retry;
connectivity-aware pause/resume; process-recreation recovery from persisted
state; expired-link detection (410/Gone, validator mismatch); honest,
specific failure messages; no endless retry of permanent failures.

## D. Pause / resume integrity
Persisted per download: id, source URL, destination, total size (if known),
completed byte ranges, chunk state, ETag/Last-Modified validators, status,
retry state. Resume validates validators; changed remote ⇒ restart from
zero, never splice old+new bytes.

## E. Management
Queue with priority, pause-all/resume-all, max simultaneous downloads,
per-download connection override, unlimited/limited speed, battery-saving
mode, Wi-Fi-only, background downloading via the platform foreground
service, storage checks, duplicate-name handling, cancel/delete-partial,
manual retry, integrity verification, trusted mirrors only when content
identity is verifiable. Auth context preserved per-origin/profile only.

## F. UI
Actual speed, downloaded/total size, ETA, progress, active connections,
retry and queue state; lightweight live speed graph; unknown total stays
indeterminate; minimal premium design consistent with Evo themes.

## G. Benchmarks (must be measured, not claimed)
Single vs multi-connection; slow server; range-supporting and
range-rejecting servers; interrupted connection; changed remote resource;
insufficient storage; HTTP 429; HTTP 5xx; resume after process restart.
Method + numbers recorded here from CI test runs against local fake
servers. Real-device throughput figures are marked as owner-device pending.

## FIX-02 — Dynamic Island visibility rule
Island visible ⇔ (≥1 active download) && (Downloads screen not visible).
Leaving Downloads restores it if still active; finishing follows existing
completion behaviour; screen switches never touch the download job.

## FIX-11 — Source-logo frames
Row icon = file-type-shaped frame (APK package / video / image / document /
archive / audio / generic) with the source site's cached favicon (or trusted
app icon) inside, shown from the first frame of the download. No third-party
favicon services, no network fetch for the icon, no private-tab leakage.
