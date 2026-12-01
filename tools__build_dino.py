"""
Builds the rigged dinosaur files for BlockWorld (assets/dino_<key>.bin and dino_<key>.png)
from the GLB meshes. Usage:
    python3 tools__build_dino.py <folder with sample__6_.glb, sample__7_.glb, sample__9_.glb, sample__10_.glb> <output folder>

Each species has a hand-placed skeleton (bones with a joint and a tip; game coordinates: forward = -Z,
Y up, feet at y = 0, about 1 unit long), skin weights from the distance to each bone, and an animation
channel table that SkinModel.kt reads. pose() is a line-by-line port of SkinModel.pose(), so the
preview frames show what the game computes.
"""
import math, struct, sys, json
import numpy as np

T_SIN, T_SIN2, T_POS, T_STRIKE, T_WIND, T_SNAP, T_HURT, T_CONST, T_IDLE, T_DEATH, T_DEATH_LIFT = range(11)
IDLE_W = 2.4
MAX_BONES = 24
WEIGHT_POWER = 4.0
WEIGHT_EPS = 0.015
WEIGHT_SMOOTH_ITERS = 20

# ---- GLB reading ------------------------------------------------------------

SRC = "."
FILES = {"TRIC": "sample__6_.glb", "ANKY": "sample__7_.glb", "SPINO": "sample__9_.glb", "RAPTOR": "sample__10_.glb",
         "BRACH": "sample.glb", "CERAT": "sample__2_.glb", "TREX": "sample__3_.glb", "ALLO": "sample__4_.glb", "STEGO": "sample__5_.glb"}
# meshes whose head already points to -Z (no turn needed); all others were modelled with the head at +Z
NO_TURN = {"CERAT", "ALLO"}

def load_glb(path):
    data = open(path, "rb").read()
    clen, _ = struct.unpack("<II", data[12:20])
    j = json.loads(data[20:20 + clen].decode())
    bo = 20 + clen
    blen, _ = struct.unpack("<II", data[bo:bo + 8])
    b = data[bo + 8: bo + 8 + blen]

    def acc(i):
        a = j["accessors"][i]
        bv = j["bufferViews"][a["bufferView"]]
        off = bv.get("byteOffset", 0) + a.get("byteOffset", 0)
        n = a["count"]
        ct = a["componentType"]
        if ct == 5126:
            comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}[a["type"]]
            return np.frombuffer(b, "<f4", n * comps, off).reshape(n, comps).astype(np.float64)
        if ct == 5123:
            return np.frombuffer(b, "<u2", n, off).astype(np.int64)
        if ct == 5125:
            return np.frombuffer(b, "<u4", n, off).astype(np.int64)
        raise ValueError(ct)

    p = j["meshes"][0]["primitives"][0]
    pos = acc(p["attributes"]["POSITION"])
    uv = acc(p["attributes"]["TEXCOORD_0"]) if "TEXCOORD_0" in p["attributes"] else np.zeros((len(pos), 2))
    idx = acc(p["indices"]).reshape(-1, 3)
    img = j["images"][0]
    bv = j["bufferViews"][img["bufferView"]]
    png = b[bv.get("byteOffset", 0): bv.get("byteOffset", 0) + bv["byteLength"]]
    return pos, uv, idx, png

def load_key(key):
    return load_glb(SRC + FILES[key])

# Head direction in the source files: ANKY/SPINO/RAPTOR head at +Z, TRIC head at +X.
def orient(pos, key):
    p = pos.copy()
    if key in NO_TURN:
        p = p.copy()
    elif key == "TRIC":
        # head +X -> -Z, tail -X -> +Z
        x, y, z = p[:, 0].copy(), p[:, 1].copy(), p[:, 2].copy()
        p = np.stack([z, y, -x], 1)
    else:
        # head +Z -> -Z (180 degrees around Y)
        p = np.stack([-p[:, 0], p[:, 1], -p[:, 2]], 1)
    # feet on y=0, centred on x/z, longest dimension is Z
    mn = p.min(0); mx = p.max(0)
    p[:, 1] -= mn[1]
    p[:, 0] -= (mn[0] + mx[0]) * 0.5
    p[:, 2] -= (mn[2] + mx[2]) * 0.5
    return p

def load_oriented(key):
    pos, uv, idx, png = load_key(key)
    return orient(pos, key), uv, idx, png

# ---- skeletons -------------------------------------------------------------
# bone: (name, parent, joint, tip)   tip = where the bone's weight segment ends
SPECIES = {}

SPECIES["TRIC"] = dict(
    atk_time=1.2, leg_amp=0.40,
    bones=[
        ("root",   None,     (0, 0.28, 0.08),  (0, 0.30, -0.16)),
        ("chest",  "root",   (0, 0.30, -0.16), (0, 0.36, -0.30)),
        ("neck",   "chest",  (0, 0.36, -0.30), (0, 0.36, -0.42)),
        ("head",   "neck",   (0, 0.36, -0.42), (0, 0.33, -0.50)),
        ("jaw",    "head",   (0, 0.30, -0.42), (0, 0.27, -0.50)),
        ("tail1",  "root",   (0, 0.25, 0.18),  (0, 0.29, 0.31)),
        ("tail2",  "tail1",  (0, 0.29, 0.31),  (0, 0.36, 0.42)),
        ("tail3",  "tail2",  (0, 0.36, 0.42),  (0, 0.40, 0.50)),
        ("frill",  "neck",   (0, 0.38, -0.30), (0.30, 0.36, -0.30)),
        ("FLU",    "chest",  (-0.14, 0.23, -0.15), (-0.16, 0.08, -0.16)),
        ("FLL",    "FLU",    (-0.16, 0.08, -0.16), (-0.18, 0.0, -0.17)),
        ("FRU",    "chest",  (0.14, 0.23, -0.15),  (0.16, 0.08, -0.16)),
        ("FRL",    "FRU",    (0.16, 0.08, -0.16),  (0.18, 0.0, -0.17)),
        ("HLU",    "root",   (-0.14, 0.23, 0.17),  (-0.16, 0.08, 0.17)),
        ("HLL",    "HLU",    (-0.16, 0.08, 0.17),  (-0.18, 0.0, 0.16)),
        ("HRU",    "root",   (0.14, 0.23, 0.17),   (0.16, 0.08, 0.17)),
        ("HRL",    "HRU",    (0.16, 0.08, 0.17),   (0.18, 0.0, 0.16)),
    ],
)

SPECIES["ANKY"] = dict(
    atk_time=1.1, leg_amp=0.35,
    bones=[
        ("root",   None,     (0, 0.22, 0.02),  (0, 0.27, -0.20)),
        ("chest",  "root",   (0, 0.27, -0.20), (0, 0.26, -0.33)),
        ("neck",   "chest",  (0, 0.26, -0.33), (0, 0.22, -0.41)),
        ("head",   "neck",   (0, 0.22, -0.41), (0, 0.20, -0.50)),
        ("jaw",    "head",   (0, 0.16, -0.40), (0, 0.14, -0.50)),
        ("tail1",  "root",   (0, 0.23, 0.14),  (0, 0.28, 0.27)),
        ("tail2",  "tail1",  (0, 0.28, 0.27),  (0, 0.33, 0.37)),
        ("tail3",  "tail2",  (0, 0.33, 0.37),  (0, 0.38, 0.45)),
        ("tail4",  "tail3",  (0, 0.38, 0.45),  (0, 0.38, 0.50)),
        ("FLU",    "chest",  (-0.14, 0.21, -0.22), (-0.17, 0.07, -0.25)),
        ("FLL",    "FLU",    (-0.17, 0.07, -0.25), (-0.20, 0.0, -0.27)),
        ("FRU",    "chest",  (0.14, 0.21, -0.22),  (0.17, 0.07, -0.25)),
        ("FRL",    "FRU",    (0.17, 0.07, -0.25),  (0.20, 0.0, -0.27)),
        ("HLU",    "root",   (-0.14, 0.21, 0.10),  (-0.17, 0.07, 0.10)),
        ("HLL",    "HLU",    (-0.17, 0.07, 0.10),  (-0.20, 0.0, 0.12)),
        ("HRU",    "root",   (0.14, 0.21, 0.10),   (0.17, 0.07, 0.10)),
        ("HRL",    "HRU",    (0.17, 0.07, 0.10),   (0.20, 0.0, 0.12)),
    ],
)

SPECIES["RAPTOR"] = dict(
    atk_time=0.7, leg_amp=0.50,
    bones=[
        ("root",   None,     (0, 0.31, 0.02),  (0, 0.36, -0.18)),
        ("chest",  "root",   (0, 0.36, -0.18), (0, 0.41, -0.30)),
        ("neck",   "chest",  (0, 0.41, -0.30), (0, 0.43, -0.38)),
        ("head",   "neck",   (0, 0.43, -0.38), (0, 0.42, -0.48)),
        ("jaw",    "head",   (0, 0.39, -0.36), (0, 0.37, -0.46)),
        ("tail1",  "root",   (0, 0.34, 0.14),  (0, 0.37, 0.30)),
        ("tail2",  "tail1",  (0, 0.37, 0.30),  (0, 0.41, 0.42)),
        ("tail3",  "tail2",  (0, 0.41, 0.42),  (0, 0.44, 0.50)),
        ("HLU",    "root",   (-0.10, 0.29, 0.10), (-0.12, 0.09, 0.12)),
        ("HLL",    "HLU",    (-0.12, 0.09, 0.12), (-0.14, 0.02, -0.04)),
        ("HRU",    "root",   (0.10, 0.29, -0.05), (0.12, 0.09, -0.03)),
        ("HRL",    "HRU",    (0.12, 0.09, -0.03), (0.15, 0.01, -0.12)),
        ("ALU",    "chest",  (-0.12, 0.35, -0.22), (-0.16, 0.28, -0.26)),
        ("ALL",    "ALU",    (-0.16, 0.28, -0.26), (-0.20, 0.22, -0.30)),
        ("ARU",    "chest",  (0.12, 0.35, -0.22),  (0.16, 0.28, -0.26)),
        ("ARL",    "ARU",    (0.16, 0.28, -0.26),  (0.20, 0.22, -0.30)),
    ],
)

SPECIES["SPINO"] = dict(
    atk_time=1.0, leg_amp=0.50,
    bones=[
        ("root",   None,     (0, 0.27, 0.05),  (0, 0.36, -0.05)),
        ("mid",    "root",   (0, 0.36, -0.05), (0, 0.34, -0.20)),
        ("chest",  "mid",    (0, 0.34, -0.20), (0, 0.38, -0.31)),
        ("neck",   "chest",  (0, 0.38, -0.31), (0, 0.38, -0.42)),
        ("head",   "neck",   (0, 0.38, -0.42), (0, 0.33, -0.50)),
        ("jaw",    "head",   (0, 0.31, -0.40), (0, 0.28, -0.50)),
        ("tail1",  "root",   (0, 0.31, 0.16),  (0, 0.34, 0.31)),
        ("tail2",  "tail1",  (0, 0.34, 0.31),  (0, 0.36, 0.43)),
        ("tail3",  "tail2",  (0, 0.36, 0.43),  (0, 0.36, 0.50)),
        ("HLU",    "root",   (-0.13, 0.25, 0.12), (-0.16, 0.08, 0.12)),
        ("HLL",    "HLU",    (-0.16, 0.08, 0.12), (-0.18, 0.02, -0.06)),
        ("HRU",    "root",   (0.13, 0.25, 0.12),  (0.16, 0.08, 0.12)),
        ("HRL",    "HRU",    (0.16, 0.08, 0.12),  (0.18, 0.02, -0.06)),
        ("ALU",    "chest",  (-0.12, 0.30, -0.25), (-0.14, 0.20, -0.30)),
        ("ALL",    "ALU",    (-0.14, 0.20, -0.30), (-0.16, 0.14, -0.33)),
        ("ARU",    "chest",  (0.12, 0.30, -0.25),  (0.14, 0.20, -0.30)),
        ("ARL",    "ARU",    (0.14, 0.20, -0.30),  (0.16, 0.14, -0.33)),
    ],
)

# ---- five more dinosaurs (second batch) ------------------------------------
SPECIES["BRACH"] = dict(
    atk_time=1.4, leg_amp=0.30,
    bones=[
        ("root",  None,    (0, 0.25, 0.04),  (0, 0.27, -0.20)),
        ("chest", "root",  (0, 0.29, -0.20), (0, 0.33, -0.28)),
        ("neck1", "chest", (0, 0.33, -0.28), (0, 0.40, -0.34)),
        ("neck2", "neck1", (0, 0.40, -0.34), (0, 0.45, -0.39)),
        ("neck3", "neck2", (0, 0.45, -0.39), (0, 0.47, -0.43)),
        ("head",  "neck3", (0, 0.47, -0.43), (0, 0.45, -0.50)),
        ("jaw",   "head",  (0, 0.42, -0.42), (0, 0.40, -0.50)),
        ("tail1", "root",  (0, 0.22, 0.16),  (0, 0.20, 0.30)),
        ("tail2", "tail1", (0, 0.20, 0.30),  (0, 0.17, 0.42)),
        ("tail3", "tail2", (0, 0.17, 0.42),  (0, 0.15, 0.50)),
        ("FLU",   "chest", (-0.12, 0.23, -0.27), (-0.14, 0.08, -0.27)),
        ("FLL",   "FLU",   (-0.14, 0.08, -0.27), (-0.16, 0.0, -0.29)),
        ("FRU",   "chest", (0.12, 0.23, -0.27),  (0.14, 0.08, -0.27)),
        ("FRL",   "FRU",   (0.14, 0.08, -0.27),  (0.16, 0.0, -0.29)),
        ("HLU",   "root",  (-0.12, 0.23, 0.04),  (-0.14, 0.08, 0.04)),
        ("HLL",   "HLU",   (-0.14, 0.08, 0.04),  (-0.16, 0.0, 0.02)),
        ("HRU",   "root",  (0.12, 0.23, 0.04),   (0.14, 0.08, 0.04)),
        ("HRL",   "HRU",   (0.14, 0.08, 0.04),   (0.16, 0.0, 0.02)),
    ],
)

SPECIES["TREX"] = dict(
    atk_time=1.0, leg_amp=0.45,
    bones=[
        ("root",  None,    (0, 0.35, 0.04),  (0, 0.38, -0.10)),
        ("chest", "root",  (0, 0.38, -0.14), (0, 0.42, -0.26)),
        ("neck",  "chest", (0, 0.42, -0.26), (0, 0.44, -0.34)),
        ("head",  "neck",  (0, 0.44, -0.34), (0, 0.42, -0.46)),
        ("jaw",   "head",  (0, 0.36, -0.32), (0, 0.33, -0.46)),
        ("tail1", "root",  (0, 0.33, 0.14),  (0, 0.32, 0.28)),
        ("tail2", "tail1", (0, 0.32, 0.28),  (0, 0.31, 0.40)),
        ("tail3", "tail2", (0, 0.31, 0.40),  (0, 0.30, 0.50)),
        ("HLU",   "root",  (-0.12, 0.33, 0.04), (-0.13, 0.10, 0.04)),
        ("HLL",   "HLU",   (-0.13, 0.10, 0.04), (-0.14, 0.01, -0.14)),
        ("HRU",   "root",  (0.12, 0.33, 0.04),  (0.13, 0.10, 0.04)),
        ("HRL",   "HRU",   (0.13, 0.10, 0.04),  (0.14, 0.01, -0.14)),
        ("ALU",   "chest", (-0.13, 0.33, -0.20), (-0.14, 0.26, -0.30)),
        ("ALL",   "ALU",   (-0.14, 0.26, -0.30), (-0.16, 0.22, -0.34)),
        ("ARU",   "chest", (0.13, 0.33, -0.20),  (0.14, 0.26, -0.30)),
        ("ARL",   "ARU",   (0.14, 0.26, -0.30),  (0.16, 0.22, -0.34)),
    ],
)

SPECIES["ALLO"] = dict(
    atk_time=0.8, leg_amp=0.50,
    bones=[
        ("root",  None,    (0, 0.36, 0.04),  (0, 0.38, -0.08)),
        ("chest", "root",  (0, 0.38, -0.16), (0, 0.40, -0.28)),
        ("neck",  "chest", (0, 0.40, -0.28), (0, 0.42, -0.36)),
        ("head",  "neck",  (0, 0.42, -0.36), (0, 0.41, -0.50)),
        ("jaw",   "head",  (0, 0.37, -0.34), (0, 0.36, -0.48)),
        ("tail1", "root",  (0, 0.34, 0.16),  (0, 0.34, 0.30)),
        ("tail2", "tail1", (0, 0.34, 0.30),  (0, 0.35, 0.40)),
        ("tail3", "tail2", (0, 0.35, 0.40),  (0, 0.36, 0.50)),
        ("HLU",   "root",  (-0.10, 0.34, 0.03), (-0.12, 0.10, 0.03)),
        ("HLL",   "HLU",   (-0.12, 0.10, 0.03), (-0.14, 0.01, -0.12)),
        ("HRU",   "root",  (0.10, 0.34, 0.03),  (0.12, 0.10, 0.03)),
        ("HRL",   "HRU",   (0.12, 0.10, 0.03),  (0.15, 0.01, -0.12)),
        ("ALU",   "chest", (-0.12, 0.33, -0.22), (-0.13, 0.25, -0.27)),
        ("ALL",   "ALU",   (-0.13, 0.25, -0.27), (-0.15, 0.20, -0.31)),
        ("ARU",   "chest", (0.12, 0.33, -0.22),  (0.13, 0.25, -0.27)),
        ("ARL",   "ARU",   (0.13, 0.25, -0.27),  (0.15, 0.20, -0.31)),
    ],
)

SPECIES["CERAT"] = dict(
    atk_time=0.9, leg_amp=0.50,
    bones=[
        ("root",  None,    (0, 0.24, 0.03),  (0, 0.26, -0.12)),
        ("chest", "root",  (0, 0.27, -0.14), (0, 0.28, -0.26)),
        ("neck",  "chest", (0, 0.28, -0.26), (0, 0.27, -0.34)),
        ("head",  "neck",  (0, 0.27, -0.34), (0, 0.25, -0.46)),
        ("jaw",   "head",  (0, 0.23, -0.33), (0, 0.21, -0.46)),
        ("tail1", "root",  (0, 0.22, 0.14),  (0, 0.20, 0.28)),
        ("tail2", "tail1", (0, 0.20, 0.28),  (0, 0.18, 0.40)),
        ("tail3", "tail2", (0, 0.18, 0.40),  (0, 0.16, 0.50)),
        ("HLU",   "root",  (-0.10, 0.23, 0.03), (-0.12, 0.07, 0.03)),
        ("HLL",   "HLU",   (-0.12, 0.07, 0.03), (-0.14, 0.0, -0.12)),
        ("HRU",   "root",  (0.10, 0.23, -0.03), (0.12, 0.07, -0.03)),
        ("HRL",   "HRU",   (0.12, 0.07, -0.03), (0.14, 0.0, -0.18)),
        ("ALU",   "chest", (-0.12, 0.25, -0.22), (-0.15, 0.18, -0.30)),
        ("ALL",   "ALU",   (-0.15, 0.18, -0.30), (-0.18, 0.14, -0.34)),
        ("ARU",   "chest", (0.12, 0.25, -0.22),  (0.15, 0.18, -0.30)),
        ("ARL",   "ARU",   (0.15, 0.18, -0.30),  (0.18, 0.14, -0.34)),
    ],
)

SPECIES["STEGO"] = dict(
    atk_time=1.2, leg_amp=0.35,
    bones=[
        ("root",   None,    (0, 0.32, 0.05),  (0, 0.34, -0.16)),
        ("plates", "root",  (0, 0.37, -0.04), (0, 0.40, 0.18)),
        ("chest",  "root",  (0, 0.34, -0.16), (0, 0.34, -0.28)),
        ("neck",   "chest", (0, 0.34, -0.28), (0, 0.31, -0.38)),
        ("head",   "neck",  (0, 0.31, -0.38), (0, 0.29, -0.47)),
        ("jaw",    "head",  (0, 0.26, -0.36), (0, 0.25, -0.46)),
        ("tail1",  "root",  (0, 0.30, 0.16),  (0, 0.31, 0.30)),
        ("tail2",  "tail1", (0, 0.31, 0.30),  (0, 0.32, 0.42)),
        ("tail3",  "tail2", (0, 0.32, 0.42),  (0, 0.34, 0.50)),
        ("FLU",    "chest", (-0.13, 0.22, -0.22), (-0.15, 0.07, -0.22)),
        ("FLL",    "FLU",   (-0.15, 0.07, -0.22), (-0.17, 0.0, -0.25)),
        ("FRU",    "chest", (0.13, 0.22, -0.22),  (0.15, 0.07, -0.22)),
        ("FRL",    "FRU",   (0.15, 0.07, -0.22),  (0.17, 0.0, -0.25)),
        ("HLU",    "root",  (-0.13, 0.24, 0.10),  (-0.15, 0.07, 0.10)),
        ("HLL",    "HLU",   (-0.15, 0.07, 0.10),  (-0.17, 0.0, 0.07)),
        ("HRU",    "root",  (0.13, 0.24, 0.10),   (0.15, 0.07, 0.10)),
        ("HRL",    "HRU",   (0.15, 0.07, 0.10),   (0.17, 0.0, 0.07)),
    ],
)

# ---- animation channels -----------------------------------------------------
# (bone, target 0=rotation 1=translation, axis 0=X 1=Y 2=Z, type, amplitude, phase)
#
# Gait: legs alternate (diagonal pairs for the four-legged, opposite legs for the two-legged).
# A thigh swings by +-A; its foot bone takes the same angle back, so the sole stays flat on the
# ground, and it lifts the toes only while its leg swings forward (K).
# The body bobs twice per cycle (once per footfall) and sways, yaws, rolls and pitches once per cycle.
# The chest counter-yaws and the head keeps facing forward, so only the body moves.
#
# Attacks use a wind-up (WIND), a strike (STRIKE) and a snap (SNAP) on the timeline of atk_time.
# Hurt is a stagger back and a flinch. Death rolls the body onto its side (T_DEATH, progress 0..1).
# Idle (T_IDLE, while standing still) is breathing, looking around and small head movements.

def gait(legs_, amp, knee):
    out = []
    for up, lo, ph in legs_:
        out.append((up, 0, 0, T_SIN, amp, ph))
        out.append((lo, 0, 0, T_SIN, -amp, ph))
        out.append((lo, 0, 0, T_POS, knee, ph))
    return out

def body(yaw, roll, sway, bob, pitch):
    return [
        ("root", 1, 1, T_SIN2, bob, 0.0),       # bob, two per cycle
        ("root", 1, 0, T_SIN, sway, 0.0),       # weight shift side to side
        ("root", 0, 1, T_SIN, yaw, 0.0),        # hips yaw
        ("root", 0, 2, T_SIN, roll, 0.0),       # roll
        ("root", 0, 0, T_SIN2, pitch, 0.0),     # pitch on each footfall
        ("chest", 0, 1, T_SIN, -0.6 * yaw, 0.0),  # chest counter-yaw
        ("head", 0, 1, T_SIN, -0.4 * yaw, 0.0),   # head keeps facing forward
    ]

def tail_wave(names, amps, step, idle_amp, base):
    out = []
    for i, (n, a) in enumerate(zip(names, amps)):
        out.append((n, 0, 1, T_SIN, a, base - step * i))   # starts against the hips, travels to the tip
        out.append((n, 0, 1, T_IDLE, idle_amp, 0.8 * i))
    return out

def death_channels(neck, tail1):
    return [
        ("root", 0, 2, T_DEATH, 1.35, 0.0),     # roll onto the side
        ("root", 1, 1, T_DEATH, 0.0, 0.0),      # lifts the body so the flank stays on the ground (fitted)
        ("root", 1, 1, T_DEATH_LIFT, 0.0, 0.0), # extra lift while the body rolls over (fitted)
        (neck, 0, 2, T_DEATH, -0.35, 0.0),      # neck goes limp
        ("head", 0, 2, T_DEATH, -0.25, 0.0),
        ("jaw", 0, 0, T_DEATH, -0.25, 0.0),     # mouth slack
        (tail1, 0, 2, T_DEATH, 0.15, 0.0),
    ]

QUAD = [("FLU", "FLL", 0.0), ("FRU", "FRL", math.pi), ("HLU", "HLL", math.pi), ("HRU", "HRL", 0.0)]
BIPED = [("HLU", "HLL", 0.0), ("HRU", "HRL", math.pi)]

CHANNELS = {}

CHANNELS["TRIC"] = (
    gait(QUAD, 0.40, 0.45)
    + body(0.02, 0.02, 0.010, 0.025, 0.015)
    + tail_wave(["tail1", "tail2", "tail3"], [0.08, 0.12, 0.16], 0.8, 0.05, math.pi)
    + [
        ("frill", 0, 0, T_SIN2, 0.05, 0.0),         # frill sways with the strides
        ("frill", 0, 1, T_IDLE, 0.04, 0.5),
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),        # breathing
        ("head", 0, 1, T_IDLE, 0.10, 1.0),          # looks around
        ("head", 0, 0, T_IDLE, 0.05, 2.0),          # sniffs
        # attack: step back, rear up, charge with the head, bite
        ("root", 1, 2, T_WIND, 0.05, 0.0),
        ("chest", 0, 0, T_WIND, 0.22, 0.0),
        ("root", 1, 2, T_STRIKE, -0.10, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.60, 0.0),
        ("head", 0, 0, T_STRIKE, -0.28, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.55, 0.0),
        # hurt: stagger back and flinch
        ("root", 1, 2, T_HURT, 0.05, 0.0),
        ("chest", 0, 0, T_HURT, -0.15, 0.0),
        ("head", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["ANKY"] = (
    gait(QUAD, 0.35, 0.40)
    + body(0.015, 0.015, 0.008, 0.020, 0.010)
    + tail_wave(["tail1", "tail2", "tail3", "tail4"], [0.10, 0.14, 0.18, 0.20], 0.8, 0.05, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.08, 1.0),
        ("head", 0, 0, T_IDLE, 0.04, 2.0),
        # attack: rear, twist the body into a tail-club swing, bite
        ("chest", 0, 0, T_WIND, 0.15, 0.0),
        ("root", 0, 1, T_STRIKE, 0.15, 0.0),
        ("tail2", 0, 1, T_STRIKE, 0.35, 0.0),
        ("tail3", 0, 1, T_STRIKE, 0.90, 0.0),
        ("tail4", 0, 1, T_STRIKE, 0.50, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.25, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.50, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.04, 0.0),
        ("chest", 0, 0, T_HURT, -0.15, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["RAPTOR"] = (
    gait(BIPED, 0.50, 0.60)
    + body(0.05, 0.04, 0.012, 0.030, 0.050)
    + [
        ("ALU", 0, 0, T_SIN, 0.15, math.pi),    # arms swing against the legs
        ("ARU", 0, 0, T_SIN, 0.15, 0.0),
    ]
    + tail_wave(["tail1", "tail2", "tail3"], [0.10, 0.14, 0.18], 0.9, 0.05, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.10, 1.0),
        ("ALU", 0, 0, T_IDLE, 0.10, 0.5),       # arms twitch while standing
        ("ARU", 0, 0, T_IDLE, 0.10, 2.0),
        # attack: crouch, lunge, bite, claw swipe
        ("root", 1, 2, T_WIND, 0.04, 0.0),
        ("chest", 0, 0, T_WIND, 0.20, 0.0),
        ("root", 1, 2, T_STRIKE, -0.12, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.35, 0.0),
        ("head", 0, 0, T_STRIKE, -0.15, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.60, 0.0),
        ("ALU", 0, 0, T_STRIKE, 0.90, 0.0),
        ("ARU", 0, 0, T_STRIKE, 0.90, 0.0),
        ("chest", 0, 1, T_STRIKE, 0.12, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.04, 0.0),
        ("chest", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["SPINO"] = (
    gait(BIPED, 0.50, 0.55)
    + body(0.03, 0.03, 0.012, 0.030, 0.040)
    + [
        ("ALU", 0, 0, T_SIN, 0.12, math.pi),
        ("ARU", 0, 0, T_SIN, 0.12, 0.0),
        ("mid", 0, 2, T_SIN2, 0.03, 0.0),       # sail sways
        ("mid", 0, 0, T_IDLE, 0.02, 0.0),       # sail breathes
    ]
    + tail_wave(["tail1", "tail2", "tail3"], [0.07, 0.10, 0.14], 0.8, 0.04, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.08, 1.0),
        ("ALU", 0, 0, T_IDLE, 0.08, 0.7),
        ("ARU", 0, 0, T_IDLE, 0.08, 2.2),
        # attack: crouch, lunge, bite, claw swipe
        ("root", 1, 2, T_WIND, 0.04, 0.0),
        ("chest", 0, 0, T_WIND, 0.18, 0.0),
        ("root", 1, 2, T_STRIKE, -0.10, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.45, 0.0),
        ("head", 0, 0, T_STRIKE, -0.20, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.60, 0.0),
        ("ALU", 0, 0, T_STRIKE, 0.80, 0.0),
        ("ARU", 0, 0, T_STRIKE, 0.80, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.05, 0.0),
        ("chest", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

# ---- channels of the second batch ------------------------------------------
CHANNELS["BRACH"] = (
    gait(QUAD, 0.30, 0.35)
    + body(0.010, 0.010, 0.006, 0.020, 0.008)
    + tail_wave(["tail1", "tail2", "tail3"], [0.10, 0.16, 0.22], 0.7, 0.06, math.pi)
    + [
        ("neck1", 0, 0, T_SIN2, 0.03, 0.0),     # the long neck nods with each step
        ("head", 0, 0, T_SIN2, 0.04, 0.5),
        ("neck1", 0, 1, T_IDLE, 0.05, 0.0),     # idle: the neck sways slowly
        ("neck2", 0, 1, T_IDLE, 0.06, 0.8),
        ("neck3", 0, 1, T_IDLE, 0.05, 1.6),
        ("chest", 0, 0, T_IDLE, 0.015, 0.0),
        ("head", 0, 1, T_IDLE, 0.12, 1.0),
        ("jaw", 0, 0, T_IDLE, 0.03, 2.0),
        # defence: a slow tail whip (a giant does not chase)
        ("root", 0, 1, T_STRIKE, 0.08, 0.0),
        ("tail2", 0, 1, T_STRIKE, 0.50, 0.0),
        ("tail3", 0, 1, T_STRIKE, 0.80, 0.0),
        # hurt: the neck jerks back
        ("neck1", 0, 0, T_HURT, -0.12, 0.0),
        ("chest", 0, 0, T_HURT, -0.08, 0.0),
    ]
    + death_channels("neck1", "tail1")
)

CHANNELS["TREX"] = (
    gait(BIPED, 0.45, 0.55)
    + body(0.03, 0.02, 0.010, 0.03, 0.05)
    + [
        ("ALU", 0, 0, T_SIN, 0.05, math.pi),    # the tiny arms barely move
        ("ARU", 0, 0, T_SIN, 0.05, 0.0),
    ]
    + tail_wave(["tail1", "tail2", "tail3"], [0.08, 0.12, 0.16], 0.8, 0.04, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.10, 1.0),
        ("ALU", 0, 0, T_IDLE, 0.05, 0.5),
        ("ARU", 0, 0, T_IDLE, 0.05, 2.0),
        # attack: crouch, lunge, bite
        ("root", 1, 2, T_WIND, 0.05, 0.0),
        ("chest", 0, 0, T_WIND, 0.20, 0.0),
        ("root", 1, 2, T_STRIKE, -0.12, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.40, 0.0),
        ("head", 0, 0, T_STRIKE, -0.25, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.70, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.05, 0.0),
        ("chest", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["ALLO"] = (
    gait(BIPED, 0.50, 0.60)
    + body(0.04, 0.03, 0.012, 0.03, 0.045)
    + [
        ("ALU", 0, 0, T_SIN, 0.12, math.pi),
        ("ARU", 0, 0, T_SIN, 0.12, 0.0),
    ]
    + tail_wave(["tail1", "tail2", "tail3"], [0.10, 0.14, 0.18], 0.9, 0.05, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.10, 1.0),
        ("ALU", 0, 0, T_IDLE, 0.08, 0.5),
        ("ARU", 0, 0, T_IDLE, 0.08, 2.0),
        # attack: crouch, lunge, claw swipe, bite
        ("root", 1, 2, T_WIND, 0.04, 0.0),
        ("chest", 0, 0, T_WIND, 0.18, 0.0),
        ("root", 1, 2, T_STRIKE, -0.10, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.35, 0.0),
        ("head", 0, 0, T_STRIKE, -0.15, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.60, 0.0),
        ("ALU", 0, 0, T_STRIKE, 0.90, 0.0),
        ("ARU", 0, 0, T_STRIKE, 0.90, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.04, 0.0),
        ("chest", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["CERAT"] = (
    gait(BIPED, 0.48, 0.55)
    + body(0.035, 0.03, 0.012, 0.03, 0.04)
    + [
        ("ALU", 0, 0, T_SIN, 0.10, math.pi),
        ("ARU", 0, 0, T_SIN, 0.10, 0.0),
    ]
    + tail_wave(["tail1", "tail2", "tail3"], [0.10, 0.14, 0.18], 0.9, 0.05, math.pi)
    + [
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.09, 1.0),
        ("ALU", 0, 0, T_IDLE, 0.07, 0.5),
        ("ARU", 0, 0, T_IDLE, 0.07, 2.0),
        # attack: crouch, lunge, bite, claw swipe
        ("root", 1, 2, T_WIND, 0.04, 0.0),
        ("chest", 0, 0, T_WIND, 0.18, 0.0),
        ("root", 1, 2, T_STRIKE, -0.10, 0.0),
        ("neck", 0, 0, T_STRIKE, -0.30, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.55, 0.0),
        ("ALU", 0, 0, T_STRIKE, 0.70, 0.0),
        ("ARU", 0, 0, T_STRIKE, 0.70, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.04, 0.0),
        ("chest", 0, 0, T_HURT, -0.12, 0.0),
    ]
    + death_channels("neck", "tail1")
)

CHANNELS["STEGO"] = (
    gait(QUAD, 0.35, 0.40)
    + body(0.012, 0.015, 0.008, 0.020, 0.010)
    + tail_wave(["tail1", "tail2", "tail3"], [0.10, 0.14, 0.18], 0.8, 0.05, math.pi)
    + [
        ("plates", 0, 2, T_SIN2, 0.03, 0.0),    # the plates sway with the walk
        ("plates", 0, 0, T_IDLE, 0.02, 0.0),    # and breathe while standing
        ("chest", 0, 0, T_IDLE, 0.012, 0.0),
        ("head", 0, 1, T_IDLE, 0.08, 1.0),
        # defence: the thagomizer tail swings, the jaw snaps
        ("root", 0, 1, T_STRIKE, 0.10, 0.0),
        ("tail2", 0, 1, T_STRIKE, 0.45, 0.0),
        ("tail3", 0, 1, T_STRIKE, 1.00, 0.0),
        ("jaw", 0, 0, T_SNAP, -0.35, 0.0),
        # hurt
        ("root", 1, 2, T_HURT, 0.04, 0.0),
        ("chest", 0, 0, T_HURT, -0.10, 0.0),
    ]
    + death_channels("neck", "tail1")
)

# ---- geometry helpers --------------------------------------------------------
def seg_dist(p, a, b):
    ab = b - a
    t = np.clip(((p - a) @ ab) / max(float(ab @ ab), 1e-12), 0.0, 1.0)
    q = a + t[:, None] * ab
    return np.linalg.norm(p - q, axis=1)

def dense_weights(pos, bones, power, eps):
    d = np.zeros((len(pos), len(bones)))
    for i, (_, _, j, tip) in enumerate(bones):
        d[:, i] = seg_dist(pos, np.array(j, float), np.array(tip, float))
    inv = 1.0 / (d + eps) ** power
    return inv / inv.sum(1, keepdims=True)

def mesh_neighbours(tris, n):
    nbrs = [set() for _ in range(n)]
    for a, b, c in tris:
        nbrs[a].update((b, c)); nbrs[b].update((a, c)); nbrs[c].update((a, b))
    return [np.array(sorted(s), dtype=np.int64) for s in nbrs]

def skin_weights(pos, bones, tris):
    """Distance weights to every bone segment, then smoothed over the mesh so that a joint
    blends over a band of vertices instead of a sharp seam (sharp seams tear when a joint bends)."""
    W = dense_weights(pos, bones, WEIGHT_POWER, WEIGHT_EPS)
    nbrs = mesh_neighbours(tris, len(pos))
    for _ in range(WEIGHT_SMOOTH_ITERS):
        avg = np.empty_like(W)
        for v in range(len(W)):
            avg[v] = W[nbrs[v]].mean(0)
        W = 0.5 * W + 0.5 * avg
    idx = np.argsort(-W, axis=1)[:, :4]
    w = np.take_along_axis(W, idx, 1)
    w = w / w.sum(1, keepdims=True)
    return idx, w

def quantize(w):
    q = np.round(w * 255).astype(np.int64)
    diff = 255 - q.sum(1)
    q[np.arange(len(q)), np.argmax(q, 1)] += diff
    return np.clip(q, 0, 255)

def smooth_normals(pos, idx):
    n = np.zeros_like(pos)
    a, b, c = pos[idx[:, 0]], pos[idx[:, 1]], pos[idx[:, 2]]
    fn = np.cross(b - a, c - a)
    for k in range(3):
        np.add.at(n, idx[:, k], fn)
    ln = np.linalg.norm(n, axis=1, keepdims=True)
    return n / np.maximum(ln, 1e-12)

# ---- pose (port of SkinModel.pose) -------------------------------------------
def smooth01(v):
    t = min(1.0, max(0.0, v))
    return t * t * (3 - 2 * t)

def curve(kind, u):
    def sstep(a, b, v):
        t = min(1.0, max(0.0, (v - a) / (b - a)))
        return t * t * (3 - 2 * t)
    if kind == T_STRIKE:
        return sstep(0.18, 0.42, u) * (1 - sstep(0.55, 0.95, u))
    if kind == T_WIND:
        return sstep(0.0, 0.2, u) * (1 - sstep(0.2, 0.4, u))
    if kind == T_SNAP:
        return sstep(0.04, 0.32, u) * (1 - sstep(0.40, 0.50, u))
    return 0.0

def rot_matrix(ax, ay, az):
    cx, sx = math.cos(ax), math.sin(ax)
    cy, sy = math.cos(ay), math.sin(ay)
    cz, sz = math.cos(az), math.sin(az)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx

def pose(sp, g, mv, atk_t, hurt, idle, death):
    bones = sp["bones"]
    nb = len(bones)
    rot = np.zeros((nb, 3)); trn = np.zeros((nb, 3))
    atk_u = min(1.0, atk_t / sp["atk_time"]) if (atk_t >= 0 and sp["atk_time"] > 0) else -1.0
    for (bn, tgt, axis, typ, amp, ph) in sp["_ch"]:
        b = sp["_bi"][bn]
        if typ == T_SIN: v = amp * math.sin(g + ph) * mv
        elif typ == T_SIN2: v = amp * math.sin(2 * g + ph) * mv
        elif typ == T_POS: v = amp * max(0.0, math.sin(g + ph)) * mv
        elif typ in (T_STRIKE, T_WIND, T_SNAP): v = amp * curve(typ, atk_u) if atk_u >= 0 else 0.0
        elif typ == T_HURT: v = amp * hurt
        elif typ == T_IDLE: v = amp * math.sin(idle * IDLE_W + ph) * (1 - mv)
        elif typ == T_DEATH: v = amp * smooth01(death)
        elif typ == T_DEATH_LIFT: v = amp * math.sin(math.pi * death)
        else: v = amp
        (rot if tgt == 0 else trn)[b, axis] += v
    WR = [None] * nb; WT = [None] * nb; M = np.zeros((nb, 3, 4))
    for i, (_, par, j, _) in enumerate(bones):
        R = rot_matrix(*rot[i])
        jn = np.array(j, float)
        if par is None:
            WR[i] = R; WT[i] = jn + trn[i]
        else:
            p = sp["_bi"][par]
            lt = jn - np.array(bones[p][2], float) + trn[i]
            WR[i] = WR[p] @ R
            WT[i] = WR[p] @ lt + WT[p]
        M[i, :, :3] = WR[i]
        M[i, :, 3] = WT[i] - WR[i] @ jn
    return M

def skin(sp, pos, idx, w, M):
    p4 = np.concatenate([pos, np.ones((len(pos), 1))], 1)
    out = np.zeros_like(pos)
    for k in range(4):
        mats = M[idx[:, k]]
        out += w[:, k:k+1] * np.einsum("nij,nj->ni", mats, p4)
    return out

def fit_death_lift(sp, pos, idx, w):
    """Sets the two root-lift amplitudes so that no vertex goes below the ground at any stage of the fall."""
    ch = list(sp["_ch"])
    keys = [i for i, c in enumerate(ch) if c[0] == "root" and c[1] == 1 and c[2] == 1 and c[3] in (T_DEATH, T_DEATH_LIFT)]
    def set_amps(a_end, a_bump):
        new = list(ch)
        for i in keys:
            bn, tg, ax, typ, amp, ph = ch[i]
            new[i] = (bn, tg, ax, typ, a_end if typ == T_DEATH else a_bump, ph)
        sp["_ch"] = new
    set_amps(0.0, 0.0)
    ds = np.linspace(0.0, 1.0, 41)
    need = np.array([max(0.0, -float(skin(sp, pos, idx, w, pose(sp, 0, 0, -1.0, 0.0, 0.0, d))[:, 1].min())) for d in ds])
    a_end = float(need[-1])
    s = np.array([smooth01(d) for d in ds])
    bump = np.sin(np.pi * ds)
    resid = need - a_end * s
    mask = bump > 0.2
    a_bump = max(0.0, float(np.max(resid[mask] / bump[mask]))) if mask.any() else 0.0
    set_amps(a_end, a_bump)
    return a_end, a_bump

def prepare(key):
    sp = SPECIES[key]
    sp["_bi"] = {b[0]: i for i, b in enumerate(sp["bones"])}
    sp["_ch"] = CHANNELS[key]
    return sp

# ---- build -------------------------------------------------------------------
def build(key, out_dir):
    sp = prepare(key)
    pos, uv, tris, png = load_oriented(key)
    bones = sp["bones"]
    nb = len(bones)
    assert nb <= MAX_BONES, key
    idx, w = skin_weights(pos, bones, tris)
    wq = quantize(w)
    fit_death_lift(sp, pos, idx, w)

    # lift: how far the lowest vertex dips below the feet over one full walk cycle at full speed
    lowest = 0.0
    for g in np.linspace(0, 2 * math.pi, 49)[:-1]:
        M = pose(sp, g, 1.0, -1.0, 0.0, 0.0, 0.0)
        lowest = min(lowest, float(skin(sp, pos, idx, w, M)[:, 1].min()))
    lift = -lowest

    leg_top = bones[sp["_bi"]["HLU"] if "HLU" in sp["_bi"] else sp["_bi"]["FLU"]][2]
    leg_low = bones[sp["_bi"]["HLL"] if "HLL" in sp["_bi"] else sp["_bi"]["FLL"]][2]
    leg_len = math.dist(leg_top, leg_low)
    stride = 4.0 * leg_len * math.sin(sp["leg_amp"])

    max_y = float(pos[:, 1].max())
    minx, maxx = float(pos[:, 0].min()), float(pos[:, 0].max())
    minz, maxz = float(pos[:, 2].min()), float(pos[:, 2].max())
    hip_h = float(bones[0][2][1])

    nrm = smooth_normals(pos, tris)
    nv = len(pos)
    vb = bytearray()
    nor16 = np.clip(np.round(nrm * 32767), -32767, 32767).astype("<i2")
    bi = idx.astype(np.uint8)
    for v in range(nv):
        vb += struct.pack("<3f", *pos[v].astype(np.float32))
        vb += nor16[v].tobytes()
        vb += b"\x00\x00"
        vb += struct.pack("<2f", float(uv[v, 0]), float(uv[v, 1]))
        vb += bytes(bi[v].tolist())
        vb += bytes(wq[v].astype(np.uint8).tolist())
    assert len(vb) == nv * 36 and nv < 65536
    ib = tris.astype("<u2").tobytes()

    head = b"DINO" + struct.pack("<H", 1) + struct.pack("<iiHH", nv, tris.size, nb, len(sp["_ch"]))
    head += struct.pack("<9f", max_y, minx, maxx, minz, maxz, stride, sp["atk_time"], hip_h, lift)
    for i, (_, par, j, _) in enumerate(bones):
        head += struct.pack("<i3f", -1 if par is None else sp["_bi"][par], *[float(x) for x in j])
    for (bn, tgt, axis, typ, amp, ph) in sp["_ch"]:
        head += struct.pack("<BBBBff", sp["_bi"][bn], tgt, axis, typ, amp, ph)
    data = head + bytes(vb) + ib
    open(f"{out_dir}/dino_{key.lower()}.bin", "wb").write(data)
    open(f"{out_dir}/dino_{key.lower()}.png", "wb").write(png)
    return dict(key=key, verts=nv, tris=len(tris), bones=nb, channels=len(sp["_ch"]),
                lift=round(lift, 4), stride=round(stride, 4), bytes=len(data))

if __name__ == "__main__":
    # usage: python3 tools__build_dino.py <folder with the four GLB files> <output folder>
    src_dir, out = (sys.argv[1], sys.argv[2]) if len(sys.argv) > 2 else (".", ".")
    SRC = src_dir.rstrip("/") + "/"
    for k in ["TRIC", "ANKY", "RAPTOR", "SPINO", "BRACH", "TREX", "ALLO", "CERAT", "STEGO"]:
        print(build(k, out))
