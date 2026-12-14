WaveOS Photos app spec

A short build spec for the Photos app on the Innioasis Y1. The drawn screens are on the WaveOS Photos app ideas canvas (bottom row, "The mix").

Limits to respect

Screen 480x360 landscape, no touch. Android 4.2, MT6572, little memory.

Keep animations to simple slides and fades. No Ken Burns motion.

Look: near-black background with faint blue waves, round rounded cards in #1C1C1E, bold white text, gray #8E8E93 secondary text. Same status bar as other WaveOS screens.

Accents: teal #0FB5AE for Photos, red #FA2D48 for hearts, orange #FF9500 for zoom, green #34C759 for slideshow, blue #0A84FF for lock screen.

Screens

Photos home. Top row: Memories cards (one per month that has photos, newest first), titled like "July 2026" with a photo count and a green play button on the focused card. Below: ALBUMS, one tile per folder that holds pictures, with Favorites first. The focused item gets a white ring and grows a little.

Album grid. 5 photos across, rounded thumbnails. The focused one scales to about 1.14 with a white ring. Header shows the album name and count. Footer shows the photo's date and "7 of 248". A small red heart marks favorites.

Photo. Full screen, fitted to 480x360. The wheel goes to the next or previous photo with a quick slide.

Photo menu. A dark card over the dimmed photo with three rows: Zoom, Slideshow, Lock screen. The wheel picks, a tap chooses, Top closes it.

Zoom. The wheel zooms in and out (1x, 2x, 3x) like the Apple Watch crown. A middle tap jumps to the next part of the photo, going through a 3x3 grid of parts in reading order. Show a "2x" pill and a small corner map with a box for the visible part.

Slideshow. Plays the album, or the memory, from the current photo. About 4 seconds per photo with a crossfade. Thin progress bars at the top, title and date, and a chip with the song that is playing. Music keeps playing. Tapping a memory on Photos home starts its slideshow right away.

Lock screen. Makes the photo the lock-screen background (see below), then shows a short "Set as lock screen" toast.

Buttons

Button

Photos home and grid

Full photo

Wheel

Move through memories, albums or photos

Next / previous photo (in zoom: zoom in / out)

Middle tap

Open (a memory plays as a slideshow)

Open the menu (in zoom: jump to next part)

Middle hold

Heart the photo (Favorites)

Heart the photo

Top

Back: grid, then Photos home, then Home

Back: closes zoom, slideshow or menu first, then the grid

Left / Right / Bottom

Music: previous, next, play/pause

Same, on every screen

Key codes from the README: wheel right is KEYCODE_MEDIA_PAUSE, wheel left is KEYCODE_MEDIA_PLAY, middle is KEYCODE_ENTER, and a middle press over 280 ms arrives as KEYCODE_MENU under the Xposed module. Use that for hold. Holding on Photos home or on an album does nothing.

Where photos come from

There is no media database, so scan folders the same way the music library does. Take .jpg, .jpeg and .png files.

Each folder with pictures is an album, named after the folder.

Favorites is a list of file paths saved in the WaveOS folder, the same way song favorites are saved.

Memories group photos by month, using the photo's date (EXIF date if there is one, otherwise the file date).

Speed and memory

Never load a full photo for a thumbnail. Decode small with BitmapFactory.Options.inSampleSize and save thumbnails in a hidden cache folder so the next visit is fast.

Load only the thumbnails that are on screen plus one row each way, and recycle the rest.

For the full photo, decode at about screen size. For zoom, decode only the visible part with BitmapRegionDecoder.

Preload the next photo while the current one is showing, so the wheel feels quick.

Lock screen background

Use the watch-face system in FACES.md. Crop the photo to 480x360, save it as background.jpg in a face folder such as WaveOS/faces/my-photo/, and write a face.json with name "My photo", style "modular", and image "background.jpg". Setting a new photo replaces the old one in the same folder. If WaveOS remembers which face is chosen, make this face the chosen one.

Not in this version

Deleting, editing or sharing photos, and video playback.

