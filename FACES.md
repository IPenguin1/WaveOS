# Making a watch face

A face is a folder with a `face.json` file and, if you want, a picture. No coding needed.

1. Make a folder, for example `faces/my-face/`.
2. Add `face.json`:

```json
{
  "name": "Sunset",
  "style": "numerals",
  "background": "#1a0b2e",
  "accent": "#ff6b35",
  "text": "#ffffff",
  "image": "background.jpg"
}
```

| Field | What it does |
|---|---|
| `name` | Shown when you turn the wheel to it |
| `style` | `modular` (time + battery + song), `analog` (hands) or `numerals` (one big number) |
| `background`, `accent`, `text` | Colors like `#ff6b35` |
| `image` | Optional picture in the same folder, fills the screen (480x360 looks best) |

3. Copy the folder to the player's `WaveOS/faces/` folder over USB.
4. Lock the player. Turn the wheel until your face shows up.

Bad files are skipped, so a mistake won't break the lock screen.

## Share it

Add your folder to `faces/` in this repo and open a pull request.
