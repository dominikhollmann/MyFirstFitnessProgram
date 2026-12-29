"""Offline-Prüfung für My TrAIner v2. Benötigt nur Python und schema.json."""
import argparse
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


def validate(value, schema, state=None):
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
            check(type(v) is str and 0 < len(v.encode("utf-16-le")) // 2 <= rule.get("maxLength", 100)
                  and re.search(rule["pattern"], v), path)
            if path.endswith(".link") or rule is schema["$defs"].get("packId"):
                check(re.fullmatch(rule["pattern"], v), path)
            if rule.get("format") == "date":
                check(date.fromisoformat(v).isoformat() == v, path)
        elif kind == "integer":
            check(type(v) is int and rule["minimum"] <= v <= rule["maximum"], path)
        elif kind == "boolean":
            check(type(v) is bool, path)

    visit(value, schema, "$")
    catalog = value.get("uebungen", {})
    packs = value.get("packlisten", {})
    if "packlisten" in value:
        check(any(packs.values()), "Leere Packlistenänderung")
    check(any(value.get(k) for k in ("neu", "aendern", "entfernen", "ziel", "hfMax"))
          or any(catalog.values()) or any(packs.values()), "Keine Änderung")
    for scope in (value, catalog, packs):
        ids = scope.get("entfernen", []) + [x["id"] for x in scope.get("aendern", [])]
        if scope is not value:
            ids.extend(x["id"] for x in scope.get("neu", []))
        check(len(set(ids)) == len(ids), "Doppelte ID")
    for op in ("neu", "aendern"):
        for item in packs.get(op, []):
            check("route" not in item or "sport" in item, "Packlistenroute ohne Sportart")
            check_items(item["dinge"])
        for session in value.get(op, []):
            keys = session.get("packlisten", [])
            check(len(set(keys)) == len(keys), "Doppelte Packlisten-ID")
            check(not set(keys).intersection(packs.get("entfernen", [])), "Verweis auf entfernte Packliste")
            check_items(session.get("packExtras", []))
    if state is not None:
        check_state(value, state)
    else:
        definitions = {x["id"]: x for op in ("neu", "aendern") for x in catalog.get(op, [])}
        for op in ("neu", "aendern"):
            for n, session in enumerate(value.get(op, [])):
                check_session(session, definitions, f"{op}[{n}]", set(catalog.get("entfernen", [])))


KINDS = {"minuten": "dauer", "sekunden": "dauer", "meter": "strecke",
         "wiederholungen": "wiederholungen", "manuell": "manuell"}


def check_session(session, definitions, path, removed=None, hf_max=None):
    check(not ("zeit" in session and "tageszeit" in session), path + " hat zwei Zeitangaben")
    if "bis" in session:
        check("zeit" in session and session["zeit"] < session["bis"], path + " braucht eine frühere Startzeit")
    check("erinnerung" not in session or "zeit" in session, path + " braucht eine Uhrzeit für die Erinnerung")
    check(not session.get("direkt") or not session.get("pauseMinuten"), path + " hat eine Pause trotz direkt")
    if "pauseMinuten" in session or session.get("direkt"):
        check("nach" in session, path + ".nach fehlt")
    count = len(session["bloecke"]) - 1
    for index, block in enumerate(session["bloecke"]):
        sport = block["sport"]
        prefix = f"{path}.bloecke[{index}]"
        check(sport != "Schwimmen" or index == 0, prefix + " muss zuerst stehen")
        check(block.get("abschnitte") or sport == "Schwimmen", prefix + " hat keine Abschnitte")
        for j, group in enumerate(block.get("abschnitte", [])):
            steps = group.get("abschnitte", [group])
            count += group.get("runden", 1) * len(steps)
            for k, step in enumerate(steps):
                loc = f"{prefix}.abschnitte[{j}]"
                if "runden" in group:
                    loc += f".abschnitte[{k}]"
                if "pause" in step:
                    continue
                if "uebung" in step:
                    key = step["uebung"]
                    if removed is None or key in removed:
                        check(key in definitions, f"{loc} verweist auf unbekannte oder entfernte Übung {key}")
                    if key in definitions:
                        unit = step["umfang"]["typ"] if "umfang" in step else next(k for k in KINDS if k in step)
                        expected = definitions[key]["zieltyp"]
                        check(expected == KINDS[unit], f"{loc} erwartet für {key} den Zieltyp {expected}, erhielt {unit}")
                i = step.get("intensitaet", {})
                if "von" in i:
                    check(i["von"] <= i["bis"] and i["von"] != "00:00", loc + " hat einen ungültigen Bereich")
                    if i["typ"] == "hfmax":
                        if removed is None:
                            check(type(hf_max) is int and 100 <= hf_max <= 250, loc + " benötigt hfMax")
                    else:
                        check(sport in ("Laufen", "Radfahren", "Wandern", "Schwimmen"), loc + " hat ein unpassendes Tempoziel")
                    if i["typ"].startswith("pace"):
                        check((sport == "Schwimmen") == (i["typ"] == "pace_100m"), loc + " hat die falsche Pace-Einheit")
                        check(i["von"] >= ("00:01" if sport == "Schwimmen" else "00:10"), loc + " ist zu schnell")
    check(count <= 300, path + " hat mehr als 300 Abschnitte")


def indexed(state, field):
    rows = state.get(field)
    check(isinstance(rows, list), "Trainingsdaten unvollständig, Liste fehlt für " + field)
    result = {}
    for row in rows:
        key = row["id"]
        check(isinstance(key, str) and key and key not in result, "Ungültige oder doppelte ID in " + field)
        result[key] = row
    return result


def check_items(items):
    check(len({item.strip().lower() for item in items}) == len(items), "Doppelter Packlisteneintrag")


def check_packing(change, state):
    delta = change.get("packlisten", {})
    if not delta and "packlisten" not in state:
        return {}
    templates = indexed(state, "packlisten")
    for key in delta.get("entfernen", []):
        check(key in templates, "Unbekannte Packliste " + key)
        del templates[key]
    for op in ("neu", "aendern"):
        for item in delta.get(op, []):
            key = item["id"]
            check((key in templates) == (op == "aendern"), f"packlisten.{op} hat eine unpassende ID {key}")
            templates[key] = item
    check(len(templates) <= 50, "Zu viele Packlisten")
    rules = [(t["sport"], t.get("route")) for t in templates.values() if "sport" in t]
    check(len(rules) == len(set(rules)), "Mehrere Packlisten für dieselbe Sportart und Route")
    return templates


def check_state(change, state):
    check(isinstance(state, dict) and state.get("version") == 2, "Trainingsdaten in Version 2 erforderlich")
    check(state.get("basis") == change["basis"], "Planstand veraltet. Trainingsdaten neu lesen.")
    today = date.fromisoformat(state["today"]).isoformat()
    templates = check_packing(change, state)
    library = indexed(state, "uebungen")
    sessions = indexed(state, "sessions")
    catalog = change.get("uebungen", {})
    for key in catalog.get("entfernen", []):
        check(key in library, "Unbekannte Übung zum Entfernen " + key)
        del library[key]
    for op in ("neu", "aendern"):
        for item in catalog.get(op, []):
            key = item["id"]
            check((key in library) == (op == "aendern"), f"uebungen.{op} hat eine unpassende ID {key}")
            library[key] = item
    names = [e["name"].strip().lower() for e in library.values()]
    check(len(names) == len(set(names)), "Doppelter Übungsname")

    # Nur eine Kopie des Index ändern. Die bisherige Historie bleibt unberührt.
    for s in sessions.values():
        check(s.get("status") in ("geplant", "erfasst", "ausgefallen", "ungeklärt"),
              "Fehlender oder unbekannter Status bei " + s["id"])
    locked = {key for key, s in sessions.items() if s["status"] != "geplant" or s["datum"] < today}
    existing = set(sessions)
    edited = {s["id"] for s in change.get("aendern", [])}
    for key in change.get("entfernen", []) + [s["id"] for s in change.get("aendern", [])]:
        check(key in existing, "Unbekannte Einheit " + key)
        check(key not in locked, "Gesperrte Einheit " + key)
    for key in change.get("entfernen", []):
        del sessions[key]
    for s in change.get("aendern", []):
        sessions[s["id"]] = s
    for n, s in enumerate(change.get("neu", [])):
        key = s.get("ref", n)
        check(key not in existing and key not in sessions, f"neu[{n}] hat eine doppelte ref {key}")
        sessions[key] = s
    check(len(sessions) <= 730, "Zu viele Einheiten")
    for key, s in sessions.items():
        path = f"neu[{key}]" if isinstance(key, int) else f"Einheit {key}"
        if key not in locked:
            check(s["datum"] >= today, path + " liegt in der Vergangenheit")
            check_session(s, library, path, hf_max=change.get("hfMax", state.get("hfMax")))
            for template in s.get("packlisten", []):
                check(template in templates, f"{path} verweist auf unbekannte Packliste {template}")
        current = key
        seen = {key}
        while "nach" in s:
            parent = s["nach"]
            check(parent not in seen, path + " hat einen Kreis in der Reihenfolge")
            seen.add(parent)
            # Der Drive-Auszug enthält nur die letzten 28 Tage und die Zukunft.
            if parent not in sessions and parent not in existing and current in existing and current not in edited:
                break
            check(parent in sessions, f"{path} verweist auf fehlende Einheit {parent}")
            check(sessions[parent]["datum"] <= s["datum"], path + " liegt vor der vorherigen Einheit")
            current = parent
            s = sessions[parent]


def load_file(path):
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("aenderungen", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--daten", type=Path, help="Aktuelle Trainingsdaten aus Drive")
    mode.add_argument("--nur-format", action="store_true", help="Nur für isolierte Beispiele")
    args = parser.parse_args()
    try:
        schema = load_file(Path(__file__).with_name("schema.json"))
        state = load_file(args.daten) if args.daten else None
        if args.daten:
            check(isinstance(state, dict), "Ungültige Trainingsdaten")
        raw = args.aenderungen.read_text(encoding="utf-8")
        check(len(raw.encode("utf-16-le")) <= 1000000, "Vorschlag zu groß")
        validate(json.loads(raw, object_pairs_hook=unique), schema, state)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, StopIteration, RecursionError) as error:
        sys.exit(f"Fehler: {error}")
    print("Format und Planabgleich erfolgreich. Endprüfung in der App." if state is not None
          else "Nur Format geprüft. Abgleich mit den Trainingsdaten fehlt.")


if __name__ == "__main__":
    main()
