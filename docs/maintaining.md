# For maintainers

## GitHub page

```bash
gh repo edit varunlakshmaiah/TellySkin \
  --description "Free, open-source launcher for Android TV, Google TV and Fire TV. Themes that change the whole home screen, remote button remapping, RTSP cameras, screensaver. No ads, light on slow TVs." \
  --add-topic android-tv,androidtv,google-tv,fire-tv,android-tv-launcher,tv-launcher,launcher,home-screen,custom-launcher,smart-tv,themes,theme-engine,customization,remote-control,button-mapper,rtsp,screensaver,kotlin,android,open-source,no-ads
```

In Settings, upload `docs/images/social.png` as the social preview. Turn on private vulnerability reporting, secret scanning with push protection, Dependabot alerts and CodeQL default setup. Protect `main` so that pull requests need the "App" and "Themes" checks.

## How versions reach TVs

`main` is the only long-lived branch and is protected: every change comes as a pull request that passes "App" and "Themes". A release is a tag on `main`. The app asks GitHub for the **latest release**, so publishing one is what sends an update to every TV. Pre-releases, drafts, and tags such as `v1.2.0-beta1` never reach a TV.

## Release

1. In a pull request, raise `versionName` in `app/build.gradle.kts` and add a `## x.y.z` part on top of `CHANGELOG.md`. The version code follows by itself. The TV shows the first six lines of the notes.
2. Try the built app on a TV, then merge.
3. Tag the merged commit:

   ```bash
   git switch main && git pull
   git tag v0.1.0 && git push origin v0.1.0
   ```

The release workflow checks that the tag is on `main`, matches the version and has notes. It then tests, builds, signs, checks the key, and publishes the app, all themes, checksums and a build attestation.

**Something is wrong with a release?** Publish a higher version with the fix. Android never installs an older version over a newer one, so going back does not work. Until the fix is ready, mark the bad release as a pre-release, and TVs stop offering it. Never move a tag or replace a file.

## Signing key

Every release must be signed with the same key. **Without it nobody can update the app they installed**, and there is no way to get it back.

- The `release` environment on GitHub holds `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Only tags that start with `v` can use it. GitHub never shows a secret again.
- Keep two offline copies of the key file and its password, in different places. Never put them in this repository.
- `docs/signing-key.sha256` holds the fingerprint of the certificate, which is public. The workflow refuses to publish with any other key.

A debug build has another key. Someone with a debug build has to uninstall it before they can install a release, which removes their settings.

## Reviewing a theme

The checks cannot tell who owns a picture. Open the source link of each one, compare it and read its licence. Look for logos, characters and real people.
