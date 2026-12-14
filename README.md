# WaveOS

An Apple Watch-style home screen for the **Innioasis Y1** music player, made to be driven by its click wheel.

![WaveOS home screen on a Y1](docs/home.png)

## What works

- Round-icon home screen; the wheel moves between apps like a Digital Crown
- **Music**: every song on the player, A to Z, with cover art, time bar and volume
- **Favorites**: hold the middle button on any song to heart it
- **Lock screen** with watch faces: Modular, Analog and Numerals. Turn the wheel to change face, press middle to unlock, hold middle to change the face's color.
- **Make your own face** with a small settings file and an optional picture, no coding needed: see [FACES.md](FACES.md)
- Opens by itself, locked, when the player starts (the Y1's own launcher stays underneath as a fallback)

- **Photos**: every picture on the player. Memories group them by month and play as a slideshow while your music keeps going. Albums come from folders, plus Favorites. Open a photo, then press middle for Zoom, Slideshow, or Set as lock screen. Hold middle to heart a photo.
- **Sync**: open it on the player, then open the address it shows in a browser on any computer on the same Wi-Fi and drop songs in. They're saved to the Music folder. It only accepts songs, and only while the Sync screen is open. Other websites open on your computer can't send to it.

- **Chess** against 8 bots, from "Just learning" to full strength. Turn the wheel to pick a piece, press middle, turn to pick a square, press middle. Pieces slide into place. Hold middle to resign. After the game, **Game review** rates every move from Brilliant to Blunder, shows your accuracy, and draws the better move on the board. Unfinished games are saved.

![Chess game review on a Y1](docs/chess-review.png)

Coming next: Photos, and Clock (stopwatch and timer).

## Controls

These work on every screen:

| Button | Does |
|---|---|
| Top | Back |
| Left / Right | Previous / next song |
| Bottom | Play / pause music |

What the wheel and middle button do depends on the screen:

| Screen | Wheel | Middle tap | Middle hold |
|---|---|---|---|
| Home | Move between apps | Open the app | |
| Lock screen | Change watch face | Unlock | Change the face's color |
| Music / Favorites list | Move through songs | Play the song | Add or remove a favorite |
| Song screen | Volume | | Add or remove a favorite |
| Photos home | Move through memories and albums | Play a memory, or open an album | |
| Photos: album grid | Move through photos | Open the photo | Heart the photo |
| Photos: one photo | Next / previous photo | Menu: Zoom, Slideshow, Lock screen | Heart the photo |
| Photos: zoom | Zoom in / out (1x, 2x, 3x) | Jump to the next part of the photo | Heart the photo |
| Photos: slideshow | Skip forward / back | | Heart the photo |
| Sync | | | |
| Chess: picking a bot or color | Move through choices | Choose | |
| Chess: your move | Pick a piece, then pick a square | Choose the piece, then make the move | Menu (keep playing / resign) |
| Chess: game over | Game review / New game | Choose | |
| Chess: game review | Step through the moves | Show the better move (on weaker moves) | |

In chess, the top button cancels a picked piece. On the lock screen it does nothing: the middle button unlocks.

## Requirements

A Y1 running a custom system with ADB on (tested on **Solar**, installed with [Innioasis Updater CE](https://github.com/y1-community/Innioasis-Updater), Type A). The stock Y1 system has no USB debugging.

## Build and install

You need a JDK 17 and these Android SDK packages: `platform-tools`, `build-tools;34.0.0`, `platforms;android-17`. Put them in `~/WaveOSTools` (`jdk/` and `sdk/`), or point `WAVEOS_TOOLS` at another folder, and create a signing key there named `debug.keystore` (`waveos-test/build.sh` makes one if it's missing). Builds run in Git Bash on Windows; no Gradle.

```bash
bash waveos/build.sh
adb install -r waveos/waveos.apk
adb shell am start -n com.waveos.home/.MainActivity
```

To check the chess logic on a computer (no player needed): `bash waveos/test/chess-check.sh`

`waveos-test/` is a small key tester: it shows what each Y1 button sends and whether Wi-Fi works.

## Y1 notes for developers

Measured on a real Y1 (Android 4.2.2, MT6572, 480x360):

- Wheel right = `KEYCODE_MEDIA_PAUSE`, wheel left = `KEYCODE_MEDIA_PLAY`, middle = `KEYCODE_ENTER`, top = `KEYCODE_BACK`, left/right = `MEDIA_PREVIOUS`/`MEDIA_NEXT`, bottom = `MEDIA_PLAY_PAUSE`.
- Solar's Xposed module (`SolarContextBridgeY1`) treats any middle press over 280 ms as a long press: it sends `KEYCODE_MENU` to the app and swallows the release. WaveOS treats that MENU as a tap unless hold repeats follow.
- Every middle-button UP is flagged cancelled, so ignore that flag. A hold starts sending repeat DOWNs at about 0.5 s; taps last up to about 0.3 s.
- Apps need `WRITE_EXTERNAL_STORAGE` to read music: storage is owned by `media_rw`. There is no media database, so WaveOS scans the folders itself.

## License

WaveOS is free software under the [GNU GPL v3](LICENSE).

Chess uses the **CuckooChess** engine by Peter Österlund (GPL v3), from [DroidFish](https://github.com/peterosterlund2/droidfish) at commit `06948d5`. Its files are in `waveos/src/chess/`. WaveOS changed two of them (`Book.java`, `Evaluate.java`) to run on Android 4.2 and added `WaveBot.java`.
