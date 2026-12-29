"""Fetch 30 days of market history for a seeded random sample of gap candidates, at 90 calls a minute."""
import json, csv, random, sys, time
import requests

D = sys.argv[1]
rows = json.load(open(f"{D}/gap_rows.json"))
builds = {int(r[0]) for r in csv.reader(open(f"{D}/builds.csv"))}
region = {"Amarr": 10000043, "Dodixie": 10000032, "Rens": 10000030, "Hek": 10000042}
rng = random.Random(20261208)
sample = []
for hub, rg in region.items():
    cand = sorted({r[3] for r in rows if r[1] == hub and r[5] > 0.10 and r[4] >= 1e6})
    built = [t for t in cand if t in builds]
    trade = [t for t in cand if t not in builds]
    sample += [(hub, rg, t, "build") for t in rng.sample(built, min(150, len(built)))]
    sample += [(hub, rg, t, "trade") for t in rng.sample(trade, min(150, len(trade)))]
print(len(sample), "calls", flush=True)

s = requests.Session()
s.headers["User-Agent"] = "hub-study-script/1.0"
out = []
for i, (hub, rg, t, kind) in enumerate(sample):
    start = time.time()
    r = s.get(f"https://esi.evetech.net/markets/{rg}/history", params={"type_id": t}, timeout=60)
    if r.status_code == 429:
        time.sleep(int(r.headers.get("Retry-After", 60)) + 1)
        r = s.get(f"https://esi.evetech.net/markets/{rg}/history", params={"type_id": t}, timeout=60)
    days = r.json()[-30:] if r.status_code == 200 else None
    out.append({"hub": hub, "type": t, "kind": kind, "status": r.status_code, "days": days})
    if i % 100 == 0:
        print(i, r.status_code, r.headers.get("X-Ratelimit-Remaining"), flush=True)
    time.sleep(max(0, 60 / 90 - (time.time() - start)))
json.dump(out, open(f"{D}/history_sample.json", "w"))
print("done", flush=True)
