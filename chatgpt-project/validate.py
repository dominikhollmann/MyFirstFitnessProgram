"""Lokale Vorprüfung. python validate.py beispiele.json [schema.json]"""
import json
import re
import sys
from pathlib import Path
from datetime import date


def check(ok, path):
    if not ok:
        raise ValueError(path)


def unique(pairs):
    result = {}
    for key, value in pairs:
        check(key not in result, "Doppeltes Feld " + key)
        result[key] = value
    return result


def validate(value, schema):
    """Prüft die im mitgelieferten Schema benutzten Schlüsselwörter."""
    def visit(v, rule, path):
        if "$ref" in rule:
            rule = schema["$defs"][rule["$ref"].split("/")[-1]]
        if "oneOf" in rule:
            if "type" not in rule:
                check(type(v) is dict, path)
                return visit(v, rule["oneOf"][int("runden" in v)], path)
            check(type(v) is dict and sum(k["required"][0] in v for k in rule["oneOf"]) == 1,
                  path + ": genau ein Ziel nötig")
        if "const" in rule:
            check(type(v) is type(rule["const"]) and v == rule["const"], path)
        if "enum" in rule:
            check(v in rule["enum"], path)
        kind = rule.get("type")
        if kind == "object":
            check(type(v) is dict and set(rule["required"]) <= v.keys(), path)
            for k, item in v.items():
                check(k in rule["properties"], path + "." + k)
                visit(item, rule["properties"][k], path + "." + k)
        elif kind == "array":
            check(type(v) is list and rule["minItems"] <= len(v) <= rule["maxItems"], path)
            for n, item in enumerate(v):
                visit(item, rule["items"], f"{path}[{n}]")
        elif kind == "string":
            check(type(v) is str and 0 < len(v) <= rule.get("maxLength", 100)
                  and re.search(rule["pattern"], v), path)
            if rule.get("format") == "date":
                check(date.fromisoformat(v).isoformat() == v, path)
        elif kind == "integer":
            check(type(v) is int and rule["minimum"] <= v <= rule["maximum"], path)
        elif kind == "boolean":
            check(type(v) is bool, path)

    visit(value, schema, "$")
    check(any(value.get(k) for k in ("neu", "aendern", "entfernen", "ziel")), "Keine Änderung")
    ids = value.get("entfernen", []) + [x["id"] for x in value.get("aendern", [])]
    check(len(set(ids)) == len(ids), "Doppelte ID")
    for session in value.get("neu", []) + value.get("aendern", []):
        steps = session.get("abschnitte", [])
        check(steps or session["sport"] == "Schwimmen", "Abschnitte fehlen")
        check(not ("zeit" in session and "tageszeit" in session), "Doppelte Zeitangabe")
        check(sum(b.get("runden", 1) * len(b.get("abschnitte", [b])) for b in steps) <= 300,
              "Über 300 Abschnitte")
        for block in steps:
            for step in block.get("abschnitte", [block]):
                if "puls" in step:
                    low, high = step["puls"]
                    check(low <= high and session["sport"] != "Schwimmen", "Pulsbereich")
                if "pause" in step:
                    check("sekunden" in step or "minuten" in step, "Pause braucht Dauer")
                check((step.get("sport", session["sport"]) == "Schwimmen")
                      == (session["sport"] == "Schwimmen"), "Schwimmen separat planen")


if __name__ == "__main__":
    try:
        schema_file = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).with_name("schema.json")
        data = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"), object_pairs_hook=unique)
        validate(data, json.loads(schema_file.read_text(encoding="utf-8")))
        print("Format gültig. Aktuellen Stand und gesperrte Einheiten prüft die App.")
    except (ValueError, OSError, IndexError, KeyError) as error:
        sys.exit(f"Fehler: {error}")
