# EVO Wallet — Requirement Reconciliation (Phases 0–13)

Every original requirement is listed **individually**. ✅ is used only where
automated tests passed in CI (vc28 pipeline) or the user exercised the exact
code path on a device before this upgrade. Everything written in Phases
1–13 is 🟡 until the deferred push runs CI and the Sepolia checklist is
executed. No phase is blanket-marked complete.

## ⛔ Production release blocker

**Unaudited custom signing cryptography is a production release blocker
pending independent security review.** This branch is for development and
CI verification only — do not publish or release from it until the review
in 13.5 is complete. The state is machine-visible: `diagnosticsJson()`
reports `"productionReleaseBlocked": true` and
`"customCryptoAudited": false`, and the in-app Developer panel says the same.

## CI verification status (2026-12-28)

Run `52265865552` on commit `46aa07b` is fully green: unit tests (app 80
tests + core modules), lint, Compose stability check, all APK variants,
and the instrumented suites on API 26 (61 tests, 12 guarded skips) and
API 36 (61 tests, 0 skipped). Rows are marked ✅ only where that evidence
covers them; UI flows without automated coverage (send, QR scan,
approval sheet, biometric prompts on real hardware, manual test-dapp
checklist) stay 🟡.

## Legend

| Mark | Meaning |
|---|---|
| ✅ Verified | CI-passed tests and/or pre-upgrade on-device use of that code path |
| 🟡 Implemented, unverified | Code complete; awaiting CI/device verification |
| 🔧 Incomplete | Partially implemented |
| ⬜ Missing | Not implemented |

## Phase 0 — Audit ✅ (documented, this file + source)

## Phase 1.5 — Security hardening (pulled before Phase 2 per instruction)

| Requirement | Status | Evidence / notes |
|---|---|---|
| Deterministic signing nonces (no RNG dependence) | ✅ | RFC 6979 in `Secp256k1.sign`; vectors vs eth-account pass in CI (`WalletSigningTest`) |
| Pending requests die with their tab | 🟡 | `invalidateSession` on release + host re-check at approve |
| `eth_sign` risk surfaced to user | 🟡 | Disabled by default since 13b; sheet warning when enabled |
| Screenshot protection on secret screens | 🟡 | `FLAG_SECURE` via `SecureScreenEffect` |
| Honest RPC identity | 🟡 | UA appends `EVO-Wallet/0.6.0`, keeps compat tokens |

## Phase 1 — Network Manager

| Requirement | Status |
|---|---|
| 8 built-in chains incl. Sepolia (11155111) | 🟡 |
| Switch network from settings | 🟡 |
| Search networks | 🟡 |
| Testnet toggle (default off) | 🟡 |
| Favourites (persisted) | 🟡 |
| Custom RPC add / edit / remove | 🟡 |
| RPC health (block + latency) | 🟡 |
| RPC fallback (multiple endpoints) | 🟡 |
| Explorer links | 🟡 |
| No silent switch while signing pending | 🟡 |
| Dead "chain 1" row fixed (opens manager) | 🟡 (was the reported bug; code-verified only) |

## Phase 2 — Dashboard

| Requirement | Status |
|---|---|
| Portfolio view | 🔧 — per-active-chain native + token balances only; **no cross-chain aggregate total** |
| INR/USD estimate, honest when unavailable | 🟡 (CoinGecko free tier, cached) |
| Hide balance (persisted) | 🟡 |
| QR receive | 🟡 |
| Send / Receive / Activity / Tokens / NFTs / connected-sites entries | 🟡 (Send+Tokens landed Phases 4/8; NFTs see Phase 8) |
| Honest loading/empty/offline/error states | 🟡 |
| Never fabricated balances | 🟡 (all values from RPC; null → error state) |

## Phase 3 — Accounts

| Requirement | Status |
|---|---|
| Multi-account (BIP-44 siblings) | 🟡 |
| Rename + avatar | 🟡 |
| Watch-only accounts (cannot sign) | 🟡 |
| Phrase verification on backup | 🟡 (3-word quiz) |
| Backup display | 🟡 |
| Removal confirmation | 🟡 |
| Profile isolation | ✅ (Phase 13a; instrumented `WalletProfileIsolationTest` green on API 26/36 emulators) |

## Phase 4 — Send/Receive

| Requirement | Status |
|---|---|
| Native send | 🟡 |
| ERC-20 send | 🟡 |
| QR scan | 🟡 (CameraX + ZXing decode; permission flow w/ paste fallback) |
| Address validation (+EIP-55 checksum) | 🟡 |
| Max amount | 🟡 |
| EIP-1559 fees with levels | 🟡 |
| Preview before broadcast | 🟡 |
| Broadcast tracking | 🟡 (local records + receipt refresh) |
| Explorer links | 🟡 |
| Never broadcast without approval | ✅ dApp path (pre-existing sheet, device-used pre-upgrade); 🟡 internal Send confirm step |
| ENS resolution | ⬜ (not implemented; raw addresses only) |

## Phase 5 — dApp standards

| Requirement | Status |
|---|---|
| EIP-1193 provider (request/events) | ✅ (shipped vc28; user connected test dapp on device pre-upgrade) |
| EIP-6963 discovery, honest EVO identity | 🟡 (shipped vc28; sync fields added 13x 🟡) |
| EIP-3085 add chain | 🟡 |
| EIP-3326 switch chain (+ no-op when already on it) | 🟡 |
| EIP-712 typed data | 🟡 v4 only — 🔧 v1/v2/v3 and unversioned `eth_signTypedData` return explicit errors |
| EIP-155 signing | ✅ vectors in `WalletCryptoTest` + `WalletSigningTest` (eth-account cross-checked) pass in CI |
| `wallet_watchAsset` | 🟡 ERC-20 only (`⬜` ERC-721/1155) |
| `wallet_revokePermissions` | 🟡 |
| Permissions get/request | 🟡 (pre-existing surface, expanded in this pass) |
| Provider `chainId`/`selectedAddress` sync fields | 🟡 |

## Phase 6 — Approval sheet

| Requirement | Status |
|---|---|
| Origin, account, network, amounts, fees, recipient shown | ✅ (pre-existing rows, device-used); 🟡 account label added |
| Allowance-change surfacing | 🟡 (approve decoded vs registry) |
| Unlimited-approval warning | 🟡 |
| Overpriced-gas warning | 🟡 |
| Invalidate on tab navigation/close | 🟡 (1.5b + host/account re-checks at approve, 13b) |

## Phase 7 — Security

| Requirement | Status |
|---|---|
| Keystore-encrypted keys | ✅ (pre-existing, device-used) |
| AEAD encryption (AES-GCM) | ✅ (pre-existing) |
| Biometric/PIN unlock | 🟡 biometric gate + Keystore auth-bound key (13c, Android 11+); ⬜ PIN/passphrase unlock not implemented |
| Auto-lock | 🟡 (Never/1/5/15 min) |
| Screenshot protection | 🟡 |
| Per-origin permissions UI | ✅ disconnect UI pre-existing; 🟡 revoke from dApp added |
| Incognito isolation | ✅ private tabs receive no provider (pre-existing, device-used) |
| Profile isolation (regular/named) | 🟡 (13a partitions; private = no wallet) |
| Anti-phishing | ⬜ no list integration (needs a vetted free source decision) |
| Secrets never to servers/logs/JS | 🟡 (audited: zero Log calls in wallet code; keys never cross bridge) |

## Phase 8 — Tokens & Activity

| Requirement | Status |
|---|---|
| ERC-20 balances | 🟡 (`balanceOf` reads) |
| Custom token import | 🟡 (metadata read-back or manual) |
| Hide / Spam | 🟡 |
| Local vs indexed history distinction | 🟡 (labelled device-recorded; explorer = truth) |
| NFTs | 🔧 owned IDs listed for watched enumerable contracts; **no images/metadata, no auto-discovery** |

## Phase 9 — Premium UI

| Requirement | Status |
|---|---|
| AMOLED black base | ✅ (pre-existing theme) |
| Liquid glass surfaces | 🟡 (`GlassSurface` balance card) |
| Spring animations / reduced motion | 🟡 (via `EvoMotion`; wallet screens not yet device-checked) |
| 60/90/120 Hz | 🟡 platform vsync only (nothing forces a rate) |
| No dead buttons / clipped addresses | 🟡 (static audit in 12/13f) |

## Phase 10 — Developer mode

| Requirement | Status |
|---|---|
| Chain ID display | 🟡 |
| RPC status/latency/block | 🟡 |
| Faucet shortcuts | 🟡 Sepolia only |
| Sanitized diagnostics export | 🟡 (no keys/phrases/signatures by construction) |

## Phase 11 — Real testing

| Requirement | Status |
|---|---|
| Automated regression tests written | ✅ (unit: signing/ABI/network/partition/recovery; instrumented: smoke + isolation + broken-vault recovery — all executed in CI) |
| Executed against MetaMask test-dapp w/ disposable wallet | ⬜ **not yet run** — checklist below, Sepolia only (emulator CI does not substitute) |

## Phase 12 — Delivery doc

| Requirement | Status |
|---|---|
| Per-feature status document | 🟡 (this file; marks turn ✅ only after CI + checklist pass) |

## Phase 13 — Security hardening & reconciliation

| Requirement | Status |
|---|---|
| 13.1 Per-profile isolation (vaults, permissions, accounts, history, tokens, pending) | ✅ (13a partitions; instrumented isolation test green on emulators; Private = no wallet) |
| 13.2 Non-destructive migration, legacy never auto-assigned to named profiles | 🟡 (Normal keeps legacy partition in place; named partitions start empty — covered by `WalletProfileIsolationTest`, unrun; 14c: recovery verifies credentials+derived address before replacing anything, with backup/rollback) |
| 13.3 Keystore auth-bound protection + invalidation recovery | 🟡 (14b: per-use timeout-0, BIOMETRIC_STRONG-only key authorized via BiometricPrompt CryptoObject — the only configuration where Android honors enrollment invalidation; a timed window or device-credential allowance silently exempts the key. 14c: broken-vault phrase recovery) |
| 13.4 Raw `eth_sign` disabled by default | 🟡 (13b; opt-in toggle in Security) |
| 13.5 Custom-crypto review vs audited libraries | 🟡 decision documented below; no swap performed |
| 13.6 RPC chain-identity verification | 🟡 (13b: `eth_chainId` check per endpoint, mismatch ⇒ next endpoint) |
| 13.6 Transaction confirmation integrity | 🟡 (13b: returned hash must equal keccak(signed bytes)) |
| 13.6 Pending invalidation (navigation/close/account) | 🟡 (1.5b + 13b account capture) |
| 13.7 Lock invalidates sessions + pending | 🟡 (13b: notify `accountsChanged []`, forget sessions, drain pending, zero key) |
| 13.8 Regression tests (isolation/migration/locking/accounts) | ✅ written and green in CI (unit + API 26/36 emulator suites) |
| 13.9 Requirement reconciliation | 🟡 (this document) |

## 13.5 — Cryptography review and decision

Current: hand-rolled Keccak-256, secp256k1 (BigInteger affine), BIP-39/32,
RLP, EIP-155/EIP-1559/EIP-712 — now RFC 6979 nonces + low-s. Evidence:
known-answer vectors from the pre-existing CI-green `WalletCryptoTest`
plus, in this pass, **cross-implementation vectors generated with
eth-account** (independent Python signer) for RFC 6979 (keys 1 and 2),
legacy EIP-155 (plain + contract-call), type-2 EIP-1559, and EIP-191
`personal_sign`, all matching byte-for-byte after low-s normalization.

Alternatives evaluated:

| Option | Verdict |
|---|---|
| BouncyCastle `bcprov-jdk18on` | Audited lineage, but very large, MPL-2.0/GPLv2 dual licensing needs care in an app, and Android provider-name conflicts are a known footgun. Rejected for now. |
| bitcoinj-core | Apache-2.0, has secp256k1 + RFC6979, but drags a large Bitcoin-centric graph for a few signing functions. Rejected. |
| Platform Conscrypt / AndroidKeyStore EC | No secp256k1 curve offered. Not viable. |
| Google Tink | No EVM/secp256k1 signing surface. Not viable. |

**Decision:** retain the hand-rolled implementation for development.
**Production release is blocked** until an independent review of this custom
implementation is completed (pre-CI correction 4) — retention is a
development-risk judgment, not a release approval. Rationale: it is now
backed by cross-implementation vectors in three independent contexts, has
zero third-party supply-chain surface, and a blind swap without device
validation would be riskier than the status quo. Residual risks, stated
plainly: BigInteger affine arithmetic is **not constant-time** (timing
side-channels are a theoretical concern on shared/compromised devices);
there has been **no independent security audit** of this code. Revisit if
an audit is commissioned or any vector ever disagrees.

## Exact remaining requirements (🔧 / ⬜)

1. 🔧 Typed-data v1–v3 / unversioned `eth_signTypedData` — explicit errors only.
2. 🔧 Cross-chain portfolio total — dashboard is per-active-chain.
3. 🔧 NFTs — IDs only; no metadata/images/auto-discovery.
4. 🔧 `wallet_watchAsset` — ERC-20 only.
5. ⬜ PIN/passphrase unlock (biometric gate + auth-bound key exist instead).
6. ⬜ ENS resolution in Send.
7. ⬜ Anti-phishing list integration.
8. ⬜ Fiat prices for custom chains / unregistered tokens.
9. ⬜⛔ Independent security review of the custom signing implementation — **production release blocker** until done (see top of this file).
10. ⬜ Manual Sepolia test-dapp checklist on a real device (CI green;
    UI flows without automated coverage stay 🟡 until then).

## Security limitations (consolidated)

- Regular/named isolation relies on app-private storage partitions; all
  partitions share the OS keystore origin (per-partition keys exist, but a
  rooted device defeats any of this — as with every mobile wallet).
- Engines without multi-profile support map every profile to the Normal
  partition (their cookie stores are shared too).
- Biometric *gate* is app-level; the *auth-bound key* (Android 11+) is the
  cryptographic layer: per-use strong-biometric authorization of each vault
  operation (CryptoObject). Pre-Android-11, or without an enrolled strong
  biometric, falls
  back to the standard key.
- Hand-rolled ECC is not constant-time; see 13.5.
- Mnemonic `String`s cannot be scrubbed in the JVM (keys are `ByteArray`
  and zero-filled). Phrases are never written to logs/clipboard/disk in
  plaintext (encrypted at rest in vault v2+).
- Public RPC endpoints are trusted for data availability/integrity checks
  we perform (chain-id + hash verification); a hostile RPC can still censor
  or lie about balances/prices. Fallbacks mitigate, not eliminate.
- Price quotes come from CoinGecko's free tier (rate limits; cached).

## Manual verification checklist (disposable wallet, Sepolia only)

1. Create from test mnemonic; address ends `…Eda94`. Backup quiz.
2. Switch profile (Normal ↔ Work): wallet, hosts, tokens, history must be
   fully separate; Work starts empty. Private tab: `window.ethereum` absent.
3. Networks: Sepolia switch, favourites, testnet toggle, RPC health,
   custom chain add/edit/remove (refusals included).
4. Fund from Sepolia faucet (Dev mode). Send + ERC-20 send; verify fee
   math, Activity pending → confirmed, explorer links.
5. Test dapp (`metamask.github.io/test-dapp`): connect, switch (incl.
   no-op), sign message, sign typed data v4, send tx, watchAsset, revoke.
6. Negative cases: close tab mid-approval; navigate cross-host mid-approval;
   switch account mid-approval; `eth_sign` (must refuse by default); lock
   wallet mid-flight (pending dies, `eth_accounts` empty).
7. Auto-lock 1 min; biometric gate; strong protection on/off (Android 11+);
   screenshot backup screen (must block).
8. Enable raw signing only to confirm the sheet warning, then disable.

## Data preservation

Existing installs keep vault, hosts, chain, custom chains, and (now)
per-partition prefs. New keys are additive; `EvmChain`/`TxRecord` gained
defaulted fields so stored JSON still decodes. Pre-isolation wallets live
on, untouched, in the Normal partition.
