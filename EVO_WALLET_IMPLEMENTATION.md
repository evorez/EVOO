# EVO Wallet — Implementation Status

Living status document for the EVO Wallet upgrade (Phases 0–12). Every feature
is marked honestly. Nothing here is claimed "working" until it is verified by
CI or on a device with a disposable test wallet on a testnet.

## Legend

| Mark | Meaning |
|---|---|
| ✅ | Implemented **and** verified (automated tests green in CI, or device-tested) |
| 🟡 | Implemented, awaiting CI/device verification |
| 🔧 | In progress |
| ⬜ | Planned, not started |
| 🔒 | Known limitation (documented, not hidden) |

## Phase 0 — Source audit (done)

What the shipped wallet (vc28) actually does, from reading every wallet file:

- **Keys.** One account, `m/44'/60'/0'/0/0`. The 32-byte private key is
  AES-256-GCM encrypted under an AndroidKeyStore key (`evo_wallet_v1`) that
  never leaves secure storage; ciphertext + IV + checksummed address live in
  `filesDir/wallet/vault.json`. The key exists in memory only while unlocked
  and is zero-filled on lock/remove. Unlock is a Keystore decrypt — there is
  **no PIN/biometric gate and no auto-lock timer** yet (manual Lock only).
- **Mnemonic.** BIP-39 (12/24 words, empty passphrase so account 0 matches
  MetaMask/Brave). During creation the phrase is shown in a plain text field —
  a screenshot flag risk to fix in Phase 7. Import accepts a 64-hex private
  key or a phrase.
- **Crypto.** Hand-rolled Keccak-256, secp256k1 (BigInteger affine math,
  `SecureRandom` k, low-s enforced), RLP, EIP-155 legacy signing, EIP-712 v4.
  Known-answer vectors pass in `WalletCryptoTest` (CI-verified previously).
  No third-party crypto dependency — no supply-chain risk, but
  hand-rolled ECC remains an audit concern 🔒. Android's platform providers
  do not offer secp256k1, so any replacement needs a vetted library (Phase 7
  decision; RFC 6979 deterministic k is the first hardening step).
- **Provider.** Document-start script installing `window.ethereum` +
  EIP-6963 announcement as "EVO Wallet" (rdns `in.evorez.browser`).
  `isMetaMask: true` is set for dApp compatibility (many sites gate on it);
  the 6963 identity stays honestly EVO. Private tabs get **no** provider ✅.
- **Methods (pre-upgrade).** `eth_requestAccounts`, `eth_accounts`,
  `eth_chainId`, `net_version`, `wallet_getPermissions`,
  `wallet_requestPermissions`, `personal_sign`, `eth_sign` (raw digest),
  `eth_signTypedData_v4`, `eth_sendTransaction` (legacy gas price, dApp
  `maxFeePerGas` honoured as legacy price), `wallet_switchEthereumChain`,
  `wallet_addEthereumChain`, ~28 forwarded read methods. Every
  signature/transaction passes the approval sheet ✅.
- **Gaps found.** No Sepolia; one RPC per chain, no fallback or health;
  `chainChanged`/`accountsChanged` sent only to the requesting page; no
  `wallet_watchAsset` or `wallet_requestPermissions` revoke path; no
  transaction history; pending approvals survive tab navigation/close;
  the vault is **shared across regular/guest profiles** (only private tabs
  are excluded) 🔒; network row in Settings had **no click handler** (dead
  button — tapping "Ethereum · chain 1" did nothing).
- **Good hygiene already.** `allowBackup=false` (vault never leaves the
  device via backup) ✅; address copy marked sensitive for the clipboard ✅;
  keys never exposed to JavaScript ✅; no analytics/telemetry in wallet code ✅.

## Phase status

### Phase 1 — Network Manager 🟡 (implemented, unverified)

- ✅/🟡 Built-in chains: Ethereum, **Sepolia (11155111, testnet)**, Polygon,
  BNB, Arbitrum One, Base, Optimism, Avalanche.
- 🟡 Switch (tap row), search by name/chain-id/symbol, testnet visibility
  toggle (default off; current/favourite testnets always shown), favourites
  (default Ethereum + Sepolia, persisted), custom add/edit/remove
  (built-ins refuse removal; active chain refuses removal; https-only RPC
  and explorer URLs).
- 🟡 RPC fallback: every built-in carries 2–3 public endpoints; failures fall
  through in order with shorter per-attempt timeouts. Retrying a signed raw
  transaction is hash-identical, so fallback on send is safe.
- 🟡 RPC health: `Check RPC status` probes `eth_blockNumber` per chain and
  shows block height + latency, or "RPC unreachable".
- 🟡 No silent switch during signing: Settings-initiated switches are refused
  while any approval is pending (dApp-initiated approved switches still work).
- 🟡 `chainChanged` now broadcast to every approved page, not just the sender.
- 🟡 Explorer URL helpers (`explorerAddressUrl`/`explorerTxUrl`, unit-tested).
- 🟡 User-reported dead button fixed: the network row opens the manager.
- Tests: `WalletNetworkTest` (pure JVM, **not yet run** — no JDK in the
  authoring sandbox; CI will run it).

### Phase 2 — Wallet dashboard ⬜

Planned: portfolio view on the current chain (native balance via RPC, INR/USD
estimate via a free public price source — **cost disclosure before any paid
API**), hide-balance toggle, QR receive, Send/Receive/Activity/Tokens/NFTs/
connected-sites entries, honest loading/empty/offline/error states. Balances
will only ever show real RPC answers — never fabricated values.

### Phase 3 — Accounts ⬜

Planned: multiple accounts from the same mnemonic (BIP-44 index progression),
rename/avatar, watch-only accounts (address-only, no key), phrase
verification quiz on backup, removal confirmation, per-profile isolation
(current gap: one shared vault 🔒).

### Phase 4 — Send/Receive ⬜

Planned: native + ERC-20 send (token metadata from the Phase 8 registry),
QR scan (**needs a camera decision**: CameraX is free AndroidX, or scan via
an external scanner app — disclose before adding), address validation +
checksum display, Max, EIP-1559 fee levels and preview, broadcast tracking,
explorer links. Nothing broadcasts without sheet approval (already true ✅).

### Phase 5 — dApp standards ⬜

Present: EIP-1193, 6963, 3085 (add), 3326 (switch), 712 v4, 155 legacy.
Planned: `wallet_watchAsset`, `wallet_revokePermissions`, typed-data
v1/v2/v3 rejection-or-support decision, `eth_sign` treatment review,
session-wide `accountsChanged`, permission caveats display. `eth_sendRawTransaction`
forwarding stays but gets a documented risk note.

### Phase 6 — Approval sheet hardening ⬜

Planned: origin/account/network/sections already shown; add allowance-change
detection (ERC-20 `approve` parsing), unlimited-approval warning, fee-delta
warnings, decoded contract-call summary for common selectors, and
**invalidation of pending requests when their tab navigates or closes**
(self-check at approve time: session alive + same host, else reject 4900).

### Phase 7 — Security hardening ⬜

Planned: RFC 6979 deterministic signing k, optional PIN/biometric-bound
Keystore keys, auto-lock timer, screenshot protection on phrase/signature
screens (`FLAG_SECURE` scene-local), per-origin permission list UI, incognito
rules already ✅, per-profile vault isolation (with Phase 3), phishing list
hook-up only if a free maintained source is chosen (disclose first).

### Phase 8 — Tokens & Activity ⬜

Seeded in Phase 1: `TxRecord` history (hash/chain/from/to/value/time) is now
recorded on every broadcast (last 200, local only) 🟡. Planned: ERC-20
balances via `balanceOf` multicall-free reads, custom token import (EIP-747
via `wallet_watchAsset`), hide/spam flags, clear labelling of locally
recorded vs explorer-indexed history. NFT display only from on-chain reads;
no paid indexer without disclosure.

### Phase 9 — Premium UI ⬜

Planned on the existing design system (AMOLED black already the base theme):
liquid-glass surfaces where `Evo.motion`/backdrop support exists, spring
motion through `EvoMotion` (respects reduced-motion settings), 60/90/120 Hz
via platform vsync (no manual refresh-rate forcing), no dead buttons, no
clipped addresses (middle-truncation everywhere).

### Phase 10 — Developer mode ⬜

Planned: current chain ID, active RPC endpoint + last latency/block, faucet
shortcuts for Sepolia, sanitized diagnostics export (addresses + chain IDs
only — never keys, never full request payloads with signatures).

### Phase 11 — Real dApp testing ⬜

Planned: MetaMask's official test dApp (and Uniswap/OpenSea read paths) with
a disposable wallet on Sepolia only. Never mainnet funds, never a real user
key, in dev or automation.

### Phase 12 — Delivery ⬜

This document. Updated each phase; release notes must carry the same marks.
