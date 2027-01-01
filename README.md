# TV Aberta (uni4tv)

A Fire TV home screen with big buttons for free, official Brazilian and European channels.
It needs a stick that runs Android (Fire OS 6 or newer), not Vega OS.

- Globo, Record and Band open the broadcaster's own app, or its store page if it isn't installed.
- YouTube channels play inside the app through NewPipeExtractor.
- TV Brasil and TV Câmara play from the broadcaster's own stream.

Only add channels whose broadcaster offers them free. Don't copy from public IPTV lists: many entries there
are unauthorised. Region locks are respected, so SBT only plays in Brazil.

## Change channels

Edit `app/src/main/assets/channels.json`, raise `versionCode` in `app/build.gradle`, run `.\build.ps1`, then
`.\install.ps1 <stick IP>`.

Tile types: `app` (`packages`, `asin`, `search`), `youtube` (`handle`), `stream` (`url`), `group` (`tiles`).

## If YouTube channels stop working

YouTube changed something. Put the newest version of
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor/releases) in `app/build.gradle`, then build
and install again. Until then, "Abrir no YouTube" opens the official app.

## Keep safe

- `keys/` holds the signing key. Without it, the installed app can't be updated, only removed and reinstalled.
- `.tools/` holds Java, the Android SDK and the test TV. It can be deleted, but building and installing need it.

NewPipeExtractor is GPLv3: anyone given the app outside the family must also be offered this source code.
