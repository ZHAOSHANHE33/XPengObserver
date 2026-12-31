from PIL import Image
src = Image.open("icon-src.png").convert("RGBA")
print("src size:", src.size)
densities = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for name, px in densities.items():
    canvas = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    inner = int(px * 0.62)
    art = src.resize((inner, inner), Image.LANCZOS)
    off = (px - inner) // 2
    canvas.paste(art, (off, off), art)
    canvas.save(f"app/src/main/res/mipmap-{name}/ic_launcher_foreground.png")
print("mipmaps done")
