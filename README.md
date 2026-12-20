# Prince of Persia: The Forgotten Sands, native on budget Android phones

<img src="recomp/source/android/app/res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="App icon">

**English** · [Español](README.es.md) · [website](https://icleyvin.github.io/ForgottenSands/) · [download](https://github.com/iCleyvin/ForgottenSands/releases/latest)

A native Android port for budget phones with a Mali GPU and Vulkan 1.1. No emulator. Unofficial: Prince of Persia is a
trademark of Ubisoft Entertainment, which has nothing to do with this project.

**You need your own Xbox 360 disc.** Nothing of the game is in this repository: no data, no executable, no translated code.
The app carries the game's program translated for phones; without the files of your disc it does nothing.

Test device: Tecno Pova 5 (Helio G99, Mali-G57 MC2, 8 GB, Android 14), streamed to a Wii U GamePad at 854x480.

## Made for budget phones

We tune this on a budget phone, not on a flagship: a Helio G99 with a two-core Mali-G57. The heaviest scene we know went
from about 15 to 27 fps **with every effect left on**. We got there by removing wasted work, and the
speed changes are listed below with the fps each one gave on that phone.

**Have a Mali phone? Try it and [tell us how it runs](https://github.com/iCleyvin/ForgottenSands/issues/new/choose), good or bad.** We have only tested one
phone, so every report helps.

## Install

You need an Android phone, your own Xbox 360 disc image (`.iso`) and about 15 minutes. No technical knowledge needed.

**[port.cleyvin.dev](https://port.cleyvin.dev/#forgotten-sands) walks you through all of it**, in English or Spanish. These are the same steps:

1. **Install the app.** On the phone, download `ForgottenSands-Mali.apk` from the [latest release](https://github.com/iCleyvin/ForgottenSands/releases/latest)
   and open it. Android warns that it is not from the Play Store: tap **Settings**, turn on **Allow from this source** and go back.
2. **Prepare your copy.** Open [port.cleyvin.dev](https://port.cleyvin.dev/#forgotten-sands) on Windows, Linux, Mac or the phone itself and load your
   `.iso`. It checks that it is the right disc and saves **`ForgottenSands.iso`**. Nothing is uploaded: it all happens on your device.
3. **Put it on the phone**, in this folder (skip this if you did step 2 on the phone):

   ```
   Internal storage/Download/ForgottenSands.iso
   ```

   With a USB cable: unlock the phone, tap the USB notification and choose **File transfer**. The phone then shows up in
   *This PC* on Windows, or in the file manager on Linux.
4. **Open Forgotten Sands Mali**, tap **Choose the file** and pick `ForgottenSands.iso`. It takes a few minutes, only once.
   Tap **Play**. You can now delete `ForgottenSands.iso`.

| It needs | |
|---|---|
| Android | 11 or newer |
| Processor | 64-bit, from about 2018 on (ARMv8.2) |
| Graphics | Vulkan 1.1. Made for Mali; other GPUs are not tested |
| Memory | Tested with 8 GB. Less may not be enough |
| Free space | 10 GB while installing, 5 GB afterwards |

**If it runs slowly**, go to **Settings**, **Resolution** and choose the one that ends in "for budget phones".
Budget phones start with it already.

**The game starts in your phone's language** if the disc has it (English, Spanish, French, German, Italian or Dutch). Change it in **Settings**, **Language of the game**.

### Playing on the phone

- **On the screen**: the touch buttons appear by themselves and hide while you use a controller. Android's back gesture pauses the game.
- **With a Bluetooth or USB controller**: connect it whenever you like, also in the middle of the game. The button pictures follow it.
  Checked with the Xbox One and PlayStation 4 models, emulated over Bluetooth; tell us about yours.
- **Wide screens**: the picture fills the screen and shows more of the scene at both sides. Videos keep their 16:9 shape.
  For the console's picture, with bars, go to **Settings**, **Picture**.
- **Resolution**: **Settings** offers your screen's own size, then lighter ones in the same shape. The screen's own is the
  heaviest: about 10 frames per second on our Helio G99, where 1092x480 gives the same as the console's 16:9 picture.

**If something fails**, [tell us here](https://github.com/iCleyvin/ForgottenSands/issues/new/choose). Uninstalling the app deletes the game and your saves.

<details>
<summary>Without the single file: copying the game's folder by cable</summary>

The page can also save a folder called `game` (in "Another way to save it"; needs Chrome, Edge or another Chromium browser).
Open the app once, then copy the whole folder to:

```
Internal storage/Android/data/dev.cleyvin.forgottensands/files/game
```

Some phones do not let you into `Android/data`, not even by cable. The single file works on all of them.
</details>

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
