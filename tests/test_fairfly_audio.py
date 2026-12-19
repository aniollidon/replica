import json
import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app" / "src" / "main" / "assets"
FAIRFLY = ASSETS / "works" / "fairfly"


class FairflyAudioTest(unittest.TestCase):
    def test_all_dialogues_have_the_matching_audio(self):
        fragments = json.loads((FAIRFLY / "audio" / "index.json").read_text(
            encoding="utf-8"))["fragments"]
        dialogues = []
        for line_number, raw in enumerate(
                (FAIRFLY / "guio.txt").read_text(encoding="utf-8").splitlines(), 1):
            match = re.fullmatch(r"([A-Z]+)\s*(\([^)]*\))?:\s*(.+)", raw.strip())
            if match:
                speaker, direction, text = match.groups()
                dialogues.append((line_number, speaker, (direction + " " if direction else "") + text))

        self.assertEqual(len(fragments), len(dialogues))
        for number, (line, speaker, text) in enumerate(dialogues, 1):
            with self.subTest(line=line):
                cue = fragments[str(number)]
                self.assertEqual((cue["line"], cue["speaker"], cue["text"], cue["kind"]),
                                 (line, speaker, text, "dialogue"))
                self.assertEqual(cue["file"], f"{number}_Chapter_1.mp3")
                self.assertGreater(cue["end"], cue["start"])
                self.assertGreater((FAIRFLY / "audio" / cue["file"]).stat().st_size, 0)

    def test_music_is_only_enabled_for_cecs(self):
        works = {work["id"]: work for work in json.loads(
            (ASSETS / "works.json").read_text(encoding="utf-8"))["works"]}
        self.assertTrue(works["cecs"]["backgroundMusic"])
        self.assertFalse(works["fairfly"].get("backgroundMusic", False))


if __name__ == "__main__":
    unittest.main()
