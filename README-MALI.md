# Forgotten Sands on Mali

<img src="recomp/source/android/app/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="App icon">

[Español](README-MALI.es.md)

A fork of [retrogameworld/ForgottenSands](https://github.com/retrogameworld/ForgottenSands) (Android port 1.4.8) that
starts, and plays well, on Mali GPUs with Vulkan 1.1. All the hard work, the recompilation and the port, is theirs; this fork only adds
what our phone needed. Unofficial, not affiliated with Ubisoft.

**You need your own Xbox 360 disc.** Nothing of the game is in this repository: no data, no executable, no translated code.

Test device: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), streamed to a Wii U GamePad at 854x480.

## Made for budget phones

We tune this on a budget phone, not on a flagship: a Helio G99 with a two-core Mali-G57. The heaviest scene we know went
from about 15 to 27 fps **with every effect left on**. We got there by removing wasted work, and the
speed changes are listed below with the fps each one gave on that phone.

**Have a Mali phone? Try it and [tell us how it runs](https://github.com/iCleyvin/ForgottenSands/issues/new/choose), good or bad.** We have only tested one
phone, so every report helps. You need to build it yourself, with your own disc (see [Building](#building)).

## Status

It starts, plays, saves and continues, with sound and a controller, at 854x480 with every effect on. There is no frame
rate limit by default: from a later save we see 25 to 35 fps depending on the place. The table was measured with a cap
of 30, on the phone, warm:

| Place | fps |
|---|---|
| First playable scene, standing still (the heaviest spot we know) | 27 average, 23 in the worst second |
| First fight | 24 to 26 average, 20 to 23 in the worst second |
| Most other places of the first area | 30 |

It started at about 15 fps. The longest session so far is 37 minutes.

Known problems:

- That session ended in a crash: the game freed a block of its own memory that was already damaged. Such a free is now
  left out and written to the log (`[heap]`). We do not know yet what damages it, and have not repeated a long session.
- The first time an effect appears, the game can stop for up to 0.8 s while its pipelines are made. Not on later visits.
- In a very large battle the sound can cut out. The decoder no longer holds its lock for every voice, but we have not
  measured that battle again.

## What we changed to make it start

| Problem on the Mali-G57 | Change |
|---|---|
| The app stops: no `VK_EXT_robustness2` | Optional now; unused vertex streams read a buffer of zeros |
| Crash creating the pipeline layout: at most 4 descriptor sets, the port used 5 | The texture heap was bound three times, once is enough |
| Crash: Android's loader gives the Vulkan 1.2 name of a function that the 1.1 driver does not have | The extension's function is taken from the device |
| No BC (DXT) textures | Unpacked to RGBA8 on upload. Same picture, 4 to 8 times the texture memory |
| The start menu does not fit in 480 lines | Title on the left, buttons on the right |
| Sizes below 720 lines were ignored | A fixed smaller size is used as it is |

## What we changed to make it playable

Frames per second are for the first scene, in the order we did them.

| Change | fps |
|---|---|
| Shader constants in uniform blocks instead of a storage buffer | 16.8 to 18.1 |
| The textures' mip levels are read (their address was not converted, so there were none) | 20.0 |
| The present thread is no longer created again for every frame | 22.8 |
| The game's registers live in local variables, since every memory access is atomic | 23.7 |
| Profile-guided build; separate rings for meshes and device snapshots; narrower barriers | 25.7 |
| Only the constants a shader reads are converted: 0.9 KB instead of 3.4 KB per draw | 26.8 |
| Whole-target clears become the load operation of the next pass: 97 to 71 passes and copies in the first fight | 27.3 |

Fixes that are not about speed, and may help other GPUs too:

- Render passes declare that they depend on the attachment writes of the passes before them. Once the barriers were
  narrower, the whole world was missing in single frames without it.
- A shadow cascade that comes late keeps the previous frame's picture instead of an empty one.
- The XMA decoder runs out of contexts less easily, so the sound no longer disappears.

Most decisions depend on what the GPU reports, never on the name of the phone.

## Building

On Linux: [LINUX.md](recomp/source/android/linux/LINUX.md). On Windows: [BUILDING.md](recomp/BUILDING.md).
License: GPL-3.0, as the original. The icon is a character of our own, modelled in
Blender; it uses no art from the game.
