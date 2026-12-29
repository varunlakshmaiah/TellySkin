# Which TVs work

| Device | Android | Home button | Changed buttons | Themes | Tested version |
|---|---|---|---|---|---|
| TCL Smart TV Pro (Google TV), 2.4 GB | 12 | Yes, with the button service. Google's home shows first after a restart | Yes | Yes | 0.1 |
| Android emulator, 1080p | 15 | Yes, also after a restart | Yes | Yes | 0.1.0 |

Something else? Please [tell us how it went](https://github.com/varunlakshmaiah/TellySkin/issues/new/choose).

## Memory

Home screen on the TCL, as the TV reports it. Debug build, version 0.1, with test themes for each layout.

| Layout | Memory |
|---|---|
| Built-in Black silk (`title`) | 60 MB |
| Built-in Horizon (`row`) | 70 MB |
| `list` | 74 MB |
| `grid` | 79 MB |
| `scale` with a moving light | 83 MB |
| `hanging` with particles | 85 MB |
| `wheel` with particles | 96 MB |

In these tests no frame was late when moving one app at a time, except 1 of 181 with Black silk. Some TVs leave part of the theme pictures out of this number, 9 MB for each full-screen picture.

## Notes for TCL

- Google's launcher has a higher rank there, so Android's own "Default home app" screen cannot choose TellySkin. Settings > Home screen uses the button service instead.
- TCL stops new apps from starting by themselves. Allow Auto-start for TellySkin in the TV's safety app, or from a computer: `adb shell appops set io.github.tellyskin APP_AUTO_START allow`.

## Not tested yet

- Android 8 to 11, TVs with 1 GB of memory, and other brands.
- On a real TV: the eleven themes of the library, the screensaver, and Shows. The themes and the screensaver were tried on the emulator.
- Cameras with a real recorder. They were tried on the emulator with a pretend one that sends H.264 video.
