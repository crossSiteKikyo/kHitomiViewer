"""Python 3.10+. Run python tools/collect_tags.py. Use --refresh for a new snapshot."""

import argparse
import json
import re
import string
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import unquote
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "app/src/main/assets/tag_names.txt"
OUT = ROOT / "tools/output"
FIELDS = {"tags": "tag", "series": "parody", "characters": "character",
          "artists": "artist", "groups": "group"}
PAGES = [(kind, letter) for letter in ("123", *string.ascii_lowercase) for kind in FIELDS]


def collect(refresh):
    cache = OUT / "pages"
    cache.mkdir(parents=True, exist_ok=True)
    pending = PAGES.copy()
    last = 0
    for attempt in range(4):
        failed = []
        for kind, letter in pending:
            page = f"all{kind}-{letter}.html"
            path = cache / (page + ".txt")
            if path.exists() and not refresh and not attempt:
                continue
            time.sleep(max(0, 3.2 - (time.monotonic() - last)))
            last = time.monotonic()
            try:
                request = Request("https://r.jina.ai/https://hitomi.la/" + page,
                                  headers={"X-Return-Format": "html"})
                with urlopen(request, timeout=60) as response:
                    body = response.read().decode("utf-8")
                parse_page(kind, letter, body)
                temp = path.with_suffix(".tmp")
                temp.write_text(body, encoding="utf-8", newline="\n")
                temp.replace(path)
                print(page, len(body), flush=True)
            except (OSError, ValueError) as exc:
                print(page, ascii(exc), flush=True)
                failed.append((kind, letter))
                if getattr(exc, "code", None) == 429:
                    time.sleep(65)
        if not failed:
            return
        pending = failed
    raise SystemExit(f"Failed pages: {pending}")


def parse_page(kind, letter, body):
    field = FIELDS[kind]
    folder = "series" if field == "parody" else field
    title = f"All {kind} - {letter}"
    if "<h3>" in body:
        matches = re.findall(r'href="/' + folder + r'/([^"]+)-all\.html">.*?</a>\s+\(([\d,]+)\)', body)
        expected = body.count(f'href="/{folder}/')
        heading = f"<h3>{title}</h3>"
    else:
        # Reader's default Markdown can also be used for cached pages.
        matches = re.findall(r"\]\(https://hitomi\.la/" + folder + r"/(\S+)-all\.html\)\s+\(([\d,]+)\)", body)
        expected = body.count(f"](https://hitomi.la/{folder}/")
        heading = title + "\n"
    if not matches or len(matches) != expected or heading not in body or "Donate BTC" not in body:
        raise ValueError(f"{kind}-{letter}: incomplete index")
    rows = []
    for slug, count in matches:
        name = unquote(slug, errors="strict")
        if not name.strip() or len(name.splitlines()) != 1 or "\n" in name or "\r" in name:
            raise ValueError(f"{kind}-{letter}: invalid name {ascii(name)}")
        key = name if field == "tag" else f"{field}:{name}"
        rows.append((key, int(count.replace(",", ""))))
    return rows


def category(key):
    prefix, sep, _ = key.partition(":")
    if sep and prefix in ("artist", "group", "character", "parody", "male", "female"):
        return prefix
    return "tag"


def compare(old, live):
    def counts(a, b):
        return dict(existing=len(a), online=len(b), common=len(a & b),
                    online_only=len(b - a), existing_only=len(a - b), delta=len(b) - len(a))

    result = {"total": counts(old, live)}
    for field in (*FIELDS.values(), "male", "female"):
        result[field] = counts({x for x in old if category(x) == field},
                               {x for x in live if category(x) == field})
    return result


def report():
    old = set(BASE.read_text(encoding="utf-8-sig").splitlines()) - {""}
    counts = {}
    pages = {}
    for kind, letter in PAGES:
        name = f"all{kind}-{letter}.html"
        path = OUT / "pages" / (name + ".txt")
        rows = parse_page(kind, letter, path.read_text(encoding="utf-8"))
        pages[name] = dict(rows=len(rows), fetched=datetime.fromtimestamp(
            path.stat().st_mtime, timezone.utc).isoformat())
        for key, count in rows:
            counts[key] = max(count, counts.get(key, 0))
    live = set(counts)
    stats = compare(old, live)
    print(json.dumps(stats, indent=2))
    for filename, keys in (("all_tags", live), ("online_only", live - old),
                           ("existing_only", old - live)):
        (OUT / f"{filename}.txt").write_text(
            "".join(key + "\n" for key in sorted(keys)), encoding="utf-8", newline="\n")
    for filename, data in (("statistics", stats), ("gallery_counts", counts), ("sources", pages)):
        (OUT / f"{filename}.json").write_text(
            json.dumps(data, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
            encoding="utf-8", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--refresh", action="store_true", help="Download all index pages again")
    collect(parser.parse_args().refresh)
    report()
