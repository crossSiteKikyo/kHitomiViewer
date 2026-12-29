import json
import struct
import unittest

from tools.character_links import character_row, ids, index_path, review_html, summarize, targets


def index(*values):
    return (1, b"".join(struct.pack(">I", value) for value in values))


class CharacterLinksTest(unittest.TestCase):
    def test_all_series_including_rare_ones(self):
        counts = {"character:a": 9, "character:b": 10, "character:c": 20,
                  "parody:rare": 1, "artist:a": 200}
        self.assertEqual(targets(counts), ["character:c", "character:b", "parody:rare"])
        self.assertEqual(index_path("parody:a b"), "/n/series/a%20b-all.nozomi")
        self.assertEqual(index_path("character:a+b"), "/n/character/a%2Bb-all.nozomi")

    def test_pair_counts_and_reverse_lookup(self):
        counts = {"character:a": 10, "parody:x": 8, "parody:y": 2}
        entries = {"character:a": index(*range(1, 11), 10),
                   "parody:x": index(*range(1, 9)), "parody:y": index(8, 9)}
        result = summarize(counts, entries, {"parody:x": "패러디:엑스"})
        row = result["by_character"]["character:a"]
        self.assertEqual((row["galleries"], row["multi"], row["unmatched"]), (10, 1, 1))
        self.assertEqual(row["primary"], "parody:x")
        self.assertEqual(row["candidates"][0], dict(
            parody="parody:x", shared=8, single=7, korean="패러디:엑스"))
        self.assertEqual(result["by_parody"]["parody:y"]["characters"], [
            dict(character="character:a", shared=2, single=1, primary=False)])
        self.assertEqual(result["summary"]["pairs"], 2)

    def test_no_guess_from_ties_crossovers_or_original(self):
        a, b = "parody:a", "parody:b"
        cases = [
            ([(a,)] * 5 + [(b,)] * 5, "mixed"),
            ([(a, b)] * 10, "multi_only"),
            ([("parody:original",)] * 10, "original_only"),
            ([()] * 10, "unmatched"),
        ]
        for values, expected in cases:
            row = character_row(range(10), dict(enumerate(values)))
            self.assertEqual(row["status"], expected)
            self.assertIsNone(row["primary"])

    def test_missing_indexes_and_malformed_data(self):
        with self.assertRaises(ValueError):
            summarize({"parody:a": 1, "character:b": 10}, {"parody:a": index(1)}, {})
        for raw in (b"", b"bad", b"<html>!!", bytes(4)):
            with self.assertRaises(ValueError):
                ids(raw)

    def test_raw_tag_text_does_not_end_the_html_data_block(self):
        data = {"character:</script>": {"name": "<가>"}}
        html = review_html(data)
        payload = html.split('type="application/json">', 1)[1].split("</script>", 1)[0]
        self.assertEqual(json.loads(payload), data)
