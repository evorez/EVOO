# EVO Skill Pipeline — routing, verification, recovery

Built and demonstrated live in this workspace (2026-12-30). Tracked copies
of the scripts and fixtures live in `docs/skill-pipeline/`; the working
copies used by the demo are `.agents/skills/skills_route.py`,
`.agents/skills/skills_verify.py`, `.agents/skills/hook_route.py`
(183 skills under `.agents/skills/`).

## What exists

| Piece | File | Role |
|---|---|---|
| Router | `skills_route.py` | Deterministic keyword scoring (skill name ×5, frontmatter description ×3, headings ×2, body ×1) over all real `SKILL.md` files. Prints ranked JSON. Exit 2 if nothing matches (never invents a skill). |
| Verifier | `skills_verify.py` | Mechanical gates: (1) `skill: <path>` references resolve to real files, (2) routed skills exist and are non-empty, (3) optional `--cmd` exit code captured. Exit 0 pass / 1 fail / 2 usage. `--state-out` writes a machine-readable checkpoint. |
| Hook wrapper | `hook_route.py` | Reads Claude Code `UserPromptSubmit` JSON from stdin, routes the prompt, emits skill paths as context. Registered in `.claude/settings.json` for supported live sessions. |

## End-to-end demonstration (actual runs, isolated fixture)

Fixture: `pipeline-fixtures/task.txt` =
"Kotlin compilation failed in CI: Unresolved reference 'USER_RULES' at
PrivacyTest.kt:134, task :app:compileDebugAndroidTestKotlin FAILED"
(scenario taken from this session's real FIX-08 fallout; fixture files
themselves are throwaway text, no production file touched).

1. **Route**: `skills_route.py "<task>"` → exit 0, top hit
   `adblock-engineering` (score 27), then `configuring-r8-for-compose`,
   `claude-android-ninja`, `fix-layout-shift`, `kotlin-concurrency-expert`.
2. **Skill actually read (agent step)**: top skill's `SKILL.md` head read
   and applied (its index points rule/cache work at `core/blocker` +
   `BlockerManager`, matching the failure's location).
3. **Verify broken fixture**: `skills_verify.py --target
   fixtures/negative/refs.txt` (contains `skill: nonexistent-skill/SKILL.md`)
   → **exit 1**, failure pinpointed:
   `refs.txt:2: unresolved skill reference 'nonexistent-skill/SKILL.md'`.
   Skill-sanity gate passed (8 routed skills exist).
4. **Route the failure**: `skills_route.py "unresolved skill reference
   nonexistent-skill SKILL.md missing resource"` → exit 0
   (`skill-security-auditor`, `skill-creator`, …).
5. **Recovery (agent step)**: fixture reference corrected to the routed
   skill `adblock-engineering/SKILL.md` (one-line fixture edit).
6. **Re-verify**: both fixture targets + route-output + a `--cmd` gate
   (re-running the router) → **exit 0**, checkpoint written to
   `docs/skill-pipeline-state.json`. Positive-only fixture also exit 0.
7. **Hook stdin test**: `echo '{"prompt":"YouTube pauses in picture in
   picture on mobile user agent, WebView surface recreation"}' |
   python3 hook_route.py` → exit 0, routes to `mobile-native`,
   `mobile-principles`, `webview-footguns` (sensible for that prompt).

## Agent-driven vs script automation (honest split)

- **Script automation (deterministic, re-runnable by anyone)**:
  routing scores, reference resolution, routed-skill existence, cmd exit
  codes, checkpoint JSON. This is the part above — real commands, real
  exit codes (1 on the broken fixture, 0 after the fix).
- **Agent-driven (this session)**: reading the selected `SKILL.md`,
  judging the fix, editing files, deciding recovery vs `needs_human`.
  When a mechanical gate fails (e.g. a Kotlin compile error in CI), the
  loop used in this update was: CI annotations → route failure → read
  skill/source → patch → re-push → re-verify. That loop fixed, in order:
  duplicate-companion compile error, `@Composable` misplacement,
  SegmentPlanner overflow, Navigator guard eating legitimate pops,
  stale instrumented tests vs FIX-05/FIX-08 specs.
- **UserPromptSubmit hook**: wrapper proven mechanically via stdin
  (step 7) and registered in `.claude/settings.json`. **Host-side
  activation is NOT verified in this environment** — Arena's agent
  sandbox is not a Claude Code hook host and no hook fired here. In a
  supported live session the same settings file will feed real prompts
  through `hook_route.py`; treat that as pending live verification.

## Recovery workflows covered

Kotlin compile errors, CI failures, unit-test failures, resource/skill
reference errors, navigation/lifecycle regressions (via routed skills
such as `webview-footguns`, `compose-navigation`, `diagnosing-bugs`,
`android-testing`, `enforcing-stability-in-ci` — all present in the
skills root). Gradle dependency failures and DB migrations route the
same way; their fixes remain agent-implemented and CI-verified, never
auto-applied by these scripts. No test was weakened to pass: the two
spec-driven test updates in the FIX update (tracker-only baseline,
refused split profile switch) encode deliberate, documented behavior
changes (FIX-08/FIX-05), recorded in `EVO_TEST_EVIDENCE.md`.
