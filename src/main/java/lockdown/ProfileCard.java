package lockdown;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;

record ProfileCard(String frame, String emblem, String background, String title, String seal) {
    static final ProfileCard EMPTY = new ProfileCard("", "", "", "", "");

    static ProfileCard of(ProfileExtras extras) {
        return new ProfileCard(extras.selected("FRAME"), extras.selected("EMBLEM"), extras.selected("BACKGROUND"), extras.title(), extras.selected("SEAL"));
    }

    void write(FriendlyByteBuf buffer) {
        for (String value : new String[]{frame, emblem, background, title, seal}) buffer.m_130070_(value);
    }

    static ProfileCard read(FriendlyByteBuf buffer) {
        return new ProfileCard(buffer.m_130136_(40), buffer.m_130136_(40), buffer.m_130136_(40), buffer.m_130136_(48), buffer.m_130136_(40));
    }

    boolean decorated() { return !equals(EMPTY); }

    void draw(GuiGraphics g, Font font, String name, int x, int y, int width, int height) {
        int base = background.equals("bg_shift") ? 0xff172332 : background.equals("bg_terminal") ? 0xff172520 : 0xe5161719;
        int border = frame.equals("frame_signal") ? 0xffbe7672 : frame.equals("frame_steel") ? 0xffaebdc4 : 0xff393c40;
        g.m_280509_(x, y, x + width, y + height, base);
        if (background.equals("bg_shift") || background.equals("bg_terminal")) {
            for (int line = y + 3; line < y + height; line += 4)
                g.m_280509_(x + width / 2, line, x + width - 2, line + 1, 0x19000000);
        } else CardArt.panel(g, background, x, y, width, height);
        CardArt.frame(g, frame, x, y, width, height, border);
        int textX = x + 5;
        if (!emblem.isEmpty()) {
            int size = Math.min(16, height - 6);
            if (CardArt.emblem(g, emblem, x + 4, y + (height - size) / 2, size)) textX += size + 2;
            else {
                symbol(g, textX, y + 4, emblem, border);
                textX += 12;
            }
        }
        int textRight = x + width - 4;
        if (!seal.isEmpty()) {
            int stampWidth = Math.min(62, Math.max(53, width / 3));
            int stampHeight = Math.min(20, height - 6);
            if (width < 94) stampWidth = 40;
            textRight -= stampWidth + 3;
            CardArt.seal(g, font, seal, textRight + 3, y + (height - stampHeight) / 2, stampWidth, stampHeight);
        }
        int available = Math.max(1, textRight - textX);
        int nameY = title.isEmpty() ? y + (height - 8) / 2 : y + 4;
        int nameWidth = Math.min(available, font.m_92895_(name));
        g.m_280509_(textX - 1, nameY - 1, textX + nameWidth + 1, nameY + 9, 0x96080d13);
        fit(g, font, name, textX, nameY, available, 0xfff7f7f7);
        if (!title.isEmpty() && height >= 22) {
            g.m_280509_(textX - 1, y + 12, textRight + 1, y + 21, 0xb3080d13);
            fit(g, font, title, textX, y + 13, available, 0xffe0e0e0);
        }
    }

    private static void symbol(GuiGraphics g, int x, int y, String emblem, int accent) {
        int pattern = emblem.hashCode();
        g.m_280509_(x, y + 2, x + 8, y + 6, 0xff151515);
        for (int row = 0; row < 7; row++) {
            for (int col = 0; col < 7; col++) {
                int bit = (row * 4 + Math.min(col, 6 - col)) & 31;
                if ((pattern & (1 << bit)) != 0) g.m_280509_(x + col, y + row, x + col + 1, y + row + 1, accent | 0xff000000);
            }
        }
    }

    static void fit(GuiGraphics g, Font font, String text, int x, int y, int width, int color) {
        float size = Math.min(1, Math.max(1, width) / (float) Math.max(1, font.m_92895_(text)));
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_85837_(x, y, 0);
        pose.m_85841_(size, size, 1);
        g.m_280056_(font, text, 0, 0, color, false);
        pose.m_85849_();
    }

    String labeled(String name) { return title.isEmpty() ? name : name + "\n" + title; }

    static void room(GuiGraphics g, Font font, String label, String action, String theme,
                     int x, int y, int width, boolean hot) {
        int base = theme.equals("room_quarantine") ? 0xff3d2324 : theme.equals("room_night") ? 0xff1d2837 : 0xff202325;
        g.m_280509_(x, y, x + width, y + 33, base);
        CardArt.panel(g, theme, x, y, width, 33);
        int markColor = theme.equals("room_medical") ? 0xff163d55 : 0xffd0dce5;
        String mark = switch (theme) {
            case "room_night" -> "03:17";
            case "room_quarantine" -> "КАРАНТИН";
            case "room_shift" -> "№ 07";
            case "room_freight" -> "C-042";
            case "room_lower" -> "B‑01";
            case "room_blind" -> "CAM 04";
            default -> "";
        };
        int markWidth = mark.isEmpty() ? 0 : Math.min(width / 3, font.m_92895_(mark) + 3);
        int labelWidth = width - 12 - markWidth;
        g.m_280509_(x + 3, y + 3, x + 8 + labelWidth, y + 13, 0xe50b1016);
        fit(g, font, label, x + 5, y + 4, labelWidth, 0xfff5f8fc);
        if (!mark.isEmpty()) {
            int markX = x + width - 4 - markWidth;
            g.m_280509_(markX - 1, y + 3, x + width - 3, y + 13, 0xcf0d131a);
            fit(g, font, mark, markX, y + 4, markWidth - 1, 0xffc0c6c9);
        }
        int buttonWidth = Math.min(width - 10, font.m_92895_(action) + 13);
        int buttonColor = hot ? 0xff405459 : 0xff15191d;
        g.m_280509_(x + 4, y + 15, x + 4 + buttonWidth, y + 30, buttonColor);
        g.m_280509_(x + 4, y + 29, x + 4 + buttonWidth, y + 30, hot ? 0xffe7f6fc : 0xff829099);
        fit(g, font, action, x + 10, y + 19, buttonWidth - 12, 0xfff5f8fc);
        if (action.equals("Наблюдать") && width - buttonWidth >= 74) {
            g.m_280509_(x + buttonWidth + 8, y + 17, x + buttonWidth + 72, y + 28, 0xc715191d);
            fit(g, font, "Идёт раунд", x + buttonWidth + 10, y + 19, 60, 0xfff0f3f5);
        }
        if (hot) g.m_280509_(x, y, x + 1, y + 33, markColor);
    }
}
