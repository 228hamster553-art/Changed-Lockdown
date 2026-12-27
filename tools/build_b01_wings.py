"""Generate the five-deck B-01 wings world and its plan (nbtlib, Pillow)."""

import argparse
from collections import deque
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

import build_b01 as save


MIN_X, MIN_Z = -133, -108
WIDTH, DEPTH = 275, 243
TOWERS = [(-67, 29), (66, 21)]
RISE = 9
LEVELS = [
    ("B1 · Жилой и научный", 4 * RISE),
    ("B2 · Склады и карантин", 3 * RISE),
    ("B3 · Служебный и грузовой", 2 * RISE),
    ("B4 · Затопленный", RISE),
    ("B5 · Нижние лаборатории", 0),
]
UPPER, STORAGE, FREIGHT, FLOODED, LOWER = [y for _, y in LEVELS]
GRAY, RED, WHITE, ORANGE, LIME, BLUE, BLACK, PURPLE = range(1, 9)
PALETTE = {
    GRAY: ("gray", "#9aa7be"), RED: ("red", "#ff735f"),
    WHITE: ("white", "#e7ebe8"), ORANGE: ("orange", "#ffab55"),
    LIME: ("lime", "#b3e745"), BLUE: ("blue", "#49abfa"),
    BLACK: ("black", "#a99bc9"), PURPLE: ("purple", "#da79ff"),
}
SPAWNS = [(-91, UPPER, -48, -45), (88, 0, -59, 45)]
EXITS = [(-113, STORAGE, -44), (104, FREIGHT, 67), (-113, FLOODED, 65)]
GAS = [(67, -63), (83, -48), (108, -28), (111, -54), (62, 1), (44, -33)]
FLOWS = [
    "Криозал → жилой коридор → пост доступа → приём проб → лаборатории",
    "Погрузка и стеллажи на западе · вход к образцам через санпропускник",
    "Сортировка → гараж · электрика и ремонт в боковых отсеках",
    "Резервуары → насосная → дренаж · сухой проход к генераторам",
    "Пост охраны → двойной шлюз → лаборатории → камеры изоляции",
]
CHECKPOINTS = [
    (UPPER, -13, -3, 12, 3, "gray_concrete"),
    (STORAGE, 11, -9, 25, -2, "light_gray_concrete"),
    (LOWER, 11, -8, 24, 0, "gray_concrete"),
]


def squared(points):
    route = [points[0]]
    for (x, z), (end_x, end_z) in zip(points, points[1:]):
        if x != end_x and z != end_z:
            route.append((end_x, z) if abs(end_x - x) >= abs(end_z - z) else (x, end_z))
        route.append((end_x, end_z))
    return route


class Deck:
    def __init__(self, number, name, y):
        self.number = number
        self.name = name
        self.y = y
        self.mask = Image.new("L", (WIDTH, DEPTH))
        self.draw = ImageDraw.Draw(self.mask)
        self.rooms = Image.new("1", (WIDTH, DEPTH))
        self.draw_rooms = ImageDraw.Draw(self.rooms)
        self.lights = set()
        self.labels = []
        self.doors = []
        self.partitions = []

    def room(self, color, points):
        pixels = [(x - MIN_X, z - MIN_Z) for x, z in squared([*points, points[0]])]
        self.draw.polygon(pixels, fill=color)
        self.draw_rooms.polygon(pixels, fill=1)

    def rectangle(self, color, x, z, width, length):
        self.room(color, [(x, z), (x + width - 1, z), (x + width - 1, z + length - 1), (x, z + length - 1)])

    def passage(self, bounds):
        a, b, c, d = bounds
        self.draw_rooms.rectangle((a - MIN_X, b - MIN_Z, c - MIN_X, d - MIN_Z), fill=0)

    def corridor(self, color, width, *points):
        radius = width // 2
        route = squared(points)
        for (x, z), (end_x, end_z) in zip(route, route[1:]):
            a, b = min(x, end_x) - radius, min(z, end_z) - radius
            c, d = max(x, end_x) + radius, max(z, end_z) + radius
            self.draw.rectangle((a - MIN_X, b - MIN_Z, c - MIN_X, d - MIN_Z), fill=color)
            self.passage((a, b, c, d))
            spacing = 23 if color == BLACK else 11
            length = math.hypot(end_x - x, end_z - z)
            for distance in range(spacing // 2, int(length), spacing):
                ratio = distance / length
                self.lights.add((round(x + (end_x - x) * ratio), round(z + (end_z - z) * ratio)))

    def label(self, x, z, name, lines):
        self.labels.append((x, z, name, lines))

    def door(self, x, z, axis, color=GRAY):
        self.doors.append((x, z, axis, color))

    def partition(self, color, points, doors):
        path = squared(points)
        wall_points = []
        for (x, z), (end_x, end_z) in zip(path, path[1:]):
            wall_points.extend((px, pz) for px in range(min(x, end_x), max(x, end_x) + 1)
                               for pz in range(min(z, end_z), max(z, end_z) + 1)
                               if self.at(px, pz))
        doors = [min(wall_points, key=lambda p: (p[0]-x)**2+(p[1]-z)**2) for x, z in doors]
        self.partitions.append((color, path, doors))

    def at(self, x, z):
        px, pz = x - MIN_X, z - MIN_Z
        if 0 <= px < WIDTH and 0 <= pz < DEPTH:
            return self.mask.getpixel((px, pz))
        return 0

    def ceiling(self, x, z):
        if not self.rooms.getpixel((x - MIN_X, z - MIN_Z)):
            return 4
        is_loading_bay = self.at(x, z) == ORANGE and x < -85 and z < -20
        is_garage = self.number == 3 and x >= 84 and z >= 34
        return 6 if is_loading_bay or is_garage else 5

    def place(self, world):
        base = self.y
        for pz in range(DEPTH):
            for px in range(WIDTH):
                color = self.mask.getpixel((px, pz))
                if not color:
                    continue
                x, z = px + MIN_X, pz + MIN_Z
                wall = PALETTE[color][0] + "_concrete"
                height = self.ceiling(x, z)
                world.fill(x, base, z, x, base, z, wall)
                world.fill(x, base + height, z, x, base + height + 1, z, wall)
                if any(not self.at(a, b) for a, b in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1))):
                    world.fill(x, base + 1, z, x, base + height - 1, z, wall)
                elif color != BLACK and (x % 11 in (0, 1) and z % 10 == 0):
                    world.fill(x, base + height, z, x, base + height, z, "sea_lantern")
                elif color == BLACK and x % 17 == 0 and z % 17 == 0:
                    world.fill(x, base + height - 1, z, x, base + height - 1, z, "soul_lantern[hanging=true]")
                if height == 4 and (x, z) in self.lights and world.get(x, base + 3, z) == save.AIR:
                    world.fill(x, base + height, z, x, base + height, z, "sea_lantern")

        for x, z, axis, color in self.doors:
            for distance in range(-4, 5):
                px, pz = (x + distance, z) if axis == "x" else (x, z + distance)
                if not self.at(px, pz):
                    continue
                world.fill(px, base, pz, px, base, pz, "yellow_concrete")
                if 3 <= abs(distance) and world.get(px, base + 2, pz) == save.AIR:
                    wall = PALETTE[color][0] + "_concrete"
                    world.fill(px, base + 1, pz, px, base + 3, pz, wall)
        for color, points, doors in self.partitions:
            mask = Image.new("1", (WIDTH, DEPTH))
            draw = ImageDraw.Draw(mask)
            draw.line([(x-MIN_X, z-MIN_Z) for x, z in points], fill=1, width=2, joint="curve")
            for z in range(MIN_Z, MIN_Z + DEPTH):
                for x in range(MIN_X, MIN_X + WIDTH):
                    if not mask.getpixel((x-MIN_X, z-MIN_Z)) or not self.at(x, z):
                        continue
                    block = PALETTE[color][0] + "_concrete"
                    if any((x-dx)**2+(z-dz)**2 <= 4 for dx, dz in doors):
                        world.fill(x, base, z, x, base, z, "yellow_concrete")
                        world.fill(x, base + 4, z, x, base + self.ceiling(x, z), z, block)
                        continue
                    world.fill(x, base + 1, z, x, base + self.ceiling(x, z), z, block)
        for x, z, _, lines in self.labels:
            if world.get(x, base + 1, z) == save.AIR:
                world.sign(x, z, lines, base=base)


def upper(a):
    a.room(RED, [(-114,-67),(-78,-67),(-78,-77),(-55,-77),(-55,-55),(-28,-55),
                 (-28,-37),(-14,-37),(-14,21),(-25,21),(-25,63),(-47,71),(-72,71),
                 (-72,50),(-103,50),(-103,28),(-118,28),(-118,-20),(-112,-20),(-112,-39),(-118,-39)])
    a.room(WHITE, [(5,-55),(31,-55),(31,-80),(79,-80),(88,-71),(88,-55),
                   (107,-55),(107,-43),(122,-43),(122,-4),(110,-4),(110,8),
                   (119,8),(119,43),(106,56),(79,56),(79,63),(62,63),
                   (62,49),(33,49),(33,34),(9,34),(9,21),(-1,21),(-1,-30),(5,-30)])
    a.rectangle(GRAY,-20,-12,33,23)
    a.corridor(GRAY,6,(-26,0),(24,0))
    a.partition(RED,[(-108,-27),(-79,-27),(-74,-34),(-57,-34),(-47,-48),(-47,-62)],
                [(-93,-27),(-62,-34),(-47,-53)])
    a.partition(RED,[(-117,3),(-95,3),(-85,-13),(-56,-13),(-48,-24),(-31,-24),(-24,-31)],
                [(-103,3),(-88,-8),(-70,-13),(-43,-24)])
    a.partition(RED,[(-100,31),(-84,27),(-80,15),(-48,15),(-41,29),(-25,33)],
                [(-91,28),(-76,15),(-51,15),(-40,30)])
    a.partition(RED,[(-102,41),(-95,51),(-82,51),(-74,45),(-57,45),(-45,51),(-25,54)],
                [(-66,45),(-48,49)])
    a.partition(WHITE,[(30,-57),(41,-44),(60,-43),(74,-56),(94,-57)],
                [(42,-44),(64,-47),(87,-57)])
    a.partition(WHITE,[(27,-30),(49,-28),(66,-16),(85,-21),(103,-24),(120,-18)],
                [(38,-29),(57,-23),(75,-18),(102,-24)])
    a.partition(WHITE,[(34,-28),(29,-6),(39,6),(62,8),(73,16),(91,11),(117,13)],
                [(32,-21),(46,7),(72,16),(99,12)])
    a.partition(WHITE,[(39,33),(56,36),(74,43),(88,39),(111,40)],[(49,35),(77,42),(99,40)])
    a.partition(RED,[(-103,-67),(-103,-28)],[(-103,-49)])
    a.partition(RED,[(-58,17),(-58,35),(-44,35),(-44,62)],[(-58,25),(-44,53)])
    a.partition(WHITE,[(69,-80),(69,-60),(62,-60),(62,-41)],[(69,-70),(62,-52)])
    a.partition(WHITE,[(89,14),(89,31),(104,31),(104,48)],[(89,23),(104,43)])
    a.passage((-103,-30,-57,-25))
    a.passage((40,-30,77,-25))
    a.label(-92,-48,"Криозал",["Криозал"])
    a.label(-89,-8,"Столовая",["Столовая"])
    a.label(-49,-43,"Жилые отсеки",["Жилые отсеки"])
    a.label(-43,45,"Офисы",["Офисы"])
    a.label(4,0,"Пост доступа",["Пост доступа","B1"])
    a.label(60,-65,"Лаборатории",["Лаборатории"])
    a.label(101,-34,"Галерея проб",["Галерея проб"])
    a.label(91,45,"Медблок",["Медблок"])


def quarantine(a):
    a.room(ORANGE,[(-127,-60),(-107,-60),(-107,-79),(-72,-79),(-72,-73),(-49,-73),
                   (-49,-56),(-18,-56),(-18,-47),(2,-47),(8,-41),(8,-5),(-12,-5),
                   (-12,38),(-24,38),(-24,53),(-60,53),(-60,61),(-84,61),(-95,50),
                   (-104,50),(-104,34),(-122,34),(-122,4),(-127,4)])
    a.room(LIME,[(4,-52),(29,-66),(49,-66),(49,-80),(63,-94),(94,-94),(94,-87),
                 (116,-87),(125,-78),(125,-56),(111,-56),(111,-46),(129,-46),
                 (129,-10),(118,0),(109,0),(109,12),(115,12),(115,36),(101,50),
                 (64,50),(64,40),(44,40),(44,30),(22,30),(22,12),(9,12),(9,-9),(-2,-9),(-2,-39)])
    a.rectangle(GRAY,-10,-15,28,21)
    a.corridor(GRAY,6,(-19,-5),(24,-5))
    a.partition(ORANGE,[(-123,-19),(-98,-19),(-82,-25),(-59,-27),(-47,-39),(-43,-52)],
                [(-109,-19),(-77,-25),(-51,-35)])
    a.partition(ORANGE,[(-106,27),(-78,27),(-62,7),(-42,10),(-25,23),(-15,25)],
                [(-90,27),(-71,19),(-53,8),(-28,21)])
    a.partition(ORANGE,[(-60,-78),(-61,-57),(-58,-39),(-46,-26),(-27,-22)],
                [(-61,-63),(-53,-33),(-31,-23)])
    a.partition(LIME,[(36,-66),(41,-49),(58,-44),(77,-49),(92,-45),(114,-54)],
                [(42,-49),(67,-46),(99,-48)])
    a.partition(LIME,[(44,-32),(52,-12),(62,-7),(81,-13),(98,-3),(123,-8)],
                [(49,-20),(72,-10),(91,-7),(110,-5)])
    a.partition(LIME,[(39,13),(51,25),(79,24),(94,34),(111,29)],[(46,20),(70,24),(96,33)])
    a.partition(ORANGE,[(-95,-74),(-95,-53),(-85,-53),(-85,-28)],[(-95,-61),(-85,-43)])
    a.partition(ORANGE,[(-57,12),(-57,31),(-38,31),(-38,51)],[(-57,24),(-38,41)])
    a.partition(LIME,[(96,-89),(96,-61),(103,-61),(103,-43)],[(96,-78),(103,-53)])
    a.partition(LIME,[(95,-4),(95,10),(84,10),(84,28)],[(95,2),(84,18)])
    a.passage((45,-9,80,-4))
    a.label(-109,-46,"Погрузка",["Погрузка"])
    a.label(-81,5,"Стеллажный склад",["Стеллажный","склад"])
    a.label(-50,-45,"Высокий склад",["Высокий","склад"])
    a.label(18,-6,"Санпропускник",["Санпропускник"])
    a.label(74,-65,"Газовые ёмкости",["Газовые","ёмкости"])
    a.label(94,-30,"Склад образцов",["Склад образцов"])
    a.label(54,0,"Карантин",["Карантин"])
    a.label(94,24,"Фильтрация",["Фильтрация"])


def freight(a):
    a.room(GRAY,[(-115,-57),(-91,-57),(-91,-68),(-38,-68),(-38,-58),(-19,-58),
                 (-19,-27),(13,-27),(13,-35),(49,-35),(49,-63),(100,-63),
                 (116,-47),(116,-11),(99,-11),(99,9),(89,9),(89,27),
                 (108,27),(108,39),(124,39),(124,79),(111,93),(76,93),
                 (76,83),(60,83),(60,66),(18,66),(18,52),(-20,52),(-20,64),
                 (-34,64),(-34,85),(-69,85),(-80,74),(-80,54),(-99,54),(-99,39),
                 (-115,39),(-115,18),(-121,18),(-121,-9),(-115,-9)])
    a.partition(GRAY,[(-111,-12),(-83,-12),(-58,-6),(-39,-3),(-20,-20),(-15,-35)],
                [(-92,-12),(-68,-8),(-39,-3),(-20,-22)])
    a.partition(GRAY,[(-112,26),(-92,24),(-71,39),(-49,34),(-36,21),(-20,21),(3,12),(23,19)],
                [(-102,25),(-80,33),(-52,35),(-29,21),(-10,17),(14,16)])
    a.partition(GRAY,[(30,-36),(35,-18),(49,-7),(68,-8),(79,-18),(92,-16),(113,-26)],
                [(33,-24),(50,-7),(73,-13),(101,-20)])
    a.partition(GRAY,[(8,40),(28,35),(43,38),(61,56),(81,55),(93,36),(108,34)],
                [(20,37),(37,37),(53,49),(73,55),(97,35)])
    a.partition(GRAY,[(72,89),(80,76),(97,71),(118,74)],[(83,75),(104,72)])
    a.partition(GRAY,[(-71,-68),(-71,-44),(-60,-44),(-60,-9)],[(-71,-57),(-60,-27)])
    a.partition(GRAY,[(63,-61),(63,-46),(81,-46),(81,-14)],[(63,-53),(81,-28)])
    a.partition(GRAY,[(-82,29),(-59,29),(-59,33),(-28,33)],
                [(-75,29),(-56,33),(-38,33)])
    a.passage((-42,14,16,19))
    a.passage((50,39,76,44))
    a.label(-89,-34,"Ремонтная",["Ремонтная"])
    a.label(-44,-36,"Загрузка",["Загрузка"])
    a.label(76,-37,"Транспортный узел",["Транспортный","узел"])
    a.label(102,61,"Гараж",["Гараж"])
    a.label(-6,32,"Грузовой переход",["Грузовой","переход"])
    a.label(-54,61,"Электрощитовая",["Электрощитовая"])


def inundated(a):
    a.room(BLUE,[(-124,-44),(-106,-44),(-106,-71),(-83,-71),(-83,-82),(-45,-82),
                 (-45,-60),(-30,-60),(-30,-41),(7,-41),(7,-57),(29,-57),
                 (29,-70),(86,-70),(86,-52),(108,-52),(108,-33),(119,-33),
                 (119,-4),(102,-4),(102,17),(119,17),(119,60),(94,60),
                 (94,69),(57,69),(57,74),(30,74),(30,61),(-19,61),(-19,84),
                 (-68,84),(-68,75),(-121,75),(-121,56),(-127,56),(-127,30),
                 (-113,30),(-113,4),(-124,4)])
    a.partition(BLUE,[(-111,-15),(-87,-29),(-66,-23),(-44,-25),(-30,-42),(-26,-55)],
                [(-99,-22),(-75,-25),(-51,-24),(-35,-36)])
    a.partition(BLUE,[(-120,33),(-96,34),(-84,47),(-56,47),(-41,38),(-26,38),(-11,51)],
                [(-111,34),(-90,42),(-78,47),(-50,44),(-34,38)])
    a.partition(BLUE,[(-15,-42),(-11,-17),(6,-13),(9,4),(30,14),(44,10),(57,21),(82,23),(104,13)],
                [(-12,-23),(1,-14),(9,2),(22,10),(44,10),(69,22),(93,18)])
    a.partition(BLUE,[(29,-38),(44,-29),(65,-31),(83,-36),(101,-31)],
                [(40,-31),(56,-30),(71,-33),(91,-34)])
    a.partition(BLUE,[(22,50),(31,38),(51,41),(62,55),(78,58),(95,57)],
                [(29,41),(44,40),(55,45),(86,58)])
    a.partition(BLUE,[(-84,-73),(-84,-41),(-73,-41),(-73,-25)],[(-84,-54),(-73,-34)])
    a.partition(BLUE,[(70,-68),(70,-40),(85,-40),(85,-34)],[(70,-57),(76,-40)])
    a.passage((-87,31,-48,36))
    a.passage((61,14,95,19))
    a.label(-66,-48,"Верхние резервуары",["Верхние","резервуары"])
    a.label(67,-48,"Насосная",["Насосная"])
    a.label(92,43,"Генераторная",["Генераторная"])
    a.label(-110,60,"Дренаж",["Дренаж"])
    a.label(-53,59,"Нижний резервуар",["Нижний","резервуар"])
    a.label(42,57,"Резервный контур",["Резервный","контур"])


def lower(a):
    a.room(BLACK,[(-119,-27),(-103,-27),(-103,-37),(-68,-37),(-68,-27),(-48,-27),
                  (-48,-16),(-18,-16),(-18,-6),(-9,-6),(-9,27),(5,27),(5,55),
                  (-15,55),(-15,75),(-41,75),(-41,90),(-55,90),(-55,102),
                  (-96,102),(-96,70),(-119,70),(-119,60),(-129,60),(-129,23),
                  (-114,23),(-114,11),(-120,11)])
    a.room(PURPLE,[(14,-51),(34,-51),(34,-77),(53,-77),(53,-86),(99,-86),
                   (99,-77),(114,-77),(124,-67),(124,-39),(108,-39),(108,-24),
                   (120,-24),(120,7),(103,25),(89,25),(89,46),(76,60),(47,60),
                   (47,48),(34,48),(34,41),(17,41),(17,31),(4,31),(-7,12),(-3,-25),(14,-25)])
    a.rectangle(GRAY,-17,-12,41,20)
    a.corridor(GRAY,6,(-23,-4),(28,-4))
    a.partition(BLACK,[(-119,7),(-99,11),(-80,7),(-63,-5),(-40,-4),(-19,7)],
                [(-106,10),(-88,9),(-60,-5),(-30,1)])
    a.partition(BLACK,[(-123,48),(-103,47),(-88,42),(-65,58),(-49,49),(-25,42),(-5,47)],
                [(-110,47),(-81,47),(-58,56),(-37,45),(-17,44)])
    a.partition(BLACK,[(-97,68),(-80,69),(-68,79),(-56,86)], [(-87,69),(-64,82)])
    a.partition(PURPLE,[(30,-49),(45,-43),(57,-25),(79,-20),(104,-27),(123,-38)],
                [(38,-46),(53,-31),(66,-23),(91,-23),(111,-31)])
    a.partition(PURPLE,[(48,-75),(58,-58),(75,-56),(91,-36),(96,-31)],
                [(55,-63),(67,-57),(85,-45)])
    a.partition(PURPLE,[(33,-21),(42,-3),(61,5),(79,-2),(97,2),(114,3)],
                [(39,-9),(52,1),(69,2),(86,-1),(108,3)])
    a.partition(PURPLE,[(36,23),(54,29),(65,43),(87,43)],[(45,26),(59,36),(74,43)])
    a.partition(BLACK,[(-103,-33),(-103,-12),(-91,-12),(-91,10)],[(-103,-22),(-91,-1)])
    a.partition(BLACK,[(-91,68),(-91,79),(-75,79),(-75,101)],[(-91,72),(-75,91)])
    a.partition(PURPLE,[(102,-77),(102,-55),(113,-55),(113,-40)],[(102,-66),(113,-49)])
    a.passage((47,-24,77,-19))
    a.passage((-74,47,-50,52))
    a.label(-102,-9,"Тёмные лаборатории",["Тёмные","лаборатории"])
    a.label(-83,83,"Обесточенный изолятор",["Обесточенный","изолятор"])
    a.label(-51,63,"Наблюдение",["Наблюдение"])
    a.label(18,-7,"Гермошлюз",["Гермошлюз"])
    a.label(64,-36,"Глубокие лаборатории",["Глубокие","лаборатории"])
    a.label(89,-65,"Камера образца",["Камера образца"])
    a.label(66,49,"Резервная изоляция",["Резервная","изоляция"])


def fixture(m, base, x, z, width, length, height, block):
    m.fill(x, base + 1, z, x + width - 1, base + height, z + length - 1, block)


def tank(m, base, x, z, width, length, glass, contents):
    fixture(m, base, x, z, width, length, 4, glass)
    m.fill(x + 1, base + 1, z + 1, x + width - 2, base + 1, z + length - 2, "gray_concrete")
    m.fill(x + 1, base + 2, z + 1, x + width - 2, base + 3, z + length - 2, contents)
    m.fill(x, base + 5, z, x + width - 1, base + 5, z + length - 1, "gray_concrete")
    m.fill(x + 2, base + 5, z + 2, x + width - 3, base + 5, z + length - 3, "sea_lantern")


def furnishings(m):
    for x in (-102, -96, -86, -80):
        for z in (-60, -39):
            fixture(m, UPPER, x, z, 2, 4, 1, "cyan_concrete")
            m.fill(x, UPPER + 2, z, x + 1, UPPER + 2, z + 2, "light_blue_stained_glass")
    for x, z in [(-66, -65), (-58, -61), (-52, -47), (-35, -45),
                 (-54, 35), (-43, 35), (-56, 49), (-42, 52)]:
        fixture(m, UPPER, x, z, 6, 2, 1, "light_gray_concrete")
        fixture(m, UPPER, x, z, 2, 1, 2, "brown_concrete")
    for x in (-102, -91, -80):
        for z in (-18, -5):
            fixture(m, UPPER, x, z, 6, 2, 1, "smooth_quartz")
            fixture(m, UPPER, x + 1, z + 3, 5, 1, 1, "brown_concrete")
    for x, z in [(52,-66),(68,-68),(92,-39),(104,-33),(43,-20),(52,-11),(87,26),(98,32),(80,48)]:
        fixture(m, UPPER, x, z, 7, 2, 1, "light_gray_concrete")
        m.fill(x + 2, UPPER + 2, z, x + 4, UPPER + 2, z, "light_blue_stained_glass")

    for x, z in [(-112,-59),(-103,-67),(-86,-64),(-78,-46),(-101,-35),(-69,-50),
                 (-41,-49),(-35,-37),(-90,-2),(-91,10),(-78,12),(-53,16),(-41,31)]:
        fixture(m, STORAGE, x, z, 9, 5, 3, "brown_concrete")
        m.fill(x + 2, STORAGE + 4, z, x + 6, STORAGE + 4, z + 3, "brown_concrete")
    for x, z in [(57,-73),(68,-59),(83,-66),(99,-72),(65,-35),(87,-37),
                 (104,-30),(103,-19),(44,-18),(47,7),(99,12)]:
        tank(m, STORAGE, x, z, 7, 7, "green_stained_glass", "air")

    for x, z in [(-98,-43),(-90,-29),(-50,-45),(-69,-33),(68,-51),(88,-49),
                 (98,-33),(90,49),(106,56),(92,77),(-62,58),(-52,72)]:
        fixture(m, FREIGHT, x, z, 10, 4, 2, "light_gray_concrete")
        fixture(m, FREIGHT, x, z, 2, 4, 3, "light_blue_stained_glass")
        m.fill(x + 2, FREIGHT + 3, z, x + 9, FREIGHT + 3, z + 2, "orange_concrete")
    for x, z in [(-16,-11),(-13,10),(13,18),(41,26),(51,33),(81,39),(94,43)]:
        m.fill(x, FREIGHT, z, x + 4, FREIGHT, z, "yellow_concrete")

    for x,z,w,l in [(-100,-52,17,14),(-79,-67,19,17),(-53,-49,14,13),
                    (-17,-6,16,24),(4,18,14,17),(-49,54,19,18),(-104,50,12,16)]:
        m.fill(x-1, FLOODED - 3, z-1, x+w, FLOODED, z+l, "blue_concrete")
        m.fill(x, FLOODED - 2, z, x+w-1, FLOODED, z+l-1, "water")
        for a,b,c,d in ((x-1,z-1,x+w,z-1),(x-1,z+l,x+w,z+l),(x-1,z,x-1,z+l-1),(x+w,z,x+w,z+l-1)):
            m.fill(a, FLOODED + 1, b, c, FLOODED + 1, d, "blue_stained_glass")
    m.fill(-16, FLOODED, 3, -2, FLOODED, 6, "light_gray_concrete")
    m.fill(5, FLOODED, 22, 16, FLOODED, 25, "light_gray_concrete")
    for x,z in [(55,-53),(74,-51),(88,-40),(89,31),(99,43),(83,50),(20,44),(40,47)]:
        fixture(m, FLOODED, x, z, 7, 4, 2, "gray_concrete")
        m.fill(x + 1, FLOODED + 3, z + 1, x + 5, FLOODED + 3, z + 1, "copper_block")
        m.fill(x + 2, FLOODED + 4, z + 1, x + 4, FLOODED + 4, z + 1, "sea_lantern")

    for x,z in [(-101,-21),(-91,-11),(-112,22),(-105,52),(-83,51),(-77,81),(-92,85),(-41,55)]:
        fixture(m, LOWER, x, z, 6, 4, 1, "gray_concrete")
        m.fill(x + 1, 2, z, x + 4, 3, z, "tinted_glass")
        m.fill(x + 1, 2, z + 2, x + 1, 2, z + 2, "soul_torch")
    for x,z in [(67,-74),(92,-71),(101,-59),(70,-42),(94,-19),(106,-10),(58,38),(77,45)]:
        tank(m, LOWER, x, z, 10, 8, "purple_stained_glass", "air")


def clear(m, x, base, z):
    return m.get(x, base, z) not in (save.AIR, "water") and all(
        (block := m.get(x, base + i, z)) == save.AIR or block.startswith("birch_sign")
        or block == "soul_torch" for i in (1, 2, 3))


def paths(m, base, start, target=None):
    frontier = deque([start])
    visited = {start: None}
    while frontier:
        x, z = frontier.popleft()
        if (x, z) == target:
            break
        for nx, nz in ((x - 1, z), (x + 1, z), (x, z - 1), (x, z + 1)):
            if (nx, nz) not in visited and clear(m, nx, base, nz):
                visited[nx, nz] = (x, z)
                frontier.append((nx, nz))
    return visited


def lane(m, base, color, points):
    offsets = sorted(((dx, dz) for dx in range(-8, 9) for dz in range(-8, 9)),
                     key=lambda p: p[0]**2 + p[1]**2)
    anchors = [next((x+dx, z+dz) for dx, dz in offsets if clear(m, x+dx, base, z+dz))
               for x, z in points]
    for start, target in zip(anchors, anchors[1:]):
        parents = paths(m, base, start, target)
        assert target in parents, (base, start, target)
        tile = target
        distance = 0
        while tile is not None:
            x, z = tile
            if distance % 6 < 4 and m.get(x, base, z) != "yellow_concrete":
                m.fill(x, base, z, x, base, z, color)
            tile = parents[tile]
            distance += 1


def wayfinding(m):
    for base, x1, z1, x2, z2, color in CHECKPOINTS:
        middle = (z1 + z2) // 2
        m.fill(x1, base, z1, x2, base, z2, color)
        m.fill(x1, base+1, z1, x2, base+3, z2, save.AIR)
        m.fill(x1, base+4, z1, x2, base+4, z2, color)
        for z in (z1, z2):
            m.fill(x1, base+1, z, x2, base+3, z, color)
        for x in (x1, x2):
            m.fill(x, base+1, z1+1, x, base+3, middle-2, color)
            m.fill(x, base+1, middle+2, x, base+3, z2-1, color)
            m.fill(x, base, middle-1, x, base, middle+1, "yellow_concrete")
        for x in (x1+2, x2-2):
            m.fill(x, base+4, middle, x, base+4, middle, "sea_lantern")
        m.fill(x1+2, base+1, z1+1, x1+4, base+1, z1+1, "iron_block")
    lane(m, UPPER, "light_gray_concrete", [(-63,17),(-53,17),(-53,4),(-24,4),(-24,0),(-14,0)])
    lane(m, STORAGE, "yellow_concrete", [(-112,-32),(-100,-32),(-100,-8),(-67,-8),(-67,15)])
    lane(m, FREIGHT, "yellow_concrete", [(66,12),(75,12),(75,33),(92,33),(92,62),(101,62)])
    lane(m, FLOODED, "cyan_concrete", [(-99,46),(-79,46),(-79,29),(-34,29),(-34,13),
                                       (24,13),(24,-16),(62,-16),(62,-47)])
    lane(m, LOWER, "light_gray_concrete", [(25,-4),(39,-4),(39,-20),(52,-20),(52,-30),(70,-30)])
    signs = [
        (UPPER,-73,13,["Криозал", "Столовая"],8),
        (UPPER,-16,3,["Пост доступа", "Лаборатории"],4),
        (UPPER,17,-3,["Приём проб", "Анализ"],12),
        (UPPER,34,25,["Медблок", "Персонал"],0),
        (STORAGE,-91,-20,["Погрузка", "Стеллажи"],0),
        (STORAGE,8,-3,["Санпропускник", "Образцы"],4),
        (STORAGE,27,-7,["Карантин", "Фильтрация"],12),
        (FREIGHT,74,13,["Гараж", "Ремонт"],0),
        (FREIGHT,-27,35,["Электрощитовая"],4),
        (FLOODED,64,-39,["Насосная", "К резервуарам"],0),
        (FLOODED,-95,46,["Дренаж"],12),
        (FLOODED,78,24,["Сухой проход", "Генераторная"],8),
        (LOWER,7,-4,["Пост охраны", "Гермошлюз"],4),
        (LOWER,27,-7,["Наблюдение", "Камеры образцов"],12),
        (LOWER,59,-19,["Опасные образцы"],8),
    ]
    for base, x, z, lines, rotation in signs:
        if m.get(x, base, z) not in (save.AIR, "water") and m.get(x, base+1, z) == save.AIR:
            m.sign(x, z, lines, rotation, base=base)


def stairwells(m, towers=TOWERS, south_doors=True):
    cap = UPPER + 5
    for letter, (cx, cz) in zip(("А", "Б"), towers):
        m.fill(cx - 6, 0, cz - 8, cx + 6, cap, cz + 7, save.AIR)
        for x in (cx - 6, cx + 6):
            m.fill(x, 0, cz - 8, x, cap, cz + 7, "gray_concrete")
        for z in (cz - 8, cz + 7):
            m.fill(cx - 5, 0, z, cx + 5, cap, z, "gray_concrete")
        m.fill(cx - 5, cap, cz - 7, cx + 5, cap, cz + 6, "gray_concrete")
        for deck, (_, floor) in enumerate(LEVELS, 1):
            m.fill(cx - 5, floor, cz - 9, cx + 5, floor, cz - 5, "gray_concrete")
            m.fill(cx - 2, floor + 1, cz - 9, cx + 2, floor + 3, cz - 7, save.AIR)
            m.fill(cx + 1, floor, cz - 4, cx + 5, floor, cz + 6, "light_gray_concrete")
            m.fill(cx - 5, floor, cz + 5, cx + 5, floor, cz + 6, "gray_concrete")
            m.fill(cx, floor, cz - 4, cx, min(floor + RISE - 1, cap - 1), cz + 4, "gray_concrete")
            m.fill(cx + 1, floor + 1, cz + 1, cx + 1, floor + 1, cz + 1, "sea_lantern")
            use = "Для персонала" if letter == "А" else "Грузовой узел"
            m.sign(cx - 3, cz - 6, [f"B{deck} · {letter}", use], 8, base=floor)
            if south_doors and m.get(cx + 3, floor, cz + 8) != save.AIR:
                m.fill(cx + 1, floor + 1, cz + 7, cx + 4, floor + 3, cz + 8, save.AIR)
            if deck > 1:
                for step in range(RISE):
                    m.fill(cx - 5, floor + 1 + step, cz - 4 + step,
                           cx - 1, floor + 1 + step, cz - 4 + step,
                           "polished_andesite_stairs[facing=south]")
        m.fill(cx - 5, UPPER + 1, cz - 4, cx - 1, cap - 1, cz - 4, "gray_concrete")


def lobby(m):
    original = save.Map()
    original.shell((175, -30, 200, -8), 4, "gray")
    original.fill(182, 0, -22, 193, 0, -16, "cyan_concrete")
    for x in (180, 187, 195):
        for z in (-25, -13):
            original.fixture(x, z, 4)
    for blocks in original.chunks.values():
        for (x, y, z), block in blocks.items():
            height = y - save.FLOOR
            m.fill(x, height, z, x, height, z, block)
    m.sign(187, -24, ["LOCKDOWN", "Комплекс B-01", "5 этажей"])


def create():
    m = save.Map()
    decks = []
    for i, (name, base) in enumerate(LEVELS):
        deck = Deck(i + 1, name, base)
        (upper, quarantine, freight, inundated, lower)[i](deck)
        for cx, cz in TOWERS:
            deck.corridor(GRAY, 6, (cx, cz - 12), (cx, cz - 7))
        deck.place(m)
        decks.append(deck)
    furnishings(m)
    wayfinding(m)
    stairwells(m)
    for (x, base, z), label in zip(EXITS, ("Погрузка", "Гараж", "Дренаж")):
        m.fill(x-1, base, z-1, x+1, base, z+1, "emerald_block")
        m.sign(x - 2, z, ["ЭВАКУАЦИЯ", label], base=base)
    for (x, base, z, _), label in zip(SPAWNS, ("Выжившие", "Охотник")):
        m.sign(x + 3, z, ["Старт", label], base=base)
    lobby(m)
    return m, decks


def verify(m, decks):
    totals = []
    for deck in decks:
        base = deck.y
        x, z = TOWERS[0]
        start = (x, z - 8)
        assert clear(m, x, base, z - 8), (deck.number, "west entrance")
        seen = paths(m, base, start)
        anchors = [(x, z - 8, "лестница") for x, z in TOWERS]
        anchors += [(x, z, label) for x, z, label, _ in deck.labels]
        anchors += [(p[0], p[2], "spawn") for p in SPAWNS if p[1] == base]
        anchors += [(p[0], p[2], "exit") for p in EXITS if p[1] == base]
        for level, x1, z1, x2, z2, _ in CHECKPOINTS:
            if level == base:
                middle = (z1 + z2) // 2
                assert all(clear(m, x, base, middle) and (x, middle) in seen for x in range(x1, x2+1)), deck.number
        failed = [(x, z, label) for x, z, label in anchors if
                  not any((x + dx, z + dz) in seen for dz in range(-2, 3) for dx in range(-2, 3))]
        assert not failed, (deck.number, len(seen), failed)
        assert all((p[0], p[2]) in seen for p in [*SPAWNS, *EXITS] if p[1] == base), deck.number
        totals.append(len(seen))
        for cx, cz in TOWERS:
            if base == UPPER:
                continue
            for step in range(RISE):
                x, y, z = cx - 3, base + 1 + step, cz - 4 + step
                assert m.get(x, y, z).startswith("polished_andesite_stairs")
                assert all(m.get(x, y + dy, z) == save.AIR for dy in (1, 2, 3))
    print("Connected tiles by deck:", ", ".join(str(value) for value in totals))


def atmosphere(world):
    root = world / "datapacks" / "b01-atmosphere"
    tags = root / "data/minecraft/tags/functions"
    functions = root / "data/b01/functions"
    tags.mkdir(parents=True)
    functions.mkdir(parents=True)
    (root / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 15,
        "description": "B-01 quarantine atmosphere"}}), encoding="utf-8")
    (tags / "load.json").write_text('{"values":["b01:gas"]}', encoding="utf-8")
    commands = ["schedule function b01:gas 8t replace"]
    for x, z in GAS:
        for dx, dz in ((0, 0), (6, -6)):
            commands.append(f"execute positioned {x + dx} {save.FLOOR + STORAGE + 1.5} {z + dz} "
                            "if entity @a[distance=..18] run particle "
                            "minecraft:dust 0.57 0.76 0.21 1.8 ~ ~ ~ 4 1 4 0 42 normal @a[distance=..18]")
    (functions / "gas.mcfunction").write_text("\n".join(commands) + "\n", encoding="utf-8")


def preview(m, decks, outfile):
    scale = 2
    panel_w, panel_h = WIDTH * scale + 35, DEPTH * scale + 65
    fonts = Path("C:/Windows/Fonts")
    title = ImageFont.truetype(str(fonts / "segoeuib.ttf"), 32)
    heading = ImageFont.truetype(str(fonts / "segoeuib.ttf"), 23)
    label = ImageFont.truetype(str(fonts / "segoeuib.ttf"), 14)
    body = ImageFont.truetype(str(fonts / "segoeui.ttf"), 18)
    image = Image.new("RGB", (panel_w * 2 + 88, panel_h * 3 + 105), "#0e1520")
    draw = ImageDraw.Draw(image)
    draw.text((43, 26), "LOCKDOWN  /  КОМПЛЕКС B-01", font=title, fill="#ecf1f5")
    draw.text((44, 71), "5 этажей · 8 секторов · высота помещений от 3 до 5 блоков",
              font=body, fill="#b5c2cf")
    for i, (name, height) in enumerate((("Коридор", 3), ("Комната", 4), ("Ангар", 5))):
        x, floor = 700 + 168 * i, 69
        top = floor - 8 * height
        draw.rectangle((x, top, x + 49, floor), fill="#1e2b38", outline="#9db0c0", width=2)
        for y in range(top + 8, floor, 8):
            draw.line((x + 3, y, x + 46, y), fill="#415566", width=1)
        draw.text((x + 59, top + 1), str(height), font=heading, fill="#eef2f6")
        draw.text((x, 76), name, font=label, fill="#b5c2cf")

    def badge(x, z, offset, text, color):
        cx, cz = offset[0] + (x - MIN_X) * scale, offset[1] + (z - MIN_Z) * scale
        draw.ellipse((cx-9, cz-9, cx+9, cz+9), fill=color, outline="#111824", width=2)
        draw.text((cx, cz-1), text, font=label, fill="#111824", anchor="mm")

    def tint(color, factor, bias=0):
        return tuple(min(255, round(v * factor + bias)) for v in bytes.fromhex(color[1:]))

    for i, deck in enumerate(decks):
        offset = (43 + i % 2 * panel_w, 146 + i // 2 * panel_h)
        draw.text((offset[0], offset[1] - 33), deck.name, font=heading, fill="#ecf1f5")
        for z in range(MIN_Z, MIN_Z + DEPTH):
            for x in range(MIN_X, MIN_X + WIDTH):
                sector = deck.at(x, z)
                in_tower = any(abs(x-cx) <= 6 and cz-8 <= z <= cz+7 for cx, cz in TOWERS)
                if not sector and not in_tower:
                    continue
                floor = m.get(x, deck.y, z)
                wall = m.get(x, deck.y + 2, z)
                _, stroke = PALETTE[GRAY if in_tower else sector]
                outline = any(not deck.at(a, b) for a, b in ((x+1, z), (x-1, z), (x, z+1), (x, z-1)))
                fill = tint(stroke, 0.27, 11)
                if floor == "water" or wall == "water":
                    fill = "#2488c0"
                elif floor == "yellow_concrete":
                    fill = "#dfa96a"
                elif outline and wall != save.AIR:
                    fill = tint(stroke, 0.9)
                elif wall != save.AIR and not wall.startswith("birch_sign"):
                    fill = tint(stroke, 0.49)
                if in_tower and wall == "gray_concrete":
                    fill = "#8298ae"
                px, pz = offset[0] + (x-MIN_X)*scale, offset[1] + (z-MIN_Z)*scale
                draw.rectangle((px, pz, px+scale-1, pz+scale-1), fill=fill)
        for x, z, name, _ in deck.labels:
            cx, cz = offset[0] + (x-MIN_X)*scale, offset[1] + (z-MIN_Z)*scale
            if any(y == deck.y and abs(x-px) < 22 and abs(z-pz) < 7
                   for px, y, pz, *_ in [*SPAWNS, *EXITS]):
                cz -= 16
            box = draw.textbbox((cx, cz), name, font=label, anchor="mm")
            draw.rounded_rectangle((box[0]-4, box[1]-3, box[2]+4, box[3]+3), 3, fill="#151d2a")
            draw.text((cx, cz), name, font=label, anchor="mm", fill="#edf2f6")
        for letter, (x, z) in zip(("А", "Б"), TOWERS):
            badge(x+2, z, offset, letter, "#a9d8fa")
        for p, letter, color in [(SPAWNS[0], "В", "#f7e9ab"), (SPAWNS[1], "О", "#ffb8e3")]:
            if p[1] == deck.y:
                badge(p[0], p[2], offset, letter, color)
        for n, (x, y, z) in enumerate(EXITS, 1):
            if y == deck.y:
                badge(x, z, offset, str(n), "#54e2a8")
        draw.text((offset[0], offset[1] + DEPTH * scale + 2), FLOWS[i], font=label, fill="#b5c2cf")

    x, y = 44 + panel_w, 146 + panel_h * 2
    draw.text((x, y-27), "СЕКТОРЫ И ТОЧКИ РАУНДА", font=heading, fill="#ecf1f5")
    for i, (sector, name) in enumerate([
        (RED, "Жилой модуль"), (WHITE, "Лаборатории"),
        (ORANGE, "Склады"), (LIME, "Склад образцов"), (GRAY, "Служебные коридоры"),
        (BLUE, "Затопленные коридоры"), (BLACK, "Тёмные лаборатории"), (PURPLE, "Глубокие лаборатории"),
    ]):
        cy = y + 32 + 33 * i
        draw.rectangle((x, cy, x+20, cy+15), fill=PALETTE[sector][1])
        draw.text((x+33, cy-5), name, font=body, fill="#dbe4ed")
    for i, text in enumerate(("А — лестница персонала · Б — грузовая лестница", "В — спавн выживших · О — спавн охотника",
                              "1 — погрузка · 2 — гараж · 3 — дренаж")):
        draw.text((x, y+328+i*33), text, font=body, fill="#dbe4ed")
    draw.text((x, y+451), "↑ Север", font=heading, fill="#ecf1f5")
    draw.line((x+120, y+468, x+220, y+468), fill="#a9d8fa", width=3)
    draw.text((x+234, y+456), "50 блоков", font=body, fill="#dbe4ed")
    image.save(outfile)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("template", type=Path, help="level.dat from a flat Forge 1.20.1 world")
    parser.add_argument("world", type=Path)
    parser.add_argument("preview", type=Path)
    args = parser.parse_args()
    m, decks = create()
    verify(m, decks)
    args.world.mkdir(parents=True)
    save.write_settings(args.world, args.template, SPAWNS, EXITS,
                        "Lockdown · Комплекс B-01 · Рабочий план", (187, 65, -18))
    atmosphere(args.world)
    save.write_regions(m, args.world)
    preview(m, decks, args.preview)


if __name__ == "__main__":
    main()
