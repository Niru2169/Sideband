"""Generate Android adaptive launcher icons (background, foreground, monochrome)
and a multi-shape preview sheet from icons/SidebandIconFull.png.

The source image is 2048x2048 with white artefacts in the outer corners from a
rounded mask, so we apply a feathered circular alpha mask inside the outer edge
and composite onto a solid background sampled from a dark interior patch.

Usage:
    set PYTHONPATH=D:\\DevTools\\pylibs
    python tools/make_icons.py
"""

from pathlib import Path
import statistics
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "icons" / "SidebandIconSolid.png"
RES = ROOT / "app" / "src" / "main" / "res"
PREVIEW_OUT = Path(
    r"C:\Users\User\.gemini\antigravity\brain\09110844-8731-4e0d-b420-69241398b119\scratch\icon_preview.png"
)

MIPMAP_SIZES = {
    "mipmap-mdpi": 108,
    "mipmap-hdpi": 162,
    "mipmap-xhdpi": 216,
    "mipmap-xxhdpi": 324,
    "mipmap-xxxhdpi": 432,
}


def sample_bg_color(img: Image.Image) -> tuple[int, int, int]:
    # Median over dark interior patch away from the white corner artifacts and circles
    rgb = img.convert("RGB")
    rs, gs, bs = [], [], []
    for y in range(250, 350):
        for x in range(900, 1150):
            r, g, b = rgb.getpixel((x, y))
            rs.append(r)
            gs.append(g)
            bs.append(b)
    return (
        int(statistics.median(rs)),
        int(statistics.median(gs)),
        int(statistics.median(bs)),
    )


def find_artwork_bounds(img: Image.Image, bg: tuple[int, int, int]) -> tuple[int, int, int, int]:
    rgb = img.convert("RGB")
    w, h = rgb.size
    # Restrict search to interior circle radius 920 to skip white corners
    cx, cy = w / 2, h / 2
    min_x, min_y, max_x, max_y = w, h, 0, 0
    for y in range(0, h, 2):
        for x in range(0, w, 2):
            if (x - cx) ** 2 + (y - cy) ** 2 > 920 ** 2:
                continue
            r, g, b = rgb.getpixel((x, y))
            dist = abs(r - bg[0]) + abs(g - bg[1]) + abs(b - bg[2])
            if dist > 45:
                if x < min_x:
                    min_x = x
                if x > max_x:
                    max_x = x
                if y < min_y:
                    min_y = y
                if y > max_y:
                    max_y = y
    return (min_x, min_y, max_x, max_y)


def build_feathered_circle_mask(size: int, r_inner: float, r_outer: float) -> Image.Image:
    # Build at 1x using exact distance formula (fast enough at 2048? Use 512 then upscale smoothly)
    small = 512
    scale = small / size
    ri = r_inner * scale
    ro = r_outer * scale
    cx = cy = (small - 1) / 2.0
    mask = Image.new("L", (small, small), 0)
    px = mask.load()
    for y in range(small):
        dy = y - cy
        for x in range(small):
            dx = x - cx
            d = (dx * dx + dy * dy) ** 0.5
            if d <= ri:
                px[x, y] = 255
            elif d >= ro:
                px[x, y] = 0
            else:
                t = (d - ri) / (ro - ri)
                # smoothstep
                s = 1.0 - (t * t * (3.0 - 2.0 * t))
                px[x, y] = int(round(s * 255))
    return mask.resize((size, size), Image.Resampling.BICUBIC)


def build_monochrome_layer(fg: Image.Image, bg: tuple[int, int, int]) -> Image.Image:
    # Extract bright strokes and minus sign as pure white with smooth alpha
    rgba = fg.convert("RGBA")
    w, h = rgba.size
    mono = Image.new("RGBA", (w, h), (255, 255, 255, 0))
    src_px = rgba.load()
    dst_px = mono.load()
    for y in range(h):
        for x in range(w):
            r, g, b, a = src_px[x, y]
            if a == 0:
                continue
            lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
            # Threshold out the dark navy background (~15-35) and keep neon strokes/fills
            # Use max channel too so saturated blue/indigo strokes stay crisp
            val = max(lum, max(r, g, b) * 0.75)
            norm = (val - 55.0) / 115.0
            if norm <= 0.0:
                alpha = 0
            elif norm >= 1.0:
                alpha = a
            else:
                alpha = int(round(norm * a))
            if alpha > 0:
                dst_px[x, y] = (255, 255, 255, alpha)
    return mono


def make_shape_mask(shape: str, size: int) -> Image.Image:
    # Draw at 4x for crisp antialiasing
    hi = size * 4
    mask = Image.new("L", (hi, hi), 0)
    draw = ImageDraw.Draw(mask)
    if shape == "circle":
        draw.ellipse((0, 0, hi - 1, hi - 1), fill=255)
    elif shape == "rounded":
        r = int(hi * 0.22)
        draw.rounded_rectangle((0, 0, hi - 1, hi - 1), radius=r, fill=255)
    elif shape == "squircle":
        # Superellipse |x|^4 + |y|^4 <= 1
        pts = []
        import math
        steps = 256
        half = (hi - 1) / 2.0
        for i in range(steps):
            t = 2 * math.pi * i / steps
            c, s = math.cos(t), math.sin(t)
            x = half + half * math.copysign(abs(c) ** 0.5, c)
            y = half + half * math.copysign(abs(s) ** 0.5, s)
            pts.append((x, y))
        draw.polygon(pts, fill=255)
    elif shape == "teardrop":
        # Top-left, top-right, bottom-left rounded (50%), bottom-right tighter (12%)
        r_big = hi // 2
        draw.ellipse((0, 0, hi - 1, hi - 1), fill=255)
        draw.pieslice((0, 0, hi - 1, hi - 1), 0, 90, fill=0)
        # Fill bottom-right quadrant with a smaller corner radius
        r_small = int(hi * 0.14)
        draw.rectangle((hi // 2, hi // 2, hi - 1 - r_small, hi - 1), fill=255)
        draw.rectangle((hi // 2, hi // 2, hi - 1, hi - 1 - r_small), fill=255)
        draw.ellipse(
            (hi - 1 - 2 * r_small, hi - 1 - 2 * r_small, hi - 1, hi - 1),
            fill=255,
        )
    return mask.resize((size, size), Image.Resampling.LANCZOS)


def main() -> None:
    src = Image.open(SRC).convert("RGBA")
    w, h = src.size
    print(f"Source size: {w}x{h}")

    bg = sample_bg_color(src)
    bg_hex = f"#{bg[0]:02X}{bg[1]:02X}{bg[2]:02X}"
    print(f"Sampled background color: {bg_hex} {bg}")

    bounds = find_artwork_bounds(src, bg)
    art_w = bounds[2] - bounds[0]
    art_h = bounds[3] - bounds[1]
    art_cx = (bounds[0] + bounds[2]) / 2.0
    art_cy = (bounds[1] + bounds[3]) / 2.0
    print(f"Artwork bounds: {bounds} (size {art_w}x{art_h}, center {art_cx:.1f},{art_cy:.1f})")

    # Fit artwork width into ~62% of adaptive icon canvas (safe zone is 66/108 = 61.1%;
    # with circles spanning width ~art_w, 64/108 gives generous margin while staying bold).
    target_fraction = 62.0 / 108.0
    canvas_s = int(round(max(art_w, art_h) / target_fraction))
    print(f"Adaptive canvas side S: {canvas_s}")

    # Feathered circular alpha mask on source image so corners vanish cleanly
    circle_mask = build_feathered_circle_mask(w, r_inner=870, r_outer=990)
    src_masked = src.copy()
    src_masked.putalpha(circle_mask)

    fg_canvas = Image.new("RGBA", (canvas_s, canvas_s), (0, 0, 0, 0))
    paste_x = int(round(canvas_s / 2.0 - art_cx))
    paste_y = int(round(canvas_s / 2.0 - art_cy))
    fg_canvas.alpha_composite(src_masked, (paste_x, paste_y))

    # Build monochrome from downscaled 432x432 fg so it is fast and smooth
    fg_432 = fg_canvas.resize((432, 432), Image.Resampling.LANCZOS)
    mono_432 = build_monochrome_layer(fg_432, bg)

    # Write background color XML
    values_dir = RES / "values"
    values_dir.mkdir(parents=True, exist_ok=True)
    (values_dir / "ic_launcher_background.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n'
        f"<resources>\n"
        f'    <color name="ic_launcher_background">{bg_hex}</color>\n'
        f"</resources>\n",
        encoding="utf-8",
    )

    # Write mipmap layers
    for folder, size in MIPMAP_SIZES.items():
        out_dir = RES / folder
        out_dir.mkdir(parents=True, exist_ok=True)
        fg_out = fg_canvas.resize((size, size), Image.Resampling.LANCZOS)
        fg_out.save(out_dir / "ic_launcher_foreground.png", optimize=True)
        mono_out = mono_432.resize((size, size), Image.Resampling.LANCZOS)
        mono_out.save(out_dir / "ic_launcher_monochrome.png", optimize=True)

    # Write adaptive icon XMLs (minSdk 31 -> anydpi is fine)
    anydpi_dir = RES / "mipmap-anydpi"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    adaptive_xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@color/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />\n'
        "</adaptive-icon>\n"
    )
    (anydpi_dir / "ic_launcher.xml").write_text(adaptive_xml, encoding="utf-8")
    (anydpi_dir / "ic_launcher_round.xml").write_text(adaptive_xml, encoding="utf-8")

    # Build verification preview sheet
    # Viewport for adaptive icons is the center 72/108 of the 108dp canvas
    full_comp = Image.new("RGBA", (432, 432), bg + (255,))
    full_comp.alpha_composite(fg_432)
    vp_start = int(round(432 * (18 / 108)))
    vp_end = int(round(432 * (90 / 108)))
    viewport = full_comp.crop((vp_start, vp_start, vp_end, vp_end))

    # Themed monochrome preview (Material You light green/indigo tint)
    themed_bg = (30, 36, 56, 255)
    themed_fg_color = (165, 195, 255)
    mono_tinted = Image.new("RGBA", (432, 432), themed_fg_color + (255,))
    mono_tinted.putalpha(mono_432.split()[3])
    mono_comp = Image.new("RGBA", (432, 432), themed_bg)
    mono_comp.alpha_composite(mono_tinted)
    mono_vp = mono_comp.crop((vp_start, vp_start, vp_end, vp_end))

    tile = 220
    pad = 24
    shapes = ["circle", "squircle", "rounded", "teardrop", "monochrome"]
    sheet = Image.new("RGBA", (pad + len(shapes) * (tile + pad), tile + 2 * pad), (235, 238, 244, 255))
    for i, shape in enumerate(shapes):
        x0 = pad + i * (tile + pad)
        if shape == "monochrome":
            src_vp = mono_vp.resize((tile, tile), Image.Resampling.LANCZOS)
            mask = make_shape_mask("circle", tile)
        else:
            src_vp = viewport.resize((tile, tile), Image.Resampling.LANCZOS)
            mask = make_shape_mask(shape, tile)
        tile_img = Image.new("RGBA", (tile, tile), (0, 0, 0, 0))
        tile_img.paste(src_vp, (0, 0), mask)
        sheet.alpha_composite(tile_img, (x0, pad))

    PREVIEW_OUT.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(PREVIEW_OUT)
    print(f"Wrote preview to {PREVIEW_OUT}")


if __name__ == "__main__":
    main()
