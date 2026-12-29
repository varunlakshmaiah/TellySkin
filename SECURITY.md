# Security

## Report a problem

Please do not open a public issue. Use **Security > Report a vulnerability** on the GitHub page. Only the maintainers see it. Fixes go into the newest release.

## How TellySkin protects your TV

**Theme files come from strangers.** They hold only pictures and settings. Before anything is kept, the app limits the file to 12 MB, 24 MB unpacked and 40 files, refuses paths that leave the theme's folder, reads picture sizes before opening pictures, and checks every setting. Themes cannot bring code, links or fonts.

**Adding a theme from a phone** opens a small page on your home network, only while that screen is open. It needs the 6-digit code from the TV and closes after five wrong codes. It is plain HTTP, so someone already on your Wi-Fi could see the theme file as it is sent. The TV still asks before adding it.

**Camera logins** are encrypted with a key held by Android's key store, left out of backups and never written to the log. A login the recorder refuses is not repeated by itself, so the account is not locked. ONVIF sends the password only as a digest. Neither RTSP nor ONVIF is encrypted here, so keep cameras on a network you trust.

**The accessibility service** only receives button presses. On Fire TV it is also told when a screen of Amazon's launcher opens, and which one, so that Home can open TellySkin. It has no permission to read what is on the screen. It is off until you turn it on.

**Updates** come only from the releases of this repository, over HTTPS. The app builds the address itself, compares the size and SHA-256 of the file with what GitHub lists, and checks that it is a newer TellySkin. Android then checks that it is signed with the same key as the installed one, and asks you. The daily look for a new version sends nothing except the request, and can be switched off in Settings > Updates.

**Other apps** can ask TellySkin to open its own pages or show a theme question, nothing more.

## For maintainers

Each release lists SHA-256 checksums and has a [build attestation](https://docs.github.com/en/actions/security-for-github-actions/using-artifact-attestations), so anyone can check that GitHub built it from this code: `gh attestation verify TellySkin.apk --repo varunlakshmaiah/TellySkin`. The signing key exists only as a GitHub secret, which only a release tag can use, and an offline copy.
