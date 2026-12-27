"""Package the playable B-01 chunks and round setup, without player or server data."""
import argparse
from pathlib import Path
import struct
from zipfile import ZIP_DEFLATED, ZipFile


def region(source, layout):
    # The original map defines the footprint. Read edited chunks from the current save.
    header = bytearray(8192)
    chunks = bytearray()
    for index in range(1024):
        slot = index * 4
        if not int.from_bytes(layout[slot:slot + 3], "big"):
            continue
        offset = int.from_bytes(source[slot:slot + 3], "big") * 4096
        if not offset:
            raise ValueError(f"Missing B-01 chunk {index}")
        size = struct.unpack_from(">I", source, offset)[0] + 4
        frame = source[offset:offset + size]
        if len(frame) != size or size > source[slot + 3] * 4096:
            raise ValueError(f"Invalid B-01 chunk {index}")
        sectors = (size + 4095) // 4096
        struct.pack_into(">I", header, slot, ((2 + len(chunks) // 4096) << 8) | sectors)
        chunks.extend(frame.ljust(sectors * 4096, b"\0"))
    return header + chunks


def export(world, original, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(original) as layout, ZipFile(output, "w", ZIP_DEFLATED) as archive:
        for path in sorted(layout.namelist()):
            if not path.endswith(".mca"):
                continue
            relative = "region/" + Path(path).name
            archive.writestr(relative, region((world / relative).read_bytes(), layout.read(path)))
        for name in ("lockdown_arena", "lockdown_access", "lockdown_floor_loot"):
            relative = "data/" + name + ".dat"
            archive.writestr(relative, (world / relative).read_bytes())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path)
    parser.add_argument("original", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    export(args.world, args.original, args.output)

