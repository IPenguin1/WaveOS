# WaveOS Studio: plan

Agreed on 2026-12-14. A PC app for designing lock screen faces and looking after the player.

Ideas taken from Facer Creator (templates, own fonts and pictures, colors the wearer may change), KWGT (everything is a layer, rules for when things show) and the iPhone lock screen editor (simple font and color picks, "depth" photos).

## What it is

A desktop icon opens WaveOS Studio in the browser. A small local server runs on the Java already in WaveOSTools, so there's nothing new to install. The server also runs adb and the build.

## 1. Face designer

- **Layers:** time (any format), date, battery (number, bar or ring), analog hands and tick marks, now playing (song, artist, album art, progress), text, pictures, shapes.
- **Live preview** at the Y1's real size (480x360). Drag layers to move them. Each layer has font, size, color, position, see-through, and glow.
- **Fonts:** about 15 free built-in fonts (Google Fonts), plus your own `.ttf`/`.otf`. The font is sent to the player with the face.
- **Pictures:** big photos are shrunk to fit automatically. A PNG with see-through parts placed over the clock gives an iPhone-style "depth" look.
- **Show-when rules** for each layer: always / music playing / nothing playing / battery low / night.
- **Colors that can change on the player:** the designer ticks which layers' colors may change, and holding the middle button on the lock screen cycles them.
- **A little motion:** a smooth sweeping second hand, and a fade-in when the screen wakes.
- **Templates:** Modular, Analog, Numerals and Sunset as editable layered faces.

## 2. Sending faces

- **USB:** "Send to player" makes the face show on the lock screen right away.
- **Wi-Fi:** only while Sync is open on the player, the same rule as songs.

## 3. Player tools

Shows whether the player is connected, takes screenshots, and reconnects when adb stops answering.

## 4. Build & install WaveOS

One button. It warns first, because installing stops music.

## 5. Shared faces

Browse the faces in this repo's `faces/` folder with previews, and install one with a click. Publishing your own faces comes later.

## Changes to WaveOS on the player

- The lock screen draws any layered face: a new face format, fonts loaded from files, show-when rules, marked colors, and the sweep and fade.
- Faces can arrive over USB, and Sync accepts faces.
- The current `face.json` faces keep working, or get converted.

## Build order

1. The player side draws layered faces, with the 4 templates converted.
2. Studio: designer, live preview, USB send.
3. Player tools plus build & install.
4. Fonts and pictures.
5. Wi-Fi send.
6. Shared faces.

Each step is tested on the player and committed.

## Not now

Home screen themes, full KWGT-style formulas, publishing faces from the app, animation beyond the second hand and fade.

## Facts to remember when building

- `adb shell` can't write to `/sdcard` on the Y1. Faces must go through WaveOS: push to `/data/local/tmp`, then tell WaveOS to import them.
- Solar's Xposed bridge turns middle presses over 280 ms into MENU. WaveActivity already handles this.
- Security: the Studio's local server must listen on localhost only and check the Origin/Host headers (the same lesson as the Sync fix). Otherwise other websites, or other devices on the Wi-Fi, could run adb or builds through it.
