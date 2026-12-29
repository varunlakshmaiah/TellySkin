# For maintainers

## GitHub page

```bash
gh repo edit varunlakshmaiah/TellySkin \
  --description "Free, open-source Android TV and Google TV launcher. Themes that change the whole home screen, remote button remapping, RTSP cameras, screensaver. No ads, light on slow TVs." \
  --add-topic android-tv,androidtv,google-tv,android-tv-launcher,tv-launcher,launcher,home-screen,custom-launcher,smart-tv,themes,theme-engine,customization,remote-control,button-mapper,rtsp,screensaver,kotlin,android,open-source,no-ads
```

In Settings, upload `docs/images/social.png` as the social preview. Turn on private vulnerability reporting, secret scanning with push protection, Dependabot alerts and CodeQL default setup. Protect `main` so that pull requests need the "App" and "Themes" checks.

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Push a tag with the same version, such as `v0.1.0`. The release workflow tests, signs and uploads the app, all themes and their checksums.

It needs four repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Keep an offline copy of the key. Without it, nobody can update the app they installed.

A debug build and a release have different keys. Someone with a debug build has to uninstall it first, which removes their settings.

## Reviewing a theme

The checks cannot tell who owns a picture. Open the source link of each one, compare it and read its licence. Look for logos, characters and real people.
