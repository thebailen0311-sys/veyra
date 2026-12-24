"""Builds the Veyra PvP overlay for Minecraft 26.3: vanilla textures with small PvP tweaks.

    python tools/pvp_pack.py <26.3.jar> <output folder>

Everything starts from the art in the game jar and stays at its resolution. What is not
listed here is not in the pack, so it can sit on top of any other pack.
"""
import io
import json
import shutil
import sys
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

JAR = zipfile.ZipFile(sys.argv[1])
OUT = Path(sys.argv[2])
PACK = OUT / "pack"
ZIP = OUT / "Veyra-PvP-Overlay-26.3.zip"
A = "assets/minecraft/"
NAMES = set(JAR.namelist())
HUD = "gui/sprites/hud/"


# ---------------------------------------------------------------- files
def arr(path):
    """Vanilla texture as height x width x RGBA."""
    return np.array(Image.open(io.BytesIO(JAR.read(A + "textures/" + path + ".png"))).convert("RGBA")).astype(int)


def save(path, a):
    """Writes a texture together with the animation or scaling data vanilla has for it."""
    if A + "textures/" + path + ".png" in NAMES:
        assert a.shape == arr(path).shape, path
    a = np.clip(a, 0, 255).astype(np.uint8)
    a[a[..., 3] == 0] = 0
    f = PACK / A / "textures" / (path + ".png")
    f.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(a, "RGBA").save(f, optimize=True)
    meta = A + "textures/" + path + ".png.mcmeta"
    if meta in NAMES:
        Path(str(f) + ".mcmeta").write_text(json.dumps(json.loads(JAR.read(meta)), separators=(",", ":")))


def write_json(path, data):
    f = PACK / A / path
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(data, separators=(",", ":")))


def fade(path, k):
    a = arr(path)
    a[..., 3] = a[..., 3] * k
    save(path, a)


def border():
    yy, xx = np.mgrid[0:16, 0:16]
    return np.minimum(np.minimum(xx, 15 - xx), np.minimum(yy, 15 - yy)) == 0


# ---------------------------------------------------------------- worn armour
def armour():
    """Vanilla armour, a little cleaner, with a dark line along its lower edges."""
    for name in ("netherite", "diamond", "iron", "gold", "copper"):
        for folder in ("humanoid", "humanoid_leggings"):
            path = f"entity/equipment/{folder}/{name}"
            a = arr(path)
            solid = a[..., 3] > 0
            mean = a[solid][:, :3].mean(axis=0)
            a[solid, :3] = mean + (a[solid][:, :3] - mean) * 0.75
            below = np.vstack([solid[1:], np.zeros((1, solid.shape[1]), bool)])
            a[solid & ~below, :3] = a[solid & ~below, :3] * 0.5
            save(path, a)


# ---------------------------------------------------------------- items
def short_sword(a, cut=3, start=15):
    """Takes three pixels out of the middle of the blade and closes the gap."""
    out = np.zeros_like(a)
    for y in range(16):
        for x in range(16):
            s = x + 15 - y
            if a[y, x, 3] and s <= start:
                out[y, x] = a[y, x]
            elif a[y, x, 3] and s > start + 2 * cut:
                out[y + cut, x - cut] = a[y, x]
    return out


def art(rows, key, top=3):
    a = np.zeros((16, 16, 4), int)
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in key:
                a[y + top, x] = (*key[ch], 255)
    return a


BODY = [".....G....g.....", "....Gh.....g....", "....Gh.....g....", "....G......g....", "....G.....hg....", ".....g....g.....", "......gggg......"]
LIQUID = ["......mmmm......", ".....llllll.....", ".....mlmmmm.....", ".....mmmmmm.....", ".....mmmmmd.....", "......dddd......"]
NECKS = {"potion": [".......CC.......", "......GccG......", "......G..g......"],
         "splash_potion": [".........CC.....", "........GcC.....", ".......G..g....."],
         "lingering_potion": ["......CCCC......", "......GccG......", "......G..g......"]}
APPLE = [".........B......", "........BB......", ".....OOOBOO.....", "....OYWYYYGO....", "....OWYYYYGO....", "....OYYYYYGO....",
         "....OYYYYGDO....", "....OGYYGGDO....", ".....OGGDDO.....", "......OOOO......"]


def small(tex, scale, drop, extra=None, parent="generated"):
    """Smaller and lower in the hand, unchanged in the inventory."""
    t = {"translation": [1.13, 3.2 - drop, 1.13], "scale": [scale] * 3}
    d = {"firstperson_righthand": {"rotation": [0, -90, 25], **t}, "firstperson_lefthand": {"rotation": [0, 90, -25], **t}}
    d.update(extra or {})
    return {"parent": "minecraft:item/" + parent, "textures": {f"layer{i}": "minecraft:item/" + x for i, x in enumerate(tex)}, "display": d}


def items():
    for m in ("netherite", "diamond", "iron", "golden", "copper", "stone", "wooden"):
        save(f"item/{m}_sword", short_sword(arr(f"item/{m}_sword")))

    # smaller bottles in the vanilla colours
    glass = {"G": (180, 214, 243), "g": (90, 143, 204), "h": (240, 248, 255), "C": (214, 109, 72), "c": (170, 66, 36)}
    for name, neck in NECKS.items():
        key = {**glass, "C": (222, 184, 226), "c": (166, 110, 176)} if name == "lingering_potion" else glass
        save("item/" + name, art(neck + BODY, key))
        write_json(f"models/item/{name}.json", small(["potion_overlay", name], 0.46, 0.5))
    save("item/potion_overlay", art(LIQUID, {"l": (255, 255, 255), "m": (222, 222, 222), "d": (166, 166, 166)}, 6))

    gap = {"B": (104, 58, 22), "O": (124, 40, 8), "Y": (234, 206, 50), "W": (255, 255, 190), "G": (222, 160, 24), "D": (190, 110, 20)}
    save("item/golden_apple", art(APPLE, gap))
    save("item/enchanted_golden_apple", art(APPLE, {**gap, "O": (128, 40, 176), "D": (206, 96, 170)}))
    for n, s in (("golden_apple", 0.46), ("enchanted_golden_apple", 0.46), ("ender_pearl", 0.44), ("end_crystal", 0.46), ("wind_charge", 0.44),
                 ("experience_bottle", 0.44)):
        write_json(f"models/item/{n}.json", small([n], s, 0.5))
    # "fixed" is what the pop animation uses, so a used totem covers less of the screen
    write_json("models/item/totem_of_undying.json", small(["totem_of_undying"], 0.44, 0.7, {"fixed": {"rotation": [0, 180, 0], "scale": [0.55] * 3}}))

    a = arr("item/bow_pulling_2")                 # green string: fully drawn
    string = (np.ptp(a[..., :3], axis=2) < 14) & (a[..., 3] > 0) & (a[..., 0] < 110)
    a[string] = (70, 230, 90, 255)
    save("item/bow_pulling_2", a)

    for name, drop in (("shield", 4.0), ("shield_blocking", 4.25)):
        m = json.loads(JAR.read(A + f"models/item/{name}.json"))
        for hand in ("firstperson_righthand", "firstperson_lefthand"):
            m["display"][hand]["translation"][1] -= drop
        write_json(f"models/item/{name}.json", m)


# ---------------------------------------------------------------- blocks
def blocks():
    edge = border()
    for n in ("fire_0", "fire_1", "soul_fire_0", "soul_fire_1"):
        a = arr("block/" + n)                     # low fire: every frame moved down
        out = np.zeros_like(a)
        for f in range(0, a.shape[0], 16):
            out[f + 4:f + 16] = a[f:f + 12]
        save("block/" + n, out)

    water = arr("block/water_still")              # clearer, with an outline around each still block
    water[..., 3] = water[..., 3] * 0.65
    water[np.tile(edge, (water.shape[0] // 16, 1))] = (255, 255, 255, 215)
    save("block/water_still", water)
    fade("block/water_flow", 0.7)
    fade("block/water_overlay", 0.7)
    lava = arr("block/lava_still")
    lava[np.tile(edge, (lava.shape[0] // 16, 1))] = (255, 226, 96, 255)
    save("block/lava_still", lava)

    for n, col in (("cobweb", (255, 255, 255)), ("obsidian", (70, 52, 112)), ("crying_obsidian", (150, 60, 235))):
        a = arr("block/" + n)
        if n == "cobweb":                         # gap between frame and threads
            a[1, 1:15] = a[14, 1:15] = a[1:15, 1] = a[1:15, 14] = 0
        a[edge] = (*col, 255)
        save("block/" + n, a)
    glass = arr("block/glass")
    glass[~edge] = 0
    save("block/glass", glass)

    for charge in range(5):                       # one lit bar per charge, on the vanilla block
        a = arr("block/respawn_anchor_side0")
        a[4:10, 1:15] = (16, 10, 26, 255)
        for i in range(4):
            a[5:9, 2 + i * 3 + (i > 1):4 + i * 3 + (i > 1)] = (255, 206, 92, 255) if i < charge else (52, 36, 84, 255)
        save(f"block/respawn_anchor_side{charge}", a)

    for n, d in (("short_grass", 8), ("fern", 7), ("tall_grass_bottom", 6), ("large_fern_bottom", 6)):
        a = arr("block/" + n)
        out = np.zeros_like(a)
        out[d:] = a[:16 - d]
        save("block/" + n, out)
    for n in ("tall_grass_top", "large_fern_top"):
        save("block/" + n, np.zeros((16, 16, 4), int))


# ---------------------------------------------------------------- HUD
def hud():
    for n in ("hotbar", "hotbar_offhand_left", "hotbar_offhand_right"):
        a = arr(HUD + n)                          # vanilla frames, see-through slots
        slot = (np.ptp(a[..., :3], axis=2) > 6) | (a[..., :3].max(axis=2) < 70)
        frame = np.zeros(slot.shape, bool)
        solid = a[..., 3] > 0
        p = np.pad(solid, 1)
        frame = solid & ~(p[:-2, 1:-1] & p[2:, 1:-1] & p[1:-1, :-2] & p[1:-1, 2:])
        a[slot & solid & ~frame] = (0, 0, 0, 90)
        save(HUD + n, a)
    a = arr(HUD + "hotbar_selection")             # thin white frame with the black vanilla outline
    h, w = a.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w]
    ring = np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy))
    a[(ring == 1) | (ring == 2)] = (255, 255, 255, 255)
    a[ring > 2] = 0
    save(HUD + "hotbar_selection", a)
    ch = np.zeros((15, 15, 4), int)
    ch[7, 4:11] = ch[4:11, 7] = 255
    save(HUD + "crosshair", ch)


# ---------------------------------------------------------------- screen overlays and effects
def overlays():
    a = arr("misc/pumpkinblur")                   # keep only the outer rim of the pumpkin
    h, w = a.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w]
    r = np.maximum(np.abs(xx / (w - 1) * 2 - 1), np.abs(yy / (h - 1) * 2 - 1))
    a[..., :3] = 0
    a[..., 3] = np.clip((r - 0.9) / 0.1, 0, 1) * 110
    save("misc/pumpkinblur", a)
    for n, k in (("misc/underwater", 0.35), ("misc/powder_snow_outline", 0.45), ("environment/rain", 0.4), ("environment/snow", 0.5)):
        fade(n, k)
    for n, k in (("misc/vignette", 0.35), ("misc/enchanted_glint_item", 0.6), ("misc/enchanted_glint_armor", 0.6)):
        a = arr(n)
        a[..., :3] = a[..., :3] * k
        save(n, a)
    for f in sorted(NAMES):                       # half size blasts, gusts, sweeps and totem sparks
        t = f[len(A + "textures/"):-4]
        if f.startswith(A + "textures/particle/") and f.endswith(".png") and t[9:].startswith(("explosion_", "gust_", "small_gust_", "glitter_", "sweep_")):
            a = arr(t)
            h, w = a.shape[:2]
            s = a[::2, ::2]
            out = np.zeros_like(a)
            y, x = (h - s.shape[0]) // 2, (w - s.shape[1]) // 2
            out[y:y + s.shape[0], x:x + s.shape[1]] = s
            save(t, out)


# ---------------------------------------------------------------- pack files
def meta():
    text = [{"text": "Veyra PvP Overlay\n", "bold": True}, {"text": "Vanilla with PvP tweaks. Put it on top.", "color": "gray"}]
    (PACK / "pack.mcmeta").write_text(json.dumps({"pack": {"description": text, "min_format": [97, 0], "max_format": [97, 1]}}, indent=1))
    im = Image.new("RGBA", (128, 128), (44, 47, 54, 255))
    sword = Image.fromarray(short_sword(arr("item/netherite_sword")).astype(np.uint8), "RGBA")
    im.alpha_composite(sword.resize((128, 128), Image.NEAREST))
    im.convert("RGB").save(PACK / "pack.png", optimize=True)


def pack_zip():
    ZIP.unlink(missing_ok=True)
    with zipfile.ZipFile(ZIP, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for f in sorted(PACK.rglob("*")):
            if f.is_file():
                z.write(f, f.relative_to(PACK).as_posix())
    return ZIP.stat().st_size


if __name__ == "__main__":
    if PACK.exists():
        if not (PACK / "pack.mcmeta").exists():
            sys.exit(f"{PACK} is not a pack folder, not touching it")
        shutil.rmtree(PACK)
    PACK.mkdir(parents=True)
    for step in (armour, items, blocks, hud, overlays, meta):
        step()
    print(len(list(PACK.rglob("*.png"))), "textures,", round(pack_zip() / 1024), "KB")
