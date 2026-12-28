"""Print a one-line summary of the JUnit XML results and fail when they are missing or empty.

Used by .github/workflows/ci.yml after the test step. With --must-not-run NAME it also fails when a
test class whose result file name contains NAME ran, for tests the job is meant to leave out.
"""
import argparse
import glob
import os
import sys
import xml.etree.ElementTree as ET


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--results", default="build/test-results/test")
    parser.add_argument("--must-not-run", action="append", default=[])
    args = parser.parse_args()

    files = sorted(glob.glob(os.path.join(args.results, "TEST-*.xml")))
    if not files:
        print(f"No JUnit results found in {args.results}", file=sys.stderr)
        return 1

    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    for path in files:
        suite = ET.parse(path).getroot()
        for key in totals:
            totals[key] += int(suite.get(key, "0"))

    line = f"Test classes: {len(files)}, " + ", ".join(f"{key}: {value}" for key, value in totals.items())
    print(line)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write(line + "\n")

    status = 0
    for name in args.must_not_run:
        ran = [os.path.basename(path) for path in files if name in os.path.basename(path)]
        if ran:
            print(f"{name} is meant to be left out of this job but ran: {', '.join(ran)}", file=sys.stderr)
            status = 1
    if totals["tests"] == 0:
        print("The JUnit results contain zero tests", file=sys.stderr)
        status = 1
    return status


if __name__ == "__main__":
    sys.exit(main())
