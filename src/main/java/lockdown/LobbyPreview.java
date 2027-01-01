package lockdown;

import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.ltxprogrammer.changed.init.ChangedRegistry;
import static lockdown.LobbyTransition.*;

final class LobbyPreview {
    private final java.util.Map<String, LivingEntity> models = new java.util.HashMap<>();
    private final EnumMap<Lockdown.Role, Long> bans = new EnumMap<>(Lockdown.Role.class);
    private Lockdown.Role role;
    private long started, selectedAt;
    private float health, stamina;
    private long hoveredAt;

    void select(Lockdown.Role next, boolean selected) {
        if (next != role) {
            role = next;
            started = now();
            hoveredAt = started;
        }
        if (selected) selectedAt = now();
    }

    void banned(Lockdown.Role changed) {
        bans.put(changed, now());
    }

    void stripe(GuiGraphics g, Lockdown.Role value, boolean banned, int x, int y, int width, int height) {
        float amount = ease(now() - bans.getOrDefault(value, 0L), 240);
        if (!banned) amount = 1 - amount;
        if (amount <= 0) return;
        g.m_280509_(x + 1, y + 1, x + width - 1, y + height - 1, 0x66000000);
        for (int i = 0; i < (width - 2) * amount; i++) {
            int row = y + height - 2 - i * (height - 3) / (width - 2);
            g.m_280509_(x + 1 + i, row, x + 2 + i, row + 1, 0xff939393);
        }
    }

    private LivingEntity model(Lockdown.Role role) {
        if (!role.hunter) return humanModel();
        return model(HunterSkins.form(role, HealthSync.lobby.stats(), role.defaultForm()));
    }

    private LivingEntity model(String id) {
        var client = Minecraft.m_91087_();
        if (client.f_91073_ == null) return null;
        return models.computeIfAbsent(id, key -> {
            var form = ChangedRegistry.TRANSFUR_VARIANT.getValue(new ResourceLocation(key));
            return form == null ? null : form.ctor.get().m_20615_(client.f_91073_);
        });
    }

    private RemotePlayer previewPlayer;

    RemotePlayer humanModel() {
        var client = Minecraft.m_91087_();
        var local = client.f_91074_;
        if (local == null || client.f_91073_ == null) return null;
        if (previewPlayer == null || previewPlayer.m_9236_() != client.f_91073_
                || !previewPlayer.m_36316_().equals(local.m_36316_())) {
            previewPlayer = new RemotePlayer(client.f_91073_, local.m_36316_()) {
                // The shared profile supplies the skin, but the menu model must stay fully visible in spectator mode.
                @Override
                public boolean m_5833_() {
                    return false;
                }
            };
        }
        return previewPlayer;
    }

    void dossier(GuiGraphics g, Lockdown.Role role, String form, int x, int y, int size, float yaw, boolean posed) {
        if (Minecraft.m_91087_().f_91074_ == null) {
            String key = (posed ? "pose_" : "") + role.id();
            if (role.hunter && !posed) key = formKey(form);
            portrait(g, key, x, y, size, yaw);
            return;
        }
        var entity = role.hunter ? model(form) : humanModel();
        if (entity == null) return;
        var item = switch (role) {
            case LAB_ASSISTANT -> net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", "glass_bottle"));
            case GUARD -> RoundItems.BATON.get();
            case MEDIC -> RoundItems.MEDIC_SYRINGE.get();
            default -> null;
        };
        entity.m_21008_(InteractionHand.MAIN_HAND, posed && item != null ? new ItemStack(item) : ItemStack.f_41583_);
        entity.m_20124_(posed && role != Lockdown.Role.GUARD ? Pose.CROUCHING : Pose.STANDING);
        ProfilePose.begin(entity, posed ? role : null);
        try {
            drawModel(g, entity, x, y, size, yaw, posed ? role == Lockdown.Role.LAB_ASSISTANT ? 25 : -9 : 0);
        } finally {
            ProfilePose.end();
        }
    }

    void skin(GuiGraphics g, String id, int x, int y, int size, float yaw) {
        if (Minecraft.m_91087_().f_91073_ == null) {
            portrait(g, formKey(id), x, y, size, yaw);
            return;
        }
        drawModel(g, model(id), x, y, size, yaw, 0);
    }

    private static String formKey(String form) {
        for (var skin : HunterSkins.ALL) if (skin.form().equals(form)) return "skin_" + skin.id();
        for (var role : Lockdown.Role.values()) if (role.hunter && role.defaultForm().equals(form)) return role.id();
        return "mimic";
    }

    private static void portrait(GuiGraphics g, String key, int x, int y, int size, float yaw) {
        int frame = Math.floorMod(Math.round(yaw / 30), 12);
        int side = Math.round(size * 160f / 52);
        var image = new ResourceLocation("lockdown", "textures/preview/" + key + ".png");
        g.m_280411_(image, x - side / 2, y - Math.round(side * .875f), side, side,
                frame % 4 * 160, frame / 4 * 160, 160, 160, 640, 480);
    }

    private void drawModel(GuiGraphics g, LivingEntity entity, int x, int y, int size, float yaw, float pitch) {
        if (entity == null) return;
        yaw += 180;
        entity.f_20883_ = entity.f_20884_ = entity.f_20885_ = entity.f_20886_ = yaw;
        entity.m_146922_(yaw);
        entity.m_146926_(pitch);
        var rotation = new org.joml.Quaternionf().rotateZ((float) Math.PI);
        InventoryScreen.m_280432_(g, x, y, size, rotation, null, entity);
    }

    void portrait(GuiGraphics g, Lockdown.Role target, int x, int y, int size, boolean preview, boolean banned) {
        var player = model(target);
        if (player == null) return;
        long age = now() - started;
        float rotation = 1 - ease(now() - selectedAt, 350);
        float angle = preview ? 0 : 42 * rotation * ease(now() - hoveredAt, 210);
        float bob = preview ? (float) Math.sin(age / 280.0) * 2 : 0;
        if (preview && target == Lockdown.Role.MIMIC && age % 3600 > 1850) {
            player = humanModel();
            if (player == null) return;
        }
        if (player == previewPlayer) {
            player.m_21008_(InteractionHand.MAIN_HAND, ItemStack.f_41583_);
            player.m_20124_(Pose.STANDING);
        }
        if (banned) g.m_280246_(.35f, .35f, .35f, 1);
        InventoryScreen.m_274545_(g, x, y + (int) bob, size, angle, 0, player);
        g.m_280246_(1, 1, 1, 1);

    }

    void classes(GuiGraphics g, LobbyProtocol.State state, int x, int y, int width, int height, int mx, int my,
                 int screenWidth, int screenHeight, boolean showSkills) {
        if (role == null || !state.rules().allows(role) || height < 40) return;
        var font = Minecraft.m_91087_().f_91062_;
        var entries = showSkills ? ClassGuide.entries(role, state.enabled(LobbyProtocol.Modifier.FAST_ABILITIES), state.rules().pace())
                : java.util.List.<ClassGuide.Entry>of();
        int maxIcons = Math.max((int) entries.stream().filter(entry -> !entry.passive()).count(),
                (int) entries.stream().filter(ClassGuide.Entry::passive).count());
        int skillWidth = Math.max(100, 58 + maxIcons * 16);
        int size = Math.min(37, Math.min((height - 5) / 2, (width - skillWidth - 12) / 2));
        int start = x + 6;
        int end = x + width;
        g.m_280509_(x, y, end, y + height, 0x99000000);
        boolean banned = state.banned(role);
        if (size >= 19) {
            portrait(g, role, x + size, y + height - 4, size, true, banned);
            if (banned) stripe(g, role, true, x, y, size * 2, height);
            start = x + size * 2 + 8;
        }
        g.m_280056_(font, font.m_92834_(role.label, end - start - 4), start, y + 3, LobbyScreen.LIGHT, false);
        float t = ease(now() - started, 350);
        int hp = role.maxHealth() + (!role.hunter && state.enabled(LobbyProtocol.Modifier.EXTRA_HEALTH) ? 1 : 0);
        int max = role.hunter ? 110 : 100;
        float bars = health + (hp - health) * t;
        float energy = stamina + (max - stamina) * t;
        if (t >= 1) {
            health = hp;
            stamina = max;
        }
        int segments = Math.min(10, (end - start) / 10);
        for (int i = 0; i < segments; i++) {
            int px = start + i * 10;
            g.m_280509_(px, y + 14, px + 8, y + 17, 0xff323232);
            int fill = Math.round(Math.min(1, Math.max(0, bars - i)) * 8);
            boolean gray = role == Lockdown.Role.GUARD && i == 0 || role == Lockdown.Role.CURSED && i == hp - 1;
            if (fill > 0) g.m_280509_(px, y + 14, px + fill, y + 17, gray ? 0xff888888 : 0xffffffff);
        }
        if (role != Lockdown.Role.GUARD) {
            for (int i = 0; i < role.protection() && hp + i < segments; i++) {
                int shield = start + (hp + i) * 10;
                g.m_280509_(shield, y + 14, shield + 8, y + 17, 0xff888888);
            }
        }
        g.m_280509_(start, y + 20, start + segments * 10, y + 22, 0xff292929);
        g.m_280509_(start, y + 20, start + Math.round(segments * 10 * energy / 110), y + 22, 0xff999999);
        if (showSkills) skills(g, entries, start, y + 25, end - start, mx, my, screenWidth, screenHeight);
    }

    void skills(GuiGraphics g, java.util.List<ClassGuide.Entry> entries, int x, int y, int width,
                int mx, int my, int screenWidth, int screenHeight) {
        var font = Minecraft.m_91087_().f_91062_;
        ClassGuide.Entry hovered = null;
        for (boolean passive : new boolean[]{false, true}) {
            var group = entries.stream().filter(entry -> entry.passive() == passive).toList();
            if (group.isEmpty()) continue;
            int row = y + (passive ? 17 : 0);
            String label = passive ? "Пассивные" : "Активные";
            int labelWidth = Math.min(56, Math.max(10, width - group.size() * 8));
            g.m_280056_(font, font.m_92834_(label, labelWidth - 3), x, row + 4, LobbyScreen.MUTED, false);
            int step = Math.min(19, (width - labelWidth) / group.size());
            if (step < 4) continue;
            int box = Math.min(14, step - 1);
            int slot = x + labelWidth;
            for (var entry : group) {
                boolean over = mx >= slot && mx < slot + box && my >= row && my < row + 15;
                if (over) hovered = entry;
                g.m_280509_(slot, row, slot + box, row + 15, over ? 0xff484848 : 0xff242424);
                var texture = new ResourceLocation("lockdown", "textures/ability/" + entry.icon() + ".png");
                int size = Math.min(12, box - 2);
                g.m_280411_(texture, slot + (box - size) / 2, row + (15 - size) / 2, size, size, 0, 0, 16, 16, 16, 16);
                slot += step;
            }
        }
        if (hovered != null) {
            int textWidth = Math.min(265, screenWidth - 20);
            var title = font.m_92923_(net.minecraft.network.chat.Component.m_237113_(hovered.title()), textWidth);
            var detail = font.m_92923_(net.minecraft.network.chat.Component.m_237113_(hovered.detail()), textWidth);
            int boxWidth = textWidth + 14;
            int boxHeight = 16 + (title.size() + detail.size()) * 11;
            int boxX = Math.max(3, Math.min(mx + 12, screenWidth - boxWidth - 3));
            int boxY = Math.max(3, Math.min(my - boxHeight - 4, screenHeight - boxHeight - 3));
            var pose = g.m_280168_();
            pose.m_85836_();
            pose.m_85837_(0, 0, 400);
            g.m_280509_(boxX, boxY, boxX + boxWidth, boxY + boxHeight, 0xf5090909);
            int lineY = boxY + 6;
            for (var line : title) {
                g.m_280649_(font, line, boxX + 7, lineY, LobbyScreen.LIGHT, false);
                lineY += 11;
            }
            lineY += 3;
            for (var line : detail) {
                g.m_280649_(font, line, boxX + 7, lineY, LobbyScreen.MUTED, false);
                lineY += 11;
            }
            pose.m_85849_();
        }
    }
}
