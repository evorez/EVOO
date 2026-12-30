#!/usr/bin/env python3
"""Evo-adapted pipeline runner: route -> load -> verify -> recover -> checkpoint.

    python3 skills_run.py --task "..." --paths file1 file2 [--state .evo/pipeline-state.json]

Exit codes: 0 = verified pass, 1 = gate failed with no recovery route,
2 = usage/IO error, 3 = agent_recovery (a recovery packet JSON was written;
the coding agent must implement the fix and rerun — this is NOT completion).

Automatic: routing, real SKILL.md reads (sha256 recorded), reference gates,
failure classification, signature-based loop prevention, checkpoint merge.
Not automatic: inventing a novel fix. The script never edits source files.
Recovery packets are written to --packet-out (default: pipeline-state dir).
"""
import argparse
import hashlib
import importlib.util
import json
import re
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent


def load_module(name, filename):
    spec = importlib.util.spec_from_file_location(name, HERE / filename)
    mod = importlib.util.module_from_spec(spec)
    sys.modules[name] = mod
    assert spec.loader is not None
    spec.loader.exec_module(mod)
    return mod


route_mod = load_module("skills_route", "skills_route.py")
verify_mod = load_module("skills_verify.py".replace(".py", ""), "skills_verify.py")

FAILURE_CLASSES = [
    ("kotlin-compilation", "Kotlin compilation", ("unresolved reference", "compiledebugkotlin", "type mismatch", "overload resolution")),
    ("gradle-dependency", "Gradle dependency", ("could not resolve", "dependency resolution", "failed to collect dependencies")),
    ("compose-ui", "Compose UI regression", ("compose", "recomposition", "layout", "semantics node", "performclick", "scrollto")),
    ("android-lifecycle", "Android lifecycle crash", ("activity", "onpause", "onstop", "backstack", "backpressed", "navigation")),
    ("unit-test", "Unit test failure", ("assertionerror", "expected:<", "test FAILED", "tests, .* failed")),
    ("resource", "Resource error", ("resource not found", "no resource found", "unresolved.*skill.*reference", "missing.*reference")),
    ("migration", "Database migration", ("migration", "room", "schema")),
    ("performance", "Performance regression", ("jank", "frame", "slow", "timeout after")),
    ("ci", "CI failure", ("ci ", "workflow", "build failed in", "task :")),
]


def classify(text: str) -> str:
    low = text.lower()
    best, best_hits = "unknown", 0
    for cid, _label, patterns in FAILURE_CLASSES:
        hits = sum(1 for p in patterns if re.search(p, low))
        if hits > best_hits:
            best, best_hits = cid, hits
    return best


def signature(failure_class: str, text: str) -> str:
    norm = re.sub(r"[0-9a-f]{8,}|\d+", "#", text.lower())
    norm = re.sub(r"\s+", " ", norm)[:400]
    return hashlib.sha256(f"{failure_class}:{norm}".encode()).hexdigest()[:16]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--task", required=True)
    ap.add_argument("--paths", nargs="*", default=[])
    ap.add_argument("--skills-root", default=str(HERE))
    ap.add_argument("--state", default=".evo/pipeline-state.json")
    ap.add_argument("--limit", type=int, default=5)
    args = ap.parse_args()

    root = Path(args.skills_root)
    query = route_mod.tokens(args.task)
    routed = []
    for md in sorted(root.glob("*/SKILL.md")):
        s = route_mod.score_skill(md.parent.name, route_mod.skill_text(md), query)
        if s > 0:
            routed.append({"skill": md.parent.name, "path": str(md), "score": s})
    routed.sort(key=lambda r: (-r["score"], r["skill"]))
    routed = routed[: args.limit]

    loaded = []
    for r in routed:
        data = Path(r["path"]).read_bytes()
        loaded.append({**r, "sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data)})

    gate = verify_mod.gate_skill_refs(root, args.paths)
    record = {
        "utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "task": args.task[:300],
        "routed": loaded,
        "gates": [gate],
        "pass": gate["pass"],
    }

    state_path = Path(args.state)
    state_path.parent.mkdir(parents=True, exist_ok=True)
    seen = []
    if state_path.is_file():
        try:
            seen = json.loads(state_path.read_text()).get("failure_signatures", [])
        except (OSError, json.JSONDecodeError):
            seen = []

    if gate["pass"]:
        record["exit_code"] = 0
        record["status"] = "verified"
        exit_code = 0
    else:
        failure_text = " ".join(gate["failures"])
        fclass = classify(failure_text + " " + args.task)
        sig = signature(fclass, failure_text)
        loop = sig in seen
        fq = route_mod.tokens(failure_text)
        recovery_routed = []
        for md in sorted(root.glob("*/SKILL.md")):
            s = route_mod.score_skill(md.parent.name, route_mod.skill_text(md), fq)
            if s > 0:
                recovery_routed.append({"skill": md.parent.name, "path": str(md), "score": s})
        recovery_routed.sort(key=lambda r: (-r["score"], r["skill"]))
        packet = {
            "status": "loop_detected" if loop else "agent_recovery",
            "failure_class": fclass,
            "signature": sig,
            "evidence": gate["failures"],
            "loaded_skills": loaded,
            "recovery_routed_skills": recovery_routed[:5],
            "never": ["edit tests to hide failures", "broaden catch/suppress", "edit CI to skip gates",
                      "repeat the identical fix attempt"],
            "next": "agent: read recovery_routed_skills, implement correction, rerun skills_run.py",
        }
        packet_path = state_path.parent / "recovery-packet.json"
        packet_path.write_text(json.dumps(packet, indent=2) + "\n")
        record["failure_class"] = fclass
        record["signature"] = sig
        record["recovery_packet"] = str(packet_path)
        record["status"] = packet["status"]
        record["exit_code"] = 3
        exit_code = 3
        if sig not in seen:
            seen.append(sig)

    state = {"updated_utc": record["utc"], "runs": [], "failure_signatures": seen}
    if state_path.is_file():
        try:
            old = json.loads(state_path.read_text())
            if isinstance(old, dict):
                state["runs"] = old.get("runs", [])[-49:]
                for k, v in old.items():
                    if k not in state:
                        state[k] = v
        except (OSError, json.JSONDecodeError):
            pass
    state["runs"].append({"utc": record["utc"], "task": record["task"], "pass": record["pass"],
                           "status": record["status"], "exit_code": record["exit_code"]})
    state["failure_signatures"] = seen
    state_path.write_text(json.dumps(state, indent=2) + "\n")

    print(json.dumps(record, indent=2))
    return exit_code


if __name__ == "__main__":
    sys.exit(main())
