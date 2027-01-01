from __future__ import annotations

import argparse
import csv
import json
import math
from pathlib import Path


STYLE = {
    # Duty factor, stride relative to hip height, toe clearance, arm swing, lean.
    "trapper": (0.50, 1.65, 2.8, 24, 11),
    "conduit": (0.49, 1.85, 2.6, 28, 12),
    "luminar": (0.47, 1.82, 3.3, 21, 8),
    "ghost": (0.46, 1.77, 3.6, 22, 9),
    "possessed": (0.50, 1.96, 3.3, 35, 13),
    "hopper": (0.43, 1.95, 4.1, 31, 12),
    "mimic": (0.49, 1.72, 2.7, 31, 10),
}


def sample(value):
    return [round(component, 4) for component in value]


def rotation(y, z, degrees):
    angle = math.radians(degrees)
    return y * math.cos(angle) - z * math.sin(angle), y * math.sin(angle) + z * math.cos(angle)


def register(tracks, bone, channel, time, value):
    tracks.setdefault(bone, {}).setdefault(channel, {})[time] = sample(value)


def stride_clip(bones, name, running):
    duty, stride_ratio, clearance, swing, lean = STYLE[name.split("-")[0]]
    # Small differences in contact for long tails, fins, and slender forms.
    skin = name.split("-", 1)[1]
    if skin in {"female", "wind", "medusa", "eel"}:
        stride_ratio *= 0.94
        clearance += 0.35
    if skin in {"wolf", "bloodcell", "tiger"}:
        stride_ratio *= 1.05
        swing += 3
    if not running:
        duty, stride_ratio, clearance, swing, lean = 0.64, stride_ratio * 0.62, clearance * 0.45, swing * 0.5, 3

    height = bones["LeftLeg"]["pivot"][1]
    stride = height * stride_ratio
    duration = 0.44 if running else 0.65
    tracks = {}
    arms = [bone for bone in bones if bone.startswith(("LeftArm", "RightArm")) and "__" not in bone]
    tail = [bone for bone in bones if bone.split("__")[-1].startswith("Tail") and "_r" not in bone][:3]
    wings = [bone for bone in bones if bone.split("__")[-1] in {"LeftWing", "RightWing"}]
    phases = {i / 36 for i in range(37)} | {duty, (duty - 0.5) % 1}
    for phase in sorted(phases):
        when = format(phase * duration, ".6f")
        cycle = phase % 1
        for side, shift in (("Left", 0), ("Right", 0.5)):
            leg = side + "Leg"
            knee = leg + "__" + side + "LowerLeg"
            foot = knee + "__" + side + "Foot"
            t = (cycle + shift) % 1
            if t <= duty + 1e-8:
                # The support foot moves backwards exactly as far as the model moves forward.
                z = stride * (t - duty / 2)
                lift = 0
            else:
                transfer = (t - duty) / (1 - duty)
                ease = transfer * transfer * (3 - 2 * transfer)
                z = stride * duty * (0.5 - ease)
                lift = clearance * math.sin(math.pi * transfer) ** 2

            if foot in bones:
                hy, hz = bones[leg]["pivot"][1:]
                ky, kz = bones[knee]["pivot"][1:]
                fy, fz = bones[foot]["pivot"][1:]
                ay, az = ky - hy, kz - hz
                by, bz = fy - ky, fz - kz
                upper, lower = math.hypot(ay, az), math.hypot(by, bz)
                target_y = fy - hy + lift
                target_z = fz - hz + z
                reach = min(upper + lower - 0.01, max(abs(upper - lower) + 0.01, math.hypot(target_y, target_z)))
                direction = math.atan2(target_z, target_y)
                bend = math.acos((upper**2 + reach**2 - lower**2) / (2 * upper * reach))
                upper_angle = direction + bend
                lower_angle = direction - math.acos((lower**2 + reach**2 - upper**2) / (2 * lower * reach))
                hip = math.degrees(math.remainder(upper_angle - math.atan2(az, ay), math.tau))
                shin = math.degrees(math.remainder(lower_angle - math.atan2(bz, by), math.tau)) - hip
                ankle = -(hip + shin)
                actual_y = math.cos(upper_angle) * upper + math.cos(lower_angle) * lower
                actual_z = math.sin(upper_angle) * upper + math.sin(lower_angle) * lower
                register(tracks, leg, "position", when, (0, target_y - actual_y, target_z - actual_z))
                register(tracks, leg, "rotation", when, (hip, 0, 0))
                register(tracks, knee, "rotation", when, (shin, 0, 0))
                register(tracks, foot, "rotation", when, (ankle, 0, 0))
            else:
                hip = math.degrees(math.atan2(-z, height - lift))
                actual_y, actual_z = rotation(-height, 0, hip)
                register(tracks, leg, "position", when, (0, -height + lift - actual_y, z - actual_z))
                register(tracks, leg, "rotation", when, (hip, 0, 0))

        for arm in arms:
            side = 1 if arm.startswith("Left") else -1
            arm_swing = math.cos(math.tau * cycle) * side * swing
            register(tracks, arm, "rotation", when, (-arm_swing + lean * 0.5, 0, side * 3))
        if "Torso" in bones:
            sway = math.sin(math.tau * cycle)
            bob = (0.56 if running else 0.25) * (1 - math.cos(math.tau * cycle * 2))
            register(tracks, "Torso", "rotation", when, (lean, sway * 5, sway * 3))
            register(tracks, "Torso", "position", when, (0, -bob, 0))
        for index, bone in enumerate(tail):
            sweep = math.sin(math.tau * cycle - index * 0.6)
            register(tracks, bone, "rotation", when, (4, sweep * (8 - index), 0))
        for bone in wings:
            side = 1 if bone.startswith("Left") else -1
            register(tracks, bone, "rotation", when, (0, -side * 9, side * math.sin(math.tau * cycle - 0.35) * 5))
    return {"loop": True, "animation_length": duration, "bones": tracks}, round(stride / 16, 5)


def accent_clip(bones, name, kind):
    tracks = {}
    if kind == "land":
        strength = STYLE[name.split("-")[0]][2]
        length = 0.33
        for time, gain in (("0", 0), ("0.10", 1), ("0.21", 0.36), ("0.33", 0)):
            if "Torso" in bones:
                register(tracks, "Torso", "rotation", time, (strength * gain * 4, 0, 0))
                register(tracks, "Torso", "position", time, (0, -strength * gain * 0.4, 0))
    else:
        length = 0.24
        direction = -1 if kind == "turn_left" else 1
        for time, gain in (("0", 0), ("0.12", 1), ("0.24", 0)):
            if "Torso" in bones:
                register(tracks, "Torso", "rotation", time, (0, direction * gain * 8, direction * gain * 11))
    return {"animation_length": length, "bones": tracks}


def main():
    parser = argparse.ArgumentParser(description="Build distance-driven Lockdown clips from exported Blockbench rigs.")
    parser.add_argument("rigs", type=Path)
    parser.add_argument("resources", type=Path)
    args = parser.parse_args()
    with (args.rigs / "index.tsv").open(encoding="utf-8-sig", newline="") as file:
        catalog = list(csv.reader(file, delimiter="\t"))[1:]
    for _, model, _, _, _, resource in catalog:
        geometry = json.loads((args.rigs / model).read_text(encoding="utf-8-sig"))
        bones = {bone["name"]: bone for bone in geometry["minecraft:geometry"][0]["bones"]}
        name = model.removesuffix(".geo.json")
        walk, walk_stride = stride_clip(bones, name, False)
        run, run_stride = stride_clip(bones, name, True)
        animations = {"walk": walk, "run": run}
        for kind in ("turn_left", "turn_right", "land"):
            animations[kind] = accent_clip(bones, name, kind)
        data = {"format_version": "1.8.0", "stride_walk": walk_stride, "stride_run": run_stride, "animations": animations}
        output = args.resources / resource
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
        (args.rigs / "Примеры" / (name + ".animation.json")).write_text(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
