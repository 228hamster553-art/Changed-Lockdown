package lockdown;

import com.mojang.blaze3d.platform.InputConstants;
import de.maxhenkel.voicechat.voice.client.KeyEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import java.util.function.Predicate;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
public final class LobbyClient {
    private static final String CATEGORY = "key.categories.lockdown";

    @SubscribeEvent
    public static void muteVanillaMusic(net.minecraftforge.client.event.sound.PlaySoundEvent event) {
        var sound = event.getSound();
        if (sound == null || !sound.m_7904_().m_135827_().equals("minecraft")) return;
        var channel = sound.m_8070_();
        if (channel == net.minecraft.sounds.SoundSource.MUSIC || channel == net.minecraft.sounds.SoundSource.RECORDS)
            event.setSound(null);
    }
    private static final KeyMapping[] ABILITIES = {
            new KeyMapping("key.lockdown.ability_1", 71, CATEGORY),
            new KeyMapping("key.lockdown.ability_2", 90, CATEGORY),
            new KeyMapping("key.lockdown.ability_3", 88, CATEGORY)
    };

    static KeyMapping ability(int index) { return ABILITIES[index]; }

    static final KeyMapping MENU = new KeyMapping("key.lockdown.menu", 295, CATEGORY);
    static final KeyMapping CHAT = new KeyMapping("key.lockdown.chat", 293, CATEGORY);
    static final KeyMapping SURVIVOR_ABILITY = ability(0);
    static final KeyMapping MEDIC_SYRINGE = ability(0);
    static final KeyMapping MELODY_SETUP = ability(1);
    static final KeyMapping MEDIC_VEIL = ability(1);
    static final KeyMapping HUNTER_GRAB = new KeyMapping("key.lockdown.grab", 86, CATEGORY);
    static final KeyMapping HUNTER_STRIKE = new KeyMapping("key.lockdown.strike", InputConstants.Type.MOUSE, 0, CATEGORY);
    static final KeyMapping HUNTER_SCENT = new KeyMapping("key.lockdown.scent", 72, CATEGORY);
    static final KeyMapping HUNTER_PASSAGE = ability(2);
    static final KeyMapping HUNTER_SOFTEN = new KeyMapping("key.lockdown.soften", 78, CATEGORY);
    static final KeyMapping MIMIC_SHARD = ability(1);
    static final KeyMapping WATCH = new KeyMapping("key.lockdown.watch", 296, CATEGORY);
    static final KeyMapping CRAWL = new KeyMapping("key.lockdown.crawl", 67, CATEGORY);
    private static int opened;

    @Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            for (var key : ABILITIES) event.register(key);
            event.register(MENU);
            event.register(CHAT);
            event.register(WATCH);
            event.register(CRAWL);
            event.register(HUNTER_GRAB);
            event.register(HUNTER_STRIKE);
            event.register(HUNTER_SCENT);
            event.register(HUNTER_SOFTEN);
        }
    }

    static KeyMapping[] keys() {
        return new KeyMapping[]{MENU, CHAT, ability(0), ability(1), ability(2), WATCH,
                HUNTER_GRAB, HUNTER_STRIKE, HUNTER_SCENT, HUNTER_SOFTEN, CRAWL};
    }

    static KeyMapping conflictFor(KeyMapping binding, Minecraft client) {
        if (binding.m_90862_()) return null;
        for (var existing : client.f_91066_.f_92059_) {
            if (existing != binding && binding.m_90850_(existing) && !(binding == HUNTER_STRIKE && existing == client.f_91066_.f_92096_))
                return existing;
        }
        return null;
    }

    static boolean bind(KeyMapping binding, int key, int scan, Minecraft client) {
        var input = key == 259 || key == 261 ? InputConstants.f_84822_ : InputConstants.m_84827_(key, scan);
        return bindInput(binding, input, client);
    }

    static boolean bindMouse(KeyMapping binding, int button, Minecraft client) {
        return bindInput(binding, InputConstants.Type.MOUSE.m_84895_(button), client);
    }

    static KeyMapping conflict;

    private static boolean bindInput(KeyMapping binding, InputConstants.Key input, Minecraft client) {
        for (var existing : client.f_91066_.f_92059_) {
            if (binding == HUNTER_STRIKE && existing == client.f_91066_.f_92096_) continue;
            if (existing != binding && existing.m_90865_().equals(input.m_84874_())
                    && input != InputConstants.f_84822_) {
                conflict = existing;
                return false;
            }
        }
        client.f_91066_.m_92159_(binding, input);
        KeyMapping.m_90854_();
        client.f_91066_.m_92140_();
        return true;
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        HostWorld.clear();
        MatchReturn.disconnected();
        opened = HealthSync.openLobby;
        LobbyTransition.reset();
        LobbyScreen.resetEntrance();
        LobbyBackground.stop();
        LobbyMusic.tick(Minecraft.m_91087_(), false);
    }

    private static void configureVoiceKeys(Minecraft client) {
        if (KeyEvents.KEY_PTT == null || KeyEvents.KEY_VOICE_CHAT == null) return;
        var preferences = LobbyPreferences.get();
        if (preferences.voiceKeysConfigured) return;
        assignVoiceKey(client, KeyEvents.KEY_PTT, 66);
        assignVoiceKey(client, KeyEvents.KEY_VOICE_CHAT, 74);
        assignVoiceKey(client, KeyEvents.KEY_GROUP, 75);
        assignVoiceKey(client, KeyEvents.KEY_HIDE_ICONS, 73);
        preferences.voiceKeysConfigured = true;
        preferences.save();
    }

    private static void assignVoiceKey(Minecraft client, KeyMapping mapping, int key) {
        if (mapping != null && mapping.m_90864_()) bind(mapping, key, 0, client);
    }

    private static boolean onlineLoginEnabled;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft client = Minecraft.m_91087_();
        if (!onlineLoginEnabled) {
            onlineLoginEnabled = true;
            OnlineDirectory.enableLogin(new OnlineLogin(client));
            SharedShop.refresh();
        }
        if (client.f_91074_ == null) {
            if (!(client.f_91080_ instanceof LobbyScreen) && !ScreenTheme.menu(client.f_91080_)) LobbyBackground.stop();
            ModUpdates.reconnect(client);
            LobbyMusic.tick(client, client.f_91080_ instanceof LobbyScreen
                    || client.f_91080_ instanceof net.minecraft.client.gui.screens.ConnectScreen);
            return;
        }

        if (HealthSync.clientStamina().maximum() > 0 && !RunClient.held() && client.f_91074_.m_20142_())
            client.f_91074_.m_6858_(false);
        FacilityDisplay.tick(client);
        if (!HostWorld.prepare(client) && PlayerProgress.owner && PlayerProgress.mode == WorldStats.Mode.UNSET
                && !(client.f_91080_ instanceof ProgressScreen)) {
            client.m_91152_(new ProgressScreen(client.f_91080_));
        }
        if (client.f_91080_ instanceof ProgressScreen) return;

        if (disarming && !canDisarm(client)) {
            disarming = false;
            HealthSync.request(LobbyProtocol.Action.DISARM, 0, "");
        }
        configureVoiceKeys(client);
        if (RoundCinematic.tick(client)) {
            opened = HealthSync.openLobby;
            LobbyTransition.reset();
            LobbyBackground.stop();
            LobbyMusic.tick(client, false);
            return;
        }
        var state = HealthSync.lobby;
        ServerBrowser.watchOnJoin(client, state);
        if (opened != HealthSync.openLobby && client.f_91074_.m_6084_()) {
            opened = HealthSync.openLobby;
            if (!state.editing() && !(client.f_91080_ instanceof LobbyScreen))
                client.m_91152_(state.canWatch() ? new LobbyScreen(LobbyScreen.Page.WATCH) : new LobbyScreen());
        }
        if (state.editing() && client.f_91080_ instanceof LobbyScreen) client.m_91152_(null);
        if (state.locked() && client.f_91080_ == null && client.f_91074_.m_6084_()) {
            client.m_91152_(new LobbyScreen());
        }
        while (MENU.m_90859_()) {
            if (client.f_91080_ != null) continue;
            if (state.editing()) HealthSync.request(LobbyProtocol.Action.EDIT, 1, "");
            else {
                if (state.canWatch()) HealthSync.request(LobbyProtocol.Action.WATCH, 0, "");
                client.m_91152_(new LobbyScreen());
            }
        }
        while (CHAT.m_90859_()) {
            if (!state.editing() && state.phase() == Lockdown.Phase.LOBBY && client.f_91080_ == null) {
                var lobby = new LobbyScreen();
                client.m_91152_(lobby);
                lobby.focusChat();
            }
        }
        while (WATCH.m_90859_()) {
            if (state.canWatch() && client.f_91080_ == null) client.m_91152_(new LobbyScreen(LobbyScreen.Page.WATCH));
        }
        for (KeyMapping ability : DIRECT_ABILITIES) {
            while (ability.m_90859_()) {
                // Raw input triggers direct abilities even when Minecraft shares a key binding.
            }
        }
        boolean menu = client.f_91080_ instanceof LobbyScreen
                && (state.phase() == Lockdown.Phase.LOBBY || state.phase() == Lockdown.Phase.COUNTDOWN);
        boolean themedMenu = client.f_91080_ instanceof VanillaSettingsScreen || client.f_91080_ instanceof PauseScreen
                || client.f_91073_ == null && ScreenTheme.menu(client.f_91080_);
        if (!menu && !themedMenu) LobbyBackground.stop();
        LobbyMusic.tick(client, menu);
    }

    @SubscribeEvent
    public static void openVoiceMenu(ScreenEvent.Opening event) {
        if (VanillaSettingsScreen.navigate(event)) return;
        if (event.getCurrentScreen() instanceof LobbyScreen lobby && lobby.embed(event)) return;
        var screen = event.getNewScreen();
        if (screen instanceof net.minecraft.client.gui.screens.TitleScreen title) {
            event.setNewScreen(new LobbyScreen(title));
            return;
        }
        if (screen != null && screen.getClass() == net.minecraft.client.gui.screens.OptionsScreen.class) {
            event.setNewScreen(new VanillaSettingsScreen(event.getCurrentScreen()));
            return;
        }
        if (screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen disconnect) {
            var data = (lockdown.mixin.DisconnectAccessor)disconnect;
            var parent = data.lockdown$parent();
            if (!(parent instanceof LobbyScreen || parent instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen))
                parent = new LobbyScreen(new net.minecraft.client.gui.screens.TitleScreen());
            if (parent instanceof LobbyScreen lobby) {
                lobby.connectionFailure(data.lockdown$reason());
                event.setNewScreen(lobby);
            } else event.setNewScreen(new ConnectionErrorScreen(parent, disconnect.m_96636_(), data.lockdown$reason()));
            return;
        }
        if (Minecraft.m_91087_().f_91074_ == null) return;
        if (screen instanceof de.maxhenkel.voicechat.gui.VoiceChatScreen
                || screen instanceof de.maxhenkel.voicechat.gui.VoiceChatSettingsScreen
                || screen instanceof de.maxhenkel.voicechat.gui.onboarding.IntroductionOnboardingScreen) {
            event.setNewScreen(LobbyScreen.voice());
        }
    }

    @SubscribeEvent
    public static void arrangeInventory(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inventory)) return;
        for (var child : java.util.List.copyOf(inventory.m_6702_())) {
            if (!(child instanceof net.minecraft.client.gui.components.Button button)
                    || !button.m_6035_().getString().isBlank() || button.m_252754_() >= inventory.f_96543_ / 2 - 88) continue;
            event.removeListener(button);
            var menu = MenuFrame.action(MenuFrame.label("lockdown.menu.changed"), false, button::m_5691_);
            MenuFrame.place(menu, Math.max(4, inventory.f_96543_ / 2 - 88), Math.max(3, inventory.f_96544_ / 2 - 105), 84, 17);
            event.addListener(menu);
        }
    }

    @SubscribeEvent
    public static void hideMenuHud(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        var screen = Minecraft.m_91087_().f_91080_;
        if (screen instanceof LobbyScreen || ScreenTheme.menu(screen)
                && !(screen instanceof net.minecraft.client.gui.screens.ChatScreen)) event.setCanceled(true);
    }

    public static boolean building() { return HealthSync.lobby.editing(); }

    public static void leaveEditor() {
        Minecraft.m_91087_().m_91152_(null);
        HealthSync.request(LobbyProtocol.Action.EDIT, 1, "");
    }

    private static final KeyMapping[] DIRECT_ABILITIES = {ability(0), ability(1), ability(2), HUNTER_GRAB, HUNTER_STRIKE, HUNTER_SCENT, CRAWL, HUNTER_SOFTEN};

    @SubscribeEvent
    public static void directKeyboard(InputEvent.Key event) {
        if (event.getAction() == 1) directAbility(binding -> binding.m_90832_(event.getKey(), event.getScanCode()));
    }

    @SubscribeEvent
    public static void directMouse(InputEvent.MouseButton.Pre event) {
        var client = Minecraft.m_91087_();
        if (client.f_91080_ == null && MelodyClient.active() && (event.getButton() == 0 || event.getButton() == 1)) {
            if (event.getAction() == 1) MelodyClient.click(event.getButton());
            event.setCanceled(true);
            return;
        }
        if (event.getButton() == 1 && (disarming || canDisarm(client))) {
            disarming = event.getAction() == 1;
            HealthSync.request(LobbyProtocol.Action.DISARM, disarming ? 1 : 0, "");
            event.setCanceled(true);
            return;
        }
        if (event.getAction() == 1 && directAbility(binding -> binding.m_90830_(event.getButton()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void alterMovement(MovementInputUpdateEvent event) {
        if (event.getEntity() != Minecraft.m_91087_().f_91074_) return;
        var status = HealthSync.clientCombat();
        var input = event.getInput();
        if (status.knockedOut()) {
            input.f_108566_ = 0;
            input.f_108567_ = 0;
            input.f_108572_ = false;
        } else if (status.inverted()) {
            input.f_108566_ *= -1;
            input.f_108567_ *= -1;
        }
        if (status.crawling() || status.crouched()) input.f_108572_ = false;
    }

    private static boolean disarming;

    private static boolean canDisarm(Minecraft client) {
        return client.f_91080_ == null && client.f_91074_ != null && HealthSync.clientProfile().icon().equals("engineer")
                && HealthSync.clientHunt().points().stream().anyMatch(pos -> client.f_91074_.m_20238_(pos) <= 4);
    }

    private static boolean directAbility(Predicate<KeyMapping> matches) {
        Minecraft client = Minecraft.m_91087_();
        if (client.f_91074_ == null || client.f_91080_ != null || HealthSync.clientHealth().maximum() == 0) return false;
        if (!HealthSync.clientProfile().team().equals("Образец") && matches.test(CRAWL)) {
            HealthSync.request(LobbyProtocol.Action.CRAWL, 0, "");
            return true;
        }
        boolean allowed = !HealthSync.clientStamina().abilitiesLocked() && !RoundStatus.stunned(client.f_91074_);
        String icon = HealthSync.clientProfile().icon();
        if (icon.equals("melody") && matches.test(MELODY_SETUP)) {
            if (!MelodyClient.active()) client.m_91152_(new MelodyScreen());
            return true;
        }
        boolean medic = icon.equals("medic");
        if (medic && matches.test(MEDIC_SYRINGE)) {
            if (allowed || HealthSync.clientMedic().drawn()) HealthSync.request(LobbyProtocol.Action.MEDIC_SYRINGE, 0, "");
            return true;
        }
        if (medic && matches.test(MEDIC_VEIL)) {
            if (allowed) HealthSync.request(LobbyProtocol.Action.MEDIC_VEIL, 0, "");
            return true;
        }
        var role = ClassSkills.role(icon);
        if (role != null && role.specialist()) {
            if (role.hunter && matches.test(ability(2)) && client.f_91074_.m_6144_()) {
                if (allowed) HealthSync.request(LobbyProtocol.Action.HUNTER_SKILL, HunterAbility.Skill.PASSAGE.ordinal(), "");
                return true;
            }
            for (var skill : ClassSkills.forRole(role)) {
                if (!matches.test(ability(skill.index()))) continue;
                if (allowed) HealthSync.request(LobbyProtocol.Action.CLASS_SKILL, skill.index(), "");
                return true;
            }
        } else if (!medic && role != Lockdown.Role.CURSED && matches.test(SURVIVOR_ABILITY)) {
            if (allowed) HealthSync.request(LobbyProtocol.Action.ABILITY, 0, "");
            return true;
        }
        if (!HealthSync.clientProfile().team().equals("Образец")) return false;
        if (HealthSync.clientProfile().hunterWait() > 0) return true;
        HunterAbility.Skill skill;
        if (matches.test(HUNTER_GRAB)) skill = HunterAbility.Skill.GRAB;
        else if (matches.test(HUNTER_STRIKE)) skill = HunterAbility.Skill.STRIKE;
        else if (role != Lockdown.Role.POSSESSED && matches.test(HUNTER_SCENT)) skill = HunterAbility.Skill.SCENT;
        else if (matches.test(HUNTER_PASSAGE)) skill = HunterAbility.Skill.PASSAGE;
        else if (matches.test(HUNTER_SOFTEN)) skill = HunterAbility.Skill.SOFTEN;
        else if (HealthSync.clientProfile().role().equals("Мимик") && matches.test(MIMIC_SHARD)) skill = HunterAbility.Skill.SHARD;
        else return false;
        if (allowed) HealthSync.request(LobbyProtocol.Action.HUNTER_SKILL, skill.ordinal(), "");
        return true;
    }

    private LobbyClient() {}
}
