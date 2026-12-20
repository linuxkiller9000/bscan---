#!/usr/bin/env python3
"""Every setting must reach the thing it claims to control.

Two ways a switch can lie, both checked here:

1. A preference key declared in the store that the store itself never reads - stored, never loaded.
2. A setting the store exposes (a field of ProcessingPreferences, or a property of the store) that nothing outside the
   store and the settings screen ever reads - shown, saved, and acted on by nothing.

That second shape is what "Sequential single-page processing" was until it was removed.

    python3 tools/check-settings.py            # exits 1 on either shape
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
JAVA = os.path.join(HERE, "..", "android", "app", "src", "main", "java")
PREFS_DIR = os.path.join(JAVA, "com", "bscan", "app", "core", "data", "preferences")
STORE = os.path.join(PREFS_DIR, "PreferencesStore.kt")
MODEL = os.path.join(JAVA, "com", "bscan", "app", "core", "model", "ProcessingPreferences.kt")
SETTINGS_DIR = os.path.join(JAVA, "com", "bscan", "app", "feature", "settings")


def main_sources():
    for base, _dirs, files in os.walk(JAVA):
        for name in files:
            if name.endswith(".kt"):
                yield os.path.join(base, name)


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def main():
    for path in (STORE, MODEL):
        if not os.path.exists(path):
            print("not found: " + path)
            return 2
    store = strip_comments(open(STORE, encoding="utf-8").read())
    model = strip_comments(open(MODEL, encoding="utf-8").read())

    keys = re.findall(r'const val (KEY_[A-Z0-9_]+)\s*=\s*"([^"]*)"', store)
    if not keys:
        print("no KEY_ constants found; the check would pass on nothing")
        return 2

    # 1. Is each key read anywhere in the store beyond its own declaration?
    dead_keys = []
    for name, value in keys:
        uses = len(re.findall(r"\b" + name + r"\b", store))
        if uses <= 1:
            dead_keys.append((name, value))

    # 2. Does each exposed setting get read by code that is not the store and not the settings screen?
    fields = re.findall(r"^\s*val ([a-zA-Z][A-Za-z0-9]*)\s*:", model, flags=re.M)
    props = re.findall(r"^\s*val ([a-zA-Z][A-Za-z0-9]*)\s*:", store, flags=re.M)
    exposed = sorted(set(fields) | set(props))

    readers = {name: 0 for name in exposed}
    for path in main_sources():
        if os.path.abspath(path) in (os.path.abspath(STORE), os.path.abspath(MODEL)):
            continue
        if os.path.abspath(path).startswith(os.path.abspath(SETTINGS_DIR) + os.sep):
            continue
        text = strip_comments(open(path, encoding="utf-8").read())
        for name in exposed:
            readers[name] += len(re.findall(r"\b" + name + r"\b", text))

    dead_settings = [name for name in exposed if readers[name] == 0]

    print("%d preference keys, %d exposed settings" % (len(keys), len(exposed)))
    for name, value in dead_keys:
        print("  KEY NEVER READ IN THE STORE  %-28s \"%s\"" % (name, value))
    for name in dead_settings:
        print("  SETTING REACHES NOTHING      %s" % name)
    if dead_keys or dead_settings:
        print("\nA setting that reaches nothing is a switch that does nothing. Make it act or remove it.")
        return 1
    print("every key is read by the store and every exposed setting is read outside the settings screen")
    return 0


if __name__ == "__main__":
    sys.exit(main())
