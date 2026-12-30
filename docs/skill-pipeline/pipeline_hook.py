#!/usr/bin/env python3
"""Prompt hook: route a new task before any work happens (Evo adaptation).

Wired from `.claude/settings.json` as a `UserPromptSubmit` hook. Reads the
harness payload on stdin ({"prompt": "..."}), runs the deterministic router,
prints top skills to stderr. Never blocks: any failure exits 0 silently.
Routing is advice, not a gate. Host-side invocation must be verified in a
supported live session; this proves the command mechanically:

    echo '{"prompt":"YouTube PiP pauses on mobile WebView"}' | python3 pipeline_hook.py
"""
import importlib.util
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
TRIVIAL = {"hi", "hello", "thanks", "ok", "yes", "no"}


def load_router():
    spec = importlib.util.spec_from_file_location("skills_route", HERE / "skills_route.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules["skills_route"] = module
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


def main() -> int:
    try:
        payload = json.load(sys.stdin)
    except (json.JSONDecodeError, ValueError):
        return 0
    prompt = str(payload.get("prompt") or payload.get("user_prompt") or "").strip()
    if len(prompt) < 12 or prompt.lower() in TRIVIAL:
        return 0
    try:
        router = load_router()
        query = router.tokens(prompt)
        hits = []
        for md in sorted(HERE.glob("*/SKILL.md")):
            score = router.score_skill(md.parent.name, router.skill_text(md), query)
            if score > 0:
                hits.append((md.parent.name, score))
        hits.sort(key=lambda h: (-h[1], h[0]))
    except Exception as exc:  # never break a prompt on a router bug
        print(f"[pipeline] router unavailable: {exc}", file=sys.stderr)
        return 0
    if not hits:
        return 0
    print("[pipeline] route before planning: " + ", ".join(f"{n} {s}" for n, s in hits[:3]), file=sys.stderr)
    print('[pipeline] then: python3 .agents/skills/skills_run.py --task "<the task>" --paths <files>', file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
