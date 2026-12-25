# Builds app/src/main/res/raw/airports.bin from the OurAirports list (public domain).
# Usage: python3 tools/mkairports.py airports.csv app/src/main/res/raw/airports.bin
import csv, gzip, re, sys

SIZE = {"large_airport": 0, "medium_airport": 1, "small_airport": 2}
rows = []
with open(sys.argv[1], encoding="utf-8", newline="") as f:
    for a in csv.DictReader(f):
        if a["scheduled_service"] != "yes" or a["type"] not in SIZE or not a["iata_code"]:
            continue
        clean = lambda s: " ".join(s.split())
        name = clean(a["name"])
        name = re.sub(r" (International )?Airport$", "", name) or name
        city = clean(re.split(r"[,(/]", a["municipality"])[0])
        rows.append((a["iata_code"], "%.4f" % float(a["latitude_deg"]), "%.4f" % float(a["longitude_deg"]),
                     str(SIZE[a["type"]]), a["iso_country"], name, city))
rows.sort()
data = "".join("\t".join(r) + "\n" for r in rows).encode("utf-8")
with open(sys.argv[2], "wb") as f:
    f.write(gzip.compress(data, 9, mtime=0))
print(len(rows), "airports, raw", len(data))
