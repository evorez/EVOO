# EVO Wallet — Implementation Status (Phases 0–12)

Final status after the full upgrade pass. **Honesty rule:** nothing below is
marked ✅ unless it was verified by automated tests. New code in this pass has
not yet run through CI or a device (no JDK/emulator in the authoring
sandbox), so implemented-but-unrun work is 🟡, not ✅.

## Legend

| Mark | Meaning |
|---|---|
| ✅ | Implemented **and** verified by automated tests that passed in CI |
| 🟡 | Implemented, awaiting CI/device verification |
| 🔧 | In progress |
| ⬜ | Planned, not started |
| 🔒 | Known limitation (documented, not hidden) |

## What the shipped wallet (vc28) did — Phase 0 audit summary

One account `m/44'/60'/0'/0/0`; private key AES-256-GCM under an
AndroidKeyStore key in `filesDir/wallet/vault.json`; in memory only while
unlocked (zero-filled on lock); BIP-39 with empty passphrase; hand-rolled
Keccak-256/secp256k1/RLP/EIP-155/EIP-712 with CI-verified vectors
(`WalletCryptoTest`, unchanged). Document-address provider via
`window.ethereum` + EIP-6963; private tabs excluded; per-host approvals;
every signature gated by an approval sheet; `allowBackup=false`.

Gaps found: no Sepolia, single RPC per chain, no health/fallback, events only
to the requesting page, no `wallet_watchAsset`/revoke/history/tokens,
approvals survived tab navigation, no PIN/biometric/auto-lock, one vault
shared by regular+guest profiles, and the **Settings network row was dead**
(no click handler) — the user-reported bug that started this pass.

## Phase status

### Phase 1.5 — Security hardening (done first) 🟡

- 🟡 **RFC 6979 deterministic signing nonces** (was `SecureRandom` k).
  Cross-checked against eth-account + an independent Python RFC 6979
  implementation (scratch arbitration, not committed). `WalletSigningTest`.
- 🟡 Pending approvals invalidated when their tab is released/closed
  (error 4900) and the host is re-checked at approve time.
- 🟡 `eth_sign` (raw hash) flagged and warned in the sheet.
- 🟡 `FLAG_SECURE` on phrase display, private-key/phrase entry, backup quiz.
- 🟡 RPC User-Agent now identifies as EVO-Wallet (was spoofed Chrome-only).

### Phase 1 — Network Manager 🟡

8 built-ins (Ethereum, **Sepolia 11155111**, Polygon, BNB, Arbitrum, Base,
Optimism, Avalanche) each with 2–3 public RPC fallbacks and ordered failover;
search, testnet toggle (default off), persisted favourites, custom
add/edit/remove (https-only, built-in/active guards), live RPC health
(block + latency), explorer URL helpers, `chainChanged` broadcast to all
approved pages, dead network row fixed. Settings switches refused while an
approval is pending. `WalletNetworkTest` (unrun).

### Phase 2 — Dashboard 🟡

Real native balance via `eth_getBalance` (honest loading/error states,
never fabricated), USD+INR estimate from **CoinGecko's free public API**
(no key; 2-minute cache; failure shows "price unavailable"), persisted
hide-balance toggle, Receive with EIP-681 QR (existing ZXing dep) and
wrong-network warning, Activity of locally recorded broadcasts.

### Phase 3 — Accounts 🟡

Vault v2 (additive encrypted-phrase fields; v1 files and private-key imports
untouched) enables BIP-44 sibling accounts (`m/44'/60'/0'/0/i`), persisted
registry with rename/avatar-initials, watch-only accounts that cannot sign
(clear bridge errors), account switching with session-key re-derivation,
phrase-upgrade path for v1 wallets (verifies derivation before storing),
and a backup flow that displays the phrase under `FLAG_SECURE` then quizzes
three random word positions. 🔒 Regular/guest profiles still share one
vault; only private tabs are isolated (pre-existing behaviour, unchanged).

### Phase 4 — Send/Receive 🟡

Native + ERC-20 send: asset picker with live balances, EIP-55 checksum
recipient validation, decimal parsing, Max (native reserves the max fee),
fee quote with baseFee/priority/estimate and Slow/Standard/Fast levels
(EIP-1559) or legacy price, fingerprint-bound Review → Confirm (nothing
signs before Confirm), insufficient-balance blocking, QR scan via CameraX
(free AndroidX; in-app permission flow, paste fallback) + ZXing luminance
decode incl. `ethereum:` URI parsing. Type-2 signer vector-checked against
eth-account. 🔒 No ENS resolution.

### Phase 5 — dApp standards 🟡

EIP-1193/6963/3085/3326 present; **EIP-747 `wallet_watchAsset`** (sheet
approval; rejection resolves `false`); **`wallet_revokePermissions`**
(immediate, emits `accountsChanged`); `web3_clientVersion`; provider
`chainId`/`selectedAddress` kept in sync; switch-to-current is a no-op
success; explicit "v4 only" errors for `eth_signTypedData` v1–v3 🔒;
`eth_sendRawTransaction` remains forwardable (same-hash safety, noted).

### Phase 6 — Approval sheet 🟡

Origin/account label/address/network shown; ERC-20 `approve`/`transfer`/
`transferFrom` decoded (registry-aware amounts), **unlimited-allowance
warning**, site gas-price >2× network warning, raw-data fallback for unknown
selectors. Invalidation on navigation/close from Phase 1.5.

### Phase 7 — Security 🟡

Auto-lock (Never/1/5/15 min, default Never) since unlock/last approval;
optional biometric gate over the Unlock button (platform `BiometricPrompt`,
`USE_BIOMETRIC` was already declared; honest labelled fallback if the
prompt fails) 🔒 — the gate is app-level; Keystore encryption is unchanged
either way and the UI says so. Screenshot protection (1.5), per-host
permissions UI (pre-existing), no telemetry/logging of secrets (audited:
zero `Log` calls in wallet code). 🔒 No phishing-list integration (would
need an external feed decision). 🔒 Mnemonic `String`s cannot be scrubbed
in the JVM; keys (`ByteArray`) are zero-filled.

### Phase 8 — Tokens & Activity 🟡

Registry landed in 4a: persisted per-chain ERC-20 assets, live `balanceOf`,
`symbol()`/`decimals()` read-back, hide/spam/remove. Tokens screen with
import form. NFT watch for enumerable ERC-721 contracts (owned IDs listed,
capped at 100) 🔒 — no auto-discovery or metadata/images without an
indexer. Activity distinguishes device-recorded txs and refreshes pending
ones against receipts (confirmed/failed).

### Phase 9 — Premium UI 🟡

Glass balance card (`GlassSurface`), rounded QR card, AMOLED-based theme
(pre-existing), motion only through `EvoMotion` tokens (reduced-motion
settings honored), presentation rate follows the platform (no forced
refresh rate), middle-truncated addresses in rows, no dead buttons.

### Phase 10 — Developer mode 🟡

Toggle reveals chain ID/hex, active RPC host + fallback count, health probe,
Sepolia faucet shortcut (enabled only on Sepolia), and a copyable
sanitized diagnostics JSON (health, labels/addresses, symbols, tx
hashes/statuses — never keys/phrases/signatures).

### Phase 11 — Testing 🟡

`WalletSmokeInstrumentedTest`: emulator-guarded, public test-vector
mnemonic only (skips physical devices and any install holding a non-test
wallet). Manual checklist below for the MetaMask test dapp on Sepolia.
🔒 Not yet executed anywhere; no mainnet or real-key testing, ever.

### Phase 12 — Delivery (this document) 🟡

## Cost / dependency disclosure

No paid API or subscription was introduced. New runtime dependencies:
CameraX 1.4.1 (free AndroidX). External endpoints used: public chain RPCs
(free, endpoints may change — fallbacks mitigate), CoinGecko free price API
(no key, rate-limited, cached; failures degrade to coin-only display).

## Known limitations (🔒 consolidated)

1. Shared vault across regular/guest profiles; private tabs excluded.
2. Biometric gate is app-level, not Keystore-auth-bound.
3. Typed-data v4 only; `eth_sign` kept (warned); no `wallet_watchAsset` for
   ERC-721/1155; no ENS; no NFT auto-discovery/images; no price quotes for
   custom chains or unknown tokens.
4. Hand-rolled ECC/Keccak (no third-party crypto dependency) —
   vectors cross-checked against eth-account in this pass, but this is
   **not** an independent security audit.
5. Everything in Phases 1.5–11 is implemented but **unverified**:
   no CI run, no compile, no device/emulator run yet (sandbox has no JDK).
   Unit tests exist for signing (RFC 6979, EIP-155, EIP-1559), ABI helpers
   and network-registry pure logic.

## Manual test checklist (disposable wallet, Sepolia only)

1. Create wallet from the test mnemonic in Settings → Wallet; confirm
   address ends `…Eda94`. Back up phrase; run the 3-word quiz.
2. Networks: switch to Sepolia, star/unstar, toggle testnets, Check RPC
   status shows block + latency. Add a custom chain (e.g. Sepolia via a
   second public RPC), edit it, remove it.
3. Dashboard: balance loads (0 if unfunded), hide/show works, Refresh
   respects offline mode with an honest error.
4. Fund the test account from the Sepolia faucet (Dev mode row). Send
   0.001 ETH to the second derived account; confirm fee preview math;
   verify Activity pending → confirmed and explorer link.
5. Import a Sepolia ERC-20 test token by address (Read token info), check
   balance row, send a small amount if funded.
6. MetaMask test dapp (`metamask.github.io/test-dapp`) in EVO: connect,
   switch network (sheet + no-op when already on it), sign message,
   sign typed data (v4), send a transaction, watchAsset a token, revoke
   permissions from the dApp and from Settings.
7. Close the dApp tab while an approval sheet is pending → request must
   die (4900), no signature. Repeat with in-page navigation to another host.
8. Lock wallet; dApp calls must fail with the unlock message. Enable
   biometric gate + auto-lock 1 min; verify both. Screenshot the backup
   phrase screen → must be blank/blocked.
9. Private tab: `window.ethereum` must be undefined.

## Data preservation

Existing installs keep their vault file, approved hosts, current chain and
custom chains (all new prefs keys are additive; `EvmChain` new fields have
defaults so stored custom-chain JSON still decodes; account registry seeds
itself from the existing vault address). Removing the wallet still wipes
everything, as before.
