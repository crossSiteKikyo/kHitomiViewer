import unittest

from tools.select_translations import select


class TranslationSelectionTest(unittest.TestCase):
    def test_threshold_applies_to_existing_and_new(self):
        counts = {"parody:a": 19, "parody:b": 20, "character:a": 20, "character:b": 19,
                  "male:a": 1, "female:a": 1, "artist:a": 999, "group:a": 999}
        groups = select(counts, {"parody:a": "가", "character:b": "나"}, {})
        for field, key in (("parody", "b"), ("character", "a"), ("male", "a"), ("female", "a")):
            self.assertEqual([r["tag"] for r in groups[field]], [f"{field}:{key}"])
        self.assertEqual(len(groups["excluded_existing"]), 2)
        self.assertEqual(sum(map(len, groups.values())), 6)

    def test_general_frequency_only_orders_review(self):
        counts = {"a": 9, "b": 10, "c": 1, "d": 999, "e": 11}
        groups = select(counts, {"a": "가", "d": "라"},
                        {"c": "translate", "d": "exclude", "e": "hold"})
        for name, key in (("review_later", "a"), ("review_first", "b"), ("general", "c"),
                          ("excluded_existing", "d"), ("hold", "e")):
            self.assertEqual([r["tag"] for r in groups[name]], [key])

    def test_missing_and_internal_are_separate(self):
        groups = select({"male:a": 1}, {"parody:null": "없음", "parody:x": "엑스"}, {})
        self.assertEqual(groups["internal"][0]["tag"], "parody:null")
        self.assertEqual(groups["excluded_existing"][0]["reason"], "missing_from_index")

    def test_invalid_input(self):
        for decisions in ({"artist:a": "translate"}, {"a": "typo"}):
            with self.assertRaises(ValueError):
                select({"a": 1}, {}, decisions)
        with self.assertRaises(ValueError):
            select({"a": 0}, {}, {})
