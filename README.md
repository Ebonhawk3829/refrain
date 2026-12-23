<p align="center">
  <img src="app/src/main/res/drawable-nodpi/logo.png" alt="" width="160">
</p>

<h1 align="center">Refrain</h1>

A lightweight, offline music player for Android. Point it at a folder of
music and it plays a never-ending shuffle. There are no accounts, no
streaming and no library management: just the folder and the shuffle.

## The shuffle

Most shuffles pick tracks at random from the whole library, so long albums
crowd out short ones, and some songs come up again and again while others
are rarely heard. Refrain shuffles in two steps:

1. **Pick an album.** Each folder of music counts as an album. Longer albums
   come up more often than short ones, but not in proportion to their
   length, so a single or an EP still gets its turn alongside a box set.
2. **Pick the track you've heard least** from that album. If several are
   tied, one of them is chosen at random.

So you work through every track on an album before any of them repeat, and
over time the whole library gets played evenly. Refrain counts a play when a
track starts, so a track you skip counts as heard. Play counts stay on your
phone.

## Using it

Install the APK from [Releases](../../releases). Refrain needs Android 12 or
later.

1. Choose the folder your music is in.
2. Press Start.

After that you can control it from your headphones, Bluetooth device or
notification. Next always picks a new track from the shuffle. Refrain
remembers the track you were on and how far in, so pressing play carries on
from there, even after you press Stop or the app has been closed.

Refrain plays the audio formats
[ExoPlayer](https://developer.android.com/media/media3/exoplayer) handles on
its own: MP3, FLAC, AAC (`.aac` and `.m4a`), Ogg (Vorbis, Opus and FLAC),
WAV, Matroska audio (`.mka`) and AMR. ALAC and AC-3 files are picked up too,
but whether they play depends on your phone having a decoder for them, and
many phones can't decode AC-3.

A file that can't be played still counts toward the library. When the
shuffle picks it, Refrain skips to the next track. The attempt counts as a
play, so the shuffle picks that file less and less often.

Titles and artwork come from each file's tags. When a file has no embedded
artwork, Refrain uses a cover image such as `cover.jpg` or `folder.jpg` in
the same folder. The library rescans each time you open the app, or when
you tap Rescan.
