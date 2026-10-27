# Sundries: limited-use artifacts (design, waiting on Jams)

Jams, 2026-10-27: "a depth pass of our utility artifacts, really more of an expansion into a limited use artifact
system. Players find or craft a variety of trinket style artifacts that do a specific thing like a relic might but with
a restricted number of uses: summoning an iron golem to fight for the player for a duration, a stone that cleanses the
player of all negative effects, a consumable food that stops fall damage, a bridge/dome/wall in their pocket, etc."

Design only, no code yet. Questions **S1 to S14** are at the end; answer with number and letter ("S1 A, S2 B ...").
Recommendations are marked **(rec)**. Working name in this doc: **sundries** (S1 picks the real one).

---

## What already exists, and what this builds on

- **Utility artifacts (rf322, U1-U6 all A).** A fifth artifact category: Staff Key, Sodium Lantern, Dowsing Compass,
  Rebreather. Held, right-click, charges as the durability bar, charges come back over time, the anvil restores them.
  One item class (`ArtifactUtilityItem`) with a `switch` per kind, utility affixes (Plentiful, Ready, Far-seeing,
  Long-burning, Deep Lungs). These are **tools**: you keep them forever.
- **The effect language already says almost everything Jams named.** Payload files exist for `iron_sentinel`
  (summons an iron golem for 25 s, taunting), `cleanse`, `featherfall` (no fall damage 20 s + 5 s a tier),
  `bulwark_wall`, `dome_of_stone`, `earthen_pillar`, `stone_cage`, `homeward`/`waystone` (recall), `call_the_pack`,
  `mirror_image`, `flare`, `soul_sight`, and forms for `bridge`, `dome`, `barricade`, `pillar`. Sigil stones (rf270)
  already prove an artifact can fire effect-language powers "as a relic of its rank" (`"when": "invoke"`).
- **Sigil stones** are single-use too, but they are *spent into* an artifact. Sundries are spent *on the world*.
- **Alchemy** already owns drinkable/throwable potions with a toxicity meter, splash flasks and weapon oils.
- **The Sub-space Pocket** (key I) holds piles of exact items; **Emblems** have a radial fan UI we can reuse.
- The word **trinket** is taken: it is the worn Spatial Core category (ring, amulet, charm). Hence S1.

## The proposal in one paragraph

A sixth artifact category, **sundries**: rolled like any artifact (rank, material, quality, affixes) but each one
carries a **fixed power** written in the effect language, fired as a relic of the sundry's rank, and a **number of
uses that never comes back**. When the last use is gone it crumbles (each shape has its own break: the figurine
cracks, the stone powders, the food is eaten). Common and Uncommon ones are cheap to make, so a player who joined
yesterday can carry a golem and a pocket bridge on day one; Rare and up come from loot and are worth trading.
Utility artifacts stay as they are: tools that recharge. Sundries are supplies that run out.

## How one works

- **A sundry is data.** `data/<pack>/relicforge/artifact/sundry/<id>.json`: its shape (see below), its power (a list of
  effect-language effects, or a payload id), base uses, a per-kind cooldown, where it can come from, and its words.
  A datapack can add one without Java, like sigils. A few powers need a Java runtime (the bridge unrolling, S9).
- **Rank** scales the power exactly as it scales a relic (seconds `per_tier`, widths, counts), and adds uses:
  Common 2, Uncommon 3, Rare 3, Fabled 4, Mythic 5 (before quality and affixes). A Common golem figurine calls one
  golem for 25 s; a Mythic one calls two for 60 s that wear the material's colour.
- **Material** gives leanings as for any artifact, and the element where the power names one (`"block": "element"`):
  a basalt pocket wall is basalt, an ice one is packed ice that melts loud and slow. A pure material's property
  (rf490) applies where it makes sense (a Fixtures dome hums like the Lobby).
- **Quality** (from the forging score, or the loot roll) gives +0 to +2 uses.
- **Sundry affixes**, a new small family: *Bountiful* (+1 use), *Lingering* (+30% duration), *Shared* (the power
  also covers allies within 6 blocks), *Quick* (shorter cooldown, faster use), *Sturdy* (summons and walls have more
  health), *Thrifty* (a 25% chance a use isn't spent). Rolled at Uncommon and up, one per rank step as usual.
- **Cooldown.** Each kind has its own short item cooldown (vanilla's grey sweep over the icon), so you can't dump
  five golems in one second. It shares nothing with Mana, Stamina or relic lockouts: a sundry is what you reach for
  when your relics are spent.
- **No chat.** Using one shows the power; failing shows a refuse thunk and a small puff (no "you can't do that"
  lines). The uses are pips on the item, not a durability bar, so it never reads as "about to break".

## Shapes (how you use one)

Each shape is a model family (blocky, chunky, like the conjured weapons) and a way of using:

| Shape | Use | Looks like | Good for |
|---|---|---|---|
| **Figurine** | right-click a block: set it down, it grows into the summon | a stubby carved toy of what it calls | summons, turrets, decoys |
| **Stone** | right-click: crush it in your fist | a cut pebble in a little wire cage, glows its colour | self effects: cleanse, recall, ward |
| **Ration** | eat it (vanilla eating, shorter) | a wrapped bar, a loaf, a tin | lasting buffs: no fall damage, fire, breath |
| **Packet** | throw it: it bursts where it lands into a shape | a tied brick of blocks with a fuse cord | pocket bridge/wall/dome/stair/cage |
| **Whistle/Bell** | right-click: a sound with a visible ring | a tin whistle, a handbell | call pets, call your crew, scare mobs |

## A first batch to discuss (24, grouped)

Numbers are Common; "power" says which existing payload it reuses, or **new** if it needs one.

**Summons (figurines)**
1. **Golem Figurine**: an iron golem for 25 s that taunts what it fights (`iron_sentinel`). Rare+: two.
2. **Snow Sentry**: a snow golem turret for 40 s that throws ice that slows (**new**, small).
3. **Scarecrow**: a straw decoy that every hostile within 12 blocks turns on for 6 s (`mirror_image`/taunt).
4. **Hound Whistle** (whistle): three wolves for 30 s (`call_the_pack`).
5. **Bee Skep** (figurine, Fabled+): a hive that sends bees at whatever hurts you for 30 s (**new**).

**Cleanse and keep (stones)**
6. **Lustral Stone**: clears every harmful effect, affliction and stack on you (`cleanse` self). Shared: allies too.
7. **Homing Stone**: back to your bed or anchor after a 3 s still channel; moving breaks it (`homeward`).
8. **Paired Pebbles** (two stones, one item): crush the first to mark a spot, the second to return (`waystone`).
9. **Ward Stone**: 8 s of status resistance; stuns and roots fall off you (**new**, uses rf81 stats).
10. **Stitched Doll** (Fabled+, 1 use, no quality bonus): if you would die while carrying it, you live at 20%
    and it burns up (like a totem, but works from the inventory; `deathless`). S11 asks if this is too strong.

**Rations (food)**
11. **Feather Loaf**: no fall damage for 2 minutes (`featherfall`, longer seconds).
12. **Ember Pepper**: fire and lava resistance 60 s, you steam in water (**new** pair of resist lines).
13. **Gill Biscuit**: breathe under water 90 s.
14. **Trail Mix**: Stamina regen +50% for 3 minutes.
15. **Owl Jerky**: night vision 3 minutes (renewal kept above 10 s, rule rf387).
16. **Iron Ration**: Resistance I and +4 armour for 2 minutes.

**Pocket works (packets)**
17. **Pocket Bridge**: unrolls a 1-wide causeway 16 blocks the way you look, over air, water or lava.
18. **Pocket Wall**: a 5x3 wall where it lands, 8 s (`bulwark_wall`, longer).
19. **Pocket Dome**: a dome over you (radius 3) for 12 s (`dome_of_stone`).
20. **Pocket Stair**: a stair up a cliff face you throw it at, to the top (max 20).
21. **Pocket Cage**: a stone cage around the creature it hits, 5 s (`stone_cage`). Not on bosses (they shatter it).
22. **Pocket Shelter** (Rare+): a tiny 3x3 hut with a door and a lamp, for the first night (**new** structure).

**Finds (whistles, stones)**
23. **Flare Stone**: lights a wide area and outlines every creature in it for 10 s (`flare` + `soul_sight`).
24. **Sounding Weight**: drop it, and nearby ores glow as crystals through the stone for 15 s (rf495 look).

**Backrooms stock.** Every Backrooms level also has 1 or 2 of its own, sold by nobody and found on its shelves, in the
level's colour, the way floor stock relics are: *Almond Water* (Lobby; heals and clears what ails you, `almond_water`),
*Complimentary Mint* (Hotel; the next hit on you is halved), *Exit Sign Sticker* (stick it on a door: it leads one
floor up, once; ties into the Staff Key rules), *Carpark Ticket* (Parkade; call a car that drives you 40 blocks).

## Where they come from

- **Made** (Common, Uncommon, Rare): at the Hearth with a new anvil pattern, one short stage, makes a **batch** of 3
  of the same sundry (S5). The base (which sundry) is picked like any artifact base, so **Blueprints** (rf488) work.
  Rations instead come from the alchemy lab's Mortar and Crucible as a "cook" (S6), with no toxicity.
- **Found**: dungeon and village chests (Common/Uncommon), Hold vaults and Backrooms shelves (Rare), Department Heads,
  Hegemons and the Annex (Fabled/Mythic). No sure Fabled+ route (rule from rf325).
- **Bought**: the Ledger Warden's shop sells Commons at its lower levels, so a new player can buy into a group's pace.
- **Research**: satchels may hold one (rf481 card reveal), giving late joiners a steady trickle.

## Multiplayer and safety

- **Passing them round is the point.** Veterans make batches and hand them to whoever just joined. Shared affix and
  allies-only targeting use `Allies` (pvp/crew rules) like every support power.
- **Block-placing sundries** check `Casters.mayEdit` (rf300 protection) and never place inside a claim you can't
  build in; the bridge and stair refuse there with the thunk.
- **No block duping**: placed blocks drop nothing when broken (S9).
- **Bosses**: build-aware difficulty (rf485) counts sundries used in a fight a little, so a pile of golems doesn't
  trivialise a Department Head; summons draw aggro but bosses' sweeps hit them.
- **Mount safety** (rf517): summons never attack your mount or crew.

## Questions

**S1. The name** (trinket is the worn ring/amulet/charm category already)
- A. **Sundries** ("a sundry"); fits Discount Dan's shop voice **(rec)**
- B. **Oddments**
- C. **Knick-knacks**
- D. Rename the worn category instead and call these trinkets

**S2. How they sit beside utility artifacts**
- A. A new category of their own (own affixes and loot), sharing the utility item code **(rec)**
- B. The same utility category, with a "spent for good" flag
- C. Turn the existing utility artifacts into sundries too (keys and lanterns run out)

**S3. When the uses run out**
- A. It crumbles; uses never come back; quality and affixes give more **(rec)**
- B. It goes dull and can be refilled at the anvil with its material (a cheap tool)
- C. Uses come back very slowly (one a Minecraft day)

**S4. How you use one**
- A. Hold it and right-click (or eat/throw) like any item
- B. A, plus a **Kit**: 3 slots in the Spatial Core and one Kit key; hold it for a small fan (like the emblem fan),
  release on one to use it without swapping hands **(rec)**
- C. They live in the Sub-space Pocket and the Kit draws from there

**S5. Making them**
- A. Hearth anvil pattern, one short stage, makes a batch of 3; Rare is the highest you can make **(rec)**
- B. Plain crafting-table recipes for Common and Uncommon (no minigame), Hearth for Rare
- C. A new station (Tinker's Bench) with its own small minigame

**S6. Rations (the food ones)**
- A. Cooked at the alchemy lab, no toxicity, only one ration's effect at a time (eating another replaces it) **(rec)**
- B. Made at the Hearth like the rest, same "one at a time" rule
- C. Count toward toxicity like draughts

**S7. How much the tooltip tells you** (no spoon-feeding)
- A. Everything plainly, numbers on Shift, like relics
- B. Ones you made say plainly what they do; found ones show only their name and look until you or a crewmate
  within sight have used that kind once, then the Smith's Guide page opens for it **(rec)**
- C. Never say; learn by using

**S8. Overlap with alchemy**
- A. Sundries never deal damage (no firebombs); damage throwables stay with splash flasks **(rec)**
- B. A few damage packets too (firebomb, frost jar, thunder jar)

**S9. Pocket works' blocks**
- A. Fights (wall, dome, cage) crumble after their time; travel ones (bridge, stair, shelter) stay until broken
  and drop nothing **(rec)**
- B. All temporary (bridge lasts 60 s)
- C. All permanent, dropping their blocks

**S10. Strength of summons**
- A. Golems etc. last 25-60 s by rank and fight for you and your crew **(rec)**
- B. Shorter (10-20 s) but more of them
- C. Long (until killed, max 5 min) but only one summon sundry active per player

**S11. Death savers (Stitched Doll)**
- A. Fabled+ only, 1 use, a 10 minute cooldown after it saves you **(rec)**
- B. Leave death savers out entirely
- C. Common like a vanilla totem

**S12. The first batch**
- A. All 24 above plus the Backrooms stock **(rec)**
- B. A smaller first wave: Golem Figurine, Lustral Stone, Feather Loaf, the four pocket packets, Homing Stone (8)
- C. A, but swap some out (tell me which)

**S13. Ranks**
- A. Common to Mythic, same weights as other artifacts; Fabled/Mythic loot-only **(rec)**
- B. Common to Rare only: sundries are supplies, not treasure
- C. A, plus Transcendent ones from the Empyrean Array

**S14. Backrooms stock**
- A. Each level gets 1-2 flavoured sundries on its shelves, Exit Sign Sticker tied to the Staff Key rules **(rec)**
- B. A shared Backrooms list, not per level
- C. None for now

## Build notes (after the answers)

- `core/artifact`: `ArtifactCategory.SUNDRY` (weight 0, rolled only when asked, like UTILITY), `SundryDef`
  (shape, power, uses, cooldown, words, sources) loaded from `relicforge/artifact/sundry/*.json`, sundry affixes,
  uses-by-rank rules and tests (every sundry's power parses, every id has a model and a guide caption).
- `artifact/ArtifactSundryItem` beside `ArtifactUtilityItem`, one item per shape; powers fire through the same
  effect runtime the sigils' `invoke` path uses, as a relic of the sundry's rank.
- Kit (if S4 B): `SpatialCore` gets 3 kit slots; the Kit key is its own key (not Cast), so it stays out of
  [[cast-bindings]] unless it ever shares a key; fan from `core/ui/EmblemFan`.
- Models in `tools/gen_item_models.py` (shape families), placed-figurine growth VFX through `Juice`/`PowerCues`.
- Loot via a `relicforge:roll_sundry` loot function (like `roll_sigil`), Warden shop rows, Research satchel slot.
- Guide chapter (pages open on first use if S7 B), advancements in the binder (first sundry, a full Kit, saved by a
  doll).
