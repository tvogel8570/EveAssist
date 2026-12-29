"""Fetch the whole order book of five hub regions and keep the orders at each hub station."""
import json, sys, time, concurrent.futures as cf
import requests

HUBS = {  # name: (region, station)
    "Jita": (10000002, 60003760),
    "Amarr": (10000043, 60008494),
    "Dodixie": (10000032, 60011866),
    "Rens": (10000030, 60004588),
    "Hek": (10000042, 60005686),
}
OUT = sys.argv[1]
s = requests.Session()
s.headers["User-Agent"] = "hub-study-script/1.0"


def page(region, n):
    for attempt in range(5):
        r = s.get(f"https://esi.evetech.net/markets/{region}/orders",
                  params={"order_type": "all", "page": n}, timeout=60)
        if r.status_code == 200:
            return r
        print("retry", region, n, r.status_code, r.headers.get("Retry-After"), flush=True)
        time.sleep(int(r.headers.get("Retry-After", 5)) + 1)
    r.raise_for_status()


result = {}
for name, (region, station) in HUBS.items():
    t = time.time()
    first = page(region, 1)
    pages = int(first.headers["X-Pages"])
    modified = {first.headers.get("Last-Modified")}
    orders = [o for o in first.json() if o["location_id"] == station]
    with cf.ThreadPoolExecutor(4) as ex:
        for r in ex.map(lambda n: page(region, n), range(2, pages + 1)):
            modified.add(r.headers.get("Last-Modified"))
            orders += [o for o in r.json() if o["location_id"] == station]
    print(name, pages, "pages", len(orders), "hub orders", f"{time.time()-t:.0f}s", modified, flush=True)
    result[name] = {"region": region, "station": station, "last_modified": sorted(m for m in modified if m),
                    "orders": [[o["type_id"], o["is_buy_order"], o["price"], o["volume_remain"], o["issued"]] for o in orders]}
json.dump(result, open(OUT, "w"))
