"""For the pairs that passed: compare the destination's 30-day traded median with Jita's own, from the app's stored history."""
import json, csv, sys, statistics, subprocess
D = sys.argv[1]
prices = json.load(open(f"{D}/prices.json"))
names = {int(r[0]): r[2] for r in csv.reader(open(f"{D}/types.csv"))}
picks = {"Rens": [], "Hek": [], "Amarr": [], "Dodixie": []}
want = ["Widow", "Large Remote Repair Augmentor II", "Capital Propulsion Engine Blueprint", "Standup M-Set TE Research Accelerator",
        "XL Torpedo Launcher II", "Inherent Implants 'Lancer' Large Energy Turret LE-1003", "Ultratidal Entropic Disintegrator II",
        "Low-grade Amulet Omega", "Torrent", "High-grade Crystal Beta", "Capital Cargohold Optimization II",
        "Centus C-Type Kinetic Armor Hardener", "Standup Templar II"]
sample = json.load(open(f"{D}/history_sample.json"))
for s in sample:
    n = names[s["type"]]
    if not s["days"] or not any(n.startswith(w) for w in want):
        continue
    traded = [d for d in s["days"] if d["volume"] > 0]
    if len(traded) < 10:
        continue
    dst_med = statistics.median(d["average"] for d in traded)
    q = (f"select coalesce(percentile_cont(0.5) within group (order by average),0), count(*) from market_history "
         f"where region_id=10000002 and type_id={s['type']} and day > current_date - 31 and volume > 0")
    out = subprocess.run(["docker", "exec", "eve-assist-postgres", "psql", "-U", "postgres", "-d", "eveassist", "-Atc", q],
                         capture_output=True, text=True).stdout.strip().split("|")
    jita_med, jita_days = float(out[0]), int(out[1])
    jsell = prices["Jita"].get(str(s["type"]), {}).get("sell", 0)
    print(f"{n[:40]:40} {s['hub']:8} Jita sell now {jsell:>15,.0f}  Jita median {jita_med:>15,.0f} ({jita_days}d)  "
          f"{s['hub']} median {dst_med:>15,.0f}  gap of medians {(dst_med/jita_med-1) if jita_med else float('nan'):6.1%}")
