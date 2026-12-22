#!/usr/bin/env python3
"""
从品牌原图生成各平台图标（需要 Pillow：pip install pillow）。

  distribution/brand/logo-source.png   App LOGO 原图（含“途脉 Transit Pulse”字样）
  distribution/brand/icon-source.png   App ICON 原图

原图是方形画布上的圆角方块，四角为纯色底（LOGO 黑色、ICON 白色），这里把四角抠成透明。
换图后重新运行：python3 scripts/generate-brand-assets.py
"""
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
BRAND = ROOT / "distribution/brand"
APPS = ["passenger", "driver", "admin"]


def cut_corners(src: Path) -> Image.Image:
    """四角纯色底 → 透明：从四个角做颜色泛洪，边缘做 1px 羽化。"""
    im = Image.open(src).convert("RGB")
    w, h = im.size
    marker = (255, 0, 255)
    filled = im.copy()
    for corner in [(0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)]:
        ImageDraw.floodfill(filled, corner, marker, thresh=90)
    diff = ImageChops.difference(filled, Image.new("RGB", im.size, marker)).convert("L")
    alpha = diff.point(lambda v: 255 if v > 0 else 0).filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(1))
    out = im.convert("RGBA")
    out.putalpha(alpha)
    return out


def inner_square(src: Path, inset_ratio: float = 0.075) -> Image.Image:
    """去掉圆角后的满版方图（iOS 图标、Android 自适应图标用，系统自己会裁圆角）。"""
    im = Image.open(src).convert("RGB")
    w, h = im.size
    d = int(w * inset_ratio)
    return im.crop((d, d, w - d, h - d))


def save(im: Image.Image, path: Path, size: int | None = None):
    path.parent.mkdir(parents=True, exist_ok=True)
    if size:
        im = im.resize((size, size), Image.LANCZOS)
    im.save(path, optimize=True)


def main():
    logo = cut_corners(BRAND / "logo-source.png")
    icon = cut_corners(BRAND / "icon-source.png")
    full = inner_square(BRAND / "icon-source.png")

    save(logo, BRAND / "logo.png", 1024)
    save(icon, BRAND / "icon.png", 1024)
    save(full, BRAND / "icon-ios-1024.png", 1024)  # App Store / Xcode AppIcon（不透明、无圆角）
    for a in APPS:  # 三端 iOS 工程的 AppIcon
        save(full, ROOT / f"apps/{a}/iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/icon-1024.png", 1024)

    # ---------- Android 自适应图标（minSdk 26，全部走 adaptive） ----------
    # 108dp 图层，中心 72dp 可见（圆形遮罩直径 72dp）。主体缩到 66dp 安全区，图钉、车头在圆形遮罩下也不被裁；
    # 背景层是同一张图放大后高斯模糊，前景边缘羽化，两层自然衔接，任何遮罩形状都看不到接缝。
    for a in APPS:
        res = ROOT / f"apps/{a}/androidApp/src/main/res"
        for dpi, scale in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
            layer = round(108 * scale)
            art = round(66 * scale)
            back = ImageEnhance.Brightness(full.resize((layer, layer), Image.LANCZOS).filter(ImageFilter.GaussianBlur(layer / 10))).enhance(0.78)
            save(back, res / f"mipmap-{dpi}/ic_launcher_background.png")
            fg = Image.new("RGBA", (layer, layer), (0, 0, 0, 0))
            piece = full.resize((art, art), Image.LANCZOS).convert("RGBA")
            feather = Image.new("L", (art, art), 0)
            edge = max(2, art // 14)
            ImageDraw.Draw(feather).rounded_rectangle([edge, edge, art - 1 - edge, art - 1 - edge], radius=edge * 2, fill=255)
            piece.putalpha(feather.filter(ImageFilter.GaussianBlur(edge / 1.5)))
            fg.paste(piece, ((layer - art) // 2,) * 2, piece)
            save(fg, res / f"mipmap-{dpi}/ic_launcher_foreground.png")
        (res / "mipmap-anydpi-v26").mkdir(parents=True, exist_ok=True)
        xml = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
"""
        for name in ["ic_launcher.xml", "ic_launcher_round.xml"]:
            (res / "mipmap-anydpi-v26" / name).write_text(xml)

    # ---------- 桌面安装包图标 ----------
    desk = BRAND / "desktop"
    desk.mkdir(parents=True, exist_ok=True)
    icon.resize((256, 256), Image.LANCZOS).save(desk / "icon.ico", sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    # macOS 图标规范：1024 画布中图标主体约 824px，四周留白
    mac = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    mac.paste(icon.resize((824, 824), Image.LANCZOS), (100, 100), icon.resize((824, 824), Image.LANCZOS))
    mac.save(desk / "icon.icns")
    save(icon, desk / "icon.png", 512)  # Linux

    # ---------- 桌面窗口图标 / App 内 LOGO（Compose 资源） ----------
    ds = ROOT / "shared/designsystem/src"
    save(icon, ds / "jvmMain/resources/transit-pulse-icon.png", 256)
    save(logo, ds / "commonMain/composeResources/drawable/brand_logo.png", 480)

    # ---------- 下载站 ----------
    site = ROOT / "distribution/download-site/assets"
    save(icon, site / "icon-128.png", 128)
    save(icon, site / "favicon-32.png", 32)
    save(full, site / "apple-touch-icon.png", 180)
    save(logo, site / "logo.png", 440)
    print("品牌图标已生成")


if __name__ == "__main__":
    main()
