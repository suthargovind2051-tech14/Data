# Motion

Motion in this system has weight: things settle like objects, they do not slide on rails. All of it is already implemented in `assets/atelier.css` and `assets/motion.js`; this file explains each piece so it can be applied, tuned or ported.

## Contents
- The four curves
- Durations
- Catalogue of animations (what, class, timing)
- Page-change transitions
- Rules
- Tuning by industry

## The four curves

| Token | Value | Use it for |
|---|---|---|
| `--spring` | `cubic-bezier(.32, .72, 0, 1)` | The default. Entrances, lifts, layout shifts, the nav marker. Fast start, long soft landing |
| `--soft` | `cubic-bezier(.22, 1, .36, 1)` | Things that follow the pointer, fades, colour changes |
| `--snap` | `cubic-bezier(.65, 0, .35, 1)` | Exits. Leaving content gets out of the way quickly |
| `--bounce` | `cubic-bezier(.34, 1.4, .64, 1)` | Small objects only: chips, icon buttons, swatches, toasts. A slight overshoot |

Never `linear` (except endless loops such as the marquee and spinners) and never `ease-in-out`.

## Durations

| What | Duration |
|---|---|
| Press feedback (`:active` scale to 0.97) | instant, eased back over 0.5s |
| Hover on small controls (chips, icons) | 0.4 to 0.5s |
| Hover lift on cards, image zoom | 0.8s (cards), 1.4s (image scale) |
| Entrance (`.reveal`) | 1.15s, each sibling 70 to 85 ms later |
| Headline mask lines | 1.4s, lines 90 ms apart |
| Page change | old page out 0.4s, new page in 0.8s |
| Modal in / out | 0.85s / 0.35s |
| Nav marker slide | 0.7s |
| Count-up numbers | 1.4s, quartic ease-out |

Long durations with the spring curve feel calm, not slow, because most of the movement happens in the first third.

## Catalogue

**Entrance: `.reveal`.** Starts invisible; when it scrolls into view it fades up 2.6rem from a 10px blur. Add `.d1` to `.d5` to delay siblings in reading order. It is a keyframe animation with `backwards` fill, not a transition, so it never slows down the element's own hover motion afterwards.

**Headline mask: `.mask` > `.mask-line` > `span`.** Each line rises from behind an invisible edge with a 2 degree rotation. Wrap the whole text block in `.mask` so one observer triggers all lines. Use for the one main headline of a page.

**Stagger: `data-stagger`.** Children of the container enter one after another (motion.js adds `.reveal` and an index). Use on grids, lists and step lists. Content added later (search results, AJAX) staggers too if you call `Atelier.refresh(container)`.

**Magnetic buttons.** `.btn` and `.icon-btn` lean up to 4 px towards the pointer (`--mx`, `--my` via the CSS `translate` property, so it never fights the `:active` scale). A sheen sweeps across the button on hover; the nested icon circle nudges up and right.

**Edge light: `.bezel.lift`.** A radial highlight in the accent follows the pointer along the card's outer rim while the card lifts 5 px and its shadow deepens.

**Parallax: `.cascade` or `data-parallax`.** Children shift by `--depth` (positive or negative pixels) as the pointer moves across the window, and float gently on their own. Three cards with depths 14, -22 and 30 make the hero stack. Turned off below 768 px, where the cards simply stack.

**Tilt: `data-tilt-zone` containing `data-tilt`.** The framed object rotates up to 3 degrees towards the pointer in 3D. Used on the stage frame.

**Nav marker.** A pill slides from the previous link to the current one. motion.js remembers the last position, so it also animates across page changes in a single-page app.

**Count-up: `data-count`.** A whole number counts from 0 the first time it is 60% visible. Whole numbers only, formatted for the page's `lang`; put units and currency in a separate element next to it (`<b data-count>38</b> doctors`), and leave prices and times static.

**Marquee: `.marquee` > `.marquee-track` > `span`.** Endless horizontal loop (42s), alternating solid and outlined words separated by accent dots, fading out at both edges, pausing on hover. motion.js doubles the content for a seamless loop.

**Images: `img.fade`.** Invisible until loaded, then fades in over 0.8s. Prevents the pop of late images.

**Reading progress: `.progress`.** A 2 px accent line across the top that fills as the page scrolls, driven by a CSS scroll timeline (no scroll listener).

**Modal and toast.** Modal backdrop fades and blurs; the panel rises 36 px from 96% scale. Toasts pop up with the bounce curve from the bottom centre.

**Wipe reveal (stage).** When a before/after result is ready, sweep a divider from one side to the other over 1.5s (quartic ease-out) so the change is unmistakable, then leave a "drag to compare" hint for about 4 seconds.

## Page-change transitions

- **Multi-page sites** (static HTML, Odoo website pages, WordPress): `atelier.css` contains `@view-transition { navigation: auto; }`. Browsers that support it animate between pages automatically with the system's out/in keyframes. Others just navigate.
- **Single-page apps**: wrap the DOM swap in `Atelier.go(() => { ...replace content... })`. This animates the whole page, so use it only for a real page change; for a part of a page that updates, swap it and call `Atelier.refresh(container)`.
- **Shared element**: to make a tapped card's image glide into the detail page, give the tapped element `view-transition-name: pmedia` just before navigating, and the destination image the same name. Only one element may carry the name at a time.
- The nav island has its own `view-transition-name` so it stays still while pages change beneath it.

## Rules

1. Animate only `transform`, `opacity`, and `filter: blur` during entrances. Never `width`, `height`, `top`, `left` or `margin` (they force layout on every frame).
2. No scroll listeners. Use IntersectionObserver or CSS scroll timelines.
3. `backdrop-filter` only on fixed elements (nav, overlays, modals). Blurring a scrolling area drops frames on phones.
4. Never mount a whole section at once. Stagger in reading order: label, headline, text, actions, then supporting visuals.
5. One hero-level animation per screen. If the headline masks in, the cards beside it just fade up.
6. Respect `prefers-reduced-motion`: the shipped CSS shows everything immediately and the JS skips pointer effects and count-ups. Do not add motion that bypasses this.
7. Pointer effects (magnetic, edge light, parallax, tilt) run only for fine pointers with hover, so touch devices are not affected.

## Tuning by industry

The structure of the motion stays; its amount changes.

| Feeling wanted | Adjust |
|---|---|
| Calm, clinical, legal, customs and compliance | Drop the marquee and the hero parallax, keep stagger and page transitions, use `.d1` to `.d3` only |
| Warm, hospitality, food | Keep everything; slow the marquee: `--marquee-dur: 55s` |
| Technical, software | Keep everything; shorten entrances: `--reveal-dur: .9s` |
| Luxury, beauty | Keep everything; lengthen the headline: `--mask-dur: 1.6s`, and increase section spacing |
| Heavy industry, operations, logistics | Keep stagger and count-ups (numbers matter), drop tilt and parallax |

Set these on `:root` or on the palette block. The three hooks (`--reveal-dur`, `--mask-dur`, `--marquee-dur`) exist so that tuning never needs a rewritten animation.
