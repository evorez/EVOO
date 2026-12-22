#!/usr/bin/env python3
"""Summarises build errors, unit/instrumentation results and lint as GitHub annotations."""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET


def annotate(level, title, lines, chunk=3500):
    text = "\n".join(lines)
    for i in range(0, min(len(text), chunk * 6), chunk):
        part = text[i:i + chunk].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
        print(f"::{level} title={title}::{part}")


def build_errors(path):
    if not os.path.exists(path):
        return []
    lines = open(path, errors="replace").read().splitlines()
    out, keep = [], 0
    for line in lines:
        if line.startswith(("e: ", "FAILURE:")) or re.search(r"(error:|\bError:|FAILED$)", line):
            out.append(line.replace(os.getcwd() + "/", "").replace("file://", "")[:400])
        elif line.startswith("* What went wrong"):
            keep = 25
        if keep:
            out.append(line[:400])
            keep -= 1
    return out


def junit_results(pattern):
    totals = {}
    failures = []
    for xml in glob.glob(pattern, recursive=True):
        suite = ET.parse(xml).getroot()
        module = xml.split("/build/")[0]
        counts = totals.setdefault(module, [0, 0, 0])
        for case in suite.iter("testcase"):
            counts[0] += 1
            failure = case.find("failure")
            if failure is None:
                failure = case.find("error")
            if case.find("skipped") is not None:
                counts[2] += 1
            if failure is not None:
                counts[1] += 1
                body = (failure.text or failure.get("message") or "").strip().splitlines()
                failures.append(f"{case.get('classname')}.{case.get('name')}: " + " / ".join(body[:6])[:900])
    return totals, failures


def lint_issues():
    errors, warnings = [], []
    for xml in glob.glob("**/build/reports/lint-results-*.xml", recursive=True):
        for issue in ET.parse(xml).getroot().findall("issue"):
            location = issue.find("location")
            where = f"{location.get('file')}:{location.get('line')}" if location is not None else "?"
            line = f"{issue.get('id')} {where.replace(os.getcwd() + '/', '')}: {issue.get('message')}"[:400]
            (errors if issue.get("severity") in ("Error", "Fatal") else warnings).append(line)
    return errors, sorted(set(warnings))


def crashes(path="logcat.txt"):
    if not os.path.exists(path):
        return []
    lines = open(path, errors="replace").read().splitlines()
    out, keep = [], 0
    for line in lines:
        if "FATAL EXCEPTION" in line:
            keep = 30
        if keep:
            out.append(re.sub(r"^E/AndroidRuntime\(\s*\d+\):\s?", "", line)[:300])
            keep -= 1
    return out


def main():
    kind = sys.argv[1]
    errors = build_errors(sys.argv[2]) if len(sys.argv) > 2 else []
    if errors:
        annotate("error", f"{kind} errors", errors[:80])
    pattern = "**/build/test-results/**/*.xml" if kind == "unit" else "**/build/outputs/androidTest-results/**/*.xml"
    totals, failures = junit_results(pattern)
    summary = [f"{m}: {c[0]} tests, {c[1]} failed, {c[2]} skipped" for m, c in sorted(totals.items())]
    total = sum(c[0] for c in totals.values())
    failed = sum(c[1] for c in totals.values())
    summary.append(f"TOTAL: {total} tests, {failed} failed")
    annotate("notice", f"{kind} test results", summary)
    if failures:
        annotate("error", f"{kind} test failures", failures[:30])
    crashed = crashes() if kind == "instrumentation" else []
    if crashed:
        annotate("error", "app crashes", crashed[:120])
    if kind == "unit":
        lint, lint_warnings = lint_issues()
        if lint:
            annotate("error", "lint errors", lint[:40])
        if lint_warnings:
            annotate("notice", f"lint warnings ({len(lint_warnings)})", lint_warnings[:60])
        apks = [f"{p.split('outputs/apk/')[1]}: {os.path.getsize(p)} bytes" for p in glob.glob("app/build/outputs/apk/**/*.apk", recursive=True)]
        if apks:
            annotate("notice", "apk sizes", sorted(apks))


if __name__ == "__main__":
    main()
