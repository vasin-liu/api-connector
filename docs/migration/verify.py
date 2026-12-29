"""Offline route and HTTP response checks. No runtime or vendor dependencies."""
import argparse
import json
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).parent


def coverage(routes, inventory):
    def keys(rows):
        return Counter((r["revision"], r["id"]) for r in rows)

    source, ledger = keys(routes), keys(inventory)
    if not source:
        raise ValueError("empty snapshot")
    return {
        "missing": sorted(source.keys() - ledger.keys()),
        "extra": sorted(ledger.keys() - source.keys()),
        "duplicates": sorted(k for k in source.keys() | ledger.keys()
                             if source[k] > 1 or ledger[k] > 1),
        "unresolved": [(r["id"], r["source"]) for r in routes if r["unresolved"]],
    }


def compare(old, new, rules, path=""):
    if type(old) is not type(new):
        yield path, "type"
    elif isinstance(old, dict):
        for key in sorted(old.keys() | new.keys()):
            child = path + "/" + key.replace("~", "~0").replace("/", "~1")
            if key not in new:
                yield child, "missing"
            elif key not in old:
                if path != "/headers":
                    yield child, "extra"
            else:
                yield from compare(old[key], new[key], rules, child)
    elif isinstance(old, list):
        if len(old) != len(new):
            yield path, "length"
        for i, pair in enumerate(zip(old, new)):
            yield from compare(*pair, rules, f"{path}/{i}")
    elif old != new and path not in rules:
        yield path, "value"


def response(row):
    return dict(status=row["status"], body=row["body"],
                headers={k.lower(): v for k, v in row["headers"].items()})


def contracts(cases, candidates, operations):
    def key(row):
        return row["id"], row["scenario"]

    results = {key(r): r for r in candidates}
    required = {key(c) for c in cases}
    if (not cases or len(required) != len(cases) or len(results) != len(candidates)
            or results.keys() - required or any(op not in operations for op, _ in required)):
        raise ValueError("empty, duplicate or unknown contract")
    report = {}
    for case in cases:
        op, scenario = key(case)
        record = report.setdefault(op, {"scenarios": {}, "state": "passed"})
        rules = {r["path"]: r["reason"] for r in case["ignore"]}
        if any(not p.startswith(("/body/", "/headers/")) or not reason.strip()
               for p, reason in rules.items()):
            raise ValueError("invalid exception")
        actual = results.get((op, scenario))
        state, errors = "pending", []
        if actual:
            errors = list(compare(case["request"], actual["request"], {}, "/request"))
            errors.extend(compare(response(case["expected"]), response(actual["actual"]), rules))
            if errors:
                state = "failed"
            elif actual.get("origin") == "candidate" and actual.get("build"):
                state = "passed"
        record["scenarios"][scenario] = dict(state=state, errors=errors, ignore=rules)
        if state == "failed" or record["state"] == "passed":
            record["state"] = state
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--candidates", type=Path)
    args = parser.parse_args()

    def read(path):
        return json.loads(path.read_text(encoding="utf-8-sig"))

    routes = read(ROOT / "routes.json")
    inventory = read(ROOT / "inventory.json")
    issues = coverage(routes, inventory)
    checks = contracts(read(ROOT / "cases.json"),
                       read(args.candidates) if args.candidates else [],
                       {r["id"] for r in inventory})
    passed = sum(r["state"] == "passed" for r in checks.values())
    print(json.dumps(dict(routes=len(routes), registered=len(inventory),
                          sampled=len(checks), passed=passed, issues=issues,
                          contracts=checks), ensure_ascii=True, indent=2))
    return int(any(issues.values()) or (args.candidates is not None and passed != len(checks)))


if __name__ == "__main__":
    raise SystemExit(main())
