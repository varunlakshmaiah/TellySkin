<p align="center"><img src="docs/images/logo.svg" alt="TellySkin: open-source Android TV launcher" width="480"></p>

<p align="center"><b>A free, open-source home screen (launcher) for Android TV, Google TV and Fire TV that you can completely restyle.</b><br>
No ads, no account, no tracking. Built to stay fast on slow, low-memory TVs.</p>

<p align="center">
<a href="https://github.com/varunlakshmaiah/TellySkin/actions/workflows/ci.yml"><img src="https://github.com/varunlakshmaiah/TellySkin/actions/workflows/ci.yml/badge.svg" alt="Build"></a>
<a href="https://github.com/varunlakshmaiah/TellySkin/releases"><img src="https://img.shields.io/github/v/release/varunlakshmaiah/TellySkin?label=release" alt="Latest release"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/licence-Apache--2.0-blue" alt="Licence: Apache 2.0"></a>
<img src="https://img.shields.io/badge/Android%20TV-8.0%2B-3DDC84?logo=android&logoColor=white" alt="Android TV 8.0 or newer">
<img src="https://img.shields.io/badge/Fire%20TV-Fire%20OS%207%2B-FF9900" alt="Fire TV with Fire OS 7 or newer">
<img src="https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white" alt="Written in Kotlin">
<a href="CONTRIBUTING.md"><img src="https://img.shields.io/badge/themes-welcome-19D3B4" alt="Themes welcome"></a>
</p>

![Six TellySkin themes: Starlight, Peacock, Aurora, Eclipse, Deep Field and City Rain](docs/images/social.png)

**[Themes](themes/README.md)** · **[Install](#install)** · **[Fire TV](#fire-tv)** · **[Updates](#updates)** · **[Make a theme](CONTRIBUTING.md#share-a-theme)** · **[Questions](#questions)**

> **Early version.** So far TellySkin has run on one TCL Google TV, one Fire TV Stick 4K and an emulator. Other brands are untested, and [your report helps](docs/compatibility.md).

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
| **Wallpapers** | Themes can bring several, and you can send your own photos from your phone. Each theme keeps its own choice |
| **Screensaver** | Your theme, dark and calm, with a clock that moves to protect the screen |
| **Updates on the TV** | Settings > Updates finds a new version, shows what is new and installs it when you say so |
| **Shows from your apps** | Optional rows of films and shows, chosen by your own apps |
| **Switch back any time** | One setting returns to the TV's own home screen |

### Screenshots

| Abyss | Eclipse |
|---|---|
| ![Abyss, a TellySkin theme with a jellyfish in deep blue water](themes/abyss/preview.webp) | ![Eclipse, a TellySkin theme with a dark sun](themes/eclipse/preview.webp) |
| **Peacock** | **Black silk** |
| ![Peacock, a TellySkin theme with feathers](themes/peacock/preview.webp) | ![Black silk, a TellySkin theme with dark cloth](themes/black-silk/preview.webp) |

[See all themes](themes/README.md)

| Choose a theme | Remap the remote |
|---|---|
| ![Theme preview on Android TV](docs/images/choose-theme.webp) | ![Remote button remapping on Android TV](docs/images/remote-buttons.webp) |
| **Add a theme from a phone** | **Fonts** |
| ![Adding a theme with a QR code](docs/images/add-theme.webp) | ![Choosing a font](docs/images/fonts.webp) |
| **Updates** | **Wallpaper** |
| ![Settings showing a new version of TellySkin](docs/images/updates.webp) | ![Wallpaper settings of a theme](docs/images/wallpaper.webp) |
| **Screensaver** | |
| ![The screensaver of the Eclipse theme](docs/images/screensaver.webp) | |

### Light on your TV

Measured on a TCL Google TV with 2.4 GB of memory: 90 to 130 MB on the home screen depending on the theme, no late frames when moving between apps, and about 7 MB to install. Theme pictures leave memory when another app opens. On a Fire TV Stick 4K with 1.7 GB all ten built-in themes move smoothly too. [All measurements](docs/compatibility.md).

## Install

### What you need

| | Android TV and Google TV | Fire TV |
|---|---|---|
| System | Android 8.0 or newer | Fire OS 7 or newer. Not Vega OS |
| Memory | Tested with 2.4 GB | Tested with 1.7 GB |
| Free space | About 50 MB, more with many themes and photos | The same |
| Computer with [adb](https://developer.android.com/tools/adb) | For the first install only | For the first install and the Home button |
| Root | Not needed | Not needed |

### On Android TV and Google TV

1. Download `TellySkin.apk` from the [latest release](https://github.com/varunlakshmaiah/TellySkin/releases/latest).
2. Turn on developer options and network debugging on the TV, then install from a computer:

   ```bash
   adb connect YOUR_TV_ADDRESS
   adb install TellySkin.apk
   ```
3. Open TellySkin on the TV. A short setup helps with the look, the Home button and your remote.

### Fire TV

Tested on a Fire TV Stick 4K (2nd generation) with Fire OS 8.1. Other sticks, cubes and TVs with Fire OS 7 or 8 should work, but nobody has tried them yet. Fire OS 5 and 6 are too old. Newer devices with **Vega OS**, such as the Fire TV Stick 4K Select, cannot run Android apps at all.

1. On the TV open **Settings > My Fire TV > About** and press OK seven times on the name of your device. This opens the developer options.
2. In **Settings > My Fire TV > Developer options**, turn on **ADB debugging**. The address is under **About > Network**.
3. Install from a computer, and say yes to the question on the TV:

   ```bash
   adb connect YOUR_FIRE_TV_ADDRESS
   adb install TellySkin.apk
   ```
4. Fire OS has no screen to turn on the service that lets Home open TellySkin, so turn it on from the computer. This replaces any other accessibility service that is on, such as a button mapper:

   ```bash
   adb shell settings put secure enabled_accessibility_services io.github.tellyskin/io.github.tellyskin.remote.ButtonService
   adb shell settings put secure accessibility_enabled 1
   ```
5. Open TellySkin from your apps and choose it in **Settings > Home screen**.
6. Turn ADB debugging off again if you do not need it.

| On Fire TV | |
|---|---|
| Themes, fonts, wallpapers, shows from apps, updates | Work |
| Home button | Works. Amazon's home screen shows for a moment first, because Fire OS opens it before any app sees the button |
| After a restart | TellySkin opens by itself about 2 seconds after Amazon's home screen |
| Home while Amazon's home screen is open | Stays there. Open TellySkin from your apps |
| Inputs button | Not shown on a stick, which has no inputs. A Fire TV television with HDMI sockets or an antenna keeps it |
| Other remapped buttons, cameras | Not tried yet |

More details are in [compatibility](docs/compatibility.md#notes-for-fire-tv).

### Updates

TellySkin updates itself from the [releases](https://github.com/varunlakshmaiah/TellySkin/releases) on this page. You need a computer only for the first install.

1. Open **Settings > Updates** on the TV. It also looks by itself once a day, which you can switch off, and tells you when there is a new version.
2. The first time, choose **Allow updates** and turn on TellySkin. On Fire TV this is under **Developer options > Install unknown apps**.
3. Choose **Update**. Android asks once more, installs it, and your settings, themes and cameras stay.

The TV compares each download with the checksum on GitHub, and Android refuses an app that is not signed with the same key. A copy you built yourself has another key, so it cannot update to a release.

### More themes

Download a `.tvtheme` file from the same release. On the TV open **Settings > Theme > Add a theme** and scan the code with your phone.

## Privacy and permissions

TellySkin has no ads, analytics or accounts, and sends nothing about you to anyone. Looking for updates asks GitHub for the newest version. Like every website, GitHub sees your internet address then.

| Permission | Why | When |
|---|---|---|
| Network | Taking a theme from your phone, cameras on your network, pictures of shows, and updates | While you use them. The look for a new version once a day can be switched off |
| Install apps | Updating TellySkin itself | Off until you allow it. Android asks before every update |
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
A free, open-source launcher that replaces the home screen on Android TV, Google TV and Fire TV. Its themes change the whole layout, not just the wallpaper.

**Does it remove ads from the Google TV or Fire TV home screen?**
TellySkin has no ads or sponsored rows. It does not change Google's or Amazon's home screen. It is shown in its place.

**Will it work on my TV?**
It is made for any Android TV with Android 8.0 or newer, and for Fire TV with Fire OS 7 or newer. So far it has been tested on a TCL Google TV, a Fire TV Stick 4K and an Android 15 emulator. See [compatibility](docs/compatibility.md).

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

TellySkin is independent. Android TV and Google TV are trademarks of Google LLC. Fire TV, Fire OS and Vega OS are trademarks of Amazon.com, Inc. or its affiliates. TCL, TP-Link and VIGI belong to their owners, who have no part in this project.
