EVO 0.6.0-legacy.2 collects the full correction round since 0.6.0-legacy.1:
the new wing identity everywhere (launcher, notifications, About), a unified
About profile card with the live version pill, the rebuilt settings (one
Address bar & tabs card, minute greeting with glass clock, three-stop theme
slider, expandable legal cards), hardened adblocking (deduped enforced-rule
counts, download backoff and sanitized errors, per-page policies), tabs that
drag to reorder and drop onto profile chips, a PiP auto-pause fix, a split-view
profile-switch crash fix, fullscreen address-bar timing (tap to peek for 4
seconds, scroll up to lock open, touch-only to reopen), a decluttered EVO Ad
Blocker page (Evo Adblocker rule count, protection level, last update, auto
update, update now) and a built-in request-diagnostics logger for field
diagnosis, plus the compose stability gate and baseline profile.

EVO 0.3.9-legacy.1 lands the rebuilt built-in blocker: a 311-rule EVO
baseline covering ads and trackers, managed from a single EVO Ad Blocker
card, with list downloads that follow redirects and a correct main-frame
exemption so sign-ins and documents keep working. The interface gets a
unified lock across address-bar variants, site settings from the address
bar, twelve new removable toolbar shortcuts, a regenerated launcher icon
and sharper site favicons. About is now a minimal iOS-style card with the
latest app icon, Telegram and GitHub links and a DM-me card.
EVO 0.3.8-legacy.1, on top of 0.3.7-legacy.1's sign-in fixes, ships a
Baseline Profile generated from the browser's start-up and scrolling
journeys, so the code those paths use most is ahead-of-time compiled when
EVO installs, for a faster cold start and a smoother first scroll. The build
also gains a Compose stability gate: every future change is checked so no
screen can silently lose its skipping and start recomposing more than it
needs to.
EVO 0.3.7-legacy.1 fixes sign-ins that broke on sites such as GitHub and
Google: third-party cookies are allowed by default again, so cross-site
login redirects complete instead of stranding on a blank page; Google sign-
in detection now matches only the real accounts hosts, so lookalike
addresses no longer trigger the hand-off to another browser; and blocked
images no longer leave broken-image glyphs behind. Under the hood the build
now fails on lint warnings, screenshot-tests its core components, measures
unit-test coverage and tracks Compose stability, while the browser's
navigation, permission and gesture decisions moved into tested policy units
with no behaviour change.
EVO 0.3.6-legacy.1 replaces the Islands shield with a winged EVO badge
on black that opens the privacy dashboard, adds a Block ads switch at
the top of the dashboard, polishes the start page, lists and menus
with airier spacing and softer tiles, starts the Glass, address bar
and tab bar settings folded, tunes the glass defaults (blur radius
1dp, brightness -17), stops pages flashing white while loading,
drops the overscroll glow, and makes Google sign-in open reliably
in a Custom Tab or the default browser. EVO 0.3.5-legacy.1 adds select-all and clear tools to Downloads and
fixes the crash when leaving Downloads, adds optional chunked
two-times-faster downloads, renames the address bar in code to
AddressBar, gives the Toolbar removable shortcuts in Settings, puts
an EVO shield where the lock was on secure pages, keeps videos
playing in picture-in-picture, reduces the looks to three themes
(System, Obsidian, Light) with a glass bubble slider in the Toolbar
to switch them, and drops the custom selection capsule for the
system default while centring the vertical tab bar. EVO 0.3.4-legacy.1 fixes the crash on text selection: the WebView
now returns a harmless stand-in selection action mode instead of
null, and the capsule no longer blocks the selection handles.
EVO 0.3.3-legacy.1 opens the actual site settings sheet from the
Islands tune piece, restores the old circular tab-bar favicons and
gives the new-tab emblem a bigger logo on a black background only.
EVO 0.3.2-legacy.1 swaps the Islands shield for a tune (site
settings) icon and puts every tab-bar favicon on a fixed black
circle, so white logos stay visible on light glass. 0.3.1-legacy.1
polished the shield, the tab-bar close badge and
the fresh-tab emblem from 0.3.0. 0.3.0 brought browsing profiles,
a fresh default look,
capsule chrome with border loading progress, and proper login and
text-selection handling — on top of the legacy restoration with the
separate tab bar. Existing installs keep every saved setting; the
new defaults apply to fresh installs and to Reset.

* **A new default look:** Liquid Glass stays, now fully transparent
  (100%) with a 16dp blur, blue tint, 126% saturation, 82%
  refraction, a feather edge (no border line, 62% border opacity),
  no specular highlight and a soft 47% shadow. The toolbar defaults
  to Islands at the bottom — no bookmark star, no load time, 53dp
  tall with 24dp icons, floating over page bars, and no page panel
  on drag. The tab bar starts on, docked right at 46dp. Motion is
  snappier (stiffness 1500, damping 100%, sensitivity 200%), icons
  are Bold, the tab overview is a grid, text stays at 100%, Home
  shows only Shortcuts, Recently closed and Privacy stats over the
  Aurora backdrop, and search defaults to Google. Settings ›
  Appearance › Reset returns to exactly this, and to nothing else.
* **Capsules everywhere:** toasts ("Tab closed — Undo" and friends)
  and the tab bar are now full capsules in the address bar's glass.
  The thin bar at the top of the page is gone: loading progress is
  drawn along the tab bar's own border — in the accent colour, or
  as a rainbow when your accent is a custom one — clipped strictly
  inside the border. With the tab bar off, the progress rides the
  address pill's border instead. A fresh tab shows the EVO emblem
  in the tab bar rather than a globe.
* **Profiles:** Settings › Profiles can create, switch between,
  rename and delete profiles. Each profile keeps its own tabs,
  history, bookmarks, site settings, cookies, cache, site data and
  logins, because every WebView is bound to its own WebKit profile
  (AndroidX ProfileStore) — nothing is faked. Settings themselves
  are shared, and the built-in Personal profile keeps your existing
  data exactly where it was. Deleting a profile asks first, closes
  its tabs, and removes its data; if the engine is still holding
  the profile, deletion finishes quietly at the next start. On
  devices whose Android System WebView lacks multi-profile support,
  Profiles explains itself and stays out of the way — sessions are
  never silently shared under a profile's name.
* **Logins and copying:** web login forms now work with Android
  Autofill and your password manager (EVO stores no passwords
  itself). Google's sign-in pages refuse to run inside WebViews,
  so "Continue with Google" opens in a Custom Tab instead, with a
  note that the page you're on may not know you signed in — no
  user-agent tricks are used. Selecting text now gets EVO's own
  iOS-style glass capsule — Cut, Copy, Paste and Select all —
  floating over the selection, instead of the platform menu.
* **Address bar fix:** the Islands privacy shield's emblem no
  longer spills over the lock icon; the white blob by Reload was
  the oversized emblem image, now sized inside its piece.
