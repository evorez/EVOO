#!/usr/bin/env python3
"""Mechanical verification gates for skill-referenced resources.

Gates (all deterministic, no network):
  1. skill-refs: every `skill: <path>` line in the target files must resolve
     to an existing SKILL.md (relative refs resolve against the skills root,
     absolute paths against the filesystem).
  2. skill-sanity: routed skills from --route-output JSON must exist and be
     non-empty.
  3. cmd (optional): run a shell command, record its exit code. The command
     is an argument of this script, never hardcoded.

Exit 0 = all gates pass, 1 = at least one gate failed, 2 = usage/IO error.
With --state-out, writes a machine-readable checkpoint JSON (timestamps UTC,
per-gate results, exit codes) for the persistent execution record.
"""
import argparse
import json
import subprocess
import sys
import time
from pathlib import Path


def gate_skill_refs(root: Path, targets: list) -> dict:
    failures = []
    checked = 0
    for t in targets:
        p = Path(t)
        if not p.is_file():
            failures.append(f"{t}: target file missing")
            continue
        for i, line in enumerate(p.read_text(errors="replace").splitlines(), 1):
            line = line.strip()
            if not line.startswith("skill:"):
                continue
            ref = line[len("skill:"):].strip()
            checked += 1
            candidates = [Path(ref), root / ref, root / ref.split("/")[-2] / "SKILL.md"] if "/" in ref else [root / ref / "SKILL.md"]
            if not any(c.is_file() for c in candidates):
                failures.append(f"{t}:{i}: unresolved skill reference '{ref}'")
    return {"gate": "skill-refs", "checked": checked, "failures": failures, "pass": not failures}


def gate_skill_sanity(root: Path, route_output: str) -> dict:
    failures = []
    checked = 0
    if route_output:
        try:
            routed = json.loads(Path(route_output).read_text())
        except (OSError, json.JSONDecodeError) as e:
            return {"gate": "skill-sanity", "checked": 0, "failures": [f"cannot read route output: {e}"], "pass": False}
        for entry in routed:
            checked += 1
            p = Path(entry.get("path", ""))
            if not p.is_file() or p.stat().st_size == 0:
                failures.append(f"routed skill missing/empty: {entry.get('skill')} ({p})")
    return {"gate": "skill-sanity", "checked": checked, "failures": failures, "pass": not failures}


def gate_cmd(command: str) -> dict:
    if not command:
        return {"gate": "cmd", "skipped": True, "pass": True}
    proc = subprocess.run(command, shell=True, capture_output=True, text=True)
    return {"gate": "cmd", "command": command, "exit_code": proc.returncode,
            "stdout_tail": proc.stdout[-500:], "stderr_tail": proc.stderr[-500:],
            "pass": proc.returncode == 0}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--skills-root", default=".agents/skills")
    ap.add_argument("--target", action="append", default=[])
    ap.add_argument("--route-output", default="")
    ap.add_argument("--cmd", default="")
    ap.add_argument("--state-out", default="")
    args = ap.parse_args()

    root = Path(args.skills_root)
    if not root.is_dir():
        print(f"skills root not found: {root}", file=sys.stderr)
        return 2

    gates = [
        gate_skill_refs(root, args.target),
        gate_skill_sanity(root, args.route_output),
        gate_cmd(args.cmd),
    ]
    ok = all(g["pass"] for g in gates)
    report = {"utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
              "skills_root": str(root), "gates": gates, "pass": ok,
              "exit_code": 0 if ok else 1}
    print(json.dumps(report, indent=2))
    if args.state_out:
        Path(args.state_out).write_text(json.dumps(report, indent=2) + "\n")
    return report["exit_code"]


if __name__ == "__main__":
    sys.exit(main())
