#!/usr/bin/env python3
"""
Builds the small world map bundled INSIDE the app (app/composeApp/src/androidMain/assets/maps/world.pmtiles),
so the map is never empty, even with no USB drive. Run it only to refresh that file.

    pmtiles extract https://build.protomaps.com/<YYYYMMDD>.pmtiles world-z5.pmtiles --maxzoom=5
    pip install pmtiles==3.8.1          # protomaps/PMTiles Python library, BSD-3-Clause
    python tools/maps/make-world-lite.py world-z5.pmtiles app/composeApp/src/androidMain/assets/maps/world.pmtiles

It keeps only what a low-zoom overview needs and drops the rest of every vector tile:
  kept     earth, water, boundaries, places, roads (only kind=highway/major_road)
  dropped  landcover (4.5 MB at z5), buildings, landuse, pois, transit, and minor roads
Tiles are re-gzipped; geometry is not touched (layers/features are copied byte for byte).
Map data (c) OpenStreetMap contributors, ODbL-1.0; tiles by Protomaps.
"""
import gzip
import json
import sys

from pmtiles.reader import MmapSource, Reader, all_tiles
from pmtiles.tile import Compression, TileType, zxy_to_tileid
from pmtiles.writer import write

KEEP = {"earth", "water", "boundaries", "places", "roads"}
ROAD_KINDS = {b"highway", b"major_road"}


def varint(b, i):
    r = s = 0
    while True:
        c = b[i]; i += 1
        r |= (c & 0x7F) << s; s += 7
        if c < 0x80:
            return r, i


def enc_varint(v):
    out = bytearray()
    while True:
        c = v & 0x7F; v >>= 7
        if v:
            out.append(c | 0x80)
        else:
            out.append(c); return bytes(out)


def fields(b):
    """Yields (field, wiretype, value, raw bytes of the whole field)."""
    i = 0
    while i < len(b):
        start = i
        key, i = varint(b, i)
        f, wt = key >> 3, key & 7
        if wt == 0:
            v, i = varint(b, i)
        elif wt == 2:
            n, i = varint(b, i); v = b[i:i + n]; i += n
        elif wt == 5:
            v = b[i:i + 4]; i += 4
        elif wt == 1:
            v = b[i:i + 8]; i += 8
        else:
            raise ValueError("wire type %d" % wt)
        yield f, wt, v, b[start:i]


def filter_layer(layer):
    name = None; keys = []; values = []; feats = []; other = []
    for f, wt, v, raw in fields(layer):
        if f == 1: name = bytes(v); other.append(raw)
        elif f == 2: feats.append((v, raw))
        elif f == 3: keys.append(bytes(v)); other.append(raw)
        elif f == 4:
            s = None
            for ff, _, vv, _ in fields(v):
                if ff == 1: s = bytes(vv)
            values.append(s); other.append(raw)
        else: other.append(raw)
    if name is None or name.decode() not in KEEP:
        return None
    if name == b"roads":
        kind_idx = keys.index(b"kind") if b"kind" in keys else -1
        kept = []
        for v, raw in feats:
            tags = b""
            for ff, _, vv, _ in fields(v):
                if ff == 2: tags = vv
            t = []; j = 0
            while j < len(tags):
                x, j = varint(tags, j); t.append(x)
            kind = next((values[t[k + 1]] for k in range(0, len(t) - 1, 2) if t[k] == kind_idx), None)
            if kind in ROAD_KINDS:
                kept.append(raw)
        feats = [(None, r) for r in kept]
    return b"".join(other[:1]) + b"".join(r for _, r in feats) + b"".join(other[1:])


def filter_tile(data):
    out = bytearray()
    for f, wt, v, raw in fields(data):
        if f == 3:
            l = filter_layer(bytes(v))
            if l is not None:
                out += enc_varint((3 << 3) | 2) + enc_varint(len(l)) + l
        else:
            out += raw
    return bytes(out)


def main(src, dst):
    with open(src, "rb") as f:
        get = MmapSource(f)
        rd = Reader(get)
        header = rd.header(); meta = rd.metadata()
        before = after = 0
        with write(dst) as w:
            for (z, x, y), data in all_tiles(get):
                raw = gzip.decompress(data) if header["tile_compression"] == Compression.GZIP else data
                t = filter_tile(raw)
                before += len(data)
                g = gzip.compress(t, 9, mtime=0)
                after += len(g)
                w.write_tile(zxy_to_tileid(z, x, y), g)
            meta = dict(meta)
            meta["description"] = "OffArk world overview (layers: %s). Map data (c) OpenStreetMap contributors, ODbL-1.0. Protomaps." % ", ".join(sorted(KEEP))
            meta["vector_layers"] = [l for l in meta.get("vector_layers", []) if l.get("id") in KEEP]
            h = dict(header)
            h["tile_compression"] = Compression.GZIP; h["internal_compression"] = Compression.GZIP
            h["tile_type"] = TileType.MVT
            w.finalize(h, meta)
    print("tiles: %.1f MB -> %.1f MB" % (before / 1e6, after / 1e6))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print(__doc__); sys.exit(2)
    main(sys.argv[1], sys.argv[2])
