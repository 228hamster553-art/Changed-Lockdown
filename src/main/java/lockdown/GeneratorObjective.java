package lockdown;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import lockdown.HealthSync.GeneratorHud;
import net.ltxprogrammer.changed.block.AbstractLargePanel;
import net.ltxprogrammer.changed.block.Generator;
import net.ltxprogrammer.changed.block.NineSection;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;

final class GeneratorObjective {
    static final int REQUIRED = 3;
    private int required = REQUIRED;

    void required(int count) { required = count; }
    static final int REPAIR_TICKS = DeviceGame.DURATION;
    static final int FAILURE_PERCENT = 15;
    static final int FAILURE_DELAY = 80;
    private static final BlockPos[] B01 = {
        new BlockPos(106, 93, 42), new BlockPos(90, 84, 48), new BlockPos(173, 75, 90)
    };

    private record Mount(BlockPos center, Direction facing) {}
    private static final List<Mount> B01_STANDARD = List.of(
            new Mount(new BlockPos(67, 102, 56), Direction.WEST),
            new Mount(new BlockPos(154, 102, 53), Direction.SOUTH),
            new Mount(new BlockPos(39, 93, 55), Direction.WEST),
            new Mount(new BlockPos(147, 75, 51), Direction.NORTH),
            new Mount(new BlockPos(149, 66, 85), Direction.EAST));

    private final Map<BlockPos, Repair> repairs = new HashMap<>();
    private final Map<UUID, Worker> workers = new HashMap<>();
    private final Map<UUID, GeneratorHud> sent = new HashMap<>();
    private final Map<UUID, Long> blockedUntil = new HashMap<>();
    private int nextCheckId;
    private int powered;

    private static final class Repair {
        final Map<UUID, Integer> work = new LinkedHashMap<>();
        int progress;
        boolean failed;
        long silentUntil;
        boolean autoFix;
        int working;
        int flash;
    }

    static int checkDelay() {
        return ThreadLocalRandom.current().nextInt(80, 141);
    }

    private static final class Worker {
        final BlockPos center;
        int key;
        boolean reverse;
        final int pace;
        int nextCheck;
        int check;
        int elapsed;
        int target;
        int feedback;
        int feedbackTicks;
        double fraction;

        Worker(BlockPos center, int pace) {
            this.center = center;
            this.pace = pace;
            nextCheck = checkDelay() * pace;
        }

    }

    private static final class Installation extends SavedData {
        boolean installed;
        boolean standard;

        @Override
        public CompoundTag m_7176_(CompoundTag tag) {
            tag.m_128379_("Installed", installed);
            tag.m_128379_("Standard", standard);
            return tag;
        }
    }

    static void installB01(ServerLevel level) {
        Installation setup = level.m_8895_().m_164861_(tag -> {
            Installation saved = new Installation();
            saved.installed = tag.m_128471_("Installed");
            saved.standard = tag.m_128471_("Standard");
            return saved;
        }, Installation::new, "lockdown_b01_generator_mounts");
        if (!setup.installed) {
            int installed = 0;
            for (BlockPos center : B01) if (place(level, center)) installed++;
            setup.installed = installed == B01.length;
            setup.m_77762_();
            System.getLogger("Lockdown").log(System.Logger.Level.INFO, "B-01 generators: " + installed + "/3");
        }
        if (!setup.standard) {
            int installed = 0;
            for (var mount : B01_STANDARD) if (place(level, mount.center(), mount.facing())) installed++;
            setup.standard = installed == B01_STANDARD.size();
            setup.m_77762_();
            System.getLogger("Lockdown").log(System.Logger.Level.INFO, "B-01 standard extension: " + installed + "/5 generators");
        }
    }

    private static boolean place(ServerLevel level, BlockPos center) {
        return place(level, center, Direction.SOUTH);
    }

    static boolean place(ServerLevel level, BlockPos center, Direction facing) {
        boolean present = valid(level, center);
        if (present && level.m_8055_(center).m_60710_(level, center)) return true;
        BlockState generator = ChangedBlocks.GENERATOR.get().m_49966_()
                .m_61124_(HorizontalDirectionalBlock.f_54117_, facing).m_61124_(Generator.POWERED, false);
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            if (!present && !level.m_8055_(part).m_60795_()) return false;
            BlockPos wall = part.m_121945_(facing.m_122424_());
            if (!level.m_8055_(wall).m_60795_() && !level.m_8055_(wall).m_60783_(level, wall, facing)) return false;
            BlockPos floor = part.m_7495_();
            if (part.m_123342_() < center.m_123342_() && !level.m_8055_(floor).m_60783_(level, floor, Direction.UP)) return false;
        }
        BlockState backing = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "gray_concrete")).m_49966_();
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            BlockPos wall = part.m_121945_(facing.m_122424_());
            if (level.m_8055_(wall).m_60795_()) level.m_7731_(wall, backing, 2);
        }
        if (!present) {
            for (NineSection section : NineSection.values()) {
                BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
                level.m_7731_(part, generator.m_61124_(AbstractLargePanel.SECTION, section), 2);
            }
        }
        return valid(level, center) && level.m_8055_(center).m_60710_(level, center);
    }

    static BlockPos center(ServerLevel level, BlockPos part) {
        BlockState state = level.m_8055_(part);
        if (!state.m_60713_(ChangedBlocks.GENERATOR.get())) return null;
        return state.m_61143_(AbstractLargePanel.SECTION).getRelative(part,
                state.m_61143_(HorizontalDirectionalBlock.f_54117_), NineSection.CENTER);
    }

    static boolean valid(ServerLevel level, BlockPos center) {
        BlockState state = level.m_8055_(center);
        if (!state.m_60713_(ChangedBlocks.GENERATOR.get())) return false;
        Direction facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            if (!center.equals(center(level, part))) return false;
        }
        return true;
    }

    static boolean running(ServerLevel level, BlockPos center) {
        return level.m_8055_(center).m_61143_(Generator.POWERED);
    }

    private static void power(ServerLevel level, BlockPos center, boolean powered) {
        BlockState state = level.m_8055_(center);
        if (!state.m_60713_(ChangedBlocks.GENERATOR.get())) return;
        Direction facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            BlockState block = level.m_8055_(part);
            if (center.equals(center(level, part))) level.m_7731_(part, block.m_61124_(Generator.POWERED, powered), 3);
        }
    }

    boolean use(ServerPlayer player, ServerLevel level, BlockPos part) {
        BlockPos center = center(level, part);
        if (center == null) return false;
        if (!Lockdown.canWorkObjective(player) || level != player.m_20194_().m_129783_() || player.m_20161_()) return true;
        if (!Lockdown.round(player).facility.grid(center)) {
            player.m_5661_(Component.m_237113_("Генератор на резерве."), true);
            return true;
        }
        if (!valid(level, center)) {
            player.m_5661_(Component.m_237113_("Генератор повреждён."), true);
            return true;
        }
        if (complete() || level.m_8055_(center).m_61143_(Generator.POWERED)) return true;
        repairs.computeIfAbsent(center, key -> new Repair());
        workers.compute(player.m_20148_(), (id, current) ->
                current != null && current.center.equals(center) ? current : new Worker(center, Lockdown.round(player).rules.pace()));
        return true;
    }

    void input(ServerPlayer player, int action, int check, int step) {
        Worker worker = workers.get(player.m_20148_());
        if (worker == null) return;
        if (action == DeviceGame.CANCEL) {
            interrupt(player);
            return;
        }
        if (check == 0 || worker.check != check || !Lockdown.canWorkObjective(player)) return;
        ServerLevel level = player.m_20194_().m_129783_();
        if (player.m_9236_() != level || !near(player, worker.center)) return;
        if (action != DeviceGame.LEFT && action != DeviceGame.RIGHT && action != DeviceGame.CONFIRM) return;
        int result = action == worker.key ? GeneratorCheck.grade(step, worker.target, worker.elapsed / worker.pace, player.f_8943_, engineer(player)) : -1;
        finishCheck(player, worker, result);
    }

    BlockPos selected(ServerPlayer player) {
        Worker worker = workers.get(player.m_20148_());
        if (worker != null) return worker.center;
        if (!(player.m_19907_(7, 1, false) instanceof BlockHitResult hit)) return null;
        ServerLevel level = (ServerLevel) player.m_9236_();
        BlockPos pos = center(level, hit.m_82425_());
        return pos != null && valid(level, pos) && !level.m_8055_(pos).m_61143_(Generator.POWERED) ? pos : null;
    }

    List<UUID> workers(BlockPos pos) {
        return workers.entrySet().stream().filter(entry -> pos.equals(entry.getValue().center))
                .map(Map.Entry::getKey).toList();
    }

    boolean bypass(ServerPlayer player, long now) {
        BlockPos pos = selected(player);
        if (pos == null) return false;
        Repair repair = repairs.computeIfAbsent(pos, ignored -> new Repair());
        repair.silentUntil = now + 240 * Lockdown.round(player).rules.pace();
        repair.autoFix = true;
        return true;
    }

    private static boolean engineer(ServerPlayer player) {
        return Lockdown.round(player).roles.get(player.m_20148_()) == Lockdown.Role.ENGINEER;
    }

    private void finishCheck(ServerPlayer player, Worker worker, int result) {
        ServerLevel level = player.m_20194_().m_129783_();
        Repair repair = repairs.get(worker.center);
        worker.check = 0;
        worker.nextCheck = checkDelay() * worker.pace;
        if (result < 0 && repair.autoFix && level.m_46467_() < repair.silentUntil) {
            repair.autoFix = false;
            result = 1;
        }
        worker.feedback = result;
        worker.feedbackTicks = 22 * worker.pace;
        if (result < 0) {
            repair.failed = true;
            repair.progress = Math.max(0, repair.progress - REPAIR_TICKS * FAILURE_PERCENT / 100);
            repair.flash = FAILURE_DELAY * worker.pace;
            worker.feedbackTicks = FAILURE_DELAY * worker.pace;
            blockedUntil.put(player.m_20148_(), level.m_46467_() + FAILURE_DELAY * worker.pace);
            if (level.m_46467_() >= repair.silentUntil) {
                sound(level, worker.center, "entity.generic.explode", 3.0F, 1.5F);
                Lockdown.generatorNoise(level, worker.center, true);
            }
        } else if (result == 2) {
            int bonus = Math.min(REPAIR_TICKS - repair.progress, REPAIR_TICKS * 3 / 100);
            repair.progress += bonus;
            repair.work.merge(player.m_20148_(), bonus, Integer::sum);
        }
    }

    void interrupt(ServerPlayer player) {
        if (workers.remove(player.m_20148_()) != null) {
            sent.remove(player.m_20148_());
            HealthSync.generator(player, GeneratorHud.EMPTY);
        }
    }

    boolean repairing(ServerPlayer player) {
        return workers.containsKey(player.m_20148_());
    }

    void tick(ServerLevel level) {
        var server = level.m_7654_();
        for (Repair repair : repairs.values()) {
            repair.working = 0;
            if (repair.flash > 0) repair.flash--;
        }
        var iterator = workers.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Worker worker = entry.getValue();
            ServerPlayer player = server.m_6846_().m_11259_(entry.getKey());
            if (player == null || !Lockdown.canWorkObjective(player) || player.m_9236_() != level
                    || player.m_20161_() || !near(player, worker.center) || !valid(level, worker.center)) {
                iterator.remove();
                continue;
            }
            if (!Lockdown.round(player).facility.grid(worker.center)) {
                iterator.remove();
                continue;
            }
            if (worker.feedbackTicks > 0 && --worker.feedbackTicks == 0) worker.feedback = 0;
            if (blockedUntil.getOrDefault(entry.getKey(), 0L) > level.m_46467_()) continue;
            if (worker.check != 0 && ++worker.elapsed >= GeneratorCheck.TICKS * worker.pace + GeneratorCheck.grace(player.f_8943_)) {
                finishCheck(player, worker, -1);
                continue;
            }
            if (worker.check == 0 && --worker.nextCheck <= 0) {
                worker.check = ++nextCheckId;
                worker.elapsed = 0;
                var random = ThreadLocalRandom.current();
                worker.target = random.nextInt(8, GeneratorCheck.TICKS - (engineer(player) ? 10 : GeneratorCheck.GOOD_TICKS));
                worker.key = switch (random.nextInt(3)) {
                    case 0 -> DeviceGame.LEFT;
                    case 1 -> DeviceGame.RIGHT;
                    default -> DeviceGame.CONFIRM;
                };
                worker.reverse = random.nextBoolean();
                if (level.m_46467_() >= repairs.get(worker.center).silentUntil)
                    sound(level, worker.center, "block.note_block.hat", 0.6F, 1.8F);
            }
            Repair repair = repairs.get(worker.center);
            repair.working++;
            if (repair.progress < REPAIR_TICKS) {
                var round = Lockdown.round(player);
                double rate = engineer(player) ? 1.25 : 1;
                if (round.hunt.interference(worker.center, round, level.m_46467_()) > 0) rate *= .5;
                worker.fraction += rate / worker.pace;
                int amount = Math.min(REPAIR_TICKS - repair.progress, (int) worker.fraction);
                worker.fraction -= amount;
                repair.progress += amount;
                repair.work.merge(entry.getKey(), amount, Integer::sum);
            }
            if (repair.progress == REPAIR_TICKS) {
                power(level, worker.center, true);
                powered++;
                repair.working = 0;
                sound(level, worker.center, "block.piston.extend", 3.0F, 0.55F);
                if (!repair.failed) RoundExtras.event(player, "perfect_gen");
                Lockdown.generatorStarted(player, worker.center, powered, repair.work);
                if (complete()) break;
            }
        }
        workers.values().removeIf(worker -> complete() || repairs.get(worker.center).progress == REPAIR_TICKS);
        for (ServerPlayer player : Lockdown.online(server)) if (Lockdown.inGame(player, this)) sync(player, level);
    }

    private static void sound(ServerLevel level, BlockPos center, String id, float volume, float pitch) {
        var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", id));
        if (sound != null) level.m_5594_(null, center, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private void sync(ServerPlayer player, ServerLevel level) {
        UUID id = player.m_20148_();
        Worker worker = workers.get(id);
        BlockPos center = worker == null ? null : worker.center;
        if (center == null && player.m_9236_() == level && player.m_19907_(7, 1, false) instanceof BlockHitResult hit) {
            center = center(level, hit.m_82425_());
        }
        if (center == null && player.m_9236_() == level) {
            double nearest = 7 * 7;
            for (BlockPos candidate : repairs.keySet()) {
                double distance = player.m_20238_(net.minecraft.world.phys.Vec3.m_82512_(candidate));
                if (distance < nearest) {
                    nearest = distance;
                    center = candidate;
                }
            }
        }
        GeneratorHud hud = GeneratorHud.EMPTY;
        if (center != null && level.m_8055_(center).m_60713_(ChangedBlocks.GENERATOR.get())) {
            Repair repair = repairs.get(center);
            int progress = repair == null ? 0 : repair.progress;
            if (level.m_8055_(center).m_61143_(Generator.POWERED)) progress = REPAIR_TICKS;
            hud = new GeneratorHud(center, progress, repair == null ? 0 : repair.working,
                    worker != null, worker == null ? 0 : worker.check, worker == null ? 0 : worker.target,
                    worker == null ? 0 : worker.feedback, repair != null && repair.flash > 0,
                    worker == null ? 0 : worker.key, worker != null && worker.reverse, engineer(player),
                    Lockdown.round(player).hunt.interference(center, Lockdown.round(player), level.m_46467_()));
        }
        if (!hud.equals(sent.getOrDefault(id, GeneratorHud.EMPTY))) {
            sent.put(id, hud);
            HealthSync.generator(player, hud);
        }
    }

    private static boolean near(ServerPlayer player, BlockPos center) {
        return player.m_20238_(net.minecraft.world.phys.Vec3.m_82512_(center)) <= 16;
    }

    void reset(ServerLevel level) {
        for (BlockPos center : repairs.keySet()) power(level, center, false);
        for (ServerPlayer player : Lockdown.online(level.m_7654_())) {
            if (Lockdown.inGame(player, this)) HealthSync.generator(player, GeneratorHud.EMPTY);
        }
        workers.clear();
        blockedUntil.clear();
        repairs.clear();
        sent.clear();
        powered = 0;
    }

    boolean complete() {
        return powered >= required;
    }

    int activeCount() {
        return powered;
    }
}
