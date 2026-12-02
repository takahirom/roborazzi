"""Throwaway: pixel-compare Roborazzi record outputs between CI arms.

usage: compare.py <rec-dir> <left>:<right> ...
<rec-dir>/rec-<id>/ holds each arm's uploaded artifact.
"""
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET

# Known failures unrelated to arm64: Robolectric 4.15+ QualifierParser touches
# Configuration.colorMode (API 26+) without an SDK check (robolectric d1ce6a5c30).
KNOWN_FAILURES = {
    "com.github.takahirom.roborazzi.sample.AccessibilityLegendTest.composeLegendFailsBelowApi26",
}
MIN_PNGS = 50


def verify_arm(base):
    """Fail unless the record produced screenshots and only known tests failed."""
    pngs = glob.glob(os.path.join(base, "**", "build", "outputs", "roborazzi", "**", "*.png"), recursive=True)
    tests = 0
    failed = set()
    for p in glob.glob(os.path.join(base, "**", "build", "test-results", "**", "*.xml"), recursive=True):
        try:
            r = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        tests += int(r.get("tests", 0))
        for tc in r.iter("testcase"):
            if tc.findall("failure") or tc.findall("error"):
                failed.add(f"{tc.get('classname')}.{tc.get('name')}")
    unexpected = sorted(failed - KNOWN_FAILURES)
    print(f"pngs={len(pngs)} tests={tests} failed={sorted(failed)}")
    problems = []
    if len(pngs) < MIN_PNGS:
        problems.append(f"only {len(pngs)} PNGs (< {MIN_PNGS})")
    if tests == 0:
        problems.append("no test results")
    if unexpected:
        problems.append(f"unexpected failures: {unexpected}")
    if problems:
        print("FAIL: " + "; ".join(problems))
        sys.exit(1)


if sys.argv[1] == "--verify-arm":
    verify_arm(sys.argv[2])
    sys.exit(0)

import numpy as np
from PIL import Image

root = sys.argv[1]
pairs = [p.split(":") for p in sys.argv[2:]]
out_dir = "compare-out"
os.makedirs(out_dir, exist_ok=True)
pair_problems = []


def arm_dir(arm):
    return os.path.join(root, "rec-" + arm)


def pngs(arm):
    base = arm_dir(arm)
    result = {}
    for p in glob.glob(os.path.join(base, "**", "build", "outputs", "roborazzi", "**", "*.png"), recursive=True):
        result[os.path.relpath(p, base)] = p
    return result


def test_counts(arm):
    t = f = e = s = 0
    failed = []
    for p in glob.glob(os.path.join(arm_dir(arm), "**", "build", "test-results", "**", "*.xml"), recursive=True):
        try:
            r = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        t += int(r.get("tests", 0))
        f += int(r.get("failures", 0))
        e += int(r.get("errors", 0))
        s += int(r.get("skipped", 0))
        for tc in r.iter("testcase"):
            for fl in list(tc.findall("failure")) + list(tc.findall("error")):
                failed.append(f"{tc.get('classname')}.{tc.get('name')}: {(fl.get('message') or '')[:160]}")
    return t, f, e, s, failed


arms = sorted({a for p in pairs for a in p} | {os.path.basename(d)[4:] for d in glob.glob(os.path.join(root, "rec-*"))})
print("## Arms\n")
print("| arm | outcome | pngs | tests | failures | errors | skipped |")
print("|---|---|---|---|---|---|---|")
failures = {}
for a in arms:
    outcome_file = os.path.join(arm_dir(a), "outcome.txt")
    outcome = open(outcome_file).read().strip().split("outcome=")[-1] if os.path.exists(outcome_file) else "missing"
    t, f, e, s, failed = test_counts(a)
    failures[a] = failed
    print(f"| {a} | {outcome} | {len(pngs(a))} | {t} | {f} | {e} | {s} |")
print()
for a in arms:
    if failures[a]:
        print(f"<details><summary>{a}: {len(failures[a])} failed tests</summary>\n")
        for line in failures[a][:80]:
            print(f"- `{line}`")
        print("\n</details>\n")

report = {}
for left, right in pairs:
    lp, rp = pngs(left), pngs(right)
    common = sorted(set(lp) & set(rp))
    rows = []
    identical = size_diff = 0
    for k in common:
        a = np.asarray(Image.open(lp[k]).convert("RGBA"), dtype=np.int16)
        b = np.asarray(Image.open(rp[k]).convert("RGBA"), dtype=np.int16)
        if a.shape != b.shape:
            size_diff += 1
            rows.append({"file": k, "size": [list(a.shape), list(b.shape)]})
            continue
        d = np.abs(a - b).max(axis=2)
        n = int((d > 0).sum())
        if n == 0:
            identical += 1
            continue
        # Roborazzi's default: SimpleImageComparator(maxDistance = 0.007) on
        # Euclidean distance of RGBA/255, and ThresholdValidator(0).
        euclid = np.sqrt((((a - b).astype(np.float64) / 255.0) ** 2).sum(axis=2))
        rows.append({
            "file": k,
            "default_misses": int((euclid > 0.007).sum()),
            "diff_pixels": n,
            "diff_ratio": n / d.size,
            "max_delta": int(d.max()),
            "mean_delta_in_diff": float(d[d > 0].mean()),
        })
    differing = [r for r in rows if "diff_pixels" in r]
    differing.sort(key=lambda r: -r["diff_pixels"])
    name = f"{left}__vs__{right}"
    report[name] = {
        "only_left": sorted(set(lp) - set(rp)),
        "only_right": sorted(set(rp) - set(lp)),
        "common": len(common),
        "identical": identical,
        "size_diff": size_diff,
        "rows": rows,
    }
    buckets = {"1": 0, "2-4": 0, "5-16": 0, "17-64": 0, "65+": 0}
    for r in differing:
        m = r["max_delta"]
        key = "1" if m <= 1 else "2-4" if m <= 4 else "5-16" if m <= 16 else "17-64" if m <= 64 else "65+"
        buckets[key] += 1
    if not common or set(lp) != set(rp):
        pair_problems.append(f"{left} vs {right}: common={len(common)} only_left={len(set(lp) - set(rp))} only_right={len(set(rp) - set(lp))}")
    print(f"## {left} vs {right}\n")
    print(f"- common: {len(common)}, only {left}: {len(set(lp) - set(rp))}, only {right}: {len(set(rp) - set(lp))}")
    print(f"- pixel-identical: {identical}, size differs: {size_diff}, pixels differ: {len(differing)}")
    print(f"- max channel delta buckets (differing files): {buckets}")
    print(f"- would fail Roborazzi default verify (any pixel distance > 0.007): {sum(1 for r in differing if r['default_misses'] > 0)}")
    if differing:
        ratios = sorted(r["diff_ratio"] for r in differing)
        print(f"- diff ratio median {ratios[len(ratios)//2]:.5f}, max {ratios[-1]:.5f}")
        print("\n| file | diff px | default misses | ratio | max Δ | mean Δ |\n|---|---|---|---|---|---|")
        for r in differing[:25]:
            print(f"| {r['file'].split('roborazzi/')[-1]} | {r['diff_pixels']} | {r['default_misses']} | {r['diff_ratio']:.5f} | {r['max_delta']} | {r['mean_delta_in_diff']:.1f} |")
    print()
    # Save the worst ones for eyeballing: left | right | amplified diff mask.
    pair_dir = os.path.join(out_dir, name)
    os.makedirs(pair_dir, exist_ok=True)
    for r in differing[:30]:
        a = Image.open(lp[r["file"]]).convert("RGB")
        b = Image.open(rp[r["file"]]).convert("RGB")
        d = np.abs(np.asarray(a, dtype=np.int16) - np.asarray(b, dtype=np.int16)).max(axis=2)
        mask = np.where(d > 0, 255, 0).astype(np.uint8)
        canvas = Image.new("RGB", (a.width * 3, a.height), "white")
        canvas.paste(a, (0, 0))
        canvas.paste(b, (a.width, 0))
        canvas.paste(Image.fromarray(mask).convert("RGB"), (a.width * 2, 0))
        canvas.save(os.path.join(pair_dir, r["file"].replace("/", "__")))

with open(os.path.join(out_dir, "report.json"), "w") as fp:
    json.dump(report, fp, indent=1)

if pair_problems:
    print("FAIL: screenshot sets differ or are empty:\n- " + "\n- ".join(pair_problems))
    sys.exit(1)
