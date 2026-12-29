import unittest

from tools.collect_tags import PAGES, compare, parse_page


class TagIndexTest(unittest.TestCase):
    def test_pages(self):
        self.assertEqual(len(set(PAGES)), 135)
        self.assertIn(("series", "123"), PAGES)

    def test_link_instead_of_label(self):
        page = """### All tags - a
*   [a ♀](https://hitomi.la/tag/female%3Aa-all.html) (12)
*   [a ♂](https://hitomi.la/tag/male%3Aa-all.html) (4)
*   [a](https://hitomi.la/tag/a%20b%2Bc-all.html) (1,234)
Donate BTC"""
        self.assertEqual(parse_page("tags", "a", page),
                         [("female:a", 12), ("male:a", 4), ("a b+c", 1234)])

    def test_series(self):
        page = "### All series - a\n* [a](https://hitomi.la/series/a-all.html) (1)\nDonate BTC"
        self.assertEqual(parse_page("series", "a", page), [("parody:a", 1)])
        for invalid in (page[:-10], page.replace("-all", "-other"), page.replace(" - a", " - b")):
            with self.assertRaises(ValueError):
                parse_page("series", "a", invalid)

    def test_html(self):
        page = ('<h3>All artists - k</h3><li><a href="/artist/k%2D1-all.html">'
                'k-1</a> (11)</li><div>Donate BTC</div>')
        self.assertEqual(parse_page("artists", "k", page), [("artist:k-1", 11)])
        with self.assertRaises(ValueError):
            parse_page("artists", "k", page + '<a href="/artist/k2-all.html">k2</a>')

    def test_delta_is_not_online_only(self):
        result = compare({"artist:null", "female:a"}, {"female:a", "male:a", "abc"})
        self.assertEqual(result["total"], dict(existing=2, online=3, common=1,
                                               online_only=2, existing_only=1, delta=1))
        self.assertEqual(result["tag"]["online"], 1)


if __name__ == "__main__":
    unittest.main()
