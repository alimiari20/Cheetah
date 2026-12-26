"""Prints the results of the last run as Markdown tables and checks the quality gate.

quality_summary.py tests   the JUnit tests and, when it was measured, the coverage (JaCoCo)
quality_summary.py code    the findings of the static analysis (SpotBugs)
quality_summary.py rules   the deliberate mistakes in the rules of the game that the tests caught (PIT)

The exit code is 1 when the gate is closed, so the run turns red.
"""
import csv
import glob
import sys
import xml.etree.ElementTree as ET

# The gate: 94.3% of the lines were covered when it was set.
LEAST_LINES_COVERED = 92.0
# 96.7% of the deliberate mistakes were caught.
LEAST_MISTAKES_CAUGHT = 95.0

# The high-priority findings that were read and found harmless. Any other one closes the gate.
READ_AND_HARMLESS = {
    ("DMI_RANDOM_USED_ONLY_ONCE", "model.QuestionFileProtection"):
        "the generator makes one key, once for each new profile",
    ("FE_FLOATING_POINT_EQUALITY", "view.MenuStyle$MenuButton"):
        "compares the animation with its exact last value",
    ("FE_FLOATING_POINT_EQUALITY", "view.SoftUi$Pill"):
        "the same comparison in the round button",
}


def tests():
    total = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
    failed = []
    for name in sorted(glob.glob("target/surefire-reports/TEST-*.xml")):
        suite = ET.parse(name).getroot()
        for key in total:
            total[key] += int(suite.get(key, 0))
        for case in suite.iter("testcase"):
            for problem in case.findall("failure") + case.findall("error"):
                message = " ".join((problem.get("message") or problem.get("type") or "").split())
                failed.append((f"{case.get('classname')}.{case.get('name')}", message[:300].replace("|", "\\|")))
    problems = total["failures"] + total["errors"]
    print("| Check | Result |\n| --- | --- |")
    print(f"| JUnit tests | {total['tests']:,} run, {problems} failed, {total['skipped']} skipped |")
    closed = problems > 0 or total["tests"] == 0
    try:
        with open("target/site/jacoco/jacoco.csv", encoding="utf-8") as file:
            rows = list(csv.DictReader(file))
    except FileNotFoundError:
        print("| Coverage | not measured in this run |")
    else:
        for label, key in (("Lines", "LINE"), ("Branches", "BRANCH")):
            covered = sum(int(row[key + "_COVERED"]) for row in rows)
            every = covered + sum(int(row[key + "_MISSED"]) for row in rows)
            percent = 100 * covered / every
            print(f"| {label} covered | {covered:,} of {every:,} ({percent:.1f}%) |")
            if key == "LINE":
                enough = percent >= LEAST_LINES_COVERED
                closed |= not enough
                gate = "passed" if enough else "**FAILED**"
        print(f"| Quality gate: at least {LEAST_LINES_COVERED:.0f}% of the lines | {gate} |")
    if failed:
        print("\n| Failed test | Message |\n| --- | --- |")
        for name, message in failed[:40]:
            print(f"| {name} | {message} |")
        # The same list as one note on the page of the run, so that nobody has to search in the log.
        lines = "%0A".join(f"{name}: {message}".replace("%", "%25") for name, message in failed[:40])
        print(f"::error title={len(failed)} failed tests::{lines}", file=sys.stderr)
    return closed


def code():
    names = {"1": "high", "2": "medium", "3": "low"}
    count = dict.fromkeys(names.values(), 0)
    high = []
    for finding in ET.parse("target/spotbugsXml.xml").getroot().iter("BugInstance"):
        count[names[finding.get("priority")]] += 1
        if finding.get("priority") == "1":
            line = finding.find("SourceLine")
            place = "" if line is None else f"{line.get('sourcefile')}:{line.get('start')}"
            high.append((finding.get("type"), finding.find("Class").get("classname"), place))
    new = [item for item in high if item[:2] not in READ_AND_HARMLESS]
    print("| Static analysis (SpotBugs and FindSecBugs) | Findings |\n| --- | --- |")
    for name, number in count.items():
        print(f"| {name.capitalize()} priority | {number} |")
    print(f"| All | {sum(count.values())} |")
    print(f"| Quality gate: no new high-priority finding | {'**FAILED**' if new else 'passed'} |")
    print("\n| High-priority finding | Place | Status |\n| --- | --- | --- |")
    for kind, owner, place in high:
        print(f"| {kind} | {place} | {READ_AND_HARMLESS.get((kind, owner), '**new**')} |")
    return bool(new)


def rules():
    with open("target/pit-reports/mutations.csv", encoding="utf-8") as file:
        states = [row[5] for row in csv.reader(file)]
    missed = sum(state in ("SURVIVED", "NO_COVERAGE") for state in states)
    caught = len(states) - missed
    percent = 100 * caught / len(states)
    enough = percent >= LEAST_MISTAKES_CAUGHT
    print("| Mutation test of the game rules (PIT) | Result |\n| --- | --- |")
    print(f"| Deliberate mistakes in the code | {len(states):,} |")
    print(f"| Caught by the tests | {caught:,} ({percent:.1f}%) |")
    print(f"| Not caught | {missed} |")
    print(f"| Quality gate: at least {LEAST_MISTAKES_CAUGHT:.0f}% caught | {'passed' if enough else '**FAILED**'} |")
    return not enough


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    sys.exit(1 if {"tests": tests, "code": code, "rules": rules}[sys.argv[1]]() else 0)
