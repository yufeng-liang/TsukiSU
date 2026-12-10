# -*- coding: utf-8 -*-
"""从微信/支付宝赞赏码海报里裁出白色二维码卡片区域，去掉品牌大色块。"""
import os
from collections import Counter
from PIL import Image
import numpy as np

SRC = {
    "donate_wechat": r"H:\15778\dsh-data\.dsh\attachments\v1\objects\c7\c7dc65f54029abf5e238011f0adc4a422176728b46b87e79a28462ce73918780",
    "donate_alipay": r"H:\15778\dsh-data\.dsh\attachments\v1\objects\89\8909348ea411e76d4034bdf8e2fbb7a3a2601c382c2fcc87d30774ac80c36ee9",
}
OUT_DIR = r"H:\sukisu\SukiSU-Ultra\manager\app\src\main\res\drawable-nodpi"

def border_bg(a):
    h, w, _ = a.shape
    px = []
    for x in range(0, w, 3):
        px.append(tuple(a[1, x])); px.append(tuple(a[h - 2, x]))
    for y in range(0, h, 3):
        px.append(tuple(a[y, 1])); px.append(tuple(a[y, w - 2]))
    return np.array(Counter(px).most_common(1)[0][0], dtype=np.int16)

def card_bbox(im):
    a = np.asarray(im.convert("RGB")).astype(np.int16)
    h, w, _ = a.shape
    bg = border_bg(a)
    mask = np.abs(a - bg).max(axis=2) > 24
    from scipy import ndimage
    lab, n = ndimage.label(mask)
    cy, cx = h // 2, w // 2
    target = lab[cy, cx]
    if target == 0:
        ys, xs = np.nonzero(mask)
        i = np.argmin((ys - cy) ** 2 + (xs - cx) ** 2)
        target = lab[ys[i], xs[i]]
    ys, xs = np.nonzero(lab == target)
    return (int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())), bg, n

os.makedirs(OUT_DIR, exist_ok=True)
for name, path in SRC.items():
    im = Image.open(path)
    (x0, y0, x1, y1), bg, n = card_bbox(im)
    inset = max(10, int(min(x1 - x0, y1 - y0) * 0.035))
    crop = im.convert("RGB").crop((x0 + inset, y0 + inset, x1 - inset, y1 - inset))
    out = os.path.join(OUT_DIR, name + ".png")
    crop.save(out, "PNG", optimize=True)
    print(name, "bg", bg.tolist(), "blobs", n, "card", (x0, y0, x1, y1), "->", crop.size, os.path.getsize(out))