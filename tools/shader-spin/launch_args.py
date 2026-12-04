#!/usr/bin/env python3
"""Print the java argv for a vanilla Minecraft 26.3 client, one argument per NUL byte.

Reads the version JSON (26.3.json) the way the official launcher does: it keeps the
libraries whose rules allow linux, builds the classpath from the libraries directory,
and expands the jvm/game argument templates.

usage: launch_args.py VERSION_JSON LIBRARIES_DIR CLIENT_JAR GAME_DIR ASSETS_DIR NATIVES_DIR [WORLD]

Run with python3 -I. Offline account: username cimtest, userType legacy, accessToken 0.
"""
import json
import os
import sys

FEATURES_BASE = {"has_custom_resolution": True}


def rule_matches(rule, features):
    osr = rule.get("os")
    if osr:
        if osr.get("name") not in (None, "linux"):
            return False
        if "arch" in osr and osr["arch"] not in ("x86_64", "amd64"):
            return False
    for key, want in rule.get("features", {}).items():
        if features.get(key, False) != want:
            return False
    return True


def allowed(rules, features):
    if not rules:
        return True
    result = False
    for rule in rules:
        if rule_matches(rule, features):
            result = rule.get("action") == "allow"
    return result


def expand(value, subst):
    out = value
    for key, val in subst.items():
        out = out.replace("${" + key + "}", val)
    return out


def main():
    version_json, libs_dir, client_jar, game_dir, assets_dir, natives_dir = sys.argv[1:7]
    world = sys.argv[7] if len(sys.argv) > 7 else ""
    features = dict(FEATURES_BASE)
    features["is_quick_play_singleplayer"] = bool(world)
    features["has_quick_plays_support"] = bool(world)

    with open(version_json, encoding="utf-8") as fh:
        ver = json.load(fh)

    classpath = []
    for lib in ver["libraries"]:
        if not allowed(lib.get("rules"), features):
            continue
        art = lib.get("downloads", {}).get("artifact")
        if not art:
            continue
        path = os.path.join(libs_dir, art["path"])
        if not os.path.isfile(path):
            sys.exit("missing library: " + path)
        classpath.append(path)
    classpath.append(client_jar)

    subst = {
        "natives_directory": natives_dir,
        "launcher_name": "cimtest",
        "launcher_version": "1",
        "classpath": ":".join(classpath),
        "auth_player_name": "cimtest",
        "version_name": ver["id"],
        "game_directory": game_dir,
        "assets_root": assets_dir,
        "assets_index_name": ver["assetIndex"]["id"],
        "auth_uuid": "00000000000000000000000000000001",
        "auth_access_token": "0",
        "clientid": "",
        "auth_xuid": "",
        "user_type": "legacy",
        "version_type": "release",
        "resolution_width": "1280",
        "resolution_height": "720",
        "quickPlaySingleplayer": world,
        "quickPlayPath": "",
        "quickPlayMultiplayer": "",
        "quickPlayRealms": "",
    }

    argv = []

    def add(entry):
        if isinstance(entry, dict):
            if not allowed(entry.get("rules"), features):
                return
            value = entry["value"]
            for item in (value if isinstance(value, list) else [value]):
                argv.append(expand(item, subst))
        else:
            argv.append(expand(entry, subst))

    for entry in ver["arguments"]["jvm"]:
        add(entry)
    argv.extend(["-Xmx2G", "-Xms512M", "-XX:-UsePerfData"])
    argv.append(ver["mainClass"])
    for entry in ver["arguments"]["game"]:
        add(entry)

    # Drop "--flag" "" pairs left by empty placeholders (clientId, xuid, quickPlayPath ...).
    cleaned = []
    i = 0
    while i < len(argv):
        if argv[i].startswith("--") and i + 1 < len(argv) and argv[i + 1] == "":
            i += 2
            continue
        cleaned.append(argv[i])
        i += 1

    sys.stdout.write("\0".join(cleaned))


if __name__ == "__main__":
    main()
