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
    # S3, Pipework (the Blind Main).
    "relicforge.delivery.plumb": "Pipework",
    "relicforge.delivery.pneumatic": "Pneumatic",
    "relicforge.delivery.laid_line": "Laid Line",
    "relicforge.payload.live_steam": "Live Steam",
    "relicforge.payload.backflow": "Backflow",
    "relicforge.payload.pressure_drop": "Pressure Drop",
    "relicforge.payload.lockout_tagout": "Lockout-Tagout",
    "relicforge.motif.water_hammer": "Water Hammer",
    "relicforge.motif.bleed_valve": "Bleed Valve",
    "explain.relicforge.delivery.plumb": "Casting performs its signature's rite: it lays pipe where you aim, or feeds the run you laid (see the signature below).",
    "tooltip.relicforge.delivery_hint.plumb": "Cast at blocks to lay a run of pipe joint by joint, cast into its first joint to feed it, sneak-cast to open the valve",
    "explain.relicforge.delivery.laid_line": "The shot lays a pipe behind it for 10s; while it stands, your next shot of it also sprays out of that pipe's far end.",
    "explain.relicforge.effect.backflow": "For %ss, the next blow it lands is turned back on itself.",
    "explain.relicforge.effect.pressure_drop": "Everything within %s blocks of it is sucked in; half a second later it pops for about %s.",
    "explain.relicforge.effect.lockout": "Tags it out for %ss: a player can't use doors or blocks, a creature stands rooted.",
    "explain.relicforge.effect.water_hammer": "A second hit of this relic just after the first slams: a moment's stun and about %s more.",
    "rite.relicforge.pipework.lay": "Rite: cast at blocks to lay a run of pipe, joint by joint (up to %s joints, each within 16 blocks of the last). The first joint is the inlet, the last the outlet.",
    "rite.relicforge.pipework.feed": "Cast into the inlet to feed the run: this relic's payloads spray out of every outlet, for about %s at their least.",
    "rite.relicforge.pipework.pressure": "A run left capped builds pressure: fed after ten seconds it vents twice as hard. A run nobody touches for five minutes comes down.",
    "rite.relicforge.pipework.valve": "Sneak-cast to open the valve: steam scalds along the whole run for about %s, and spends its pressure.",
    "rite.relicforge.pipework.tees": "Tees: every fourth joint is an outlet too. Feed it standing at the inlet to ride the run out of the last outlet.",
    "rite.relicforge.pipework.tap": "Tap: an inlet laid within 4 blocks of a Plenum Main taps it: pressure builds four times as fast, to three times.",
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
