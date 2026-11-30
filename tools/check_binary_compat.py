#!/usr/bin/env python3
"""Checks that a built mod jar only references Minecraft members that exist in a given client jar.

Every class / method / field reference to net.minecraft.* or com.mojang.* found in the mod's
bytecode (plus the members its mixins target) is resolved against the client jar, following
superclasses and interfaces. Used to confirm that the 26.1 build (compiled against 26.1.2) also
runs on 26.1 and 26.1.1.

usage: python3 tools/check_binary_compat.py <mod.jar> <minecraft-client.jar> [more client jars...]
"""
import re
import subprocess
import sys
import tempfile
import zipfile

GAME = ("net/minecraft/", "com/mojang/blaze3d/", "com/mojang/renderpearl/")
REF = re.compile(r"= (Methodref|InterfaceMethodref|Fieldref)\s+\S+\s+// ([\w/$]+)\.(\"?[\w<>$]+\"?):(\S+)")
CLASS_REF = re.compile(r"= Class\s+\S+\s+// ([\w/$]+)")

# Members targeted by the mixins (owner, name, descriptor-prefix); keep in sync with mixin/*.java.
MIXIN_TARGETS = [
    ("net/minecraft/client/KeyboardHandler", "keyPress", "(JILnet/minecraft/client/input/KeyEvent;)V"),
    ("net/minecraft/client/MouseHandler", "onButton", "(JLnet/minecraft/client/input/MouseButtonInfo;I)V"),
    ("net/minecraft/client/MouseHandler", "onScroll", "(JDD)V"),
    ("net/minecraft/client/Minecraft", "tick", "()V"),
    ("net/minecraft/world/entity/LivingEntity", "handleDamageEvent", "(Lnet/minecraft/world/damagesource/DamageSource;)V"),
    ("net/minecraft/client/player/LocalPlayer", "hurtTo", "(F)V"),
    ("net/minecraft/client/multiplayer/ClientPacketListener", "handleSetEntityMotion", None),
    ("net/minecraft/client/multiplayer/ClientPacketListener", "handleExplosion", None),
    ("net/minecraft/client/multiplayer/ClientPacketListener", "handlePlayerCombatKill", None),
    ("net/minecraft/client/gui/screens/Screen", "extractRenderStateWithTooltipAndSubtitles",
     "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
    ("net/minecraft/client/KeyMapping", "key", "Lcom/mojang/blaze3d/platform/InputConstants$Key;"),
]


def javap(classpath, names, flags):
    out = subprocess.run(["javap", *flags, "-cp", classpath, *names], capture_output=True, text=True)
    return out.stdout


class GameJar:
    def __init__(self, path):
        self.path = path
        self.names = set(n[:-6] for n in zipfile.ZipFile(path).namelist() if n.endswith(".class"))
        self.cache = {}

    def info(self, cls):
        """(super, interfaces, {(name, desc)}) for a class, or None if missing."""
        if cls in self.cache:
            return self.cache[cls]
        if cls not in self.names:
            self.cache[cls] = None
            return None
        text = javap(self.path, [cls.replace("/", ".")], ["-p", "-s"])
        header = next((l for l in text.splitlines() if re.search(r"\b(class|interface|enum|record)\b", l) and "{" in l), "")
        sup = re.search(r"extends ([\w.$<>, ?]+?)(?: implements|\s*\{)", header)
        impl = re.search(r"implements ([\w.$<>, ?]+?)\s*\{", header)
        strip = lambda t: re.sub(r"<.*?>", "", t).strip().replace(".", "/")
        supers = [strip(s) for s in re.sub(r"<[^<>]*>", "", sup.group(1)).split(",")] if sup else []
        interfaces = [strip(s) for s in re.sub(r"<[^<>]*>", "", impl.group(1)).split(",")] if impl else []
        members = set()
        lines = text.splitlines()
        for i, line in enumerate(lines):
            m = re.match(r"\s+descriptor: (\S+)", line)
            if m and i > 0:
                decl = lines[i - 1]
                name = re.search(r"([\w$<>]+)\s*\(", decl)
                if name is None:
                    name = re.search(r"([\w$]+);\s*$", decl)
                if name:
                    n = name.group(1)
                    if "(" in decl and n == cls.split("/")[-1]:
                        n = "<init>"  # constructors are printed with the class name
                    members.add((n, m.group(1)))
        self.cache[cls] = (supers, interfaces, members)
        return self.cache[cls]

    def has_member(self, cls, name, desc, seen=None):
        seen = seen or set()
        if cls in seen:
            return False
        seen.add(cls)
        info = self.info(cls)
        if info is None:
            return not cls.startswith(GAME)  # JDK / library class: assume fine
        supers, interfaces, members = info
        if any(n == name and (desc is None or d.startswith(desc)) for n, d in members):
            return True
        return any(self.has_member(s, name, desc, seen) for s in supers + interfaces)


def mod_refs(mod_jar):
    refs, classes = set(), set()
    with tempfile.TemporaryDirectory() as tmp:
        z = zipfile.ZipFile(mod_jar)
        names = [n for n in z.namelist() if n.endswith(".class") and "/fabric/" not in n and "/neoforge/" not in n]
        z.extractall(tmp, names)
        text = javap(tmp, [n[:-6].replace("/", ".") for n in names], ["-v", "-p"])
    for kind, owner, name, desc in REF.findall(text):
        if owner.startswith(GAME):
            refs.add((owner, name.strip('"'), desc))
    for owner in CLASS_REF.findall(text):
        if owner.startswith(GAME):
            classes.add(owner)
    return refs, classes


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(2)
    refs, classes = mod_refs(sys.argv[1])
    ok = True
    for game_path in sys.argv[2:]:
        game = GameJar(game_path)
        missing = [c for c in sorted(classes) if c not in game.names]
        missing += ["%s.%s%s" % r for r in sorted(refs) if not game.has_member(*r)]
        missing += ["mixin target %s.%s" % (o, n) for o, n, d in MIXIN_TARGETS if not game.has_member(o, n, d)]
        status = "OK" if not missing else "MISSING %d" % len(missing)
        print("%s: %d classes, %d members, %d mixin targets -> %s"
              % (game_path, len(classes), len(refs), len(MIXIN_TARGETS), status))
        for m in missing:
            print("    " + m)
        ok &= not missing
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
