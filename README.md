<p align="center"><img src="docs/images/logo.svg" alt="TellySkin: open-source Android TV launcher" width="480"></p>

<p align="center"><b>A free, open-source home screen (launcher) for Android TV and Google TV that you can completely restyle.</b><br>
No ads, no account, no tracking. Built to stay fast on slow, low-memory TVs.</p>

<p align="center">
<a href="https://github.com/varunlakshmaiah/TellySkin/actions/workflows/ci.yml"><img src="https://github.com/varunlakshmaiah/TellySkin/actions/workflows/ci.yml/badge.svg" alt="Build"></a>
<a href="https://github.com/varunlakshmaiah/TellySkin/releases"><img src="https://img.shields.io/github/v/release/varunlakshmaiah/TellySkin?label=release" alt="Latest release"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/licence-Apache--2.0-blue" alt="Licence: Apache 2.0"></a>
<img src="https://img.shields.io/badge/Android%20TV-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android TV 8.0 or newer">
<img src="https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white" alt="Written in Kotlin">
<a href="CONTRIBUTING.md"><img src="https://img.shields.io/badge/themes-welcome-19D3B4" alt="Themes welcome"></a>
</p>

![Six TellySkin themes: Starlight, Peacock, Aurora, Eclipse, Deep Field and City Rain](docs/images/social.png)

**[Themes](themes/README.md)** · **[Install](#install)** · **[Make a theme](CONTRIBUTING.md#share-a-theme)** · **[Questions](#questions)**

> **Early version.** So far TellySkin has run on one TCL Google TV and an emulator. Other brands are untested, and [your report helps](docs/compatibility.md).

## Why this project exists

The home screen is the first thing everyone in the house sees, and on most TVs you cannot change it. It fills up with ads and suggestions, hides the things you use, and gets slower every year.

Other launchers let you change the wallpaper. In TellySkin a **theme changes the whole screen**: where the apps are, how they move, the clock, the light and the lettering. A theme is one small file that anyone can make and share, with no program code inside.

What we hold on to:

1. **Themes first.** Your TV should look the way you want.
2. **Fast on slow TVs.** Memory and old processors come before effects.
3. **Still a TV.** Live TV, HDMI inputs, picture and sound stay one press away.
4. **For every age.** Large, plain, and easy with a normal remote.
5. **No bloat.** If a feature slows the home screen, it stays out.

## Features

| | |
|---|---|
| **Themes** | Ten built in, [three more here](themes/README.md). See each one full screen with your own apps before you choose |
| **Any app works** | Apps without TV artwork get a tile in their own colour. Nothing to configure |
| **Send a theme from your phone** | Scan a QR code on the TV. It works on your own Wi-Fi, with no cloud |
| **Remap the remote** | Press a button and choose what it does: open an app, inputs, all apps, or a camera |
| **Security cameras** | Live pictures from TP-Link VIGI and Tapo, and from other brands that speak ONVIF. Add several recorders and cameras, give each camera a name, see up to six at once with MultiCam, and choose what the Cameras icon opens. Cameras that work only through their maker's cloud cannot be added |
| **Fourteen fonts** | Any font with any theme |
| **Wallpapers** | Themes can bring several, and you can add your own photos to almost any theme |
| **Screensaver** | Your theme, dark and calm, with a clock that moves to protect the screen |
| **Shows from your apps** | Optional rows of films and shows, chosen by your own apps |
| **Switch back any time** | One setting returns to the TV's own home screen |

| Choose a theme | Remap the remote |
|---|---|
| ![Theme preview on Android TV](docs/images/choose-theme.webp) | ![Remote button remapping on Android TV](docs/images/remote-buttons.webp) |
| **Add a theme from a phone** | **Fonts** |
| ![Adding a theme with a QR code](docs/images/add-theme.webp) | ![Choosing a font](docs/images/fonts.webp) |

### Light on your TV

Measured on a TCL Google TV with 2.4 GB of memory: 90 to 130 MB on the home screen depending on the theme, no late frames when moving between apps, and about 7 MB to install. Theme pictures leave memory when another app opens. [All measurements](docs/compatibility.md).

## Install

You need Android TV or Google TV with Android 8.0 or newer.

1. Download `TellySkin.apk` from the [latest release](https://github.com/varunlakshmaiah/TellySkin/releases). If there is none yet, [build it yourself](#build-it-yourself).
2. Turn on developer options and network debugging on the TV, then install from a computer:

   ```bash
   adb connect YOUR_TV_ADDRESS
   adb install TellySkin.apk
   ```
3. Open TellySkin on the TV. A short setup helps with the look, the Home button and your remote.

**Add more themes:** download a `.tvtheme` file from the same release. On the TV open **Settings > Theme > Add a theme** and scan the code with your phone.

## Privacy and permissions

TellySkin has no ads, analytics or accounts, and sends nothing about you to anyone.

| Permission | Why | When |
|---|---|---|
| Network | Taking a theme from your phone, cameras on your network, and pictures of shows | Only while you use them |
| Accessibility service | Catches the remote buttons you changed and, on Fire TV, sees when Amazon's home screen opens. It cannot read the screen | Off until you turn it on |
| Read TV listings | Rows of shows from your apps | Asked only if you turn Shows on |
| Write secure settings | Changing the TV's screensaver | Only if you give it from a computer |

Camera logins are encrypted on the TV. See [SECURITY.md](SECURITY.md).

## Build it yourself

You need JDK 21 and the Android SDK.

```bash
git clone https://github.com/varunlakshmaiah/TellySkin.git
cd TellySkin
./gradlew assembleDebug                # app/build/outputs/apk/debug/app-debug.apk
python3 tools/themes.py pack           # dist/*.tvtheme
```

| Folder | What is in it |
|---|---|
| [`app/`](app) | The Android TV app, in Kotlin with Android's own views |
| [`themes/`](themes) | The theme library. Ten of them come with the app |
| [`tools/`](tools) | Checks and packs themes |
| [`docs/`](docs) | [Theme format](docs/theme-format.md), [compatibility](docs/compatibility.md), [screensaver](docs/screensaver.md) |

## Questions

**What is TellySkin?**
A free, open-source launcher that replaces the home screen on Android TV and Google TV. Its themes change the whole layout, not just the wallpaper.

**Does it remove ads from the Google TV home screen?**
TellySkin has no ads or sponsored rows. It does not change Google's home screen. It is shown in its place.

**Will it work on my TV?**
It is made for any Android TV with Android 8.0 or newer. So far it has been tested on a TCL Google TV and an Android 15 emulator. See [compatibility](docs/compatibility.md).

**Why does Google's home screen show first after a restart?**
Some brands, such as TCL, always start their own first. Press Home once and TellySkin opens.

**Does it need root?**
No.

**Can a theme harm my TV?**
A theme holds pictures and settings, never program code or links. The app checks every file before using it.

**Can I go back?**
Yes. Settings > Home screen, or uninstall TellySkin.

## Contribute

New themes, reports from other TVs, translations and fixes are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md).

## Licence

Code: [Apache 2.0](LICENSE). Each theme names its own licence and picture credits. Fonts: SIL Open Font License. See [NOTICE](NOTICE).

TellySkin is independent. Android TV and Google TV are trademarks of Google LLC. TCL, TP-Link and VIGI belong to their owners, who have no part in this project.
