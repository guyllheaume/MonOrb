# Privacy policy — MonOrb

Last updated: 21 December 2026. [Version française](PRIVACY.md).

MonOrb is an Android app that shows an information capsule (the
Monocle) and a panel (the Board) over other apps. It works with no
account, no advertising and no audience measurement.

## What MonOrb does not collect

- No data is sent to the app's author.
- No analytics, no tracker, no advertising identifier.
- The accessibility service reads neither screen content, nor
  notifications, nor keyboard input. It only displays the Monocle
  and the Board and detects window changes (placement, full screen,
  Board closing). Configuration: `canRetrieveWindowContent=false`,
  only event listened to: `typeWindowStateChanged`.

## Data read on the device

- **Calendar** (optional, read-only permission): the title and time
  of the next event, shown in the Board and stored locally in the
  app's preferences. Nothing is modified or transmitted. Without
  the permission, no event is read or shown.
- **Mobile signal** (optional phone permission): the reception
  level, for the network arc. No number, no subscriber or device
  identifier is read.
- **Battery, ringer, Do Not Disturb, Wi-Fi**: system states read
  locally for display.

## Data sent to a third party: weather

Weather comes from [Open-Meteo](https://open-meteo.com). The city
is chosen by hand in the settings; MonOrb uses no GPS location and
requests no location permission.

- City search sends the typed name to
  `geocoding-api.open-meteo.com`.
- The forecast sends the chosen city's coordinates to
  `api.open-meteo.com`.

No other data leaves the device.

## Local storage and backup

Settings and caches (weather, next event, diagnostics) live in the
app's private preferences. The preferences file is excluded from
Android automatic backup and device-to-device transfer: settings
are therefore not restored by system backup. The settings export,
triggered by the user, produces a JSON file with no diagnostics,
no event, no weather and no city.

## Permissions

Each permission is independent, visible in the app (Permissions
page) with its state and how to grant or revoke it in system
settings. Refusing a permission only disables the related feature.

## Contact

Via the project's [GitHub issues](https://github.com/guyllheaume/MonOrb/issues).
