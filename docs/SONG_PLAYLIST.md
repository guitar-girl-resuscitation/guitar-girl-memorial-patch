# Song playlist

Holding the shuffle icon on the music bar for half a second opens a screen where two or more unlocked
songs become that channel's playlist. A short tap still only shuffles.

- While a playlist is set, the stock ALL mode plays it in order and the stock shuffle mode plays every
  song once before repeating any. "1" still repeats one song. The power-saving screen's next and
  previous buttons follow it too.
- The title box shows the number of songs, and the lit icon carries a small note.
- Each song has a seven-second preview. The current song fades out, waits, and goes on from the same place.
- **Play playlist** always starts the list over. **Clear** returns to all songs. Nothing changes before
  either is pressed.
- With no playlist, the icon beats twice beside a short label every one to two minutes, only on a clear
  home screen with at least two unlocked songs.
- A one-time tutorial runs in channel 1 once five songs are unlocked there. It ends when the icon is held,
  on SKIP, or after 45 seconds, and is tried again later when another screen interrupts it.

## How it works

`playlist.cpp` runs from `UICamera.Update`. It replaces the results of the three stock song pickers (next,
previous, random) for the channel that has a playlist, and nothing else: selecting a song, its rewards and
the encore bonus stay on the stock path. `playlist_rules.hpp` holds the order rules and has host tests.

`song_preview.cpp` asks the channel's own music controller to load a clip, takes that clip before the
controller plays it, and plays it on a separate `AudioSource`. The current song keeps its clip and is held
in place while muted, so it is never reported as finished.

The screen is an Android dialog (`PlaylistPanel.java`). Its words, and ours in the game, come from
`localization/panel.json`. The tutorial uses the client's own pop-up and panel, resolved by path at run
time; no game text or image is stored here.

Saved per account in PlayerPrefs: `ggfm_playlist_1`, `ggfm_playlist_2` (song ids, comma separated) and
`ggfm_playlist_lesson` (the tutorial was seen). There is no server or policy change.

## Client functions are pinned by digest

The client functions are listed under `il2cppDigests` in `compatibility/8.0.0.json` with the SHA-256 of
their first 16 bytes rather than the bytes themselves. `generate_hook_targets.py` merges them into the same
tables as the quoted entries, and the runtime refuses a mismatch in the same way. Patcher ignores the
section; it already checks the whole library against its SHA-256.

ARMv7 declares none of these functions, so the feature is absent there and everything else is unchanged.
