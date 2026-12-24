// Draws the launcher icons, the mark and the TV banner: node tools/logo/draw.js (needs Playwright and the Inter font).
const { chromium } = require('playwright'), path = require('path')
const R = path.join(__dirname, '../../vids/src/main/res')
const BG = '#0f0f12', BARS = [[32, 31, 46, '#ff1e2d'], [45, 38, 32, '#ff3f48'], [58, 44.5, 19, '#ff6a6c'], [71, 51, 6, '#ff9a98']]
const bars = `<g stroke-width="8.5" stroke-linecap="round" transform="translate(54 54) scale(.82) translate(-51 -54)">${BARS.map(([x, y, h, c]) => `<path d="M${x} ${y}v${h}" stroke="${c}"/>`).join('')}</g>`
const svg = (s, inner, box = '0 0 108 108') => `<svg width="${s}" height="${s}" viewBox="${box}" style="display:block">${inner}</svg>`
const back = `<rect width="108" height="108" fill="${BG}"/>`
;(async () => {
  const b = await chromium.launch(), p = await b.newPage()
  const shot = async (file, w, h, html, clear) => {
    await p.setViewportSize({ width: w, height: h })
    await p.setContent(`<body style="margin:0;${clear ? '' : `background:${BG}`}">${html}`)
    await p.evaluate(() => document.fonts.ready)
    await p.screenshot({ path: path.join(R, file), omitBackground: !!clear })
  }
  for (const [d, s] of Object.entries({ mdpi: 108, hdpi: 162, xhdpi: 216, xxhdpi: 324, xxxhdpi: 432 })) {
    await shot(`mipmap-${d}/ic_launcher_bg.png`, s, s, svg(s, back))
    await shot(`mipmap-${d}/ic_launcher_fg.png`, s, s, svg(s, bars), true)
  }
  await shot('drawable-nodpi/brand_mark.png', 384, 384, svg(384, back + bars, '18 18 72 72'))
  for (const [d, k] of [['xhdpi', 1], ['xxxhdpi', 2]])
    await shot(`drawable-${d}/tv_banner.png`, 640 * k, 360 * k, `<div style="height:${360 * k}px;display:flex;align-items:center;justify-content:center;gap:${22 * k}px;font:700 ${112 * k}px Inter;letter-spacing:-.035em;color:#fff">${svg(190 * k, bars, '26 26 56 56')}Vidzy</div>`)
  await b.close()
})()
