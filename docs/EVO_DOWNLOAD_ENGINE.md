# EVO Download Engine — design & status

Last updated alongside FIX-07. Everything below describes the implemented
engine; device benchmark numbers are intentionally absent (they must be
measured on hardware — see "Benchmarks").

## Architecture

- `core/downloads/HttpDownloader.kt` — transport. Manual redirects
  (cookies only to their origin, no HTTPS→HTTP downgrade), 206/Content-Range
  validation, resumable single stream, ranged segments.
- `core/downloads/SegmentPlanner.kt` — pure planning: chosen connection
  count → non-overlapping byte ranges covering `[0, total)` exactly once.
- `app/.../downloads/DownloadController.kt` — lifecycle: queue, records,
  foreground service (`DownloadService`, dataSync type), speed metering,
  pause/resume/cancel/restart, part-file merge.
- `DownloadTargets.kt` — MediaStore (API 29+) / SAF tree / legacy file
  destinations; `DownloadRecord` persisted via `DownloadRepository`
  (private-tab records stay memory-only).

## Segmentation (FIX-07)

- Master switch: Settings → Downloads → "2X download speed"
  (`fastDownloads`). Off = always one stream.
- Connections setting (`downloadConnections`): Auto(0) / 1 / 4 / 8 / 16 / 32
  (ceiling 32). Auto = `SegmentPlanner.autoConnections`: 4 on Wi-Fi/Ethernet,
  2 on metered data.
- Probe first: `probeRanges` sends `Range: bytes=0-0` and requires **206**
  plus a parseable `Content-Range` total. Anything else (200, errors,
  timeouts) → single-stream path. A server that ignores Range therefore
  downloads whole-file in one stream and can never corrupt output.
- Planner collapses files < 4 MiB, or a 1-connection choice, to one range →
  stream path. Segment size ≥ ~1 MiB.
- Each segment writes only inside its own part file and only after the
  response's `Content-Range` start matches the expected resume position
  (existing 206 validation in `downloadRange`). Parts merge into the final
  file only after **every** segment completes — partial/corrupt servers
  never reach the destination.
- Resume: segment part lengths are kept in-session (`chunkParts`); pause
  keeps parts, cancel/remove deletes them. Validator (strong ETag or
  Last-Modified) mismatch on re-probe → parts + destination discarded,
  fresh start. Stream resume uses the same validator + `If-Range`, and a
  416 whose range-total equals what we hold completes cleanly.
- Known limitation: part locations are in-memory. After process death a
  chunked resume re-creates parts and re-fetches their bytes (correct
  output, extra traffic). Persisting part URIs needs a record-schema
  migration; deferred, documented here rather than hidden.

## Retry (FIX-07)

`downloadRangeWithRetry`: per-segment retries (max 3 attempts) for
reconnectable failures — I/O errors, early EOF, HTTP 408/429/5xx — with
exponential backoff + jitter (`retryDelayMillis`: 500ms·2^n capped at 8s,
+0–250ms jitter), bounded by a 10-minute per-segment deadline. 4xx (other)
and wrong-position answers fail immediately. Pause/cancel always wins.

## Queue & constraints (FIX-07)

- `maxSimultaneousDownloads` (1/2/3/5/Unlimited, default 3) gates starts;
  excess records persist as QUEUED and are promoted when a slot frees or on
  a 20s ticker. Manual resume moves a record to the front of the queue.
- Pause-all exists (`pauseAll`); queued records stay queued.
- Wi-Fi only (`wifiOnlyDownloads`) and battery floor
  (`downloadMinBatteryPercent` 0/15/25/50) are checked before every start
  and re-checked on promotion; constrained downloads wait as QUEUED with
  their partial data intact.
- Storage: when the size is known, `StatFs` free space is checked before
  starting ("Not enough storage space"); destination-creation failures
  surface their real message as FAILED.
- Speed limit (`downloadSpeedLimitKBps` 0/256/512/1024/2048): a throttling
  stream wrapper on both stream and segment sinks (per-transfer cap).

## Honest UI

Downloads list and island show measured bytes, total (indeterminate when
unknown — size never invented), live speed from `SpeedMeter`, ETA derived
from that measured speed, and the live connection count when > 1. Queue
state shows "Waiting". No speed multiplier is claimed anywhere; "2X" is the
historical setting name for segmented mode only.

## Benchmarks

Not measured in the sandbox (no device/emulator network). The CI unit
tests prove protocol correctness (padding-free range coverage, retry,
Range-ignore fallback, resume) but say nothing about throughput. Real
1/4/8/16/32-connection measurements on the owner's device/network are
listed in `EVO_PENDING.md`; update this file with those numbers when
measured — never estimate them here.
