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
    metrics = []
    for xml in glob.glob(pattern, recursive=True):
        suite = ET.parse(xml).getroot()
        for output in suite.iter("system-out"):
            metrics += [line[len("REPORT: "):] for line in (output.text or "").splitlines() if line.startswith("REPORT: ")]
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
                # The message, then the frames in this app's own code, which show which step
                # failed; without any, the top of the stack.
                own = [line.strip() for line in body[1:] if "in.evorez." in line][:8]
                top = [line.strip() for line in body[1:13]] if not own else body[1:2]
                failures.append(f"{case.get('classname')}.{case.get('name')}: " + " / ".join(body[:1] + top + own)[:1500])
    return totals, failures, metrics


def lint_issues():
    errors, warnings = [], []
    for xml in glob.glob("**/build/reports/lint-results-*.xml", recursive=True):
        for issue in ET.parse(xml).getroot().findall("issue"):
            location = issue.find("location")
            where = f"{location.get('file')}:{location.get('line')}" if location is not None else "?"
            line = f"{issue.get('id')} {where.replace(os.getcwd() + '/', '')}: {issue.get('message')}"[:400]
            (errors if issue.get("severity") in ("Error", "Fatal") else warnings).append(line)
    return errors, sorted(set(warnings))


def device_log(path="testlog.txt"):
    """Crash traces, failed tests and unfinished tests from the device log, which
    survives a run that was killed before it could write its results."""
    if not os.path.exists(path):
        return [], [], []
    blocks, running, failures, keep, trace = [], [], [], 0, 0
    for line in open(path, errors="replace").read().splitlines():
        match = re.search(r"TestRunner.*?: (started|finished): (.+)", line)
        if match:
            event, test = match.groups()
            if event == "started":
                running.append(test)
            elif test in running:
                running.remove(test)
        failed = re.search(r"TestRunner.*?: failed: (.+)", line)
        if failed:
            failures.append(failed.group(1))
            trace = 1
        elif trace and "TestRunner" in line:
            text = line.split("): ", 1)[-1].strip()
            if "end exception" in text or trace > 8:
                trace = 0
            elif "begin exception" not in text and (trace == 1 or "in.evorez." in text):
                failures.append("  " + text[:300])
                trace += 1
        if "FATAL EXCEPTION" in line or "ANR in" in line:
            blocks.append([])
            keep = 30
        if keep:
            blocks[-1].append(line[:300])
            keep -= 1
    # Only EVO's own: emulators routinely report ANRs in Google services.
    crashes = [line for block in blocks if any("in.evorez." in text for text in block[:3]) for line in block]
    return crashes, running, failures


def main():
    kind = sys.argv[1]
    errors = build_errors(sys.argv[2]) if len(sys.argv) > 2 else []
    if errors:
        annotate("error", f"{kind} errors", errors[:80])
    pattern = "**/build/test-results/**/*.xml" if kind == "unit" else "**/build/outputs/androidTest-results/**/*.xml"
    totals, failures, metrics = junit_results(pattern)
    summary = [f"{m}: {c[0]} tests, {c[1]} failed, {c[2]} skipped" for m, c in sorted(totals.items())]
    total = sum(c[0] for c in totals.values())
    failed = sum(c[1] for c in totals.values())
    summary.append(f"TOTAL: {total} tests, {failed} failed")
    annotate("notice", f"{kind} test results", summary)
    if metrics:
        annotate("notice", "measurements", sorted(metrics))
    if failures:
        annotate("error", f"{kind} test failures", failures[:30])
    if kind == "instrumentation":
        crashed, unfinished, logged = device_log()
        if logged and not total:
            annotate("error", "test failures from the device log", logged[:80])
        if unfinished:
            annotate("error", "tests that never finished", unfinished)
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
