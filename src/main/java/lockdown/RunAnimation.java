package lockdown;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

public final class RunAnimation {
    private static final Map<Player, Motion> motions = new WeakHashMap<>();
    private static final Map<ResourceLocation, Map<String, Clip>> clips = new HashMap<>();
    private static ResourceManager resources;

    private static final class Motion {
        int tick = -1;
        double phase, phaseStep, yaw;
        float turn;
        boolean heading;
        boolean ground, airborne;
        int landed = -100;
        float speed, running;

        void update(Player player, float walkStride, float runStride) {
            if (tick == player.f_19797_) return;
            tick = player.f_19797_;
            double dx = player.m_20185_() - player.f_19790_;
            double dz = player.m_20189_() - player.f_19792_;
            double step = Math.hypot(dx, dz);
            if (step > 1 || step < .001) step = 0;
            if (step > 0) {
                double next = Math.atan2(-dx, dz);
                float delta = heading ? (float) Math.IEEEremainder(next - yaw, Math.PI * 2) : 0;
                turn += (delta - turn) * .55f;
                yaw = next;
            } else turn *= .52f;
            heading = step > 0;
            boolean grounded = player.m_20096_();
            if (grounded && !ground && tick > 1 && airborne) landed = tick;
            airborne = !grounded;
            ground = grounded;
            speed += ((float) Math.min(1, step * 20 / 3.9) - speed) * .45f;
            running += ((player.m_20142_() ? 1f : 0f) - running) * .4f;
            phaseStep = ground ? step / (walkStride + (runStride - walkStride) * running) : 0;
            phase = (phase + phaseStep) % 1;
        }
    }

    private record Track(TreeMap<Float, Vector3f> keys) {
        static Track read(JsonElement data) {
            var keys = new TreeMap<Float, Vector3f>();
            if (data.isJsonArray()) keys.put(0f, vector(data));
            else data.getAsJsonObject().entrySet().forEach(e -> keys.put(Float.parseFloat(e.getKey()), vector(e.getValue())));
            return new Track(keys);
        }

        private static Vector3f vector(JsonElement data) {
            if (data.isJsonObject()) data = data.getAsJsonObject().get("post");
            var values = data.getAsJsonArray();
            return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
        }

        Vector3f sample(float time) {
            var a = keys.floorEntry(time);
            var b = keys.ceilingEntry(time);
            if (a == null) return new Vector3f(keys.firstEntry().getValue());
            if (b == null || a.getKey().equals(b.getKey())) return new Vector3f(a.getValue());
            return new Vector3f(a.getValue()).lerp(b.getValue(), (time - a.getKey()) / (b.getKey() - a.getKey()));
        }
    }

    private record Bone(Track rotation, Track position) {}
    private record Clip(float length, float stride, Map<String, Bone> bones) {
        static Clip read(JsonObject data, float stride) {
            var bones = new HashMap<String, Bone>();
            data.getAsJsonObject("bones").entrySet().forEach(entry -> {
                var bone = entry.getValue().getAsJsonObject();
                bones.put(entry.getKey(), new Bone(bone.has("rotation") ? Track.read(bone.get("rotation")) : null,
                        bone.has("position") ? Track.read(bone.get("position")) : null));
            });
            float length = data.get("animation_length").getAsFloat();
            if (!(length > 0 && stride > 0)) throw new IllegalArgumentException("Invalid clip length");
            return new Clip(length, stride, bones);
        }

        void apply(ModelPart root, float time, float amount, boolean additive) {
            if (amount <= 0) return;
            for (var entry : bones.entrySet()) {
                var part = root;
                for (String segment : entry.getKey().split("__")) {
                    if (segment.equals("rig")) continue;
                    if (!part.m_233562_(segment)) { part = null; break; }
                    part = part.m_171324_(segment);
                }
                if (part == null) continue;
                var rest = part.m_233566_();
                var bone = entry.getValue();
                if (bone.rotation != null) {
                    var r = bone.rotation.sample(time).mul((float) (Math.PI / 180));
                    part.f_104203_ += amount * (-r.x + (additive ? 0 : rest.f_171408_ - part.f_104203_));
                    part.f_104204_ += amount * (-r.y + (additive ? 0 : rest.f_171409_ - part.f_104204_));
                    part.f_104205_ += amount * (r.z + (additive ? 0 : rest.f_171410_ - part.f_104205_));
                }
                if (bone.position != null) {
                    var p = bone.position.sample(time);
                    part.f_104200_ += amount * (-p.x + (additive ? 0 : rest.f_171405_ - part.f_104200_));
                    part.f_104201_ += amount * (-p.y + (additive ? 0 : rest.f_171406_ - part.f_104201_));
                    part.f_104202_ += amount * (p.z + (additive ? 0 : rest.f_171407_ - part.f_104202_));
                }
            }
        }
    }

    private static Map<String, Clip> load(ResourceLocation id) {
        var path = new ResourceLocation("lockdown", "animations/" + id.m_135827_() + "/" + id.m_135815_() + ".animation.json");
        var result = new HashMap<String, Clip>();
        if (resources.m_213713_(path).isEmpty()) return result;
        try (var reader = resources.m_215597_(path)) {
            var data = JsonParser.parseReader(reader).getAsJsonObject();
            var animations = data.getAsJsonObject("animations");
            for (var row : animations.entrySet()) {
                String name = row.getKey().substring(row.getKey().lastIndexOf('.') + 1);
                var stride = data.get("stride_" + name);
                result.put(name, Clip.read(row.getValue().getAsJsonObject(), stride == null ? 3f : stride.getAsFloat()));
            }
        } catch (IOException | RuntimeException error) {
            System.getLogger("Lockdown").log(System.Logger.Level.WARNING, "Invalid animation " + path, error);
            result.clear();
        }
        return result;
    }

    public static void apply(ChangedEntity entity, ModelPart root) {
        var player = entity.getUnderlyingPlayer();
        if (player == null || player.m_20159_() || player.m_20069_()) return;
        var form = ProcessTransfur.getPlayerTransfurVariant(player);
        if (form == null) return;
        var client = Minecraft.m_91087_();
        if (resources != client.m_91098_()) {
            clips.clear();
            resources = client.m_91098_();
        }
        var animations = clips.computeIfAbsent(form.getFormId(), RunAnimation::load);
        if (animations.isEmpty()) return;
        var walk = animations.get("walk");
        var run = animations.get("run");
        float walkStride = walk == null ? 3f : walk.stride;
        float runStride = run == null ? walkStride : run.stride;
        var motion = motions.computeIfAbsent(player, key -> new Motion());
        motion.update(player, walkStride, runStride);
        if (!motion.ground) return;
        float partial = client.m_91296_();
        float phase = (float) ((1 + motion.phase - motion.phaseStep * (1 - partial)) % 1);
        // Keep both clips on the same foot phase. A faster sprint advances the phase by distance,
        // including the landing boost, without restarting the current step.
        if (walk != null) walk.apply(root, phase * walk.length, motion.speed, false);
        if (run != null) run.apply(root, phase * run.length, motion.speed * motion.running, false);
        var turn = animations.get(motion.turn > 0 ? "turn_right" : "turn_left");
        if (turn != null) turn.apply(root, turn.length * .5f, (float) Math.min(1, Math.abs(motion.turn) / .55), true);
        var land = animations.get("land");
        float age = (motion.tick - motion.landed + partial) / 20;
        if (land != null && age >= 0 && age < land.length) land.apply(root, age, 1, true);
    }

    private RunAnimation() {}
}
