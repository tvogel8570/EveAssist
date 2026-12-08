"""Evaluate the history sample: does the gap survive real trade volume and real traded prices?"""
import json, csv, sys, statistics
from collections import defaultdict

D = sys.argv[1]
HAUL_RATES = (100.0, 300.0, 1000.0)
COLLATERAL, FEE = 0.01, 0.03375 + 0.015
SHARE, MIN_DAYS, MIN_ISK_DAY = 0.10, 10, 10e6  # the app's analysis defaults

prices = json.load(open(f"{D}/prices.json"))
types = {int(r[0]): (float(r[1] or 0), r[2]) for r in csv.reader(open(f"{D}/types.csv"))}
builds = {int(r[0]): float(r[1]) for r in csv.reader(open(f"{D}/builds.csv"))}
rows = json.load(open(f"{D}/gap_rows.json"))
sample = json.load(open(f"{D}/history_sample.json"))
population = defaultdict(int)
for hub in ("Amarr", "Dodixie", "Rens", "Hek"):
    cand = {r[3] for r in rows if r[1] == hub and r[5] > 0.10 and r[4] >= 1e6}
    population[(hub, "build")] = len([t for t in cand if t in builds])
    population[(hub, "trade")] = len([t for t in cand if t not in builds])

results = {rate: [] for rate in HAUL_RATES}
counts = defaultdict(lambda: defaultdict(int))
for s in sample:
    hub, t, kind, days = s["hub"], s["type"], s["kind"], s["days"] or []
    key = (hub, kind)
    counts[key]["sampled"] += 1
    traded = [d for d in days if d["volume"] > 0]
    if len(traded) < MIN_DAYS:
        continue
    counts[key]["traded"] += 1
    units_day = sum(d["volume"] for d in days) / 30
    real_price = min(prices[hub][str(t)]["sell"], statistics.median(d["average"] for d in traded))
    jita = prices["Jita"].get(str(t), {}).get("sell")
    sources = [(h, p[str(t)]["sell"]) for h, p in prices.items() if h != hub and "sell" in p.get(str(t), {})]
    if kind == "build" and jita:
        sources = [("Jita", jita)]
    if not sources:
        continue
    src, cost = min(sources, key=lambda x: x[1])
    for rate in HAUL_RATES:
        haul = types[t][0] * rate + cost * COLLATERAL
        profit = real_price * (1 - FEE) - cost - haul
        isk_day = profit * units_day * SHARE
        if profit > 0 and isk_day >= MIN_ISK_DAY:
            results[rate].append((hub, kind, t, src, profit, units_day, isk_day))

print("Sample, by hub and kind: sampled / traded on 10+ of 30 days / population")
for key in sorted(counts):
    print(" ", key, counts[key]["sampled"], counts[key]["traded"], population[key])
for rate in HAUL_RATES:
    r = results[rate]
    print(f"\nHauling {rate:,.0f} ISK/m3: {len(r)} sampled pairs pass (10+ days, >= 10M ISK/day at 10% of volume)")
    est_n = est_isk = 0.0
    for key in sorted(counts):
        hits = [x for x in r if (x[0], x[1]) == key]
        if counts[key]["sampled"]:
            factor = population[key] / counts[key]["sampled"]
            est_n += len(hits) * factor
            est_isk += sum(x[6] for x in hits) * factor
    print(f"  scaled to all candidates: ~{est_n:,.0f} pairs, ~{est_isk/1e6:,.0f}M ISK/day")
    for hub, kind, t, src, profit, ud, iskd in sorted(r, key=lambda x: -x[6])[:15]:
        print(f"  {kind:5} {src}->{hub} {types[t][1][:38]:38} {profit:>14,.0f}/u {ud:7.1f} u/day {iskd/1e6:7.1f}M/day")
