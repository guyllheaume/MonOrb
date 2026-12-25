# MonOrb

<p align="center"><img src="docs/logo.png" width="180" alt="MonOrb logo"></p>

**The living lens of your phone, hanging on its camera.**

[Version française](README.fr.md)

MonOrb shows a permanent capsule around the front camera — the
**Monocle** — and a fold-out panel — the **Board** — over other
apps. No Dynamic Island copy, no notification access: only the
information you choose, always within sight and thumb reach.

> Status: 1.0.3 public release, tested daily on a Samsung
> Galaxy S25. Download the APK from the Releases page.

<p align="center">
  <img src="docs/screenshots/home.jpg" width="220" alt="MonOrb settings home">
  <img src="docs/screenshots/monocle.jpg" width="220" alt="Monocle around the front camera">
  <img src="docs/screenshots/board-heritage.jpg" width="220" alt="Board, Heritage presentation">
  <img src="docs/screenshots/board-orbital.jpg" width="220" alt="Board, Orbital presentation">
  <img src="docs/screenshots/permissions.jpg" width="220" alt="Permissions, each one independent">
</p>

The interface is available in French and English
(**Settings > Behaviour > Language**: System, Français or
English; System follows the phone language).

## The Monocle

The capsule surrounds the front camera and can show, on the left
and right, your choice of:

- time and date;
- weather (city chosen by hand, no location);
- the battery ring around the camera, with a level gradient and
  charging pulses;
- Wi-Fi and mobile network arcs, as a segmented double orbit;
- ringer mode and Do Not Disturb.

One tap opens the Board, a drag adjusts brightness. A propagation
wave periodically crosses the capsule (adjustable frequency),
animations run at 30, 45 or 60 fps, and an always-on OLED
anti-burn-in shift imperceptibly moves everything to protect the
screen.

## The Board

Two presentations, your choice:

- **Heritage**: three rows of tiles (large, slim, dots),
  capacities 3-2-5, items movable between rows.
- **Orbital**: a central orb, satellites and info threads, nine
  numbered spots, built-in brightness arc.

Available items: time, battery (with charging info), sound, date,
weather, next event, favourites (your apps), flashlight, Do Not
Disturb. The MonOrb orb floats above the Board; two luminous dots
travel its orbit in opposite directions and ripple out to the arcs
at the equator. An optional Quick Settings tile can show/hide the
Monocle, open/close the Board or show favourite apps. The Board
closes as soon as an item opens an app or on the system gesture
(back, home, recents); in-place switches keep it open.

## Why an accessibility service?

It is the only way, without a system overlay, to show the tappable
Monocle in the status bar and the Board over other apps, and to
detect window changes (placement, full screen, Board closing).

What the service **does not do**:

- it does not read screen content
  (`canRetrieveWindowContent=false`);
- it does not read notifications — MonOrb has no notification
  access, by design;
- it does not read input and never acts on your behalf.

Full detail: [PRIVACY.en.md](PRIVACY.en.md) ([version française](PRIVACY.md)).

## Permissions

Each permission is independent and visible in
**Settings > Permissions**, with its state and an Allow / Revoke
button. Refusing one only blocks the related feature:

| Permission | Used for | Without it |
|---|---|---|
| Accessibility service | Showing Monocle and Board | MonOrb cannot display anything |
| Phone | Mobile signal level (network arc) | Network arc at zero |
| Calendar | Next event (read-only) | No event shown |
| Do Not Disturb | Silent mode from the Board | The action opens system settings |
| Brightness (write settings) | Drag to adjust brightness | Dragging changes nothing |
| Network access, Wi-Fi/network state | Weather and arcs | Normal Android permissions, granted at install |

## Installation (sideload)

1. Download the APK from the [GitHub Releases](https://github.com/guyllheaume/MonOrb/releases)
   and install it. Android may show
   a Play Protect warning for an app outside the Play Store: that
   is expected for a sideload.
2. Open MonOrb, then **Permissions > Accessibility service** and
   enable MonOrb.
3. If the service is greyed out (“restricted settings”): MonOrb
   app info > ⋮ menu > “Allow restricted settings”, then come
   back and enable the service. The guide is also in the app, on
   the Permissions page.
4. Allow phone and calendar if you wish.

Android 8.0 (API 26) minimum. Designed for centred front-camera
screens; geometry is calibratable in the settings.

**Updates with Obtainium.** Install [Obtainium](https://obtainium.imranr.dev/), tap the badge below (or Add App and paste this repository URL), and new signed releases will be offered as updates, straight from GitHub. No store, no account.

[![Add to Obtainium](https://img.shields.io/badge/Add_to_Obtainium-6750A3?style=for-the-badge)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/guyllheaume/MonOrb)

## Settings

Monocle (items, shape, animations, calibration), Board (items,
shape, orb, favourites, calendars), Appearance (accent and
colours), Weather, Behaviour (including language), Permissions.
Settings export and import as a JSON file from the Permissions
page — no diagnostics, no events, no weather, no city.

## Building

Native Java, no AndroidX, no Gradle: the scripts drive `aapt2`,
`javac`, `d8`, `zipalign` and `apksigner` from a local Android SDK
directly (JDK 17, build-tools 35, android-35 platform; paths at
the top of `build.sh`, to adapt).

```sh
bash build.sh          # debug beta, development signature
bash build-release.sh  # R8 release, signature via environment
                       # variables (see RELEASE.md)
```

The release signing key is never in the repository; APKs,
keystores and build outputs are excluded by `.gitignore`.


## A word from the author

I am not a developer. I have no technical skills. Really, none.
This app was coded entirely by AI, executing my vision.

It is probably not perfect, but MonOrb does what it set out to do:
give information in a visual, attractive way, while staying stable,
light on resources and respectful of your privacy.

## License

MonOrb is free software, released under the
[GNU General Public License v3.0](LICENSE) (GPL-3.0): you may use,
study, share and modify it, and redistributed versions must keep
the same freedoms.
