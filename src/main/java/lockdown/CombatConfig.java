package lockdown;

import net.minecraftforge.common.ForgeConfigSpec;

final class CombatConfig {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.DoubleValue HIT_WINDOW;
    static final ForgeConfigSpec.DoubleValue GUARD_WINDOW;
    static final ForgeConfigSpec.DoubleValue ESCAPE_SECONDS;
    static final ForgeConfigSpec.DoubleValue ESCAPE_SPEED;

    static {
        var builder = new ForgeConfigSpec.Builder();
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
