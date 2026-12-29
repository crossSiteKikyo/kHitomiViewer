"""Collect public tag indexes and count character/series co-occurrences."""

import argparse
import base64
import http.client
import json
import ssl
import struct
import threading
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import quote

if __package__:
    from .collect_tags import BASE, OUT
    from .select_translations import MIN_GALLERIES, read
else:
    from collect_tags import BASE, OUT
    from select_translations import MIN_GALLERIES, read

HOST = "ltn.gold-usergeneratedcontent.net"
CACHE = OUT / "tag_indexes.jsonl"
DEST = OUT / "character_links"
MIN_COUNT = MIN_GALLERIES["character"]


def targets(counts):
    return sorted((k for k, n in counts.items() if k.startswith("parody:") or
                   (k.startswith("character:") and n >= MIN_COUNT)),
                  key=lambda k: (-counts[k], k))


def index_path(key):
    field, term = key.split(":", 1)
    area = "series" if field == "parody" else "character"
    return f"/n/{area}/{quote(term, safe='')}-all.nozomi"


def ids(data):
    if not data or len(data) % 4:
        raise ValueError("Invalid index length")
    result = {n for n, in struct.iter_unpack(">I", data)}
    if min(result) == 0 or max(result) >= 100_000_000:
        raise ValueError("Invalid gallery ID")
    return result


def load_cache():
    entries = {}
    if CACHE.exists():
        with CACHE.open(encoding="utf-8") as f:
            for line in f:
                if line.endswith("\n"):
                    key, timestamp, encoded = json.loads(line)
                    entries[key] = (timestamp, base64.b64decode(encoded, validate=True))
    return entries


def collect(keys, entries):
    context = ssl.create_default_context()
    local = threading.local()
    gate = threading.Lock()
    next_request = 0

    def fetch(key):
        nonlocal next_request
        with gate:
            time.sleep(max(0, next_request - time.monotonic()))
            next_request = time.monotonic() + 0.05
        if not hasattr(local, "conn"):
            local.conn = http.client.HTTPSConnection(HOST, timeout=20, context=context)
        conn = local.conn
        try:
            conn.request("GET", index_path(key), headers={"Referer": "https://hitomi.la/"})
            response = conn.getresponse()
            data = response.read()
            if response.status == 429:
                with gate:
                    next_request = max(next_request, time.monotonic() + 60)
            if response.status != 200:
                return key, None, str(response.status)
            ids(data)
            return key, data, None
        except (OSError, http.client.HTTPException, ValueError) as exc:
            conn.close()
            return key, None, ascii(exc)

    todo = [k for k in keys if k not in entries]
    if not todo:
        return {}
    started = time.monotonic()
    with CACHE.open("a+b") as file, ThreadPoolExecutor(max_workers=12) as pool:
        # Discard only an interrupted final write before appending.
        if file.tell():
            file.seek(-1, 2)
            if file.read(1) != b"\n":
                file.seek(0)
                file.truncate(file.read().rfind(b"\n") + 1)
        for attempt in range(3):
            errors = {}
            for i, (key, data, error) in enumerate(pool.map(fetch, todo), 1):
                if error:
                    errors[key] = error
                else:
                    stamp = int(time.time())
                    entries[key] = (stamp, data)
                    row = [key, stamp, base64.b64encode(data).decode("ascii")]
                    file.write((json.dumps(row) + "\n").encode())
                    file.flush()
                if i % 500 == 0 or i == len(todo) or i == 50:
                    print(attempt + 1, i, "/", len(todo), int(time.monotonic() - started),
                          "seconds", Counter(errors.values()).most_common(3), flush=True)
            if not errors:
                break
            todo = list(errors)
    return errors


def character_row(galleries, series_by_id):
    """Count every pair once per gallery. Crossovers are separate evidence."""
    hits, single = Counter(), Counter()
    unmatched = multi = 0
    for gid in galleries:
        series = series_by_id.get(gid, ())
        if not series:
            unmatched += 1
        elif len(series) == 1:
            single[series[0]] += 1
        else:
            multi += 1
        hits.update(series)
    ranked = sorted(hits, key=lambda key: (-single[key], -hits[key], key))
    candidates = [dict(parody=k, shared=hits[k], single=single[k]) for k in ranked]
    # "original" is evidence of co-occurrence, not a franchise name.
    first = next((k for k in ranked if k != "parody:original"), None)
    if not first:
        status = "original_only" if hits else "unmatched"
    elif single[first] >= 3 and single[first] * 2 > len(galleries):
        status = "majority"
    elif not single[first]:
        status = "multi_only"
    else:
        status = "mixed"
    return dict(galleries=len(galleries), unmatched=unmatched, multi=multi, status=status,
                primary=first if status == "majority" else None, candidates=candidates)


def summarize(counts, entries, translations):
    keys = targets(counts)
    missing = [k for k in keys if k not in entries]
    if missing:
        raise ValueError(f"Missing {len(missing)} indexes, cannot compute full report")
    series_by_id = {}
    by_parody = {}
    count_changes = {}
    for key in keys:
        if not key.startswith("parody:"):
            continue
        galleries = ids(entries[key][1])
        if len(galleries) != counts[key]:
            count_changes[key] = [counts[key], len(galleries)]
        by_parody[key] = dict(korean=translations.get(key), galleries=len(galleries),
                              characters=[])
        for gid in galleries:
            series_by_id.setdefault(gid, []).append(key)

    by_character = {}
    for key in keys:
        if not key.startswith("character:"):
            continue
        galleries = ids(entries[key][1])
        if len(galleries) != counts[key]:
            count_changes[key] = [counts[key], len(galleries)]
        row = character_row(galleries, series_by_id)
        row["index_count"] = counts[key]
        by_character[key] = row
        for pair in row["candidates"]:
            parody = pair["parody"]
            pair["korean"] = by_parody[parody]["korean"]
            by_parody[parody]["characters"].append(dict(
                character=key, shared=pair["shared"], single=pair["single"],
                primary=row["primary"] == parody))
    for group in by_parody.values():
        group["characters"].sort(key=lambda c: (
            not c["primary"], -c["single"], -c["shared"], c["character"]))
    stamps = [entries[k][0] for k in keys]
    summary = dict(
        min_character_galleries=MIN_COUNT,
        collected_utc=[datetime.fromtimestamp(t, timezone.utc).isoformat()
                       for t in (min(stamps), max(stamps))],
        characters=len(by_character), parodies=len(by_parody),
        linked_parodies=sum(bool(p["characters"]) for p in by_parody.values()),
        pairs=sum(len(r["candidates"]) for r in by_character.values()),
        pairs_with_single=sum(p["single"] > 0 for r in by_character.values()
                              for p in r["candidates"]),
        statuses=Counter(r["status"] for r in by_character.values()),
        changed_counts=len(count_changes))
    primary = {k: r["primary"] for k, r in by_character.items()}
    return {"by_character": by_character, "by_parody": by_parody, "primary": primary,
            "count_changes": count_changes, "summary": summary}


def review_html(characters):
    template = Path(__file__).with_suffix(".html").read_text(encoding="utf-8")
    payload = json.dumps(characters, ensure_ascii=False, separators=(",", ":"))
    return template.replace("__CHARACTER_DATA__", payload.replace("<", r"\u003c"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--refresh", action="store_true", help="Refetch all indexes")
    mode.add_argument("--offline", action="store_true", help="Only read previously downloaded indexes")
    args = parser.parse_args()
    counts = read(OUT / "gallery_counts.json")
    keys = targets(counts)
    if not any(k.startswith("character:") for k in keys) or not any(
            k.startswith("parody:") for k in keys):
        raise SystemExit("Missing character or series counts")
    DEST.mkdir(parents=True, exist_ok=True)
    if args.refresh:
        CACHE.write_bytes(b"")
    entries = load_cache()
    if not args.offline:
        errors = collect(keys, entries)
        (DEST / "errors.json").write_text(json.dumps(errors, indent=2), encoding="utf-8")
        if errors:
            raise SystemExit(f"{len(errors)} missing indexes. See errors.json and rerun to resume.")
    reports = summarize(counts, entries, read(BASE.parent / "tags_parody_ko.json"))
    for name, data in reports.items():
        (DEST / f"{name}.json").write_text(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    (DEST / "index.html").write_text(review_html(reports["by_character"]), encoding="utf-8")
    print(json.dumps(reports["summary"], indent=2))


if __name__ == "__main__":
    main()
