# EVO2-10 — Evo Shield audit

Evo Shield is EVO's content blocker, on by default. Batch 1 (FIX-08) had
removed ad blocking entirely and shipped tracker protection only; Batch 2
restores ads under one honest umbrella — ads, trackers, pop-ups and
cosmetic filtering — with a single master switch.

## What is bundled (works offline, first launch)

`FilterListCatalog.bundledSources()` compiles two EVO-authored baseline
lists from `core/blocker/src/main/resources/evo/`:

- `baseline-trackers.txt` — the best-known tracking endpoints.
- `baseline-ads.txt` — 33 advertising networks (`||doubleclick.net^`,
  `||googlesyndication.com^`, `||amazon-adsystem.com^`, …), so the most
  common ad calls are blocked before any list downloads.

Both are a floor, not coverage. The baseline is EVO-authored data (domain
rules in adblock syntax); it is never applied to a page's own address.

## Catalog (downloaded lists)

Default enabled: `evo-baseline`, `easylist`, `easyprivacy`.
Also offered, off by default: `indianlist`.

- EasyList — `https://easylist.to/easylist/easylist.txt`
- EasyPrivacy — `https://easylist.to/easylist/easyprivacy.txt`
- IndianList — `https://adblock.turtlecute.org/indianlist.txt`
  (with the upstream mirror fallback in the downloader)

Downloader rules (unchanged from Batch 1, re-verified): HTTPS only,
manual redirect handling, ETag/304 caching, size caps, atomic store,
mirror fallback on failure. A failed update keeps the last good copy and
surfaces a Retry row in Settings instead of failing silently.

## Settings honesty (Evo Shield page)

- The count shown is **active compiled rules** (`engine.activeRuleCount`,
  unique network rules in the compiled engine) — never downloaded lines.
- Per-list rows show that list's active network + cosmetic rules from
  `statsBySource`; the baseline row sums its `-ads` and `-trackers`
  sources. A list in error state shows Retry, not a stale number.
- Protection level (Standard/Balanced/Strict) and the Custom toggles
  (Block ads/trackers/pop-ups, cosmetic filtering) seed from the live
  `ProtectionPolicy.toggles(...)` when switching to Custom — no dead rows.
  There is deliberately **no** "block cookie banners" toggle: no such
  backing field exists, and a fake row would be worse than none.
- "Allowed sites" manages both the global allowlist and per-site
  `blockingEnabled = false` overrides in one place.
- The master switch `shieldEnabled` gates `ProtectionPolicy.resolve`
  before any per-site or allowlist logic: off means nothing is blocked.

## Engine facts carried from Batch 1

- Matching is adblock-rust (Brave, MPL-2.0) under the existing
  `FilterEngine`; cosmetic/scriptlet handling stays as shipped in Batch 1
  (AdGuard scriptlets GPL-3.0, uAssets GPL-3.0 — see Batch 1 licence
  record). Filter lists themselves are fetched at runtime under their
  upstreams' terms; EVO redistributes no list content beyond its own
  authored baselines.
- `RealListsTest` (CI, `EVO_FILTER_LISTS`) builds the real EasyList +
  EasyPrivacy and requires ≥7/8 ad/tracker probes blocked and 0 needed
  requests (payments, sign-in, fonts, embeds) blocked.

## Tests updated for the restore

- `PrivacyTest.adsAndTrackersAreBlocked` — both counters ≥ 1 on `/ads`
  (doubleclick + google-analytics fixtures, covered by the bundled
  baselines offline); asserts no user-rules source compiles.
- `PrivacyTest.shieldOffLetsAdsLoad` — master switch off → same ad passes;
  settings restored in `finally`.
- `BaselineListTest.baselineBlocksKnownAdsAndTrackers` — bundled sources
  block doubleclick (ADS) and analytics (TRACKERS), pass first-party.

Device check still pending: a real ad-block test page plus Privacy
Dashboard counts after a cold start (see `EVO-BATCH-2-PENDING.md`).
