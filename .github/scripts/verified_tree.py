"""Only reuse checks for a squash merge of the same tested PR tree. No PR files are downloaded."""
import json
import os
import re
import subprocess

REQUIRED = {
    "android.yml": {"verify"},
    "security.yml": {"dependencies", "codeql (java-kotlin, manual)",
                     "codeql (python, none)", "codeql (actions, none)"},
}


def verified(api, repo, sha):
    prs = [p for p in api(f"commits/{sha}/pulls")
           if p["merged_at"] and p["merge_commit_sha"] == sha and p["base"]["ref"] == "main"]
    if len(prs) != 1 or prs[0]["head"]["repo"]["full_name"] != repo:
        return False
    head = prs[0]["head"]["sha"]
    main = api(f"git/commits/{sha}")
    if len(main["parents"]) != 1:
        return False
    # The PR API head SHA alone does not identify the merge actually checked out on the runner.
    tested = set()
    for workflow, required in REQUIRED.items():
        runs = api(f"actions/workflows/{workflow}/runs?event=pull_request&head_sha={head}")["workflow_runs"]
        if not runs:
            return False
        run = max(runs, key=lambda x: x["run_number"])
        if (run["conclusion"] != "success" or run["head_sha"] != head or
                run["head_repository"]["full_name"] != repo or run["event"] != "pull_request"):
            return False
        jobs = api(f"actions/runs/{run['id']}/jobs")["jobs"]
        passed = set()
        for job in jobs:
            if job["name"] not in required:
                continue
            if job["conclusion"] != "success":
                return False
            checkout = [s["name"] for s in job["steps"] if s["conclusion"] == "success"
                        and re.fullmatch(r"Checkout [0-9a-f]{40}(?:[0-9a-f]{24})?", s["name"])]
            if len(checkout) != 1:
                return False
            tested.add(checkout[0].split()[1])
            passed.add(job["name"])
        if passed != required:
            return False
    if len(tested) != 1:
        return False
    merge = api(f"git/commits/{tested.pop()}")
    return ([p["sha"] for p in merge["parents"]] == [main["parents"][0]["sha"], head]
            and merge["tree"]["sha"] == main["tree"]["sha"])


def main():
    repo = os.environ["GITHUB_REPOSITORY"]

    def api(path):
        return json.loads(subprocess.check_output(
            ["gh", "api", f"repos/{repo}/{path}"], timeout=15))

    try:
        fast = verified(api, repo, os.environ["GITHUB_SHA"])
    except (subprocess.SubprocessError, OSError, LookupError, TypeError, ValueError):
        fast = False
    print("PR-Dateistand bestätigt" if fast else "Vollständige Prüfung erforderlich")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        print(f"fast={str(fast).lower()}", file=output)


if __name__ == "__main__":
    main()
