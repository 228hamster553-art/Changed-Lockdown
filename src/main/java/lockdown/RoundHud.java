package lockdown;

import net.minecraft.client.CameraType;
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

    private static boolean restrictView() {
        var lobby = HealthSync.lobby;
        return !lobby.editing() && (lobby.locked() || lobby.phase() != Lockdown.Phase.LOBBY);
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
        if (id.equals(VanillaGuiOverlay.PLAYER_LIST.id()) && restrictView()) {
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
            if (RoundCinematic.playing()) event.setCanceled(true);
            else event.setNewScreen(new RoundDeathScreen());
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
        if (DeviceDisplay.scrollValve(event.getScrollDelta())) {
            event.setCanceled(true);
            return;
        }
        var inventory = client.f_91074_.m_150109_();
        int slot = Math.min(inventory.f_35977_, Lockdown.HOTBAR_SLOTS - 1);
        inventory.f_35977_ = Math.floorMod(slot + (event.getScrollDelta() > 0 ? -1 : 1), Lockdown.HOTBAR_SLOTS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void restrictKeys(TickEvent.ClientTickEvent event) {
        var client = Minecraft.m_91087_();
        var player = client.f_91074_;
        if (player == null) return;
        if (event.phase == TickEvent.Phase.START && restrictView()) {
            var options = client.f_91066_;
            while (options.f_92103_.m_90859_()) {
                // Consume queued perspective changes before Minecraft handles them.
            }
            if (options.m_92176_() != CameraType.FIRST_PERSON) {
                options.m_92157_(CameraType.FIRST_PERSON);
                client.f_91063_.m_109106_(client.m_91288_());
                client.f_91060_.m_109826_();
            }
        }
        if (!HealthSync.clientProfile().enabled()) return;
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
        var hunt = HealthSync.clientHunt();
        if (!hunt.points().isEmpty()) {
            var color = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1, 1, 1), 1);
            for (var p : hunt.points()) player.m_9236_().m_7106_(color, p.f_82479_, p.f_82480_ + .08, p.f_82481_, 0, 0, 0);
        }
        if ((stamina.locked() || HealthSync.clientLunging() || hunt.locked() || hunt.noSprint()) && player.m_20142_()) player.m_6858_(false);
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
        if (HealthSync.clientHunt().locked() || HealthSync.clientGenerator().repairing() || HealthSync.clientDevice().active() || HealthSync.clientProfile().hunterWait() > 0 || HealthSync.clientLunging() || stamina.abilitiesLocked() || stamina.stumbling()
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
        if (MelodyClient.active() && (event.isAttack() || event.isUseItem())) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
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
        if (event.getLevel().f_46443_ && event.getTarget() instanceof ItemEntity && canTargetLoot()) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    public static boolean canTargetLoot() {
        var profile = HealthSync.clientProfile();
        return !HealthSync.lobby.locked()
                && (!profile.team().equals("Образец") || profile.role().equals("Мимик"));
    }

    private static void renderLootHint(Minecraft client, GuiGraphics graphics, int width, int height) {
        if (client.f_91080_ != null || client.f_91074_.m_5833_()
                || !(client.f_91077_ instanceof EntityHitResult hit) || !(hit.m_82443_() instanceof ItemEntity item)
                || !canTargetLoot() || !item.m_6084_()) return;
        ItemStack stack = item.m_32055_();
        if (stack.m_41619_()) return;

        var font = client.f_91062_;
        String name = font.m_92834_(stack.m_41786_().getString(), width - 18);
        String hint = BindingLabel.of(client.f_91066_.f_92095_) + " — подобрать";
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
        if (event.getEntity() instanceof net.minecraft.world.entity.LivingEntity subject && ProfilePose.showing(subject)
                || StalkerVisual.opacity(event.getEntity()) < 1.0F) event.setResult(Event.Result.DENY);
    }

    private static int healthTop(int width, int height, HealthSync.HudHealth health) {
        int barWidth = 19 + health.maximum() * 11;
        int hotbarX = Math.max(MARGIN, width - MARGIN - Lockdown.HOTBAR_SLOTS * SLOT);
        return height - MARGIN - 17 - (hotbarX < Math.max(barWidth, 72) + MARGIN + 4 ? SLOT + 3 : 0);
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
            String key = BindingLabel.of(LobbyClient.MENU);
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
        if (!profile.enabled()) {
            renderLootHint(client, graphics, width, height);
            return;
        }

        FacilityDisplay.render(client, graphics, width, height);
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
            boolean separateShield = health.maxShield() > 0 && !profile.icon().equals("guard");
            int extra = health.temporary() + (separateShield ? health.maxShield() : 0);
            int barWidth = 19 + (health.maximum() + extra) * (segmentWidth + segmentGap);
            int y = healthTop(width, height, health);
            int staminaWidth = Math.max(72, barWidth + 2);

            renderAbility(client, graphics, profile, MARGIN - 2, y - 23);
            graphics.m_280509_(MARGIN - 2, y, MARGIN + barWidth, y + 14, 0x66000000);
            graphics.m_280509_(MARGIN + 3, y + 3, MARGIN + 6, y + 11, WHITE);
            graphics.m_280509_(MARGIN, y + 6, MARGIN + 9, y + 8, WHITE);
            for (int i = 0; i < health.maximum(); i++) {
                int x = MARGIN + 16 + i * (segmentWidth + segmentGap);
                boolean unstable = i < health.current() && i >= health.current()-health.unstable();
                int ink = i >= health.current() ? 0xff454545 : !separateShield && health.shield() > 0 && i == health.current() - 1 ? 0xff858585 : unstable ? 0xffababab : WHITE;
                graphics.m_280509_(x, y + 6, x + segmentWidth, y + 9, ink);
                if (unstable) {
                    graphics.m_280509_(x+5,y+6,x+6,y+7,0xff454545);
                    graphics.m_280509_(x+4,y+7,x+5,y+8,0xff3f454a);
                    graphics.m_280509_(x+5,y+8,x+6,y+9,0xff3f454a);
                }
            }
            int extraX = MARGIN + 16 + health.maximum() * (segmentWidth + segmentGap);
            for (int i = 0; separateShield && i < health.maxShield(); i++) {
                graphics.m_280509_(extraX, y + 6, extraX + segmentWidth, y + 9,
                        health.shield() > i ? 0xff858585 : 0xff454545);
                extraX += segmentWidth + segmentGap;
            }
            if (health.temporary() > 0) {
                graphics.m_280509_(extraX, y + 6, extraX + segmentWidth, y + 9, 0xffababab);
                graphics.m_280509_(extraX + 5, y + 6, extraX + 6, y + 7, 0xff454545);
                graphics.m_280509_(extraX + 4, y + 7, extraX + 5, y + 8, 0xff454545);
                graphics.m_280509_(extraX + 5, y + 8, extraX + 6, y + 9, 0xff454545);
            }
            renderStamina(client, graphics, MARGIN - 2, y + 15, staminaWidth);
            renderCombatLabels(client,graphics);
        }

        if (player.m_5833_()) return;
        if (HealthSync.clientDevice().active()) DeviceDisplay.render(client, graphics, width, height);
        else GeneratorDisplay.render(client, graphics, width, height);
        if (health.maximum() > 0) drawHuntInfo(client, graphics, width, height, profile.icon());
        if (!MelodyClient.active()) renderLootHint(client, graphics, width, height);
        if (profile.icon().equals("melody") && health.maximum() > 0) MelodyClient.draw(client, graphics, width, height);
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
        String key = BindingLabel.of(client.f_91066_.f_92092_);
        exitLine(client, graphics, width, y, key + " · Требования выходов", 0xffbfbfbf);
        y += 15;
        for (var exit : exits) {
            if (!exit.ready()) continue;
            if (y + 14 > bottom) return;
            exitLine(client, graphics, width, y, exit.name() + " · " + exit.state(), WHITE);
            y += 15;
        }
        for (var exit : exits) {
            if (!exit.near() || exit.ready() && exit.requirements().stream().noneMatch(ExitStatus.Requirement::damaged)) continue;
            if (y + 14 > bottom) break;
            exitLine(client, graphics, width, y, exit.name() + " · " + exit.state(), WHITE);
            y += 15;
            for (var requirement : exit.requirements()) {
                if (y + 14 > bottom) break;
                exitLine(client, graphics, width, y, requirement.text(),
                        requirement.damaged() ? 0xffff5454 : requirement.done() ? WHITE : 0xffbfbfbf);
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
        if (state.crawling()) combatLabel(client,graphics,y,"Ползание · "+BindingLabel.of(LobbyClient.CRAWL),WHITE);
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
        graphics.m_280509_(x, y + 2, x + width, y + 8, 0xdd202020);
        graphics.m_280509_(x, y + 2, x + reserve, y + 8, stamina.locked() ? 0xff818181 : 0xffdedede);
        if (fatigue > 0) {
            graphics.m_280509_(x, y, x + fatigue, y + 2,
                    stamina.fatigue() == Stamina.MAX_FATIGUE ? WHITE : 0xffa6a6a6);
        }
        if (stamina.adrenaline() > 0) {
            graphics.m_280056_(client.f_91062_, stamina.adrenaline() == 2 ? "↑×2" : "↑",
                    x + width + 4, y - 2, WHITE, false);
        }
    }

    private static void renderAbility(Minecraft client, GuiGraphics graphics, HealthSync.Profile profile, int x, int y) {
        if (profile.icon().isEmpty()) return;
        var role = ClassSkills.role(profile.icon());
        if (role == Lockdown.Role.CURSED) return;
        if (role != null && role.specialist()) {
            renderSkills(client, graphics, role, x, y);
            return;
        }
        if (profile.icon().equals("melody")) {
            var song = MelodyClient.state();
            drawAbilitySlot(client, graphics, "melody", LobbyClient.SURVIVOR_ABILITY, x, y,
                    song.cooldown(), song.active());
            if (!song.active()) {
                graphics.m_280488_(client.f_91062_, BindingLabel.of(LobbyClient.MELODY_SETUP) + " · трек",
                        x + SKILL_STEP + 1, y + 6, WHITE);
            }
            return;
        }
        if (profile.icon().equals("medic")) {
            var medic = HealthSync.clientMedic();
            drawAbilitySlot(client, graphics, "medic", LobbyClient.MEDIC_SYRINGE, x, y, medic.syringe(), medic.drawn());
            drawAbilitySlot(client, graphics, "medic_veil", LobbyClient.MEDIC_VEIL, x + SKILL_STEP, y,
                    medic.veil(), medic.charge() > 0);
            if (medic.charge() > 0) {
                graphics.m_280488_(client.f_91062_, medic.charge() + "%", x + 2 * SKILL_STEP + 1, y + 6, WHITE);
            }
            return;
        }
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
            boolean mimic = profile.role().equals("Мимик");
            int upperX = x + SKILL_STEP / 2;
            int lowerX = x;
            drawAbilitySlot(client, graphics, profile.icon(), LobbyClient.SURVIVOR_ABILITY, upperX, upper, cooldown,
                    selected != grab && selected != strike && selected != scent && selected != passage);
            drawAbilitySlot(client, graphics, "hunter_grab", LobbyClient.HUNTER_GRAB, upperX + SKILL_STEP, upper,
                    hud.grab(), selected == grab);
            drawAbilitySlot(client, graphics, "hunter_strike", LobbyClient.HUNTER_STRIKE, upperX + 2 * SKILL_STEP, upper,
                    hud.strike(), selected == strike);
            drawAbilitySlot(client, graphics, "hunter_scent", LobbyClient.HUNTER_SCENT, lowerX, y,
                    hud.scent(), selected == scent);
            drawAbilitySlot(client, graphics, "hunter_passage", LobbyClient.HUNTER_PASSAGE, lowerX + SKILL_STEP, y,
                    hud.passage(), selected == passage);
            drawAbilitySlot(client, graphics, "hunter_soften", LobbyClient.HUNTER_SOFTEN,
                    lowerX + 2 * SKILL_STEP, y, hud.ventCooldown(), hud.softened());
            if (mimic) drawAbilitySlot(client, graphics, "hunter_shard", LobbyClient.MIMIC_SHARD,
                    lowerX + 3 * SKILL_STEP, y, hud.shard(), false);
            if (hud.travel() > 0 || hud.ventCooldown() > 0) {
                String time = hud.travel() > 0 ? "До прибытия · " + hud.travel() + " с"
                        : "До перехода · " + hud.ventCooldown() + " с";
                int textY = upper - 24;
                graphics.m_280509_(x, textY - 2, x + client.f_91062_.m_92895_(time) + 6, textY + 10, 0xbc090909);
                graphics.m_280488_(client.f_91062_, time, x + 3, textY, WHITE);
            }
            if (RoundStatus.stunned(client.f_91074_) || HealthSync.clientStamina().abilitiesLocked()) {
                String hint = RoundStatus.stunned(client.f_91074_) ? "Оглушение" : "Отдышка";
                graphics.m_280488_(client.f_91062_, hint, x + (mimic ? 4 : 3) * SKILL_STEP, y + 6, WHITE);
            }
            return;
        } else {
            drawAbilityIcon(client, graphics, profile.icon(), x, y, true);
        }

        int textX = x + SKILL_STEP + 1;
        String key = BindingLabel.of(binding);
        String hint = RoundStatus.stunned(client.f_91074_) ? "Оглушение"
                : HealthSync.clientStamina().abilitiesLocked() ? "Отдышка"
                : cooldown > 0 ? cooldown + " с" : key;
        graphics.m_280488_(client.f_91062_, hint, textX, y + 6, WHITE);
    }

    private static void renderSkills(Minecraft client, GuiGraphics graphics, Lockdown.Role role, int x, int y) {
        var state = HealthSync.clientHunt();
        var hud = HealthSync.clientHunter();
        int top = role.hunter ? y - SKILL_ROW : y;
        int upperX = role.hunter ? x + SKILL_STEP / 2 : x;
        for (var skill : ClassSkills.forRole(role)) {
            int px = switch (skill.index()) {
                case 1 -> upperX + 3 * SKILL_STEP;
                case 2 -> x + (role == Lockdown.Role.POSSESSED ? 0 : 3 * SKILL_STEP);
                default -> upperX;
            };
            int cd = state.cooldown(skill.index());
            int py = skill.index() == 2 ? y : top;
            drawAbilitySlot(client, graphics, skill.icon(), LobbyClient.ability(skill.index()), px, py, cd, false);
            if (skill.cost() > 0) drawBloodCost(client, graphics, px, py, skill.cost(), state.blood() >= skill.cost());
        }
        if (!role.hunter) return;
        drawAbilitySlot(client, graphics, "hunter_grab", LobbyClient.HUNTER_GRAB, upperX + SKILL_STEP, top, hud.grab(), false);
        drawAbilitySlot(client, graphics, "hunter_strike", LobbyClient.HUNTER_STRIKE, upperX + 2 * SKILL_STEP, top, hud.strike(), false);
        if (role != Lockdown.Role.POSSESSED)
            drawAbilitySlot(client, graphics, "hunter_scent", LobbyClient.HUNTER_SCENT, x, y, hud.scent(), false);
        drawAbilitySlot(client, graphics, "hunter_passage", LobbyClient.HUNTER_PASSAGE, x + SKILL_STEP, y, hud.passage(), false);
        drawAbilitySlot(client, graphics, "hunter_soften", LobbyClient.HUNTER_SOFTEN, x + 2 * SKILL_STEP, y, hud.ventCooldown(), hud.softened());
        if (hud.travel() > 0 || hud.ventCooldown() > 0) {
            String time = hud.travel() > 0 ? "До прибытия · " + hud.travel() + " с" : "До перехода · " + hud.ventCooldown() + " с";
            graphics.m_280488_(client.f_91062_, time, x + 3, top - 35, WHITE);
        }
    }

    private static void drawHuntInfo(Minecraft client, GuiGraphics graphics, int width, int height, String icon) {
        var state = HealthSync.clientHunt();
        String hint = state.hint();
        if (state.locked() && !icon.equals("possessed")) hint = "Ловушка · Союзник может освободить";
        if (state.noSprint()) hint = "Бег заблокирован";
        int capacity = icon.equals("possessed") ? 5 : icon.equals("trapper") ? 3 : 0;
        if (capacity > 0 || !hint.isEmpty()) {
            int x = MARGIN - 2;
            int y = healthTop(width, height, HealthSync.clientHealth()) - 46
                    - (HealthSync.clientProfile().team().equals("Образец") ? SKILL_ROW : 0);
            if (icon.equals("cursed")) y += 14;
            int cursor = x + 3;
            if (capacity > 0) {
                graphics.m_280509_(x, y - 2, x + capacity * 9 + 4, y + 10, 0xbc090909);
                for (int i = 0; i < capacity; i++)
                    drawBloodDrop(graphics, cursor + i * 9, y, i < state.blood());
                cursor += capacity * 9 + 5;
            }
            if (!hint.isEmpty()) {
                graphics.m_280509_(cursor - 3, y - 2, cursor + client.f_91062_.m_92895_(hint) + 3, y + 10, 0xbc090909);
                graphics.m_280488_(client.f_91062_, hint, cursor, y, WHITE);
            }
        }
        if (!icon.equals("hopper")) return;
        int x = width / 2 - 25;
        int y = height / 2 + 13;
        int needed = 25 - HealthSync.clientStamina().remaining();
        int ink = needed > 0 ? 0xff777777 : WHITE;
        graphics.m_280509_(x, y, x + 50, y + 3, 0x99000000);
        graphics.m_280509_(x, y, x + state.jump() / 2, y + 3, ink);
        graphics.m_280488_(client.f_91062_, state.jumps() + "/3", x + 54, y - 3, ink);
        String label = needed > 0 ? "Нужно ещё " + needed : state.timing() ? "Прыгай" : "";
        graphics.m_280488_(client.f_91062_, label, width / 2 - client.f_91062_.m_92895_(label) / 2, y + 6, ink);
    }

    private static void drawBloodDrop(GuiGraphics graphics, int x, int y, boolean filled) {
        int edge = filled ? 0xffdb5964 : 0xff6b454c;
        int center = filled ? 0xffa51b36 : 0xff1d1719;
        graphics.m_280509_(x + 3, y, x + 4, y + 1, edge);
        graphics.m_280509_(x + 2, y + 1, x + 5, y + 3, edge);
        graphics.m_280509_(x + 1, y + 3, x + 6, y + 7, edge);
        graphics.m_280509_(x + 2, y + 7, x + 5, y + 8, edge);
        graphics.m_280509_(x + 3, y + 2, x + 4, y + 3, center);
        graphics.m_280509_(x + 2, y + 3, x + 5, y + 7, center);
        if (filled) graphics.m_280509_(x + 2, y + 4, x + 3, y + 6, 0xfff6969e);
    }

    private static void drawBloodCost(Minecraft client, GuiGraphics graphics, int x, int y, int cost, boolean affordable) {
        int left = x + SLOT - 7;
        graphics.m_280509_(left, y + 1, x + SLOT - 1, y + 7, affordable ? 0xff6e182e : 0xff292329);
        var pose = graphics.m_280168_();
        pose.m_85836_();
        pose.m_85837_(left + 1, y + 1.5, 0);
        pose.m_85841_(.65f, .65f, 1);
        graphics.m_280056_(client.f_91062_, Integer.toString(cost), 0, 0, affordable ? WHITE : 0xffaa858f, false);
        pose.m_85849_();
    }

    private static void drawAbilitySlot(Minecraft client, GuiGraphics graphics, String texture,
            net.minecraft.client.KeyMapping binding, int x, int y, int cooldown, boolean selected) {
        drawAbilityIcon(client, graphics, texture, x, y, selected);
        String label = BindingLabel.of(binding);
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
