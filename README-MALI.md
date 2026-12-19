# Forgotten Sands on Mali

A fork of [retrogameworld/ForgottenSands](https://github.com/retrogameworld/ForgottenSands) (Android port 1.4.8) that
starts on Mali GPUs with Vulkan 1.1. All the hard work, the recompilation and the port, is theirs; this fork only adds
what our phone needed. Unofficial, not affiliated with Ubisoft.

**You need your own Xbox 360 disc.** Nothing of the game is in this repository: no data, no executable, no translated code.

Test device: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), streamed to a Wii U GamePad at 854x480.

## Status

It starts, plays, saves and continues, with sound and a controller. It is **slow: about 15 fps** at 854x480 and 12.5 at
1138x640, standing in the first playable scene. We only tested the beginning of the game.

## What we changed, and why

| Problem on the Mali-G57 | Change |
|---|---|
| The app stops: no `VK_EXT_robustness2` | Optional now; unused vertex streams read a buffer of zeros |
| Crash creating the pipeline layout: at most 4 descriptor sets, the port used 5 | 3 sets: the texture heap was bound three times, once is enough |
| Crash: Android's loader gives the Vulkan 1.2 name of a function that the 1.1 driver does not have | The extension's function is taken from the device |
| No BC (DXT) textures | Unpacked to RGBA8 on upload. Same picture, 4 to 8 times the texture memory |
| The start menu does not fit in 480 lines | Title on the left, buttons on the right |
| Sizes below 720 lines were ignored | A fixed smaller size is used as it is |

Each one is decided by what the GPU reports, never by the name of the phone, and is its own commit.

## What we measured

Same scene, standing still, graphics at full quality, phone not throttling:

| Size | fps | GPU |
|---|---|---|
| 1138x640 | 12.5 | 91 % at 1100 MHz |
| 854x480 | 15.4 | 83 % at 1100 MHz |

The GPU is the limit, and 44 % fewer pixels only give 23 % more fps, so a lower resolution is not the answer. Next:
find which passes cost the most, compressed ASTC textures instead of RGBA8, and PGO at the end.

## Building

On Linux: [LINUX.md](recomp/source/android/linux/LINUX.md). On Windows: [BUILDING.md](recomp/BUILDING.md).
License: GPL-3.0, as the original.
