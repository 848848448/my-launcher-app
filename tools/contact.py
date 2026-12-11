#!/usr/bin/env python3
"""Make labeled contact sheets from screenshots/*.png."""
import glob
import os
from PIL import Image, ImageDraw

files = sorted(glob.glob("screenshots/*.png"))
cols, rows = 3, 2
thumb_w, thumb_h, label_h = 360, 640, 28
per_sheet = cols * rows
for sheet_index in range((len(files) + per_sheet - 1) // per_sheet):
    batch = files[sheet_index * per_sheet:(sheet_index + 1) * per_sheet]
    sheet = Image.new("RGB", (cols * thumb_w, rows * (thumb_h + label_h)),
                      (24, 24, 28))
    draw = ImageDraw.Draw(sheet)
    for index, path in enumerate(batch):
        image = Image.open(path).convert("RGB")
        image.thumbnail((thumb_w, thumb_h))
        x = (index % cols) * thumb_w
        y = (index // cols) * (thumb_h + label_h)
        sheet.paste(image, (x + (thumb_w - image.width) // 2, y))
        draw.text((x + 8, y + thumb_h + 6),
                  os.path.basename(path), fill=(255, 255, 255))
    out = "screenshots/contact-%02d.png" % (sheet_index + 1)
    sheet.save(out)
    print(out, len(batch))
