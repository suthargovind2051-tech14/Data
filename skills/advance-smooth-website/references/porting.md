# Using the system outside plain HTML

The system is CSS variables plus class names plus one small script, so it ports cleanly. Keep the tokens as CSS variables in every stack: that is what makes palette switching work.

## Tailwind

Keep `atelier.css` and `palettes.css` as global stylesheets and map the tokens into the theme so utilities use them:

```js
// tailwind.config.js (v3). In v4, declare the same names in @theme.
theme: { extend: {
  colors: { paper: "var(--paper)", "paper-2": "var(--paper-2)", card: "var(--card)", ink: "var(--ink)", "ink-2": "var(--ink-2)",
            muted: "var(--muted)", accent: "var(--accent)", "accent-ink": "var(--accent-ink)", night: "var(--night)" },
  fontFamily: { display: "var(--display)", serif: "var(--serif)", sans: "var(--sans)", mono: "var(--mono)" },
  borderRadius: { xl: "var(--r-xl)", lg: "var(--r-lg)", md: "var(--r-md)" },
  transitionTimingFunction: { spring: "cubic-bezier(.32,.72,0,1)", soft: "cubic-bezier(.22,1,.36,1)", snap: "cubic-bezier(.65,0,.35,1)" },
} }
```
Use the component classes (`bezel`, `core`, `btn`, `island`, `reveal`) as they are and Tailwind utilities for layout and spacing. Do not rebuild the double-bezel card from utilities on every use; it is the same card everywhere.

## React, Next.js, Vue

- Import the two stylesheets once at the root. Load fonts through the framework's font loader with the same family names, or keep the Google Fonts link.
- Load `motion.js` once on the client. After each route change or after data renders new lists, call `window.Atelier.refresh(containerEl)` (for example in a `useEffect` on the route). For route changes, wrap the navigation in `Atelier.go(...)` or the framework's own view-transition support.
- Small wrapper components are worth having: `Card` (bezel + core), `Button` (label + nested icon), `Eyebrow`, `Headline` (splits lines into `mask-line` spans).
- Server rendering: `.reveal` elements start at opacity 0 and need the script to appear. If content must be visible without JavaScript, add a `<noscript><style>.reveal,.mask-line>span{opacity:1;transform:none}</style></noscript>`.

## Odoo website and QWeb pages

- Put `atelier.css`, `palettes.css` and `motion.js` in the module's `static/src/` and add them to the `web.assets_frontend` bundle in the manifest. Set the palette with a `data-palette` attribute on a wrapper `div` around the page content (Odoo owns the `<html>` tag); every token is inherited from that wrapper. Move the `body::before` background wash onto that wrapper too if the theme's own background must stay.
- Odoo compiles SCSS with libsass. If you convert the CSS to SCSS, `min()` / `max()` / `clamp()` with mixed units and bare percentage-and-pixel maths break the whole frontend bundle silently. Keep the file as plain `.css`, or wrap such values in `unquote("clamp(...)")`.
- Odoo's minifier breaks template literals nested inside `${}` once bundled. In any page script, build inner strings first and interpolate the variable.
- Scope everything under a page class (for example `.atelier-page .btn`) if the page lives inside the standard website layout, because Bootstrap also defines `.btn`, `.badge` and `.row`. For a standalone page served by its own controller route, no scoping is needed.
- Prices and other standing content rules of the host project still apply; this skill only sets the look.

## WordPress and other CMS themes

Enqueue the two stylesheets and the script, set `data-palette` on `<html>` through the theme, and use the section recipes as block patterns or template parts. Scope under a wrapper class if a page builder injects its own button and grid styles.

## Email and PDF

Not supported as-is: no variables, no motion. Carry over only the palette hex values, the type pairing (with web-safe fallbacks) and the one-accent rule.
