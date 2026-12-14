# Changelog

Work from before the project was put in git is written up here from memory, since no earlier versions were kept. Every change after that is a git commit.

## 2026-12-14

- Photos: memories by month, folder albums, Favorites, a 5-across grid, zoom, slideshow with music, and set a photo as the lock screen. Built from docs/PHOTOS-SPEC.md. Not yet tested on the player.
- Security: Sync only accepts uploads from its own page, so other websites open on the computer can't send files to the player.
- Chess: 8 bots using the CuckooChess engine, sliding pieces, saved games, and a game review that rates every move. WaveOS is now GPL v3.
- Middle button: fixed slow taps being lost. Solar turns presses over 280 ms into a MENU key and eats the release.
- Fixed "…" showing as garbled letters (the build now reads source as UTF-8).
- Sync: send songs from a computer's browser over home Wi-Fi. Only songs are accepted, only while the screen is open, and a send that stops partway leaves nothing behind.
- Lock screen with Modular, Analog and Numerals faces, plus faces anyone can add as files in `WaveOS/faces/`. Shows when the player starts and every time the screen wakes.
- Project put on GitHub.
- WaveOS opens by itself when the player starts.
- Middle button: taps and holds told apart by the Y1's key repeats. Earlier attempts using a timer, the cancelled flag, or press length were each wrong on the real device.
- Music: every song A to Z, read from file tags. Song screen with cover art, time bar, and volume on the wheel. Previous, next and play/pause on the side buttons.
- Favorites: hold the middle button to heart a song. Hearted songs get their own list.
- Home screen redesigned in Apple Watch style: round shaded icons in a honeycomb, focus grows like a Digital Crown, dark wave background.
- First home screen: an icon grid on blue waves.
- Y1 moved from the stock system to Solar, so that ADB works.

## 2026-12-13

- `waveos-test` key tester: recorded what every Y1 button sends, and checked that Wi-Fi turns on and sees networks.
- Plan agreed: WaveOS name, dark blue waves, Music, Favorites, Photos, Snake, Clock, Sync over home Wi-Fi.
