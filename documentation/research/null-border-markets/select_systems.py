"""Pick the study's systems from the SDE in the dev database and write them to <data>/systems.json."""
import collections, json, pathlib, subprocess, sys

OUT = pathlib.Path(sys.argv[1])
HUBS = {  # name: (system, region, station)
    "Jita": (30000142, 10000002, 60003760),
    "Amarr": (30002187, 10000043, 60008494),
    "Dodixie": (30002659, 10000032, 60011866),
    "Rens": (30002510, 10000030, 60004588),
    "Hek": (30002053, 10000042, 60005686),
}


def q(sql):
    cmd = ["docker", "exec", "-i", "eve-assist-postgres", "psql", "-v", "ON_ERROR_STOP=1", "-U", "postgres",
           "-d", "eveassist", "-At", "-F", "\t", "-c", sql]
    out = subprocess.run(cmd, capture_output=True, text=True, check=True).stdout
    return [line.split("\t") for line in out.splitlines()]


# region ids from 11000000 up are wormhole and other space with no gates
S = {int(i): {"name": n, "region": int(r), "security": float(s)} for i, n, r, s in q(
    'SELECT "solarSystemID", "solarSystemName", "regionID", security FROM sde."mapSolarSystems" WHERE "regionID" < 11000000')}
G = collections.defaultdict(set)
for a, b in q('SELECT "fromSolarSystemID", "toSolarSystemID" FROM sde."mapSolarSystemJumps"'):
    a, b = int(a), int(b)
    if a in S and b in S:
        G[a].add(b)
        G[b].add(a)
stations = {int(r[0]) for r in q('SELECT DISTINCT "solarSystemID" FROM sde."staStations"')}


def kind(i):
    return "high" if S[i]["security"] >= 0.45 else "low" if S[i]["security"] > 0.0 else "null"


def distances(starts, allowed=lambda i: True):
    d = {i: 0 for i in starts}
    queue = collections.deque(starts)
    while queue:
        x = queue.popleft()
        for y in G[x]:
            if y not in d and allowed(y):
                d[y] = d[x] + 1
                queue.append(y)
    return d


to_null = distances([i for i in S if kind(i) == "null" and G[i]])
from_jita = distances([HUBS["Jita"][0]])
from_jita_high = distances([HUBS["Jita"][0]], lambda i: kind(i) == "high")

group3 = set()
for n in [i for i in S if kind(i) == "null" and any(kind(j) != "null" for j in G[i])]:
    reach = distances([n])
    if min((d for i, d in reach.items() if kind(i) == "high"), default=99) > 3:
        low = {i: d for i, d in reach.items() if kind(i) == "low"}
        if low:
            group3.update(i for i, d in low.items() if d == min(low.values()))

hubs = {h[0] for h in HUBS.values()}
systems = {}
for i in S:
    if i in hubs or i not in from_jita:
        continue
    if kind(i) == "high" and to_null.get(i, 99) <= 3:
        group = "near_null"
    elif kind(i) == "high" and to_null.get(i, 99) >= 6:
        group = "control_candidate"
    elif i in group3:
        group = "low_sec"
    else:
        continue
    systems[i] = {**S[i], "group": group, "to_null": to_null.get(i), "from_jita": from_jita[i],
                  "highsec_route": i in from_jita_high, "station": i in stations}

OUT.mkdir(parents=True, exist_ok=True)
types = q('SELECT "typeID", coalesce("packagedVolume", volume, 0), "typeName" FROM sde."invTypes"')
(OUT / "types.json").write_text(json.dumps({t: [float(v), n] for t, v, n in types}))
(OUT / "systems.json").write_text(json.dumps({"hubs": HUBS, "systems": systems}, indent=1))
print(collections.Counter(s["group"] for s in systems.values()))
print("near_null without a high-sec route to Jita:",
      sum(s["group"] == "near_null" and not s["highsec_route"] for s in systems.values()))
