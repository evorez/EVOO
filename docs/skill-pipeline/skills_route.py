#!/usr/bin/env python3
"""Route a task/failure description to the most relevant SKILL.md files.

Deterministic keyword scoring over skill name, frontmatter description and
headings. Only skills that actually exist under the skills root are ever
returned. Usage:

    skills_route.py --skills-root .agents/skills \
        "Kotlin compilation failed: Unresolved reference in PrivacyTest"

Output: JSON list of {"skill", "path", "score"} sorted by score (desc),
ties broken by skill name. Exit 0 when at least one skill scores > 0,
exit 2 when nothing matched (caller must not invent a skill).
"""
import argparse
import json
import re
import sys
from pathlib import Path

STOP = set("the a an and or of to in for on with when while is are was were be been it its this that fix error failed failure issue problem".split())


def tokens(text: str) -> set:
    words = re.findall(r"[a-z0-9][a-z0-9\-]+", text.lower())
    return {w for w in words if w not in STOP and len(w) > 2}


def skill_text(skill_md: Path) -> str:
    try:
        return skill_md.read_text(errors="replace")
    except OSError:
        return ""


def score_skill(name: str, text: str, query: set) -> int:
    name_tokens = tokens(name.replace("-", " "))
    head = text.lower()
    desc = ""
    m = re.search(r"description:\s*(.+)", head)
    if m:
        desc = m.group(1)
    headings = " ".join(re.findall(r"^#+\s+(.+)$", head, flags=re.M))
    score = 0
    score += 5 * len(query & name_tokens)
    score += 3 * len(query & tokens(desc))
    score += 2 * len(query & tokens(headings))
    score += 1 * len(query & tokens(head[:4000]))
    return score


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--skills-root", default=".agents/skills")
    ap.add_argument("--limit", type=int, default=5)
    ap.add_argument("task", nargs="+")
    args = ap.parse_args()

    root = Path(args.skills_root)
    query = tokens(" ".join(args.task))
    results = []
    if root.is_dir():
        for md in root.glob("*/SKILL.md"):
            name = md.parent.name
            s = score_skill(name, skill_text(md), query)
            if s > 0:
                results.append({"skill": name, "path": str(md), "score": s})
    results.sort(key=lambda r: (-r["score"], r["skill"]))
    print(json.dumps(results[: args.limit], indent=2))
    return 0 if results else 2


if __name__ == "__main__":
    sys.exit(main())
