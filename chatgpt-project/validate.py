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
        for part in rule.get("allOf", []):
            visit(v, part, path)
        if "oneOf" in rule:
            matched = 0
            for option in rule["oneOf"]:
                try:
                    visit(v, option, path)
                    matched += 1
                except ValueError:
                    pass
            check(matched == 1, path + " hat keine eindeutige gültige Variante")
        if "required" in rule:
            check(type(v) is dict and set(rule["required"]) <= v.keys(), path)
        if rule.get("type") == "number":
            check(type(v) in (float, int) and rule["minimum"] <= v <= rule["maximum"]
                  and round(v, 3) == v, path)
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
    catalog = value.get("uebungen", {})
    check(any(value.get(k) for k in ("neu", "aendern", "entfernen", "ziel"))
          or any(catalog.values()), "Keine Änderung")
    for scope in (value, catalog):
        ids = scope.get("entfernen", []) + [x["id"] for x in scope.get("aendern", [])]
        if scope is catalog:
            ids.extend(x["id"] for x in catalog.get("neu", []))
        check(len(set(ids)) == len(ids), "Doppelte ID")
    definitions = {x["id"]: x["zieltyp"] for op in ("neu", "aendern") for x in catalog.get(op, [])}
    for session in value.get("neu", []) + value.get("aendern", []):
        check(not ("zeit" in session and "tageszeit" in session), "Doppelte Zeitangabe")
        count = len(session["bloecke"]) - 1
        for index, block in enumerate(session["bloecke"]):
            sport = block["sport"]
            check(sport != "Schwimmen" or index == 0, "Schwimmen zuerst")
            check(block.get("abschnitte") or sport == "Schwimmen", "Abschnitte fehlen")
            for group in block.get("abschnitte", []):
                steps = group.get("abschnitte", [group])
                count += group.get("runden", 1) * len(steps)
                for step in steps:
                    if "pause" in step:
                        continue
                    key = step.get("uebung")
                    check(key not in catalog.get("entfernen", []), "Entfernte Übung")
                    kinds = {"minuten": "dauer", "sekunden": "dauer", "meter": "strecke",
                             "wiederholungen": "wiederholungen", "manuell": "manuell"}
                    unit = step["umfang"]["typ"] if "umfang" in step else next(k for k in kinds if k in step)
                    check(key not in definitions or definitions[key] == kinds[unit], "Falscher Zieltyp")
                    i = step.get("intensitaet", {})
                    if "von" in i:
                        check(i["von"] <= i["bis"] and i["von"] != "00:00", "Ungültiger Bereich")
                        if i["typ"] != "puls":
                            check(sport in ("Laufen", "Radfahren", "Wandern", "Schwimmen"), "Sportart")
                        if i["typ"].startswith("pace"):
                            check((sport == "Schwimmen") == (i["typ"] == "pace_100m"), "Pace-Einheit")
        check(count <= 300, "Über 300 Abschnitte")


if __name__ == "__main__":
    try:
        schema_file = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).with_name("schema.json")
        data = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"), object_pairs_hook=unique)
        validate(data, json.loads(schema_file.read_text(encoding="utf-8")))
        print("Format gültig. Aktuellen Stand und gesperrte Einheiten prüft die App.")
    except (ValueError, OSError, IndexError, KeyError) as error:
        sys.exit(f"Fehler: {error}")
