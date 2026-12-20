#!/usr/bin/env python3
"""Every string the app asks for must exist in English and in Arabic.

A missing Arabic entry is not a crash - the app falls back to English - but it is a half-translated screen he will see
in his own language, and a missing English entry is a crash. This check fails when a referenced string is missing from
either file, and when an Arabic plural is missing any of the six forms Arabic actually uses.

    python3 tools/check-strings.py
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "android", "app", "src", "main", "res")
JAVA = os.path.join(HERE, "..", "android", "app", "src", "main", "java")
ARABIC_FORMS = ["zero", "one", "two", "few", "many", "other"]


def names(path):
    root = ET.parse(path).getroot()
    strings, plurals = {}, {}
    for child in root:
        name = child.get("name")
        if child.tag == "string":
            strings[name] = child.text or ""
        elif child.tag == "plurals":
            plurals[name] = {item.get("quantity") for item in child}
    return strings, plurals


def references():
    used_strings, used_plurals = set(), set()
    for base, _dirs, files in os.walk(JAVA):
        for name in files:
            if not name.endswith(".kt"):
                continue
            text = open(os.path.join(base, name), encoding="utf-8").read()
            used_strings.update(re.findall(r"\bR\.string\.([a-z0-9_]+)", text))
            used_plurals.update(re.findall(r"\bR\.plurals\.([a-z0-9_]+)", text))
    return used_strings, used_plurals


def main():
    en = os.path.join(RES, "values", "strings.xml")
    ar = os.path.join(RES, "values-ar", "strings.xml")
    for path in (en, ar):
        if not os.path.exists(path):
            print("missing string file: " + path)
            return 2
    en_strings, en_plurals = names(en)
    ar_strings, ar_plurals = names(ar)
    used_strings, used_plurals = references()

    problems = 0
    for name in sorted(used_strings):
        if name not in en_strings:
            print("  MISSING EN  %s" % name)
            problems += 1
        if name not in ar_strings:
            print("  MISSING AR  %s" % name)
            problems += 1
    for name in sorted(used_plurals):
        if name not in en_plurals:
            print("  MISSING EN  plurals/%s" % name)
            problems += 1
        forms = ar_plurals.get(name, set())
        missing = [f for f in ARABIC_FORMS if f not in forms]
        if name not in ar_plurals:
            print("  MISSING AR  plurals/%s" % name)
            problems += 1
        elif missing:
            print("  PARTIAL AR  plurals/%s lacks %s" % (name, ", ".join(missing)))
            problems += 1

    unused = sorted(set(en_strings) - used_strings)
    print("%d strings, %d plurals referenced; %d unused (not a failure)" % (
        len(used_strings), len(used_plurals), len(unused)))
    if unused:
        print("  unused: " + ", ".join(unused[:12]) + (" ..." if len(unused) > 12 else ""))
    if problems:
        print("\n%d missing or partial translations." % problems)
        return 1
    print("every referenced string and plural is present in English and Arabic")
    return 0


if __name__ == "__main__":
    sys.exit(main())
