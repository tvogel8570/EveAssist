"""Does buying in a smaller hub ever beat buying in Jita?
1. Trade into Jita: buy at a smaller hub's sell price, sell in Jita, checked against Jita's stored 30-day history.
2. Materials: for every item a recipe uses, is a smaller hub's ask cheaper than Jita's after the courier, and for how much stock?
"""
import json, csv, sys, statistics, subprocess
from collections import defaultdict

D = sys.argv[1]
HAUL, COLL, FEE = 300.0, 0.01, 0.03375 + 0.015
prices = json.load(open(f"{D}/prices.json"))
books = json.load(open(f"{D}/orders.json"))
types = {int(r[0]): (float(r[1] or 0), r[2]) for r in csv.reader(open(f"{D}/types.csv"))}
rows = json.load(open(f"{D}/gap_rows.json"))


def psql(q):
    return subprocess.run(["docker", "exec", "eve-assist-postgres", "psql", "-U", "postgres", "-d", "eveassist", "-Atc", q],
                          capture_output=True, text=True, check=True).stdout


hist = defaultdict(list)
for line in psql("select type_id, volume, average from market_history where region_id=10000002 and day > date '2026-12-08' - 31").split():
    t, v, a = line.split("|")
    hist[int(t)].append((int(v), float(a)))

# 1. Trade into Jita
into = [r for r in rows if r[1] == "Jita" and r[2] == "list" and r[5] > 0.10]
checked = passed = 0
examples = []
for src, _, _, t, _, _ in into:
    h = [d for d in hist.get(t, []) if d[0] > 0]
    if not h:
        continue
    checked += 1
    if len(h) < 10:
        continue
    units_day = sum(v for v, _ in h) / 30
    real = min(prices["Jita"][str(t)]["sell"], statistics.median(a for _, a in h))
    cost = prices[src][str(t)]["sell"]
    profit = real * (1 - FEE) - cost - types[t][0] * HAUL - cost * COLL
    if profit > 0 and profit * units_day * 0.10 >= 10e6:
        passed += 1
        examples.append((src, types[t][1], profit, units_day, profit * units_day * 0.10))
print(f"1. Into Jita: {len(into)} pair-items with a >10% listing gap; {checked} have Jita history in the app; "
      f"{passed} pass the analysis filters (10+ days, >=10M ISK/day at 10% of volume)")
for e in sorted(examples, key=lambda e: -e[4])[:10]:
    print(f"   {e[0]}->Jita {e[1][:40]:40} {e[2]:>14,.0f}/u {e[3]:6.1f} u/day {e[4]/1e6:6.1f}M/day")

# 2. Materials
materials = {int(x) for x in psql('select distinct "materialTypeID" from sde."industryActivityMaterials" where "activityID" in (1,8,11)').split()}
cheaper = []
for t in materials:
    j = prices["Jita"].get(str(t), {}).get("sell")
    if not j or t not in types:
        continue
    for hub in ("Amarr", "Dodixie", "Rens", "Hek"):
        a = prices[hub].get(str(t), {}).get("sell")
        if not a:
            continue
        landed = a + types[t][0] * HAUL + a * COLL
        if landed < j:
            # stock at the hub cheaper than Jita's price after the courier, and the ISK saved on it
            stock = sum(o[3] for o in books[hub]["orders"]
                        if o[0] == t and not o[1] and o[2] + types[t][0] * HAUL + o[2] * COLL < j)
            saved = sum((j - (o[2] + types[t][0] * HAUL + o[2] * COLL)) * o[3] for o in books[hub]["orders"]
                        if o[0] == t and not o[1] and o[2] + types[t][0] * HAUL + o[2] * COLL < j)
            cheaper.append((hub, t, (j - landed) / j, stock, saved))
priced = sum(1 for t in materials if prices["Jita"].get(str(t), {}).get("sell"))
print(f"\n2. Materials: {priced} recipe materials have a Jita price; {len({c[1] for c in cheaper})} are cheaper at another hub "
      f"after a {HAUL:.0f} ISK/m3 courier ({len(cheaper)} hub-material pairs)")
print(f"   ISK saved if all that cheaper stock were bought once: {sum(c[4] for c in cheaper)/1e6:,.0f}M")
for hub, t, pct, stock, saved in sorted(cheaper, key=lambda c: -c[4])[:12]:
    print(f"   {hub:8} {types[t][1][:40]:40} {pct:5.1%} cheaper  {stock:>12,} units  {saved/1e6:8.1f}M saved")
