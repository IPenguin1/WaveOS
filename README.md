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

- **Sync**: open it on the player, then open the address it shows in a browser on any computer on the same Wi-Fi and drop songs in. They're saved to the Music folder. It only accepts songs, and only while the Sync screen is open.

Coming next: Photos, Chess, and Clock (stopwatch and timer).

## Controls

| Button | Does |
|---|---|
| Wheel | Move; volume on the song screen |
| Middle tap | Open / play |
| Middle hold | Add or remove a favorite |
| Top | Back |
| Left / Right | Previous / next song |
| Bottom | Play / pause |

## Requirements

A Y1 running a custom system with ADB on (tested on **Solar**, installed with [Innioasis Updater CE](https://github.com/y1-community/Innioasis-Updater), Type A). The stock Y1 system has no USB debugging.

## Build and install

You need a JDK 17 and these Android SDK packages: `platform-tools`, `build-tools;34.0.0`, `platforms;android-17`. Put them in `~/WaveOSTools` (`jdk/` and `sdk/`), or point `WAVEOS_TOOLS` at another folder, and create a signing key there named `debug.keystore` (`waveos-test/build.sh` makes one if it's missing). Builds run in Git Bash on Windows; no Gradle.

```bash
bash waveos/build.sh
adb install -r waveos/waveos.apk
adb shell am start -n com.waveos.home/.MainActivity
```

`waveos-test/` is a small key tester: it shows what each Y1 button sends and whether Wi-Fi works.

## Y1 notes for developers

Measured on a real Y1 (Android 4.2.2, MT6572, 480x360):

- Wheel right = `KEYCODE_MEDIA_PAUSE`, wheel left = `KEYCODE_MEDIA_PLAY`, middle = `KEYCODE_ENTER`, top = `KEYCODE_BACK`, left/right = `MEDIA_PREVIOUS`/`MEDIA_NEXT`, bottom = `MEDIA_PLAY_PAUSE`.
- Every middle-button UP is flagged cancelled, so ignore that flag. A hold starts sending repeat DOWNs at about 0.5 s; taps last up to about 0.3 s.
- Apps need `WRITE_EXTERNAL_STORAGE` to read music: storage is owned by `media_rw`. There is no media database, so WaveOS scans the folders itself.
