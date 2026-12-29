"""Split the cheaper-elsewhere materials into: Jita's ask is inflated (above Jita's own traded median) vs genuinely cheaper elsewhere."""
import json, csv, sys, statistics, subprocess
from collections import defaultdict

D = sys.argv[1]
HAUL, COLL = 300.0, 0.01
prices = json.load(open(f"{D}/prices.json"))
types = {int(r[0]): (float(r[1] or 0), r[2]) for r in csv.reader(open(f"{D}/types.csv"))}


def psql(q):
    return subprocess.run(["docker", "exec", "eve-assist-postgres", "psql", "-U", "postgres", "-d", "eveassist", "-Atc", q],
                          capture_output=True, text=True, check=True).stdout


hist = defaultdict(list)
for line in psql("select type_id, volume, average from market_history where region_id=10000002 and day > date '2026-12-08' - 31").split():
    t, v, a = line.split("|")
    if int(v) > 0:
        hist[int(t)].append((int(v), float(a)))
materials = {int(x) for x in psql('select distinct "materialTypeID" from sde."industryActivityMaterials" where "activityID" in (1,8,11)').split()}

kinds = defaultdict(list)
for t in materials:
    j = prices["Jita"].get(str(t), {}).get("sell")
    if not j or t not in types:
        continue
    best = None
    for hub in ("Amarr", "Dodixie", "Rens", "Hek"):
        a = prices[hub].get(str(t), {}).get("sell")
        if a:
            landed = a + types[t][0] * HAUL + a * COLL
            if landed < j and (best is None or landed < best[1]):
                best = (hub, landed)
    if not best:
        continue
    h = hist.get(t, [])
    if len(h) < 10:
        kinds["no Jita history to judge"].append((t, best, j, None))
        continue
    med = statistics.median(a for _, a in h)
    units_day = sum(v for v, _ in h) / 30
    if best[1] < med * 0.95:
        kinds["cheaper than Jita's traded median by 5%+"].append((t, best, j, med, units_day))
    else:
        kinds["only cheaper than Jita's current ask"].append((t, best, j, med, units_day))
for k, v in kinds.items():
    print(f"{k}: {len(v)}")
print("\nCheaper than Jita's traded median by 5%+, by ISK traded a day in Jita:")
top = sorted(kinds["cheaper than Jita's traded median by 5%+"], key=lambda x: -x[3] * x[4])
for t, (hub, landed), j, med, ud in top[:20]:
    print(f"  {types[t][1][:38]:38} {hub:8} landed {landed:>13,.2f}  Jita ask {j:>13,.2f}  Jita median {med:>13,.2f}  "
          f"saves {1 - landed/med:5.1%}  Jita trades {med*ud/1e6:9,.0f}M ISK/day")
