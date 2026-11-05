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
    # S4, Cat's Cradle (the Unwoven Knot).
    "relicforge.delivery.cradle": "Cat's Cradle",
    "relicforge.delivery.guy_line": "Guy Line",
    "relicforge.delivery.strand_shot": "Strand Shot",
    "relicforge.payload.thrum": "Thrum",
    "relicforge.payload.tension": "Tension",
    "relicforge.payload.unravel": "Unravel",
    "relicforge.payload.tied_off": "Tied Off",
    "relicforge.motif.drawn_string": "Drawn String",
    "relicforge.motif.resonant_span": "Resonant Span",
    "explain.relicforge.delivery.cradle": "Casting performs its signature's rite: it ties a strand's end to what you aim at (see the signature below).",
    "tooltip.relicforge.delivery_hint.cradle": "Cast at two things to string a strand between them, cast at a strand to pluck it, sneak-cast at one to cut it",
    "explain.relicforge.delivery.guy_line": "One cast plants a post, the next another; for 10s the line between them lands this relic on whatever crosses it.",
    "explain.relicforge.delivery.look.guy_post": "A post is planted where you aim; with the next, a line strung between them catches what crosses.",
    "explain.relicforge.delivery.strand_shot": "The bolt trails a strand: what it hits is tied to the nearest block for 5s.",
    "explain.relicforge.effect.thrum": "Stuns it for %ss, and everything within %s blocks of it too.",
    "explain.relicforge.effect.tension": "It and the nearest other foe within %s blocks are hauled together and slammed, each for about %s.",
    "explain.relicforge.effect.unravel": "Its boons come off one a second for %ss.",
    "explain.relicforge.effect.tied_off": "It can't get more than %s blocks from where it was hit for %ss.",
    "explain.relicforge.effect.drawn_string": "Up to about %s more, the farther it is from you (full at 24 blocks).",
    "explain.relicforge.effect.resonant_span": "The hit echoes for about %s on every other foe this relic hit in the last 3s.",
    "rite.relicforge.cradle.tie": "Rite: cast at a creature or a block to tie a strand's end there; cast at another to tie the other. Strands up at once: %s. You and your side walk on them (sneak to drop through).",
    "rite.relicforge.cradle.share": "What's strung can't get farther than the strand's length from its other end, and half of every hit it takes carries to a foe at the other end.",
    "rite.relicforge.cradle.pluck": "Cast at a strand to pluck it: everything on it is stunned and this relic lands on it.",
    "rite.relicforge.cradle.cut": "Sneak-cast at a strand to cut it: both ends take a whiplash of about %s and are yanked together.",
    "rite.relicforge.cradle.figures": "Figures: three strands or more closing a loop make a net. A foe inside can't step out.",
    "rite.relicforge.cradle.bridges": "Your strands stay up as bridges until you go 64 blocks from them.",
    # S5, Ballast (the Bathysphere).
    "relicforge.delivery.ballast": "Ballast",
    "relicforge.delivery.air_bubble": "Air Bubble",
    "relicforge.delivery.depth_charge": "Depth Charge",
    "relicforge.payload.sink": "Sink",
    "relicforge.payload.buoy": "Buoy",
    "relicforge.payload.the_bends": "The Bends",
    "relicforge.payload.overburden": "Overburden",
    "relicforge.motif.sea_legs": "Sea Legs",
    "relicforge.motif.fathoms": "Fathoms",
    "explain.relicforge.delivery.ballast": "Casting performs its signature's rite: it trims your ballast toward Heavy or Light (see the signature below).",
    "tooltip.relicforge.delivery_hint.ballast": "Cast to flood your tanks a step toward Heavy, sneak-cast to blow them a step toward Light",
    "explain.relicforge.delivery.air_bubble": "What it hits is carried up in a slow bubble for 2s, which pops at height.",
    "explain.relicforge.delivery.depth_charge": "The canister sinks in where you aim and bursts up a moment later, throwing what stands over it.",
    "explain.relicforge.effect.heavy": "Heavy for %ss: it drops like a stone, can't jump, and a flier comes down.",
    "explain.relicforge.effect.buoy": "Light: it floats up about %s blocks and drifts down slowly.",
    "explain.relicforge.effect.the_bends": "For %ss every block it moves hurts it, up to about %s a second.",
    "explain.relicforge.effect.overburden": "Up to about %s more, a tenth for every solid block over it.",
    "rite.relicforge.ballast.trim": "Rite: cast to flood your tanks a step toward Heavy, sneak-cast to blow them a step toward Light (up to %s steps either way).",
    "rite.relicforge.ballast.heavy": "Heavy: you sink in water and walk the bottom, keep your footing, move slower on land, and land in a stomp that hurts what's round you.",
    "rite.relicforge.ballast.light": "Light: you fall gently, run and jump farther, and are thrown a long way.",
    "rite.relicforge.ballast.foes": "Aim at a foe to trim it instead: a cast makes it Heavy for %ss, a sneak-cast floats it up Light, and this relic lands on it.",
    "rite.relicforge.ballast.crush": "Crush Depth: at full Heavy, a cast makes everything near you Heavy for 8s, and fliers in it are crushed for about %s a second.",
    # S6, Ablative (the Decommissioned Line).
    "relicforge.delivery.ablative": "Ablative",
    "relicforge.delivery.spall": "Spall",
    "relicforge.delivery.rivet_gun": "Rivet Gun",
    "relicforge.payload.riveted": "Riveted",
    "relicforge.payload.stripped": "Stripped",
    "relicforge.payload.scrap": "Scrap",
    "relicforge.motif.strip_for_parts": "Stripped for Parts",
    "relicforge.motif.last_plate": "Last Plate",
    "explain.relicforge.delivery.ablative": "Casting performs its signature's rite: it bolts a plate of armour on you (see the signature below).",
    "tooltip.relicforge.delivery_hint.ablative": "Cast to bolt a plate on, sneak-cast to shed every plate at the foes in front",
    "explain.relicforge.delivery.spall": "A short cone of shrapnel.",
    "explain.relicforge.delivery.rivet_gun": "A fast rivet; what it hits is pinned to a wall behind it, if one's near.",
    "explain.relicforge.effect.rivet": "Pinned to the block behind it for %ss, if one's within 2 blocks.",
    "explain.relicforge.effect.strip": "Two armour off for %ss, stacking five times.",
    "explain.relicforge.effect.scrap_plate": "A plate comes off it: plating stock for an Ablative bearer.",
    "explain.relicforge.effect.last_plate": "While you have one plate left, it lands again for about %s.",
    "rite.relicforge.ablative.bolt": "Rite: cast to bolt a plate of armour on (up to %s at once), from your plating stock.",
    "rite.relicforge.ablative.break": "A hit from a creature breaks a plate instead: it takes most of the hit and flies back at the striker, landing this relic for about %s.",
    "rite.relicforge.ablative.shed": "Sneak-cast to shed every plate at once at the foes in front.",
    "rite.relicforge.ablative.stock": "Stock comes back slowly, and from kills that wore armour (more from Constructs).",
    "rite.relicforge.ablative.full": "Full Plating: with every plate on, a cast holds them for 10s (hits break none, you stand firm), then all of them go at once.",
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
