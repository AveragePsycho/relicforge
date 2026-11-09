#!/usr/bin/env python3
"""English for the Conservator (Vault dungeons step 2): its rune, Works page, guide pages and the House blocks.
Adds or replaces these keys in en_us.json. Run from the repo root:  python3 tools/conservator_lang.py"""
import json

LANG = "src/main/resources/assets/relicforge/lang/en_us.json"

KEYS = {
    "rune.relicforge.name.conservator": "Conservator",
    "rune.relicforge.what.conservator": "The keystone of a Conservator: keeps a Preservation Order over the ground around it",
    "works.relicforge.module.conservator": "Conservator",
    "works.relicforge.how.conservator": "A square plinth of frame 3 or 5 across with an upright on each corner. Switch on its orders below; each costs Mana a second, more for a bigger box, and every thing it turns aside costs more. You and your Crew are never bound.",
    "guide.relicforge.ui.works.size.conservator": "3 or 5 across",
    "guide.relicforge.ui.works.shape.conservator": "Conservator: a square plinth of frame blocks 3 or 5 across, standing alone, an upright on each corner, carved on the plinth. Its box reaches 2, 4 or 8 blocks out (Crude, Tempered, Resonant), 2 more from a wide plinth.",
    "guide.relicforge.page.runes.conservator_rune": "A Conservator keeps ground. Its page switches its orders on: Hold, Bar, Dam, Fix, Bolt, Plumb and Unsnared. Nothing guards the Conservator itself.",
    "guide.relicforge.page.runes.conservator": "A Conservator is carved on a plinth with four uprights. The better the frame, the bigger its box. A lever under Powered switches it like any machine.",
    "works.relicforge.problem.conservator_face": "Carve it on the plinth's top or a side, not underneath",
    "works.relicforge.problem.conservator_plinth": "Its plinth must be a square of frame 3 or 5 across, standing alone",
    "works.relicforge.problem.conservator_uprights": "It needs an upright of frame on each corner of its plinth",
    "works.relicforge.status.conserving": "Its order holds",
    "works.relicforge.status.conserve_fallen": "Its order has fallen: it rises again in a minute if it can pay",
    "works.relicforge.status.conserve_none": "No orders switched on",
    "works.relicforge.status.conserve_ground": "Idle: its box reaches ground its carver may not build on",
    "works.relicforge.status.conserve_overlap": "Idle: its box meets another's order",
    "works.relicforge.conserve.hold": "Hold: broken blocks drop nothing and grow back",
    "works.relicforge.conserve.bar": "Bar: no blocks placed",
    "works.relicforge.conserve.dam": "Dam: no fluids poured or flowing in",
    "works.relicforge.conserve.fix": "Fix: no pistons, no creatures taking blocks",
    "works.relicforge.conserve.bolt": "Bolt: no pearls, chorus fruit or Enderman steps in",
    "works.relicforge.conserve.plumb": "Plumb: what's placed crumbles after 5 seconds",
    "works.relicforge.conserve.unsnared": "Unsnared: no boats, carts, leads or cobwebs on creatures",
    "works.relicforge.note.conserve_box": "Keeps a box %s by %s by %s around its plinth",
    "works.relicforge.note.conserve_upkeep": "Upkeep %s Mana a second",
    "works.relicforge.note.conserve_fallen": "Rises again in %s s",
    "block.relicforge.preserved_ghost": "Regrowing Block",
    "block.relicforge.house_conservator": "House Conservator",
    "block.relicforge.house_font": "House Font",
    "block.relicforge.house_conduit": "House Conduit",
}

with open(LANG) as fh:
    en = json.load(fh)
en.update(KEYS)
with open(LANG, "w") as fh:
    json.dump(en, fh, indent=2, ensure_ascii=False)
    fh.write("\n")
