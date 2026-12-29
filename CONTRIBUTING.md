# Contributing to TellySkin

Thank you for helping. Small pull requests with one change each are the easiest to review.

## Share a theme

No Android knowledge needed. A theme is a folder with pictures and one settings file.

1. Fork this repository and copy a folder in `themes/`. [`stage`](themes/stage) is the simplest: it has no pictures.
2. Name the folder with small letters and dashes, such as `night-train`.
3. Change `theme.json`. The [theme format](docs/theme-format.md) explains every setting. The `id` must end in the folder's name: `io.github.yourname.night-train`.
4. Put your pictures in `images/`, as WebP and no larger than 1920x1080.
5. Write a short `README.md` with **who made each picture, its licence and a link to it**.
6. Try it on a TV: `python3 tools/themes.py pack` writes `dist/night-train.tvtheme`. Send it with Settings > Theme > Add a theme.
7. Make `preview.webp`, 960x540. Running `./gradlew testDebugUnitTest --tests '*ThemePicturesTest*'` draws your theme with made-up apps into `app/build/theme-pictures/`. Use `night-train-8.png`.
8. Run `python3 tools/themes.py gallery`, then `python3 tools/themes.py check`, and open a pull request.

### What we can accept

- Pictures you made, or that are free to share: `CC0-1.0`, `CC-BY-4.0` or `CC-BY-SA-4.0`.
- **No** film, game or cartoon characters, brand logos, celebrities, or pictures found on the web without a licence. They belong to others, and we have to refuse them however good they look. You can still use such a theme privately on your own TV.
- Previews with made-up apps, not real app logos.
- Something suitable for a living room with children in it.
- A look of its own. A new wallpaper on an existing layout is better as a pull request to that theme.

## Report how it works on your TV

Open an issue with the "It works / it does not work on my TV" form. Reports from brands other than TCL are the most useful thing you can send. A brand's own screens and buttons go in a small file like [`tcl.json`](app/src/main/assets/adapters/tcl.json).

## Change the app

You need JDK 21 and the Android SDK.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 -m unittest discover tools
```

- Write a test that fails first, then the fix.
- Android TV, Google TV and Fire TV are equal. Anything made for one of them must leave the others as they are, with a test for both, as in [`TvScreensTest`](app/src/test/kotlin/io/github/tellyskin/tv/TvScreensTest.kt).
- Keep it light: no new library for a few lines of code, and nothing that works in the background.
- Text people see goes in `app/src/main/res/values/strings.xml`, in plain words.
- For a new feature, please open an issue first. Anything that slows the home screen stays out.
- Never add passwords, keys, real network addresses or screenshots of your own cameras.

Code you send is licensed under [Apache 2.0](LICENSE). A theme keeps the licence it names. Please follow the [code of conduct](CODE_OF_CONDUCT.md).
