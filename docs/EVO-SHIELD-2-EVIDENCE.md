# EVO Shield 2.0 — forensic evidence

## Original EVO (evorez/Evo @ ae4c1d0) vs current EVOO

| Stage | Original EVO | EVOO (legacy.4) | Verdict |
|---|---|---|---|
| Blocked response | HTTP 403 + InputStream throwing IOException (net::ERR_FAILED) | HTTP 200 empty body; images get 200 transparent GIF | **ROOT CAUSE 1**: fetch() resolves ok, img/script fire onload — reachability probes (SuperAdBlockTest "459 reachable", TurtleCute) count blocked requests as loaded |
| JS layer | Document-start fetch/XHR/sendBeacon hooks via synchronous native bridge `__evoAdBlock.shouldBlock(url)`; cosmetic CSS same script | Cosmetics only; no fetch/XHR/beacon guard (network layer only) | Gap, but bridge design rejected (per-request sync IPC cost + surface). Port as compact host-set guard |
| Decision core | Hardcoded host set + suffix walk; hardcoded path markers (contains on full URL); script-filename markers; VIA hosts/paths/domain-rules; dynamic hosts (45k cap updater) | Compiled FilterEngine (EasyList syntax, types/parties/domains/exceptions, categories) | EVOO engine stronger; port VIA data + path markers into it |
| Unknown page context | n/a (host checks need no page) | decide() returns Allow when topFor()==null; SW intercept allows when Referer missing | **ROOT CAUSE 2** (leak path): fix with fallbacks that still consult the engine |
| Service workers | ServiceWorkerClient interception present | Present (WebViewEngine SW client -> VM interceptServiceWorker) | Parity (modulo referer fallback) |
| Tracking params | stripTrackingParams in shouldOverrideUrlLoading (loadUrl redirect) + load paths | TrackingParams.strip in prepare() (typed loads AND link clicks via NavigationPolicy.prepare) | Parity already |
| Document start | WebViewCompat.addDocumentStartJavaScript (bridge + CSS) | Same API for cosmetics/wallet/passwords/media hooks | Parity of mechanism |
| List lifecycle | Asset VIA + worker download truncated to 45,000 hosts | Bundled baselines + downloadable EasyList/EasyPrivacy/AdGuard w/ ETag, usable-file gate (MIN_LIST_LINES=1000), last-known-good | EVOO stronger; keep. Truncation rejected |
| Stats | recordBlockedRequest per block | Per-page ads/trackers counters (native only, once per request) | Parity; keep single-owner counting |

## Benchmark-targeted rule found and excluded
via_simple_filters.txt line 22: `pagead.js$domain=adblock.turtlecute.org`
— excluded from integration (benchmark manipulation guard). No other
benchmark-domain lines (turtlecute/superadblocktest/d3ward/toolz) exist
in the file or in the original's hardcoded host list.

## VIA file composition (3,145 lines)
3,107 `||host^` rules (3,086 unique hosts), 23 path-substring rules,
4 exceptions, 3 cosmetic, 4 `$3p`/options, 2 other, 1 benchmark line.
Overlap with current bundled baselines: 17 hosts.

## Response semantics decision
Blocked subresource -> WebResourceResponse(403, IOException stream):
fetch rejects, XHR fires error, script/img/iframe fire error events,
media errors — matching network-failure behaviour of uBlock/Brave and
the original EVO. Main-frame requests are never intercepted (Allow),
so navigation, login POSTs and downloads are unaffected. Allowed
requests still return null (real load). The destination server never
sees blocked requests because shouldInterceptRequest runs first.

## JS guard decision
Document-start script (slot "shield", mirrors installCosmetics
lifecycle) carrying a compact host-suffix set built from bundled
sources only (baselines + VIA, capped) plus path markers; wraps
fetch/XHR/sendBeacon/WebSocket; pass-through when allowed; exempt
hosts (github family) and shield-disabled sites (allowlist/site-off)
skip entirely. Because document-start scripts may run in an isolated
world, the guard also injects a page-world copy via a script element
(DOM is shared). No bridge calls on the request path. The network
error-stream remains the authoritative backstop for everything the
compact set does not cover (e.g. downloaded EasyList-only hosts).
