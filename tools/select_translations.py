"""Select translation candidates from a local Hitomi index without changing app assets."""

import json
from pathlib import Path

if __package__:
    from .collect_tags import BASE, OUT, category
else:
    from collect_tags import BASE, OUT, category


MIN_GALLERIES = {"parody": 20, "character": 10}
REVIEW_FIRST = 10
DECISIONS = Path(__file__).with_name("general_tag_decisions.json")


def select(counts, translations, decisions):
    for key, choice in decisions.items():
        if category(key) != "tag" or choice not in ("translate", "exclude", "hold"):
            raise ValueError(f"Invalid general tag decision: {key!r} = {choice!r}")
    if not counts or any(type(n) is not int or n < 1 for n in counts.values()):
        raise ValueError("Expected positive gallery counts")

    groups = {name: [] for name in (
        "male", "female", "parody", "character", "general",
        "review_first", "review_later", "hold", "excluded_existing", "internal"
    )}
    for key in sorted(counts.keys() | translations.keys(), key=lambda k: (-counts.get(k, 0), k)):
        field = category(key)
        count = counts.get(key)
        row = dict(tag=key, galleries=count, current=translations.get(key))
        reason = None
        if key in ("artist:null", "group:null", "parody:null") and key in translations:
            bucket = "internal"
        elif field in ("artist", "group"):
            reason = "creator"
        elif count is None:
            reason = "missing_from_index"
        elif field in MIN_GALLERIES and count < MIN_GALLERIES[field]:
            reason = "below_threshold"
        elif field == "tag":
            choice = decisions.get(key)
            if choice == "exclude":
                reason = "general_excluded"
            elif choice == "translate":
                bucket = "general"
            elif choice == "hold":
                bucket = "hold"
            else:
                bucket = "review_first" if count >= REVIEW_FIRST else "review_later"
        else:
            bucket = field
        if reason:
            if key not in translations:
                continue
            bucket = "excluded_existing"
            row["reason"] = reason
        groups[bucket].append(row)
    return groups


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def main():
    counts = read(OUT / "gallery_counts.json")
    translations = {}
    for path in sorted(BASE.parent.glob("tags*ko.json")):
        entries = read(path)
        if entries.keys() & translations.keys():
            raise ValueError(f"Duplicate translation keys in {path}")
        translations.update(entries)
    if not translations:
        raise ValueError("No translation dictionaries found")
    groups = select(counts, translations, read(DECISIONS))
    summary = {name: dict(total=len(rows), existing=sum(r["current"] is not None for r in rows))
               for name, rows in groups.items()}
    dest = OUT / "translations"
    dest.mkdir(exist_ok=True)
    for name, data in {**groups, "summary": summary}.items():
        (dest / f"{name}.json").write_text(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
