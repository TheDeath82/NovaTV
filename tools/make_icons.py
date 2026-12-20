#!/usr/bin/env python3
"""Generates the NovaTV launcher icons and the Android TV banner (no external libs)."""
import math
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "res")


def write_png(path, w, h, rgba):
    """rgba: bytes of length w*h*4."""
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    raw = bytearray()
    stride = w * 4
    for y in range(h):
        raw.append(0)
        raw.extend(rgba[y * stride:(y + 1) * stride])
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def lerp(a, b, t):
    return a + (b - a) * t


def mix(c1, c2, t):
    return tuple(int(round(lerp(c1[i], c2[i], t))) for i in range(3))


def rounded_rect_alpha(x, y, r):
    """x,y in [0,1]; returns coverage for a rounded square with corner radius r."""
    # distance outside rounded rect
    dx = abs(x - 0.5) - (0.5 - r)
    dy = abs(y - 0.5) - (0.5 - r)
    if dx <= 0 and dy <= 0:
        return 1.0
    ox = max(dx, 0.0)
    oy = max(dy, 0.0)
    dist = math.hypot(ox, oy) - r
    if dist <= 0:
        return 1.0
    if dist >= 1.0 / max(1, 0):
        return 0.0
    return 0.0


def in_triangle(px, py, a, b, c):
    def sign(p1, p2, p3):
        return (p1[0] - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (p1[1] - p3[1])
    d1 = sign((px, py), a, b)
    d2 = sign((px, py), b, c)
    d3 = sign((px, py), c, a)
    has_neg = (d1 < 0) or (d2 < 0) or (d3 < 0)
    has_pos = (d1 > 0) or (d2 > 0) or (d3 > 0)
    return not (has_neg and has_pos)


def icon_pixel(x, y):
    """Returns (r,g,b,a) float sample for normalized coords."""
    if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
        return (0, 0, 0, 0)
    # rounded square mask with radius 0.23
    r = 0.23
    dx = abs(x - 0.5) - (0.5 - r)
    dy = abs(y - 0.5) - (0.5 - r)
    if dx > 0 and dy > 0 and math.hypot(dx, dy) > r:
        return (0, 0, 0, 0)
    # background gradient
    top = (16, 58, 74)
    bottom = (7, 14, 24)
    bg = mix(top, bottom, y)
    # subtle diagonal glow
    glow = max(0.0, 1.0 - math.hypot(x - 0.15, y - 0.1) / 0.75)
    bg = mix(bg, (34, 211, 166), glow * 0.22)
    # play triangle
    a, b, c = (0.40, 0.285), (0.40, 0.715), (0.715, 0.50)
    if in_triangle(x, y, a, b, c):
        tri = mix((124, 242, 212), (34, 211, 166), (y - 0.285) / 0.43)
        return (tri[0], tri[1], tri[2], 255)
    # soft shadow ring around triangle edge is skipped
    return (bg[0], bg[1], bg[2], 255)


def make_icon(size, path):
    ss = 3
    rgba = bytearray(size * size * 4)
    for py in range(size):
        for px in range(size):
            acc = [0.0, 0.0, 0.0, 0.0]
            for sy in range(ss):
                for sx in range(ss):
                    x = (px + (sx + 0.5) / ss) / size
                    y = (py + (sy + 0.5) / ss) / size
                    r, g, b, a = icon_pixel(x, y)
                    acc[0] += r * a
                    acc[1] += g * a
                    acc[2] += b * a
                    acc[3] += a
            n = ss * ss
            alpha = acc[3] / n
            idx = (py * size + px) * 4
            if alpha > 0:
                rgba[idx] = int(round(acc[0] / acc[3]))
                rgba[idx + 1] = int(round(acc[1] / acc[3]))
                rgba[idx + 2] = int(round(acc[2] / acc[3]))
                rgba[idx + 3] = int(round(alpha))
    write_png(path, size, size, bytes(rgba))


def banner_pixel(x, y):
    # full-bleed gradient background
    bg = mix((15, 52, 68), (6, 12, 22), y * 0.95 + 0.05)
    glow = max(0.0, 1.0 - math.hypot(x - 0.12, y - 0.1) / 1.1)
    bg = mix(bg, (34, 211, 166), glow * 0.28)
    # accent circle + dark play triangle on the right side
    cx, cy, rad = 0.76, 0.5, 0.30
    d = math.hypot((x - cx) * (16.0 / 9.0), (y - cy))
    if d <= rad:
        col = mix((124, 242, 212), (34, 211, 166), (y - (cy - rad)) / (2 * rad))
        return (col[0], col[1], col[2], 255)
    # decorative signal bars on the left
    for i, bx in enumerate((0.09, 0.14, 0.19)):
        bh = 0.18 + i * 0.10
        if abs(x - bx) <= 0.018 and abs(y - 0.5) <= bh:
            return (34, 211, 166, 255)
    return (bg[0], bg[1], bg[2], 255)


def make_banner(w, h, path):
    ss = 2
    rgba = bytearray(w * h * 4)
    for py in range(h):
        for px in range(w):
            acc = [0.0, 0.0, 0.0]
            for sy in range(ss):
                for sx in range(ss):
                    x = (px + (sx + 0.5) / ss) / w
                    y = (py + (sy + 0.5) / ss) / h
                    r, g, b, a = banner_pixel(x, y)
                    # dark play triangle inside the circle
                    if in_triangle(x, y, (0.715, 0.36), (0.715, 0.64), (0.855, 0.50)):
                        r, g, b = 8, 24, 30
                    acc[0] += r
                    acc[1] += g
                    acc[2] += b
            n = ss * ss
            idx = (py * w + px) * 4
            rgba[idx] = int(round(acc[0] / n))
            rgba[idx + 1] = int(round(acc[1] / n))
            rgba[idx + 2] = int(round(acc[2] / n))
            rgba[idx + 3] = 255
    write_png(path, w, h, bytes(rgba))


def main():
    for dpi, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        make_icon(size, os.path.join(RES, "mipmap-" + dpi, "ic_launcher.png"))
    make_banner(320, 180, os.path.join(RES, "drawable-xhdpi", "banner.png"))
    print("icons + banner written")


if __name__ == "__main__":
    main()
