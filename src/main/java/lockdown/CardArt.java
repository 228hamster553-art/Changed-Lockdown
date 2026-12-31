package lockdown;

import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

final class CardArt {
    private static final Map<String, ResourceLocation> ART = ExtrasCatalog.ITEMS.stream()
            .filter(item -> item.type() == ExtrasCatalog.Type.EMBLEM && !item.id().equals("emblem_iris") && !item.id().equals("emblem_wave"))
            .collect(java.util.stream.Collectors.toUnmodifiableMap(ExtrasCatalog.Item::id,
                    item -> new ResourceLocation("lockdown", "textures/cards/" + item.id() + ".png")));
    private static final int LIGHT = 0xffeff5fb;

    private static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.m_280509_(x, y, x + w, y + h, color);
    }

    private static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        box(g, x, y, w, 1, color);
        box(g, x, y + h - 1, w, 1, color);
        box(g, x, y + 1, 1, h - 2, color);
        box(g, x + w - 1, y + 1, 1, h - 2, color);
    }

    private static void line(GuiGraphics g, int x, int y, int dx, int dy, int color) {
        int length = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 0; i <= length; i++) box(g, x + dx * i / length, y + dy * i / length, 1, 1, color);
    }

    static void panel(GuiGraphics g, String id, int x, int y, int w, int h) {
        int base = switch (id) {
            case "bg_corridor" -> 0xff191f2a;
            case "bg_cryo" -> 0xff1a343e;
            case "bg_cargo" -> 0xff34312b;
            case "bg_water" -> 0xff112c3b;
            case "bg_chamber" -> 0xff30363b;
            case "bg_last" -> 0xff292225;
            case "room_shift" -> 0xff25303a;
            case "room_freight" -> 0xff34393d;
            case "room_medical" -> 0xffe6ecee;
            case "room_lower" -> 0xff152433;
            case "room_radio" -> 0xff252c30;
            case "room_blind" -> 0xff161d23;
            default -> 0;
        };
        if (base == 0) return;
        box(g, x, y, w, h, base);
        int right = x + w, bottom = y + h;
        int mid = y + h / 2;
        long time = System.nanoTime() / 1_000_000L;
        switch (id) {
            case "bg_corridor" -> {
                box(g, x, y + 5, w, 1, 0xff313b4a);
                box(g, right - 28, y + 5, 15, 1, 0xffe4bd7d);
                box(g, right - 27, y + 6, 13, 2, 0x22ffd381);
            }
            case "bg_cryo" -> {
                for (int i = 0; i < 3; i++) {
                    int pos = right - 11 - 7 * i;
                    box(g, pos, y + 3, 5, h - 6, 0xff244652);
                    box(g, pos, y + 3, 1, h - 6, 0xff6ba5b6);
                    box(g, pos + 2, bottom - 7, 2, 2, 0xffcbf7ff);
                }
            }
            case "bg_cargo" -> {
                box(g, x, y + 6, w, 2, 0xffb39a5d);
                box(g, x, y + 9, w, 1, 0xff706244);
                for (int i = 0; i < 4; i++) box(g, right - 8 - i * 5, bottom - 8, 3, 4, 0xffa9925a);
            }
            case "bg_water" -> {
                box(g, x, mid, w, h / 2, 0xff173847);
                box(g, x, mid, w, 1, 0xff408193);
                for (int i = 0; i < 3; i++) box(g, right - 16 - i * 4, y + 5 + i * 4, 10, 1, 0xff6ba4b5);
            }
            case "bg_chamber" -> {
                box(g, x, y, w / 3, h, 0xff23292f);
                box(g, x + w / 3, y, 1, h, 0xff68737c);
                outline(g, right - 26, y + 5, 19, h - 10, 0xff77878f);
                box(g, right - 23, mid - 1, 13, 2, 0xffb1bec3);
            }
            case "bg_last" -> {
                int phase = (int) (time % 6200);
                for (int i = 0; i < 4; i++) {
                    int color = i == 3 || phase < 1600 + i * 780 ? 0xffe28773 : 0xff513536;
                    box(g, right - 10 - 8 * i, y + 5, 5, 2, color);
                }
            }
            case "room_shift" -> {
                box(g, x, y, 2, h, 0xffd0dce1);
                box(g, x + 3, y, 1, h, 0xff748c9d);
                box(g, right - 29, mid + 3, 20, 1, 0xff9fadb3);
                box(g, right - 29, mid + 6, 20, 1, 0xff738693);
            }
            case "room_freight" -> {
                for (int i = 0; i < 3; i++) {
                    box(g, x + 5 * i, y, 3, 2, 0xffd6b559);
                    box(g, right - 3 - 5 * i, bottom - 2, 3, 2, 0xffd6b559);
                }
                for (int i = 4; i < w; i += 6) box(g, x + i, y + 3, 1, h - 6, 0x35202529);
            }
            case "room_medical" -> {
                int p = right - 34;
                box(g, x, mid + 6, w, 1, 0xff4895ae);
                line(g, p, mid + 6, 4, -5, 0xff4895ae);
                line(g, p + 4, mid + 1, 4, 10, 0xff4895ae);
                line(g, p + 8, mid + 11, 4, -5, 0xff4895ae);
            }
            case "room_lower" -> {
                int p = right - 39;
                box(g, p, mid + 1, 31, 1, 0xff507481);
                box(g, p, mid + 1, 1, 10, 0xff507481);
                box(g, p, mid + 10, 19, 1, 0xff507481);
                box(g, p + 12, mid + 1, 1, 6, 0xff507481);
                outline(g, p + 23, mid + 5, 8, 6, 0xff6e959e);
            }
            case "room_radio" -> {
                for (int i = 0; i < 5; i++) box(g, right - 41 + i * 5, bottom - 6 - 2 * i, 3, 2 + i * 2, 0xff739b9d);
                int alpha = 115 + (int) (90 * Math.sin(time / 450.0));
                box(g, right - 9, mid + 2, 4, 4, alpha << 24 | 0x79ebe1);
            }
            case "room_blind" -> {
                for (int i = 0; i < h; i += 3) box(g, x, y + i, w, 1, 0x292f3f49);
                int phase = (int) (time % 5100);
                if (phase < 440) box(g, right - 9, y + phase * (h - 3) / 440, 9, 2, 0x9fe0ffff);
            }
        }
    }

    static void frame(GuiGraphics g, String id, int x, int y, int w, int h, int border) {
        int r = x + w - 1, b = y + h - 1;
        switch (id) {
            case "frame_pass" -> {
                outline(g, x, y, w, h, 0xff99a8af);
                box(g, x + w / 2 - 9, y, 18, 5, 0xffced6da);
                box(g, x + w / 2 - 6, y + 1, 12, 2, 0xff20272c);
            }
            case "frame_glass" -> {
                outline(g, x, y, w, h, 0xff82a0b0);
                outline(g, x + 2, y + 2, w - 4, h - 4, 0x8db0ddf5);
                box(g, x + 5, y + 1, w / 3, 1, LIGHT);
                for (int sx : new int[]{x, r - 2}) for (int sy : new int[]{y, b - 2}) {
                    box(g, sx, sy, 3, 3, 0xffbccbd5);
                    box(g, sx + 1, sy + 1, 1, 1, 0xff232c38);
                }
            }
            case "frame_hazard" -> {
                outline(g, x, y, w, h, 0xffc7a845);
                for (int i = 0; i < 22; i++) for (int j = 0; j < 4; j++) {
                    int color = (i + j) % 6 < 3 ? 0xfffbc844 : 0xff17191b;
                    box(g, x + i, y + j, 1, 1, color);
                    box(g, r - i, b - j, 1, 1, color);
                }
            }
            case "frame_frost" -> {
                outline(g, x, y, w, h, 0xff88c1db);
                for (int i = 1; i < w - 1; i++) {
                    int size = 1 + (i * 13 + i / 3) % 3;
                    box(g, x + i, b - size + 1, 1, size, 0xbdc8f2ff);
                }
                for (int sign : new int[]{1, -1}) {
                    int start = sign > 0 ? x + 4 : r - 4;
                    line(g, start, b - 1, 0, -7, LIGHT);
                    line(g, start - 3, b - 4, 6, 0, LIGHT);
                    line(g, start - 2, b - 2, 4, -4, LIGHT);
                    line(g, start - 2, b - 6, 4, 4, LIGHT);
                }
            }
            case "frame_crack" -> {
                outline(g, x, y, w, h, 0xff8294a3);
                line(g, r, y, -6, 4, LIGHT);
                line(g, r - 6, y + 4, -4, -1, 0xffc7dcf3);
                line(g, r - 10, y + 3, -9, 3, 0x9fcee7ec);
                line(g, r - 6, y + 4, -3, 6, 0xffbbcfe6);
                line(g, r - 9, y + 10, 2, 4, 0xaaffffff);
                line(g, r - 7, y + 14, -4, 5, 0x6da6c6d6);
                line(g, r - 3, y + 2, 1, 7, 0x5ca6c6d6);
            }
            case "frame_power" -> {
                outline(g, x, y, w, h, 0xff517178);
                int perimeter = 2 * (w + h - 2);
                int pos = (int) ((System.nanoTime() / 1_000_000L % 4400) * perimeter / 4400);
                for (int i = 0; i < 18; i++) {
                    int t = Math.floorMod(pos - i, perimeter);
                    int px = t < w ? x + t : t < w + h - 1 ? r : t < 2 * w + h - 2 ? r - (t - w - h + 2) : x;
                    int py = t < w ? y : t < w + h - 1 ? y + t - w + 1 : t < 2 * w + h - 2 ? b : b - (t - 2 * w - h + 3);
                    box(g, px, py, 1, 1, (255 - i * 12) << 24 | 0xbaffef);
                }
            }
            default -> outline(g, x, y, w, h, border);
        }
    }

    static boolean emblem(GuiGraphics g, String id, int x, int y, int size) {
        var texture = ART.get(id);
        if (texture == null) return false;
        box(g, x - 1, y - 1, size + 2, size + 2, 0xe50c1218);
        g.m_280411_(texture, x, y, size, size, 0, 0, 16, 16, 16, 16);
        return true;
    }

    static void seal(GuiGraphics g, Font font, String id, int x, int y, int w, int h) {
        var item = ExtrasCatalog.find(id);
        if (item == null) return;
        int ink = switch (id) {
            case "seal_duty" -> 0xff174a84;
            case "seal_access" -> 0xff922b2b;
            case "seal_guard" -> 0xff246144;
            case "seal_sample" -> 0xff5d358a;
            case "seal_signal" -> 0xff454b57;
            case "seal_alive" -> 0xff9a4944;
            default -> 0xff174a59;
        };
        int paper = 0xffe6e2d6;
        int r = x + w, b = y + h;
        box(g, x, y, w, h, paper);
        if (id.equals("seal_guard")) {
            int cx = x + 9, cy = y + h / 2;
            for (int i = 0; i < 32; i++) {
                double angle = i * Math.PI / 16;
                box(g, cx + (int) Math.round(7 * Math.cos(angle)), cy + (int) Math.round(7 * Math.sin(angle)), 1, 1, ink);
            }
            box(g, cx - 3, cy - 3, 7, 5, ink);
            line(g, cx - 3, cy + 2, 3, 3, ink);
            line(g, cx + 3, cy + 2, -3, 3, ink);
            box(g, cx - 1, cy - 1, 3, 2, paper);
        } else if (id.equals("seal_signal")) {
            for (int i = 1; i < w - 1; i += 5) box(g, x + i, b - 2, 3, 1, ink);
            line(g, x + 2, y + 8, 3, -4, ink);
            line(g, x + 5, y + 4, 2, 5, ink);
            line(g, x + 9, y + 11, 3, 3, ink);
        } else {
            outline(g, x, y, w, h, ink);
        }
        int inset = 15;
        switch (id) {
            case "seal_duty" -> {
                box(g, x + 2, y + 2, 11, h - 4, ink);
                ProfileCard.fit(g, font, "№", x + 4, y + 3, 7, paper);
                ProfileCard.fit(g, font, "01", x + 3, y + 10, 9, paper);
            }
            case "seal_access" -> {
                box(g, x, y + 3, 13, h - 6, ink);
                outline(g, x + 4, y + 4, 5, 6, paper);
                box(g, x + 3, y + 8, 7, 5, paper);
                box(g, x + 6, y + 9, 1, 2, ink);
            }
            case "seal_sample" -> {
                box(g, x + 6, y + 4, 3, 5, ink);
                box(g, x + 5, y + 3, 5, 1, ink);
                for (int i = 0; i < 4; i++) box(g, x + 6 - i, y + 9 + i, 3 + 2 * i, 1, ink);
                box(g, x + 4, y + 13, 7, 1, ink);
            }
            case "seal_guard" -> inset = 18;
            case "seal_signal" -> inset = 14;
            case "seal_alive" -> {
                inset = 3;
                ProfileCard.fit(g, font, "Пропал", x + 4, y + 4, w - 8, 0xffb7aca2);
                line(g, x + 2, y + 10, w - 5, -6, 0xff957978);
            }
            default -> inset = 3;
        }
        for (int i = 0; i < 8; i++) box(g, x + (i * 13 + 4) % w, y + (i * 7) % h, 1, 1, 0x91efe7db);
        String[] parts = item.name().split(" ", 2);
        int available = w - inset - 2;
        if (h <= 18 && w >= 53 && item.price() > 0) {
            smallPrint(g, parts[0], x + inset, y + 3, ink);
            smallPrint(g, parts[1], x + inset, y + h / 2 + 1, ink);
        } else {
            ProfileCard.fit(g, font, parts[0], x + inset, y + 2, available, ink);
            if (parts.length > 1) ProfileCard.fit(g, font, parts[1], x + inset, y + h / 2, available, ink);
        }
    }

    private static void smallPrint(GuiGraphics g, String text, int x, int y, int ink) {
        for (int i = 0; i < text.length(); i++) {
            int bits = switch (Character.toUpperCase(text.charAt(i))) {
                case 'А' -> 0b010101111101101;
                case 'Б' -> 0b111100110101110;
                case 'В' -> 0b110101110101110;
                case 'Г' -> 0b111100100100100;
                case 'Д' -> 0b010101101111101;
                case 'Е' -> 0b111100110100111;
                case 'З' -> 0b110001010001110;
                case 'И' -> 0b101101111111101;
                case 'Л' -> 0b011101101101101;
                case 'М' -> 0b101111111101101;
                case 'Н' -> 0b101101111101101;
                case 'О' -> 0b010101101101010;
                case 'П' -> 0b111101101101101;
                case 'Р' -> 0b110101110100100;
                case 'С' -> 0b011100100100011;
                case 'Т' -> 0b111010010010010;
                case 'У' -> 0b101101011001110;
                case 'Х' -> 0b101101010101101;
                case 'Ц' -> 0b101101101111001;
                case 'Ы' -> 0b100111101101111;
                case 'Ь' -> 0b100100110101110;
                case 'Я' -> 0b011101011101101;
                case 'Ж' -> 0b101111010111101;
                case 'Ч' -> 0b101101011001001;
                case 'Й' -> 0b010101111101101;
                case 'Ъ' -> 0b110010011010011;
                default -> 0;
            };
            for (int row = 0; row < 5; row++) for (int col = 0; col < 3; col++) {
                if ((bits & 1 << (14 - row * 3 - col)) != 0) box(g, x + i * 4 + col, y + row, 1, 1, ink);
            }
        }
    }

    private CardArt() {}
}
