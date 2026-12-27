"""Build B-01 from rooms and explicit shared-wall connections."""

import argparse
from collections import deque
from dataclasses import dataclass, replace
import json
from pathlib import Path
from textwrap import wrap

from PIL import Image, ImageDraw, ImageFont

import build_b01 as save
import build_b01_wings as kit


SCALE = 2
TOWERS = [(x*SCALE, 43*SCALE+8) for x in (13,102)]
LEVELS = kit.LEVELS
SPAWNS = [(x*SCALE,y,z*SCALE,yaw) for x,y,z,yaw in ((12,36,22,-90),(104,0,17,90))]
EXITS = [(x*SCALE,y,z*SCALE) for x,y,z in ((9,27,24),(83,18,75),(11,9,67))]
FROM_ROOM = ("Криозал", "Камера X")
EXIT_ROOM = ("Грузовой док", "Отгрузка", "Сливной шлюз")
FLOWS = [
    "Криозал → медпункт → раздевалка → жилое крыло · пробы идут через приёмку в анализ",
    "Док → приёмка → стеллажи · карантин и газ отделены от грузовых помещений",
    "Подъёмник → сортировка → гараж → отгрузка · боковой проход из ремонтной",
    "Резервуары → фильтры → насосная → коллектор · к генераторам ведёт сухая галерея",
    "Пост охраны → двойной шлюз → наблюдение → камера X · подготовка у резервного изолятора",
]


@dataclass(frozen=True)
class Room:
    name: str
    bounds: tuple
    color: int
    use: str = ""
    head: int = 4

    @property
    def center(self):
        x1, z1, x2, z2 = self.bounds
        return (x1 + x2) // 2, (z1 + z2) // 2


@dataclass(frozen=True)
class Passage:
    name: str
    first: Room
    second: Room
    axis: str
    seam: int
    start: int
    end: int
    low: int
    high: int

    def tile(self, along, cross):
        return (along,cross) if self.axis == "x" else (cross,along)

    def bounds(self):
        return (*self.tile(self.start,self.low-1),*self.tile(self.end,self.high+1))

    def place(self, world, base):
        def fill(start, end, left, right, bottom, top, block):
            x1,z1 = self.tile(start,left)
            x2,z2 = self.tile(end,right)
            world.fill(x1,base+bottom,z1,x2,base+top,z2,block)

        fill(self.start,self.end,self.low-1,self.high+1,0,0,"light_gray_concrete")
        fill(self.start,self.end,self.low,self.high,1,3,"air")
        fill(self.start,self.end,self.low-1,self.high+1,4,4,"gray_concrete")
        for side in (self.low-1,self.high+1):
            fill(self.start,self.end,side,side,1,3,"gray_concrete")
        for along in (self.start,self.end):
            fill(along,along,self.low,self.high,0,0,"yellow_concrete")
        for along in range(self.start+2,self.end,5):
            center = (self.low+self.high)//2
            fill(along,along,center,center,4,4,"sea_lantern")
        # Clear the threshold approaches where the passage meets furnishings.
        for along in (self.start-1,self.end+1):
            fill(along,along,self.low,self.high,0,0,"light_gray_concrete")
            fill(along,along,self.low,self.high,1,3,"air")
        dimension = 0 if self.axis == "x" else 1
        negative,positive = sorted((self.first,self.second),key=lambda room: room.center[dimension])
        first_rotation,last_rotation = (4,12) if self.axis == "x" else (8,0)
        for along,cross,target,rotation in [(self.start+1,self.low,positive,first_rotation),
                                             (self.end-1,self.high,negative,last_rotation)]:
            x,z = self.tile(along,cross)
            world.sign(x,z,wrap(target.name,13),rotation,base=base)


class Deck:
    def __init__(self, base, title):
        self.base = base
        self.title = title
        self.rooms = {}
        self.doors = []
        self.passages = []
        self.add("Лестница А", (6,33,20,43), 1, "stairs", 3)
        self.add("Лестница Б", (95,33,109,43), 1, "stairs", 3)

    def add(self, name, bounds, color, use="", head=4):
        self.add_room(name,tuple(value*SCALE for value in bounds),color,use,head)

    def add_room(self, name, bounds, color, use="", head=4):
        room = Room(name, bounds, color, use, head)
        x1, z1, x2, z2 = bounds
        assert x2-x1 >= 5 and z2-z1 >= 5, name
        for existing in self.rooms.values():
            a, b, c, d = existing.bounds
            assert min(x2,c) <= max(x1,a) or min(z2,d) <= max(z1,b), (name, existing.name)
        if use != "stairs":
            for cx,cz in TOWERS:
                assert min(x2,cx+6) <= max(x1,cx-6) or min(z2,cz+8) <= max(z1,cz-8), name
        self.rooms[name] = room

    def connect(self, left, right, center=None, width=3, window=False):
        center = None if center is None else center*SCALE
        self.connect_rooms(left,right,center,width + 2 if width >= 5 and not window else width,window)

    def connect_rooms(self, left, right, center=None, width=3, window=False):
        first, second = self.rooms[left], self.rooms[right]
        a, b, c, d = first.bounds
        e, f, g, h = second.bounds
        if c == e or a == g:
            axis = "x"
            fixed = c if c == e else a
            low, high = max(b,f)+1, min(d,h)-1
        elif d == f or b == h:
            axis = "z"
            fixed = d if d == f else b
            low, high = max(a,e)+1, min(c,g)-1
        else:
            raise ValueError(f"{left} and {right} have no shared wall")
        center = (low+high)//2 if center is None else center
        start = center - width//2
        assert low <= start and start+width-1 <= high, (left,right,low,high,center,width)
        self.doors.append((first, second, axis, fixed, start, start+width-1, window))

    def divide(self, name, new_name, axis, cut, use, side, door=None, width=3):
        old = self.rooms.pop(name)
        x1,z1,x2,z2 = old.bounds
        if axis == "x":
            first, second = (x1,z1,cut,z2), (cut,z1,x2,z2)
        else:
            first, second = (x1,z1,x2,cut), (x1,cut,x2,z2)
        remaining, addition = (second,first) if side == "low" else (first,second)
        self.add_room(name,remaining,old.color,old.use,old.head)
        self.add_room(new_name,addition,old.color,use,min(old.head,3 if use == "hall" else 4))

        def find_room(room, edge, fixed, low, high):
            if room != old:
                return room
            for candidate in (self.rooms[name],self.rooms[new_name]):
                a,b,c,d = candidate.bounds
                if edge == "x" and fixed in (a,c) and b < low <= high < d:
                    return candidate
                if edge == "z" and fixed in (b,d) and a < low <= high < c:
                    return candidate
            raise ValueError(f"{name}: partition intersects aperture {edge}={fixed}, {low}–{high}")

        self.doors = [(find_room(first,edge,fixed,lo,hi), find_room(second,edge,fixed,lo,hi),edge,fixed,lo,hi,window)
                      for first,second,edge,fixed,lo,hi,window in self.doors]
        self.connect_rooms(name,new_name,door,width)

    def extend_door(self, left, right, name, depth=5, center=None):
        pair = {left,right}
        door = next(item for item in self.doors if not item[-1]
                    and {item[0].name,item[1].name} == pair)
        first,second,axis,seam,lo,hi,_ = door
        center = (lo+hi)//2 if center is None else center
        radius = 2 if hi-lo >= 4 else 1
        passage = Passage(name,first,second,axis,seam,seam-depth,seam+depth,center-radius,center+radius)
        for along in range(passage.start-1,passage.end+2):
            for cross in range(passage.low-1,passage.high+2):
                x,z = passage.tile(along,cross)
                assert any(a <= x <= c and b <= z <= d for a,b,c,d in (first.bounds,second.bounds)), (name,x,z)
        x1,z1,x2,z2 = passage.bounds()
        for existing in self.passages:
            a,b,c,d = existing.bounds()
            assert min(x2,c) < max(x1,a) or min(z2,d) < max(z1,b), (name,existing.name)
        self.doors.remove(door)
        self.passages.append(passage)

    def place(self, world):
        y = self.base
        for room in self.rooms.values():
            x1,z1,x2,z2 = room.bounds
            color = kit.PALETTE[room.color][0] + "_concrete"
            world.fill(x1,y,z1,x2,y,z2,color)
            world.fill(x1,y+room.head+1,z1,x2,y+room.head+1,z2,color)
            for a,b,c,d in ((x1,z1,x2,z1),(x1,z2,x2,z2),(x1,z1,x1,z2),(x2,z1,x2,z2)):
                world.fill(a,y+1,b,c,y+room.head,d,color)
            if room.color != kit.BLACK:
                for x in range(x1+3,x2,7):
                    for z in range(z1+2,z2,7):
                        world.fill(x,y+room.head+1,z,min(x+1,x2-1),y+room.head+1,z,"sea_lantern")
        for first, second, axis, fixed, start, end, window in self.doors:
            x1,z1,x2,z2 = (fixed,start,fixed,end) if axis == "x" else (start,fixed,end,fixed)
            if window:
                world.fill(x1,y+2,z1,x2,y+3,z2,"light_blue_stained_glass")
                continue
            world.fill(x1,y+1,z1,x2,y+3,z2,"air")
            world.fill(x1,y+4,z1,x2,y+4,z2,"light_gray_concrete")
            world.fill(x1,y,z1,x2,y,z2,"light_gray_concrete")
            # Place room labels on the inside corners, away from the aperture.
            for room in (first,second):
                if room.use in ("hall","stairs","lock"):
                    continue
                cx,cz = room.center
                sx = fixed + (1 if cx > fixed else -1) if axis == "x" else end
                sz = end if axis == "x" else fixed + (1 if cz > fixed else -1)
                rotate = (4 if cx > fixed else 12) if axis == "x" else (8 if cz > fixed else 0)
                if world.get(sx,y+1,sz) == "air":
                    world.sign(sx,sz,wrap(room.name,13),rotate,base=y)
        for room in self.rooms.values():
            furnish(world,y,room)
        for passage in self.passages:
            passage.place(world,y)


def build_decks():
    g,r,w,o,l,b,d,p = (kit.GRAY,kit.RED,kit.WHITE,kit.ORANGE,kit.LIME,kit.BLUE,kit.BLACK,kit.PURPLE)
    decks = [Deck(base,title) for title,base in LEVELS]
    a = decks[0]
    for row in [
        ("Западный коридор",(20,33,55,39),r,"hall",3),("Пост доступа",(55,29,64,43),g,"lock",3),
        ("Научный коридор",(64,33,95,39),w,"hall",3),("Криозал",(0,12,27,33),r,"cryo"),
        ("Медпункт",(27,20,41,33),r,"medical"),("Раздевалка",(41,21,55,33),r,"lockers"),
        ("Жилые отсеки",(20,39,39,62),r,"beds"),("Столовая",(39,39,55,61),r,"dine"),
        ("Кухня",(39,61,55,75),r,"prep"),("Продуктовый склад",(55,61,66,74),r,"stock"),
        ("Офисы",(20,62,39,77),r,"office"),("Приём проб",(64,17,79,33),w,"prep"),
        ("Анализ",(79,13,99,33),w,"lab"),("Стерилизация",(99,19,116,33),w,"medical"),
        ("Диспетчерская",(109,33,122,43),w,"office"),("Наблюдение",(75,39,95,61),w,"office"),
        ("Реагенты",(58,43,75,60),w,"stock"),
    ]: a.add(*row)
    for pair in [
        ("Лестница А","Западный коридор"),("Лестница А","Криозал",13),
        ("Криозал","Медпункт"),("Медпункт","Раздевалка"),("Раздевалка","Западный коридор"),
        ("Западный коридор","Жилые отсеки"),("Западный коридор","Столовая"),
        ("Столовая","Кухня"),("Кухня","Продуктовый склад"),("Жилые отсеки","Офисы"),
        ("Западный коридор","Пост доступа"),("Пост доступа","Научный коридор"),
        ("Научный коридор","Приём проб",70),("Приём проб","Анализ"),
        ("Анализ","Стерилизация"),("Стерилизация","Диспетчерская",113),
        ("Диспетчерская","Лестница Б"),("Научный коридор","Лестница Б"),
        ("Научный коридор","Наблюдение",80),("Наблюдение","Реагенты"),
    ]: a.connect(*pair)

    a = decks[1]
    for row in [
        ("Западный коридор",(20,33,54,39),o,"hall",3),("Санпропускник",(54,32,63,40),l,"lock",3),
        ("Чистый коридор",(63,33,88,39),l,"hall",3),("Грузовой шлюз",(88,33,95,39),g,"lock",3),
        ("Грузовой док",(0,14,20,33),o,"dock",7),("Приёмка",(20,10,46,33),o,"cargo",7),
        ("Высокий склад",(46,8,68,32),o,"stock",7),("Сортировка",(20,39,39,61),o,"cargo"),
        ("Упаковка",(39,39,54,62),o,"stock"),("Подготовка",(68,18,81,33),l,"prep"),
        ("Газовые ёмкости",(81,11,101,33),l,"gas"),("Фильтры",(101,14,118,33),l,"engine"),
        ("Склад образцов",(68,39,88,60),l,"cells"),("Изолятор",(68,60,95,76),l,"cells"),
    ]: a.add(*row)
    for pair in [
        ("Лестница А","Западный коридор"),("Лестница А","Грузовой док",13),
        ("Грузовой док","Приёмка",23,5),("Приёмка","Высокий склад",20,5),
        ("Приёмка","Западный коридор",31,5),("Западный коридор","Сортировка",27,5),
        ("Сортировка","Упаковка",52),("Западный коридор","Санпропускник"),
        ("Санпропускник","Чистый коридор"),("Чистый коридор","Подготовка",73),
        ("Подготовка","Газовые ёмкости"),("Газовые ёмкости","Фильтры",23,5,True),
        ("Фильтры","Лестница Б",105),("Чистый коридор","Грузовой шлюз"),
        ("Грузовой шлюз","Лестница Б"),("Чистый коридор","Склад образцов",76),
        ("Склад образцов","Изолятор",79),
    ]: a.connect(*pair)

    a = decks[2]
    for row in [
        ("Техкоридор",(20,33,55,39),g,"hall",3),("Противопожарный шлюз",(55,33,65,41),g,"lock",3),
        ("Грузовой проезд",(65,32,95,41),g,"road",3),("Ремонтная",(20,12,41,33),g,"repair"),
        ("Щитовая",(41,17,55,33),g,"engine"),("Инструментальная",(20,39,38,57),g,"stock"),
        ("Запчасти",(38,39,55,59),g,"stock"),("Служебный проход",(55,47,65,55),g,"hall",3),
        ("Подъёмник",(67,15,84,32),g,"dock",5),("Сортировка",(84,13,110,32),g,"cargo"),
        ("Гараж",(65,41,95,68),g,"garage",5),("Диспетчерская",(95,60,114,70),g,"office"),
        ("Отгрузка",(72,68,94,81),g,"dock"),
    ]: a.add(*row)
    for pair in [
        ("Лестница А","Техкоридор"),("Техкоридор","Ремонтная",29),
        ("Ремонтная","Щитовая"),("Техкоридор","Инструментальная",28),
        ("Инструментальная","Запчасти"),("Запчасти","Служебный проход"),
        ("Служебный проход","Гараж"),("Техкоридор","Противопожарный шлюз"),
        ("Противопожарный шлюз","Грузовой проезд",37,5),
        ("Грузовой проезд","Подъёмник",76,5),("Подъёмник","Сортировка",23,5),
        ("Сортировка","Грузовой проезд",89,5),("Грузовой проезд","Лестница Б",37,5),
        ("Грузовой проезд","Гараж",80,7),("Гараж","Диспетчерская",64),
        ("Гараж","Отгрузка",83,5),
    ]: a.connect(*pair)

    a = decks[3]
    for row in [
        ("Сухой коридор",(20,33,58,39),b,"hall",3),("Насосная",(58,26,72,41),b,"engine"),
        ("Восточный проход",(72,33,95,39),b,"hall",3),("Резервуар А",(2,10,35,33),b,"pool"),
        ("Резервуар Б",(35,12,58,33),b,"pool"),("Фильтры",(58,12,81,26),b,"engine"),
        ("Коллектор",(20,39,37,59),b,"engine"),("Сливной шлюз",(2,59,26,73),b,"drain"),
        ("Сухая галерея",(37,46,76,51),b,"road",3),("Запорный узел",(58,41,72,46),b,"lock",3),
        ("Генераторная",(76,39,95,62),b,"engine"),("Осмотр труб",(45,51,60,65),b,"repair"),
    ]: a.add(*row)
    for pair in [
        ("Лестница А","Сухой коридор"),("Лестница А","Резервуар А",13),
        ("Резервуар А","Резервуар Б",18),("Резервуар Б","Фильтры",19),
        ("Резервуар Б","Сухой коридор",48),("Фильтры","Насосная",65),
        ("Сухой коридор","Насосная"),("Сухой коридор","Коллектор",28),
        ("Коллектор","Сливной шлюз",23),("Коллектор","Сухая галерея",48),
        ("Сухая галерея","Осмотр труб"),("Насосная","Запорный узел"),
        ("Запорный узел","Сухая галерея",64),("Сухая галерея","Генераторная",48),
        ("Генераторная","Восточный проход",85),("Насосная","Восточный проход"),
        ("Восточный проход","Лестница Б"),
    ]: a.connect(*pair)

    a = decks[4]
    for row in [
        ("Западный коридор",(20,33,50,39),d,"hall",3),("Архив наблюдений",(0,17,20,33),d,"stock"),
        ("Тёмная лаборатория А",(20,12,38,33),d,"dark"),("Тёмная лаборатория Б",(38,13,50,33),d,"dark"),
        ("Аппаратная",(21,39,38,59),d,"engine"),("Пост охраны",(50,27,64,44),g,"office"),
        ("Двойной шлюз",(64,33,74,40),p,"lock",3),("Внутренний коридор",(74,33,88,39),p,"hall",3),
        ("Служебный шлюз",(88,33,95,39),p,"lock",3),("Наблюдение",(74,16,92,33),p,"office"),
        ("Камера X",(92,9,119,33),p,"cells"),("Подготовка",(74,39,94,48),p,"prep"),
        ("Резервный изолятор",(72,48,95,68),p,"cells"),
    ]: a.add(*row)
    for pair in [
        ("Лестница А","Западный коридор"),("Лестница А","Архив наблюдений",13),
        ("Западный коридор","Тёмная лаборатория А",27),("Тёмная лаборатория А","Тёмная лаборатория Б",21),
        ("Тёмная лаборатория Б","Западный коридор",44),("Западный коридор","Аппаратная",28),
        ("Западный коридор","Пост охраны"),("Пост охраны","Двойной шлюз"),
        ("Двойной шлюз","Внутренний коридор"),("Внутренний коридор","Служебный шлюз"),
        ("Служебный шлюз","Лестница Б"),("Внутренний коридор","Наблюдение",80),
        ("Наблюдение","Камера X",21,5,True),("Наблюдение","Камера X",29),
        ("Внутренний коридор","Подготовка",82),("Подготовка","Резервный изолятор",84),
    ]: a.connect(*pair)
    expand_decks(decks)
    connect_interiors(decks)
    return decks


def expand_decks(decks):
    g,r,w,o,l,b,d,p = (kit.GRAY,kit.RED,kit.WHITE,kit.ORANGE,kit.LIME,kit.BLUE,kit.BLACK,kit.PURPLE)
    a = decks[0]
    for spec in [
        ("Медпункт","Медсклад","x",68,"stock","low"),
        ("Медпункт","Смотровая","z",49,"medical","low"),
        ("Жилые отсеки","Душевые","x",64,"medical","high"),
        ("Жилые отсеки","Спальня смены","z",109,"beds","high"),
        ("Столовая","Раздача","z",100,"dine","high"),
        ("Кухня","Мойка","x",91,"prep","low"),
        ("Офисы","Архив персонала","z",139,"stock","high"),
        ("Анализ","Микроскопия","x",176,"lab","high"),
        ("Анализ","Химический анализ","z",48,"lab","low"),
        ("Криозал","Резервные капсулы","x",35,"cryo","high"),
        ("Наблюдение","Кабинет наблюдателя","z",95,"office","low"),
    ]: a.divide(*spec)
    for room in [
        ("Криопроход",(4,18,53,24),r,"hall",3),
        ("Одежда смены",(4,4,19,18),r,"lockers"),
        ("Расходники криозала",(19,7,37,18),r,"stock"),
        ("Контроль капсул",(37,4,53,18),r,"office"),
        ("Лабораторная галерея",(132,20,196,26),w,"hall",3),
        ("Чистая посуда",(132,7,151,20),w,"prep"),
        ("Калибровка",(151,4,175,20),w,"lab"),
        ("Оптика",(175,6,196,20),w,"stock"),
    ]: a.add_room(*room)
    for door in [
        ("Криопроход","Криозал",19),("Криопроход","Резервные капсулы",44),
        ("Криопроход","Одежда смены"),("Криопроход","Расходники криозала"),("Криопроход","Контроль капсул"),
        ("Лабораторная галерея","Химический анализ",166),("Лабораторная галерея","Микроскопия",187),
        ("Лабораторная галерея","Чистая посуда"),("Лабораторная галерея","Калибровка"),
        ("Лабораторная галерея","Оптика"),
    ]: a.connect_rooms(*door)


    a = decks[1]
    for spec in [
        ("Высокий склад","Стеллажи Б","x",112,"stock","high",40,5),
        ("Высокий склад","Паллетное хранение","z",30,"stock","low"),
        ("Приёмка","Входной контроль","x",68,"office","high",48,5),
        ("Приёмка","Буфер паллет","z",33,"cargo","low",54,5),
        ("Сортировка","Маркировка","z",99,"prep","high"),
        ("Упаковка","Упаковочные материалы","x",94,"stock","high"),
        ("Фильтры","Сервис фильтров","z",40,"engine","low"),
        ("Газовые ёмкости","Резерв газа","x",182,"gas","high"),
        ("Подготовка","Приём реагентов","z",46,"prep","low"),
        ("Склад образцов","Каталог проб","z",96,"office","high"),
        ("Изолятор","Чистый изолятор","x",168,"cells","high"),
    ]: a.divide(*spec)
    for room in [
        ("Погрузочный проход",(4,22,40,28),o,"hall",3),
        ("Документы груза",(4,6,16,22),o,"office"),
        ("Весовая",(16,9,28,22),o,"cargo"),
        ("Возврат тары",(28,5,40,22),o,"stock"),
        ("Карантинный проход",(190,112,224,118),l,"hall",3),
        ("Утилизация",(205,118,224,136),l,"prep"),
        ("Грязная тара",(205,103,224,112),l,"stock"),
        ("Сервис изолятора",(190,118,205,136),l,"engine"),
    ]: a.add_room(*room)
    for door in [
        ("Погрузочный проход","Грузовой док",18,5),("Погрузочный проход","Буфер паллет",25),
        ("Погрузочный проход","Документы груза"),("Погрузочный проход","Весовая"),("Погрузочный проход","Возврат тары"),
        ("Чистый изолятор","Сервис изолятора",129),("Сервис изолятора","Карантинный проход",198),
        ("Карантинный проход","Грязная тара"),("Карантинный проход","Утилизация"),
    ]: a.connect_rooms(*door)

    a = decks[2]
    for spec in [
        ("Ремонтная","Электромастерская","x",62,"repair","high"),
        ("Ремонтная","Стенд ремонта","z",43,"repair","low"),
        ("Щитовая","Кабельная","z",44,"engine","low"),
        ("Гараж","Стоянка техники","x",174,"garage","high",107,7),
        ("Гараж","Мойка машин","z",115,"repair","high",155,7),
        ("Сортировка","Подсчёт груза","z",53,"cargo","low"),
        ("Подсчёт груза","Ожидание отгрузки","x",197,"stock","high"),
        ("Запчасти","Стеллажи запчастей","z",106,"stock","high"),
        ("Подъёмник","Пульт подъёмника","x",157,"office","high"),
        ("Диспетчерская","Путевые листы","x",213,"office","high"),
    ]: a.divide(*spec)
    for room in [
        ("Ремонтный обход",(44,18,82,24),g,"hall",3),
        ("Расходники ремонта",(44,4,57,18),g,"stock"),
        ("Сварочная",(57,5,70,18),g,"repair"),
        ("Сервис двигателей",(70,4,82,18),g,"repair"),
        ("Проход отгрузки",(228,116,234,147),g,"hall",3),
        ("Контроль транспорта",(234,116,252,131),g,"office"),
        ("Транспортный архив",(234,131,252,147),g,"stock"),
        ("Площадка экспедиторов",(216,147,234,161),g,"cargo"),
    ]: a.add_room(*room)
    for door in [
        ("Ремонтный обход","Стенд ремонта",54),("Ремонтный обход","Электромастерская",74),
        ("Ремонтный обход","Расходники ремонта"),("Ремонтный обход","Сварочная"),("Ремонтный обход","Сервис двигателей"),
        ("Путевые листы","Проход отгрузки",129),("Проход отгрузки","Контроль транспорта"),
        ("Проход отгрузки","Транспортный архив"),("Проход отгрузки","Площадка экспедиторов",230),
    ]: a.connect_rooms(*door)

    a = decks[3]
    for spec in [
        ("Резервуар А","Отстойник А","z",43,"pool","low",59),
        ("Резервуар Б","Отстойник Б","z",46,"pool","low",108),
        ("Фильтры","Кассеты фильтров","x",138,"engine","high"),
        ("Насосная","Первичная насосная","z",62,"engine","low"),
        ("Коллектор","Распределитель","z",102,"engine","high"),
        ("Сливной шлюз","Пульт сброса","x",28,"office","high"),
        ("Генераторная","Резервный генератор","z",103,"engine","high"),
        ("Осмотр труб","Пробоотбор воды","x",108,"lab","high"),
        ("Сухая галерея","Технический обход","x",113,"hall","high",97),
    ]: a.divide(*spec)
    for room in [
        ("Галерея фильтров",(118,18,160,24),b,"hall",3),
        ("Промывка сеток",(118,4,131,18),b,"prep"),
        ("Сетчатые кассеты",(131,6,145,18),b,"stock"),
        ("Фильтровый сервис",(145,4,160,18),b,"engine"),
        ("Верхний обход",(162,40,206,46),b,"hall",3),
        ("Манометры",(170,26,186,40),b,"engine"),
        ("Отсечные клапаны",(186,27,205,40),b,"engine"),
        ("Галерея к лестнице",(200,46,206,66),b,"hall",3),
    ]: a.add_room(*room)
    for door in [
        ("Галерея фильтров","Фильтры",128),("Галерея фильтров","Кассеты фильтров",151),
        ("Галерея фильтров","Промывка сеток"),("Галерея фильтров","Сетчатые кассеты"),
        ("Галерея фильтров","Фильтровый сервис"),
        ("Кассеты фильтров","Верхний обход",43),("Верхний обход","Манометры"),
        ("Верхний обход","Отсечные клапаны"),("Верхний обход","Галерея к лестнице",203),
        ("Галерея к лестнице","Лестница Б",203),
    ]: a.connect_rooms(*door)

    a = decks[4]
    for spec in [
        ("Архив наблюдений","Старые журналы","x",20,"stock","low"),
        ("Тёмная лаборатория А","Обесточенная операционная","z",39,"dark","low"),
        ("Тёмная лаборатория Б","Разбор проб","z",49,"dark","high"),
        ("Аппаратная","Аварийный щит","z",99,"engine","high"),
        ("Пост охраны","Арсенал охраны","x",114,"lockers","high",72),
        ("Наблюдение","Пульт наблюдения","z",49,"office","low"),
        ("Камера X","Камера Y","x",214,"cells","high",55),
        ("Подготовка","Хранилище реагентов","x",172,"stock","high"),
        ("Резервный изолятор","Дезактивация","z",118,"lab","high"),
    ]: a.divide(*spec)
    for room in [
        ("Архивный коридор",(4,28,40,34),d,"hall",3),
        ("Носители записей",(4,12,16,28),d,"stock"),
        ("Просмотр плёнок",(16,14,28,28),d,"office"),
        ("Архив аппаратуры",(28,12,40,28),d,"stock"),
        ("Тихий обход",(100,34,111,54),d,"hall",3),
        ("Шкаф приборов",(111,34,129,44),d,"stock"),
        ("Кабельный отсек",(111,44,129,54),d,"engine"),
    ]: a.add_room(*room)
    for door in [
        ("Архивный коридор","Старые журналы",12),("Архивный коридор","Архив наблюдений",31),
        ("Архивный коридор","Носители записей"),("Архивный коридор","Просмотр плёнок"),
        ("Архивный коридор","Архив аппаратуры"),("Тёмная лаборатория Б","Тихий обход",41),
        ("Тихий обход","Пост охраны",105),("Тихий обход","Шкаф приборов"),("Тихий обход","Кабельный отсек"),
    ]: a.connect_rooms(*door)


def connect_interiors(decks):
    pairs = [
        [
            ("Резервные капсулы","Медсклад","Медицинский проход"),
            ("Медпункт","Раздевалка","Проход персонала"),
            ("Спальня смены","Офисы","Переход в административный блок"),
            ("Приём проб","Анализ","Доставка проб"),
            ("Микроскопия","Стерилизация","Чистый переход"),
            ("Наблюдение","Реагенты","Проход к реагентам"),
        ],
        [
            ("Грузовой док","Приёмка","Погрузочный переход",6),
            ("Входной контроль","Высокий склад","Переход на склад",6),
            ("Маркировка","Упаковка","Передача груза"),
            ("Подготовка","Газовые ёмкости","Переход к ёмкостям"),
            ("Склад образцов","Каталог проб","Переход к учёту образцов"),
        ],
        [
            ("Электромастерская","Щитовая","Электротехнический проход"),
            ("Инструментальная","Запчасти","Проход к запчастям"),
            ("Пульт подъёмника","Подсчёт груза","Грузовая перемычка",6),
            ("Стоянка техники","Диспетчерская","Пешеходный переход"),
            ("Мойка машин","Отгрузка","Выезд на отгрузку",6),
        ],
        [
            ("Осмотр труб","Пробоотбор воды","Переход к пробоотбору"),
            ("Отстойник Б","Фильтры","Переход к фильтрам"),
            ("Фильтры","Первичная насосная","Проход к насосам"),
            ("Распределитель","Пульт сброса","Переход к пульту сброса"),
            ("Генераторная","Резервный генератор","Переход к резервному питанию"),
        ],
        [
            ("Тёмная лаборатория А","Тёмная лаборатория Б","Переход между лабораториями"),
            ("Наблюдение","Камера X","Контрольный проход в камеру",5,63),
            ("Подготовка","Резервный изолятор","Переход в изолятор",5,159),
            ("Аппаратная","Аварийный щит","Проход к аварийному щиту"),
            ("Подготовка","Хранилище реагентов","Проход к реагентам"),
        ],
    ]
    for deck, specs in zip(decks,pairs):
        for spec in specs:
            deck.extend_door(*spec)


def furnish(m, y, room):
    x1,z1,x2,z2 = room.bounds
    cx,cz = room.center

    def box(x,z,w,d,h,block):
        assert x1 < x <= x+w-1 < x2 and z1 < z <= z+d-1 < z2, (room.name,x,z,w,d)
        m.fill(x,y+1,z,x+w-1,y+h,z+d-1,block)

    use = room.use
    if use == "cryo":
        for x in range(x1+3,x2-3,8):
            for z in (z1+3,z2-7):
                box(x,z,2,4,1,"cyan_concrete")
                m.fill(x,y+2,z,x+1,y+2,z+2,"light_blue_stained_glass")
    elif use in ("medical", "beds"):
        for z in range(z1+2,z2-3,8):
            for x in (x1+2,x2-4):
                box(x,z,2,3,1,"white_concrete")
                m.fill(x,y+1,z+1,x+1,y+1,z+2,"red_concrete" if use=="beds" else "light_gray_concrete")
        if use == "beds":
            for z in range(z1+8,z2-6,8):
                m.fill(x1+1,y+1,z,x1+6,y+4,z,"red_concrete")
                m.fill(x2-6,y+1,z,x2-1,y+4,z,"red_concrete")
    elif use in ("stock","lockers"):
        for x in range(x1+3,x2-5,10):
            for z in range(z1+4,z2-4,11):
                box(x,z,4,4,3 if use=="stock" else 2,"brown_concrete" if use=="stock" else "iron_block")
    elif use in ("dine","office","lab","prep","dark"):
        for z in range(z1+3,z2-2,10):
            for x in range(x1+2,x2-4,13):
                front = "smooth_quartz" if use in ("dine","lab","prep") else "gray_concrete"
                box(x,z,4,2,1,front)
                if use in ("lab","office","dark"):
                    m.fill(x+1,y+2,z,x+2,y+2,z,"tinted_glass" if use=="dark" else "light_blue_stained_glass")
                if use == "dine" and z+3<z2:
                    box(x,z+3,4,1,1,"brown_concrete")
        if use == "prep":
            box(x1+2,z2-2,x2-x1-3,1,1,"light_gray_concrete")
        if use == "dark":
            m.fill(cx,y+1,z1+2,cx,y+1,z1+2,"soul_torch")
            m.fill(cx,y+1,z2-2,cx,y+1,z2-2,"soul_torch")
    elif use in ("engine","repair"):
        for z in range(z1+3,z2-3,12):
            for x in (x1+2,x2-6):
                box(x,z,4,3,2,"gray_concrete")
                m.fill(x+1,y+2,z,x+2,y+2,z,"copper_block")
                m.fill(x+1,y+3,z+1,x+2,y+3,z+1,"sea_lantern")
        for z in range(z1+3,z2-2,5):
            m.fill(cx,y,z,cx,y,z+1,"yellow_concrete")
    elif use in ("garage","cargo","dock","road"):
        long_x = x2-x1 >= z2-z1
        if long_x:
            for x in range(x1+2,x2-2,7):
                m.fill(x,y,cz,x+2,y,cz,"yellow_concrete")
        else:
            for z in range(z1+2,z2-2,7):
                m.fill(cx,y,z,cx,y,z+2,"yellow_concrete")
        if use == "garage":
            for z in (z1+3,z2-7):
                for x in (x1+3,x2-10):
                    box(x,z,7,3,2,"light_gray_concrete")
                    m.fill(x+4,y+3,z,x+6,y+3,z+2,"light_blue_stained_glass")
        if use == "cargo":
            for x in range(x1+3,x2-5,8):
                box(x,z1+2,4,3,2,"brown_concrete")
        if use == "dock":
            for x in (x1+2,x2-4):
                box(x,z1+2,2,3,2,"gray_concrete")
    elif use in ("gas","cells"):
        for x in range(x1+4,x2-9,15):
            for z in range(z1+4,z2-9,15):
                # The hunter starts in the open center of Camera X.
                if room.name == "Камера X" and x-2 <= SPAWNS[1][0] <= x+10 and z-2 <= SPAWNS[1][2] <= z+10:
                    continue
                kit.tank(m,y,x,z,9,9,"green_stained_glass" if use=="gas" else "purple_stained_glass","air")
    elif use == "pool":
        a,b,c,d = x1+4,z1+4,x2-4,z2-4
        m.fill(a-1,y-3,b-1,c+1,y,d+1,"blue_concrete")
        m.fill(a,y-2,b,c,y,d,"water")
        m.fill(cx,y,b,cx+2,y,d,"light_gray_concrete")
        for x in (a-1,c+1):
            m.fill(x,y+1,b+1,x,y+1,d-1,"blue_stained_glass")
    elif use == "drain":
        for x in (x1+2,x2-3):
            box(x,z1+3,2,6,2,"blue_stained_glass")
    elif use == "lock":
        m.fill(cx,y+room.head+1,cz,cx,y+room.head+1,cz,"sea_lantern")


def create():
    m = save.Map()
    decks = build_decks()
    for deck in decks:
        deck.place(m)
    kit.stairwells(m,TOWERS,south_doors=False)
    for (x,y,z,_), name in zip(SPAWNS,("Выжившие","Охотник")):
        m.sign(x+1,z,["Старт",name],base=y)
    for (x,y,z), name in zip(EXITS,EXIT_ROOM):
        m.fill(x-1,y,z-1,x+1,y,z+1,"emerald_block")
        m.sign(x-2,z,["ЭВАКУАЦИЯ",name],base=y)
    pack_rock(m,decks)
    kit.lobby(m)
    return m, decks


def pack_rock(m,decks):
    bottom,top = -4,44
    clearances = {}

    def preserve(x1,z1,x2,z2,y1,y2):
        mask = ((1 << (y2-y1+1))-1) << (y1-bottom)
        for x in range(x1,x2+1):
            for z in range(z1,z2+1):
                clearances[x,z] = clearances.get((x,z),0) | mask

    for deck in decks:
        for room in deck.rooms.values():
            preserve(*room.bounds,deck.base+1,deck.base+room.head)
    for cx,cz in TOWERS:
        preserve(cx-6,cz-9,cx+6,cz+7,0,kit.UPPER+5)

    for x in range(-5*SCALE,128*SCALE):
        for z in range(-2,87*SCALE):
            chunk = m.chunks[x//16,z//16]
            mask = clearances.get((x,z),0)
            for y in range(bottom,top+1):
                if not mask & (1 << (y-bottom)):
                    chunk.setdefault((x,save.FLOOR+y,z),"deepslate")


def verify(m, decks):
    for deck in decks:
        door_graph = {name: set() for name in deck.rooms}
        door_graph.update((passage.name,set()) for passage in deck.passages)
        approved_openings = {(x,cz-8) for cx,cz in TOWERS for x in range(cx-2,cx+3)}
        start = (TOWERS[0][0],TOWERS[0][1]-8)
        assert kit.clear(m,start[0],deck.base,start[1]), deck.title
        walkable = kit.paths(m,deck.base,start)
        for room in deck.rooms.values():
            a,b,c,d = room.bounds
            assert any(a < x < c and b < z < d for x,z in walkable), (deck.title,room.name)
        for first, second, axis, fixed, low, high, window in deck.doors:
            if window:
                continue
            point = (fixed,(low+high)//2) if axis == "x" else ((low+high)//2,fixed)
            assert point in walkable, (first.name,second.name,point)
            approved_openings.update((fixed,k) if axis == "x" else (k,fixed) for k in range(low,high+1))
            door_graph[first.name].add(second.name)
            door_graph[second.name].add(first.name)
        for passage in deck.passages:
            width = passage.high-passage.low+1
            assert width in (3,5) and passage.end-passage.start >= 10, passage.name
            for along in range(passage.start,passage.end+1):
                for cross in range(passage.low,passage.high+1):
                    tile = passage.tile(along,cross)
                    assert tile in walkable, (passage.name,tile)
                    assert m.get(tile[0],deck.base+4,tile[1]) != "air", (passage.name,tile)
                    if along == passage.seam:
                        approved_openings.add(tile)
                for side in (passage.low-1,passage.high+1):
                    assert passage.tile(along,side) not in walkable, (passage.name,along,side)
            for room in (passage.first,passage.second):
                door_graph[room.name].add(passage.name)
                door_graph[passage.name].add(room.name)
        for room in deck.rooms.values():
            a,b,c,d = room.bounds
            boundary = {(x,z) for x in range(a,c+1) for z in (b,d)}
            boundary.update((x,z) for z in range(b,d+1) for x in (a,c))
            for x,z in boundary & walkable.keys():
                assert (x,z) in approved_openings, (deck.title,room.name,x,z)
        queue = deque(["Лестница А"])
        seen = {"Лестница А"}
        while queue:
            for name in door_graph[queue.popleft()]-seen:
                seen.add(name)
                queue.append(name)
        assert seen == set(door_graph), (deck.title,set(door_graph)-seen)
        for x,y,z,*_ in [*SPAWNS,*EXITS]:
            if y == deck.base:
                assert (x,z) in walkable, (deck.title,x,z)
        print(f"{deck.title}: {len(deck.rooms)} rooms, {len(deck.passages)} new passages, {len(walkable)} walkable tiles")
    for x,z in [(14,46),(66,40),(101,46)]:
        assert all(m.get(x,27+dy,z) == "air" for dy in range(1,8)), (x,z)
        assert m.get(x,35,z) != "air", (x,z)
    for x,y,z in [(32,25,24),(12,23,10),(123,13,71),(75,6,12)]:
        assert m.get(x*SCALE,y,z*SCALE) == "deepslate", (x,y,z)


def atmosphere(world):
    pack = world / "datapacks/b01-atmosphere"
    tags = pack / "data/minecraft/tags/functions"
    functions = pack / "data/b01/functions"
    tags.mkdir(parents=True)
    functions.mkdir(parents=True)
    (pack/"pack.mcmeta").write_text(json.dumps({"pack":{"pack_format":15,"description":"B-01 gas storage"}}),encoding="utf-8")
    (tags/"load.json").write_text('{"values":["b01:gas"]}',encoding="utf-8")
    lines = ["schedule function b01:gas 8t replace"]
    for x,z in ((173,36),(175,47),(188,38),(196,49)):
        lines.append(f"execute positioned {x} {save.FLOOR+27+1.5} {z} if entity @a[distance=..18] run particle "
                     "minecraft:dust 0.53 0.78 0.2 1.8 ~ ~ ~ 2.7 0.8 2.7 0 42 normal @a[distance=..18]")
    (functions/"gas.mcfunction").write_text("\n".join(lines)+"\n",encoding="utf-8")


def plan(m,decks,path):
    scale = 3
    panel_w, panel_h = 794, 575
    image = Image.new("RGB",(2*panel_w+64,3*panel_h+130),"#101722")
    draw = ImageDraw.Draw(image)
    font_dir = Path("C:/Windows/Fonts")
    title = ImageFont.truetype(str(font_dir/"segoeuib.ttf"),32)
    heading = ImageFont.truetype(str(font_dir/"segoeuib.ttf"),22)
    bold = ImageFont.truetype(str(font_dir/"segoeuib.ttf"),13)
    compact = ImageFont.truetype(str(font_dir/"segoeui.ttf"),11)
    labels = {size: ImageFont.truetype(str(font_dir/"segoeuib.ttf"),size) for size in range(7,14)}
    body = ImageFont.truetype(str(font_dir/"segoeui.ttf"),17)
    ink = "#f0f3f6"
    draw.text((34,20),"LOCKDOWN  /  КОМПЛЕКС B-01",font=title,fill=ink)
    count = sum(len(deck.passages) for deck in decks)
    draw.text((34,64),f"5 этажей · {count} новых межкомнатных коридоров · 3–5 блоков в ширину",
              font=body,fill="#b7c5d2")
    names = dict(zip(range(1,9),("Служебные зоны","Жилой модуль","Лаборатории","Склады",
                               "Карантин и образцы","Затопленный сектор","Тёмные лаборатории","Глубокие лаборатории")))

    def fit(text,width,height,preferred):
        for size in range(preferred,6,-1):
            font = labels[size]
            lines = []
            line = ""
            for word in text.split():
                candidate = f"{line} {word}".strip()
                if font.getlength(candidate) <= width:
                    line = candidate
                elif line:
                    lines.append(line)
                    line = word
                else:
                    line = word
            lines.append(line)
            if all(font.getlength(line) <= width for line in lines) and len(lines)*(size+1) <= height:
                return font,lines,size+1
        font = labels[7]
        while text and font.getlength(text+"…") > width:
            text = text[:-1]
        return font,[text.rstrip()+"…"],8

    for i,deck in enumerate(decks):
        x0,z0 = 34+i%2*panel_w,125+i//2*panel_h
        y = deck.base
        draw.text((x0,z0-28),deck.title,font=heading,fill=ink)
        for room in deck.rooms.values():
            a,b,c,d = room.bounds
            rgb = tuple(bytes.fromhex(kit.PALETTE[room.color][1][1:]))
            for z in range(b,d+1):
                for x in range(a,c+1):
                    floor, middle = m.get(x,y,z), m.get(x,y+2,z)
                    edge = x in (a,c) or z in (b,d)
                    factor = .27
                    if edge and middle != "air":
                        factor = .9
                    elif middle != "air":
                        factor = .49
                    color = tuple(int(v*factor)+8 for v in rgb)
                    if floor == "water":
                        color = "#258cc0"
                    if floor == "emerald_block":
                        color = "#44dba6"
                    px,pz = x0+x*scale,z0+z*scale
                    draw.rectangle((px,pz,px+scale-1,pz+scale-1),fill=color)
        for _,_,axis,fixed,lo,hi,window in deck.doors:
            x1,z1,x2,z2 = (fixed,lo,fixed,hi) if axis == "x" else (lo,fixed,hi,fixed)
            draw.rectangle((x0+x1*scale,z0+z1*scale,x0+(x2+1)*scale-1,z0+(z2+1)*scale-1),
                           fill="#71cbe6" if window else "#e8b17a")
        for passage in deck.passages:
            x1,z1 = passage.tile(passage.start,passage.low)
            x2,z2 = passage.tile(passage.end,passage.high)
            draw.rectangle((x0+x1*scale,z0+z1*scale,x0+(x2+1)*scale-1,z0+(z2+1)*scale-1),
                           fill="#9ac8c9",outline="#d7edef",width=1)
            for along in (passage.start,passage.end):
                a,b = passage.tile(along,passage.low)
                c,d = passage.tile(along,passage.high)
                draw.rectangle((x0+a*scale,z0+b*scale,x0+(c+1)*scale-1,z0+(d+1)*scale-1),
                               fill="#e8b17a")
        for room in deck.rooms.values():
            a,b,c,d = room.bounds
            cx,cz = room.center
            if room.use == "stairs":
                cx,stair_z = min(TOWERS,key=lambda item:abs(item[0]-cx))
                cz = stair_z-1
                draw.rectangle((x0+(cx-6)*scale,z0+(stair_z-8)*scale,x0+(cx+6)*scale,z0+(stair_z+7)*scale),
                               outline="#849ab0",width=2,fill="#222f40")
                for zz in range(stair_z-4,stair_z+5):
                    draw.line((x0+(cx-5)*scale,z0+zz*scale,x0+(cx-1)*scale,z0+zz*scale),fill="#8da4bc")
            text = {"Диспетчерская":"Диспетчер", "Продуктовый склад":"Продукты", "Подготовка":"Подготовка",
                    "Тёмная лаборатория А":"Тёмная лаб. А","Тёмная лаборатория Б":"Тёмная лаб. Б",
                    "Инструментальная":"Инструменты", "Санпропускник":"Сан. шлюз"}.get(room.name,room.name)
            if room.use == "lock" and c-a < 11:
                text = {"Двойной шлюз":"Шлюз", "Грузовой шлюз":"Шлюз",
                        "Противопожарный шлюз":"Пож. шлюз","Служебный шлюз":"Шлюз"}.get(text,text)
            available_width = (c-a)*scale-5
            available_height = (d-b)*scale-4
            if room.use == "stairs":
                text = text.replace("Лестница","Лестн.")
                available_width = 13*scale-3
                available_height = 30
            f,lines,line_height = fit(text,available_width,available_height,
                                      11 if room.use in ("hall","road","lock") else 13)
            for j,line in enumerate(lines):
                px,pz = x0+cx*scale,z0+cz*scale+(j-(len(lines)-1)/2)*line_height
                if any(base == y and abs(x-cx) < 8 and abs(z-cz) < 4 for x,base,z,*_ in [*SPAWNS,*EXITS]):
                    pz -= 14
                box = draw.textbbox((px,pz),line,font=f,anchor="mm")
                draw.rectangle((box[0]-2,box[1]-1,box[2]+2,box[3]+1),fill="#17202a")
                draw.text((px,pz),line,font=f,fill=ink,anchor="mm")
        points = [(SPAWNS[0],"В","#ffdea0"),(SPAWNS[1],"О","#ffa9db")]
        points.extend((point,str(n),"#76f0ba") for n,point in enumerate(EXITS,1))
        for (x,base,z,*_),symbol,color in points:
            if base != y:
                continue
            px,pz = x0+x*scale,z0+z*scale
            draw.ellipse((px-8,pz-8,px+8,pz+8),fill=color,outline="#101722")
            draw.text((px,pz),symbol,font=bold,fill="#101722",anchor="mm")
        draw.text((x0,z0+SCALE*85*scale),FLOWS[i],font=compact,fill="#c9d5df")
    x,z = 34+panel_w,125+2*panel_h
    draw.text((x,z-28),"СЕКТОРЫ И ОБОЗНАЧЕНИЯ",font=heading,fill=ink)
    for i,(category,name) in enumerate(names.items()):
        pz=z+17+i*31
        draw.rectangle((x,pz,x+20,pz+17),fill=kit.PALETTE[category][1])
        draw.text((x+33,pz-3),name,font=body,fill=ink)
    for i,line in enumerate(("Персиковый проём — дверь · голубой — окно",
                             "Светло-бирюзовый — новый межкомнатный коридор",
                             "А — лестница персонала · Б — грузовая лестница",
                             "В / О — спавны выживших и охотника",
                             "1 — грузовой док · 2 — отгрузка · 3 — сливной шлюз")):
        draw.text((x,z+277+i*31),line,font=body,fill="#b7c5d2")
    image.save(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("template",type=Path)
    parser.add_argument("world",type=Path)
    parser.add_argument("plan",type=Path)
    args = parser.parse_args()
    m,decks = create()
    verify(m,decks)
    args.world.mkdir(parents=True)
    save.write_settings(args.world,args.template,SPAWNS,EXITS,
                        "Lockdown · Комплекс B-01 · Переходы",(187,65,-18),
                        lobby_return=(187,0,-18,180))
    atmosphere(args.world)
    save.write_regions(m,args.world)
    plan(m,decks,args.plan)


if __name__ == "__main__":
    main()
