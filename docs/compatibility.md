# Which TVs work

| Device | Android | Home button | Changed buttons | Themes | Tested version |
|---|---|---|---|---|---|
| TCL Smart TV Pro (Google TV), 2.4 GB | 12 | Yes, with the button service. Google's home shows first after a restart | Yes | Yes | 0.1 |
| Android emulator, 1080p | 15 | Yes, also after a restart | Yes | Yes | 0.1.0 |

Something else? Please [tell us how it went](https://github.com/varunlakshmaiah/TellySkin/issues/new/choose).

## Memory and smoothness

Measured on the TCL on 29 December 2026 with a debug build, moving one app at a time and then holding the arrow button down. The app had been running for a while and had shown many themes. Just after it starts, it uses less.

| Theme | Memory | Late frames, one press at a time |
|---|---|---|
| Stage | 90 MB | 0 of 144 |
| Aurora, Black silk, Starlight | 91 MB | 0 of 358 |
| Dot Matrix, Ribbons (then called Silk) | 92 MB | 0 of 332 |
| City Rain | 93 MB | 0 of 171 |
| Deep Field, High Ridge | 97 MB | 0 of 184 |
| Eclipse | 99 MB | 0 of 178 |
| Horizon | 101 MB | 0 of 64 |
| Peacock | 109 MB | 0 of 161 |
| Abyss | 99 to 129 MB | 0 of 359 |

Late means more than 25 ms after the frame before it. With the arrow held down, four themes had one or two longer gaps. Changing the theme 21 times in a row added 7 MB and left no old screens behind.

## Notes for TCL

- Google's launcher has a higher rank there, so Android's own "Default home app" screen cannot choose TellySkin. Settings > Home screen uses the button service instead.
- TCL stops new apps from starting by themselves. Allow Auto-start for TellySkin in the TV's safety app, or from a computer: `adb shell appops set io.github.tellyskin APP_AUTO_START allow`.

## Not tested yet

- Android 8 to 11, TVs with 1 GB of memory, and other brands.
- On a real TV: Shows, and the screensaver starting by itself. Its preview works.
- Cameras with a real recorder. They were tried on the emulator with a pretend one that sends H.264 video, and with a pretend two-lens ONVIF camera. No real ONVIF camera of another brand has been tried yet.
