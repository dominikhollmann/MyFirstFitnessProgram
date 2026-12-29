import unittest

from verified_tree import REQUIRED, verified


class ProofTest(unittest.TestCase):
    def setUp(self):
        self.marker = "a" * 40
        self.repo = {"full_name": "example/project"}
        self.api = {
            "commits/main/pulls": [{"merged_at": "today", "merge_commit_sha": "main",
                                    "base": {"ref": "main"}, "head": {"repo": self.repo, "sha": "head"}}],
            "git/commits/main": {"parents": [{"sha": "base"}], "tree": {"sha": "tree"}},
            "git/commits/" + self.marker: {"parents": [{"sha": "base"}, {"sha": "head"}], "tree": {"sha": "tree"}},
        }
        for i, (name, jobs) in enumerate(REQUIRED.items()):
            self.api[f"actions/workflows/{name}/runs?event=pull_request&head_sha=head"] = {
                "workflow_runs": [{"id": i, "run_number": 1, "conclusion": "success", "head_sha": "head",
                                   "head_repository": self.repo, "event": "pull_request"}]}
            self.api[f"actions/runs/{i}/jobs"] = {"jobs": [
                {"name": job, "conclusion": "success",
                 "steps": [{"name": "Checkout " + self.marker, "conclusion": "success"}]} for job in jobs]}

    def check(self):
        return verified(self.api.__getitem__, "example/project", "main")

    def test_squash(self):
        self.assertTrue(self.check())

    def test_long_checkout_id(self):
        long_id = "c" * 64
        self.api["git/commits/" + long_id] = self.api.pop("git/commits/" + self.marker)
        for i in range(len(REQUIRED)):
            for job in self.api[f"actions/runs/{i}/jobs"]["jobs"]:
                job["steps"][0]["name"] = "Checkout " + long_id
        self.assertTrue(self.check())

    def test_direct_push(self):
        self.api["commits/main/pulls"] = []
        self.assertFalse(self.check())

    def test_changed_files(self):
        self.api["git/commits/main"]["tree"]["sha"] = "different"
        self.assertFalse(self.check())

    def test_changed_base(self):
        self.api["git/commits/main"]["parents"][0]["sha"] = "new"
        self.assertFalse(self.check())

    def test_missing_check(self):
        self.api["actions/runs/1/jobs"]["jobs"].pop()
        self.assertFalse(self.check())

    def test_skipped_check(self):
        self.api["actions/runs/0/jobs"]["jobs"][0]["conclusion"] = "skipped"
        self.assertFalse(self.check())

    def test_different_merge(self):
        self.api["actions/runs/1/jobs"]["jobs"][0]["steps"][0]["name"] = "Checkout " + "b"*40
        self.assertFalse(self.check())

    def test_fork(self):
        self.repo["full_name"] = "fork/project"
        self.assertFalse(self.check())
