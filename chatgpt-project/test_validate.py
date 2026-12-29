import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from validate import load_file, validate


ROOT = Path(__file__).parent
SCHEMA = load_file(ROOT / "schema.json")


class PlanTest(unittest.TestCase):
    def setUp(self):
        self.plan = load_file(ROOT / "beispiele.json")
        self.step = self.plan["neu"][0]["bloecke"][1]["abschnitte"][0]["abschnitte"][0]
        self.current = dict(id="lauf", datum="2027-01-05", titel="Training", status="geplant",
                            bloecke=[dict(sport="Krafttraining", abschnitte=[
                                dict(uebung="standard-0", sekunden=30)])])
        self.state = dict(version=2, today="2027-01-04", basis="initial", sessions=[self.current],
                          uebungen=[dict(id="standard-0", name="Plank", zieltyp="dauer")])

    def verify(self):
        validate(self.plan, SCHEMA, self.state)

    def rejected(self, message):
        with self.assertRaisesRegex(ValueError, message):
            self.verify()

    def test_hfmax(self):
        self.verify()
        del self.plan["hfMax"]
        self.rejected("benötigt hfMax")
        self.state["hfMax"] = 185
        self.verify()
        self.plan = dict(version=2, basis="initial", hfMax=190)
        self.verify()
        for invalid in [True, 99, 251, "180", 180.5]:
            self.plan["hfMax"] = invalid
            with self.assertRaises(ValueError):
                self.verify()

    def test_percent_targets(self):
        target = self.plan["neu"][1]["bloecke"][2]["abschnitte"][0]["intensitaet"]
        for kind, low, high in [("puls", 65, 75), ("hfmax", 0, 60), ("hfmax", 75, 65), ("hfmax", 75, 101)]:
            target.update(typ=kind, von=low, bis=high)
            with self.assertRaises(ValueError):
                self.verify()

    def test_pack_templates(self):
        self.state["packlisten"] = [dict(id="lauf", name="Lauf", sport="Laufen", dinge=["Schuhe"])]
        self.plan = dict(version=2, basis="initial", packlisten=dict(aendern=[
            dict(id="lauf", name="Lauf", sport="Laufen", dinge=["Schuhe", "Licht"])]))
        self.verify()
        self.assertEqual(["Schuhe"], self.state["packlisten"][0]["dinge"])
        self.plan["packlisten"]["aendern"][0]["dinge"].append(" licht ")
        self.rejected("Doppelter")

    def test_pack_references(self):
        self.state["packlisten"] = []
        self.plan["packlisten"] = dict(neu=[dict(id="rad", name="Rad", sport="Radfahren",
                                                  route="Arbeitsweg", dinge=[])])
        self.plan["neu"][0].update(packlisten=["rad"], packExtras=["Essen"])
        self.verify()
        self.plan["neu"][0]["packlisten"] = ["fehlt"]
        self.rejected("unbekannte Packliste")

    def test_pack_remove_protected(self):
        self.state["packlisten"] = [dict(id="extra", name="Band", dinge=["Band"])]
        self.current.update(packlisten=["extra"])
        self.plan = dict(version=2, basis="initial", packlisten=dict(entfernen=["extra"]))
        self.rejected("unbekannte Packliste")
        self.current["status"] = "erfasst"
        self.verify()

    def test_pack_rules(self):
        self.state["packlisten"] = [dict(id="rad", name="Rad", sport="Radfahren", dinge=[])]
        self.plan["packlisten"] = dict(neu=[dict(id="rad2", name="Rad 2", sport="Radfahren", dinge=[])])
        self.rejected("Mehrere Packlisten")
        self.plan["packlisten"]["neu"][0]["route"] = "Arbeitsweg"
        self.verify()
        del self.plan["packlisten"]["neu"][0]["sport"]
        self.rejected("ohne Sportart")

    def test_links(self):
        self.plan["neu"][0]["link"] = "https://example.org/training"
        self.plan["uebungen"]["neu"][0]["link"] = "https://youtu.be/example"
        self.step["link"] = "https://www.youtube.com/watch?v=example&t=12"
        self.verify()
        for bad in ["javascript:alert(1)", "https://user@example.org", "https://example.org/ bad",
                    "https://example.org/%xx", "http://example.org", "https://example.org:443"]:
            self.step["link"] = bad
            with self.assertRaises(ValueError):
                self.verify()

    def test_examples(self):
        self.verify()
        self.assertEqual(len(self.state["uebungen"]), 1)

    def test_stale(self):
        self.plan["basis"] = "alt"
        self.rejected("veraltet")

    def test_unknown_exercise(self):
        self.step["uebung"] = "erfunden"
        self.rejected("erfunden")

    def test_wrong_unit_in_round(self):
        self.step["wiederholungen"] = self.step.pop("sekunden")
        self.rejected("standard-0.*dauer")

    def test_existing_reference(self):
        self.plan = dict(version=2, basis="initial", uebungen=dict(entfernen=["standard-0"]))
        self.rejected("standard-0")
        self.plan["entfernen"] = ["lauf"]
        self.verify()

    def test_target_change(self):
        self.plan = dict(version=2, basis="initial", uebungen=dict(aendern=[
            dict(id="standard-0", name="Plank", zieltyp="wiederholungen", bereich="Kraft",
                 beschreibung="Test")]))
        self.rejected("wiederholungen")

    def test_locked(self):
        self.plan["entfernen"] = ["lauf"]
        for status in ("erfasst", "ausgefallen", "ungeklärt"):
            self.current["status"] = status
            self.rejected("Gesperrte")

    def test_missing_data(self):
        del self.state["sessions"]
        self.rejected("unvollständig")

    def test_previous_day(self):
        self.plan["neu"][0]["datum"] = "2026-12-01"
        self.rejected("Vergangenheit")

    def test_cycle(self):
        self.plan["neu"][0].update(ref="eins", nach="zwei")
        self.plan["neu"][1].update(ref="zwei", nach="eins", datum="2027-01-05")
        self.rejected("Kreis")

    def test_missing_parent(self):
        self.plan["neu"][0]["nach"] = "lauf"
        self.verify()
        self.plan["entfernen"] = ["lauf"]
        self.rejected("fehlende Einheit")

    def test_invalid_time(self):
        self.plan["neu"][0]["erinnerung"] = 15
        self.rejected("Uhrzeit")

    def test_duplicate_name(self):
        self.plan["uebungen"]["neu"][0]["name"] = "PLANK"
        self.rejected("Doppelter")

    def test_missing_session(self):
        self.plan["entfernen"] = ["fehlt"]
        self.rejected("Unbekannte Einheit")

    def test_command_line(self):
        with tempfile.TemporaryDirectory() as folder:
            state = Path(folder) / "trainingsdaten.json"
            proposal = Path(folder) / "aenderungen.json"
            state.write_text(json.dumps(self.state), encoding="utf-8")
            cmd = [sys.executable, str(ROOT / "validate.py"), str(proposal), "--daten", str(state)]
            for expected, raw in [(0, json.dumps(self.plan)), (1, '{"basis":"x","basis":"y"}'),
                                  (1, json.dumps(self.plan).replace("standard-0", "plank-99"))]:
                proposal.write_text(raw, encoding="utf-8")
                result = subprocess.run(cmd, capture_output=True)
                self.assertEqual(expected, result.returncode, result.stderr)
                self.assertEqual(raw, proposal.read_text(encoding="utf-8"))
                self.assertEqual(json.dumps(self.state), state.read_text(encoding="utf-8"))
