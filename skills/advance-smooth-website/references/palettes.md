# Palettes

Set one on the root element: `<html data-palette="clinic">`. All are defined in `assets/palettes.css` and only override colour tokens.

## Contents
- The 11 palettes
- What each token does
- Deriving a palette from a brand colour
- Stage backdrops
- Colour rules that never change

## The 11 palettes

| `data-palette` | Suits | Paper | Ink | Accent | Text on accent | Background light |
|---|---|---|---|---|---|---|
| `atelier` (default) | Retail, fashion, D2C, lifestyle brands | `#F3F3F0` porcelain | `#0D0D0F` | `#D4421D` ember | white | cool grey-blue + warm bronze |
| `clinic` | Health, wellness, clinics, pharma, fitness | `#F1F4F2` mint-white | `#0B1210` | `#168568` clinical green | white | sky blue + soft leaf |
| `ledger` | Finance, legal, insurance, consulting | `#F2F3F6` cool paper | `#0A0E17` | `#2447C5` ink blue | white | brass + slate blue |
| `campus` | Education, training, courses, schools | `#F5F3EC` warm paper | `#13110B` | `#C7861A` marigold | dark `#1A1206` | school blue + terracotta |
| `voyage` | Hospitality, travel, hotels, tours | `#F5F1EA` sand | `#14100C` | `#167A88` deep sea teal | white | sunset orange + sea glass |
| `crew` | Workforce, field operations, logistics, attendance | `#F2F3F1` grey-green | `#0C0F0D` | `#D96C1E` hi-vis orange | dark `#170D04` | steel + khaki |
| `site` | Construction, mining, energy, heavy industry | `#F3F2EE` concrete | `#11100D` | `#D9A521` machine yellow | dark `#14110A` | steel grey + rust |
| `estate` | Real estate, architecture, interiors | `#F4F2ED` stone | `#12110F` | `#2E6650` forest green | white | bronze + sage |
| `table` | Restaurants, cafes, food, FMCG | `#F6F1EA` cream | `#170F0B` | `#B3261E` tomato red | white | mustard + olive |
| `signal` | Software, SaaS, developer tools, AI products | `#F2F2F4` cool grey | `#0B0B10` | `#B4DC19` volt | dark `#0E1204` | indigo-grey + mint |
| `glow` | Beauty, salons, spas, cosmetics | `#F7F2F1` blush | `#170F11` | `#BC5370` rose | white | apricot + lilac |

If the industry is not listed, pick by feeling rather than by name: trust and precision → `ledger`; care and calm → `clinic`; craft and warmth → `table` or `voyage`; physical work → `crew` or `site`; technology → `signal`; style → `atelier` or `glow`; property and place → `estate`.

## What each token does

| Token | Role |
|---|---|
| `--paper`, `--paper-2`, `--paper-3` | Page background and two steps darker (wells, placeholders) |
| `--card` | Card surface, always white |
| `--ink`, `--ink-2`, `--muted` | Headline text, body text, secondary text |
| `--ink-rgb` | The ink as `r, g, b`; hairlines (`--hair`), tints (`--faint`) are mixed from it |
| `--shade-rgb` | Shadow colour (the ink, leaning slightly cool or warm) |
| `--accent`, `--accent-2` | The one accent and its darker pressed state |
| `--accent-rgb` | The accent as `r, g, b`, for glows and washes |
| `--accent-ink` | The accent when it is used as text on paper. Darkened for light accents so it passes contrast |
| `--on-accent` | Text colour on an accent button. Dark for yellow, amber, orange and lime accents |
| `--wash-2-rgb`, `--wash-3-rgb` | Two quiet companions that tint the fixed background light |
| `--night`, `--night-2`, `--night-3` | The dark stage and its panels |
| `--good`, `--warn` | Success and caution. The same in every palette |

## Deriving a palette from a brand colour

When the client has a brand colour, build a palette around it instead of using a preset. Follow the same recipe every preset follows:

1. **Accent** = the brand colour. If its saturation is above 80%, pull it down until it sits with the neutrals instead of shouting. `--accent-2` = the same hue about 8 to 10 points darker.
2. **Contrast check.** White text on the accent needs a ratio of at least 4.5:1 for normal text. If it fails (yellows, limes, ambers, light oranges), set `--on-accent` to a very dark tint of the accent's hue and set `--accent-ink` to a much darker version of the accent (lightness around 25 to 30%) for links and small accent text.
3. **Paper** = an off-white. In HSL: lightness 95 to 96%, saturation 10 to 35% (at that lightness this reads as a 2 to 4% tint, not as a colour). Tint it towards the accent's family for a calm, unified feel (clinic), or towards the opposite temperature for tension (voyage: warm sand under a cool teal). `--paper-2` and `--paper-3` step down about 3 and 8 points of lightness.
4. **Ink** = a near-black (HSL lightness 4 to 6%) with the same hue as the paper. `--ink-2` around 18% lightness, `--muted` around 45% lightness with low saturation (check it reaches 4.5:1 on paper). Write the ink's `r, g, b` into `--ink-rgb`. `--shade-rgb` is the ink again, pushed slightly cooler for cool palettes or warmer for warm ones.
5. **Washes** = two soft colours for the background light: one neutral or cool, one warm or metallic. They appear at 8 to 10% opacity, so they can be fairly saturated. Avoid making both the same temperature as the accent, or the page turns monochrome.
6. **Night** = the ink, a touch darker and slightly more saturated, in three steps.

Add it to `palettes.css` as `[data-palette="brandname"] { ... }` with all tokens from an existing block, so nothing falls back to the default by accident.

Worked example, brand colour `#0E6E8C` (a petrol blue, for a marine supplier). Do not copy these values for another brand; follow the steps.

```css
[data-palette="harbour"] {
  --paper: #F1F4F5; --paper-2: #E6EBEC; --paper-3: #D6DEE0;            /* hue of the accent, L 95 / 92 / 86 */
  --ink: #0A1114; --ink-2: #263238; --muted: #5F6E74; --ink-rgb: 10, 17, 20; --shade-rgb: 6, 16, 24;
  --accent: #0E6E8C; --accent-2: #0A566E; --accent-ink: #0E6E8C;       /* 5.2:1 on paper, so no darkening */
  --on-accent: #FFFFFF; --accent-rgb: 14, 110, 140;                    /* white on accent: 5.8:1 */
  --wash-2-rgb: 196, 150, 96; --wash-3-rgb: 120, 150, 170;             /* rope/brass + a quiet slate */
  --night: #070D10; --night-2: #0F181C; --night-3: #172328;
}
```

Notes that apply to every derived palette:
- The brand colour is used once, as the accent, on near-neutral paper. A purple or blue brand does not turn into the "AI gradient" look as long as it stays out of the washes, gradients and headings.
- The brand mark in the nav (`.brand-mark`) stays ink in every palette. If the client insists on a coloured mark, set `background: var(--accent); color: var(--on-accent)` on it and nothing else.
- Check four contrasts before finishing: `--on-accent` on `--accent`, `--accent-ink` on `--paper`, `--muted` on `--paper`, and the focus ring. On dark surfaces the focus ring is white (already handled in the stylesheet), because a dark accent disappears there.

## Stage backdrops

Content that needs its own floor (a product, a person, a device, a printed menu) sits on a seamless studio backdrop, usually inside the stage frame. Three ship in `atelier.css` as `.backdrop`, `.backdrop.warm` and `.backdrop.night`:

| Name | Gradient (top to bottom) | Use |
|---|---|---|
| Studio | `#EFEFEB` → `#E3E3DE` → `#D4D4CF` (crease at 78%) → `#E0E0DB` → `#EEEEEA`, plus a white radial pool of light at 50% / 40% | Default. Neutral, lets colour read truly |
| Warm | `#F1E8DC` → `#E6D9C8` → `#D6C6B1` → `#E2D4C1` → `#EFE5D7` | Skin, food, wood, leather |
| Night | `#2A2A31` → `#1D1D23` → `#131317` → `#1B1B21` → `#25252C`, faint white pool | Jewellery, screens, anything that glows |

Ground the object so it does not float: add `.grounded` to it for a soft pool of shadow beneath. For a cut-out photo of a person or product, the fuller version is two shadows: a dark blurred ellipse right under it, and a faint, sheared, flattened copy of its silhouette falling back and to one side.

## Colour rules that never change

- One accent hue per site, one accent button in view at a time. Semantic green, amber and red (`--good`, `--warn`, `--bad`) are not accents, and errors are always `--bad`, never the accent.
- No pure `#000` and no pure `#FFF` page background.
- No gradients of two saturated colours. The only gradients are the three faint background washes, the stage glow, and neutral backdrops.
- Shadows are tinted with `--shade-rgb`, large and soft (`0 36px 70px -28px` at 22%), never small and black.
- On dark surfaces text is `#F4F4F1` at 100%, 72% (body) and 55% (secondary) opacity; panels are white at 5 to 8% with a 10% white hairline.
