package lockdown;

import net.minecraft.client.Minecraft;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import net.ltxprogrammer.changed.init.ChangedAbilities;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.resources.ResourceLocation;
import net.ltxprogrammer.changed.client.ChangedOverlays;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.effect.MobEffects;
import lockdown.mixin.ChatScreenAccessor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
public final class RoundHud {
    private static final int MARGIN = 6;
    private static final int SLOT = 20;
    private static final int SKILL_STEP = SLOT + 4;
    private static final int SKILL_ROW = SLOT + 11;
    private static final int RIGHT_MOUSE_BUTTON = 1;
    private static int selected;
    private static long nextLocalJump;
    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();
    private static final int WHITE = 0xfff1f1f1;

    private RoundHud() {}

    @Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(), "round", (gui, graphics, partialTick, width, height) ->
                    render(graphics, width, height));
        }
    }

    @SubscribeEvent
    public static void hideVanilla(RenderGuiOverlayEvent.Pre event) {
        var health = HealthSync.clientHealth();
        var id = event.getOverlay().id();
        if (health.noHunger() && id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())) {
            event.setCanceled(true);
            return;
        }
        if (HealthSync.clientProfile().enabled() && id.equals(VanillaGuiOverlay.HOTBAR.id())) {
            event.setCanceled(true);
            return;
        }
        if (HealthSync.clientProfile().enabled() && id.equals(ChangedOverlays.DANGER_OVERLAY)) {
            event.setCanceled(true);
            return;
        }
        if (id.equals(VanillaGuiOverlay.CHAT_PANEL.id()) && HealthSync.lobby.phase() != Lockdown.Phase.LOBBY) {
            event.setCanceled(true);
            return;
        }
        if (health.maximum() <= 0) return;
        if (id.equals(ChangedOverlays.ABILITY_OVERLAY)) {
            event.setCanceled(true);
            return;
        }
        if (id.equals(ChangedOverlays.GRABBED_OVERLAY)) {
            var client = Minecraft.m_91087_();
            if (!(client.f_91065_ instanceof ForgeGui gui)) return;
            var graphics = event.getGuiGraphics();
            var pose = graphics.m_280168_();
            pose.m_85836_();
            try {
                pose.m_252880_(0, -46, 0);
                event.getOverlay().overlay().render(gui, graphics, event.getPartialTick(),
                        event.getWindow().m_85445_(), event.getWindow().m_85446_());
            } finally {
                pose.m_85849_();
            }
            event.setCanceled(true);
            return;
        }
        if (id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
                || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        HealthSync.clearClient();
        selected = 0;
        GeneratorDisplay.reset();
        nextLocalJump = 0;
    }

    @SubscribeEvent
    public static void openProfile(ScreenEvent.Opening event) {
        if (HealthSync.lobby.phase() != Lockdown.Phase.LOBBY && event.getNewScreen() instanceof ChatScreen chat
                && !((ChatScreenAccessor) chat).lockdown$initialInput().startsWith("/")) {
            event.setCanceled(true);
            return;
        }
        if (!HealthSync.clientProfile().enabled()) return;
        var client = Minecraft.m_91087_();
        if (event.getNewScreen() instanceof net.minecraft.client.gui.screens.DeathScreen
                && HealthSync.lobby.phase() != Lockdown.Phase.LOBBY) {
            event.setNewScreen(new RoundDeathScreen());
        } else if (event.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen chest
                && !(chest instanceof PuddleScreen) && client.f_91074_ != null
                && chest.m_96636_().getString().equals(LootPuddle.TITLE)) {
            event.setNewScreen(new PuddleScreen(chest.m_6262_(), client.f_91074_.m_150109_(), chest.m_96636_()));
        } else if ((event.getNewScreen() instanceof InventoryScreen || event.getNewScreen() instanceof CreativeModeInventoryScreen)) {
            event.setNewScreen(new ProfileScreen());
        }
    }

    @SubscribeEvent
    public static void scrollHotbar(InputEvent.MouseScrollingEvent event) {
        var client = Minecraft.m_91087_();
        if (!HealthSync.clientProfile().enabled() || client.f_91074_ == null || client.f_91080_ != null
                || client.f_91074_.m_5833_() || event.getScrollDelta() == 0) return;
        var inventory = client.f_91074_.m_150109_();
        int slot = Math.min(inventory.f_35977_, Lockdown.HOTBAR_SLOTS - 1);
        inventory.f_35977_ = Math.floorMod(slot + (event.getScrollDelta() > 0 ? -1 : 1), Lockdown.HOTBAR_SLOTS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void restrictKeys(TickEvent.ClientTickEvent event) {
        var client = Minecraft.m_91087_();
        var player = client.f_91074_;
        if (player == null || !HealthSync.clientProfile().enabled()) return;
        if (event.phase == TickEvent.Phase.START) {
            var hotbarKeys = client.f_91066_.f_92056_;
            for (int i = Lockdown.HOTBAR_SLOTS; i < hotbarKeys.length; i++) {
                while (hotbarKeys[i].m_90859_()) {
                    // Ignore presses for slots outside the five-slot hotbar.
                }
            }
            return;
        }
        GeneratorDisplay.input(client);
        DeviceDisplay.input(client);
        var stamina = HealthSync.clientStamina();
        if ((stamina.locked() || HealthSync.clientLunging()) && player.m_20142_()) player.m_6858_(false);
        if (stamina.stumbling()) player.m_20124_(net.minecraft.world.entity.Pose.SWIMMING);
        var inventory = player.m_150109_();
        if (inventory.f_35977_ >= Lockdown.HOTBAR_SLOTS) inventory.f_35977_ = selected;
        else selected = inventory.f_35977_;
    }

    @SubscribeEvent
    public static void limitMovement(net.minecraftforge.client.event.MovementInputUpdateEvent event) {
        if (event.getEntity() != Minecraft.m_91087_().f_91074_) return;
        var stamina = HealthSync.clientStamina();
        var input = event.getInput();
        if (HealthSync.clientGenerator().repairing()) input.f_108572_ = false;
        if (stamina.maximum() > 0) {
            if (!stamina.jumpReady() || event.getEntity().m_9236_().m_46467_() < nextLocalJump) input.f_108572_ = false;
        } else {
            nextLocalJump = 0;
        }
        if (HealthSync.clientGenerator().repairing() || HealthSync.clientDevice().active() || HealthSync.clientProfile().hunterWait() > 0 || HealthSync.clientLunging() || stamina.abilitiesLocked() || stamina.stumbling()
                || (stamina.maximum() > 0 && RoundStatus.stunned(event.getEntity()))) {
            input.f_108566_ = 0;
            input.f_108567_ = 0;
            input.f_108572_ = false;
        }
    }

    @SubscribeEvent
    public static void recordLocalJump(net.minecraftforge.event.entity.living.LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() == Minecraft.m_91087_().f_91074_ && HealthSync.clientStamina().maximum() > 0) {
            nextLocalJump = event.getEntity().m_9236_().m_46467_() + 20;
        }
    }

    @SubscribeEvent
    public static void blockInvalidAttack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        var client = Minecraft.m_91087_();
        boolean aimingAtItem = client.f_91077_ instanceof EntityHitResult hit && hit.m_82443_() instanceof ItemEntity;
        boolean hunter = HealthSync.clientHealth().maximum() > 0
                && HealthSync.clientProfile().team().equals("Образец");
        if (!aimingAtItem && !hunter) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void handleLootClick(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().f_46443_ && event.getTarget() instanceof ItemEntity item && isManualLoot(item)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    private static boolean isManualLoot(ItemEntity item) {
        return HealthSync.clientHealth().maximum() > 0
                || HealthSync.lobby.editing() && item instanceof FloorLoot;
    }

    private static void renderLootHint(Minecraft client, GuiGraphics graphics, int width, int height) {
        if (client.f_91080_ != null || client.f_91074_.m_5833_()
                || !(client.f_91077_ instanceof EntityHitResult hit) || !(hit.m_82443_() instanceof ItemEntity item)
                || !isManualLoot(item) || !item.m_6084_()) return;
        ItemStack stack = item.m_32055_();
        if (stack.m_41619_()) return;

        var font = client.f_91062_;
        String name = font.m_92834_(stack.m_41786_().getString(), width - 18);
        String hint = client.f_91066_.f_92095_.m_90830_(RIGHT_MOUSE_BUTTON)
                ? "ПКМ — подобрать" : client.f_91066_.f_92095_.m_90863_().getString() + " — подобрать";
        int nameWidth = font.m_92895_(name);
        int hintWidth = font.m_92895_(hint);
        int x = width / 2;
        int y = height / 2 + 11;
        int boxWidth = Math.max(nameWidth, hintWidth) + 10;
        int left = x - boxWidth / 2;
        graphics.m_280509_(left, y, left + boxWidth, y + 24, 0x88000000);
        graphics.m_280488_(font, name, x - nameWidth / 2, y + 3, WHITE);
        graphics.m_280488_(font, hint, x - hintWidth / 2, y + 13, 0xffbdbdbd);
    }

    @SubscribeEvent
    public static void hideName(RenderNameTagEvent event) {
        if (StalkerVisual.opacity(event.getEntity()) < 1.0F) event.setResult(Event.Result.DENY);
    }

    private static int healthTop(int width, int height, HealthSync.HudHealth health) {
        int barWidth = 19 + health.maximum() * 11;
        int hotbarX = Math.max(MARGIN, width - MARGIN - Lockdown.HOTBAR_SLOTS * SLOT);
        return height - MARGIN - 14 - (hotbarX < Math.max(barWidth, 72) + MARGIN + 4 ? SLOT + 3 : 0);
    }

    public static int microphonePosition(int original, int width, int height) {
        var health = HealthSync.clientHealth();
        if (health.maximum() <= 0 || !HealthSync.clientProfile().enabled()) return original;
        int rows = HealthSync.clientProfile().team().equals("Образец") ? 2 : 1;
        return healthTop(width, height, health) - rows * SKILL_ROW - 6 - height;
    }

    private static void render(GuiGraphics graphics, int width, int height) {
        Minecraft client = Minecraft.m_91087_();
        var player = client.f_91074_;
        var health = HealthSync.clientHealth();
        var profile = HealthSync.clientProfile();
        if (player == null || client.f_91066_.f_92062_) return;
        if (HealthSync.lobby.editing()) {
            String key = LobbyClient.MENU.m_90863_().getString();
            String hint = "Строительство · " + key + " — в лобби";
            if (MapTools.isToolkit(player.m_21205_())) {
                var tool = MapTools.selected(player.m_21205_());
                hint += tool == null ? " · ПКМ в воздухе — инструменты" : " · " + tool.label + " · ПКМ в воздухе — сменить";
            }
            hint = client.f_91062_.m_92834_(hint, width - MARGIN * 2);
            graphics.m_280509_(MARGIN - 2, MARGIN, MARGIN + client.f_91062_.m_92895_(hint) + 2, MARGIN + 13, 0x66000000);
            graphics.m_280488_(client.f_91062_, hint, MARGIN, MARGIN + 2, WHITE);
            if (!MapTools.isTool(player.m_21205_())) renderLootHint(client, graphics, width, height);
            return;
        }
        if (!profile.enabled()) return;

        int closest = HealthSync.clientHunter().closest();
        boolean showGenerators = profile.generators() >= 0 && health.maximum() > 0;
        int statusY = MARGIN + (profile.seconds() >= 0 ? 17 : 0)
                + (closest >= 0 || showGenerators || profile.hunterWait() > 0 ? 17 : 0);
        String points = HealthSync.pointNotice();
        if (!points.isEmpty()) {
            int x = width - MARGIN - client.f_91062_.m_92895_(points);
            graphics.m_280509_(x - 5, statusY, width - MARGIN + 4, statusY + 14, 0x66000000);
            graphics.m_280488_(client.f_91062_, points, x, statusY + 3, WHITE);
            statusY += 17;
        }
        if (health.maximum() > 0) {
            renderStatus(client, graphics, width, height, statusY);
            if (showGenerators) renderExits(client, graphics, width, height, statusY + 17);
        }

        if (profile.seconds() >= 0) {
            String time = String.format(Locale.ROOT, "%02d:%02d", profile.seconds() / 60, profile.seconds() % 60);
            int x = width - MARGIN - client.f_91062_.m_92895_(time);
            graphics.m_280509_(x - 5, MARGIN, width - MARGIN + 4, MARGIN + 14, 0x66000000);
            graphics.m_280488_(client.f_91062_, time, x, MARGIN + 3, WHITE);
        }

        if (closest >= 0 || showGenerators || profile.hunterWait() > 0) {
            String distance = profile.hunterWait() > 0 ? "До выхода охотника · " + profile.hunterWait() + " с" : showGenerators ? (profile.generators() >= profile.generatorGoal()
                    ? "Питание восстановлено" : "Генераторы · " + profile.generators() + "/" + profile.generatorGoal())
                    : "До выжившего: " + closest + " м";
            int x = width - MARGIN - client.f_91062_.m_92895_(distance);
            int y = MARGIN + (profile.seconds() >= 0 ? 17 : 0);
            graphics.m_280509_(x - 5, y, width - MARGIN + 4, y + 14, 0x66000000);
            graphics.m_280488_(client.f_91062_, distance, x, y + 3, WHITE);
        }

        if (HealthSync.lobby.joined() && (HealthSync.lobby.phase() == Lockdown.Phase.LOBBY
                || HealthSync.lobby.phase() == Lockdown.Phase.COUNTDOWN)) return;

        int hotbarX = Math.max(MARGIN, width - MARGIN - Lockdown.HOTBAR_SLOTS * SLOT);
        if (health.maximum() > 0) {
            int segmentWidth = 9;
            int segmentGap = 2;
            int barWidth = 19 + health.maximum() * (segmentWidth + segmentGap);
            int y = healthTop(width, height, health);
            int staminaWidth = 72;

            renderAbility(client, graphics, profile, MARGIN - 2, y - 23);
            graphics.m_280509_(MARGIN - 2, y, MARGIN + barWidth, y + 14, 0x66000000);
            graphics.m_280509_(MARGIN + 3, y + 3, MARGIN + 6, y + 11, WHITE);
            graphics.m_280509_(MARGIN, y + 6, MARGIN + 9, y + 8, WHITE);
            for (int i = 0; i < health.maximum(); i++) {
                int x = MARGIN + 16 + i * (segmentWidth + segmentGap);
                boolean unstable = i < health.current() && i >= health.current()-health.unstable();
                int ink = i >= health.current() ? 0xff454545 : health.shield() > 0 && i == health.current() - 1 ? 0xff858585 : unstable ? 0xffababab : WHITE;
                graphics.m_280509_(x, y + 6, x + segmentWidth, y + 9, ink);
                if (unstable) {
                    graphics.m_280509_(x+5,y+6,x+6,y+7,0xff454545);
                    graphics.m_280509_(x+4,y+7,x+5,y+8,0xff3f454a);
                    graphics.m_280509_(x+5,y+8,x+6,y+9,0xff3f454a);
                }
            }
            renderStamina(client, graphics, MARGIN - 2, y + 15, staminaWidth);
            renderCombatLabels(client,graphics);
        }

        if (player.m_5833_()) return;
        if (HealthSync.clientDevice().active()) DeviceDisplay.render(client, graphics, width, height);
        else GeneratorDisplay.render(client, graphics, width, height);
        renderLootHint(client, graphics, width, height);
        int hotbarY = height - MARGIN - SLOT;
        var inventory = player.m_150109_();
        for (int slot = 0; slot < Lockdown.HOTBAR_SLOTS; slot++) {
            drawSlot(client, graphics, inventory.m_8020_(slot), hotbarX + slot * SLOT, hotbarY, slot == inventory.f_35977_);
        }
    }

    private static void renderExits(Minecraft client, GuiGraphics graphics, int width, int height, int y) {
        var exits = HealthSync.clientExits();
        if (exits.isEmpty()) return;
        int bottom = HealthSync.clientGenerator().repairing() || HealthSync.clientDevice().active()
                ? height / 2 - 36 : height - 58;
        if (y + 14 > bottom) return;
        String key = client.f_91066_.f_92092_.m_90863_().getString();
        exitLine(client, graphics, width, y, key + " · Требования выходов", 0xffbfbfbf);
        y += 15;
        for (var exit : exits) {
            if (!exit.ready()) continue;
            if (y + 14 > bottom) return;
            exitLine(client, graphics, width, y, exit.name() + " · " + exit.state(), WHITE);
            y += 15;
        }
        for (var exit : exits) {
            if (!exit.near() || exit.ready()) continue;
            if (y + 14 > bottom) break;
            exitLine(client, graphics, width, y, exit.name() + " · " + exit.state(), WHITE);
            y += 15;
            for (var requirement : exit.requirements()) {
                if (y + 14 > bottom) break;
                exitLine(client, graphics, width, y, requirement.text(), requirement.done() ? WHITE : 0xffbfbfbf);
                y += 15;
            }
        }

    }

    private static void exitLine(Minecraft client, GuiGraphics graphics, int width, int y, String label, int color) {
        String text = client.f_91062_.m_92834_(label, width - MARGIN * 2);
        int x = width - MARGIN - client.f_91062_.m_92895_(text);
        graphics.m_280509_(x - 5, y, width - MARGIN + 4, y + 14, 0x66000000);
        graphics.m_280488_(client.f_91062_, text, x, y + 3, color);
    }

    private static void renderCombatLabels(Minecraft client, GuiGraphics graphics) {
        var state = HealthSync.clientCombat();
        int y = MARGIN;
        if (state.concussion() > 0) {
            String name = switch (state.concussion()) {
                case 1 -> "Контузия I"; case 2 -> "Контузия II"; case 3 -> "Контузия III"; default -> "Нокаут";
            };
            combatLabel(client,graphics,y,name+" · "+state.concussionSeconds()+" с",WHITE);
            y += 14;
        }
        if (state.mobilized() > 0) {
            combatLabel(client,graphics,y,"Мобилизирующий стимулятор · "+state.mobilized()+" с",WHITE);
            y += 14;
        } else if (state.intoxicated() > 0) {
            combatLabel(client,graphics,y,"Интоксикация · "+state.intoxicated()+" с",WHITE);
            y += 14;
        }
        if (state.batonSeconds() > 0) {
            combatLabel(client,graphics,y,"Дубинка · "+state.batonHits()+"/4 · "+state.batonSeconds()+" с",WHITE);
            y += 14;
        }
        if (state.duty()) {
            combatLabel(client,graphics,y,"Долг",0xffa5d7ed);
            y += 14;
        }
        if (state.immunity() > 0) {
            combatLabel(client,graphics,y,"Защита после удара · "+state.immunity()+" с",WHITE);
            y += 14;
        }
        if (state.inverted()) {
            combatLabel(client,graphics,y,"Управление инвертировано",WHITE);
            y += 14;
        }
        if (state.crawling()) combatLabel(client,graphics,y,"Ползание · "+LobbyClient.CRAWL.m_90863_().getString(),WHITE);
    }

    private static void combatLabel(Minecraft client,GuiGraphics graphics,int y,String label,int color) {
        graphics.m_280509_(MARGIN-2,y,MARGIN+client.f_91062_.m_92895_(label)+2,y+12,0x77000000);
        graphics.m_280488_(client.f_91062_,label,MARGIN,y+2,color);
    }

    private static void renderStatus(Minecraft client, GuiGraphics graphics, int width, int height, int y) {
        var player = client.f_91074_;
        var slow = player.m_21124_(MobEffects.f_19597_);
        var stamina = HealthSync.clientStamina();
        boolean fatigueSlow = HealthSync.clientProfile().team().equals("Выживший") && stamina.fatigue() >= 36;
        if (slow == null && !fatigueSlow) return;
        boolean stunned = RoundStatus.stunned(player);
        int color = WHITE;
        int intensity = stunned ? 0x70000000 : 0x40000000;
        int edge = Math.max(4, Math.min(18, Math.min(width, height) / 22));
        graphics.m_280509_(0, 0, width, 2, intensity);
        graphics.m_280509_(0, height - 2, width, height, intensity);
        graphics.m_280509_(0, 2, 2, height - 2, intensity);
        graphics.m_280509_(width - 2, 2, width, height - 2, intensity);
        int soft = (intensity & 0x00ffffff) | 0x15000000;
        graphics.m_280509_(0, 2, width, edge, soft);
        graphics.m_280509_(0, height - edge, width, height - 2, soft);
        graphics.m_280509_(2, edge, edge, height - edge, soft);
        graphics.m_280509_(width - edge, edge, width - 2, height - edge, soft);

        String label = stunned ? "Оглушение" : "Замедление";
        if (slow != null && slow.m_19557_() > 0) label += " · " + (slow.m_19557_() + 19) / 20 + " с";
        int x = width - MARGIN - client.f_91062_.m_92895_(label);
        graphics.m_280509_(x - 5, y, width - MARGIN + 4, y + 14, 0x88000000);
        graphics.m_280488_(client.f_91062_, label, x, y + 3, color);
    }

    private static void renderStamina(Minecraft client, GuiGraphics graphics, int x, int y, int width) {
        var stamina = HealthSync.clientStamina();
        if (stamina.maximum() == 0) return;
        int reserve = width * stamina.remaining() / stamina.maximum();
        int fatigue = width * stamina.fatigue() / Stamina.MAX_FATIGUE;
        graphics.m_280509_(x, y + 2, x + width, y + 6, 0x8c303030);
        graphics.m_280509_(x, y + 2, x + reserve, y + 6, stamina.locked() ? 0xff555555 : 0xff969696);
        if (fatigue > 0) {
            graphics.m_280509_(x, y, x + fatigue, y + 2,
                    stamina.fatigue() == Stamina.MAX_FATIGUE ? 0xffacacac : 0xff696969);
        }
        if (stamina.adrenaline() > 0) {
            graphics.m_280056_(client.f_91062_, stamina.adrenaline() == 2 ? "↑×2" : "↑",
                    x + width + 4, y - 2, WHITE, false);
        }
    }

    private static void renderAbility(Minecraft client, GuiGraphics graphics, HealthSync.Profile profile, int x, int y) {
        if (profile.icon().isEmpty()) return;
        var variant = ProcessTransfur.getPlayerTransfurVariant(client.f_91074_);
        var grab = ChangedAbilities.GRAB_ENTITY_ABILITY.get();
        int cooldown = profile.cooldown();
        var binding = LobbyClient.SURVIVOR_ABILITY;
        if (variant != null && variant.getAbilityInstance(grab) != null) {
            var strike = HunterAbility.get(HunterAbility.Skill.STRIKE);
            var scent = HunterAbility.get(HunterAbility.Skill.SCENT);
            var passage = HunterAbility.get(HunterAbility.Skill.PASSAGE);
            var selected = variant.selectedAbility;
            var hud = HealthSync.clientHunter();
            int upper = y - SKILL_ROW;
            int offset = SKILL_STEP / 2;
            drawAbilitySlot(client, graphics, profile.icon(), LobbyClient.SURVIVOR_ABILITY, x, upper, cooldown,
                    selected != grab && selected != strike && selected != scent && selected != passage);
            drawAbilitySlot(client, graphics, "hunter_grab", LobbyClient.HUNTER_GRAB, x + SKILL_STEP, upper,
                    hud.grab(), selected == grab);
            drawAbilitySlot(client, graphics, "hunter_strike", LobbyClient.HUNTER_STRIKE, x + 2 * SKILL_STEP, upper,
                    hud.strike(), selected == strike);
            drawAbilitySlot(client, graphics, "hunter_scent", LobbyClient.HUNTER_SCENT, x + offset, y,
                    hud.scent(), selected == scent);
            drawAbilitySlot(client, graphics, "hunter_passage", LobbyClient.HUNTER_PASSAGE, x + SKILL_STEP + offset, y,
                    hud.passage(), selected == passage);
            if (RoundStatus.stunned(client.f_91074_) || HealthSync.clientStamina().abilitiesLocked()) {
                String hint = RoundStatus.stunned(client.f_91074_) ? "Оглушение" : "Отдышка";
                graphics.m_280488_(client.f_91062_, hint, x + 3 * SKILL_STEP, y + 6, WHITE);
            }
            return;
        } else {
            drawAbilityIcon(client, graphics, profile.icon(), x, y, true);
        }

        int textX = x + SKILL_STEP + 1;
        String key = binding.m_90863_().getString();
        String hint = RoundStatus.stunned(client.f_91074_) ? "Оглушение"
                : HealthSync.clientStamina().abilitiesLocked() ? "Отдышка"
                : cooldown > 0 ? cooldown + " с" : key;
        graphics.m_280488_(client.f_91062_, hint, textX, y + 6, WHITE);
    }

    private static void drawAbilitySlot(Minecraft client, GuiGraphics graphics, String texture,
            net.minecraft.client.KeyMapping binding, int x, int y, int cooldown, boolean selected) {
        drawAbilityIcon(client, graphics, texture, x, y, selected);
        String label = switch (binding.m_90865_()) {
            case "key.mouse.left" -> "ЛКМ";
            case "key.mouse.right" -> "ПКМ";
            case "key.mouse.middle" -> "СКМ";
            default -> binding.m_90863_().getString();
        };
        label = client.f_91062_.m_92834_(label, SLOT + 2);
        int labelWidth = client.f_91062_.m_92895_(label);
        graphics.m_280488_(client.f_91062_, label, x + (SLOT - labelWidth) / 2, y - 10, WHITE);
        if (cooldown > 0) {
            graphics.m_280509_(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x98000000);
            String seconds = Integer.toString(cooldown);
            graphics.m_280488_(client.f_91062_, seconds, x + (SLOT - client.f_91062_.m_92895_(seconds)) / 2, y + 6, WHITE);
        }
    }

    private static void drawAbilityIcon(Minecraft client, GuiGraphics graphics, String id, int x, int y, boolean selected) {
        drawSlot(client, graphics, ItemStack.f_41583_, x, y, selected);
        var texture = ICONS.computeIfAbsent(id, name -> new ResourceLocation("lockdown", "textures/ability/" + name + ".png"));
        graphics.m_280163_(texture, x + 2, y + 2, 0, 0, 16, 16, 16, 16);
    }

    private static void drawSlot(Minecraft client, GuiGraphics graphics, ItemStack stack, int x, int y, boolean selected) {
        graphics.m_280509_(x, y, x + SLOT, y + SLOT, selected ? WHITE : 0x7f343434);
        graphics.m_280509_(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, selected ? 0xff202020 : 0xbc090909);
        if (!stack.m_41619_()) {
            graphics.m_280480_(stack, x + 2, y + 2);
            graphics.m_280370_(client.f_91062_, stack, x + 2, y + 2);
        }
    }
}
