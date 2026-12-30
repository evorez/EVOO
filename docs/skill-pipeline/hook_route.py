#!/usr/bin/env python3
"""UserPromptSubmit hook wrapper (mechanical part).

Reads the hook JSON from stdin ({"prompt": "...", ...}), routes the prompt
text via skills_route.py scoring, and prints the top skill paths as hook
context. Host-side invocation (a live Claude Code session with this hook
registered) must be verified in that host; this script proves the command
itself works when fed a hook-shaped payload.
"""
import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent


def main() -> int:
    try:
        payload = json.loads(sys.stdin.read() or "{}")
    except json.JSONDecodeError:
        return 0
    prompt = str(payload.get("prompt", ""))[:2000]
    if not prompt.strip():
        return 0
    proc = subprocess.run(
        [sys.executable, str(HERE / "skills_route.py"), "--skills-root", str(HERE), "--limit", "3", prompt],
        capture_output=True, text=True,
    )
    if proc.returncode != 0:
        return 0
    try:
        routed = json.loads(proc.stdout)
    except json.JSONDecodeError:
        return 0
    if routed:
        lines = [f"skills_route: {r['skill']} -> {r['path']}" for r in routed]
        print("Relevant skills for this prompt:\n" + "\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main())
