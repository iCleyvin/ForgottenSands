# Prince of Persia: The Forgotten Sands, native Android port for budget phones (Mali)

<img src="recomp/source/android/app/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="App icon">

**English** · [Español](README.es.md) · [website](https://icleyvin.github.io/ForgottenSands/) · [download](https://github.com/iCleyvin/ForgottenSands/releases/latest)

A native Android port for budget phones with a Mali GPU and Vulkan 1.1. No emulator. It is a fork of the port by
[retrogameworld](https://github.com/retrogameworld/ForgottenSands), which came first; if your phone does not have a Mali GPU,
try that one first. Unofficial: Prince of Persia is a trademark of Ubisoft Entertainment, which has nothing to do with this project.

**You need your own Xbox 360 disc.** Nothing of the game is in this repository: no data, no executable, no translated code.
The app carries the game's program translated for phones; without the files of your disc it does nothing.

Test device: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), streamed to a Wii U GamePad at 854x480.

## Made for budget phones

We tune this on a budget phone, not on a flagship: a Helio G99 with a two-core Mali-G57. The heaviest scene we know went
from about 15 to 27 fps **with every effect left on**. We got there by removing wasted work, and the
speed changes are listed below with the fps each one gave on that phone.

### Tested phones

| Phone | Chip and GPU | Android | Resolution | How it runs | Tested by |
|---|---|---|---|---|---|
| Tecno Pova 5 | Helio G99, Mali-G57 MC2 | 14 | 854x480 | 21 to 35 fps depending on the place | us |
| POCO X6 Pro | Dimensity 8300 Ultra, Mali-G615 | 16 | 2001x900 | about 50 fps in the first minutes | us |
| Infinix GT 20 Pro | Dimensity 8200 Ultimate, Mali-G610 MC6 | 16 | 900p | 30 fps, plays well; a little slower in heavy areas | a player ([#17](https://github.com/iCleyvin/ForgottenSands/issues/17)) |

**Have a Mali phone? Try it and [tell us how it runs](https://github.com/iCleyvin/ForgottenSands/issues/new/choose), good or bad.** Every report
goes in this table and helps us fix the next phone.

## Install

You need an Android phone and your own Xbox 360 disc of the game: its image (`.iso`), a `.zip` with that image, or a folder
with the files of the disc (`default.xex` and the rest). No technical knowledge needed.

1. **Install the app.** On the phone, download `ForgottenSands-Mali.apk` from the [latest release](https://github.com/iCleyvin/ForgottenSands/releases/latest)
   and open it. Android warns that it is not from the Play Store: tap **Settings**, turn on **Allow from this source** and go back.
2. **Copy your game to the phone**, to the `Download` folder. With a USB cable: unlock the phone, tap the USB notification
   and choose **File transfer**. The phone then shows up in *This PC* on Windows, or in the file manager on Linux. A ZIP is read as it
   is, without extracting it; a 7z or RAR has to be extracted first (the app says so if you pick one).
3. **Open Forgotten Sands Mali**, choose the language, tap **Choose a file** and pick your `.iso` or `.zip` (or **Choose a folder**
   for the files of the disc). The app checks that it is the right disc and copies only what it takes to play in that language.
   It takes a few minutes, only once. If something is wrong, the app tells you what and which file, never just "failed".
4. **Tap Play.** You can now delete your copy from `Download`.

| It needs | |
|---|---|
| Android | 11 or newer |
| Processor | 64-bit, from about 2018 on (ARMv8.2) |
| Graphics | Vulkan 1.1. Made for Mali; other GPUs are not tested |
| Memory | Tested with 8 GB. Less may not be enough |
| Free space | 13 GB while installing, with your copy; 5 GB afterwards |

**If it runs slowly**, go to **Settings**, **Resolution** and choose the one that ends in "for budget phones".
Budget phones start with it already.

**Languages**: English, Spanish, French, German, Italian and Dutch. To have one more, go to **Settings**,
**Add another language**, and choose your copy again. A game already started keeps its voices; change them in the game's main
menu, under **Options**, **Voice Language**.

### Playing on the phone

- **On the screen**: the touch buttons appear by themselves and hide while you use a controller. Android's back gesture pauses the game.
- **With a Bluetooth or USB controller**: connect it whenever you like, also in the middle of the game. The button pictures follow it.
  Checked with the Xbox One and PlayStation 4 models, emulated over Bluetooth; tell us about yours.
- **Wide screens**: the picture fills the screen and shows more of the scene at both sides. Videos keep their 16:9 shape.
  For the console's picture, with bars, go to **Settings**, **Picture**.
- **Resolution**: **Settings** offers your screen's own size, then lighter ones in the same shape. The screen's own is the
  heaviest: about 10 frames per second on our Helio G99, where 1092x480 gives the same as the console's 16:9 picture.
- **Performance meter**: off at first. **Settings** has three designs: **FPS only**, **Line** (across the screen) or **Box** (with the graph).
  The last two also show the average, the slowest frame of each second (ms), the GPU, the CPU the game uses, and the
  battery's temperature and power. Drawing it has a cost: the line
  takes about 1 fps of 28 on our phone.
- **Meter position**: put the meter in any of nine places, or choose **Where I put it** and drag it with your finger (or the
  D-pad) on a screen like the game's. The line goes at the top, at the bottom or at the height you drag it to. It never
  takes a touch from the game, and it moves aside from the touch buttons.

**If something fails**, [tell us here](https://github.com/iCleyvin/ForgottenSands/issues/new/choose). Uninstalling the app deletes the game and your saves.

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

On Linux, step by step: [BUILDING.md](recomp/BUILDING.md).

## Credits and license

We started from the Android port 1.4.8 of [retrogameworld/ForgottenSands](https://github.com/retrogameworld/ForgottenSands):
the recompilation of the game and the first port are their work. This repository holds only the Android app for Mali.

License: [GPL-3.0](LICENSE), as the original. Other components: [THIRD_PARTY.md](recomp/THIRD_PARTY.md). The icon is a
character of our own, modelled in Blender; it uses no art from the game.
