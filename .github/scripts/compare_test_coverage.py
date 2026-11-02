#!/usr/bin/env python3
# Copyright 2026 Kenny Root
# SPDX-License-Identifier: Apache-2.0
"""Compare JaCoCo XML reports produced with identical production sources/filters.

Usage: compare_test_coverage.py BASELINE.xml CANDIDATE.xml
Run separately for each flavor. For cross-tier comparisons, first generate each
report from merged JaCoCo execution data; overlapping XML totals cannot be added.
"""

import sys
import xml.etree.ElementTree as ET


def read_report(path):
    root = ET.parse(path).getroot()
    lines = set()
    branches = {}
    totals = {}
    for package in root.findall("package"):
        for source in package.findall("sourcefile"):
            for line in source.findall("line"):
                if int(line.get("ci", "0")):
                    lines.add((package.get("name"), source.get("name"), int(line.get("nr"))))
        for cls in package.findall("class"):
            for method in cls.findall("method"):
                for counter in method.findall("counter"):
                    if counter.get("type") == "BRANCH":
                        key = (cls.get("name"), method.get("name"), method.get("desc"))
                        branches[key] = int(counter.get("covered"))
    for counter in root.findall("counter"):
        if counter.get("type") in ("LINE", "BRANCH"):
            totals[counter.get("type")] = (
                int(counter.get("covered")), int(counter.get("missed"))
            )
    if set(totals) != {"LINE", "BRANCH"} or not lines:
        raise ValueError(f"Incomplete or empty coverage report: {path}")
    return lines, branches, totals


def compare(baseline, candidate):
    before_lines, before_branches, before_totals = read_report(baseline)
    after_lines, after_branches, after_totals = read_report(candidate)
    failures = []
    for package, source, line in sorted(before_lines - after_lines):
        failures.append(f"Lost line: {package}/{source}:{line}")
    for method, covered in sorted(before_branches.items()):
        remaining = after_branches.get(method, 0)
        if remaining < covered:
            failures.append(f"Lost branches: {method}: {covered} -> {remaining}")
    for kind in ("LINE", "BRANCH"):
        before, after = before_totals[kind], after_totals[kind]
        if sum(before) != sum(after):
            failures.append(f"Changed {kind} denominator: {sum(before)} -> {sum(after)}")
        if after[0] < before[0]:
            failures.append(f"Reduced covered {kind}: {before[0]} -> {after[0]}")
        print(f"{kind}: {before[0]} -> {after[0]} covered")
    if failures:
        raise ValueError("\n".join(failures))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    try:
        compare(*sys.argv[1:])
    except (ValueError, OSError, ET.ParseError) as error:
        raise SystemExit(str(error)) from error
