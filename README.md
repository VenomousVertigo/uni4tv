# TV Aberta (uni4tv)

A Fire TV home screen with big buttons for free, official Brazilian and European channels.
It needs a stick that runs Android (Fire OS 6 or newer), not Vega OS.

- YouTube channels play inside the app through NewPipeExtractor.
- TV Brasil and TV Câmara play from the broadcaster's own stream.

Only add channels whose broadcaster offers them free. Don't copy from public IPTV lists: many entries there
are unauthorised. Region locks are respected, so SBT only plays in Brazil.

## Updates

The app checks the newest GitHub release when its home screen opens, at most once an hour.

- Channels: edit `app/src/main/assets/channels.json`, then `.\publish.ps1 "What changed" -Channels`. TVs use the
  new list the next time the home screen opens, without asking.
- App: `.\publish.ps1 "What changed"`. Android 12 and newer install it once the viewer leaves the app. Older
  sticks show a prompt, at most once a day, and the viewer chooses Install.

Tile types: `app` (`packages`, `asin`, `search`), `youtube` (`handle`), `stream` (`url`), `group` (`tiles`),
`help` (`help`: steps to show). An `app` with `repo` and `signer` is installed from that GitHub repo when missing.
Put buttons that need version 0.7 in `tiles7`, which older versions ignore.

First install on a stick: `.\build.ps1`, then `.\install.ps1 <stick IP>`.

## If YouTube channels stop working

YouTube changed something. Put the newest version of
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor/releases) in `app/build.gradle` and publish
the app. Until then, the error screen offers the first installed app in `players` (channels.json).

The SmartTube tile opens SmartTube. If it is missing or closes within 12 seconds, the app installs the newest
SmartTube from its GitHub releases (checksum and signer are checked), tries again, and only then opens the first
installed app in `fallback`. It can't see videos failing inside SmartTube: for that, put another app in `packages`
and publish with `-Channels`.

## Phone mirroring

Espelhar celular has two buttons. iPhone installs and opens
[AirPlay Server](https://github.com/jqssun/android-airplay-server). Android shows how to use the mirroring built
into the stick (Miracast), because Amazon documents no way for an app to open it. AirPlay Server is not updated
after it is installed.

## Keep safe

- `keys/` holds the signing key. Without it, the installed app can't be updated, only removed and reinstalled.
- `.tools/` holds Java, the Android SDK and the test TV. It can be deleted, but building and installing need it.

NewPipeExtractor is GPLv3, so anyone given the app must also be offered this source code.
