# Sundries: rolled limited-use artifacts (design v2.1, answered, built as rf591)

**Jams's answers (2026-10-27): S1-S16 all A** (all recommendations).

Jams, 2026-10-27: "a depth pass of our utility artifacts, really more of an expansion into a limited use artifact
system. Players find or craft a variety of trinket style artifacts that do a specific thing like a relic might but with
a restricted number of uses: summoning an iron golem to fight for the player for a duration, a stone that cleanses the
player of all negative effects, a consumable food that stops fall damage, a bridge/dome/wall in their pocket, etc."

Jams, on v1: "Some Sundries at higher rarities should be reusable and we should tap into the PCG systems we've already
established to a greater extent, less of a curated list of exact sundries (keep some, like set pieces) but a curated
collection of relic abilities rolled as they ought to be with the 'chassis' of the sundry being decided by the rolled
ability."

Jams, on v2: "I'd like for rare-fabled-mythic sundries to be primarily found rather than crafted, making any
non-disposable sundry an interesting find every time. Perhaps using a new rare boss drop that allows for reusable
sundry crafting?" (v2.1: made sundries stop at Uncommon; the Mainspring below.)

Design only, no code yet. v2 replaces v1's questions: answer **S1 to S16** below with number and letter.
Recommendations are marked **(rec)**. Working name: **sundries** (S1 picks the real one; "trinket" is already the worn
ring/amulet/charm category).

---

## The idea in one paragraph

A sundry is **a relic genome in a body you use up**. It is rolled by the same `RelicGenerator` as any relic (delivery,
payloads, motifs, modifiers, element, form, role, signature), but only from a **sundry pool**: the axis entries that
make sense without a Spatial Core behind them. What it rolled decides its **chassis**, the thing you hold: a summon
rolls into a carved figurine you set down, a self ward into a stone you crush, a boon into a ration you eat, an
earthwork into a packet you throw. Low ranks run out and crumble; high ranks recharge and are kept. A handful of
**set-piece sundries** (the golem figurine, the cleansing stone, the feather loaf, the pocket bridge) are hand-made
like cornerstones and turn up beside the rolled ones.

## What it builds on

- **The relic generator.** `RelicGenerator.generate(rarity, seed, affinity)` already weighs entries by shard affinity
  (x3), gates by tags (`requires_any`, `excludes`), filters bad rolls (rf259 `valid-rolls`), and
  `generateWith(..., entry)` builds a relic around one forced entry (floor stock, Lost Property). A sundry roll is the
  same call with a narrowed pool, so twins, coherence, signatures and names all come for free.
- **The effect language.** Every power Jams named exists as payload data: `iron_sentinel` (iron golem, taunting),
  `cleanse`, `featherfall`, `bulwark_wall`, `dome_of_stone`, `stone_cage`, `homeward`, `call_the_pack`, and the
  forms `bridge`, `dome`, `barricade`, `pillar`. They roll on sundries as they roll on relics.
- **Purposes** (rf394 emblems): every entry already sorts into Assault, Dominion, Bulwark, Passage, Insight or Host
  by its `provides` tags. That is most of the chassis decision already made.
- **Utility artifacts** (rf322): the held, charged, anvil-repaired item code, and utility affixes.
- **Cooldowns** (rf472): `CooldownRules` turns a genome's cost into a cooldown at use time. A sundry reads the same.
- **Sigil stones** (rf270): proof that an artifact can fire a power "as a relic of its rank".

## The sundry pool (what can roll)

Each axis entry can say whether it rolls on sundries. Default rules, so most entries need no edit:

- **In:** deliveries that work from a hand with no setup (bolt, nova, wall, sentinel, conjured structure, blink,
  ground eruption, rain zone, raise dead...), payloads and motifs that pass rf259's player filters, elements, forms.
- **Out:** `rite_cast` deliveries (cornerstone rites need their Spatial Core state), `toggle` and `channel` deliveries
  unless S8 says otherwise, `martial` Stamina arts (S9), and payloads that only matter over a long relic life
  (stacking that pays off on the 10th hit, resource gains, levelling motifs).
- **Modifiers turn into sundry terms.** A cost modifier (frugal, overcharged) becomes *uses*; a cooldown modifier
  (quick_cast) becomes *recharge*; the rest (extended_range, homing, extra_target...) work as they do on relics.
  So "Thrifty" and "Bountiful" aren't separate affixes: the roll already gives them.
- **Entries can opt in or out** with a `"sundry": true|false` line, and a weight change for sundries
  (`"sundry_weight"`), so we can make golems commoner on figurines than on relics.
- **Roles.** Active rolls are used on a press. Passive rolls (a boon) become rations: the boon for a while. Reactive
  rolls (a trigger) become fuses: armed once, they fire when the trigger does. Two-role rolls (Rare+) pick the first.

## Chassis: the rolled ability decides the body

The first match down this list wins. Each chassis is a model family (blocky, chunky, tinted by element and material,
never organic), a use animation and a sound.

| Chassis | Chosen when the roll... | How you use it | Looks like |
|---|---|---|---|
| **Figurine** | summons or builds a construct/turret (Host purpose, `summon`, `turret`, `construct` that fights) | right-click a block to set it down; it grows into the summon, then the delivery fires from it | a stubby carved toy of what it calls (golem, wolf, skeleton, turret) |
| **Packet** | places blocks or a structure (`placeable`, `earthwork`, `terrain`, `conjured_structure`, `wall`, `trap`) | throw it; it bursts where it lands into the shape | a tied brick of blocks in its element, with a fuse cord |
| **Charge** | is a projectile or area aimed away from you (`projectile`, `missile`, `area` not `centered`) | throw it; it flies as the delivery's projectile and goes off as the relic would | a sealed clay ball or a cartridge in its element |
| **Ration** | is passive (a boon), or a lasting self buff (`buff` + `self_only`) | eat it (short vanilla eat); the boon or buff for a few minutes | a wrapped bar, a loaf, a tin; colour by element |
| **Fuse** | is reactive (a trigger) | right-click to arm (a hiss and a glow); it fires once when its trigger happens, carried anywhere in your inventory | a knotted paper tag with a wax seal |
| **Stone** | everything centred on you (cleanse, heal, ward, blink, recall, nova) | right-click: crush it in your fist | a cut pebble in a little wire cage, glowing its colour |
| **Lens** | a beam, cone or channel (if S8 lets them in) | hold use; it spends a use per few seconds held | a brass eyepiece with a coloured glass |
| **Bell** | sounds or senses (`sense`, warcry, sonar, PA system) | right-click: a ring you can see spreading | a handbell or tin whistle |

So the four things Jams named fall out of the rules: a summon roll with `iron_sentinel` is a **figurine**, a self
`cleanse` roll is a **stone**, a `featherfall` boon or buff roll is a **ration**, a `bulwark_wall`/`dome`/`bridge` roll is
a **packet**. A Rare Charge might be "Frost Bolt that roots and chains"; a Fabled Figurine might be "Raise Dead,
two husks that burn what they hit".

**Names** come from the relic namer with a chassis word: *Ashen Sentinel Figurine*, *Packet of Basalt Ramparts*,
*Stone of the Cleansing Tide*, *Featherfall Ration*.

## Ranks: uses, recharge, keeping it

Every sundry that doesn't run out (Rare and up) is **found** or made with a **Mainspring** (below); a forge alone only
makes disposable ones.

| Rank | Uses | When empty | Strength |
|---|---|---|---|
| Common | 2 | crumbles | a Common relic's numbers |
| Uncommon | 3 | crumbles | Uncommon |
| Rare | 3 | goes **dull**: a use comes back each dawn, slowly (S3) | Rare |
| Fabled | 3 | **kept**: recharges like a utility artifact (one use per few minutes, by cost) | Fabled, carries its **price** (rf124) |
| Mythic | 4 | kept, recharges faster | Mythic, its price and a small **calamity** if used in a hurry (S11) |

- **Quality** (forging score or loot roll) adds +0 to +2 uses. Modifiers can move uses and recharge (above).
- **Material** gives leanings and the element where the roll doesn't pick one; a pure material's property (rf490)
  rides along where it fits.
- **Level.** Sundries don't level, and can't be sacrificed for XP (no relic XP farm from cheap batches).
- **Cooldown.** Each sundry has its own item cooldown from `CooldownRules` for its genome (the grey sweep over the
  icon). It shares nothing with Mana, Stamina or relic lockouts.

## Set-piece sundries (the curated ones)

Kept from v1, hand-made like cornerstones: fixed genomes in `artifact/sundry/<id>.json`, still scaled by rank, rarer
than rolled sundries, and the ones the Smith's Guide shows first. Proposed set (S12):

- **Golem Figurine**: an iron golem for 25-60 s that taunts (`iron_sentinel`).
- **Lustral Stone**: clears every harmful effect, affliction and stack on you; Rare+ your crew near you too.
- **Feather Loaf**: no fall damage for 2 minutes.
- **Pocket Bridge**: unrolls a 1-wide causeway 16 blocks the way you look, over air, water or lava (needs a small new
  runtime: the bridge unrolls a block a tick).
- **Homing Stone**: back to your bed after a 3 s still wait (`homeward`).
- **Pocket Shelter**: a tiny 3x3 hut with a door and a lamp, for a first night (new structure).
- **Stitched Doll** (Fabled+ fuse): would-die, you live at 20% (`deathless`); then a long cooldown.
- **Backrooms stock**: one or two per level, found on its shelves in the level's colour, like floor stock relics:
  *Exit Sign Sticker* (a door leads one floor up once, under the Staff Key's rules), *Carpark Ticket* (Parkade, a car
  that drives you 40 blocks). (Almond Water and the Complimentary Mint were cut 2026-10-28: both are real food already.)

## Where they come from (PCG first)

- **From shards** (rec): at the Hearth, a new anvil pattern takes **3 relic shards** of any mix and makes a **batch of
  3** sundries from one roll. The shards' affinity steers the roll exactly as 10 shards steer a relic, so a player who
  wants figurines feeds Host-leaning shards. Rank is the lowest shard's rank, capped at **Uncommon**: made sundries are always disposable.
- **Pressing a relic** (rec): at the Hearth, a relic you don't want is pressed into 3 sundries **of its own ability**
  (`generateWith` around its payload and delivery, re-rolled into the sundry pool so it fits a chassis). The relic is
  used up; the sundries are its rank capped at Uncommon. This gives spare relics a second use beside sacrifice, and lets a
  veteran hand a late joiner a taste of their build.
- **The Mainspring** (new rare boss drop, name in S16): a wound brass coil in a cage, ticking, tinted by its rank. It
  is the only way to *make* a sundry that doesn't run out. At the Hearth, a Mainspring plus a relic to press (or 3
  shards) makes **one** reusable sundry: the relic or shards choose the ability, the Mainspring sets the rank.
  - Each Mainspring rolls its own rank when it drops: mostly Rare, sometimes Fabled, seldom Mythic; a harder boss
    shifts it up. Being a loot drop with a rolled rank, it isn't a sure Fabled+ route (rf325 holds).
  - Proposed drops: Department Heads 15%, the Mutant 10%, Hegemons 10%, the Leviathan 20%, the Archivist finale
    always one (Fabled or better). Every player who fought rolls on their own, so a crewmate who joined last week and
    came along has the same chance.
  - The finished sundry gets a small brass winding key on its model, so a made reusable one reads differently from a
    found one at a glance.
- **Found**: any loot table via a `relicforge:roll_sundry` function (like `roll_sigil`); chests (Common, Uncommon),
  Hold vaults and Backrooms shelves (Rare), Department Heads, Hegemons and the Annex (Fabled, Mythic).
- **Carried by bearers** (S10): a mob rolled with a sundry uses it once in a fight (a pillager throws a wall packet,
  a skeleton crushes a cleanse stone) and drops what's left. That is the tell: you see a sundry used before you find one.
- **Bought**: the Ledger Warden sells Common rolled sundries at its lower levels; Research satchels can hold one.

## Using one

- Held: right-click (or eat/throw as the chassis says).
- **Kit** (S4): three Spatial Core slots and one Kit key; hold it for a small fan (the emblem fan), release on one to
  use it without swapping hands. Its own key, not Cast, so it stays out of cast bindings.
- **No chat.** Using one shows the power; a refused use thunks and puffs. Uses are pips on the icon, not a
  durability bar.
- **Multiplayer.** Sundries are made to hand round. Allies-only targeting and crew rules (`Allies`, `WorksAllies`)
  work as on relics; block-placing chassis check `Casters.mayEdit` and never dupe blocks; summons never hit your
  mount or crew; build-aware difficulty (rf485) counts sundry casts in a boss fight like relic casts.

## Questions

**S1. The name**
- A. **Sundries** (fits Discount Dan's shop voice) **(rec)**
- B. **Oddments**
- C. **Knick-knacks**

**S2. How the pool is chosen**
- A. Default rules (above) plus a `"sundry"` opt-in/out line and `"sundry_weight"` on any entry **(rec)**
- B. A hand-written allowlist file per axis (tighter, but every new entry must be added)
- C. Everything relics can roll, chassis or not (some rolls get a plain "Stone" fallback)

**S3. Reuse by rank**
- A. Common/Uncommon crumble; Rare goes dull and one use returns each dawn; Fabled/Mythic recharge and are kept **(rec)**
- B. Common to Rare crumble; Fabled/Mythic recharge
- C. Only Mythic recharges

**S4. Using them**
- A. Held only: right-click, eat or throw
- B. A, plus the 3-slot Kit and fan key **(rec)**
- C. A, and they can sit in the empty relic slots of the Spatial Core and cast from the radial menu

**S5. Making them**
- A. Both shard batches (3 shards, 3 sundries, affinity steers) and pressing an unwanted relic **(rec)**
- B. Shard batches only
- C. Pressing relics only

**S6. Rank cap for made sundries** (updated for Jams's note)
- A. Uncommon without a Mainspring; Rare and up only found or Mainspring-made **(rec)**
- B. Uncommon, and no Mainspring at all: every reusable sundry is a find

**S7. How much the tooltip tells you** (no spoon-feeding)
- A. As much as a relic tooltip does (its axes, numbers on Shift)
- B. Made and pressed ones show their genome like a relic; found ones show the chassis, name and colour until you or a
  crewmate in sight have used one of that payload, then they read plainly **(rec)**
- C. Never say; learn by using

**S8. Beams, cones and channels**
- A. In, as the **Lens**: hold to use, a use per 3 s held **(rec)**
- B. Out of the pool

**S9. Martial arts and melee deliveries**
- A. Out; Stamina arts stay a relic thing **(rec)**
- B. In, as a **Wrap**: bind it round your weapon and the next few hits carry it (overlaps alchemy oils)

**S10. Bearers**
- A. Mobs sometimes roll a sundry, use it once in a fight, and drop what's left **(rec)**
- B. No; sundries are player-only

**S11. Fabled and Mythic sundries' rank traits**
- A. They carry their price like Fabled/Mythic relics; a Mythic used again inside its full recharge risks its
  calamity **(rec)**
- B. Price only, no calamity
- C. Neither; reusing is their only perk

**S12. Set-piece sundries**
- A. The seven above plus Backrooms stock, as rarer named rolls beside rolled sundries **(rec)**
- B. Only the four Jams named (golem, cleanse, feather loaf, pocket bridge)
- C. Set pieces only from Backrooms shelves and bosses

**S13. Cornerstone one-shots** (a sundry that holds one cast of a cornerstone rite: one fold, one Transmutation circle)
- A. Mythic only, found only, as set pieces: a taste of a rite you don't own **(rec)**
- B. None; rites stay in the Spatial Core

**S14. Sacrifice and fusion**
- A. Sundries can't be sacrificed, fused or levelled **(rec)**
- B. Spent-out Fabled+ sundries give a few shards back

**S15. What a Mainspring does at the Hearth**
- A. Mainspring + a relic to press (or 3 shards) makes one reusable sundry; the Mainspring's rank is the sundry's
  rank **(rec)**
- B. Winds an existing disposable sundry: it keeps its ability, takes the Mainspring's rank and stops running out
- C. Both A and B

**S16. The boss drop's name and who gets one**
- A. **Mainspring**; every player who fought a boss rolls separately **(rec)**
- B. **Mainspring**; one roll per fight, to the top damager
- C. A different name (tell me), rolls as in A

## Build notes (after the answers)

1. `core/artifact/sundry`: `SundryPool` (the default rules + `sundry`/`sundry_weight` lines in `AxisEntry`),
   `Chassis` (ordered rules from purpose/provides/role, pure and tested over every pool roll: every roll gets a
   chassis, no chassis is empty), `SundryRules` (uses, recharge and dull by rank, modifier-to-terms mapping),
   `SundryGenome` (a `RelicGenome` + chassis + uses + quality). Tests beside `RelicGeneratorTest` and the rf259
   dead-roll tests run over the sundry pool.
2. `artifact/ArtifactSundryItem` (one item per chassis), NBT, tooltip, the cast through the existing effect runtime
   with no Mana/Stamina, cooldown from `CooldownRules`, crumble/dull/recharge.
3. Chassis runtimes: figurine placing and growing, packet and charge throws, ration eating, fuse arming (reuses the
   reactive trigger runtime), lens holding.
4. Hearth patterns (shard batch, pressing, Mainspring), the Mainspring item and its boss loot modifiers, `relicforge:roll_sundry`, Warden rows, satchels, bearers.
5. Set pieces, the bridge runtime and shelter structure, Backrooms stock.
6. Models from `tools/gen_item_models.py` (chassis families x element tint), Kit + fan, guide chapter, advancements.
