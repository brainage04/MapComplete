"""Minimal pure-Python PNG reader/writer (RGBA, 8-bit), no third-party deps.

Only what the icon pipeline needs is implemented: 8-bit greyscale/RGB/RGBA/
palette reading (enough to inspect existing icons) and 8-bit RGBA writing.
"""
import struct, zlib


class Img:
    __slots__ = ("w", "h", "px")

    def __init__(self, w, h, px=None):
        self.w = w
        self.h = h
        self.px = px if px is not None else bytearray(w * h * 4)

    def copy(self):
        return Img(self.w, self.h, bytearray(self.px))

    def get(self, x, y):
        i = (y * self.w + x) * 4
        return tuple(self.px[i:i + 4])

    def set(self, x, y, rgba):
        if 0 <= x < self.w and 0 <= y < self.h:
            i = (y * self.w + x) * 4
            self.px[i:i + 4] = bytes(rgba)

    def fill(self, rgba):
        self.px = bytearray(bytes(rgba) * (self.w * self.h))

    def colors(self):
        """Distinct RGB triples among pixels with alpha 255."""
        s = set()
        px = self.px
        for i in range(0, len(px), 4):
            if px[i + 3] == 255:
                s.add(bytes(px[i:i + 3]))
        return len(s)


def _paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    return b if pb <= pc else c


def _unfilter(raw, w, h, bpp, stride=None):
    stride = w * bpp if stride is None else stride
    out = bytearray(stride * h)
    prev = bytearray(stride)
    pos = 0
    for y in range(h):
        ft = raw[pos]
        pos += 1
        line = bytearray(raw[pos:pos + stride])
        pos += stride
        if ft == 0:
            pass
        elif ft == 1:
            for i in range(bpp, stride):
                line[i] = (line[i] + line[i - bpp]) & 0xFF
        elif ft == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 0xFF
        elif ft == 3:
            for i in range(stride):
                a = line[i - bpp] if i >= bpp else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif ft == 4:
            for i in range(stride):
                a = line[i - bpp] if i >= bpp else 0
                c = prev[i - bpp] if i >= bpp else 0
                line[i] = (line[i] + _paeth(a, prev[i], c)) & 0xFF
        else:
            raise ValueError("bad filter %d" % ft)
        out[y * stride:(y + 1) * stride] = line
        prev = line
    return out, pos


def decode_png(data):
    """Return (Img, info dict) for the bytes of an 8-bit PNG."""
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    pos = 8
    idat = bytearray()
    ihdr = None
    plte = None
    trns = None
    info = {}
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        chunk = data[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b"IHDR":
            ihdr = struct.unpack(">IIBBBBB", chunk)
        elif typ == b"PLTE":
            plte = chunk
        elif typ == b"tRNS":
            trns = chunk
        elif typ == b"IDAT":
            idat += chunk
        elif typ == b"IEND":
            break
    w, h, depth, ctype, comp, filt, inter = ihdr
    info.update(width=w, height=h, bitdepth=depth, colortype=ctype,
                interlace=inter, bytes=len(data))
    if inter != 0:
        raise ValueError("unsupported interlaced PNG")
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    bits_pp = channels * depth
    bpp = max(1, bits_pp // 8)
    raw = zlib.decompress(bytes(idat))
    flat, _ = _unfilter(raw, w, h, bpp, stride=(w * bits_pp + 7) // 8)
    # Unpack sub-byte samples into one byte per channel sample.
    samples = bytearray(w * h * channels)
    if depth == 8:
        samples[:] = flat
    else:
        per_byte = 8 // depth
        mask = (1 << depth) - 1
        for y in range(h):
            row = flat[y * ((w * bits_pp + 7) // 8):]
            base = y * w * channels
            for x in range(w * channels):
                byte = row[x // per_byte]
                shift = 8 - depth * (x % per_byte + 1)
                samples[base + x] = (byte >> shift) & mask
    img = Img(w, h)
    px = img.px
    if ctype == 6:
        px[:] = samples
    elif ctype == 2:
        for i in range(w * h):
            px[i * 4:i * 4 + 3] = samples[i * 3:i * 3 + 3]
            px[i * 4 + 3] = 255
    elif ctype == 0:
        mul = 255 // ((1 << depth) - 1)
        # tRNS for greyscale: one 16-bit sample value that is fully transparent.
        key = int.from_bytes(trns[:2], 'big') if trns else None
        for i in range(w * h):
            v = samples[i] * mul
            px[i * 4:i * 4 + 4] = bytes((v, v, v, 0 if samples[i] == key else 255))
    elif ctype == 4:
        mul = 255 // ((1 << depth) - 1)
        for i in range(w * h):
            v = samples[i * 2] * mul
            a = samples[i * 2 + 1] * mul
            px[i * 4:i * 4 + 4] = bytes((v, v, v, a))
    elif ctype == 3:
        for i in range(w * h):
            k = samples[i]
            px[i * 4:i * 4 + 3] = plte[k * 3:k * 3 + 3]
            px[i * 4 + 3] = trns[k] if trns and k < len(trns) else 255
    else:
        raise ValueError("unsupported color type %d" % ctype)
    return img, info


def write_png(path, img, level=9):
    """Write an 8-bit RGBA non-interlaced PNG, filter 0 (matches house files)."""
    stride = img.w * 4
    raw = bytearray()
    px = img.px
    for y in range(img.h):
        raw.append(0)
        raw += px[y * stride:(y + 1) * stride]

    def chunk(typ, payload):
        return (struct.pack(">I", len(payload)) + typ + payload
                + struct.pack(">I", zlib.crc32(typ + payload) & 0xFFFFFFFF))

    out = bytearray(b"\x89PNG\r\n\x1a\n")
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", img.w, img.h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), level))
    out += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(out)


KEEP_CHUNKS = {b"IHDR", b"PLTE", b"tRNS", b"IDAT", b"IEND", b"sRGB", b"gAMA", b"cHRM", b"pHYs"}


def strip_metadata(path):
    """Drop text, time, EXIF and offset chunks in place (Blender stamps the render date and
    time into them), so the same render gives the same bytes. Image chunks are copied unchanged."""
    data = open(path, "rb").read()
    out = bytearray(data[:8])
    pos = 8
    while pos < len(data):
        ln, typ = struct.unpack(">I4s", data[pos:pos + 8])
        if typ in KEEP_CHUNKS:
            out += data[pos:pos + 12 + ln]
        pos += 12 + ln
    with open(path, "wb") as f:
        f.write(out)


def scale(img, factor):
    """Nearest-neighbour integer upscale (keeps pixel art crisp)."""
    out = Img(img.w * factor, img.h * factor)
    for y in range(out.h):
        sy = y // factor
        row = img.px[sy * img.w * 4:(sy + 1) * img.w * 4]
        buf = bytearray()
        for x in range(img.w):
            buf += row[x * 4:x * 4 + 4] * factor
        out.px[y * out.w * 4:(y + 1) * out.w * 4] = buf
    return out


def blank(w, h, rgba=(0, 0, 0, 0)):
    img = Img(w, h)
    img.fill(rgba)
    return img
