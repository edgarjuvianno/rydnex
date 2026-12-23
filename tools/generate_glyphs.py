#!/usr/bin/env python3
"""
Generates offline MapLibre SDF glyph PBF files (0-255.pbf, 256-511.pbf, 8192-8447.pbf)
from motolink/src/main/assets/fonts/RobotoCondensed.ttf into
nav-engine/src/main/assets/fonts/Roboto Medium/ using FreeType + Felzenszwalb 2D EDT
(@mapbox/tiny-sdf parameters: font_size=24, buffer=3, radius=8, cutoff=0.25).
"""

import ctypes
import math
import os
import sys

INF = 1e20
FONT_SIZE = 24
BUFFER = 3
RADIUS = 8.0
CUTOFF = 0.25
FT_LOAD_RENDER = 1 << 2
FT_LOAD_NO_HINTING = 1 << 1


class FT_Generic(ctypes.Structure):
    _fields_ = [("data", ctypes.c_void_p), ("finalizer", ctypes.c_void_p)]


class FT_BBox(ctypes.Structure):
    _fields_ = [
        ("xMin", ctypes.c_long),
        ("yMin", ctypes.c_long),
        ("xMax", ctypes.c_long),
        ("yMax", ctypes.c_long),
    ]


class FT_Vector(ctypes.Structure):
    _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]


class FT_Glyph_Metrics(ctypes.Structure):
    _fields_ = [
        ("width", ctypes.c_long),
        ("height", ctypes.c_long),
        ("horiBearingX", ctypes.c_long),
        ("horiBearingY", ctypes.c_long),
        ("horiAdvance", ctypes.c_long),
        ("vertBearingX", ctypes.c_long),
        ("vertBearingY", ctypes.c_long),
        ("vertAdvance", ctypes.c_long),
    ]


class FT_Bitmap(ctypes.Structure):
    _fields_ = [
        ("rows", ctypes.c_uint),
        ("width", ctypes.c_uint),
        ("pitch", ctypes.c_int),
        ("buffer", ctypes.POINTER(ctypes.c_ubyte)),
        ("num_grays", ctypes.c_ushort),
        ("pixel_mode", ctypes.c_ubyte),
        ("palette_mode", ctypes.c_ubyte),
        ("palette", ctypes.c_void_p),
    ]


class FT_GlyphSlotRec(ctypes.Structure):
    _fields_ = [
        ("library", ctypes.c_void_p),
        ("face", ctypes.c_void_p),
        ("next", ctypes.c_void_p),
        ("glyph_index", ctypes.c_uint),
        ("generic", FT_Generic),
        ("metrics", FT_Glyph_Metrics),
        ("linearHoriAdvance", ctypes.c_long),
        ("linearVertAdvance", ctypes.c_long),
        ("advance", FT_Vector),
        ("format", ctypes.c_uint),
        ("bitmap", FT_Bitmap),
        ("bitmap_left", ctypes.c_int),
        ("bitmap_top", ctypes.c_int),
    ]


class FT_FaceRec(ctypes.Structure):
    _fields_ = [
        ("num_faces", ctypes.c_long),
        ("face_index", ctypes.c_long),
        ("face_flags", ctypes.c_long),
        ("style_flags", ctypes.c_long),
        ("num_glyphs", ctypes.c_long),
        ("family_name", ctypes.c_char_p),
        ("style_name", ctypes.c_char_p),
        ("num_fixed_sizes", ctypes.c_int),
        ("available_sizes", ctypes.c_void_p),
        ("num_charmaps", ctypes.c_int),
        ("charmaps", ctypes.c_void_p),
        ("generic", FT_Generic),
        ("bbox", FT_BBox),
        ("units_per_EM", ctypes.c_ushort),
        ("ascender", ctypes.c_short),
        ("descender", ctypes.c_short),
        ("height", ctypes.c_short),
        ("max_advance_width", ctypes.c_short),
        ("max_advance_height", ctypes.c_short),
        ("underline_position", ctypes.c_short),
        ("underline_thickness", ctypes.c_short),
        ("glyph", ctypes.POINTER(FT_GlyphSlotRec)),
    ]


def load_freetype():
    candidates = [
        "/opt/homebrew/lib/libfreetype.6.dylib",
        "/usr/local/lib/libfreetype.6.dylib",
        "libfreetype.so.6",
    ]
    for path in candidates:
        try:
            ft = ctypes.CDLL(path)
            ft.FT_Init_FreeType.argtypes = [ctypes.POINTER(ctypes.c_void_p)]
            ft.FT_Init_FreeType.restype = ctypes.c_int
            ft.FT_New_Face.argtypes = [
                ctypes.c_void_p,
                ctypes.c_char_p,
                ctypes.c_long,
                ctypes.POINTER(ctypes.POINTER(FT_FaceRec)),
            ]
            ft.FT_New_Face.restype = ctypes.c_int
            ft.FT_Set_Pixel_Sizes.argtypes = [
                ctypes.POINTER(FT_FaceRec),
                ctypes.c_uint,
                ctypes.c_uint,
            ]
            ft.FT_Set_Pixel_Sizes.restype = ctypes.c_int
            ft.FT_Get_Char_Index.argtypes = [ctypes.POINTER(FT_FaceRec), ctypes.c_ulong]
            ft.FT_Get_Char_Index.restype = ctypes.c_uint
            ft.FT_Load_Glyph.argtypes = [
                ctypes.POINTER(FT_FaceRec),
                ctypes.c_uint,
                ctypes.c_int32,
            ]
            ft.FT_Load_Glyph.restype = ctypes.c_int
            return ft
        except OSError:
            continue
    raise RuntimeError("Could not locate FreeType library")


def edt1d(grid, offset, stride, length, f, v, z):
    v[0] = 0
    z[0] = -INF
    z[1] = INF
    for q in range(length):
        f[q] = grid[offset + q * stride]
    k = 0
    for q in range(1, length):
        while True:
            r = v[k]
            s = (f[q] - f[r] + q * q - r * r) / (2.0 * (q - r))
            if s > z[k]:
                break
            k -= 1
        k += 1
        v[k] = q
        z[k] = s
        z[k + 1] = INF
    k = 0
    for q in range(length):
        while z[k + 1] < q:
            k += 1
        r = v[k]
        dx = q - r
        grid[offset + q * stride] = f[r] + dx * dx


def edt2d(grid, width, height):
    size = max(width, height)
    f = [0.0] * size
    v = [0] * size
    z = [0.0] * (size + 1)
    for y in range(height):
        edt1d(grid, y * width, 1, width, f, v, z)
    for x in range(width):
        edt1d(grid, x, width, height, f, v, z)


def build_sdf(alpha_rows, width, height):
    bw = width + 2 * BUFFER
    bh = height + 2 * BUFFER
    n = bw * bh
    grid_outer = [INF] * n
    grid_inner = [0.0] * n

    for y in range(height):
        row = alpha_rows[y]
        base = (y + BUFFER) * bw + BUFFER
        for x in range(width):
            a = row[x] / 255.0
            if a == 0.0:
                continue
            idx = base + x
            if a == 1.0:
                grid_outer[idx] = 0.0
                grid_inner[idx] = INF
            else:
                d = 0.5 - a
                if d > 0.0:
                    grid_outer[idx] = d * d
                else:
                    grid_outer[idx] = 0.0
                    grid_inner[idx] = d * d

    edt2d(grid_outer, bw, bh)
    edt2d(grid_inner, bw, bh)

    out = bytearray(n)
    for i in range(n):
        dist = math.sqrt(grid_outer[i]) - math.sqrt(grid_inner[i])
        val = round(255.0 - 255.0 * (dist / RADIUS + CUTOFF))
        if val < 0:
            val = 0
        elif val > 255:
            val = 255
        out[i] = val
    return bytes(out)


def encode_varint(val):
    out = bytearray()
    while val > 0x7F:
        out.append((val & 0x7F) | 0x80)
        val >>= 7
    out.append(val & 0x7F)
    return bytes(out)


def encode_sint32(val):
    zigzag = ((val << 1) ^ (val >> 31)) & 0xFFFFFFFF
    return encode_varint(zigzag)


def pb_uint32(field_num, val):
    return encode_varint((field_num << 3) | 0) + encode_varint(val)


def pb_sint32(field_num, val):
    return encode_varint((field_num << 3) | 0) + encode_sint32(val)


def pb_bytes(field_num, data):
    return encode_varint((field_num << 3) | 2) + encode_varint(len(data)) + data


def encode_glyph(cp, sdf_bytes, width, height, left, top, advance):
    msg = bytearray()
    msg += pb_uint32(1, cp)
    if sdf_bytes:
        msg += pb_bytes(2, sdf_bytes)
    msg += pb_uint32(3, width)
    msg += pb_uint32(4, height)
    msg += pb_sint32(5, left)
    msg += pb_sint32(6, top)
    msg += pb_uint32(7, max(0, advance))
    return bytes(msg)


def generate_range(ft, face, fontstack_name, start_cp, end_cp):
    glyph_msgs = []
    for cp in range(start_cp, end_cp + 1):
        gidx = ft.FT_Get_Char_Index(face, cp)
        if gidx == 0:
            continue
        if ft.FT_Load_Glyph(face, gidx, FT_LOAD_RENDER) != 0:
            continue
        slot = face.contents.glyph.contents
        bmp = slot.bitmap
        w = int(bmp.width)
        h = int(bmp.rows)
        pitch = int(bmp.pitch)
        left = int(slot.bitmap_left)
        top = int(slot.bitmap_top)
        adv = max(0, int(round(slot.advance.x / 64.0)))
        if w > 0 and h > 0 and bmp.buffer:
            rows = []
            for y in range(h):
                row_offset = y * abs(pitch)
                rows.append([bmp.buffer[row_offset + x] for x in range(w)])
            sdf = build_sdf(rows, w, h)
        else:
            sdf = b""
            w = 0
            h = 0
        glyph_msgs.append(encode_glyph(cp, sdf, w, h, left, top, adv))

    stack = bytearray()
    stack += pb_bytes(1, fontstack_name.encode("utf-8"))
    stack += pb_bytes(2, f"{start_cp}-{end_cp}".encode("utf-8"))
    for g in glyph_msgs:
        stack += pb_bytes(3, g)
    return pb_bytes(1, bytes(stack)), len(glyph_msgs)


def main():
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ttf_path = os.path.join(repo_root, "motolink/src/main/assets/fonts/RobotoCondensed.ttf")
    fontstack_name = "Roboto Medium"
    out_dir = os.path.join(repo_root, "nav-engine/src/main/assets/fonts", fontstack_name)
    os.makedirs(out_dir, exist_ok=True)

    ft = load_freetype()
    lib = ctypes.c_void_p()
    assert ft.FT_Init_FreeType(ctypes.byref(lib)) == 0
    face = ctypes.POINTER(FT_FaceRec)()
    assert ft.FT_New_Face(lib, ttf_path.encode("utf-8"), 0, ctypes.byref(face)) == 0
    assert ft.FT_Set_Pixel_Sizes(face, 0, FONT_SIZE) == 0

    print(
        f"Loaded font: family={face.contents.family_name.decode()} "
        f"style={face.contents.style_name.decode()} glyphs={face.contents.num_glyphs}"
    )

    for start_cp, end_cp in [(0, 255), (256, 511), (8192, 8447)]:
        pbf_data, count = generate_range(ft, face, fontstack_name, start_cp, end_cp)
        out_file = os.path.join(out_dir, f"{start_cp}-{end_cp}.pbf")
        with open(out_file, "wb") as fh:
            fh.write(pbf_data)
        print(f"Wrote {out_file} ({len(pbf_data)} bytes, {count} glyphs)")

    # Quick sanity check on 'A'
    gidx = ft.FT_Get_Char_Index(face, ord("A"))
    ft.FT_Load_Glyph(face, gidx, FT_LOAD_RENDER)
    slot = face.contents.glyph.contents
    print(
        f"Sanity 'A': w={slot.bitmap.width} h={slot.bitmap.rows} "
        f"left={slot.bitmap_left} top={slot.bitmap_top} adv={round(slot.advance.x / 64.0)}"
    )


if __name__ == "__main__":
    sys.exit(main())
