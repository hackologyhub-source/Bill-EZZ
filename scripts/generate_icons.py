"""Regenerates every launcher icon, splash logo and in-app logo from branding/billezz-pro-logo.png.
Run from anywhere:  python3 scripts/generate_icons.py      (needs: pip install pillow)"""
import os
from PIL import Image, ImageDraw

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res")
WWW = os.path.join(ROOT, "app", "src", "main", "assets", "www")
logo = Image.open(os.path.join(ROOT, "branding", "billezz-pro-logo.png")).convert("RGBA")
_px = logo.load()                                   # the artwork's "white" is 253-254: make it pure white
for _y in range(logo.height):
    for _x in range(logo.width):
        _r, _g, _b, _a = _px[_x, _y]
        if min(_r, _g, _b) >= 250:
            _px[_x, _y] = (255, 255, 255, 255)

def fit(img, size):
    return img.resize((size, size), Image.LANCZOS)

def save(img, *parts):
    p = os.path.join(*parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p, optimize=True)

DENS = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
for d, k in DENS.items():
    # Legacy icon (Android 7.1 and older): the whole logo on white, rounded square
    s = int(48 * k)
    base = Image.new("RGBA", (s, s), (255, 255, 255, 255))
    base.alpha_composite(fit(logo, int(s * 0.96)), (int(s * 0.02), int(s * 0.02)))
    m = Image.new("L", (s * 4, s * 4), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, s * 4 - 1, s * 4 - 1), radius=int(s * 4 * 0.18), fill=255)
    sq = Image.new("RGBA", (s, s), (0, 0, 0, 0)); sq.paste(base, (0, 0), m.resize((s, s), Image.LANCZOS))
    save(sq, RES, "mipmap-%s" % d, "ic_launcher.png")
    m = Image.new("L", (s * 4, s * 4), 0)
    ImageDraw.Draw(m).ellipse((0, 0, s * 4 - 1, s * 4 - 1), fill=255)
    rd = Image.new("RGBA", (s, s), (0, 0, 0, 0)); rd.paste(base, (0, 0), m.resize((s, s), Image.LANCZOS))
    save(rd, RES, "mipmap-%s" % d, "ic_launcher_round.png")
    # Adaptive foreground: 108dp canvas, logo in the centre (safe zone), white background colour behind it
    f = int(108 * k)
    fg = Image.new("RGBA", (f, f), (255, 255, 255, 0))
    inner = int(f * 0.62)
    fg.alpha_composite(fit(logo, inner), ((f - inner) // 2, (f - inner) // 2))
    save(fg, RES, "mipmap-%s" % d, "ic_launcher_foreground.png")

# Splash logo shown while the app starts
save(fit(logo, 600), RES, "drawable", "logo_full.png")

# Web assets used inside the app
save(fit(logo, 512), WWW, "icon-512.png")
save(fit(logo, 192), WWW, "icon-192.png")
save(fit(logo, 512), WWW, "logo.png")
mark = logo.crop((150, 20, 1110, 590))                     # terminal + swoosh, no text
side = Image.new("RGBA", (mark.width, mark.width), (255, 255, 255, 255))
side.alpha_composite(mark, (0, (mark.width - mark.height) // 2))
save(side.resize((160, 160), Image.LANCZOS), WWW, "logo-mark.png")

# Play Store listing icon
save(fit(logo, 512), ROOT, "branding", "play-store-icon-512.png")
print("icons generated")
