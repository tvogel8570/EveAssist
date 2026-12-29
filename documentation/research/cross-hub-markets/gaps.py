"""Price every item at five hubs the way EveAssist does (5% depth), and list the price gaps that survive a courier."""
import csv, json, sys
from collections import defaultdict

D = sys.argv[1]
SHARE = 0.05
SALES_TAX, BROKER = 0.03375, 0.015  # market-analysis.md defaults
HAUL_M3, COLLATERAL = 300.0, 0.01

books = json.load(open(f"{D}/orders.json"))
types = {int(r[0]): (float(r[1] or 0), r[2]) for r in csv.reader(open(f"{D}/types.csv"))}


def depth_price(orders, cheapest_first):
    orders = sorted(orders, key=lambda o: o[0], reverse=not cheapest_first)
    total = sum(v for _, v in orders)
    want, got, isk = max(total * SHARE, 1), 0, 0.0
    for p, v in orders:
        take = min(v, want - got)
        got += take; isk += take * p
        if got >= want:
            break
    return isk / got, total, len(orders)


prices = {}  # hub -> type -> dict
for hub, b in books.items():
    sides = defaultdict(lambda: ([], []))
    for t, buy, p, v, _ in b["orders"]:
        sides[t][1 if buy else 0].append((p, v))
    prices[hub] = {}
    for t, (sells, buys) in sides.items():
        q = {}
        if sells:
            q["sell"], q["sell_units"], q["sell_orders"] = depth_price(sells, True)
        if buys:
            q["buy"], q["buy_units"], _ = depth_price(buys, False)
        prices[hub][t] = q
json.dump({h: {str(t): q for t, q in m.items()} for h, m in prices.items()}, open(f"{D}/prices.json", "w"))

rows = []
for src in prices:
    for dst in prices:
        if src == dst:
            continue
        for t, a in prices[src].items():
            if "sell" not in a or t not in types:
                continue
            b = prices[dst].get(t, {})
            cost = a["sell"]
            haul = types[t][0] * HAUL_M3 + cost * COLLATERAL
            for mode, key, fee in (("list", "sell", SALES_TAX + BROKER), ("instant", "buy", SALES_TAX)):
                if key in b:
                    profit = b[key] * (1 - fee) - cost - haul
                    if profit > 0:
                        rows.append((src, dst, mode, t, profit, profit / cost))
print("profitable pair-mode-item rows:", len(rows))
for mode in ("list", "instant"):
    for lo in (0.05, 0.20):
        r = [x for x in rows if x[2] == mode and x[5] > lo]
        print(mode, f">{lo:.0%} return:", len(r), "rows,", len({x[3] for x in r}), "items")
json.dump(rows, open(f"{D}/gap_rows.json", "w"))
