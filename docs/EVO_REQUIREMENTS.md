# EVO Requirements Register (EVO-01 … EVO-20)

Status legend: ⬜ not started · 🔵 investigating · 🟡 implemented, unverified ·
✅ verified · 🔧 in progress · 🔒 blocked

Each entry: criteria (owner wording condensed) → audit evidence → root cause →
fix plan → tests. Evidence dated 2026-12-28 audit unless noted.

---

## EVO-01 — Remove obsolete black/blue/white logo everywhere 🔧
Criteria: no old logo in new-tab preview, tab thumbnails/overview, homepage,
onboarding, splash, launcher/adaptive icons, settings, about, wallet icon
(EIP-6963), favicon fallbacks, internal pages, cached thumbnails. Central
branding resource; official red Evo wing; names Evo/Project Evo/Evo Wallet/
Evo Adblocker; onboarding title exactly "Welcome to Project Evo". Never delete
real browsing data.
Evidence: `ui/AppMark.kt` still draws black/blue Canvas mark. Usages:
`ui/browser/PagePanel.kt:324`, `ui/tabs/TabOverview.kt:424,473`. Welcome already
uses red wing + exact title (P1 `14841d0`). Launcher foregrounds are red wing;
splash uses foreground (`themes.xml`). `icon_background` is black (#FF000000) —
backdrop only, decide with owner spec "remove black logo": background colour is
not the logo; keep dark backdrop, verify visually in docs.
Fix: rewrite `AppMark` to render `R.drawable.evo_logo` (central resource).
Audit remaining `evo_logo`/`ic_launcher`/`AppMark` usages (done: AddressBar,
AddressBarPieces, MovableAddressBar, About, Welcome, WalletProviderScript all
use real artwork). SiteBadge favicon fallback: check it doesn't draw old mark.
Cached thumbnails: new-tab thumbs regenerate with new mark automatically; do
not wipe thumbnail store.
Tests: grep audit zero old-mark references; CI compile.

## EVO-02 — Wallet screen exclusively native Evo Wallet 🔧
Criteria: remove MetaMask/Trust/Coinbase/Rainbow/Phantom install promos,
"Open this page in MetaMask", external URL input, OpenSea/Uniswap/Aave
shortcuts. Single title "Evo Wallet". Keep create/import/unlock/accounts/send/
receive/tokens/NFTs/networks/activity/security/connected sites/dev mode/
recovery + native provider.
Evidence: `ui/settings/WalletSettings.kt` — `WALLETS` list (:105), promo rows
(:697), "Open this page in MetaMask" (:711), `openInMetaMask` (:167), dapp text
field + button (:720), `DAPP_SHORTCUTS` (:113/:723). Manifest `<queries>` lists
the five external wallet packages (only for promo detection).
Fix: delete promo block + helpers + manifest queries entries; rename settings
page title "Wallet"→"Evo Wallet" (pages list + search index). Keep everything
else untouched. Remove stale search entry "External wallets".
Tests: grep zero promo refs; CI compile + existing wallet tests.

## EVO-03 — Adblock engine overhaul 🔵 (see EVO_ADBLOCK_AUDIT.md)
Criteria: research brave/adblock-rust, uBlock/uAssets, AdGuard
filters/registry, EasyList; choose repair-Kotlin vs integrate maintained
engine on evidence. Unified Evo Adblocker UI: active parsed/enforced count,
auto-update, last successful update, protection level, site exceptions;
per-source detail secondary. Central versioned categorized rules, dedup,
exception precedence, cosmetic+network, no downloaded-code execution. Fix
updates: official HTTPS URLs, conditional requests, timeouts, exponential
backoff, offline, last-known-good cache, atomic updates, corruption/empty
protection, no raw IP/port/stack errors in UI. Verify interception coverage
(documents, subframes, images, scripts, styles, media, fetch/XHR, redirects,
popups, private/profile/split). Before/after: downloaded/parsed/unsupported/
duplicate/active-unique + blocked requests. No inflated stats.
Evidence: engine in `core/blocker` (FilterParser/FilterIndex/FilterEngine/
CosmeticIndex, 813 lines) + `app/.../blocking/BlockerManager.kt` (283 lines).
Defects found: raw `IOException.message` shown as list error (leaks IP:port —
matches screenshot); no empty/partial-update guard before rename; fixed 1.5 s
retry (no backoff); AdGuard lists have no fallbackUrl; UI shows per-list raw
counts incl. duplicates, error text inline; no single active-enforced total.
Decision (recorded in audit doc): repair/harden Kotlin engine. Rust engine
(adblock-rust) would need NDK/JNI build in CI — disproportionate risk vs a
tested Kotlin engine that already implements ABP semantics (host anchors,
exceptions incl. $important, cosmetic generichide/elehide, entity `.*`).
Tests: blocker unit tests (existing 17) + new tests for sanitized errors,
rejected empty updates (line-count guard), active-unique counting.

## EVO-04 — Move media settings out of Address Bar section 🔧
Criteria: Fullscreen/Immersive/PiP/video settings → Media settings. Bar
position/appearance stays Appearance. Update search index, routes, prefs
migration; no duplicates.
Evidence: "Fullscreen mode" ChoiceRow in ToolbarSection
(`AppearanceSettings.kt`, inside address-bar collapsible). PiP toggle already
in `MediaSettings` (`SystemSettings.kt:338`) with background-play + landscape.
Fix: move Fullscreen-mode row into MediaSettings; delete from ToolbarSection.
Search index: "Fullscreen mode" entry page appearance→media. No pref change
(same `fullscreenMode` key) → no migration needed.
Tests: SettingsSearchTest update; grep single definition.

## EVO-05 — Remove secondary captions from DNS UIs 🔧
Criteria: no secondary captions in any DNS UI; keep provider names, selected
values, validation errors, essential warnings; explanations → info dialogs.
Evidence: `DnsSettings` (`SystemSettings.kt:118`): status Note, CheckRow
subtitles ("System-managed", "Applied by EVO over…"), long proxy Note,
"Private DNS on this network" subtitle (contains real value), "Open Android
network settings" subtitle. AddResolver dialog labels/errors must stay.
Fix: rows become icon+title(+trailing value where it is a real value, e.g.
Private DNS server/encrypted state, test results). Status Note → info dialog
("How EVO DNS works"); keep one-line warning only for Failed/unsupported.
Proxy/HTTP3 explanation → same info dialog.
Tests: visual grep audit; DnsRoutingTest unaffected (logic untouched).

## EVO-06 — Rebuild PiP 🔧
Criteria: PiP shows only active video (no address bar/tab rail/menus/site
header), correct aspect, native play/pause actions, restore tab+position on
exit, no lifecycle auto-pause, no play() polling, honest fallback. Test
YouTube + HTML5 video (device — record as unverified here).
Evidence (root cause confirmed): `MainActivity.inPictureInPicture` state is
written (:271) but **never read by BrowserScreen** → whole browser UI rendered
in PiP window (owner screenshot 4). Plumbing exists: `enterPip`/`pipParams`/
`keepPictureInPictureParamsCurrent`/`playPauseAction` (MainActivity :187-260),
aspect clamping, sourceRectHint, autoEnter SDK≥31. Secondary suspects:
`BrowserViewModel.onStop` sends JS "pause" + `session.setActive(false)` →
`webView.onPause()` (not called while PiP alive since activity isn't stopped,
but fires the moment PiP closes — correct); `lock()` on PiP enter forces
unlock on expand when appLock on (by design — check gate use).
Fix: BrowserScreen: when `activity.inPictureInPicture`, render ONLY
`WebContent(fullscreen?.session ?: activeSession)` full-bleed. Keep params
current (already). Ensure exit restore = same WebView instance (reparent only,
no reload) ✓ by construction. Document device-test items as unverified.
Tests: compile; grep chrome suppressed in PiP branch. Physical PiP test: 🔒
pending owner device (record honestly).

## EVO-07 — Wallet subpage card cleanup 🔧
Criteria: remove verbose sub-captions (Tokens, Import token, NFTs, Balance,
Send, Receive, Activity, Networks, Accounts cards); fix overlapping rounded
inputs; consistent spacing/disabled states; keyboard-safe scrolling; no text
under sticky header; never report unavailable balance as zero.
Evidence: prior round removed many captions in WalletSettings main screen;
subpages (NetworkManagerSection etc.) still have Notes (e.g. Networks note
:737 is a switching-refusal explanation — that's a security explanation →
info dialog or keep? Owner EVO-07 says remove verbose captions on those
cards; the refusal reason is essential when it happens → keep as inline
warning only when refuse occurs, move generic text to info dialog).
Overlapping inputs: `EvoTextField(..., Modifier.cell())` inside cards with
rounded backgrounds — audit each subpage field.
Fix: per-subpage pass; balances already null-honest (prior rounds) — verify no
"0" fallback rendering. Keyboard: settings scaffold already imePadding;
subpage scroll containers check.
Tests: grep captions; wallet unit tests unchanged.

## EVO-08 — Real-time webpage theming Light/System/Dark 🔧
Criteria: theme synced chrome+webpages (existing/new/background/split/
private), engine darkening/preferred-color-scheme, no double-darkening or
inverted media, live update preferred, preserve form data if reload needed.
Evidence: `websiteDarkMode` stored bool derived from theme in ThemePicker
(`AppearanceSettings.kt` ThemeSection) + EvoRoot system sync (:163). Bug:
"Darken light websites" switch forces theme OBSIDIAN/LIGHT when toggled —
hijacks chrome theme. Engine: `SessionConfig.darken` →
`WebSettingsCompat.setAlgorithmicDarkeningAllowed` (`WebViewSession.kt:195`);
session theme wrapper chosen at construction (:89) drives
prefers-color-scheme. Live path exists: `reconfigureAll()` on settings
change (VM :331/:1239) calls `session.configure(...)` on live sessions →
algorithmic darkening toggles live without reload. prefers-color-scheme from
wrapper theme does NOT change live (documented limit; algorithmic darkening
still applies). Chromium auto-disables algorithmic darkening on
`color-scheme: dark` pages → no double-darkening.
Fix: decouple switch from theme (toggle sets websiteDarkMode only); theme
pick resyncs websiteDarkMode (synced default). Verify reconfigureAll covers
split secondary + background sessions. Document prefers-color-scheme limit.
Tests: model/logic grep; device visual = unverified.

## EVO-09 — Remove free/draggable address-bar positioning 🔧
Criteria: only Top/Bottom; migrate free-position prefs to Bottom; fullscreen
bar collapsed by default, respects placement, immersive video may hide it,
restored after exit.
Evidence: `PillPosition.FREE` (`Appearance.kt:23`), `isFree` (:145), dock
logic (:183), PositionRow offers FREE when movable
(`AppearanceSections.kt`), drag-to-move in MovableAddressBar, GestureSettings
notes keyed on isFree.
Fix: (1) SettingsStore decode migration: FREE→BOTTOM (persisted JSON compat,
enum kept). (2) PositionRow offers only TOP/BOTTOM. (3) Remove free-drag
handling from address bar (keep dragToExpand page-panel gesture — separate).
(4) Fullscreen: bar starts collapsed; placement respected; hide in immersive
video; restore on exit (inspect fullscreen composition at implementation).
Tests: model unit test for migration; grep no FREE offered.

## EVO-10 — Physics-based Light/System/Dark slider 🔧
Criteria: 1:1 finger tracking during drag (no spring per pointer event),
spring only on release/settle, tap+drag+cancel+bounds, RTL, accessibility
semantics, reduced motion, 60/90/120 Hz; webpage theme commits only on
confirmed selection.
Evidence: current ThemePicker is tap-only thumbnails
(`AppearanceSections.kt:190`); no slider lag there, but owner screenshot 6
shows a theme segmented control with delayed spring — the chrome-wide
animateColorAsState springs + any drag control must not lag. LiveSlider/
EvoSlider exist for values.
Fix: new 3-stop slider in ThemeSection: thumb x = dragPosition directly
(no Animatable during drag); on release animate to nearest stop with spring
(snap instantly if reduced motion / animationIntensity off); tap stop =
select; accessibility: slider semantics with 3 discrete actions + labels;
RTL mirrored via layoutDirection; commit `update{}` only on release/tap.
Keep thumbnails as visual stops above slider? Spec: slider is the control —
replace picker interaction with slider, keep thumbnails as stop markers.
Tests: compile; semantics manual audit. No FPS claims without measurement.

## EVO-11 — Homepage favourites still show after hide 🔧
Criteria: hiding Favourites removes instantly, no blank container/stale cache,
survives restart, existing tabs update, per-profile correct; hiding never
deletes bookmarks.
Evidence: hide path exists end-to-end — Sections UI toggles
`hiddenHomeSections` (`AppearanceSections.kt` HomeSettings), persisted as
`Set<HomeSection>` in DataStore JSON (`SettingsStore.kt:37` encode,
:50 decode with `runCatching…getOrNull()`), `NewTabPage.kt:221` filters
hidden sections, FAVORITES branch :235 renders bookmark favourites.
Suspect: decode failure silently falls back to defaults (hidden={SEARCH}) →
favourites reappear; or serialization of the Set. No unit test covers
roundtrip today.
Fix: core/model unit test: BrowserSettings JSON roundtrip incl.
hiddenHomeSections + homeSections order. Decode hardening: on failure keep
defaults but log-free fallback already exists — verify serializer. If
roundtrip passes, device-only cause remains; additionally trigger immediate
recomposition is already via StateFlow (AppSettings sync update). Also
confirm no `remember`-cached favourites list (none seen :235 direct read).
Tests: new model test (must pass in CI unit job).

## EVO-12 — Move-tab crash + tab-overview profile selector 🔧
Criteria: fix crash on "Move tab to another profile" from tab overview;
preserve original on failure; no cookie/credential/wallet-permission copying
across profiles. Bottom selector: Private | dynamic profiles… with accurate
counts, horizontal scroll, keep +/Done, per-profile search/empty states,
rename/delete correct, no thumbnail leakage, never hardcode names.
Evidence: `openInProfile` (VM :962) already proves destination session before
closing original + rollback (`rollbackMove` :1028) — logic designed safe;
instrumented `MoveToProfileTest` exists (passes API36 CI). Remaining crash
surface is UI-level (sheet dismiss + nav.back race) and unguarded throws
outside the proven-session try (e.g. `closeTab`/`release`/`saveState`).
TabOverview bottom bar is Private|N tabs SegmentedControl (TabOverview.kt
~:290) — no profile selector. `visibleTabs` already filters by
privateMode+activeProfileId (TabsState:50); `vm.switchProfile` exists (:548).
Fix: (1) harden openInProfile: wrap post-proof steps, rollback + message on
any Throwable, original preserved. (2) Replace bottom segmented control with
horizontally scrollable chips: Private (lock icon) + each profile (name +
count), tap → switchProfile/setPrivateMode(true); counts from tabs list;
search query state is chrome-level (rememberSaveable in TabOverview) and
applies to visibleTabs of active profile ✓ per-profile empty states already
branch on privateMode/query — extend wording for profile.
Tests: MoveToProfileTest (existing) + CI.

## EVO-13 — Split-view Profiles crash + pane independence 🔧
Criteria: fix crash tapping Profiles in split; chevron under profile control
per pane; panes independent (profile/tab/history/scroll/reload/session/
playback); both live simultaneously; no auto-suspend/destroy/freeze/reload of
other pane; no split teardown on profile change; no stale/duplicate sessions.
Regression: rapid alternating touches, profile changes, pane close, tab move.
Evidence: VM-level flows tested (`SplitProfileTest`, passes API36). Confirmed
defect: pane swap writes `mutableSession` then `mutableSecondarySession` in
separate StateFlow updates → one recomposition where BOTH panes compose the
same WebView session (duplicate-parent steal in WebContent.update) — freeze/
flicker class bug, matches "tapping Profiles (chip on inactive pane)".
Chip tap = `onActivate()` (pane swap) + open sheet. Suspension policies DO
protect pane tabs (`SuspensionPolicy.toSuspend/idle` respect `protected`) ✓.
Fix: atomic pair StateFlow for split sessions (single write per activate);
SplitContent consumes pair. Add chevron to pane chip. Wrap chip/sheet actions
so failures surface as message, never crash. Keep policies as-is.
Tests: SplitProfileTest + new rapid-swap instrumented test if harness allows;
core/tabs unit tests for SplitState transitions.

## EVO-14 — Homepage digital clock right of greeting 🔧
Criteria: greeting left, clock right; iOS-inspired type; liquid glass reusing
existing glass/opacity/blur/corner/accent/motion settings; system 12/24 h +
locale; timezone changes; live minute updates without per-frame
recomposition; large-font scaling; reduced motion.
Evidence: `Greeting()` (`NewTabPage.kt:342`) is a full-width Column
(date label + display greeting), `now` remembered once (never updates).
Fix: Row: greeting block (weight 1) + clock pill (GlassSurface with existing
glass settings, corner from Evo.glass). Clock: `LaunchedEffect` delay to next
minute boundary then 60 s ticks updating a minute-truncated state (only clock
text recomposes). Format via `DateFormat.getTimeFormat(locale)` (system
12/24). Timezone change: recompute on tick + on resume (LifecycleResumeEffect
bump). Font scaling: use sp (scales automatically); cap layout width.
Reduced motion: no animation on tick (or fade only if motion enabled).
Tests: compile; manual audit of recomposition scope.

## EVO-15 — Settings card boundaries 🔧
Criteria: thin adaptive outlines, subtle edge highlights, consistent radius/
dividers, using Settings back-button header as reference; no heavy borders.
Evidence: `GroupedList` drawBehind fills cards + hairlines, no stroke
(`GroupedList.kt`). Header separator = 0.7 dp line (ScreenScaffold :637).
Colors: outline = text @14% dark / 10% light; separator similar hairlines exist.
Fix: stroke each card roundRect 0.7 dp outline color in drawBehind
(+ optional 1 dp top inner highlight alpha 0.05 white in dark); same for
`GroupedItem` lazy rows (border with per-item shape). Radius already unified
via `Evo.glass.corner(CARD_CORNER)`.
Tests: visual audit in docs; designsystem unit tests (8) must stay green.

## EVO-16 — Unified Appearance card 🔧
Criteria: single Appearance card grouping Address bar, Tab bar, Tab rail +
related controls; clean icon rows; no duplicate headings/captions; no
free-position controls restored.
Evidence: AppearancePage = LookSection + ThemeSection + GlassSection +
ToolbarSection (address bar) + TabBarSection-ish (in AppearanceSections) +
MotionSection — separate collapsibles/cards. Tab bar section exists
(AppearanceSections ~:148 with "Show tab bar" switch + position + height +
drag Note).
Fix: regroup into ONE card: "Address bar" rows + "Tab bar" rows + tab-rail
related rows under unified subheads without duplicate captions; keep
collapsible behaviour? Spec says unified card grouping — implement single
card with section subheads inside, rows icon+title+trailing. Preserve all
settings functions; this is presentation regrouping.
Tests: compile; SettingsSearch unchanged (labels preserved).

## EVO-17 — Privacy/Terms crash in About 🔧
Criteria: exact URLs Privacy `https://evorez.in/evo/privacy`, Terms
`https://evorez.in/evo/terms`, Website `https://evorez.in`, Telegram
`https://t.me/evorezlabs`. Elegant expandable cards (animate down, short
accurate summary only if available, "Open full document", smooth collapse);
graceful error+retry; never crash on bad navigation/no handler; Telegram
HTTPS fallback; do not invent legal content.
Evidence: About (`SystemSettings.kt:584`) has hardcoded legal text in
`LegalSheet`/`legalSections` (app-authored summaries, mentions outdated
wallet-app behaviour), `open()` uses runCatching without message (silent
failure), Telegram URL is `t.me/Evorezlabs` (case differs).
Fix: replace LegalSheet with expandable cards: header row + chevron;
expanded: 1–2 sentence summary adapted from existing in-app text (corrected
wallet line: Evo Wallet keys stay on device, signing needs approval) +
"Open full document" button → load URL in browser tab (vm.load + nav.home)
wrapped try/catch with UiMessage fallback + external ACTION_VIEW fallback.
Website row → https://evorez.in. Telegram exact lowercase URL everywhere.
Tests: grep exact URLs; compile.

## EVO-18 — Owner profile in About 🔧
Criteria: use supplied portrait (image 7 — verified: stylized portrait of
person in blue puffer, knit head covering, flower crown; NOT a browser
screenshot); identity "Evorez / Founder & Developer / EVOREZ LABS"; website +
Telegram actions; if asset missing → Evo-branded placeholder + record pending.
Evidence: asset now in repo `drawable-nodpi/owner_portrait.jpg` (720², 80 KB).
About currently shows EVOREZ wordmark card + Telegram/GitHub round buttons.
Fix: add owner card at top of About: circular portrait, name, role, org;
buttons: Website (evorez.in), Telegram (t.me/evorezlabs). Keep GitHub button
(existing feature). Placeholder path unnecessary (asset present) but code
falls back to AppMark if resource missing (compile-time safe — resource
exists, so direct use + comment).
Tests: compile; asset presence grep.

## EVO-19 — Global caption removal 🔧
Criteria: all settings/subpages (Downloads, Privacy & Security, Search, DNS,
Wallet, Profiles, Appearance, Media, Adblocker, Homepage, Tab management,
Address bar, About, Developer): rows = icon + title + trailing
value/switch/chevron. Keep values, input labels, errors, permission
disclosures, destructive confirmations, wallet security warnings,
accessibility descriptions, compatibility limits. Education → info dialogs.
Do not blindly delete every Text.
Evidence: `subtitle=` params across SwitchRow/ListRow/CheckRow + `Note()`
(=SectionFooter) calls throughout settings files (dozens). Some subtitles
carry real values (DNS status, download folder path, updates) → convert to
trailing `value`. Security Notes (wallet removal warning, raw-sign confirms)
stay. Compatibility values ("Not supported by this WebView version") stay as
disabled-state value text.
Fix: file-by-file sweep with a keep-list; add `InfoDialog` helper in
designsystem (icon button → EvoDialog) for moved education where valuable.
Method: grep `subtitle =` + `Note(` per file, classify keep/move/delete,
diff-review each file.
Tests: grep audit counts in EVIDENCE doc; ScreensTest/SettingsSearchTest CI.

## EVO-20 — Settings search icon right 🔧
Criteria: search icon right of Settings header (back left, title aligned,
search right); trailing-edge values; expanding search with focus/clear/back;
rebuild index after reorganization; no deleted settings in results.
Evidence: search toggle currently `leadingActions` (left, beside Back) in
`SettingsScreen.kt`; ScreenScaffold already supports trailing `actions`.
Search works (focus, clear, BackHandler). Index has stale entries
("External wallets", "Fullscreen mode"→appearance) to fix under EVO-02/04.
Fix: move toggle to `actions`; keep expanding behaviour; update index
entries (remove External wallets; Fullscreen mode → media; address-bar
keywords Top/Bottom; add "Evo Wallet" page title already present as entry).
Tests: SettingsSearchTest (update expectations), CI.

---

## Prior-round invariants still in force (do not regress)
- `wallet_addEthereumChain` never silently switches; `chainChanged` only on
  actual change; page-visible address gated; per-session EIP-6963 UUID;
  floating toolbar docks beside fixed page bottom bars by default.
- Per-profile wallet partitions fail closed; vault v3 per-use BIOMETRIC_STRONG;
  recovery verify-before-replace; ERC-20 live balances (null ≠ 0).
- Hand-rolled ECC unaudited + not constant-time → production release blocked
  (diagnostics flag stays). OpenRouter/Sepolia/biometric = unverified until
  physical device.
- Stability baselines (`app/stability/*.stability`) regenerate only via
  Gradle `:app:stabilityDump` in CI — avoid public API signature changes; if
  unavoidable, record and regen via stability-dump workflow at P4.
