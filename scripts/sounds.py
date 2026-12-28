"""Packs how the narrator pronounces English words: src/main/resources/data/sounds.txt.gz.

The British dictionary of Misaki (Apache 2.0, https://github.com/hexgrad/misaki, misaki/data), changed to vowels of the north of England:
"up" has the vowel of "put", "last" has the vowel of "cat", "one" rhymes with "gone", and "baby" ends with a short i.

  python3 scripts/sounds.py folder-with-the-four-json-files
"""
import gzip, json, sys
from pathlib import Path

DATA = Path(__file__).parent.parent / "src/main/resources/data"
LONG = {"half", "halves", "calf", "calves", "can't", "shan't", "aunt", "aunts", "rather", "father", "banana", "bananas", "tomato", "drama"}  # these stay long in the north too


def read(country):
    words = {}
    for name in ("silver", "gold"):  # the second one was checked by people
        for word, sound in json.loads(Path(sys.argv[1], f"{country}_{name}.json").read_text()).items():
            end = None
            if isinstance(sound, dict):  # another one before a pause
                end, sound = sound.get("None"), sound["DEFAULT"]
            if sound and "\t" not in word:
                words[word] = (sound, end or "")
    return words


def north(word, sound, american):
    if not sound:
        return sound
    if "æ" in american and "ɑː" in sound and word.lower() not in LONG:
        sound = sound.replace("ɑː", "a", 1)
    sound = sound.replace("ʌ", "ʊ")
    return sound[:-1] + "ɪ" if sound.endswith("i") and not sound.endswith(("ˈi", "ˌi")) and len(sound) > 3 else sound


british, american = read("gb"), read("us")
words = {w: tuple(north(w, x, american.get(w, ("", ""))[0]) for x in s) for w, s in british.items()}
words["one"] = words["One"] = ("wˈɒn", "")
words["once"] = ("wˈɒns", "")
lines = [f"{w}\t{s}\t{e}".rstrip("\t") for w, (s, e) in sorted(words.items())]
(DATA / "sounds.txt.gz").write_bytes(gzip.compress("\n".join(lines).encode(), 9, mtime=0))
print(len(lines), "words")
