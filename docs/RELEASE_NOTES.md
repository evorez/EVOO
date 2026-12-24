The old toolbar styles are back, sign-in with Google and Apple works on more
sites, and the built-in ad list grew.

* **Leaner island bar:** the floating capsule is icon-only now (Home, Tabs, Share)
  with no captions under the buttons, Brave-style; Back and Forward moved into
  the ••• menu. And shrink-on-scroll now also hears pages that scroll inside a
  nested container (feeds and app-like pages), not just the page itself.
* **Ghost Mode:** the Transparency slider now runs to 200%. At 100% the toolbar
  bodies are fully clear; past that the glass itself fades — blur, rim, border
  and shadow go — until at 200% only the icons and labels (with a soft shadow)
  remain floating over the page. Every toolbar style follows the same scale,
  with no white tint left behind. The Floating pill also traded its Back arrow
  for a single Home button: swipe it sideways instead — right for Back, left
  for Forward. On the Island, the capsule's last button is now Share; the round
  ••• bubble beside it still opens the menu.
* **Personal and Stealth profiles:** the two tab lists are now named profiles
  with separate engines behind them — Stealth runs on its own WebView profile
  with its own cookies, storage and cache, apart from Personal. A tab can be
  bridged between them from its actions in the tab overview ("Move to Stealth
  profile") without retyping or reloading its address. Stealth tabs themselves
  still aren't restored after the app restarts, and clearing browsing data
  clears both profiles.
* **Quicker settings in the menu:** the ••• menu carries one-tap chips for the
  encrypted-DNS resolver (Off, Cloudflare, Google, AdGuard) and for dark
  websites, next to the Settings entry.
* **Picture-in-picture, filled:** entering the small window now pins the page
  zoom to 100% and stretches every video to fill it, restoring both on exit.

* **Toolbar styles:** Settings, Appearance › Toolbar now has Style — Dock (one
  card flush with the bottom edge), Floating (one card with margins), Expanded
  (a filled address over a navigation row) and Island (the latest three-piece
  glass, still the default). Every style shrinks to one row while scrolling
  when Minimise is on. The round + button is now ••• on the toolbar and on the
  minimised row: tap it for the menu, long-press it for a new tab.
* **Tab groups, closer at hand:** when groups exist, a bar of their names sits
  above the toolbar — tap one to jump straight to its most recent tab, without
  opening the tab overview or reloading anything. Long-pressing a link can open
  it in the current group, in a group you pick, or in a brand-new group (name
  and colour prompts included), and a group folds away in the overview with a
  tap on its header.
* **Clearer glass:** the Transparency slider now means it — at 100% the toolbar
  bodies are fully clear, with only the blurred page, a specular rim and a
  hairline left, instead of a white/grey patch. The blur behind the toolbar
  also keeps up while a video plays (refreshed a few times a second rather
  than every frame) instead of switching the glass opaque for the whole video.
  The highlighted island button and the segmented controls carry a liquid
  bubble that stretches as it moves, with a small haptic tick.
* **Picture-in-picture at full size:** a site's text zoom (e.g. 50%) no longer
  shrinks the video in the small window; the zoom is set aside while only the
  video shows and comes back afterwards.
* **Sign in with Google or Apple:** sign-in providers (Google, Apple,
  Microsoft, Yahoo, Auth0, Okta and more) keep their pages, pop-ups and
  cookies on their own pages even when pop-ups or third-party cookies are
  blocked, so "Continue with Google" on GitHub and "Sign in with Apple" on
  GoDaddy can finish. Settings, Privacy (Custom) can turn each allowance off.
* **Pop-ups during videos:** with pop-ups blocked, a pop-up now still opens
  while a video is playing on the page (Settings, Privacy → Custom →
  Allow pop-ups during videos).
* **Ads and trackers:** blocked requests now really fail for the page. Two more
  lists are on from the start (HaGeZi Pro mini and AdAway), the built-in list
  works offline and now also covers hosts such as Yahoo's udc, IronSource,
  PostHog, Branch, the cookie-consent providers (Cookiebot, OneTrust,
  TrustArc, Usercentrics, Osano), OneSignal, JW Player ad delivery and
  Facebook/Instagram graph endpoints, and lists download again from mirrors
  when a network refuses them.

[All features](https://github.com/evorez/EVOO/blob/{TAG}/README.md#features)

**Install:** on your phone (Android 8.0 or later), download the `.apk` file below
and open it. Android will ask you to let your browser install unknown apps.
If you have an earlier EVO test build, this one installs over it as an update
and keeps your bookmarks and settings.

**Tested** on Android emulators, not yet on a physical phone. See the
[known limitations](https://github.com/evorez/EVOO/blob/{TAG}/docs/LIMITATIONS.md),
and please report problems under
[Issues](https://github.com/evorez/EVOO/issues).

`mapping.txt` is only needed to read crash reports; you do not have to download it.
