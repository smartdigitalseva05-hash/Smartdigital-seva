"""Regression tests for conservative AI lyric timing interpolation."""
import sys
import unittest
from pathlib import Path

# unittest discovery adds tests/, not the lyrics-sync package directory.
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from lyrics_core import interpolate_unmatched_lines


class InterpolationSafetyTests(unittest.TestCase):
    def test_no_confirmed_match_never_fabricates_timestamps(self):
        lines = [
            {"text": "ପ୍ରଥମ ଧାଡ଼ି", "start": None, "end": None, "confidence": 0},
            {"text": "ଦ୍ୱିତୀୟ ଧାଡ଼ି", "start": None, "end": None, "confidence": 0},
        ]
        original = [dict(line) for line in lines]
        self.assertEqual(interpolate_unmatched_lines(lines, 120), original)

    def test_confirmed_anchor_is_never_overwritten(self):
        anchor = {"text": "matched line", "start": 12.25, "end": 14.5, "confidence": 0.94}
        lines = [
            {"text": "before", "start": None, "end": None},
            anchor.copy(),
            {"text": "after", "start": None, "end": None},
        ]
        interpolate_unmatched_lines(lines, 30)
        self.assertEqual(lines[1], anchor)

    def test_gaps_are_interpolated_only_between_confirmed_anchors(self):
        lines = [
            {"text": "opening words", "start": None, "end": None},
            {"text": "confirmed", "start": 5.0, "end": 7.0, "confidence": 0.9},
            {"text": "middle words here", "start": None, "end": None},
            {"text": "last confirmed", "start": 12.0, "end": 14.0, "confidence": 0.9},
            {"text": "ending", "start": None, "end": None},
        ]
        interpolate_unmatched_lines(lines, 20)
        for item in (lines[0], lines[2], lines[4]):
            self.assertIsNotNone(item.get("start"))
            self.assertIsNotNone(item.get("end"))
            self.assertEqual(item.get("confidence"), "estimated")
        self.assertEqual((lines[1]["start"], lines[1]["end"]), (5.0, 7.0))
        self.assertEqual((lines[3]["start"], lines[3]["end"]), (12.0, 14.0))
        self.assertLessEqual(lines[0]["end"], 5.0)
        self.assertGreaterEqual(lines[2]["start"], 7.0)
        self.assertLessEqual(lines[2]["end"], 12.0)
        self.assertGreaterEqual(lines[4]["start"], 14.0)
        self.assertLessEqual(lines[4]["end"], 20.0)

    def test_zero_or_invalid_duration_does_not_create_trailing_gap(self):
        lines = [
            {"text": "matched", "start": 4.0, "end": 5.0, "confidence": 0.9},
            {"text": "untimed", "start": None, "end": None},
        ]
        interpolate_unmatched_lines(lines, float("nan"))
        self.assertIsNone(lines[1]["start"])
        self.assertIsNone(lines[1]["end"])

    def test_malformed_entries_do_not_crash_interpolation(self):
        malformed = ["unexpected", None]
        lines = [
            {"text": "confirmed one", "start": 2.0, "end": 4.0, "confidence": 0.9},
            *malformed,
            {"text": "confirmed two", "start": 8.0, "end": 10.0, "confidence": 0.9},
        ]
        result = interpolate_unmatched_lines(lines, 12)
        self.assertIs(result, lines)
        self.assertEqual(lines[1:3], malformed)

    def test_empty_and_non_list_inputs_are_safe(self):
        self.assertEqual(interpolate_unmatched_lines([], 10), [])
        self.assertIsNone(interpolate_unmatched_lines(None, 10))


if __name__ == "__main__":
    unittest.main()
