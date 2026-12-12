---
name: advance-smooth-website
description: The "Atelier" website design system, proven on the Fashion Guide site and reusable for any industry. Tinted-white surfaces, near-black ink, ONE accent, bold grotesk headlines with serif-italic accent words, double-bezel cards, a floating glass nav, a dark lit "stage" and spring motion (masked headline reveals, staggered entrances, page transitions, magnetic buttons). Ships a ready stylesheet, 11 industry palettes switched by one attribute, a motion script and a starter page. Use it whenever the user wants a website, landing page, product page, web app screen or redesign to look premium, modern or smooth, or "like the Fashion Guide site"; when they mention the Atelier style, the same design, animations, transitions or colour combination for another industry; when they need a palette for a clinic, restaurant, real estate, finance, education, travel, SaaS, construction, salon or retail site; and for Odoo website or portfolio pages. Use it even if they only name the industry and say "make it look good".
---

# Advance smooth website (Atelier design system)

A complete, reusable look for websites: colour, type, surfaces, layout and motion. It was built for a fashion try-on site and then stripped of everything fashion-specific, so the same system dresses a clinic, a law firm or a construction company by changing a handful of colour tokens and the words.

The point of using it is consistency with a look the user already approved. So reuse the shipped files and recipes; do not improvise a new visual language. Variety between sites comes from the palette, the content and which sections you pick, not from changing the rules.

## What is in this skill

| File | What it is | When to open it |
|---|---|---|
| `assets/atelier.css` | The core stylesheet: tokens, type, cards, buttons, nav, forms, chips, sections, stage | Always: copy it into the project |
| `assets/palettes.css` | 11 industry palettes, switched with `<html data-palette="...">` | Always: copy it, pick one |
| `assets/motion.js` | The motion layer (reveals, stagger, magnetic buttons, edge light, parallax, tilt, count-up, nav marker) | Always: copy it, load with `defer` |
| `assets/starter.html` | A full landing page using every pattern, with a palette switcher | Start from it for a new site; open it in a browser to preview palettes |
| `references/palettes.md` | The palettes with hex values, which industry each suits, and how to derive a new one | Choosing or creating a palette |
| `references/patterns.md` | Section and component recipes with markup | Composing pages |
| `references/motion.md` | Easing curves, durations, every animation and its rules | Adding or adjusting motion |
| `references/porting.md` | Using the system in Tailwind, React/Next, Odoo website/QWeb, WordPress | The project is not plain HTML |

## Workflow

1. **Read the brief and pick a palette.** Match the industry to a palette in `references/palettes.md`. If the brand already has a colour, derive a palette from it with the recipe there instead of forcing a preset. One accent only.
2. **Copy the three asset files into the project** (`atelier.css`, `palettes.css`, `motion.js`) and add the font link from `starter.html`. Set `data-palette` on `<html>`. For Tailwind, React or Odoo, read `references/porting.md` first.
3. **Compose the page from the section recipes** in `references/patterns.md`, using the line-up table at its end for the kind of site. A full landing page is: island nav, hero, marquee, steps, bento, one stage, promise cards, closing call to action, footer. The marquee is optional (drop it for sober trades). Inner pages use the page head, cards, forms and chips, and may carry one stage and a closing call to action of their own.
4. **Write real content for that industry.** Specific nouns and numbers from the user's business. No lorem ipsum, no "Elevate / Seamless / Unleash". Sentence case. The third headline line or one key word goes in `<em>` to get the serif italic. Keep the user's own currency and number format, and set the page's `lang`.
   **When the brief lacks a fact the page needs** (a menu, a phone number, opening hours, prices), do not leave a hole and do not pass invention off as fact: write a plausible sample, keep all such samples in one obvious place (one block of markup or one object at the top of the script), never invent statistics, testimonials or awards, and list every assumption in your reply so the user can correct it. A form with nowhere to send to gets a visible "preview only" note rather than a fake success.
5. **Wire the motion with classes, not new code** (`reveal`, `mask-line`, `data-stagger`, `data-count`). See `references/motion.md`.
6. **Check it in a browser** at desktop (about 1440 px) and phone width (390 px), then run the checklist at the end of this file. Two things to know when checking: `.reveal` content is invisible until it scrolls into view, so a full-page screenshot shows empty sections unless you scroll first (or add the `in` class to `.reveal` and `.mask` elements for the capture); and the first frame is blank by design, so wait a second or two before judging.

## The rules, and why they exist

**Surfaces.** The page is a tinted off-white (`--paper`), never pure white; cards are pure white (`--card`). That small difference is what makes cards read as raised objects without heavy borders. Product or brand photos on white backgrounds melt into the cards.

**Ink.** Text is a near-black tinted towards the palette (`--ink`), never `#000`. Hairlines, tints and shadows are mixed from the same ink (`--ink-rgb`, `--shade-rgb`), so everything shares one temperature.

**One accent.** One accent hue per site, and at most one accent *button* in view at a time. The accent button (`.btn.accent`) is the conversion action (book, buy, start, get a quote) wherever that action is the main button: usually the closing call to action, and on an inner page with no hero, the page's lead button. Every other button is ink or ghost. The small accent marks that come with the system (eyebrow dot, reading-progress line, marquee dots, a progress ring, the stage glow, focus ring) are fine and do not count as a second accent. If two large things are accent-coloured, neither is important. Green (`--good`), amber (`--warn`) and red (`--bad`) are for meaning (success, caution, error), never decoration, and stay the same in every palette. A brand colour "that has to be used" is satisfied by being the accent; do not spread it over backgrounds and headings.

**Type.** Headlines: Bricolage Grotesque, weight 700, tight tracking (`-0.045em`), line-height under 1. One word or line per headline in `<em>`, which switches to Instrument Serif italic; this contrast is the signature of the system, so use it once per headline, not on every phrase. Body: Geist. Small labels and numbers-as-labels: Geist Mono, uppercase, wide tracking. Never Inter, Roboto, Arial or Helvetica.

**Cards are double-bezel.** An outer tray (`.bezel`: faint tint, hairline, padding) holding an inner plate (`.core`: white, top highlight, soft shadow) with a concentric smaller radius. It is what makes the interface look machined rather than flat. Add `.lift` for hover lift plus the edge light.

**Buttons are pills with a nested icon circle.** The arrow never sits bare next to the label; it lives in its own circle (`.ico`) flush with the right edge. Ink button for normal primary actions, `.accent` for the one conversion action, `.ghost` for secondary.

**Navigation is a floating glass island**, detached from the top, with an active marker that slides between links. On phones it collapses to a burger that opens a full-screen overlay with large staggered links.

**One dark stage per page, at most.** The `.stage` panel (near-black, lit by a glow in the accent, with a glass side panel) is reserved for the product's best moment: a demo, a before/after, a configurator, a video. Do not scatter dark sections through a light page; a second one weakens the first. A single dark card inside a bento grid is fine.

**Motion has weight.** Nothing uses `linear` or `ease-in-out`. Entrances use the spring curve and come in staggered, never all at once. Only `transform` and `opacity` animate. Blur (`backdrop-filter`) is only on fixed elements (nav, overlays). Everything backs off under `prefers-reduced-motion`. Details in `references/motion.md`.

**Space.** Sections breathe (`clamp(6rem, 12vw, 11rem)` vertical padding). Layouts are asymmetric: a 1.12fr / 0.88fr hero, a 12-column bento with uneven spans, promise cards that step down. Avoid three equal cards in a row.

## Adapting to an industry

Three things change, everything else stays:

1. **Palette**: `data-palette` (or a derived one). See `references/palettes.md`.
2. **Words and proof**: the eyebrow, the three-line headline, the proof numbers, the marquee words, the steps. `starter.html` has sample copy for all 11 industries in its `INDUSTRY` object; it is a tone reference only, so write new lines for the user's business even if a sample happens to match it.
3. **What goes on the stage and in the bento cards**: show the real thing from that business (a booking calendar, a fee table, a floor plan, a menu, a dashboard figure), not an icon and a slogan.

Tone follows the trade: a clinic or law firm gets calmer copy and fewer playful touches (skip the marquee, keep the stagger), a restaurant or salon can be warmer, software can be drier. The structure does not change.

## Output

Deliver working files, not a description: the page(s) built on the copied assets, with the palette set, real copy, and motion wired. Say which palette you used and why in one line. If you derived a new palette, add it to the project's `palettes.css` as a new `[data-palette="name"]` block so it can be reused.

## Checklist before you finish

- [ ] `<html data-palette="...">` set; one accent hue, and never two accent buttons in view at once
- [ ] Page background is `--paper`, cards are white, no pure black text
- [ ] Every major card is `.bezel` > `.core`; primary buttons have the nested `.ico` circle
- [ ] Each headline has one `<em>` serif accent, sentence case, no banned fonts
- [ ] At most one `.stage` (dark, lit) on the page
- [ ] Entrances are staggered (`.reveal`, `.d1`-`.d5`, `data-stagger`); nothing animates width, height, top or left
- [ ] Works at 390 px wide: single column, burger menu, no horizontal scroll
- [ ] Real, specific copy for this business; no placeholder text, no dead `#` links left in; invented samples and assumptions are listed in your reply
- [ ] A `<noscript>` style makes `.reveal` content visible if the script cannot run (see the page skeleton)
- [ ] Visible keyboard focus, a skip link, alt text on meaningful images, and text on the accent passes contrast (`--on-accent`, `--accent-ink`)
- [ ] `prefers-reduced-motion` leaves the page fully usable (the shipped CSS and JS already do this; don't override it)
