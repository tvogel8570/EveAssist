"""Compare the study groups in one snapshot: how full their markets are and how far their asks sit above Jita's.

Usage: analyze.py <data> [snapshot.json.gz]   (the newest snapshot when none is named)
"""
import collections, csv, gzip, json, math, pathlib, statistics, sys

D = pathlib.Path(sys.argv[1])
SNAP = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else sorted((D / "snapshots").glob("*.json.gz"))[-1]
SHARE = 0.05                             # EveAssist's price rule: the cheapest 5% of the volume
FEES = 0.03375 + 0.015                   # sales tax and broker fee, market-analysis.md defaults
HAUL = {"high": (300.0, 0.01), "low": (900.0, 0.06)}   # ISK per m3, share of cost (collateral; low sec adds 5% losses)
ACTIVE = 50                              # sell orders a system needs to count as having a market

study = json.loads((D / "systems.json").read_text())
systems = {int(i): s for i, s in study["systems"].items()}
types = {int(t): v for t, v in json.loads((D / "types.json").read_text()).items()}
with gzip.open(SNAP, "rt") as f:
    snap = json.load(f)
at = {name: snap["fields"].index(name) for name in snap["fields"]}

books = collections.defaultdict(lambda: collections.defaultdict(list))
counts, structure = collections.Counter(), collections.Counter()
jita_book = collections.defaultdict(list)
jita_station = study["hubs"]["Jita"][2]
npc = 0
for o in snap["orders"]:
    # NPC-seeded orders last 365 days, longer than a player's can: the same price everywhere, so not a market to compete in
    if o[at["duration"]] >= 365:
        npc += 1
        continue
    system, type_id, line = o[at["system_id"]], o[at["type_id"]], (o[at["price"]], o[at["volume_remain"]])
    if o[at["location_id"]] == jita_station:
        jita_book[type_id].append(line)
    if system in systems:
        books[system][type_id].append(line)
        counts[system] += 1
        structure[system] += o[at["location_id"]] > 10**12


def depth_price(orders):
    want = max(sum(v for _, v in orders) * SHARE, 1)
    got, isk = 0, 0.0
    for p, v in sorted(orders):
        take = min(v, want - got)
        got += take
        isk += take * p
        if got >= want:
            break
    return isk / got


jita = {t: depth_price(o) for t, o in jita_book.items()}
local = {i: {t: depth_price(o) for t, o in b.items() if t in jita and t in types} for i, b in books.items()}


def margins(i, haul):
    per_m3, share = haul
    return [(p * (1 - FEES) - jita[t] - types[t][0] * per_m3 - jita[t] * share) / jita[t] for t, p in local[i].items()]


def figures(i, haul=None):
    m = margins(i, haul or HAUL["low" if systems[i]["group"] == "low_sec" else "high"])
    return {"orders": counts[i], "items": len(m),
            "plausible": sum(0.10 <= x <= 1.0 for x in m) / len(m), "suspect": sum(x > 1.0 for x in m) / len(m),
            "plausible_count": sum(0.10 <= x <= 1.0 for x in m),
            "markup": statistics.median(p / jita[t] for t, p in local[i].items()),
            "structure": structure[i] / counts[i]}


def active(group, floor=ACTIVE):
    return [i for i, s in systems.items() if s["group"] == group and counts[i] >= floor and local.get(i)]


def match(test, pool):
    """One control for each test system, without replacement: similar order count and distance from Jita."""
    def gap(a, b):
        return abs(math.log(counts[a] / counts[b])) + abs(systems[a]["from_jita"] - systems[b]["from_jita"]) / 5
    free, pairs = set(pool), []
    for a in sorted(test, key=lambda i: -counts[i]):
        if free:
            b = min(free, key=lambda x: (gap(a, x), x))
            free.remove(b)
            pairs.append((a, b))
    return pairs


def summary(label, ids, haul=None):
    if not ids:
        print(f"{label:28} no systems")
        return
    f = [figures(i, haul) for i in ids]
    med = lambda k: statistics.median(x[k] for x in f)
    print(f"{label:28} n={len(ids):4}  orders {med('orders'):6.0f}  items {med('items'):5.0f}  "
          f"10-100% {med('plausible'):5.1%} ({med('plausible_count'):4.0f})  >100% {med('suspect'):5.1%}  "
          f"markup {med('markup'):4.2f}  structures {med('structure'):4.0%}")


def sign_test(wins, n):
    """Two-sided chance of a split at least this uneven from a fair coin."""
    k = max(wins, n - wins)
    return min(1.0, 2 * sum(math.comb(n, i) for i in range(k, n + 1)) / 2 ** n) if n else 1.0


print(f"{npc} NPC orders left out")
print(f"snapshot {SNAP.name}; values are medians over systems; margins are after fees and courier against Jita's ask")
print("\nHow many systems have a market")
for group in ("near_null", "control_candidate", "low_sec"):
    ids = [i for i, s in systems.items() if s["group"] == group]
    print(f"  {group:18} {len(ids):4} systems, median orders {statistics.median(counts[i] for i in ids):6.0f}, "
          + ", ".join(f">={k}: {sum(counts[i] >= k for i in ids) / len(ids):4.0%}" for k in (1, 20, ACTIVE, 200)))

for floor in (20, ACTIVE, 200):
    test = active("near_null", floor)
    pairs = match(test, active("control_candidate", floor))
    print(f"\nSystems with at least {floor} sell orders")
    summary("near null (group 1)", test)
    summary("matched control (group 2)", [b for _, b in pairs])
    summary("all far high sec", active("control_candidate", floor))
    summary("low sec (group 3)", active("low_sec", floor))
    for label, keep in (("all pairs", lambda a: True), ("high-sec route only", lambda a: systems[a]["highsec_route"])):
        ratios, diffs = [], []
        for a, b in pairs:
            if not keep(a):
                continue
            shared = local[a].keys() & local[b].keys()
            if len(shared) >= 10:
                ratios.append(statistics.median(local[a][t] / local[b][t] for t in shared))
            diffs.append(figures(a)["plausible"] - figures(b)["plausible"])
        wins, decided = sum(r > 1 for r in ratios), sum(r != 1 for r in ratios)
        print(f"  {label}: same items, near-null price / control price: median {statistics.median(ratios):.3f}, "
              f"dearer near null in {wins} of {decided} pairs (p={sign_test(wins, decided):.2f}); "
              f"10-100% share, near null minus control: median {statistics.median(diffs):+.1%}")

print(f"\nCourier sensitivity (systems with at least {ACTIVE} orders)")
for rate in (100.0, 1000.0):
    test = active("near_null")
    summary(f"near null, {rate:.0f} ISK/m3", test, (rate, 0.01))
    summary(f"control, {rate:.0f} ISK/m3", [b for _, b in match(test, active("control_candidate"))], (rate, 0.01))
summary("low sec, 300 ISK/m3 + 1%", active("low_sec"), HAUL["high"])

with open(D / "systems.csv", "w", newline="") as f:
    w = csv.writer(f)
    w.writerow(["system", "group", "security", "jumps_to_null", "jumps_from_jita", "highsec_route", "station",
                "orders", "items", "plausible_count", "plausible", "suspect", "markup", "structure"])
    for i, s in sorted(systems.items(), key=lambda x: (x[1]["group"], -counts[x[0]])):
        if s["group"] != "control_candidate":
            x = figures(i) if local.get(i) else {}
            w.writerow([s["name"], s["group"], round(s["security"], 2), s["to_null"], s["from_jita"], s["highsec_route"],
                        s["station"], counts[i]] + [round(x[k], 3) if k in x else "" for k in
                        ("items", "plausible_count", "plausible", "suspect", "markup", "structure")])

# Added after the first run: few matched pairs share 10 items, so also compare item by item across whole groups
print(f"\nItem by item, systems with at least {ACTIVE} orders (each item's median price over a group's systems)")
test = active("near_null")
pairs = match(test, active("control_candidate"))


def by_item(ids):
    prices = collections.defaultdict(list)
    for i in ids:
        for t, p in local[i].items():
            prices[t].append(p)
    return {t: statistics.median(p) for t, p in prices.items()}


big = [i for i in test if systems[i]["name"] in ("Stacmon", "Orvolle")]
for label, a, b in (("near null / matched control", test, [b for _, b in pairs]),
                    ("same, without Stacmon and Orvolle", [a for a, _ in pairs if a not in big],
                     [b for a, b in pairs if a not in big])):
    x, y = by_item(a), by_item(b)
    ratios = [x[t] / y[t] for t in x.keys() & y.keys()]
    print(f"  {label}: {len(ratios)} items, median ratio {statistics.median(ratios):.3f}, "
          f"dearer in the first {sum(r > 1 for r in ratios)}, cheaper {sum(r < 1 for r in ratios)}")

print("\nThe two largest near-null markets and their matched controls")
for a, b in pairs:
    if a in big:
        for i in (a, b):
            summary(f"{systems[i]['name']} ({systems[i]['from_jita']} from Jita)", [i])
