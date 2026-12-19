#!/usr/bin/env python3
"""Every test class must be picked up by some CI shard.

ScalaTest's `-w` (wildcardSuites) selects a suite when its fully qualified class name starts with
one of the given prefixes. The shards name prefixes, and shard 8 adds a catch-all: every test
*directory* that no shard names is turned into a package name and appended. Two things slip past
that catch-all, and both are silent - every shard still reports green:

- a file whose `package` declaration does not match its directory. The catch-all appends the
  directory's name, which is not a prefix of the class's real name, so the class runs nowhere.
- a class directly in a package that is the parent of a named one (`code.api`, parent of
  `code.api.v4_0_0`). The catch-all counts the parent as covered, so such a class runs only if a
  shard names it by its own prefix.

This check works per class. It reads each workflow's shard filters and rebuilds what the "Run tests"
step does with them: shard 1's classes as its grep finds them, and the catch-all from the SHARD1 to
SHARD7 lists that step writes out, not from the matrix. It fails for every concrete test class that no
shard selects, and for a class tagged PropGatedPublicEndpoint that shard 10, the only shard that
includes the tag, does not select.

Run from the repo root:
    python3 .github/scripts/check_shard_coverage.py

Exits 0 if every class is covered, 1 otherwise.
"""
import re
import sys
from pathlib import Path

WORKFLOWS = [
    Path(".github/workflows/build_pull_request.yml"),
    Path(".github/workflows/build_container.yml"),
]
TEST_ROOTS = [Path("obp-api/src/test/scala"), Path("obp-commons/src/test/scala")]
CATCH_ALL_SHARD = "8"
PROP_GATED_SHARD = "10"
SHARD1_DIR = Path("obp-api/src/test/scala/code/api/v4_0_0")

PACKAGE_RE = re.compile(r"^package\s+([\w.]+)", re.MULTILINE)
# A concrete top-level class that extends something. Abstract classes and traits are not run.
CLASS_RE = re.compile(r"^(?:final\s+)?class\s+([A-Z]\w*)[^\n]*\bextends\b", re.MULTILINE)


def shard_filters(workflow_text):
    """{shard: [prefix, ...]} from the matrix entries' `test_filter: >-` blocks."""
    filters = {}
    current = None
    lines = workflow_text.splitlines()
    i = 0
    while i < len(lines):
        line = lines[i]
        shard = re.match(r"^\s*- shard:\s*(\d+)\s*$", line)
        if shard:
            current = shard.group(1)
        elif current and re.match(r"^\s*test_filter:\s*>-\s*$", line):
            indent = None
            tokens = []
            i += 1
            while i < len(lines):
                body = lines[i]
                if not body.strip():
                    break
                this_indent = len(body) - len(body.lstrip())
                if indent is None:
                    indent = this_indent
                if this_indent < indent:
                    break
                tokens.extend(body.split())
                i += 1
            filters[current] = tokens
            continue
        i += 1
    return filters


def shard1_prefixes():
    """Shard 1's filter as its step builds it: `grep -l '^class.*extends'` over the v4_0_0 files, then
    `grep -hoP '^class \\K[A-Z][A-Za-z0-9_]+'` in each, without the Dynamic* classes of shard 9."""
    prefixes = []
    for path in sorted(SHARD1_DIR.glob("*.scala")):
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
        if not any(re.match(r"^class.*extends", line) for line in lines):
            continue
        for line in lines:
            name = re.match(r"^class ([A-Z][A-Za-z0-9_]+)", line)
            if name and not name.group(1).startswith("Dynamic"):
                prefixes.append("code.api.v4_0_0." + name.group(1))
    return prefixes


def catch_all_assigned(workflow_text):
    """The prefixes the shard 8 step counts as assigned: its SHARD1 to SHARD7 variables."""
    assigned = []
    for n in range(1, 8):
        value = re.search(r'^\s*SHARD%d="([^"]*)"' % n, workflow_text, re.MULTILINE)
        if value is None:
            return None
        assigned.extend(value.group(1).replace("\\", " ").split())
    return assigned


def test_directories():
    """Every directory holding a .scala test file, as a dotted name, as the catch-all builds it."""
    names = set()
    for root in TEST_ROOTS:
        for path in root.rglob("*.scala"):
            names.add(".".join(path.parent.relative_to(root).parts))
    return names


def catch_all_extras(assigned):
    """The workflow's catch-all: a directory none of the assigned prefixes covers, either way round."""
    extras = []
    for pkg in sorted(test_directories()):
        covered = any(pkg == p or pkg.startswith(p + ".") or p.startswith(pkg + ".") for p in assigned)
        if not covered:
            extras.append(pkg)
    return extras


def test_classes():
    """(fully qualified name, file, tagged PropGatedPublicEndpoint) for every concrete test class."""
    found = []
    for root in TEST_ROOTS:
        for path in sorted(root.rglob("*.scala")):
            text = path.read_text(encoding="utf-8", errors="replace")
            package = PACKAGE_RE.search(text)
            prefix = package.group(1) + "." if package else ""
            prop_gated = "PropGatedPublicEndpoint" in text
            for name in CLASS_RE.findall(text):
                found.append((prefix + name, path, prop_gated))
    return found


def uncovered(workflow):
    text = workflow.read_text(encoding="utf-8")
    filters = shard_filters(text)
    assigned = catch_all_assigned(text)
    if CATCH_ALL_SHARD not in filters or assigned is None:
        return None, filters
    selected_by = dict(filters)
    selected_by["1"] = shard1_prefixes()
    selected_by[CATCH_ALL_SHARD] = filters[CATCH_ALL_SHARD] + catch_all_extras(assigned + filters[CATCH_ALL_SHARD])
    missing = []
    for fqn, path, prop_gated in test_classes():
        shards = [shard for shard, prefixes in selected_by.items() if any(fqn.startswith(p) for p in prefixes)]
        if not shards:
            missing.append((fqn, path, "is selected by no shard"))
        elif prop_gated and PROP_GATED_SHARD not in shards:
            missing.append((fqn, path, f"is tagged PropGatedPublicEndpoint, which only shard {PROP_GATED_SHARD} runs"))
    return missing, filters


def main():
    failed = False
    for workflow in WORKFLOWS:
        missing, filters = uncovered(workflow)
        if missing is None:
            print(f"{workflow}: no shard {CATCH_ALL_SHARD} test_filter or SHARD1-SHARD7 list found; "
                  f"the parser no longer matches the workflow")
            failed = True
            continue
        if len(filters) < 2:
            print(f"{workflow}: only {len(filters)} shard filters found; the parser no longer matches the matrix")
            failed = True
            continue
        for fqn, path, problem in missing:
            print(f"{workflow}: {fqn} ({path}) {problem}")
            failed = True
    if failed:
        print("\nA test class that no shard selects never runs, and every shard still passes.")
        print("Fix the class's package declaration to match its directory, name it in a shard's test_filter,")
        print("or, in code.api.v4_0_0, declare it as `class Name ... extends` on one line, which shard 1's grep finds.")
        return 1
    print(f"Every test class is selected by a shard in {len(WORKFLOWS)} workflows.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
