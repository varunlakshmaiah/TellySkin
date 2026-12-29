# The screensaver

TellySkin has its own screensaver: the theme's pictures, dark and slowly moving, and a clock that changes place every minute. Choose it in Settings > Screensaver. "See it now" shows it without changing anything on the TV.

Tried on an Android 15 emulator. On a TCL TV only its preview was tried so far.

## Once, from a computer
Many TVs have no menu for choosing a screensaver. Then TellySkin needs this permission to change it:

```bash
adb shell pm grant io.github.tellyskin android.permission.WRITE_SECURE_SETTINGS
```

TellySkin uses it only for the two screensaver settings. To take it back, use `pm revoke` with the same words.

## Good to know
- "The TV's own" puts back the screensaver the TV had before. A factory reset clears the choice.
- When it starts is the TV's own setting. Newer Google TVs wait at least 6 minutes. Video apps normally hold it off.
- TCL TVs can stop apps from starting by themselves. If the screensaver stays away, allow Auto-start for TellySkin in the TV's safety app. On Android 13 and older this may also do it: `adb shell appops set io.github.tellyskin APP_AUTO_START allow`.
- With "Off", the TV may go to sleep instead.
- On slow TVs, and with animations turned off, only the clock moves.
