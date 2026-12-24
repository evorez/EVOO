#!/usr/bin/env python3
"""Shrinks the screenshots taken by the instrumentation tests, builds a labelled
contact sheet, and publishes everything as git blobs (see publish-blob.sh)."""
import glob
import os
import subprocess
import sys

from PIL import Image, ImageDraw

SOURCE = "app/build/outputs/connected_android_test_additional_output"


def main(label):
    device = [line for info in glob.glob(f"{SOURCE}/**/device-info*.txt", recursive=True) for line in open(info).read().splitlines()]
    text = "\n".join(device)
    # In chunks, as GitHub cuts long annotations short.
    for start in range(0, len(text), 3500):
        chunk = text[start:start + 3500].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
        print(f"::notice title=device::{chunk}")
    shots = sorted(glob.glob(f"{SOURCE}/**/*.png", recursive=True), key=os.path.basename)
    if not shots:
        print("::warning title=screenshots::No screenshots were produced")
        return
    os.makedirs("screenshots", exist_ok=True)
    images = []
    for path in shots:
        image = Image.open(path).convert("RGB")
        image = image.resize((image.width // 2, image.height // 2), Image.LANCZOS)
        name = os.path.splitext(os.path.basename(path))[0]
        image.save(f"screenshots/{name}.jpg", quality=80)
        images.append((name, image))

    columns, width = 6, 300
    height = max(int(i.height * width / i.width) for _, i in images)
    rows = (len(images) + columns - 1) // columns
    sheet = Image.new("RGB", (columns * (width + 12) + 12, rows * (height + 30) + 12), (128, 128, 128))
    draw = ImageDraw.Draw(sheet)
    for index, (name, image) in enumerate(images):
        x = 12 + (index % columns) * (width + 12)
        y = 12 + (index // columns) * (height + 30)
        draw.text((x, y), name, fill=(255, 255, 255))
        sheet.paste(image.resize((width, int(image.height * width / image.width)), Image.LANCZOS), (x, y + 16))
    sheet.save(f"screenshots/sheet-{label}.jpg", quality=80)
    sheet_first = sorted(glob.glob("screenshots/*.jpg"), key=lambda p: (not os.path.basename(p).startswith("sheet-"), p))
    subprocess.run([".github/scripts/publish-blob.sh", *sheet_first], check=True)


if __name__ == "__main__":
    main(sys.argv[1])
