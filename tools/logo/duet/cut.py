"""A logo without its background, with a soft shadow under it."""
from PIL import Image, ImageChops, ImageFilter
def cut(folder, name, size):
    im = Image.open(folder / f"{name}_cut.png").convert("RGBA"); m = Image.open(folder / f"{name}_mask.png").getchannel("A")
    rgb = im.convert("RGB"); n = im.width; im = rgb.convert("RGBA"); im.putalpha(m)
    sh = Image.new("RGBA", im.size)
    for down, blur, much in ((.010, .007, .45), (.030, .019, .5)):
        a = ImageChops.offset(m, 0, round(n * down)).filter(ImageFilter.GaussianBlur(n * blur)).point(lambda v: round(v * much))
        one = Image.new("RGBA", im.size, (0, 0, 0, 0)); one.putalpha(a); sh = Image.alpha_composite(sh, one)
    out = Image.alpha_composite(sh, im)
    x0, y0, x1, y1 = m.getbbox(); s = round(max(x1 - x0, y1 - y0) * 1.25); cx = (x0 + x1) // 2; cy = (y0 + y1) // 2 + round(n * .012)
    return out.crop((cx - s // 2, cy - s // 2, cx - s // 2 + s, cy - s // 2 + s)).resize((size, size), Image.LANCZOS)
