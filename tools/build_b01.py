"""Build the B-01 graybox save and overhead plan (Python: nbtlib, Pillow)."""

import argparse
from collections import defaultdict, deque
from io import BytesIO
import json
from pathlib import Path
import struct
import time
import zlib

import nbtlib as nbt
from PIL import Image, ImageDraw, ImageFont


FLOOR = 64
AIR = "air"
COLORS = {
    "orange": "#e26413",
    "white": "#d2d7d7",
    "lime": "#71ac15",
    "red": "#a82e30",
    "blue": "#344dba",
    "purple": "#7f32ae",
    "black": "#262632",
    "gray": "#555b64",
}
ZONES = [
    ("Склады", "orange", (0, 0, 53, 55), 11),
    ("Лаборатории", "white", (53, 0, 107, 55), 7),
    ("Склад образцов", "lime", (107, 0, 161, 55), 8),
    ("Глубокие лаборатории", "purple", (161, 0, 215, 55), 10),
    ("Жилой модуль", "red", (0, 69, 65, 125), 7),
    ("Затопленные коридоры", "blue", (65, 69, 126, 125), 8),
    ("Тёмные лаборатории", "black", (126, 69, 176, 125), 7),
    ("Служебные коридоры", "gray", (0, 55, 215, 69), 10),
]
GARAGE = (176, 69, 215, 125)
LOBBY = (86, -49, 129, -25)
SURVIVOR = (12, 88, -90)
HUNTER = (196, 33, 180)
EXITS = [(10, 10), (77, 114), (205, 113)]
GAS_ROOMS = [(119, 12), (145, 12), (120, 40), (147, 42)]


class Map:
    def __init__(self):
        self.chunks = defaultdict(dict)
        self.signs = defaultdict(list)

    def get(self, x, y, z):
        return self.chunks.get((x // 16, z // 16), {}).get((x, FLOOR + y, z), AIR)

    def fill(self, x1, y1, z1, x2, y2, z2, block):
        for z in range(z1, z2 + 1):
            for x in range(x1, x2 + 1):
                chunk = self.chunks[x // 16, z // 16]
                for y in range(FLOOR + y1, FLOOR + y2 + 1):
                    key = (x, y, z)
                    if block == AIR:
                        chunk.pop(key, None)
                    else:
                        chunk[key] = block

    def shell(self, bounds, height, color):
        x1, z1, x2, z2 = bounds
        block = color + "_concrete"
        self.fill(x1, 0, z1, x2, 0, z2, block)
        self.fill(x1, height, z1, x2, height, z2, block)
        self.wall(x1, z1, x2, z1, height, block)
        self.wall(x1, z2, x2, z2, height, block)
        self.wall(x1, z1, x1, z2, height, block)
        self.wall(x2, z1, x2, z2, height, block)

    def wall(self, x1, z1, x2, z2, height, block):
        self.fill(x1, 1, z1, x2, height - 1, z2, block)

    def door(self, x1, z1, x2, z2, height=4):
        self.fill(x1, 1, z1, x2, height, z2, AIR)

    def fixture(self, x, z, height, block="sea_lantern", radius=1):
        self.fill(x - radius, height, z, x + radius, height, z, block)

    def sign(self, x, z, lines, rotation=0, base=0):
        self.fill(x, base + 1, z, x, base + 1, z, f"birch_sign[rotation={rotation}]")
        messages = [nbt.String(json.dumps({"text": s}, ensure_ascii=False)) for s in lines]
        messages.extend([nbt.String('{"text":""}')] * (4 - len(messages)))
        text = nbt.Compound({"messages": nbt.List[nbt.String](messages),
                             "color": nbt.String("black"), "has_glowing_text": nbt.Byte(1)})
        self.signs[x // 16, z // 16].append(nbt.Compound({
            "id": nbt.String("minecraft:sign"), "x": nbt.Int(x), "y": nbt.Int(FLOOR + base + 1),
            "z": nbt.Int(z), "is_waxed": nbt.Byte(1), "front_text": text, "back_text": text,
        }))


def warehouses(m):
    wall = "orange_concrete"
    m.wall(27, 1, 27, 54, 11, wall)
    m.door(27, 17, 27, 24, 6)
    m.door(27, 39, 27, 46, 6)
    for x, z in [(6, 22), (14, 33), (9, 47), (32, 13), (43, 26), (35, 44)]:
        m.fill(x, 1, z, x + 5, 3, z + 4, "brown_concrete")
        m.fill(x + 1, 4, z, x + 4, 4, z + 2, "brown_concrete")
    for x in (11, 40):
        for z in (8, 24, 40, 51):
            m.fixture(x, z, 11)


def laboratories(m):
    wall = "white_concrete"
    for z in (22, 32):
        m.wall(54, z, 106, z, 7, wall)
        for x in (62, 79, 97):
            m.door(x, z, x + 3, z)
    for x in (70, 89):
        m.wall(x, 1, x, 21, 7, wall)
        m.wall(x, 33, x, 54, 7, wall)
    m.wall(95, 33, 95, 54, 7, "light_gray_concrete")
    m.door(95, 46, 95, 50)
    for x in (59, 76, 96):
        for z in (8, 15, 41, 47):
            m.fill(x, 1, z, x + 4, 1, z + 1, "light_gray_concrete")
        for z in (8, 17, 27, 40, 50):
            m.fixture(x + 3, z, 7)
    for x in range(54, 107):
        m.fill(x, 0, 25, x, 0, 25, "light_gray_concrete")
        m.fill(x, 0, 29, x, 0, 29, "light_gray_concrete")
    m.door(70, 11, 70, 14)
    m.door(89, 46, 89, 49)


def sample_storage(m):
    wall = "lime_concrete"
    m.wall(108, 23, 160, 23, 8, wall)
    m.wall(108, 32, 160, 32, 8, wall)
    m.wall(134, 1, 134, 22, 8, wall)
    m.wall(134, 33, 134, 54, 8, wall)
    for x in (118, 145):
        for z in (23, 32):
            m.door(x, z, x + 4, z)
    m.door(134, 10, 134, 13)
    m.door(134, 43, 134, 46)
    for x, z in [(114, 7), (123, 14), (140, 7), (151, 15),
                 (113, 37), (126, 44), (139, 37), (151, 44)]:
        m.fill(x, 1, z, x + 4, 4, z + 4, "green_stained_glass")
        m.fill(x + 1, 2, z + 1, x + 3, 3, z + 3, AIR)
        m.fill(x, 1, z, x + 4, 1, z + 4, "green_concrete")
        m.fill(x, 5, z, x + 4, 5, z + 4, wall)
        m.fixture(x + 2, z + 2, 8, "shroomlight")
    for x in (115, 129, 143, 156):
        m.fixture(x, 27, 8)


def deep_labs(m):
    wall = "purple_concrete"
    for x in (178, 191):
        m.wall(x, 1, x, 54, 10, wall)
        m.wall(x + 1, 1, x + 1, 54, 10, "gray_concrete")
        for z in (12, 33, 47):
            m.door(x, z, x + 1, z + 4, 5)
    m.wall(193, 24, 214, 24, 10, wall)
    m.wall(193, 43, 214, 43, 10, wall)
    m.door(199, 24, 203, 24, 5)
    m.door(207, 43, 211, 43, 5)
    for z in (7, 28, 47):
        m.fill(204, 1, z, 212, 5, z + 5, "purple_stained_glass")
        m.fill(205, 1, z + 1, 211, 4, z + 4, AIR)
        m.door(207, z, 209, z, 3)
        m.fill(204, 6, z, 212, 6, z + 5, wall)
    for z in (7, 20, 33, 47):
        for x in (170, 185, 202):
            m.fixture(x, z, 10)
    for z in (9, 29, 49):
        m.fill(182, 0, z, 188, 0, z, "yellow_concrete")


def habitation(m):
    wall = "red_concrete"
    for z in (91, 101):
        m.wall(1, z, 64, z, 7, wall)
        for x in (10, 28, 47, 57):
            m.door(x, z, x + 3, z)
    for x in (22, 42, 54):
        m.wall(x, 70, x, 90, 7, wall)
    for x in (23, 43):
        m.wall(x, 102, x, 124, 7, wall)
    m.door(22, 79, 22, 82)
    m.door(42, 81, 42, 84)
    for x in (4, 8, 14, 18):
        for z in (74, 81):
            m.fill(x, 1, z, x + 1, 1, z + 3, "cyan_concrete")
            m.fill(x, 2, z, x + 1, 2, z + 2, "light_blue_stained_glass")
    for x in (26, 34, 45, 56):
        for z in (75, 85):
            m.fill(x, 1, z, x + 4, 1, z + 1, "light_gray_concrete")
    for x in (6, 14):
        for z in (106, 113, 120):
            m.fill(x, 1, z, x + 4, 1, z + 1, "smooth_quartz")
            m.fill(x, 1, z + 2, x + 4, 1, z + 2, "brown_concrete")
    for x in (26, 33, 47, 56):
        for z in (106, 116):
            m.fill(x, 1, z, x + 1, 1, z + 3, "light_gray_concrete")
            m.fill(x, 1, z, x + 1, 1, z, "white_concrete")
    for x in (11, 30, 48, 59):
        for z in (75, 87, 96, 108, 120):
            m.fixture(x, z, 7)
    m.sign(5, 88, ["Криозал"])
    m.sign(31, 94, ["Офисы"], 8)
    m.sign(11, 99, ["Столовая"])
    m.sign(30, 99, ["Жилые комнаты"])


def flooded(m):
    wall = "blue_concrete"
    m.fill(66, -4, 70, 125, -1, 124, wall)
    for x, z in [(70, 76), (89, 76), (108, 76), (70, 102), (89, 105), (108, 104)]:
        m.fill(x, -3, z, x + 10, -1, z + 8, "water")
        m.fill(x, 0, z, x + 10, 0, z + 8, "water")
        for side in (x - 1, x + 11):
            m.fill(side, 1, z, side, 2, z + 8, "blue_stained_glass")
        for end in (z - 1, z + 9):
            m.fill(x - 1, 1, end, x + 11, 2, end, "blue_stained_glass")
    m.fill(83, 0, 95, 116, 0, 97, "water")
    m.fill(96, 0, 95, 98, 0, 97, "light_gray_concrete")
    for x, z in [(69, 90), (85, 88), (110, 89), (91, 118), (109, 119)]:
        m.fill(x, 1, z, x + 4, 2, z + 2, "gray_concrete")
        m.fill(x + 1, 2, z, x + 3, 2, z, "copper_block")
        m.fill(x + 1, 3, z + 1, x + 3, 3, z + 1, "sea_lantern")
    for x in (75, 97, 119):
        for z in (73, 92, 100, 120):
            m.fixture(x, z, 8)


def dark_labs(m):
    wall = "black_concrete"
    for z in (88, 106):
        m.wall(127, z, 175, z, 7, wall)
        for x in ((134, 155, 166) if z == 88 else (133, 146, 162)):
            m.door(x, z, x + 3, z)
    m.wall(149, 70, 149, 87, 7, wall)
    m.wall(154, 89, 154, 105, 7, wall)
    m.wall(150, 107, 150, 124, 7, wall)
    m.door(149, 77, 149, 80)
    m.door(154, 98, 154, 101)
    m.door(150, 114, 150, 117)
    for x, z in [(132, 75), (156, 74), (166, 82), (138, 94), (161, 96), (132, 118), (158, 118)]:
        m.fill(x, 1, z, x + 5, 1, z + 2, "gray_concrete")
        m.fill(x, 2, z + 1, x + 4, 3, z + 1, "tinted_glass")
        m.fill(x - 1, 1, z, x - 1, 1, z, "soul_torch")


def service(m):
    for x in range(3, 213, 11):
        m.fill(x, 0, 62, x + 4, 0, 62, "yellow_concrete")
        m.fixture(x + 2, 58, 10)
        m.fixture(x + 2, 66, 10)
    for x, z in [(36, 57), (72, 64), (111, 58), (153, 64), (189, 57), (178, 89), (203, 93)]:
        m.fill(x, 1, z, x + 6, 2, z + 2, "light_gray_concrete")
        m.fill(x, 3, z, x + 4, 3, z + 2, "orange_concrete")
        m.fill(x + 5, 3, z, x + 6, 3, z + 2, "light_blue_stained_glass")
    m.wall(177, 104, 214, 104, 10, "gray_concrete")
    m.door(183, 104, 192, 104, 6)
    m.door(201, 104, 210, 104, 6)
    for z in range(72, 122, 8):
        m.fill(194, 0, z, 194, 0, z + 3, "yellow_concrete")
        for x in (183, 207):
            m.fixture(x, z, 10)


def build_layout():
    m = Map()
    for _, color, bounds, height in ZONES:
        m.shell(bounds, height, color)
    m.shell(GARAGE, 10, "gray")
    m.shell(LOBBY, 6, "light_gray")
    for builder in (warehouses, laboratories, sample_storage, deep_labs, habitation,
                    flooded, dark_labs, service):
        builder(m)

    # Main road gates and transverse links create loops around every wing.
    for z, xs in [(55, [(9, 16), (39, 46), (62, 66), (97, 101), (118, 124),
                       (146, 153), (170, 176), (199, 207)]),
                  (69, [(8, 15), (33, 39), (58, 62), (74, 80), (99, 105),
                       (119, 123), (135, 141), (165, 170), (186, 201)])]:
        for x1, x2 in xs:
            m.door(x1, z, x2, z, 5)
    for x, z in [(53, 24), (107, 25), (161, 12), (65, 94), (126, 95), (176, 96)]:
        m.door(x, z, x, z + 4, 5)

    for x, z, name, rotation in [
        (8, 53, "Склады", 0), (61, 53, "Лаборатории", 0),
        (117, 53, "Склад образцов", 0), (169, 53, "Глубокие|лаборатории", 0),
        (7, 71, "Жилой модуль", 8), (73, 71, "Затопленные|коридоры", 8),
        (134, 71, "Тёмные|лаборатории", 8), (185, 71, "Служебные|коридоры", 8),
    ]:
        m.sign(x, z, name.split("|"), rotation)
    for (x, z), label in zip(EXITS, ("Погрузка", "Дренаж", "Гараж")):
        m.fill(x - 1, 0, z - 1, x + 1, 0, z + 1, "emerald_block")
        m.fixture(x, z, next(h for _, _, (a, b, c, d), h in ZONES
                             if a < x < c and b < z < d) if x < 176 else 10)
        m.sign(x - 2, z, ["ЭВАКУАЦИЯ", label])
    m.sign(14, 88, ["Старт", "Выжившие"])
    m.sign(197, 33, ["Старт", "Охотник"])

    for x in (93, 107, 122):
        for z in (-44, -31):
            m.fixture(x, z, 6)
    m.fill(103, 0, -38, 112, 0, -34, "cyan_concrete")
    m.sign(107, -41, ["LOCKDOWN", "Комплекс B-01"], 0)
    return m


DECKS = [
    ("B1 · Жилой и научный", 48, (4, 1)),
    ("B2 · Складской и карантинный", 32, (0, 2)),
    ("B3 · Инженерный и транспортный", 16, (5, 7)),
    ("B4 · Глубинный блок", 0, (6, 3)),
]
TOWERS = [(6, 12, 20, 13, 19, 7, 11), (234, 242, 248, 235, 241, 243, 247)]
SERVICE_PATHS = [
    [(6, 9, 25, 110), (111, 32, 142, 58), (98, 91, 150, 110),
     (9, 98, 246, 110), (225, 59, 248, 110), (10, 4, 97, 17), (156, 4, 220, 17)],
    [(7, 4, 84, 19), (9, 12, 26, 110), (109, 4, 145, 35), (109, 45, 145, 61),
     (77, 5, 194, 19), (169, 5, 233, 17), (226, 11, 247, 110),
     (122, 94, 247, 110), (5, 96, 95, 110), (92, 81, 113, 109)],
    [(6, 48, 28, 110), (6, 95, 71, 110), (107, 89, 247, 110),
     (104, 45, 170, 61), (218, 27, 249, 110), (66, 6, 126, 16),
     (114, 7, 143, 59), (141, 9, 197, 15), (99, 50, 124, 99)],
    [(5, 32, 27, 110), (6, 90, 119, 110), (113, 65, 143, 103),
     (139, 86, 248, 110), (225, 38, 248, 109), (108, 27, 144, 48),
     (98, 35, 122, 92), (13, 5, 91, 17), (13, 14, 25, 38), (177, 6, 216, 16)],
]


def wing(index):
    offset, deck, slot = next((y, deck, sectors.index(index)) for deck, (_, y, sectors)
                              in enumerate(DECKS) if index in sectors)
    bounds = GARAGE if index == 7 else ZONES[index][2]
    return bounds, 22 + slot * 116, offset, deck


def axis(value, start, end, size):
    return (value - start) * size // (end - start + 1)


def wing_point(index, x, z):
    (x1, z1, x2, z2), left, y, _ = wing(index)
    return left + axis(x, x1, x2, 94), y, 12 + axis(z, z1, z2, 84)


def interval(value, start, end, size, offset):
    return range(offset + axis(value, start, end, size),
                 offset + axis(value + 1, start, end, size))


TEAM_SPAWNS = [(*wing_point(4, *SURVIVOR[:2]), SURVIVOR[2]),
               (*wing_point(3, *HUNTER[:2]), HUNTER[2])]
EVACUATION = [(-51, 32, 80), wing_point(5, *EXITS[1]), (289, 16, 95)]
ANNEX_LABELS = [
    [("Столовая", 14, -18), ("Жилые отсеки", 56, -34), ("Галерея и пробоподготовка", 184, -25)],
    [("Грузовые ангары", -30, 48), ("Газовые ёмкости", 187, -23)],
    [("Насосная и резервуары", -18, 59), ("Гараж и ремонтные боксы", 270, 69)],
    [("Закрытый сектор", -14, 54), ("Гермошлюзы и изоляторы", 188, -21)],
]


def deck_shell(m, deck, base):
    tiles = {(x, z) for x1, z1, x2, z2 in SERVICE_PATHS[deck]
             for x in range(x1, x2 + 1) for z in range(z1, z2 + 1)}
    for x, z in tiles:
        m.fill(x, base, z, x, base, z, "gray_concrete")
        m.fill(x, base + 10, z, x, base + 10, z, "gray_concrete")
        if any(neighbor not in tiles for neighbor in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1))):
            m.fill(x, base + 1, z, x, base + 9, z, "gray_concrete")
        elif (x % 18 <= 2 and z % 10 == 0) or (x % 10 == 0 and z % 18 <= 2):
            m.fill(x, base + 9, z, x, base + 9, z, "sea_lantern")
        if (z in (8, 102) and x % 14 < 6) or (x in (17, 119, 240) and z % 14 < 6):
            m.fill(x, base, z, x, base, z, "yellow_concrete")


def copy_wing(m, layout, index):
    (x1, z1, x2, z2), left, base, _ = wing(index)
    color = ZONES[index][1] + "_concrete"
    height = ZONES[index][3]
    m.fill(left, base + 1, 12, left + 93, base + 10, 95, AIR)
    for z in range(z1, z2 + 1):
        target_z = interval(z, z1, z2, 84, 12)
        for x in range(x1, x2 + 1):
            target_x = interval(x, x1, x2, 94, left)
            at_edge = x in (x1, x2) or z in (z1, z2)
            for y in range(-4 if index == 5 else 0, height + 1):
                block = layout.get(x, y, z)
                if 0 < y < height and at_edge:
                    block = color
                if y == 0 and block == "emerald_block":
                    block = color
                if block.startswith("birch_sign"):
                    block = AIR
                if block == AIR and y > 0:
                    continue
                m.fill(target_x.start, base + y, target_z.start,
                       target_x.stop - 1, base + y, target_z.stop - 1, block)
    # Openings run through the full thickness of the expanded walls.
    north = [left + 18, left + 73]
    south = [left + 18, left + 74]
    west = [51, 79]
    east = [51, 79]
    for centers, fixed, horizontal, out in [
        (north, 12, True, -1), (south, 95, True, 1),
        (west, left, False, -1), (east, left + 93, False, 1),
    ]:
        for center in centers:
            connect = (center, fixed + out * 3) if horizontal else (fixed + out * 3, center)
            if m.get(connect[0], base, connect[1]) == AIR:
                continue
            start, end = sorted((fixed - out * 2, fixed + out * 2))
            if horizontal:
                m.fill(center - 4, base + 1, start, center + 4, base + 5, end, AIR)
            else:
                m.fill(start, base + 1, center - 4, end, base + 5, center + 4, AIR)
    for cx, cz in [(left + 11, 10), (left + 11, 97)]:
        if m.get(cx, base, cz) != AIR:
            m.sign(cx, cz, ZONES[index][0].replace("Затопленные ", "Затопленные|")
                   .replace("Глубокие ", "Глубокие|").replace("Служебные ", "Служебные|").split("|"),
                   0 if cz > 95 else 8, base=base)


def annex(m, base, bounds, height, color):
    x1, z1, x2, z2 = bounds
    block = color + "_concrete"
    m.fill(x1, base, z1, x2, base, z2, block)
    m.fill(x1, base + 1, z1, x2, base + height - 1, z2, AIR)
    m.fill(x1, base + height, z1, x2, base + height, z2, block)
    for a, b, c, d in ((x1, z1, x2, z1), (x1, z2, x2, z2), (x1, z1, x1, z2), (x2, z1, x2, z2)):
        m.fill(a, base + 1, b, c, base + height - 1, d, block)
    if color != "black":
        for x in range(x1 + 6, x2, 13):
            for z in range(z1 + 6, z2, 12):
                m.fill(x, base + height, z, x + 2, base + height, z + 1, "sea_lantern")


def opening(m, base, bounds, height=5):
    x1, z1, x2, z2 = bounds
    m.fill(x1, base + 1, z1, x2, base + height, z2, AIR)


def expand_habitation(m):
    base = 48
    annex(m, base, (28, -49, 88, 12), 7, "red")
    annex(m, base, (0, -38, 34, 5), 7, "red")
    opening(m, base, (33, 6, 45, 13))
    opening(m, base, (63, 6, 73, 13))
    opening(m, base, (26, -27, 36, -18))
    for x in (42, 62):
        m.fill(x, base + 1, -48, x, base + 6, -7, "red_concrete")
        opening(m, base, (x, -24, x, -18), 4)
    m.fill(35, base + 1, -7, 87, base + 6, -7, "red_concrete")
    for x in (37, 53, 70):
        opening(m, base, (x, -7, x + 5, -7), 4)
    for x in (33, 47, 56, 68, 80):
        for z in (-42, -32, -14):
            m.fill(x, base + 1, z, x + 3, base + 1, z + 4, "light_gray_concrete")
            m.fill(x, base + 2, z, x + 3, base + 2, z, "white_concrete")
    for x in (5, 16):
        for z in (-34, -22, -9):
            m.fill(x, base + 1, z, x + 6, base + 1, z + 2, "smooth_quartz")
            m.fill(x, base + 1, z + 4, x + 6, base + 1, z + 4, "brown_concrete")
    m.sign(25, -14, ["Столовая"], base=base)
    m.sign(53, -4, ["Жилой блок"], base=base)

    annex(m, base, (145, -51, 226, 12), 9, "white")
    opening(m, base, (154, 9, 166, 14))
    opening(m, base, (201, 9, 215, 14))
    m.fill(145, base + 1, -15, 225, base + 8, -15, "white_stained_glass")
    opening(m, base, (158, -15, 166, -15))
    opening(m, base, (206, -15, 214, -15))
    m.fill(183, base + 1, -50, 183, base + 8, -16, "light_gray_concrete")
    opening(m, base, (183, -29, 183, -23))
    for x, z in [(151, -43), (164, -35), (151, -24), (189, -44), (201, -32), (214, -24)]:
        m.fill(x, base + 1, z, x + 8, base + 1, z + 2, "smooth_quartz")
        m.fill(x + 2, base + 2, z + 1, x + 6, base + 2, z + 1, "light_blue_stained_glass")
    m.sign(174, -11, ["Галерея", "Подготовка проб"], base=base)


def expand_storage(m):
    base = 32
    annex(m, base, (-59, 20, 22, 89), 13, "orange")
    annex(m, base, (-41, 5, -6, 30), 10, "orange")
    opening(m, base, (18, 30, 25, 43), 7)
    opening(m, base, (18, 64, 25, 77), 7)
    opening(m, base, (-34, 18, -19, 23), 7)
    m.fill(-58, base + 1, 54, 18, base + 12, 54, "orange_concrete")
    opening(m, base, (-42, 54, -31, 54), 8)
    opening(m, base, (-8, 54, 5, 54), 8)
    for x, z in [(-50, 27), (-37, 36), (-20, 24), (-10, 43), (-48, 61), (-35, 73), (-16, 62), (3, 73)]:
        m.fill(x, base + 1, z, x + 8, base + 4, z + 6, "brown_concrete")
        m.fill(x + 1, base + 5, z, x + 6, base + 5, z + 4, "brown_concrete")
    for x in range(-48, 16, 8):
        m.fill(x, base, 47, x + 3, base, 47, "yellow_concrete")
    m.sign(-5, 35, ["Грузовые ангары"], base=base)

    annex(m, base, (148, -53, 225, 12), 10, "lime")
    opening(m, base, (152, 8, 160, 14))
    opening(m, base, (206, 8, 217, 14))
    m.fill(148, base + 1, -14, 225, base + 9, -14, "green_concrete")
    m.fill(185, base + 1, -52, 185, base + 9, -15, "green_concrete")
    for x in (156, 204):
        opening(m, base, (x, -14, x + 6, -14))
    opening(m, base, (185, -34, 185, -27))
    for x, z in [(155, -43), (168, -28), (192, -43), (207, -28)]:
        m.fill(x, base + 1, z, x + 7, base + 5, z + 7, "green_stained_glass")
        m.fill(x + 1, base + 2, z + 1, x + 6, base + 4, z + 6, AIR)
        m.fill(x, base + 6, z, x + 7, base + 6, z + 7, "lime_concrete")
        m.fill(x + 2, base + 7, z + 2, x + 5, base + 7, z + 5, "iron_block")
    m.sign(176, -10, ["Карантин", "Газовые ёмкости"], base=base)


def expand_engineering(m):
    base = 16
    annex(m, base, (-48, 38, 22, 101), 10, "blue")
    opening(m, base, (18, 45, 25, 57), 6)
    opening(m, base, (18, 78, 25, 92), 6)
    for x, z in [(-41, 44), (-21, 44), (-38, 72), (-12, 78)]:
        m.fill(x - 1, base - 4, z - 1, x + 14, base, z + 13, "blue_concrete")
        m.fill(x, base - 3, z, x + 13, base, z + 12, "water")
        for px in (x - 1, x + 14):
            m.fill(px, base + 1, z, px, base + 2, z + 12, "blue_stained_glass")
        for pz in (z - 1, z + 13):
            m.fill(x - 1, base + 1, pz, x + 14, base + 2, pz, "blue_stained_glass")
    for x in (-19, 0):
        m.fill(x, base + 1, 64, x + 8, base + 3, 68, "gray_concrete")
        m.fill(x + 2, base + 3, 65, x + 6, base + 3, 67, "copper_block")
        for port in (x + 2, x + 6):
            m.fill(port, base + 4, 66, port, base + 6, 66, "orange_concrete")
            m.fill(port, base + 6, 61, port, base + 6, 71, "orange_concrete")
    m.fill(-25, base + 6, 71, 16, base + 6, 72, "orange_concrete")
    m.fill(-27, base + 1, 71, -25, base + 6, 72, "gray_concrete")
    m.fill(16, base + 1, 71, 18, base + 6, 72, "gray_concrete")
    m.sign(11, 61, ["Насосная"], base=base)

    annex(m, base, (231, 29, 301, 101), 12, "gray")
    annex(m, base, (265, 13, 301, 40), 12, "gray")
    opening(m, base, (229, 39, 233, 54), 8)
    opening(m, base, (229, 77, 233, 92), 8)
    opening(m, base, (273, 38, 293, 41), 8)
    for x in range(240, 296, 12):
        m.fill(x, base, 60, x + 5, base, 61, "yellow_concrete")
    for x, z in [(248, 36), (261, 79), (280, 50), (282, 85)]:
        m.fill(x, base + 1, z, x + 13, base + 3, z + 5, "light_gray_concrete")
        m.fill(x + 10, base + 4, z, x + 13, base + 4, z + 5, "light_blue_stained_glass")
        m.fill(x, base + 4, z, x + 9, base + 4, z + 5, "orange_concrete")
    m.sign(256, 57, ["Ремонтный бокс"], base=base)


def expand_deep(m):
    base = 0
    annex(m, base, (-45, 32, 22, 89), 9, "black")
    opening(m, base, (18, 40, 25, 48))
    opening(m, base, (18, 69, 25, 79))
    m.fill(-16, base + 1, 33, -16, base + 8, 88, "black_concrete")
    m.fill(-44, base + 1, 58, 21, base + 8, 58, "black_concrete")
    opening(m, base, (-16, 43, -16, 50), 4)
    opening(m, base, (-16, 76, -16, 82), 4)
    opening(m, base, (-38, 58, -31, 58), 4)
    opening(m, base, (2, 58, 8, 58), 4)
    for x, z in [(-38, 42), (-27, 48), (-37, 71), (-23, 79), (-8, 37), (5, 49), (9, 70)]:
        m.fill(x, base + 1, z, x + 6, base + 1, z + 3, "gray_concrete")
        m.fill(x, base + 2, z, x + 4, base + 4, z, "tinted_glass")
        m.fill(x - 1, base + 1, z, x - 1, base + 1, z, "soul_torch")
    m.sign(12, 40, ["Наблюдение"], base=base)

    annex(m, base, (147, -58, 228, 12), 13, "purple")
    opening(m, base, (161, 9, 174, 14), 7)
    opening(m, base, (204, 9, 218, 14), 7)
    for z in (-12, -9, -39, -36):
        m.fill(148, base + 1, z, 227, base + 12, z, "gray_concrete")
        opening(m, base, (155 if z > -20 else 184, z, 173 if z > -20 else 198, z), 8)
    for x, z in [(172, -32), (201, -33), (153, -54), (202, -54)]:
        m.fill(x, base + 1, z, x + 15, base + 7, z + 11, "purple_stained_glass")
        m.fill(x + 1, base + 1, z + 1, x + 14, base + 6, z + 10, AIR)
        opening(m, base, (x + 6, z + 11, x + 9, z + 11), 4)
        m.fill(x, base + 8, z, x + 15, base + 8, z + 11, "gray_concrete")
        m.fill(x + 2, base + 8, z + 3, x + 13, base + 8, z + 3, "sea_lantern")
    m.sign(180, -5, ["Гермошлюз", "Камеры изоляции"], base=base)


def stairs(m):
    for x1, split, x2, sx1, sx2, lane1, lane2 in TOWERS:
        for x in (x1, x2):
            m.fill(x, 0, 111, x, 60, 135, "gray_concrete")
        m.fill(x1, 0, 135, x2, 60, 135, "gray_concrete")
        m.fill(x1, 60, 111, x2, 60, 135, "gray_concrete")
        m.fill(x1, 49, 111, x2, 60, 111, "gray_concrete")
        for _, base, _ in DECKS:
            m.fill(x1 + 1, base + 1, 110, x2 - 1, base + 7, 110, AIR)
            m.fill(x1 + 1, base, 111, x2 - 1, base, 113, "gray_concrete")
            m.fill(lane1, base, 114, lane2, base, 134, "light_gray_concrete")
            m.fill(x1 + 1, base, 130, x2 - 1, base, 134, "gray_concrete")
            m.fill(split, base, 114, split, base + 15 if base < 48 else 59, 129, "gray_concrete")
            for z in (116, 124, 132):
                m.fill(lane1 + 1, base + 1, z, lane1 + 1, base + 1, z, "sea_lantern")
            m.sign(lane1, 112, [f"B{1 + (48 - base) // 16}", "Лестница"], 8, base=base)
            if base < 48:
                for step in range(16):
                    m.fill(sx1, base + 1 + step, 114 + step, sx2, base + 1 + step, 114 + step,
                           "polished_andesite_stairs[facing=south]")
        m.fill(sx1, 49, 114, sx2, 59, 114, "gray_concrete")


def build():
    m = Map()
    layout = build_layout()
    for deck, (_, base, sectors) in enumerate(DECKS):
        deck_shell(m, deck, base)
        for sector in sectors:
            copy_wing(m, layout, sector)
    for expand in (expand_habitation, expand_storage, expand_engineering, expand_deep):
        expand(m)
    stairs(m)
    for _, base, _ in DECKS:
        edge = set()
        for x in range(-59, 302):
            for z in range(-58, 110):
                if m.get(x, base, z) == AIR or m.get(x, base + 2, z) != AIR:
                    continue
                for nx, nz in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
                    if m.get(nx, base, nz) == AIR and m.get(nx, base + 2, nz) == AIR:
                        edge.add((nx, nz))
        for x, z in edge:
            m.fill(x, base, z, x, base + 8, z, "gray_concrete")
    for (x, y, z), name in zip(EVACUATION, ("Погрузка", "Дренаж", "Гараж")):
        m.fill(x - 1, y, z - 1, x + 1, y, z + 1, "emerald_block")
        m.sign(x - 2, z, ["ЭВАКУАЦИЯ", name], base=y)
    for (x, y, z, _), role in zip(TEAM_SPAWNS, ("Выжившие", "Охотник")):
        m.sign(x + 2, z, ["Старт", role], base=y)
    for x, z, name, rotation in [(5, 88, "Криозал", 0), (31, 94, "Офисы", 8),
                                 (11, 99, "Столовая", 0), (30, 99, "Жилые комнаты", 0)]:
        tx, base, tz = wing_point(4, x, z)
        m.sign(tx, tz, [name], rotation, base=base)
    for x in range(LOBBY[0], LOBBY[2] + 1):
        for z in range(LOBBY[1], LOBBY[3] + 1):
            for y in range(7):
                m.fill(x, y, z, x, y, z, layout.get(x, y, z))
    for signs in layout.signs.values():
        for sign in signs:
            if sign["z"] < 0:
                m.signs[int(sign["x"]) // 16, int(sign["z"]) // 16].append(sign)
    m.sign(100, -41, ["B1 / B2", "Жилой модуль", "Склады и образцы"])
    m.sign(114, -41, ["B3 / B4", "Вода и транспорт", "Глубокие лаб."])
    return m


def verify(m):
    def clear(x, y, z):
        return m.get(x, y, z) not in (AIR, "water") and all(
            m.get(x, y + height, z) in (AIR, "birch_sign[rotation=0]", "birch_sign[rotation=8]", "soul_torch")
            for height in (1, 2, 3))

    total = 0
    for deck, (label, floor, sectors) in enumerate(DECKS):
        start = (10, floor, 109)
        assert clear(*start)
        visited = {start}
        frontier = deque([start])
        while frontier:
            x, y, z = frontier.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1):
                    tile = (x + dx, y + dy, z + dz)
                    if tile not in visited and tile[2] <= 110 and clear(*tile):
                        visited.add(tile)
                        frontier.append(tile)
        originals = [(20, 17), (79, 26), (137, 27), (184, 37),
                     (33, 96), (86, 100), (159, 92), (198, 83)]
        anchors = [wing_point(index, *originals[index]) for index in sectors]
        anchors += [p for p in EVACUATION if p[1] == floor]
        anchors += [p[:3] for p in TEAM_SPAWNS if p[1] == floor]
        anchors += [(10, floor, 110), (245, floor, 110)]
        anchors += [(x, floor, z) for _, x, z in ANNEX_LABELS[deck]]
        missing = [p for p in anchors if not any((p[0] + dx, p[1], p[2] + dz) in visited
                   for dx in range(-2, 3) for dz in range(-2, 3))]
        assert not missing, (label, missing, len(visited))
        assert len(visited) > 19000, (label, len(visited))
        total += len(visited)
    for _, _, _, sx1, sx2, lane1, lane2 in TOWERS:
        for base in (0, 16, 32):
            for step in range(16):
                x, y, z = (sx1 + sx2) // 2, base + 1 + step, 114 + step
                assert m.get(x, y, z).startswith("polished_andesite_stairs")
                assert all(m.get(x, y + dy, z) == AIR for dy in (1, 2, 3))
            assert clear((lane1 + lane2) // 2, base + 16, 131)
    print(f"{total} connected walkable tiles across four decks, two stairs and three exits")


def encode_section(y, blocks):
    names = {AIR: 0}
    entries = [0] * 4096
    for (x, height, z), block in blocks:
        index = (height % 16) * 256 + (z % 16) * 16 + x % 16
        entries[index] = names.setdefault(block, len(names))
    palette = []
    for block in names:
        name, _, properties = block.partition("[")
        state = nbt.Compound({"Name": nbt.String("minecraft:" + name)})
        if properties:
            state["Properties"] = nbt.Compound({key: nbt.String(value)
                for key, value in (pair.split("=") for pair in properties[:-1].split(","))})
        palette.append(state)
    states = nbt.Compound({"palette": nbt.List[nbt.Compound](palette)})
    if len(names) > 1:
        bits = max(4, (len(names) - 1).bit_length())
        per_word = 64 // bits
        words = []
        for start in range(0, 4096, per_word):
            word = sum(value << (i * bits) for i, value in enumerate(entries[start:start + per_word]))
            words.append(word - (1 << 64) if word >= 1 << 63 else word)
        states["data"] = nbt.LongArray(words)
    return nbt.Compound({
        "Y": nbt.Byte(y), "block_states": states,
        "biomes": nbt.Compound({"palette": nbt.List[nbt.String]([nbt.String("minecraft:plains")])}),
    })


def encode_chunk(cx, cz, blocks, signs):
    sections = defaultdict(list)
    for position, block in blocks.items():
        sections[position[1] // 16].append((position, block))
    chunk = nbt.File({
        "DataVersion": nbt.Int(3465), "xPos": nbt.Int(cx), "zPos": nbt.Int(cz), "yPos": nbt.Int(-4),
        "Status": nbt.String("full"), "LastUpdate": nbt.Long(0), "InhabitedTime": nbt.Long(0),
        "sections": nbt.List[nbt.Compound]([encode_section(y, sections[y]) for y in range(-4, 20)]),
        "block_entities": nbt.List[nbt.Compound](signs),
        "block_ticks": nbt.List[nbt.Compound](), "fluid_ticks": nbt.List[nbt.Compound](),
        "structures": nbt.Compound({"starts": nbt.Compound(), "References": nbt.Compound()}),
        "PostProcessing": nbt.List[nbt.List](),
    })
    buf = BytesIO()
    chunk.write(buf)
    return zlib.compress(buf.getvalue())


def write_regions(m, world):
    regions = defaultdict(list)
    for (cx, cz), blocks in m.chunks.items():
        if blocks:
            regions[cx // 32, cz // 32].append((cx, cz, blocks))
    directory = world / "region"
    directory.mkdir()
    for (rx, rz), chunks in regions.items():
        header = bytearray(8192)
        sector = 2
        with (directory / f"r.{rx}.{rz}.mca").open("wb") as file:
            file.seek(len(header))
            for cx, cz, blocks in sorted(chunks):
                compressed = encode_chunk(cx, cz, blocks, m.signs[cx, cz])
                framed = struct.pack(">IB", len(compressed) + 1, 2) + compressed
                size = (len(framed) + 4095) // 4096
                index = ((cx % 32) + 32 * (cz % 32)) * 4
                struct.pack_into(">I", header, index, sector << 8 | size)
                struct.pack_into(">I", header, index + 4096, int(time.time()))
                file.write(framed.ljust(size * 4096, b"\0"))
                sector += size
            file.seek(0)
            file.write(header)


def point(x, y, z, yaw=0):
    return nbt.Compound({
        "Dimension": nbt.String("minecraft:overworld"), "X": nbt.Double(x + 0.5),
        "Y": nbt.Double(FLOOR + y + 1), "Z": nbt.Double(z + 0.5), "Yaw": nbt.Float(yaw),
        "Pitch": nbt.Float(0),
    })


def write_settings(world, template, spawns=TEAM_SPAWNS, exits=EVACUATION,
                   name="Lockdown · Комплекс B-01 · Расширенный", lobby_spawn=(107, 65, -35),
                   lobby_return=None):
    level = nbt.load(template)
    data = level["Data"]
    data.pop("Player", None)
    data["LevelName"] = nbt.String(name)
    data["GameType"] = nbt.Int(2)
    data["allowCommands"] = nbt.Byte(1)
    data["SpawnX"], data["SpawnY"], data["SpawnZ"] = map(nbt.Int, lobby_spawn)
    data["SpawnAngle"] = nbt.Float(180)
    data["DayTime"] = nbt.Long(18000)
    for key in ("raining", "thundering"):
        data[key] = nbt.Byte(0)
    for key in ("doMobSpawning", "doDaylightCycle", "doWeatherCycle", "doTraderSpawning", "doPatrolSpawning"):
        data["GameRules"][key] = nbt.String("false")
    data["GameRules"]["spawnRadius"] = nbt.String("0")
    enabled = [pack for pack in data["DataPacks"]["Enabled"] if pack != "mod:lockdown_test_lan"]
    data["DataPacks"]["Enabled"] = nbt.List[nbt.String]([*enabled, nbt.String("file/b01-atmosphere")])
    worldgen = data["WorldGenSettings"]
    worldgen["generate_features"] = nbt.Byte(0)
    flat = worldgen["dimensions"]["minecraft:overworld"]["generator"]["settings"]
    flat["layers"] = nbt.List[nbt.Compound]([nbt.Compound({"block": nbt.String("minecraft:air"),
                                                         "height": nbt.Int(1)})])
    flat["structure_overrides"] = nbt.List[nbt.String]()
    level.save(world / "level.dat", gzipped=True)
    (world / "data").mkdir()
    arena = nbt.Compound({"Survivor": point(*spawns[0]), "Hunter": point(*spawns[1]),
                          "Exits": nbt.List[nbt.Compound]([point(*exit) for exit in exits])})
    if lobby_return is not None:
        arena["Lobby"] = point(*lobby_return)
    nbt.File({
        "DataVersion": nbt.Int(3465),
        "data": arena,
    }).save(world / "data" / "lockdown_arena.dat", gzipped=True)


def write_gas(world):
    pack = world / "datapacks" / "b01-atmosphere"
    tags = pack / "data" / "minecraft" / "tags" / "functions"
    functions = pack / "data" / "b01" / "functions"
    tags.mkdir(parents=True)
    functions.mkdir(parents=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 15,
        "description": "B-01 sample storage atmosphere"}}), encoding="utf-8")
    (tags / "load.json").write_text('{"values":["b01:gas"]}', encoding="utf-8")
    commands = ["schedule function b01:gas 8t replace"]
    for x, z in GAS_ROOMS:
        for dx, dz in ((-4, -4), (0, 0), (5, 4)):
            tx, base, tz = wing_point(2, x + dx, z + dz)
            commands.append(f"execute positioned {tx} {FLOOR+base+1}.5 {tz} "
                            "if entity @a[distance=..17] run particle "
                            "minecraft:dust 0.55 0.77 0.20 1.8 ~ ~ ~ 4 0.9 4 0 40 normal @a[distance=..17]")
    for x, z in ((157, -39), (168, -23), (179, -44), (192, -23), (202, -38), (218, -29)):
        commands.append(f"execute positioned {x} {FLOOR+33}.5 {z} "
                        "if entity @a[distance=..20] run particle "
                        "minecraft:dust 0.62 0.80 0.22 1.8 ~ ~ ~ 6 1.2 5 0 56 normal @a[distance=..20]")
    (functions / "gas.mcfunction").write_text("\n".join(commands) + "\n", encoding="utf-8")


def plan(m, path):
    scale = 2
    west, north, east, south = -60, -59, 302, 136
    image = Image.new("RGB", (1600, 1050), "#101418")
    draw = ImageDraw.Draw(image)
    windows = Path("C:/Windows/Fonts")

    def normal(size):
        return ImageFont.truetype(str(windows / "segoeui.ttf"), size)

    def bold(size):
        return ImageFont.truetype(str(windows / "segoeuib.ttf"), size)

    title = bold(31)
    heading = bold(22)
    label = bold(14)
    draw.text((45, 24), "LOCKDOWN  /  КОМПЛЕКС B-01", font=title, fill="#f3f5f6")
    draw.text((45, 65), "Расширенный макет · 4 этажа · 8 секторов · до 361 блока в ширину",
              font=normal(19), fill="#aebbc4")

    def marker(position, offset, text, color):
        x, _, z = position[:3]
        px, py = offset[0] + (x - west) * scale + 1, offset[1] + (z - north) * scale + 1
        draw.ellipse((px - 10, py - 10, px + 10, py + 10), fill=color, outline="#101418", width=2)
        draw.text((px, py), text, font=label, fill="#101418", anchor="mm")

    for i, (name, base, sectors) in enumerate(DECKS):
        offset = (45 + (i % 2) * 770, 129 + (i // 2) * 448)
        draw.text((offset[0], offset[1] - 33), name, font=heading, fill="#f3f5f6")
        palette = {key + "_concrete": tuple(bytes.fromhex(value[1:])) for key, value in COLORS.items()}
        palette.update({"water": (26, 119, 200), "emerald_block": (33, 234, 151),
                        "yellow_concrete": (160, 143, 67)})
        for z in range(north, south):
            for x in range(west, east):
                if 86 <= x <= 129 and -49 <= z <= -25 and base == 0:
                    continue
                floor = m.get(x, base, z)
                body = m.get(x, base + 2, z)
                if floor == AIR and body == AIR:
                    continue
                else:
                    color = palette.get(floor, (109, 115, 124))
                    if body != AIR:
                        factor = 0.37 if body.endswith("_concrete") else 0.65
                        color = tuple(round(v * factor) for v in color)
                px, py = offset[0] + (x - west) * scale, offset[1] + (z - north) * scale
                draw.rectangle((px, py, px + scale - 1, py + scale - 1), fill=color)

        captions = list(ANNEX_LABELS[i])
        for sector in sectors:
            _, left, _, _ = wing(sector)
            captions.append((ZONES[sector][0], left + 47, 52))
        for caption, x, z in captions:
            px, py = offset[0] + (x - west) * scale, offset[1] + (z - north) * scale
            box = draw.textbbox((px, py), caption, font=label, anchor="mm")
            draw.rounded_rectangle((box[0] - 6, box[1] - 4, box[2] + 6, box[3] + 4), 4, fill="#13191e")
            draw.text((px, py), caption, font=label, fill="white", anchor="mm")
        for letter, x in (("A", 13), ("Б", 241)):
            marker((x, base, 124), offset, letter, "#aad8f3")
        for position, letter, color in [(TEAM_SPAWNS[0], "В", "#f7e9ab"), (TEAM_SPAWNS[1], "О", "#ffb8e3")]:
            if position[1] == base:
                marker(position, offset, letter, color)
        for number, position in enumerate(EVACUATION, 1):
            if position[1] == base:
                marker(position, offset, str(number), "#37e6a1")

    draw.text((45, 1014),
              "A / Б — лестницы   •   В — выжившие   •   О — охотник   •   1 — погрузка   •   2 — дренаж   •   3 — гараж",
              font=normal(18), fill="#ccd6dc")
    image.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("template", type=Path, help="level.dat from a flat Forge 1.20.1 world")
    parser.add_argument("world", type=Path)
    parser.add_argument("preview", type=Path)
    args = parser.parse_args()
    m = build()
    verify(m)
    args.world.mkdir(parents=True)
    write_settings(args.world, args.template)
    write_gas(args.world)
    write_regions(m, args.world)
    plan(m, args.preview)


if __name__ == "__main__":
    main()
