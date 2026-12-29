"""Read the sell orders of every region that holds a study system, and keep those in the study systems and hubs.

Writes <data>/snapshots/<UTC time>.json.gz. It keeps order_id and volume_remain, so Step 3 can compare snapshots.
"""
import concurrent.futures as cf
import gzip, json, pathlib, sys, time
import requests

D = pathlib.Path(sys.argv[1])
study = json.loads((D / "systems.json").read_text())
wanted = {int(i) for i in study["systems"]} | {h[0] for h in study["hubs"].values()}
regions = sorted({s["region"] for s in study["systems"].values()} | {h[1] for h in study["hubs"].values()})
FIELDS = ["order_id", "type_id", "system_id", "location_id", "price", "volume_remain", "volume_total", "issued", "duration"]

s = requests.Session()
s.headers["User-Agent"] = "market-study-script/1.0"


def page(region, n):
    for _ in range(5):
        r = s.get(f"https://esi.evetech.net/markets/{region}/orders",
                  params={"order_type": "sell", "page": n}, timeout=60)
        if r.status_code == 200:
            return r
        wait = int(r.headers.get("Retry-After") or r.headers.get("X-ESI-Error-Limit-Reset") or 5)
        print("retry", region, n, r.status_code, f"in {wait}s", flush=True)
        time.sleep(wait + 1)
    r.raise_for_status()
    raise RuntimeError(f"region {region} page {n}: status {r.status_code}")


orders, seen, meta = [], set(), {}
started = time.gmtime()


def keep(response):
    for o in response.json():
        # an order can move between pages while they are read
        if o["system_id"] in wanted and o["order_id"] not in seen:
            seen.add(o["order_id"])
            orders.append([o[f] for f in FIELDS])


for region in regions:
    first = page(region, 1)
    pages = int(first.headers.get("X-Pages", 1))
    modified = {first.headers.get("Last-Modified")}
    keep(first)
    with cf.ThreadPoolExecutor(4) as ex:
        for r in ex.map(lambda n: page(region, n), range(2, pages + 1)):
            modified.add(r.headers.get("Last-Modified"))
            keep(r)
    meta[region] = {"pages": pages, "last_modified": sorted(m for m in modified if m)}
    print(region, pages, "pages", "remaining", first.headers.get("X-Ratelimit-Remaining"), flush=True)

(D / "snapshots").mkdir(exist_ok=True)
path = D / "snapshots" / time.strftime("%Y%m%dT%H%MZ.json.gz", started)
with gzip.open(path, "wt") as f:
    json.dump({"fields": FIELDS, "regions": meta, "orders": orders}, f)
print(len(regions), "regions,", sum(m["pages"] for m in meta.values()), "pages,", len(orders), "orders ->", path)
