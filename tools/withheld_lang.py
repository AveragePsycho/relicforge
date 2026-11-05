"""The Withheld Index: the English for its blocks, items and suites (and, as they are built, each suite's entries and
rite lines). Run after editing; rewrites assets/relicforge/lang/en_us.json with these keys."""
import json
import os

LANG = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "relicforge", "lang", "en_us.json")

L = {
    "block.relicforge.vault_door": "Riveted Door",
    "block.relicforge.index_cabinet": "Index Cabinet",
    "item.relicforge.index_card": "Index Card",
    "item.relicforge.index_card.named": "Index Card (%s)",
    "item.relicforge.index_card.suite": "Filed under %s. Punched for a Forge Anvil.",
    "withheld.relicforge.rigging": "Rigging",
    "withheld.relicforge.confiscation": "Confiscation",
    "withheld.relicforge.pipework": "Pipework",
    "withheld.relicforge.cradle": "Cat's Cradle",
    "withheld.relicforge.ballast": "Ballast",
    "withheld.relicforge.ablative": "Ablative",
    "withheld.relicforge.refiling": "Re-filing",
    "withheld.relicforge.extrude": "Extrude",
}


def main():
    with open(LANG) as fh:
        en = json.load(fh)
    en.update(L)
    with open(LANG, "w") as fh:
        json.dump(en, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    print(f"wrote {len(L)} withheld lines")


if __name__ == "__main__":
    main()
