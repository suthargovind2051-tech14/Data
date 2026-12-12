# Section and component recipes

Markup that works with `assets/atelier.css` and `assets/motion.js`. `assets/starter.html` shows all of these assembled into one page; copy from there when in doubt.

## Contents
- Page skeleton
- Navigation island
- Hero
- Marquee
- Steps
- Bento
- Stage
- Promise cards
- Closing call to action
- Inner pages: page head, cards, forms, chips, tables, feedback
- Typical page line-ups by site type

## Page skeleton

```html
<html lang="en" data-palette="clinic">
<head>
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link href="https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:opsz,wght@12..96,400..800&family=Instrument+Serif:ital@0;1&family=Geist:wght@300..700&family=Geist+Mono:wght@400;500&display=swap" rel="stylesheet">
  <link rel="stylesheet" href="atelier.css">
  <link rel="stylesheet" href="palettes.css">
  <!-- if the script cannot run, show everything instead of a blank page -->
  <noscript><style>.reveal, .mask-line > span { opacity: 1 !important; transform: none !important; animation: none !important; }</style></noscript>
</head>
<body>
  <a class="skip" href="#main">Skip to content</a>
  <div class="grain" aria-hidden="true"></div>      <!-- faint paper texture, fixed -->
  <div class="progress" aria-hidden="true"></div>   <!-- reading progress line -->
  <nav class="island">...</nav>
  <main id="main">...</main>
  <footer class="footer">...</footer>
  <script src="motion.js" defer></script>
</body>
```

Width is controlled by `.wrap` (max 1280 px). Vertical rhythm by `.section` (large) and `.section-tight`. Inner pages use `<section class="page wrap">`, which leaves room for the floating nav and fills the screen; add `.flush` (`class="page flush wrap"`) when more sections follow it, so the spacing does not double. Files can sit in any folder layout as long as the links are relative. The fonts come from Google Fonts; for offline or intranet sites, self-host the same four families and keep the family names.

## Navigation island

```html
<nav class="island" aria-label="Main">
  <a href="/" class="brand"><span class="brand-mark">k</span><span class="brand-word">Kindred Clinic</span></a>
  <div class="island-links">
    <a href="/" class="active">Home</a><a href="/doctors">Doctors</a><a href="/fees">Fees</a>
  </div>
  <div class="island-end"><a href="/book" class="btn plain sm hide-m">Book a visit</a></div>
  <button class="burger" aria-label="Open menu" aria-expanded="false"><span></span><span></span></button>
</nav>
<div class="menu-overlay"><div class="menu-inner">
  <a href="/">Home</a><a href="/doctors">Doctors</a><a href="/fees">Fees</a><a href="/book">Book a visit</a>
  <div class="menu-foot muted small">Open 8am to 8pm, every day</div>
</div></div>
```

Keep it to 3 to 5 links with short labels (the island is one line; it does not wrap). Mark the current page with `class="active"` or `aria-current="page"`; the sliding marker follows it. On a one-page site whose links point at `#ids`, the marker follows the section in view by itself. The brand mark is one lowercase italic letter in a rounded square.

## Hero

Asymmetric two columns: text (1.12fr) and a leaning stack of three glass cards (0.88fr).

```html
<section class="hero">
  <div class="wrap hero-grid">
    <div class="mask">
      <span class="eyebrow reveal">Family health, booked in a minute</span>
      <h1 class="display d-1">
        <span class="mask-line"><span>See a doctor.</span></span>
        <span class="mask-line"><span>Today.</span></span>
        <span class="mask-line"><span><em>Without the wait.</em></span></span>
      </h1>
      <p class="lede reveal d2">One or two sentences: what it is, for whom, and the result.</p>
      <div class="actions reveal d3">
        <a class="btn" href="/book"><span>Book a visit</span><span class="ico"><!-- arrow svg --></span></a>
        <a class="btn ghost" href="#how"><span>See how it works</span><span class="ico"><!-- arrow svg --></span></a>
      </div>
      <div class="hero-proof reveal d4">
        <div><b data-count>38</b><span>doctors on call</span></div>
        <div><b data-count>12</b><span>minutes average wait</span></div>
        <div><b>7 days</b><span>open every week</span></div>
      </div>
    </div>
    <div class="cascade reveal d2" aria-hidden="true">
      <div class="bezel c1"><div class="core">...</div></div>
      <div class="bezel c2"><div class="core">...</div></div>
      <div class="bezel c3"><div class="core">...</div></div>
    </div>
  </div>
</section>
```

Headline: three short lines, the last (or one word) in `<em>`. Each line under about 16 characters so `d-1` type fits on a phone. The three cascade cards are small pieces of the real product: a figure with a scale bar, a short list, a colour or option strip, a next-step card. They overlap on purpose, so keep each one short: a label, one figure or two rows, one badge (about 11rem of content at most; a third row in the top card is hidden behind the second card). On phones they un-rotate and stack.

No photos available? Do not leave grey boxes. Build the cards from the system's own parts (figures, chips, a mini table, `.fit-steps`, a `.palette-strip`), or draw a simple line illustration in inline SVG with a 1.3 stroke in `currentColor`. A map becomes an address card with a link to the maps search.

Arrow icon used in buttons (thin 1.3 stroke, never a thick icon set):
```html
<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round"><path d="M7 17L17 7M9 7h8v8"/></svg>
```

## Marquee

```html
<div class="marquee" aria-hidden="true"><div class="marquee-track">
  <span>Same-day visits</span><span>Reports on your phone</span><span>Clear fees</span><span>Family records</span>
</div></div>
```
Four to six phrases of two or three words: the offer, not adjectives. Skip it for sober industries.

## Steps

```html
<section class="section" id="how"><div class="wrap steps">
  <div class="sticky">
    <span class="eyebrow reveal">How it works</span>
    <h2 class="display d-2 reveal d1">Four steps, <em>no</em> guesswork.</h2>
    <p class="lede reveal d2">One supporting sentence.</p>
  </div>
  <div data-stagger>
    <div class="step"><div class="n">01</div><div><h3>Tell us what you need</h3><p class="muted">One sentence.</p></div></div>
    <!-- 3 to 6 steps -->
  </div>
</div></section>
```
The left column stays pinned while the steps scroll past.

## Bento

A 12-column grid of uneven cards. Rows of spans that add to 12: `b-7 + b-5`, `b-4 + b-4 + b-4`, `b-6 + b-6`, `b-8 + b-4`.

```html
<div class="bento">
  <div class="bezel lift b-7"><div class="core">
    <span class="mini-label">Fees</span>
    <h3>The price, <em>before</em> you book.</h3>
    <p class="muted">One or two sentences.</p>
    <!-- the real thing: a table, a chart, chips, a meter, a mini form -->
  </div></div>
  <div class="bezel dark lift b-5"><div class="core">...</div></div>   <!-- at most one dark card -->
</div>
```
Every card: mono label, a two-line heading with one `<em>`, a sentence, and a concrete detail pinned to the bottom (`margin-top:auto`). The heading can be an `h2` or `h3`, or any element with `class="card-title"` when the heading level must differ. Useful details already styled:

- `.chips` / `.chip` for short choices; `.badge` for status words
- `.figure-big` for one large number; `.meter` > `i` (set `transform: scaleX(.72)`) for a bar; `.bars` > `.bar-row` for labelled bars
- `.fitbar` > `i` (set `left: 52%`) with a `.fit-scale` row beneath: a marker on a low / ideal / high scale
- `.fit-steps` for stages of a job (`.done`, `.now` on the rows); add `.across` for a horizontal tracker
- `.ring` for a percentage (markup is in the comment above `.ring` in `atelier.css`)
- `table.chart` for a small table; `tr.hl` highlights a row neutrally, `tr.good` in green when it means "the good one"
- `.palette-strip` for a band of colours or options that widen on hover

## Stage

The one dark, lit panel. Left: the object in a frame that tilts. Right: a glass panel with the pitch and controls.

```html
<div class="stage reveal" data-tilt-zone>
  <div class="stage-main">
    <div class="stage-frame" data-tilt><img src="demo.jpg" alt="..."></div>
  </div>
  <aside class="stage-side">
    <div><span class="eyebrow">Live demo</span><h3 class="display d-3">See your results <em>the same day.</em></h3></div>
    <p class="muted">Two sentences.</p>
    <div><span class="label">View</span><div class="chips"><span class="chip on">Summary</span><span class="chip">Details</span></div></div>
    <div style="margin-top:auto"><a class="btn light block" href="#"><span>Try it</span><span class="ico">...</span></a></div>
  </aside>
</div>
```
The glow takes the accent by default. To light it in another colour (for example the colour of the product shown), set `style="--glow: 23, 138, 108"` on `.stage`.

The frame holds anything, not only an image: a printed-menu card, a rate table, a result panel. Put a `.backdrop` (or `.backdrop.warm`, `.backdrop.night`) inside it for a studio floor. A light object inside the frame keeps normal light colours automatically. For content that should fill the left side instead of sitting centred, use `class="stage-main fill"` and `class="stage-frame wide"`. Form fields, chips, checkboxes and `.fit-steps` are all styled for the dark stage already.

## Promise cards

Three cards that step down (the second and third are pushed lower), so the row is not a flat grid.

```html
<div class="promise">
  <div class="bezel"><div class="core stack"><h3 class="display d-4">Your records stay private</h3><p class="muted">Say exactly how.</p></div></div>
  <div class="bezel"><div class="core stack">...</div></div>
  <div class="bezel"><div class="core stack">...</div></div>
</div>
```
Use for guarantees, privacy, policies: short factual promises, not features.

## Closing call to action

```html
<section class="section"><div class="wrap cta-block">
  <span class="eyebrow reveal">Ready when you are</span>
  <h2 class="display d-1 reveal d1">Feel <em>better,</em> sooner.</h2>
  <div class="reveal d2"><a class="btn accent" href="/book"><span>Book a visit</span><span class="ico">...</span></a></div>
</div></section>
```
This is where the accent button belongs. Elsewhere primary buttons are ink, except the lead button of an inner page that has no hero, which may be the accent one if it is the same conversion action.

## Booking, contact and quote forms

Put the form in a bezel card beside a short pitch (`.split`), or in the stage's side panel. One column of fields, the fewest that work, one button.

```html
<div class="split">
  <div><span class="eyebrow reveal">Book a table</span>
    <h2 class="display d-2 reveal d1">Come <em>hungry.</em></h2>
    <p class="lede reveal d2">Tuesday to Sunday, 6pm to 1am.</p></div>
  <div class="bezel reveal d2"><form class="core" novalidate style="display:flex;flex-direction:column;gap:1rem">
    <label class="field"><span>Your name</span><input class="input" name="name" required autocomplete="name"></label>
    <label class="field"><span>Phone</span><input class="input" name="phone" type="tel" required autocomplete="tel"></label>
    <label class="field"><span>Guests</span><span class="input-unit"><input class="input" name="guests" type="number" min="1" max="12" value="2"><em>people</em></span></label>
    <p class="field-error" role="alert"></p>
    <button class="btn accent block"><span>Request a table</span><span class="ico"><!-- arrow --></span></button>
  </form></div>
</div>
```

- Mark a wrong field with `aria-invalid="true"` (it gets a red ring) and say what is wrong in `.field-error`, in plain words. Errors are `--bad`, never the accent.
- Confirm success with `Atelier.toast("Request sent")` or by replacing the form with a short confirmation; do not use `alert()`.
- A static page has no server. Hand the request off to something real (a `mailto:` link, a WhatsApp link, the client's booking service) and keep those addresses in one config object. If none were supplied, show the confirmation with a visible "preview only: not sent yet" note and say so in your reply.

## Inner pages

**Page head.** Eyebrow, big title, and a short lede pushed to the right. The three are direct children of `.page-head` (no wrapper div), which is what lays them out. Buttons go in a `.actions` row right after it.
```html
<div class="page-head"><span class="eyebrow reveal">Doctors</span>
  <h1 class="display d-2 reveal d1">Find the <em>right</em> one.</h1>
  <p class="lede reveal d2">Search by name, speciality or language.</p></div>
<div class="actions reveal d3"><a class="btn accent" href="/book">...</a><a class="btn ghost" href="/fees">...</a></div>
```

**Cards.** `.bezel` > `.core` for panels; add `.tight` for compact ones, `.dark` for a night card, `.lift` for hover. Media cards: `.pcard` with a `.frame` (4:5, rounded, image zooms on hover), `.badges` top-left, `.quick` action bottom-right, then `.meta` with `.brand-l` (mono label), `.ttl` (two-line clamp) and `.price`.

**Forms.** `label.field` > `span` (mono label) + `.input`. Units inside the field: `<span class="input-unit">` > `.input` + `em`. Large search: `.search-xl` > `.input` + `.btn`; give that button an `aria-label`, because its text is hidden on phones. Checkbox: `label.check` > `input`. Segmented control: `<div class="seg">` with `button`s (one has `class="on"`); the script adds the sliding thumb and fires a `change` event with `detail.value`. Focus shows a 1.5 px ink ring plus a soft halo.

**Chips and badges.** `.chip` (add `.on` selected, `.rec` recommended in green, `.na` unavailable). `.badge` (add `.good`, `.warn`, `.accent`, `.dark`).

**Feedback.** Toasts: `Atelier.toast("Saved")`, `Atelier.toast("Could not save", "err")`. Dialog: `Atelier.modal("<h3 class='display d-4'>Title</h3><p>...</p><button class='btn plain' data-close>Close</button>")`, which handles Escape, backdrop click, focus and scroll lock (add `{ wide: true }` for a wide one). Loading: `.skel` shimmer blocks shaped like the content, not a spinner in the middle of the page. Empty state: `.empty` with a thin icon as its first child, a `d-3` line, one sentence, one button. A result that appears inside a page (a search, a tracking lookup, a calculator) is swapped in place and followed by `Atelier.refresh(container)`; `Atelier.go()` is only for changing the whole page.

## Typical page line-ups

| Site type | Line-up |
|---|---|
| Product or service landing | Island, hero, marquee, steps, bento, stage, promise, closing CTA, footer |
| Local business (clinic, salon, restaurant) | Island, hero, marquee if the trade is warm, steps ("how a visit works"), a stage holding the menu or service list, bento (prices, hours, address), promise, closing CTA with the booking form |
| Professional firm (finance, legal) | Island, hero without marquee, bento (services with real figures), a quiet stage with a case result, promise (confidentiality, fees), CTA |
| SaaS | Island, hero, marquee of capabilities, stage with the product UI, bento of features, pricing in bezel cards, CTA |
| Catalogue or listings | Island, page head with `.search-xl`, filter chips, `.products` grid of `.pcard`, detail page with the image as shared element |
| Pricing or services page | Island, page head with actions, rate cards in a bento (one `figure-big` price each, a small table), steps, a stage with a calculator or comparison, promise (what is and is not included), closing CTA |
| Lookup or tool page (tracking, calculator, checker) | Island, page head, `.search-xl` with sample chips, an `.empty` state, the result on a stage (`.fit-steps.across` for stages), steps explaining the result |
| Dashboard or portal | Island, page head, a 12-column grid of bezel cards (figures with count-up, meters, tables), no marquee, no stage |

A site with no home page yet still gets the island; link the brand to the first page.
