# Security

## Report a problem

Please do not open a public issue. Use **Security > Report a vulnerability** on the GitHub page. Only the maintainers see it. Fixes go into the newest release.

## How TellySkin protects your TV

**Theme files come from strangers.** They hold only pictures and settings. Before anything is kept, the app limits the file to 12 MB, 24 MB unpacked and 40 files, refuses paths that leave the theme's folder, reads picture sizes before opening pictures, and checks every setting. Themes cannot bring code, links or fonts.

**Adding a theme from a phone** opens a small page on your home network, only while that screen is open. It needs the 6-digit code from the TV and closes after five wrong codes. It is plain HTTP, so someone already on your Wi-Fi could see the theme file as it is sent. The TV still asks before adding it.

**Camera logins** are encrypted with a key held by Android's key store, left out of backups and never written to the log. A login the recorder refuses is not repeated by itself, so the account is not locked. ONVIF sends the password only as a digest. Neither RTSP nor ONVIF is encrypted here, so keep cameras on a network you trust.

**The accessibility service** only receives button presses. On Fire TV it is also told when a screen of Amazon's launcher opens, and which one, so that Home can open TellySkin. It has no permission to read what is on the screen. It is off until you turn it on.

**Other apps** can ask TellySkin to open its own pages or show a theme question, nothing more.

## For maintainers

Each release lists SHA-256 checksums. The signing key exists only as a GitHub secret and an offline copy.
