# Theme file format, version 1

A theme is one file ending in `.tvtheme`. It is an ordinary zip:

```
midnight.tvtheme
├── theme.json      what goes where
├── preview.webp    960x540 picture for the theme picker
└── images/         pictures used by the theme
```

A theme holds **no program code, no web links and no list of apps**. The launcher does all the drawing. Shortcuts belong to the person using the TV, so importing a theme never changes someone's apps.

## theme.json

```json
{
  "format": 1,
  "id": "io.github.asha.midnight",
  "name": "Midnight",
  "author": "Asha",
  "version": 1,
  "license": "CC-BY-4.0",
  "colors": { "text": "#FFFFFF", "accent": "#F0BF5A", "onAccent": "#0A0A0C", "panel": "#050609" },
  "font": "poster",
  "layers": [
    { "type": "image", "src": "images/back.webp", "depth": -5 },
    { "type": "clock", "at": [96, 50], "size": 104 },
    { "type": "image", "src": "images/hero.webp", "depth": 7 },
    { "type": "particles", "src": "images/leaf.webp", "count": 8, "move": "fall" },
    { "type": "apps", "layout": "row", "box": [96, 850, 1728, 132],
      "show": "banner", "focus": { "scale": 1.12, "lift": 18, "ring": "accent" } }
  ]
}
```

- **Screen:** always 1920x1080. The launcher scales it to the TV. Keep text 96 from the left and right and 54 from the top and bottom.
- **Layers:** drawn from first to last. This is how a clock sits behind a hero, or a hero stands in front of the apps.
- **depth:** how far a picture shifts as the selection moves. 0 stays still; opposite signs give the 3D effect. From -20 to 20.

### Wallpapers
A theme can bring several wallpapers. People switch between them in Settings > Wallpaper, and each theme remembers the choice:

```
"wallpapers": [
  { "name": "Night", "src": "images/back.webp" },
  { "name": "Dawn", "src": "images/dawn.webp" }
]
```

- **What changes:** the wallpaper fills the screen behind everything and takes the place of all `image` layers. Clock, shades, lights and apps stay.
- **To keep some pictures,** put `"wallpaper": true` on the `image` layers that belong to the wallpaper. The new one gets the place, size and movement of the first marked layer, the other marked ones go away, and unmarked ones stay.
- **The first look** is the theme as `layers` draws it. List its picture too, to give it a name; otherwise it is called "The theme's own picture".
- **How many:** as many as fit in the limits below, about 30 at 300 KB each. Only the one in use is in memory.
- **Colours** are the same for every wallpaper, so choose pictures that suit the theme's text, or put a `shade` over them.

People can also add their own photos to any theme except the `dots` layout. The launcher darkens those a little, so that names stay readable. They stay on the TV and never become part of the theme.

### Layer types
| Type | Draws | Settings |
|---|---|---|
| `image` | A picture | `src`, `depth`, `box`, `tint` (a colour, `app` for the selected app's colour, or `app2` for a second colour that goes with it), `sweep` (a light follows the selection over it). With each app it can also move up or down (`depthY`), turn (`spin`, in degrees, around `pivot`) and stretch every other time (`stretch`, up to 0.3); `wallpaper` marks it as part of the wallpaper; `time` is how long that takes, in thousandths of a second |
| `glow` | A soft oval light in the selected app's colour | `box`, `strength` (0 to 1), `follow` (it moves along with the selection), `color` (a fixed colour instead) |
| `name` | The selected app's name | `box`, `size`, `align` (`left`, `center`, `right`), `color` |
| `app` | The selected app's own picture | `box`, `corner` |
| `shade` | A gradient that keeps text readable | `from`, `to`, `direction`, `box` |
| `clock` | Time and date | `at`, `size`, `gap` (space between hour and minutes), `date`, `dateAt` (its own place), `color`, `dateColor`, `background` (a box behind both), `depth`, `align` (`center` puts the middle at `at`), `dateSize` |
| `particles` | Leaves, embers, snow | `src`, `count`, `move` (`fall`, `rise`, `drift`) |
| `apps` | The shortcuts and All apps. Exactly one | `layout`, `box`, `show`, `focus`, `plate`, `size` (of the names), `color` (of the names), `fill` (what is behind the names), and the layout's own settings |

### App layouts
| `layout` | Looks like | Own settings |
|---|---|---|
| `row` | Tiles side by side | `spacing` |
| `list` | Names, one per line, with a moving bar | none |
| `grid` | Panels, which may leave a gap in the middle | `spacing`, `columns`, `gap`, `wideFirst`, `tilt`. `fill` is the frame |
| `wheel` | A turning wheel of tiles | `radius`, `side` (`right` or `left`) |
| `hanging` | Tags on a rope | `sag`, `tilt`, `rope` (its colour). `fill` is the paper |
| `scale` | Names under a ruled scale with a needle | none. `fill` is the ruler |
| `title` | One huge name at a time | `size` |
| `mosaic` | The first app large, the others in two lines beside it | `spacing` |
| `strip` | The selected app is a large card, the next ones wait beside it | `spacing` |
| `dots` | The whole screen as a wall of 128x72 lamps, with its own clock and letters | none, and no other layers are needed |

`focus` is how the selected app looks: `scale`, `lift`, `ring` (a colour, or `app` for the app's own), `ringWidth`, `halo` (a light behind it), `color` (its name) and `fill` (its bar, needle or tag).

All layouts with tiles also know `corner`, `dim` (how much darker the others are, 0 to 1), `spring` (tiles bounce a little), `time`, and `shelf`: a panel behind the apps, only as large as they need, with `fill`, `line`, `pad`, `corner` and `top` (where it begins, to hold a clock too). A `row` can have `"align": "center"`, which keeps the shape of the tiles, and `reflect` for a mirror floor.

A theme never needs a picture for an app. An app without a TV banner gets its icon and name on its own colour.

`show` is `banner`, `name`, or `name-then-banner` (a name that becomes a tile when selected). `plate` is an optional picture behind each app.

Inputs, Settings, the app drawer and the hold-OK menu are drawn by the launcher in the theme's colours. They stay in familiar places, so a theme cannot hide them.

### Fonts
`clean`, `poster`, `wide`, `serif`, `geometric`, `comic`, `heavy`, `condensed`, `light`, `round`, `sleek`, `modern`, `sharp`, `tech`: open fonts that come with the launcher (Roboto or the TV's own, Anton, Michroma, Shippori Mincho, Jost, Bangers, Archivo Black, Teko, Outfit, Questrial, Urbanist, Manrope, Instrument Sans, Sora). The font a theme names is its starting point: in Settings > Font, people can choose any of the fourteen for any theme. Long names shrink to fit. Themes cannot bring font files, because reading a stranger's font is a security risk on TVs that no longer get updates. Special lettering can be a picture.

## Limits
| | Limit | Why |
|---|---|---|
| File size | 12 MB | Quick to send and store |
| Unpacked size | 24 MB, 40 files | Stops harmful zip files |
| Pictures | WebP, PNG or JPEG, up to 1920x1080 | One full-screen picture uses about 8 MB of memory |
| Pictures loaded together, with any one wallpaper | 24 MB of memory | About three full screens |
| Particles | 24 | Keeps slow TVs smooth |

The launcher checks these before it installs a theme. It reads picture sizes before opening pictures, refuses file paths that point outside the theme, and ignores settings it does not know. A theme that fails is refused with a plain reason, such as "back.webp is too large: 3840x2160, limit 1920x1080".

## On slower TVs
| Movement level | What changes |
|---|---|
| Full | Everything |
| Light | No particles, sweep, depth, turning or stretching |
| Still | No movement except an instant selection change |

The designer does nothing extra: every theme works at every level.

## Newer versions
`format` goes up only when old launchers could not show a theme properly. An older launcher then says "This theme needs a newer version of the app". Version 1 themes keep working.
