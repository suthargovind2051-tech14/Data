/* ATELIER motion layer (no dependencies, ~4 KB). Load with <script src="motion.js" defer></script>.
   It only ever animates transform and opacity, backs off for prefers-reduced-motion, and uses
   IntersectionObserver instead of scroll listeners. Everything is opt-in through classes/attributes:

     .reveal [.d1-.d5]        fades up into place when it scrolls into view (d1..d5 = later)
     .mask > .mask-line>span  headline lines slide up from behind a mask
     [data-stagger]           its children enter one after another (also .products, .bento, .recs)
     .btn / .icon-btn         lean a few pixels towards the pointer (magnetic)
     .bezel.lift              an edge light follows the pointer
     [data-parallax]          children with --depth shift with the pointer (hero card stacks)
     [data-tilt]              leans towards the pointer in 3D (stage frames)
     [data-count]             a number counts up the first time it is seen
     .island-links            the active marker slides between links (and follows the section
                              in view when the links point at #ids on the same page)
     .seg                     segmented control with a sliding thumb; fires "change"
     img.fade                 fades in once loaded
     .marquee-track           content is doubled automatically so the loop is seamless

   Call Atelier.refresh(root) after adding content to the page (a list that loads later, a result
   panel). Use Atelier.go(fn) only when the whole page changes. Also: Atelier.toast("Saved"),
   Atelier.toast("Could not save", "err"), Atelier.modal("<h3>...</h3>"). */
(function () {
  const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
  const fine = matchMedia("(hover: hover) and (pointer: fine)").matches;
  const GRIDS = "[data-stagger], .products, .bento, .recs, .promise";

  let io = null, countIO = null, lastPill = null;

  function reveal(root) {
    io = io || new IntersectionObserver((ents) => ents.forEach((e) => {
      if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
    }), { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    root.querySelectorAll(".reveal:not(.in), .mask:not(.in)").forEach((el) => io.observe(el));
  }

  function stagger(root) {
    root.querySelectorAll(GRIDS).forEach((grid) => {
      let i = 0;
      for (const el of grid.children) {
        if (el.dataset.st) continue;
        el.dataset.st = "1";
        if (!el.classList.contains("reveal")) el.classList.add("reveal");
        if (!el.style.getPropertyValue("--i")) el.style.setProperty("--i", Math.min(i, 9));
        i++;
      }
    });
  }

  function images(root) {
    root.querySelectorAll("img:not(.ld)").forEach((im) => { if (im.complete) im.classList.add("ld"); });
  }

  function counts(root) {
    if (calm) return;
    countIO = countIO || new IntersectionObserver((ents) => ents.forEach((en) => {
      if (!en.isIntersecting) return;
      countIO.unobserve(en.target);
      const el = en.target, to = +el.dataset.to, t0 = performance.now(), dur = 1400;
      const step = (t) => {
        const k = Math.min(1, (t - t0) / dur), e = 1 - Math.pow(1 - k, 4);
        el.textContent = Math.round(to * e).toLocaleString(document.documentElement.lang || undefined);
        if (k < 1) requestAnimationFrame(step);
      };
      requestAnimationFrame(step);
    }), { threshold: 0.6 });
    root.querySelectorAll("[data-count]").forEach((el) => {
      const txt = (el.dataset.count || el.textContent).trim().replace(/,/g, "");
      if (!/^\d{1,9}$/.test(txt) || el.dataset.to) return;
      el.dataset.to = txt;
      el.textContent = "0";
      countIO.observe(el);
    });
  }

  function marquees(root) {
    root.querySelectorAll(".marquee-track:not([data-doubled])").forEach((t) => {
      t.dataset.doubled = "1";
      t.innerHTML += t.innerHTML;
    });
  }

  // slide the nav's active marker from where it was to the current link
  function navPill(links) {
    if (!links) return;
    links.querySelector(".pill")?.remove();
    const active = links.querySelector("a.active, a[aria-current='page']");
    const pill = document.createElement("span");
    pill.className = "pill";
    if (lastPill) { pill.style.setProperty("--x", lastPill.x + "px"); pill.style.setProperty("--w", lastPill.w + "px"); pill.style.setProperty("--o", 1); }
    links.prepend(pill);
    const place = () => {
      if (!active) { pill.style.setProperty("--o", 0); lastPill = null; return; }
      lastPill = { x: active.offsetLeft, w: active.offsetWidth };
      pill.style.setProperty("--x", lastPill.x + "px"); pill.style.setProperty("--w", lastPill.w + "px"); pill.style.setProperty("--o", 1);
    };
    if (lastPill && !calm) requestAnimationFrame(() => requestAnimationFrame(place)); else place();
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(() => { if (pill.isConnected) place(); });
  }

  function pointer() {
    if (calm || !fine) return;
    let magnet = null, raf = 0, ev = null;
    const drop = () => { if (magnet) { magnet.style.removeProperty("--mx"); magnet.style.removeProperty("--my"); magnet = null; } };
    const tick = () => {
      raf = 0;
      const e = ev;
      if (!e || !e.target.closest) return;
      const t = e.target.closest(".btn, .icon-btn");
      if (magnet && magnet !== t) drop();
      if (t && !t.closest(".search-xl")) {
        const r = t.getBoundingClientRect();
        t.style.setProperty("--mx", (((e.clientX - r.left) / r.width - 0.5) * 8).toFixed(2) + "px");
        t.style.setProperty("--my", (((e.clientY - r.top) / r.height - 0.5) * 6).toFixed(2) + "px");
        magnet = t;
      }
      const card = e.target.closest(".bezel.lift");
      if (card) {
        const r = card.getBoundingClientRect();
        card.style.setProperty("--sx", (e.clientX - r.left).toFixed(0) + "px");
        card.style.setProperty("--sy", (e.clientY - r.top).toFixed(0) + "px");
      }
      document.querySelectorAll("[data-parallax], .cascade").forEach((p) => {
        p.style.setProperty("--px", (e.clientX / innerWidth - 0.5).toFixed(3));
        p.style.setProperty("--py", (e.clientY / innerHeight - 0.5).toFixed(3));
      });
      const tilt = e.target.closest("[data-tilt-zone]");
      if (tilt) {
        const frame = tilt.querySelector("[data-tilt]");
        if (frame) {
          const r = frame.getBoundingClientRect();
          const nx = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / (r.width / 2)));
          const ny = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height / 2)) / (r.height / 2)));
          frame.style.setProperty("--ry", (nx * 3.2).toFixed(2) + "deg");
          frame.style.setProperty("--rx", (-ny * 2.4).toFixed(2) + "deg");
        }
      }
    };
    document.addEventListener("pointermove", (e) => { ev = e; if (!raf) raf = requestAnimationFrame(tick); }, { passive: true });
    document.addEventListener("pointerleave", drop);
  }

  // one-page sites: the nav marker follows the section in view (links that point at #ids)
  let spy = null;
  function scrollSpy() {
    const links = document.querySelector(".island-links");
    if (!links || spy) return;
    const map = new Map();
    links.querySelectorAll('a[href^="#"]').forEach((a) => {
      const el = a.getAttribute("href").length > 1 && document.getElementById(a.getAttribute("href").slice(1));
      if (el) map.set(el, a);
    });
    if (map.size < 2) return;
    spy = new IntersectionObserver((ents) => ents.forEach((en) => {
      if (!en.isIntersecting) return;
      links.querySelectorAll("a").forEach((a) => a.classList.toggle("active", a === map.get(en.target)));
      navPill(links);
    }), { rootMargin: "-35% 0px -55% 0px" });
    map.forEach((_, el) => spy.observe(el));
  }

  // segmented control: <div class="seg"><button class="on">A</button><button>B</button></div>
  // fires a "change" event on the container with detail.value (the button's data-v or its text)
  function segs(root) {
    root.querySelectorAll(".seg:not([data-seg])").forEach((el) => {
      el.dataset.seg = "1";
      const thumb = document.createElement("span");
      thumb.className = "thumb";
      el.prepend(thumb);
      const paint = () => {
        const on = el.querySelector("button.on") || el.querySelector("button");
        if (!on) return;
        on.classList.add("on");
        thumb.style.left = "0px"; thumb.style.width = on.offsetWidth + "px"; thumb.style.transform = "translateX(" + on.offsetLeft + "px)";
      };
      el.addEventListener("click", (e) => {
        const b = e.target.closest("button");
        if (!b || b.classList.contains("on")) return;
        el.querySelectorAll("button").forEach((x) => x.classList.toggle("on", x === b));
        paint();
        el.dispatchEvent(new CustomEvent("change", { detail: { value: b.dataset.v || b.textContent.trim() } }));
      });
      requestAnimationFrame(paint);
      if (window.ResizeObserver) new ResizeObserver(paint).observe(el);
    });
  }

  /** A short message at the bottom of the screen. type "err" for errors. */
  function toast(message, type, ms) {
    let box = document.querySelector(".toasts");
    if (!box) { box = document.createElement("div"); box.className = "toasts"; box.setAttribute("aria-live", "polite"); document.body.appendChild(box); }
    const el = document.createElement("div");
    el.className = "toast" + (type === "err" ? " err" : "");
    el.textContent = message;
    box.appendChild(el);
    setTimeout(() => { el.classList.add("out"); setTimeout(() => el.remove(), 450); }, ms || (type === "err" ? 5000 : 3200));
  }

  /** A dialog: Atelier.modal("<h3>...</h3>", { wide: false }). Esc, backdrop click or [data-close] closes it. */
  function modal(html, opts) {
    opts = opts || {};
    let root = document.querySelector(".modal-root");
    if (!root) { root = document.createElement("div"); root.className = "modal-root"; document.body.appendChild(root); }
    const opener = document.activeElement;
    const el = document.createElement("div");
    el.className = "modal" + (opts.wide ? " wide" : "");
    el.setAttribute("role", "dialog"); el.setAttribute("aria-modal", "true");
    el.innerHTML = '<div class="bezel"><div class="core">' + html + "</div></div>";
    root.appendChild(el);
    document.body.style.overflow = "hidden";
    const focusables = () => [...el.querySelectorAll('a[href], button:not([disabled]), input, select, textarea, [tabindex]:not([tabindex="-1"])')];
    const close = () => {
      el.classList.add("out");
      document.removeEventListener("keydown", onKey);
      setTimeout(() => { el.remove(); if (!root.children.length) document.body.style.overflow = ""; if (opener && opener.focus) opener.focus(); }, 340);
      if (opts.onClose) opts.onClose();
    };
    const onKey = (e) => {
      if (e.key === "Escape") return close();
      if (e.key !== "Tab") return;                      // keep the keyboard inside the dialog
      const f = focusables();
      if (!f.length) return;
      if (e.shiftKey && document.activeElement === f[0]) { e.preventDefault(); f[f.length - 1].focus(); }
      else if (!e.shiftKey && document.activeElement === f[f.length - 1]) { e.preventDefault(); f[0].focus(); }
    };
    document.addEventListener("keydown", onKey);
    el.addEventListener("click", (e) => { if (e.target === el || e.target.closest("[data-close]")) close(); });
    (focusables()[0] || el).focus();
    refresh(el);
    return { el, close };
  }

  function refresh(root) {
    root = root || document;
    marquees(root);
    stagger(root);
    images(root);
    counts(root);
    segs(root);
    reveal(root);
    navPill(document.querySelector(".island-links"));
  }

  /** Swap page content with the page-change animation (single-page apps). */
  function go(update) {
    if (document.startViewTransition && !calm) return document.startViewTransition(update).finished.then(() => refresh());
    return Promise.resolve(update()).then(() => refresh());
  }

  function init() {
    document.addEventListener("load", (e) => { if (e.target.tagName === "IMG") e.target.classList.add("ld"); }, true);
    document.addEventListener("error", (e) => { if (e.target.tagName === "IMG") e.target.classList.add("ld"); }, true);
    pointer();
    refresh(document);
    scrollSpy();
    // mobile menu: a .burger button toggles .menu-overlay
    const burger = document.querySelector(".burger"), menu = document.querySelector(".menu-overlay");
    if (burger && menu) {
      const set = (open) => {
        menu.classList.toggle("open", open); burger.classList.toggle("open", open);
        burger.setAttribute("aria-expanded", String(open)); document.body.style.overflow = open ? "hidden" : "";
      };
      burger.addEventListener("click", () => set(!menu.classList.contains("open")));
      menu.addEventListener("click", (e) => { if (e.target.closest("a")) set(false); });
      menu.querySelectorAll("a").forEach((a, i) => (a.style.transitionDelay = 0.06 * i + 0.08 + "s"));
    }
  }

  window.Atelier = { init, refresh, go, navPill, toast, modal };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init); else init();
})();
