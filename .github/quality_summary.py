"""Prints the test and coverage totals of the last run as a short Markdown table."""
import csv
import glob
import xml.etree.ElementTree as ET

total = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
for name in glob.glob("target/surefire-reports/TEST-*.xml"):
    suite = ET.parse(name).getroot()
    for key in total:
        total[key] += int(suite.get(key, 0))
failed = total["failures"] + total["errors"]
print("| Check | Result |\n| --- | --- |")
print(f"| JUnit tests | {total['tests']:,} run, {failed} failed, {total['skipped']} skipped |")
try:
    with open("target/site/jacoco/jacoco.csv", encoding="utf-8") as file:
        rows = list(csv.DictReader(file))
except FileNotFoundError:
    print("| Coverage | no report: the tests did not finish |")
else:
    for label, key in (("Lines", "LINE"), ("Branches", "BRANCH")):
        covered = sum(int(row[key + "_COVERED"]) for row in rows)
        every = covered + sum(int(row[key + "_MISSED"]) for row in rows)
        print(f"| {label} covered | {covered:,} of {every:,} ({100 * covered / every:.1f}%) |")
