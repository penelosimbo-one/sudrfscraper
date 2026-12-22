#!/bin/bash
# Run the built jar with its working files OUTSIDE the repository.
# The application rewrites its own resources (application.properties, which can hold a
# MySQL password, the court config and the captcha answers) and writes results next to
# them, so running it inside the checkout would put run state and case data into git.
# Usage: ./run_local.sh            (SUDRF_DATA overrides the data directory)
set -euo pipefail
REPO="$(cd "$(dirname "$0")" && pwd)"
DATA="${SUDRF_DATA:-$(dirname "$REPO")/sudrfscraper-data}"
JAVA="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}/bin/java"
RES="src/main/resources"
mkdir -p "$DATA/$RES" "$DATA/results"
# Static resources follow the checkout; run state is copied once and then kept.
rsync -a --exclude config/ --exclude captcha/ --exclude application.properties "$REPO/$RES/" "$DATA/$RES/"
rsync -a --ignore-existing "$REPO/$RES/config" "$REPO/$RES/captcha" "$REPO/$RES/application.properties" "$DATA/$RES/"
# The kept court config holds run state, so courts added to the checkout later are appended to it,
# and courts the checkout no longer reads through Firefox are switched over.
python3 -I - "$REPO/$RES/config" "$DATA/$RES/config" <<'PY'
import json, os, sys
source, kept = sys.argv[1:]
for name in ("config_sudrf.json", "config_sudrf_base.json"):
    courts = json.load(open(os.path.join(kept, name), encoding="utf-8"))
    ours = {c["id"]: c for c in json.load(open(os.path.join(source, name), encoding="utf-8"))}
    known = {court["id"] for court in courts}
    new = [court for court_id, court in ours.items() if court_id not in known]
    stale = [c for c in courts if c["connection"] == "SELENIUM" and ours.get(c["id"], c)["connection"] != "SELENIUM"]
    for court in stale:
        for key in ("connection", "searchPattern", "hasCaptcha", "strategyName"):
            court[key] = ours[court["id"]][key]
    if new or stale:
        target = os.path.join(kept, name)
        with open(target + ".new", "w", encoding="utf-8") as out:
            json.dump(courts + new, out, ensure_ascii=False, separators=(",", ":"))
        os.replace(target + ".new", target)
PY
mkdir -p "$DATA/$RES/temp" "$DATA/$RES/courts"
JAR="$(ls -t "$REPO"/target/*.jar | head -1)"
cd "$DATA"
# Loopback only: the web page has no login and accepts database credentials.
exec "$JAVA" -Dserver.address=127.0.0.1 -jar "$JAR" "$DATA"
