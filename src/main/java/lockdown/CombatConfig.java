package lockdown;

import net.minecraftforge.common.ForgeConfigSpec;

final class CombatConfig {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.EnumValue<WorldStats.Mode> PROGRESS;
    static final ForgeConfigSpec.BooleanValue PUBLISH;
    static final ForgeConfigSpec.ConfigValue<String> DIRECTORY;
    static final ForgeConfigSpec.DoubleValue HIT_WINDOW;
    static final ForgeConfigSpec.DoubleValue GUARD_WINDOW;
    static final ForgeConfigSpec.DoubleValue ESCAPE_SECONDS;
    static final ForgeConfigSpec.DoubleValue ESCAPE_SPEED;

    static {
        var builder = new ForgeConfigSpec.Builder();
        builder.push("progress");
        PROGRESS = builder.comment("Dedicated server: WORLD, PLAYER or MOD. Restart to switch.").defineEnum("storage", WorldStats.Mode.WORLD);
        builder.pop();
        builder.push("directory");
        PUBLISH = builder.comment("Opt in to a shared public directory. Dedicated servers only.").define("publish", false);
        DIRECTORY = builder.define("url", "");
        builder.pop();
        builder.push("combat");
        HIT_WINDOW = builder.defineInRange("hitInvulnerabilitySeconds", 2.0, 0.0, 20.0);
        GUARD_WINDOW = builder.defineInRange("guardInvulnerabilitySeconds", 3.5, 0.0, 20.0);
        ESCAPE_SECONDS = builder.defineInRange("survivorHitSpeedSeconds", 1.25, 0.0, 20.0);
        ESCAPE_SPEED = builder.defineInRange("survivorHitSpeedMultiplier", 1.5, 1.0, 3.0);
        builder.pop();
        SPEC = builder.build();
    }

    static long ticks(double seconds) {
        return Math.round(seconds * 20);
    }

    private CombatConfig() {}
}
