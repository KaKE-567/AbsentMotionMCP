DESCRIPTION = """Check a local campaign plan for missing evidence, timing holes and reused direction."""
import argparse
import json
from urllib.parse import urlsplit
from generate_keyframes import load, require


def check(plan, previous=None):
    issues, review = [], []
    shots = plan["shots"]
    require(isinstance(shots,list) and shots and type(plan["durationMs"]) is int and
            plan["durationMs"]>0, "supply shots and positive durationMs")
    def clean(v):
        return " ".join(v.lower().split()) if isinstance(v,str) else ""
    def url(v):
        u=urlsplit(v)
        return u.scheme=="https" and bool(u.hostname)
    if not clean(plan.get("product")) or not url(plan.get("brandSource","")):
        issues.append("identify product and HTTPS brand reference")
    if plan.get("mark") not in ("device-image","existing-model","user-supplied","pending","none-requested"):
        issues.append("identify mark availability")
    if plan.get("mark")=="pending":
        review.append("use a text-only fallback and report missing mark")
    if not clean(plan.get("sound")):
        issues.append("record sound plan or intentional silence")
    cursor=0
    for n,s in enumerate(shots,1):
        require(type(s["startMs"]) is int and type(s["endMs"]) is int,"integer shot times")
        if s["startMs"]!=cursor or s["endMs"]<=s["startMs"]:
            issues.append(f"shot {n} has a gap, overlap or invalid span")
        cursor=s["endMs"]
        for k in ("action","palette","layout","handoff","copy"):
            if not clean(s.get(k)):
                issues.append(f"shot {n} missing {k}")
        if s.get("kind")=="claim":
            if not url(s.get("source","")):
                issues.append(f"shot {n} requires a primary source")
            if not clean(s.get("scope")):
                issues.append(f"shot {n} requires scope")
            if s.get("comparison") and not clean(s.get("comparator")):
                issues.append(f"shot {n} needs a comparison baseline")
        elif s.get("kind") not in ("identity","illustration"):
            issues.append(f"shot {n} needs a kind")
        elif any(c.isdigit() for c in clean(s.get("copy"))):
            review.append(f"shot {n} check for unclassified numerical claims")
        if n>1 and all(clean(s.get(k))==clean(shots[n-2].get(k)) for k in ("layout","palette")):
            review.append(f"shot {n} repeats the prior layout and palette")
    if cursor!=plan["durationMs"]:
        issues.append("timeline does not match duration")
    if not any(s.get("kind")=="claim" for s in shots):
        review.append("no product fact demonstrated")
    if previous:
        for field in ("layout","action","palette","handoff"):
            old={clean(s.get(field)) for s in previous["shots"]}
            if sum(clean(s.get(field)) in old for s in shots)*2>=len(shots):
                review.append("at least half of shots reuse prior "+field)
    return dict(issues=issues,review=review,sourceVerification="manual",visualReview="pending")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("plan")
    p.add_argument("--previous")
    a=p.parse_args()
    try:
        report=check(load(a.plan),load(a.previous) if a.previous else None)
        print(json.dumps(report,indent=2))
        if report["issues"]:
            raise SystemExit(1)
    except (ValueError,KeyError,TypeError,AttributeError,OSError) as e:
        p.error(str(e))
