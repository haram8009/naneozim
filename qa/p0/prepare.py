"""저장소 루트에서 실행. 빌드 복사본과 합성 파일을 새 디렉터리에 따로 둔다."""
from pathlib import Path
from shutil import copyfile, copytree
from sys import argv
from PIL import Image, ImageDraw
from pillow_heif import register_heif_opener

register_heif_opener()
root = Path(argv[1])
root.mkdir()
site = copytree("frontend/dist", root / "site")
copyfile(Path(__file__).with_name("p0.js"), site / "p0.js")
index = site / "index.html"
html = index.read_text()
assert html.count("</body>") == 1
index.write_text(html.replace("</body>", '<script defer src="/p0.js"></script></body>'))

samples = root / "samples"
samples.mkdir()
base = Image.new("RGB", (800, 600), "white")
draw = ImageDraw.Draw(base)
draw.rectangle((0, 0, 180, 100), fill="red")
draw.polygon([(400, 40), (300, 200), (365, 200), (365, 500),
              (435, 500), (435, 200), (500, 200)], fill="navy")
base.save(samples / "base.jpg")
base.save(samples / "base.heic")
rotated = base.transpose(Image.Transpose.ROTATE_90)
exif = Image.Exif()
exif[274] = 6
rotated.save(samples / "rotate.jpg", exif=exif)
large = Image.effect_noise((6000, 4500), 90).convert("RGB")
large.paste(base, (0, 0))
large.save(samples / "large.jpg", quality=95)
for path in sorted(samples.iterdir()):
    with Image.open(path) as img:
        print(path.name, img.format, img.size, img.getexif().get(274), path.stat().st_size)
