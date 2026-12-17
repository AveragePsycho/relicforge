# Relic Forge: design notes

A Minecraft 1.20.1 Forge mod inspired by the Relic system in *Discount Dan's Backroom Bargains*.
Relics drop from slain creatures, grant powers, and can be forged together into new relics that
merge their effects. As much as possible is procedural. Canon powers from the book are easter
eggs that the procedural rules may reproduce on their own, not hard-coded recipes.

## Architecture

- `core/` is pure Java with no Minecraft imports, covered by unit tests (`gradlew test`).
  Everything that decides *what a relic is* lives here.
- Everything else is the Minecraft layer: registration, NBT, gameplay, rendering.
- Randomness always comes from `SeededRandom` and `Seeds`, never `java.util.Random` or
  `hashCode`. Results must match on client and server and across versions.
- Rendering library: Lodestone for particles (see Visuals). Veil is not needed for any power
  reviewed so far; add it only if a specific effect demands it.

## A relic is a composition of axes

| Axis | Decides | Examples |
|---|---|---|
| Delivery | How it reaches the world | beam, bolt, ground eruption, rain zone, touch, orbiting constructs, dash, blink, wall, trap, sentinel |
| Payload | What it does on contact | burst damage, DoT, drains, stacking affliction, freeze, terrain spikes |
| Motif | Its signature rule | stack threshold payoff, secondary activation, on-shatter trigger, split cast |
| Modifier | Twists and tuning | armor piercing, enemies only, permanent terrain, reduced cost |
| Element | Flavour, visuals, synergy | water, fire, ice, corrosive, psychic, void |
| Form | What a conjured relic becomes (conjured deliveries only) | greataxe, bow, chakram, glyph, totem, pillar, bridge |

Entries carry tags. An entry can only join a relic if its `requiresAny` / `excludes` rules fit
the tags already on the relic, so every roll is coherent. Variety comes mostly from deliveries
and motifs (they change how a power plays), so design effort goes there; numbers are tuning.

Rarity sets slot counts (see `Rarity`): Common has one payload and one element; Uncommon adds a
modifier; Rare adds a motif; Fabled has two of most things; Mythic unlocks Mythic-only entries.

## Rules taken from the book

- Ranks: Common, Uncommon, Rare, Fabled, Mythic. Fabled and Mythic never drop, only forged.
- Ten shards of one rarity combine into a random relic of that rarity.
- Levelling: sacrifice 5 relics per level below 5, 10 per level from 5, 20 per level from 10.
- Qualitative shifts at levels 5 and 10. Implemented as two dormant mutations rolled from the
  relic's seed at creation, so they can't be rerolled.
- Fused level is the floored average of the inputs (matches the wiki's Bleach Bolt examples).
- Ten relics can be equipped to the Spatial Core at once.
- Relics keep their levels when the player dies.

## Forging

- Result depends only on the multiset of inputs plus a per-world salt: same inputs give the same
  relic within a world, but recipes can't be looked up and reused across worlds.
- Result rarity: highest input rarity, promoted one rank if two or more inputs share it. Derived
  from canon (U+U gave Rare; C+U+R+R gave Fabled).
- Axes inherit from inputs, favouring entries several inputs share; empty slots after promotion
  are rolled fresh. Mutations already unlocked on inputs count as inherited.
- Failures and their smells: over-infused (burnt rubber), under-infused (manure), element
  conflict (asparagus pee), tier spread too wide (body odor), promotion to Fabled/Mythic without
  enough synergy (rancid dairy).

## Forge station (built)

- Block `relicforge:relic_forge` (obsidian, lodestone, amethyst and a diamond to craft). Five
  input slots, one output slot. Only relics go in, one per slot.
- The dial sets a flow rate, not a total: 2 to 40 mana per second. Infuse starts pouring mana
  from the player's own Mana pool into the forge; Stop pauses it. Infusion accumulates across
  sessions and survives closing the screen or reloading the world, so a large forging can span
  several refills. This closes the old gap where the target could exceed any player's pool.
- The target is never shown. The screen shows total infused mana, the flow, the rarity the
  result would take, and a smell line graded from the same evaluator the seal uses:
  far under (faint manure), under (earthy), ready (clean ozone), over (a hint of burning),
  far over (burnt rubber). The "under" band starts at three tolerance-widths below the target so
  the player gets warned in time to switch to a trickle.
- Structural failures (asparagus pee, body odor, rancid dairy) show as soon as the relics are
  placed and block infusing, so no mana is spent on a brew that cannot work.
- Seal commits. Success consumes the inputs and puts the new relic in the output. Failure keeps
  the inputs and loses only the infused mana (lenient for now; tighten after playtesting).
- Changing the inputs spills the infusion. Infusing stops if the player walks away (8 blocks),
  closes the screen or runs dry. Charge particles and hum while infusing, glow coloured by band;
  a rupture burst on success, smoke on failure.

## Drops, shards and sacrifice levelling (built)

- Drops come from a global loot modifier (`data/relicforge/loot_modifiers/relic_drops.json`),
  only on player kills and, by default, only from hostile creatures. At most one drop per kill:
  a relic (2% for a 20 HP creature) or else shards (12%). Both scale with the square root of the
  creature's max health (clamped 0.25x to 10x a zombie), +25% per Looting level, capped at 50%
  and 90%. Tougher creatures tilt the rarity towards Uncommon and Rare (zombie about 70/25/5,
  a 300 HP boss mostly Uncommon/Rare). Fabled and Mythic never drop.
- Chunk relic budget (rf374, against mob farms): every chunk has a budget of 8 points. A relic
  bearer a player kills there spends 1 (also from the chunk where it spawned, if it walked or fell
  in from elsewhere), every relic or artifact a creature drops there 1, every shard drop 0.25; one kill
  is one charge, the dearest of these, not their sum (rf396).
  Bearer spawns, bearers' relic drops and creature relic, shard and artifact drops in that chunk
  are all scaled by how full the budget is, so a spent chunk gives almost nothing. It regains a
  point every 10 minutes of game time (full again 80 minutes after running dry). Chests, bosses
  and Blight rewards aren't limited. Server config `loot.chunkBudget` (off switch),
  `chunkBudgetSize`, `chunkBudgetMinutesPerPoint`.
- Creature affinity: the same JSON maps entity ids or `#tags` to affinity tags (elements,
  deliveries, payloads). A blaze leans fire bolts, a guardian water beams, an evoker psychic
  spikes. Affinity makes matching entries 3x as likely. Other mods' creatures can be added there.
- Shards store only rarity and affinity, so shards from the same kind of creature stack (this
  settles the old stacking question). Hold use with ten shards of a rank anywhere in the
  inventory to fuse them into a relic of that rank. Each shard's seed comes from the world salt,
  the player and a saved per-player fusion counter; the three most common affinity tags steer
  the result, so farming one creature steers what you get.
- Sacrifice happens at the altar in the Spatial Core screen (see below), never by clicking
  items together, so nothing gets fed by accident. Each offering counts towards the target's
  next level (5 per level below 5, 10 from 5, 20 from 10). A levelled relic is worth 1 plus half
  the sacrifices already poured into it. Progress lives in the stack NBT beside the genome and
  shows as the item bar in the rank's colour and in the tooltip. Level ups and the level 5 and 10
  shifts get their own sound, burst and chat line naming what awakened.
- Level cap 15 (not from the book; 170 sacrifices from level 1). Offerings beyond the cap are left
  on the pyre and the Sacrifice button's tooltip says how many.

## Spatial Core screen (built)

- K (rebindable) opens it. Left: the ten core slots in a ring around a glowing orb in the
  selected relic's colour; the selected slot is framed gold, active toggles blue. Drag relics in
  and out to equip and unequip. The radial menu still selects and unbinds as before.
- Right: the altar. One target relic on the altar, up to eight offerings on the pyre beneath.
  Shift-clicking a relic from the inventory puts it on the pyre. A bar and a line preview the
  result ("Lv 3 · 4/5", or "Lv 3 → 5" when it will level) with the gain blinking.
- Sacrifice plays the animation first and asks the server only when the last offering lands:
  each offering lifts out of its slot, spirals on an alternating arc into the altar, spinning and
  shrinking with a trail in its own colour, and bursts into sparks with a rising chime. The altar
  glows brighter as they land. Clicks are blocked while offerings are in flight; Escape cancels
  and nothing is consumed.
- The level-up flare (rings, sparks, a floating "Level N", an extra ring and "Something awakens"
  at levels 5 and 10) is triggered by the synced altar stack changing, so it always matches what
  the server actually did.
- Altar and pyre are scratch slots: anything left there returns to the inventory on close.

## Variant health

Keeps compatibility: no inflated heart counts.

- Vanilla health is the only stored value. Each living entity has the `relicforge:variant_density`
  attribute (default 10): variant HP per vanilla HP. Variant pool = vanilla health x density.
- Relic damage is written in book numbers and converted by `VariantHealth.hurt` before calling
  `hurt`, so armour, enchantments, iframes and other mods all see vanilla-scale numbers.
- Only relic damage converts. Vanilla and other mods' damage is untouched, so progression
  (raising density with attribute modifiers) makes players tougher against Backrooms powers only.
- Damage types from the book are data-driven (`data/relicforge/damage_type`) and tagged
  `#relicforge:variant`. Psychic bypasses armour.
- The HUD shows variant HP beside the vanilla hearts.

## Spatial Core and casting

- A player capability holds ten relic slots, Mana, Stamina, the selected slot, cooldowns,
  active toggles and the channel being held. Slots and resources are saved and survive death;
  toggles and channels end on logout and death.
- Max Mana, Mana regen, Max Stamina and Stamina regen are player attributes (defaults 100, 3/s,
  100, 8/s), so gear and other mods can modify them.
- Right-click a relic to bind it to the first free core slot. In the radial menu, right-click a
  slot to unbind it back to the inventory.
- Controls: hold R for the radial menu, release on a relic to select it (or click, or press 1-0).
  V casts the selected relic. Both rebindable under "Relic Forge".
- Cast modes come from delivery tags (see `CastProfile`):
  - Instant: pay, fire, cool down.
  - Channel (`channel` tag, beams): hold V; drains per tick, pulses every 5 ticks.
  - Toggle (`toggle` tag: aura, orbiting constructs, domain): press V to switch on and again to
    switch off; drains per tick, pulses every second (orbits every half second, and their constructs hit by contact). Ends when the
    resource runs dry. Switching off is allowed during cooldown; cooldown starts when it ends.
- Deliveries tagged `physical` (touch, thrown spear) cost Stamina; everything else costs Mana.
- Costs, damage, cooldowns, ranges and radii are derived from rarity, complexity, level,
  potency, modifiers and unlocked mutations in `CastProfile` (pure Java, unit tested).
- Cooldowns (rf472, `core.cast.CooldownRules`): instant 20 x (1.5 + cost x 0.15) ticks, channel 1.5 + cost x 0.1 s,
  toggle 2 + cost x 0.1 s, a delivery's own `cooldown` setting x1.35. A channel also waits half as long as it was held
  (up to +15 s), a toggle a quarter of the time it was on (up to +10 s). Worked out at use time from the genome, so a
  retune reaches relics already in worlds. Bearers' cooldown scale went 1.8 -> 1.15 to keep mob pace where it was.
- Elements map to damage types (water slashing, fire scalding, ice cold, earth piercing,
  corrosive, force kinetic, psychic, lightning shock, blood hemorrhage, void).
- Visuals are still vanilla particles in element colours until the visuals milestone.

## Effect runtime

A firing runs: self payloads, targeting, per-target payloads, ground effects, healing, echo
(`EffectRunner`). Behaviour beyond raw numbers is described by `EffectProfile` (pure Java,
unit tested), derived from the genome.

- Deliveries: bolt, thrown spear and lobbed flask are real projectiles (`RelicProjectile`);
  flasks arc and splash. Beams and chains are instant rays; touch charges the hands (see below). Extra targets on
  projectiles become a small fan of projectiles.
- Continuous contact (beams, auras, zones) earns a stack on first contact, then one per 3 s of unbroken
  contact (`AfflictionState.contact`, unit tested). Fixed a bug where the first contact never counted, so
  sustained deliveries built no stacks at all.
- Sneak + cast with the detonate secondary and no stacks nearby casts normally instead, with a note.
- Afflictions (`Afflictions` capability on every living entity, not saved):
  - stacking_affliction: +1 stack per contact; beams add one on contact and one more per 3
    seconds of unbroken exposure (the Pressure Washer rule). Stacks deal damage over time.
  - damage_over_time: a separate DoT per relic.
  - With the stack_threshold_payoff motif, reaching 5 stacks triggers a payoff rolled from
    the seed and weighted by element: Cascade (damage triples per stack past 5, like Water
    Erosion; stacks to 7), Prison (flash-frozen for 6s, knockback immune, 50 fire damage
    thaws it, shatter hits do double, like Cryo-Prison), Rupture (stacks burst and splash),
    Sunder (+50% damage taken for 8s).
  - Names follow the book: "Water Erosion", "Frostbite Rime", "Water Cascade".
- Terrain: terrain_spikes raises tinted spike blocks. Temporary spikes melt after ~10s;
  permanent_terrain makes them stay. Breaking one (by hand, explosion, or projectile) with the
  on_shatter_trigger motif releases a blast: flat 25 damage and a stack (Arctic Feedback Loop).
  Spike ownership is in memory only, so after a restart permanent spikes no longer blast.
- Motifs: stack payoff (above); secondary activation on sneak + cast (Convert: 10s of damage
  healing you and allies, like pH Balance; or Detonate: consume this relic's stacks on
  everything within 24 blocks); on-shatter (spikes, orbiting blades and spears burst on hit);
  split cast (two targets or projectiles at half damage each); damage to healing (25%, allies
  too); chain reaction (kills burst and pass half their stacks on, up to 3 hops); delayed
  detonation (targets burst 2s later); lingering residue (impact point hurts for 5s); execute
  (double damage under 30% health); overcharge (instant casts charge while held, up to double
  damage for double cost); echo recast (repeats at half power 1.5s later).
- Modifiers: armor piercing (scales with target armour), extended duration (afflictions and
  residue x1.5), homing (projectiles steer), touch stat check (tougher targets may resist
  control effects; max health stands in for Toughness until stats exist), permanent terrain.
- Lingering zones: deliveries tagged `lingers` leave a zone at the impact point. Rain zones keep
  raining and flasks leave a puddle; once a second everything inside takes the relic's payloads at
  25% strength, so stacks, damage over time, drains and control keep building (StainSlayer's Splash
  Zone). Zones last 4s at Common up to 16s at Mythic; lingering_residue doubles that, and on other
  deliveries creates a smaller 15% residue zone. Beams, auras and zones all build stacks by
  continued exposure (one on contact, one more every 3 seconds).
- Still placeholders: phase (true wall-phasing needs mixins, a set piece for later) and
  barrier (vanilla absorption).

## Visuals (overhauled: substance, shape, punch)

Every effect is built from three layers, all derived on the client from the relic's identity
(the server only sends a small `VfxPacket`: kind, relic seed, rarity, delivery, elements, positions).

- **Substance: element sprites.** 13 custom Lodestone particle types (`ModParticles`), white
  sprites tinted at spawn, generated by `tools/gen_particles.py`: droplet, flame (animated),
  ember, frost, shard, rock, bubble, arc, glyph, rift, splatter, ripple, crack. `ElementLook`
  gives each element a body, debris, accent and ground-decal sprite, whether it glows (additive)
  or is solid (rock, blood, void), debris gravity, drift, and its cast and impact sounds. Fire is
  flickering flames shedding rising embers and leaving scorch marks; water droplets and ripples;
  ice frost crystals and glass shards with white cracks; earth tumbling rubble and dust; corrosive
  bubbles and acid splatter; force wisps and shockwave ripples; psychic spinning glyphs; lightning
  jagged arcs; blood heavy drops and splatter; void dark rifts that pull inward. Dual-element relics
  alternate both looks.
- **Shape: solid geometry.** `WorldFx` draws glowing textured geometry with an additive full-bright
  render type (`RelicRenderTypes`): beam ribbons with scrolling cores (jagged and re-rolling for
  lightning and chains), expanding shockwave rings, steady edge rings that mark an area's exact
  radius, noise-textured domes (auras, domains) and spheres (frost prisons), sweeping crescents
  (arcs, orbit blades, strikes), pillars (eruptions, blinks, summons), flat fans (cones) and ground
  glows. Projectiles have a renderer: a pulsing white-hot core in the relic's colours and a tapering
  ribbon trail (spears add a shaft).
- **Punch: sound and screen.** Every cast plays its element's cast sound with a muzzle flash; every
  impact its element's impact sound. `ScreenFx` adds camera shake and a tinted vignette flash for
  big moments (eruptions, ruptures, overcharged releases, strikes, nearby impacts), falling off with
  distance; overcharged releases also crack like a sonic boom.
- Only our own sprites have real transparency; Lodestone's are white on solid black and are always
  drawn additive (drawn solid they showed as black squares). Smoke and dust use our soft `puff` sprite.
- `VisualProfile` (pure Java, unit tested) still rolls the palette, motion, size, lifetime, spin,
  density, sparkle and glow from the seed; rarity scales particle counts, shape sizes and screen
  punch.
- Readability kept: every area shows its exact radius on the ground (steady ring for lasting areas,
  shockwave for instant ones); cones show as a fan at the true hit angle; area hits use a cylinder
  so ring and hits agree.
- Density: rarity multiplier (x1.8 Common to x4.5 Mythic), times the client `vfxDensity` setting and
  the vanilla Particles option. New client setting `screenEffects` (0 to 2) scales shake and flashes.
  The Annex's ambient sparks and smoke follow the same two (`ClientConfig.particles`). The Blight Static's screen
  grain follows `screenEffects` and has its own switch, `staticGrain`.
- Relic item icons are tinted with the relic's own procedural primary colour.
- Not yet: distortion shaders (would need Veil), procedurally generated item textures.
- Power cues (rf256): every power that used to fall back on a vanilla particle or sound has its own cue
  (`PowerCue`, one `VfxPacket.Kind.CUE`, drawn by `PowerCueVfx` in the relic's colours): taunt, pacify, tame,
  reveal, scry, images, shapes, mends, undying, revive, bound summons, item works, resources
  (gain, spend, full, overheat, venting), held casts, kit steps, aim marks, rule procs, refunds and data boons.
  A rule's proc look (`ProcTheme`) is read from its conditions, then its actions, so datapack rules get one too.
  Lasting effects keep their relic's look (`RelicLook`) so their pulses and endings match the cast.
  Polish package 23 brought the older powers onto cues too: the fallen-soul marker, immune shrugs, fizzles,
  broken controls, stun stars, falters, crits, sigil grow/sweep, resisted controls, deflections, "later" and
  "cloud", thralls rising/marked/crumbling and Graft flakes. Those with no relic behind them ("colour" cues) are
  sent with `Visuals.tinted` in a set colour.
  Server API: `Visuals.cue`, `Visuals.resource`, `Visuals.proc`, `Visuals.tinted`. Sky, enchant, body and ward moments use the
  world-works cues instead (rf254, `Visuals.works`, `WorksFx`).
- World effects (plan 04, 2026-11-15): what the *world* does (Department Heads, Vault suites, Blight Works, secrets)
  goes through one `PowerCue.SCENE` cue whose theme is a verb (`SceneVerb`, how it moves) times a look (`SceneLook`,
  what the place is made of), drawn by `SceneVfx`. Server: `SceneFx.play`/`tint`, one line at the call site. No new
  world code sends vanilla `ParticleTypes` except `BLOCK`/`ITEM` crumbs. Each place gets its own look; no two places
  share one (`SceneLookTest`). Tells stay with `Tells`; relic powers stay on their own cues.

## Touch: charged strikes (built)

- Casting a touch relic charges the hands for 8 seconds or 3 strikes (+1 per extra target, x1.5
  duration with extended_duration). Each melee hit then delivers the relic's payloads at 60% of a
  full hit on top of the punch (about 1.8 casts' worth over three strikes). Payload damage lands
  a tick later, past the punch's invulnerability frames.
- The hands glow: in third person both hands, found from the body's facing (the main hand pushes
  forward as you swing); in first person at the view model's hands. Synced to watchers with
  `InfusionPacket`. Each strike draws a crescent swipe, a burst and a shockwave, with a small shake.

## New deliveries (built)

| Delivery | Rarity | Tags | What it does |
| --- | --- | --- | --- |
| dash_strike | Common | dash, physical | Dash up to 9 blocks along your aim (kept mostly level), stopping at walls, hitting everything your body passes through. |
| blink | Uncommon | blink, area, mobility | Teleport up to 14 blocks to where you look (as near as your body fits) and burst in a 3 block radius on arrival. |
| wall | Uncommon | ground, terrain, construct | Raise a see-through wall across your aim, about 7 wide and 2 to 3 high, of the element's crystal (see "Conjured blocks" below) that melt like spikes (permanent_terrain keeps them). Whatever it rises under is thrown back. Projectiles stop against it. |
| rampart | Uncommon | ground, terrain, construct | The opaque variant: the element's masonry, which blocks sight as well as movement, tougher to break. Same size and timing as the wall. |
| ground_trap | Common | ground, area, construct, trap | Set a glyph that waits up to 30 s and erupts on the first valid creature to step in. Up to 3 per player; the oldest fizzles. |
| sweeping_arc | Common | area, arc | Cut 140 degrees in front of you out to 4.5 blocks. |
| sentinel | Rare | construct, summon, projectile | Summon a floating sentinel for 12 s that fires the relic's bolt at the nearest valid target in sight every 1.5 s. Up to 2 per player. |

Walls, traps and sentinels are server-side (blocks and timers), not saved across restarts, like
lingering zones. Fall damage is forgiven after dashes and blinks.

Modifiers on the new deliveries: extended_range lengthens dashes (9 to 13.5), blinks, trap and wall
placement and sentinel sight; widened grows blink bursts, arcs, trap triggers and walls (7 to 11 wide);
extended_duration lengthens touch charges, walls, traps and sentinels; extra_target adds touch strikes
and sentinel targets; split_cast forks sentinel bolts; homing steers sentinel bolts; enemies_only can
roll on dashes and walls.

## Spikes

- Spikes stand two blocks tall like a stalagmite: a thick base with a pointed tip. With no headroom a
  short spike (just the tip) stands on the ground. The tip needs its base: break the base and the tip
  loses its footing and shatters a tick later (pointed dripstone in reverse), each break able to set off
  the relic's on-shatter blast. Breaking the tip leaves the base. Melting takes base and tip together,
  quietly.

## Conjured blocks (rf82)

Walls, ramparts and the hand-raised structures (pillar, barricade, bridge, dome) are made of the element's own
material, not a tinted cube. Every element has a see-through **crystal** (wall, bridge, dome) and an opaque
**masonry** (rampart, pillar, barricade): neutral pale ashlar / clear quartz, water tide stone / held water, fire
magma basalt / obsidian glass, ice packed ice brick / clear bubbled ice, earth fieldstone / amber, corrosive
acid-etched stone / acid glass, force white ashlar / pressure glass, psychic rune stone / amethyst, lightning
fulgurite / fused glass, blood clotted flesh-stone / congealed blood, void starry obsidian / void glass, spatial
grid tiles / faceted teal glass, necrotic bone brick / grave glass. Magma seams, lightning fractures, runes and void
stars glow at full brightness (a second model layer with Forge face data light 15). Each element sounds like its
material and gives off its own light. Textures and models come from `tools/gen_conjured_blocks.py`.

- **Arriving.** A block isn't placed at once. Its column shoves up out of the ground as one piece (the middle
  column first, rippling outward 2 ticks a column), throwing turf chunks aside and heaving the ground at its foot;
  a bridge lays itself out span by span from the edge; a dome grows ring by ring from the ground up. Clients draw
  the block on its way (`client/vfx/ConjuredRise`) and the server sets the real block when it arrives, about a
  third of a second later (`core/visual/ConjureMotion`), if the space is still free.
- **Leaving.** In its last 3 seconds a temporary block cracks through the ten vanilla crack stages. When it melts
  or is broken, masonry crumbles into lit chunks of itself and crystal shatters into glassy shards (spikes crumble
  too). With `physicalVfx` off, blocks appear and vanish as before, with block dust.

## Explanations and the test suite (built)

- **Translation layer.** Hold Shift on any relic to see what it actually does, in plain language with
  its real numbers: how to cast it and what it costs, what the delivery does (range, radius, targets,
  durations), damage per hit or per second and its damage type, every payload, the affliction and its
  payoff, every motif and modifier. `core.explain.PowerExplainer` builds the lines from the same
  profiles the runtime uses (`CastProfile`, `EffectProfile`, and `DeliveryRules`, which now holds every
  fixed delivery number), so the explanation can't drift from the behaviour. A unit test explains a few
  thousand generated relics and checks every line has a lang string with the right argument count.
- **Test tab.** The "Relic Forge: Test Powers" creative tab holds 95 hand-built relics
  (`core.explain.DemoRelics`), each isolating one delivery, form, payoff, motif or modifier, with a gold
  "Test:" note saying what to do and what should happen. Where a seeded roll matters (which payoff a
  stack relic gets, which secondary), the first seed that rolls the wanted outcome is used.

## The verdant element (rf96)

The thirteenth element (Jams picked "verdant element" for plant control). Green, piercing-like `verdant` damage,
leaf particles, synergy with water and earth (+2) and blood (+1), conflict with fire (-3), necrotic and corrosive (-2)
and ice (-1). Its own stats (Verdant Power and Resistance), names, signature parts, stack names (Thorned Overgrowth)
and support-shell material (mangrove roots). Conjured blocks: root masonry (bark blocks bound in pale roots, moss in
the joints) and a living lattice (a vine weave you can see through). Numbers in `core.effect.VerdantRules`.
- **Rooting vines:** a verdant hit (not one too weak to count) roots its target in vines for 1 to 2 s by strength
  (a sustained pulse 0.6 s; bosses never), after which it can't be rooted again for 3 s. Status resistance shortens it.
- **Growth:** where a verdant power strikes the ground, up to 6 crops, saplings, grass and the like within 3 blocks
  grow as if bone-mealed (players only, only where they could use bone meal; sustained powers every 2 s).
- **Look (`core.visual.VineShape`, `client.vfx.Vines`):** vines are real geometry: tapered four-sided stems of moss
  and bark with azalea leaf cards, bursting out of the turf (throwing chunks of it, packet `VINES`), twisting up the
  rooted creature's legs, then withering, dropping their leaves and sinking back. A ground strike throws up a ring of
  tendrils that arch out and back down (`SPROUT`) with a heave. Mockup: `tools/mock_verdant.py`.

## Element kinesis (rf99)

The `kinesis` delivery (Uncommon+, held like a beam) moves real material instead of conjuring it. Jams picked
"held mass" and "borrow". Numbers in `core.kinesis.KinesisRules`; server `cast.Kinesis`; client `client.vfx.KinesisFx`.
- **Material** is the lead element's: water and corrosive draw water sources, ice draws water (freezing it into ice)
  or ice and snow, blood and necrotic draw blood out of living (not undead) creatures, hurting them, fire draws lava
  or magma blocks, and everything else (earth, force, psychic, verdant...) tears up natural ground (dirt, stone,
  sand, gravel, terracotta, nylium...) with nothing on top and nothing a player placed, never from under the caster.
  Ice also takes snow (layers, blocks, powder snow). With none of its material within 7 blocks of where the mass
  would hang, it can't be cast at all (no cost, a line saying what's missing); a monster just waits.
- **Hold:** each pulse pulls 1 block (water 2, blood 0.5 a creature from up to 3; +1 from Rare) from within 7 blocks
  into a mass that hangs before you (2.2 blocks plus its radius, short of walls) and follows your aim. It holds 4, 6,
  9, 13 or 18 blocks by rarity. It strikes what it touches at most every half second (35% of a cast when full).
- **Let go** (cast bindings): plain, it is hurled up to 28 blocks where you look and bursts as 60% (a scrap) to 200%
  (full) of a cast on everything round where it lands, ground effects included. Bound to sneak, it is shaped: a solid
  mass slams down into a conjured wall up to 5 blocks long across your aim; a liquid one cracks as a whip 3 to 7
  blocks long across 140 degrees in front of you (50% to 130% of a cast), throwing what it catches aside. Anything
  else ending the hold drops it. A monster hurls its mass at its target when its channel ends.
- **Borrowed, never taken (`effect.BorrowedBlocks`):** a block or fluid source pulled out of the world is saved per
  dimension with when it goes back: 5 s after the mass is spent (after the wall falls, for a wall), staggered so the
  ground knits back. While held its return keeps being put off by 2 s past the latest pulse, so a crash or a lost mass
  still returns everything. It only goes back into air or loose liquid, never over something built since. A player
  borrows only where they could break the block (spawn protection, claims via `BlockEvent.BreakEvent`); a monster
  only with mob griefing on.
- **Every block a power changes asks first (polish package 7, `Casters.mayEdit`):** a player's power asks what their
  hand would (build rights, spawn protection, a break event for what's there and a place event for what goes in, so
  claim mods can refuse); a monster's asks mob griefing. Starfall's fire, Telekinesis, Quicksand, conjured walls and
  structures, spikes and Rune Machines (as their carver) all go through it. Telekinesis, Quicksand and Duel leave alone
  players the caster may not harm (server PvP off, a team without friendly fire); Duel never takes a boss.
- **Look (`core.visual.KinesisShape`):** a solid mass is a clump of the very blocks it tore up, real block models
  packed round its middle, each turning on its own axis while the clump rolls, shedding grit; blocks tear out of the
  ground with their own break dust and fly in on an arc. A liquid mass is one wobbling glassy body (water, corrosive,
  blood, or new glowing lava `LiquidShape.LAVA`) that drips; liquid rises in strings of gouts. Hurled solids burst
  into physical rubble over a heave of the ground (ice also shatters into shards); liquids burst, crown and puddle.
  The whip is a rope of the liquid whose tip trails the sweep and flings drops. Returning blocks grind back up into
  their holes. Your own mass follows your aim every frame. Packets `KINESIS_MASS/PULL/THROW/WHIP/RETURN`.
  Mockup: `tools/mock_kinesis.py`.

## Conjuration (built)

Some relics hand you the power as an item instead of firing it. A sixth axis, the **form**, says
what the item is; only conjured deliveries roll one, and it is named for it ("Frostfang Greataxe").

| Delivery (tag) | Kind | Forms |
|---|---|---|
| conjured_armament (`wielded`) | weapon held 20 to 30 s by rarity, unlimited hits | blade, greataxe, hammer, spear, bow, chakram, shield, gauntlet, dagger, greatsword, katana, rapier, scythe, mace, halberd, staff, claws |
| thrown_spear (`hurled`), lobbed_flask (`lobbed`) | 3 throws (4 from Rare), hold to wind up | javelin, harpoon / flask, grenade |
| conjured_trap (`placed`) | 2 traps (3 from Rare), set by hand | glyph, mine, totem, snare |
| conjured_structure (`placeable`) | 2 structures (3 from Rare), raised by hand | pillar, barricade, bridge, dome |

The instant wall, rampart and ground trap deliveries stay as they were, alongside the hand-placed versions.

**Orbiting constructs (rf89).** The orbit delivery rolls a form too (kind tag `orbiting`; a formless orbit from
before is blades), and its constructs are real objects that hit only what they pass through
(`core.conjure.OrbitSpec`, `cast.Orbits`, `client.vfx.OrbitRender`):

| Form | Ring | Hit |
|---|---|---|
| blades | 3 (4 from Rare) conjured blades, flat with their edges out, 0.25 rad/tick | light cuts, a small shove |
| spears | 3 conjured spears chasing point first, 0.18 rad/tick | harder thrusts, shoved aside |
| boulders | 2 (3 from Rare) tumbling blocks of the element's masonry, 0.11 rad/tick | heavy blows that batter away; projectiles that meet one are knocked out of the air |
| shards | 5 (6 from Rare) small crystals of the element's crystal, 0.3 rad/tick | many light nicks |

- Positions come from game time (`angle = speed * time + i * 2pi / n`), so the server's hits and the client's
  drawing agree with no phase sent. Each pulse (half a second) sends the ring's state and checks contacts every tick
  until the next; a creature is hit once per pass. A creature on the ring takes the same relic per second as
  the old pulse gave anything in reach (`hitShare = 1 / passesPerSecond`), so boulders land big blows and shards
  small ones.
- **Hurling:** sneak-cast while the ring is up throws the construct nearest your aim (up to 24 blocks, 150% of a
  second's worth, knocked along its flight); it grows back 3 s after it lands. Bound through `PressBindings`
  (action `orbit_loose`, above the relic's sneak-cast secondary, which is used with the ring down).
- **Physical look:** the ring tears up out of the turf when it switches on (block rings: rubble and a heave
  under each; weapon rings condense out of the element), scrapes chips off any block a construct grinds through,
  and when it ends the blocks fall and break with the speed they had, crystal shatters and weapons fade. A hurled
  blade or spear lodges, quivering, where it strikes a wall; a boulder lobs and crumbles; shards shatter. Weapons
  are the conjured blade and spear item models, tinted the relic's colour and drawn with entity lighting; blocks
  are the rf82 element blocks. Mockup: `tools/mock_orbit.py`.

- **Forms are axis entries** (`AxisType.FORM`, `requiresAny` = the delivery's kind tag). They add
  tags (melee, heavy, shockwave, ranged, returning, guard, combo, tether, volatile, pulsing...) that
  gate the form motifs, and they are inherited in fusion like every other axis. `RelicGenome.form`
  is "" for everything else; NBT reads old relics as formless, and a formless thrown spear or flask
  still fires the old way.
- **Behaviour per form** (numbers in `core.conjure.ConjuredSpec`, shared with the explanation):
  blade sweeps every third hit in a row; greataxe cleaves beside the target; hammer hits send a
  ground shockwave; spear has +1.5 reach; bow draws and looses relic bolts; chakram is thrown and
  flies back, cutting both ways; shield blocks and bashes the attacker; gauntlet's fourth punch in a
  row is a finisher. The rf84 forms, one per artifact weapon kind: dagger hits from behind land
  double; a greatsword's full swing tears a rift along the ground ahead (5 blocks, the turf heaving
  where it runs, everything over it hit once at 60%); a katana held sheathed for 3 s draws for double
  and cuts on through to the next creature in line; a rapier's third hit in a row on the same
  creature is a 2.2x thrust; a scythe reaps a 3.5-block arc at 40%, drags what it hits a step closer
  and heals you if the cut kills; a mace's full swing stuns (1 s, not bosses) with a small
  shockwave; a halberd braced against something running at you hits 1.8x and throws it back; a
  staff's right-click looses the relic's bolt (60%, 1.25 s cooldown); claws' right-click pounces on
  the creature you're looking at within 7 blocks and rakes it for a full hit, with no fall damage. Javelins fly flat, harpoons drag their victim to you, flasks leave a puddle,
  grenades burst wider. Glyphs wait; mines are small, hit at 130% and launch; totems pulse every 2 s;
  snares root. Pillars hurl what stands beside them, barricades rise across your facing, bridges
  stretch level from the edge you click, domes close a crystal shell.
- **Weapon numbers:** weapon-like attack damage and speed per form (greataxe 9 at 0.8/s, blade 5 at
  1.6/s...). Each hit delivers 0.4 x 1.6 / speed of a relic hit, so relic damage per second is even
  across forms and slow weapons land bigger blows. Spammed swings deliver little (vanilla's
  0.2 + 0.8 x charge^2).
- **Form motifs:** momentum (+15% per hit in a row, up to +60%), riposte (shield blocks bash for a
  full hit), ricochet (hits leap on), volley (full draw looses three), aftershock (a second ring a
  second later), tether (root; on snares, drags in from further), resonance (structures hum; totems
  pulse twice as often), last rites (bursts when it runs out of time), tripwire (one trap sets off
  the rest). **Modifiers:** shared_conjuring, stockpiled (+2 charges), honed (+3 damage, a quarter less time).
  Echo recast never rolls on conjured relics.
- **Lifecycle:** the item carries genome, owner, expiry and cast power (an overcharged conjure makes
  stronger items). It dissolves when time runs out (in an inventory or on the ground), when anyone
  but its conjurer holds it (allies too, with shared_conjuring), when tossed (unless shared), when
  left in a container as it closes, or when a mob picks it up; it never drops on death. Structures
  respect build permissions (spawn protection, claims) block by block. Recasting replaces what that relic conjured before. The item goes to
  your main hand; what was there moves to a free slot (or the conjured item does, or it drops at your
  feet when the inventory is full). The item bar counts down and flickers in the last 3 s.
- **Look:** every form is a 3D model built from cuboids (tools/gen_conjured_models.py), textured
  from a small set of materials: wood, leather, iron, gold, stone, and the conjured glow, which is
  tinted with the relic's own colour (tintindex 1) and full-bright (forge_data light 15), so the
  conjured part glows in the dark. Long weapons are modelled upright and laid on the sword diagonal
  by their display transforms, so they sit in the hand exactly like vanilla swords; the bow uses
  vanilla's bow poses with drawn frames (limbs flex, string pulls back, a glowing bolt nocks); the
  shield turns its face outward and raises when blocking; devices and structures are block-like
  miniatures. Held items wisp the relic's element (client.vfx.ConjuredFx, no packets needed).
  New VFX: conjure (the element rushes into the hand), dissolve, chakram frames, ground shockwaves,
  rising structures, tethers.
- **Hand poses.** Third person, an item sits in the forearm's frame (+y ahead of the fist, +z back
  up the arm, +x away from the body), which is what the shield (strapped on the forearm, face out)
  and the gauntlet (worn over the fist, palm in) are posed against. Blocking raises the forearm about
  54 degrees and turns it inward, so the blocking shield is turned half round, tipped 36 degrees and
  swung 15 degrees back out to face the front, held at the fist.
  Vanilla's bow poses are built for a sprite whose arrow points up and to the left, so the bow
  model (arrow along +x, grip centred on the pivot) is turned 135 degrees into them: drawn, the
  arrow runs down the extended arm in both views. At rest in first person it stands upright with
  the arrow ahead; in third person it's shifted forward and in so the grip sits in the hand. The spear is a long two-grip war spear.
- **Better Combat (optional).** Melee forms ship Better Combat weapon_attributes
  (data/relicforge/weapon_attributes): blade = sword, greataxe = double_axe, hammer = hammer,
  spear = spear, gauntlet = fist, chakram = cutlass, dagger = dagger, greatsword = claymore,
  katana = katana, rapier = rapier, scythe = scythe, mace = mace, halberd = glaive, staff = battlestaff, claws = claw. Data only, so nothing changes without Better
  Combat. With it installed (compat.BetterCombatCompat): its movesets supply reach, so ours is
  dropped; its sweeps replace the greataxe's cleave; every creature a swing hits gets the relic,
  but a swing counts once towards streaks and fires its form effect once. Shield, bow and
  throwables keep vanilla handling.
- Still to do: conjured blocks remember their relic in memory only (a BlockEntity would let
  permanent ones shatter after a restart); thrown items render as the existing glowing projectile
  rather than the item itself.

## Composed payloads and motifs (built)

New payloads and motifs are written as data: payloads as lists of effect primitives, motifs as
rules (when, if, do). Built-in content and datapack content use exactly the same format, so the
sixteen new payloads and thirteen new motifs double as worked examples for pack authors.

**Payloads**
- *Control:* root, fear (flees from you), levitate, disarm (its attacks deal nothing), confuse
  (attacks whatever is nearest).
- *Debuffs:* vulnerability (+25% damage taken per level), weaken, armour shred (-25% armour per
  level), mark (the next hit it takes deals +50%).
- *Support* (on you and allied players within 8 blocks, whatever the power hits): ward
  (absorption), rally (Speed and Strength), cleanse (clears harmful effects and heals a little).
- *Exotic:* puppet (fights the nearest other monster for you and won't attack you), gravity well
  (drags everything near where it lands to the centre), swap (trade places with the first creature
  hit), time slow (half speed). Bosses resist puppet, fear, confuse, swap and being moved.

**Motifs**
- *Triggers:* reaping (kills burst for half a hit around the corpse), last stand (+50% below 35%
  health), triad (every third cast deals double), precision (15% of hits are critical, x2).
- *Costs and trades:* blood pact (instant casts cost 6% of max health instead of mana or stamina,
  +25%), glass cannon (+40%, but you're Vulnerable for 6 s), conservation (a kill refunds half the
  cast's cost, once per cast).
- *Rhythm:* crescendo (each cast within 4 s of the last +15%, up to +60%), attunement (each cast
  leads with the next of its elements: look and damage type follow; its affliction doesn't),
  focus (+40% after standing still for 2 s; works on channels and toggles too).
- *Echoes:* afterimage (an afterimage casts it again from where you stood 1.5 s later at 60%;
  it repeats only what leaves your hand), mirror (for 3 s melee hits rebound on the attacker and
  arrows bounce back), rewind (3 s later you snap back to where you cast it).

New status effects (registry.ModEffects, behaviour in effect.ControlEffects): Vulnerable, Marked,
Shredded, Rooted, Disarmed, Time-Slowed, Terrified, Confused, Puppeted, Mirrored. They show on
the HUD, milk clears them, and a pack can hand any of them out with "mob_effect".

## Shots as data (built in rf201)

Every relic shot (bolts, conjured bows, javelins, flasks, grenades, sentinels' bolts, rune arrays) flies by a
ProjectileSpec built from the relic: a plain bolt, then the `"projectile"` tweak of its delivery, form, motifs and
modifiers in that order. A delivery or form sets values; a motif or modifier writes `add`, `times` or `per_tier`
(added per rank above Common).

    {"provides": ["projectile", "missile"], "words": ["Comet"],
     "projectile": {"look": "orb", "speed": 0.9, "homing": 0.1, "fragments": 4, "per_tier": {"fragments": 1}}}

| Field | Meaning | Limits |
|---|---|---|
| look | bolt, flask, spear, grenade, lance, orb, disc, pellet, charge | |
| speed, gravity, drag | blocks a tick (at range 24), blocks a tick per tick, speed kept per tick | 0.1-4, 0-0.2, 0.8-1 |
| life, size | seconds before it fizzles, extra hitbox reach | 0.25-20, 0-1.5 |
| count, spread, scatter, share | shots per cast, degrees apart, random degrees off, hit per shot | 1-12, 0-45, 0-30, 0.05-2 |
| pierce, falloff | creatures passed through, force kept per creature | 0-16, 0.1-1 |
| bounces, bounciness | surfaces (and, once it can't pierce, creatures) glanced off, speed kept | 0-12, 0.2-1 |
| returns | flies out to range and home to the hand | true/false |
| fuse, splash | seconds clinging before it bursts, burst radius | 0-10, 0-8 |
| fragments, fragment_share | shards thrown from the burst, hit per shard | 0-12, 0.05-1 |
| homing | turn toward the nearest creature ahead each tick | 0-1 |

Shot deliveries: piercing lance, rebound orb, cluster shot, boomerang, sticky charge, scattershot. Shot modifiers
(need the "missile" tag): piercing, rebounding, splintering. A glancing shot off a creature caroms toward the next
creature in sight; a clinging shot rides the creature it hit; fragments land as part of the cast (no ground
effects or fragments of their own). Explanations are written from the spec.

## Relic signatures (built in rf50)

User's ask: deepen payloads and motifs so each relic has a one-of-a-kind effect generated with it (an ice relic's
"Creeping Frost" that slows more as it stacks; a boon's "Void's Blessing" that stacks when the bearer is hit and is
spent to protect them), built from modular parts so powers feel unique.

- **What it is.** Every relic carries a `Signature` (`core.signature`), composed from its seed, rarity, roles and
  first element by `SignatureGenerator`, independent of datapacks. It's a component of `RelicGenome` (null in the
  constructor means "compose it from the seed") and is saved whole in the relic's NBT (`Signature` compound), so
  a later generator never changes an existing relic. Relics from before rf50 compose theirs on load. Levelling and
  potency keep it; a forged relic has a new seed and gets a new one. Attunement keeps the relic's own.
- **Two sides.** An *affliction* builds stacks on what the relic hits; a *blessing* builds stacks on the bearer
  while the relic is equipped (muted slots don't count). Pure boon relics always roll blessings; cast and reactive
  relics roll afflictions 70% of the time; passive hybrids half and half.
- **Parts** (`SignatureParts`, all numbers in one place):
  - trigger: affliction `hit`, `wounded` (2 below half health), `opening` (2 on a fresh target); blessing
    `struck`, `strike` (a relic hit or melee blow), `kill`, `cast`, `block` (shield). Mobs can't use cast or block.
  - facets (stack effects, value at full stacks): affliction slow, weaken, expose, rot, shred, leech, sour;
    blessing ward, fervor, quicken, mend, spite.
  - scaling: steady, building (x^1.7), waning (x^0.55), dormant (nothing below half).
  - consume: affliction shatter, seize, contagion (on death), reap (next hit), siphon; blessing guard (next hit
    taken), unleash (next blow), nova (at once), rescue (below 30% health, any stacks).
  - decay: fade (all at once) or drip (one at a time); twist (Mythic): spread, linger, surge.
  - element: each element favours a handful of parts (3x weight) and supplies the name's noun.
- **Depth by rarity:** Common one facet; Uncommon + consume; Rare + non-steady scalings; Fabled two facets;
  Mythic + twist. Stacks: 3-5 at Common up to 5-10 at Mythic.
- **Balance:** a budget per rarity (1.0, 1.15, 1.3, 1.5, 1.75) times the trigger's rate factor (kill 1.35, block
  1.2, strike 0.9...), split between facets and consume (40%) and a twist (15%). Each part has a reference value at
  budget 1; full values are divided by the scaling's average fill so every scaling delivers the same over a build;
  hard caps per part, and global caps across signatures (slow 75%, ward 60%, weaken 75%, raised damage +100%).
  `SignatureTest` checks budgets, caps, rarity ordering, determinism, variety and lang keys over thousands of seeds.
- **Runtime** (`effect.SignatureService`, `effect.SignatureEvents`): stacks live in the `Afflictions` capability
  (`marks` for afflictions on a creature, `blessings` for blessings it bears), keyed by relic seed, not saved.
  Gains closer than 8 ticks count once. Slow, quicken and shred are transient attribute modifiers; expose,
  weaken, ward, fervor, guard, unleash, spite, leech and rescue act in `LivingHurtEvent`; sour in
  `LivingHealEvent`; contagion and kill gains on death; block gains on `ShieldBlockEvent`; cast gains in
  `CastingService`; relic hits in `PayloadApplier`.
- **Shown:** a line on the relic ("Signature affliction: Creeping Frost"), its rules with real numbers under Shift
  (`SignatureText`, keys `signature.relicforge.*`), action-bar notes when one pays off, and a Smith's Guide chapter.

## More signature parts and the stack display (built in rf71)

User's ask: more variety in boons and afflictions, and a UI that shows stacks on the player and on enemies.
"Boons" here are signature blessings (the stacks a boon relic builds on its bearer); the role axis's boons
(double jump, night sight...) have no stacks and are unchanged.

- **New parts** (`SignatureParts`, reference / cap at full stacks):
  - afflictions: `bleed` (damage per block it moves, 0.1 / 0.25 of the relic's damage), `falter` (its blows
    miss, 15% / 35%), `sting` (damage as each stack lands, 0.35 / 0.8), `anchor` (gravity up, so it falls faster
    and jumps lower; fliers are pulled down; 45% / 85%), `doom` (a share of what it takes is dealt again when the
    stacks end, by fading or being spent; 30% / 60%);
  - blessings: `thirst` (heal a share of all damage you deal, 8% / 18%), `keen` (chance a blow lands 75% harder,
    20% / 40%), `shell` (absorption of a share of max health, rebuilt every 5 s, 12% / 30%), `poise` (knockback
    resisted and slows on you cut by that share, 40% / 80%), `radiance` (damage a second to hostile creatures
    within 4 blocks, 0.2 / 0.45 of the relic's damage);
  - consume rules: `cull` (cut away a share of the health it's missing, 0.4 / 0.5), `implode` (drag enemies
    within 6 blocks in, then a burst, 1.5 / 1.2 x relic damage), `rally` (at once: heal you and allies within 8
    blocks, 0.35 / 0.3 of max health), `overdrive` (at once: Speed II, Haste II and Strength for 12 / 8 s);
  - triggers: affliction `blow` (your melee blows lay it while the relic is equipped, rate 0.9) and blessing
    `sprint` (a stack per 1.5 s of sprinting, rate 0.85, players only).
  - Global caps: falter 50%, keen 60%, poise 80%, anchor 90%, thirst 30%.
  - Each element favours two or three of them (ice: falter, shell; fire: sting, radiance, overdrive; blood:
    bleed, thirst, cull; necrotic: doom, cull, thirst; ...). Names: "Weeping Ichor", "Tolling Gloom", "the
    Ember's Overdrive".
  - SignatureGenerator VERSION 4. Saved relics keep their signatures; new ones roll from the larger lists.
- **The stack display.**
  - The server sends each creature's stacks (`effect/StackSync`, `StackSyncPacket`, protocol 14) to itself and
    whoever tracks it: signature afflictions and blessings, relic payoff stacks (with the payoff's threshold),
    damage over time, Prison and Sunder. It checks every 5 ticks and sends on a change, when a timer
    restarts, and every 2 s while anything is there; the client counts timers down in between.
  - A cell (`core/ui/StackCellArt`) is the relic panel's 22px slot: gold frame for a blessing, crimson for
    harm, the effect's 9x9 glyph (`core/ui/StackGlyphs`) at twice size in its element's colours, a segmented
    stack bar with a notch at a payoff's threshold, the count, and a shade creeping down as the timer runs
    out. A full stack waiting to be spent pulses white.
  - Yours: a row above the relic panel (under it when the panel sits in the corner), up to six to a row but
    stopping short of the health number by the hearts, with the name of anything new shown for a moment. Hidden
    while the chat is open (it sits in chat's lines). Creatures: a row over the head, sized by distance, hidden behind
    walls and past 24 blocks. Look straight at one and the row opens into a list with names and counts.
  - Client config: `showOwnStacks`, `showCreatureStacks`, `creatureStackRange`.
  - HUD corners (`client/HudCorners`): the tracked Ledger contract sits top right below the vanilla effect icons
    and short of the boss bars (cut with an ellipsis); the Annex haul top left, or top right under the tracker when
    a narrow window has put the relic panel in the top-left corner. Client `cornerHudOffset` pushes both down
    to clear a minimap.
  - Smith's Guide: a fourth Signatures page shows it; the parts page lists the new parts.

## Signatures without stacks: brands, vows, bonds, legacies (built in rf119)

User's ask: declutter the excess of signature afflictions and boons by giving relics other kinds of signature.
Design discussed in project files `signatures/signature-declutter-design.md`; Jams's answers: new kinds (1A),
first batch Brand, Vow, Bond and Legacy (2), stacks stay the most common kind at about 40% (3A), Commons sleep
until level 5 (4B), one stack system per relic (5A), blessings that copy role boons left alone (6C), vows may
carry real prices (7A).

- **What it is.** A signature's 15th part, a `Tenet` (`core.signature`): a kind and a bag of numbers and strings,
  saved whole under `Signature` (`Tenet` compound), like a rite. A tenet signature has no trigger, facets, consume
  rule or stacks; `kindId()` is the tenet's kind; its side is only its colour (a brand harms).
- **Which relics get one** (`Tenets.pickKind`, generator VERSION 5): a relic with no rite rolls stacks with weight
  50 or each of the four kinds with 15, so stacks land near 40% and each kind near 15%. Each element leans to one
  kind (x2: ice, corrosive, void brand; fire, force, blood vow; water, psychic, lightning, spatial bond; earth,
  necrotic, verdant legacy). A pure boon leans away from brands and toward legacies.
- **One stack system per relic.** A relic with the `stacking_affliction` payload or the `stack_threshold_payoff`
  motif never rolls a stacked signature; with a rite, the rite stands alone.
- **Sleeping Commons.** From version 5, a Common relic's signature does nothing below level 5 (`Signature.asleep`,
  `SignatureService.live`). The tooltip says so. Older signatures never sleep.
- **Depth and balance** (`Tenets`, all numbers there): the rarity budget, less the Mythic twist's cost, shared between
  parts with reference values and hard caps, as for stacks. Uncommon adds the second clause, Fabled a second effect
  (65% each), Mythic a twist.
- **Brand.** A relic hit (a pure boon: your melee blows) marks the target for 8-18 s; another hit renews it. No count.
  Effects: exposed (takes more from you), hobbled (slower), sapped (deals less), blighted (heals less). Payoffs:
  pyre (dies branded: burst), passing (dies branded: the brand jumps to 1-4 enemies), harvest (dies branded: you heal),
  reckoning (hit it again after 3 s branded: it bursts and the brand ends). Twist wildfire: a new brand catches the
  nearest other enemy. Runtime: `Afflictions.brands`, `TenetService`; hobbled joins slow, blighted joins sour.
- **Vow.** An oath kept for 2 s holds: unscathed (not hurt for 5-8 s), fasting (not eaten for 120-240 s), solitary
  (no ally or pet within 16), unarmoured, relentless (a blow every 4-6 s), nocturnal (light 7 or less), sunlit,
  empty-handed. Rewards while it holds: might, aegis, swiftness, thrift, vigour, celerity; harder oaths pay more.
  Uncommon up: 60% carry a price paid kept or not (scarred, frail, brittle, leaden, ravenous) that makes the reward
  60% bigger, never one that cancels it. Twist ardent: kept 20 s unbroken, rewards x1.5. Creatures can't keep
  fasting or empty-handed.
- **Bond.** Counts kindred (other relics sharing an element, up to 5), contrast (elements the others have and it
  lacks, up to 5) or solitude (empty and muted core slots, up to 9). The gift grows with the count and goes to its
  own relic, by its roles: force, haste, thrift (cast), reflex (reactive), surge, lightness (passive). Echo,
  Uncommon up: relay (casting another relic shaves its cooldown), chorus (casting it shaves what it counts),
  shelter (with all it can count, less damage taken). Twist bound: the relics it counts share the gift.
- **Legacy.** Tallies a deed on the relic item (`LegacyTally`, players only, kept for good): slayer (kills, 10 a
  step), caster (casts, 25), endurer (damage taken, 150), wanderer (blocks walked, 800), striker (blows and hits,
  40). Each step grows edge, ease, haste (its relic), surge (its boon), vigour or hide (you), up to a cap. Twist
  boundless: half again as far.
- **Profiles.** Bonds, legacies and kept thrift or celerity vows are profile modifiers: `TenetBook` builds a
  `RuleBook` the Spatial Core adds to its stat and artifact books (`setTenetBook`, refreshed each second). A
  relic answers to `relic:<seed>` in `RelicTags` for these. The bearer's own changes (might, aegis, shelter,
  hide, prices) are worked out each second into `Afflictions.tenet*` and read by the hurt, heal and attribute hooks.
- **Shown.** Tooltip "Signature brand / vow / bond / legacy: Name" with the rules under Shift; a legacy shows its
  tally and steps. Stack display: a brand is a crimson cell without a bar; a held vow a gold cell without a bar
  (`StackEntry.Kind.BRAND`, `VOW`, protocol 35). Smith's Guide: a fifth Signatures page (`SignatureKinds`).
- **Imprint (built in rf120).** Leaves something on the ground for 6-13 s, 3-5 at once per relic (oldest goes
  first), reach 1.5-2.5 blocks. Sources: kill (where it fell, worth x1.3), trail (every 2.5 blocks while sprinting,
  at most every 1.5 s, x0.8), impact (a relic hit, at the target's feet, every 2 s), struck (at your feet, every
  3 s). Marks: cinders (burns enemies in it), snare (roots the first to step on it, then spent), mine (bursts
  under the first, then spent), wellspring (heals you and allies), sanctum (you take less in it), mire (slows).
  Fabled: two marks, never two spent ones. Uncommon up, a rider: lure (draws enemies within 5 blocks), burst
  (bursts when it runs out unspent), swell (grows to x1.6 as it lasts). Twist resonant: standing by one, +15%
  damage. Corrosive and verdant lean to imprints. Runtime `effect/ImprintService` (per level, in memory, not
  saved); visuals reuse the zone puddle and trap VFX. With five kinds, stacks weigh 60 against 15 each.
- **Aura (built in rf121).** A small field always around the bearer while equipped: free, never switched off,
  reach 3 blocks at Common to 5 at Mythic. It hits nothing; it changes what happens in it. Effects: falter
  (enemies in it miss a share of their blows at you and your allies), hush (enemies in it heal less), stillness
  (projectiles at you or allies in it turn aside, rolled once each), repulse (enemies that come in are thrown
  back out, each once every 3 s), warden (allies in it take less; you take half of what they're spared). Fabled:
  two effects. Uncommon up, a shape that makes it x1.6 when met (costs 20% of the budget): still (stood still
  2 s), wounded (under half health), crowded (per enemy in it, full at 3). Every effect has a hard ceiling. Twist
  outpour: a kill doubles its reach for 5 s. Psychic and spatial lean to auras (taken from bond). Works against
  monsters and what hunts you, never players (falter and stillness still guard you from a player's blow or
  arrow). Runtime `effect/AuraService` (fields refreshed each second from TenetService, the hooks on attack,
  heal, projectile impact and hurt, repulse in the level tick). Shown only as a faint edge on the ground.
  - **Against the aura delivery.** The delivery (`aura`, words Aura/Halo/Mantle) is a toggled zone that costs
    mana each second and hits everything inside with the relic's payloads, drawn as a dome. The signature is
    free, always on, smaller, applies no payload and does only things no payload does (a blow missing outright,
    a projectile turned, an ally's hurt shared), so the two never repeat each other. A relic with the aura
    delivery never rolls an Aura signature (`Tenets.AURA_DELIVERY`), and Aura names never use the delivery's
    words. With six kinds, stacks weigh 70 against 15 each (measured: stacks 38% at Common to 29% at Mythic,
    each kind 7-11%).
- **Not built yet:** creatures' bonds lend no profile changes and creatures keep no legacy tally.

## Signature rites (built in rf58)

User's ask: let signatures cover complex effects, such as Corvo's Blanket Fort (real space taken into a pocket
dimension you can enter) and necromancy (customisable summons raised from the dead as Facsimiles), with the
deliveries, payloads, elements and motifs they need, built modular and expandable.

- **What a rite is.** A signature's 14th part (`core.rite.Rite`): a kind, a trigger (cast, kill, marked,
  consume) and a bag of numbers and strings the kind interprets. Saved whole with the signature (`Rite` compound
  under `Signature`), so it never changes under a relic. A new kind needs no new fields, NBT or sync code.
- **Kinds** (`core.rite.RiteKind`, registry `Rites`): built in `PocketRealmRite` and `NecromancyRite`; datapack
  kinds are `ComposedRiteKind`s from `data/<ns>/relicforge/rite/<id>.json` (params as numbers, `[lo, hi]` or
  `{base, per_tier, spread}`; per-trigger effect lists in the composed effect language with `$param` filled in;
  tooltip lines with `$param` and `$signature`). Shipped examples: `sundering_rift` (spatial) and `grave_bloom`
  (necrotic). A pack can disable one with `"disabled": true`; it can't replace a built-in kind.
- **Which relics get one.**
  - *Bound:* an axis entry tagged `rite:<kind>` binds that kind. A delivery so tagged performs it on cast
    (`fold` performs pocket_realm, `raise_dead` performs necromancy); other bound entries (the `reanimate`
    payload, the `legion` motif) make the relic roll it on its triggers.
  - *Affinity:* from Rare up, an unbound relic rolls a kind it leans toward (its elements and parts) with chance
    0.2 x min(1, lean / 4), so a necrotic relic often becomes a necromancer and a blood one rarely.
  - A rite takes its kind's share of the signature budget (`cost`, 0.3 by default) and names the signature
    ("the Blanket Hideaway", "the Hollow Choir").
  - Generation is on its own seed fork: relics with no rite roll exactly what they did before.
- **Pocket realm** (`core.realm`, runtime `realm.RealmService`):
  - Shapes tent, box and dome (`CaptureVolume`), sized by tier from Rare (half width 3/5/7, height 5/7/9),
    x1.5 with the `spacious` modifier. Rooms 1-3, guests 0-4, sanctuary healing, cooldown 60/45/30 s; Mythic
    folds can be entered from anywhere.
  - Fold: the shape around the caster (turned to their facing) is copied into a grid cell of the
    `relicforge:pocket` dimension (`RealmGrid`, 512 apart), block entities and contents included, then taken out
    of the world top down with no drops. Permissions: `mayBuild`, spawn protection and a `BreakEvent` per block,
    so claim mods can refuse. Never taken: bedrock, portals, command blocks and the realm's own blocks
    (`CaptureRules`). A membrane closes it in; a threshold rune marks the spot; the caster steps in.
  - Enter by casting beside the threshold or using it (guests up to the limit); leave by casting inside or using
    the membrane; sneak-cast beside the threshold to unfold. Unfolding puts everything in the box back (what was
    built inside too); a spot built over since keeps what's there and the pocket's block drops.
  - Capture mode `copy` exists for datapacks (the world keeps its blocks); the default is `move`.
- **Necromancy** (`core.summon`, runtime `summon.ThrallService`):
  - Triggers: cast (raise_dead: the ground erupts where you aim, then fresh corpses there rise, else the
    ossuary's next thrall), kill (a chance per kill), marked (dying with full stacks).
  - Thralls are Facsimiles of the dead: a Facsimile comes back in its own body; anything else grows a body sized to
    it (winged if it flew, a fish if it swam) (`ThrallBodies`). Health and attack are the original's times the
    rite's power (about 0.4-0.8, capped at 0.85), scaled by level and potency, within 4-160 health and 1-20 attack (`ThrallSpec`).
    1-4 stand at once (+1 `mass_grave`), the oldest crumbles past that; each lasts 45-115 s.
  - The ossuary (on the relic stack) keeps the last 2-10 kills' remains. Sneak and use the relic to shape the next
    thrall: pick the body, graft head, arms, legs, hide and growths from other remains, up to 0-3 grafts
    (`Grafting` checks every graft against the body's tags), with a 3D preview.
  - Perks at Fabled and up: tithe (heal when a thrall falls), kin (thralls' blows lay the relic's stacks),
    frenzy (thralls hit harder while you're below half health).
- **New entries.** Deliveries `fold` (Rare) and `raise_dead`. Payloads `reanimate` (grave mark) and `banish` (out
  of the world for a few seconds, into a limbo cell). Motifs `legion` (thralls turn on what you hit),
  `grave_tithe` (a thrall crumbles to power a cast) and `displacement` (sometimes swap places with what you hit).
  Modifiers `spacious` and `mass_grave`. Elements `spatial` and `necrotic`, with synergies, looks, damage types
  and death messages. Primitives `raise_thrall`, `grave_mark`, `command_thralls`, `banish`, `sacrifice_thrall`.
- **Adding a kind.** Data only: a `rite/<id>.json` (and `rite:<id>` tags on entries to bind it). In code: a
  `RiteKind` registered in `Rites` (numbers, explanation, name) plus a `rite.RiteHandler` registered in
  `RiteRuntime` (what it does on cast or trigger). Dimension travel is shared: `dimension.DimensionTravel`.

## Lone rites and more rites (built in rf63)

User's ask: complex relics shouldn't always have an affliction or blessing; and a set of new complex effects.

- **Lone rites.** When a relic rolls a rite, it stands alone with the kind's `aloneChance` (0.45 by default): the
  signature is the rite and nothing else, with no stacks, trigger, facets or consume rule. It's named for the rite
  (or "Storm's Rite" style if the kind gives no name) and shown as "Signature rite". A kind composes a lone rite
  knowing it (`RiteContext.standsAlone()`): it can't use the marked or consume triggers, and because it has the
  whole budget it comes out stronger (necromancy: one more thrall, +10% power, +15 s; pocket realm: a room and
  two guests more, double sanctuary, cooldown x0.75; data rites: their `alone` multipliers).
- **New triggers.** `hit`: a relic hit fires it by chance (param `chance`). `fatal`: a blow that would kill the
  bearer fires it instead (any role, even a pure boon). Any trigger but cast waits `cooldown` seconds between
  firings.
- **Hourglass** (`hourglass`, from Rare; psychic, spatial and water lean to it). The bearer leaves a trail of where
  they stood and how hurt they were. Cast through the `recall` delivery: step back 3-7 s (health back to what it
  was if that was better). On any other relic, boons included: a fatal blow puts you back instead, with at least
  30-65% health, fire and harmful effects cleared; rests 240/180/120 s (x0.6 alone).
- **Waygate** (`waygate` delivery, from Rare). First cast opens a gate where you aim, which waits 30 s for its
  twin; the second, up to 24-64 blocks away (x1.5 alone), links them for 20-50 s (x1.5 alone). Who passes: you
  (Rare), your allies, pets, thralls and servants (Fabled), anything but bosses (Mythic); alone one step wider.
  You must step out of a gate before it takes you again.
  **rf118:** gates are doorways, both ways at every tier: you come out of the far gate facing out of it, still
  moving, and arrows, bolts and dropped items pass too. **Fabled** keeps one checkpoint, set on the relic panel (G):
  sneak-cast (or the panel) opens a gate in front of you whose twin stands on the checkpoint, at any distance in the
  same dimension. **Mythic** keeps 4 checkpoints (6 alone), named, each with an optional permanent portal to another
  (two-way by default), open with nobody casting while a player is within 64 blocks; the panel picks which one
  sneak-cast goes home to. Motifs (waygate only): **Slingshot** (Rare up: thrown on at 1.25 blocks a tick with a lift,
  no fall damage), **Far Shore** (Fabled up: gates home and portals cross dimensions), **Waystation** (Fabled up: you
  and your allies step out with 6 s of Regeneration I and Speed I).
- **Tempest** (from Rare; lightning leans to it, water and force a little). A storm over the bearer strikes the
  nearest enemy (whatever is after the bearer first) every 1.5/1.25/1 s for 60-80% of a relic hit in the relic's
  damage type, within 10-14 blocks; the lightning is only for show. Cast (`call_storm`, 8-14 s), kill or consume
  (5-10 s, rests 12/10/8 s). Calling it again while it rages draws it out, up to twice its length. Alone: x1.5
  length, x1.25 damage.
- **Dominion** (from Rare; psychic leans to it, blood and void a little; bound by the `dominate` payload). A hit
  (8-16% chance, rests 20/16/12 s) or spending an affliction's stacks takes a creature's will: it fights for you for
  10-21 s, attacking what's after you or the nearest monster, following you otherwise, and never targeting or
  hitting you, your allies or other servants. Up to 40/80/150 max health; bosses and others' pets never bend.
  Alone: x1.5 seconds, health cap and chance, shorter rest.
- **Frozen Moment** (data rite, ice and psychic): on a hit (6-10% chance) or a kill, everything within 3-4 blocks is
  time-slowed for 2.5-3.5 s; rests 8 s. Its JSON shows two new rite JSON features: `lines` by trigger and `alone`
  multipliers (`aloneChance` too).
- **Bearers** can't cast fold, recall or waygate relics (players' powers); a bearer's tempest and dominion work, and
  a bearer with a fatal hourglass cheats death too.

## The Covenant (built in rf447)

A cornerstone rite like necromancy and the fold: you win creatures over in taming trials and they join the relic's
covenant as named spirits that grow with you and die for good. Necromancy takes from the dead, many at once and for a
while; a covenant is won from the living, one or two at a time, for keeps.
- **Trials** (sneak-cast at a creature, 16 blocks): Strength for monsters (below 30% of its health in 30 s; it can't die
  meanwhile), Patience for anything else (stay within 8 blocks and strike nothing for 12 s), Worth for bosses at Mythic
  (below 15% in 60 s, 18-block ring). A trial-marked creature gives in sooner (45% / 6 s / 25%). Losing spurns that kind
  for 60 s and angers a monster.
- **Spirits:** an epithet ("Briar the Zombie"), up to 2 traits from what it was (winged, tidal, burning, venomous,
  fierce, sturdy, swift, warding), bond levels 0-10 (+6% health and attack each; a hit 1, a kill 6), vigour that carries
  between callings and mends 0.4%/s at rest (under 15% it won't come). Power 60/70/80% of what it was (Rare/Fabled/Mythic).
- **Death** is final: its name goes on the panel's Remembered list and half its bond passes to the rest (Inheritance:
  all of it, and the strongest takes a trait). Setting one free passes nothing.
- **Fusion** (Fabled+): two become one, the stronger of each's numbers +10%, both traits (3 max, 4 at Mythic), 75% of
  their bond, a body grafted from both.
- **Mythic** changes the rules: wear a called spirit as a mantle for 30 s (its traits become your effects, venomous
  poisons your blows), and a blow that would kill you kills it instead; bosses can be tried.

## Rite polish: storm clouds, ossuary, dominion, quilted and regrowing folds (built in rf64)

- **Call storm** is a cloud, not a light show: a low dark cloud of smoke puffs over the target (about 2.4 blocks up),
  a light drizzle, the odd flash inside it and a quiet rain sound. Strikes are thin jagged bolts with a small flash
  and a soft crack (VfxPacket STORM_CLOUD and STORM_STRIKE); no vanilla lightning, no thunder, no fires.
- **Ossuary**: every kill a player makes while a necromancy relic is equipped files the remains into that relic's
  ossuary (deduplicated by relic and corpse), whatever made the kill. Raising tops up from the ossuary until the
  thrall count is reached, after any fresh corpses; with nothing fresh and an empty ossuary it says so.
- **Dominate vs puppet.** Puppet is a short hold on anything that isn't a boss. Dominate is attrition: its hits
  apply weakness, and the dominion rite's hit chance climbs from its base at full health to certain at a quarter
  health (`DominionRite.hitChance`, `RiteHandler.hitChance`). A creature taken that way rises mended and serves.
  So the play is "break them, then bind them".
- **Quilted** (Mythic motif, fold relics only, weight 12): every fold of the relic is sewn onto its earlier ones
  instead of taking a cell of its own. Rooms sit side by side east of the cell centre, one room width plus a
  shared wall apart (`RealmGrid.anchor(cell, slot, spec)`, up to `maxSlots`), and the shared wall from the floor
  to under the roof is taken out (`RealmLayout.seam`). Unfolding one room clears only it and closes the walls of
  the rooms left; folding into a gap reopens both sides. Each room keeps its own threshold.
- **Regrow** (rite param `regrow`, 1 by default): a moved space grows back into the world bottom up over three
  seconds, a second after it's taken, never over anything put there since and never over the threshold (which
  then stands at the anchor). Block entities grow back empty: their contents went into the pocket. Unfolding a
  regrown realm closes the pocket and drops its containers' contents at the threshold, as a copy realm now does too.
  Realms saved before rf64 load with regrow off, so their spaces still go back.
  Since rf67 only what nature put there regrows: blocks players placed (`realm/PlacedBlocks`) move into the pocket
  and leave their spot empty, so a fold can't copy a build. Natural blocks (ore, stone, logs) still copy.
  Since rf317 the marks are saved in each chunk's own data (only the list of built chunks in the dimension's file);
  a built chunk that isn't loaded counts as built throughout. Pistons carry marks; a mark over air drops at save.
  A regrowth under way is saved with the world and carries on after a restart. Beds and anchors in a fold do
  nothing but say there's no night there (the pocket's dimension type would make them explode).

## Fold doorways and the rooms page (built in rf142)

- The threshold is a spot, not a block: the rooms page says where it is, and *Move threshold here* pitches it
  wherever you stand outside the mod's dimensions. Guests come in by crouching beside the owner as they step in.
- From the rooms page you can also step into the room picked (room to room from inside, from anywhere at Mythic)
  and send guests out.
- **Doorways** (Fabled 2, Mythic 4): an ordinary door in the world anchored to a room. Walk through it open and
  you're in the room; a door inside anchored to it leads back out there. Several doorways make a fold a hub
  between doors far apart. Access and the guest limit apply to doorways as to the threshold.

## Nullspace: a cornerstone rite (built in rf445)

Jams approved it from the cornerstone brainstorm (2026-10-19, idea 9): the space around you, made yours. Like the fold
and necromancy it's a rite with something you collect, a panel page, entries on other relics that only matter with it,
and a Mythic tier that changes its rules. Code: `core.rite.NullspaceRite`, `core.nullspace`, `nullspace.NullspaceService`.

- **The field (Rare).** The `null_field` delivery (Rare, a toggle with Mana upkeep) raises a field 4-6.75 blocks round
  your chest (+1 alone, x1.4 `vast`). Anything coming at you inside it keeps less of its approach the deeper it is (at
  the inner edge, 1.25 blocks, it keeps 15/10/5% a tick by tier, and nothing past it), so shots slow to a crawl and hang
  in the air short of you until the field drops, then fall. Only the part of a motion that points at you is touched:
  things going past or away move freely. Creatures wade (their speed and motion are cut the same way) and are nudged
  back out at the inner edge; players you may fight get Slowness instead. Blows struck from inside it land 20/30/40%
  weaker.
- **Poise.** The longer the field holds without a blow of 2 or more getting through, the cheaper it gets: up to 60% off
  its upkeep after 20 s (70% after 14 s alone). A blow resets it, with a shiver if it was well poised.
- **The Hush (what you collect).** Every kind of thing the field brings to a stop (each shot held, each creature pressed
  to the inner edge, counted once per raising) is remembered on the relic: up to 6/9/12 kinds (+3 alone). A kind stopped
  12 times is **known**: held harder (its kept share squared), its blows blunted half as much again, and its shots sent
  straight back at whoever loosed them, now yours. Once the Hush is full a new kind isn't learnt until you forget one on
  the panel, so what your field knows is your choice.
- **Tuning (the panel, G).** Field state and poise; let allies through, let your shots out, let items through, send known
  shots back (all on by default). With "let my shots out" off, your own shots hang at the field's edge and all fly on
  together when it drops (a banked barrage). The Hush: each kind with its count against 12, known ones in gold, Forget.
- **Points (Fabled).** Sneak-cast sets a point where you aim (6 Mana, field up or not): a pull that draws things in on a
  spiral, or a push that throws them off, as picked on the panel (pull, push, or alternate). 2 stand at once (3 Mythic,
  +1 alone), for 6/8 s (x1.5 alone). Items are pulled too, so a pull point gathers loot.
- **Erasure (Mythic).** Set a pull and a push within 3 blocks of each other and they fuse into an erasure for 4 s: it
  pulls, unmakes any shot that reaches its heart, and gnaws creatures there with the relic's payloads. And the field's
  edge shuts known creatures out entirely (bosses excepted).
- **Companion entries.** Payload `gravity_point` (a small gravity well; it binds the rite, so on any relic its hits
  open points on what they strike: 15-25% chance, +10% alone, 3 s, rests 3 s; pull only below Fabled, then push or
  alternate per the panel; Mythic hits can fuse too). Motif `refraction` (rite:nullspace relics only): your own shots
  bend round your points, towards a pull or erasure and away from a push, keeping their speed. Modifier `vast`: the
  field 40% wider, points a quarter wider.
- Bearers never cast the field (`RiteRuntime.PLAYER_ONLY`); a bearer's gravity_point hits still open points.

## Hemomancy (built in rf454)

A cornerstone rite like necromancy and the fold (Jams approved the pitch 2026-10-19; brainstorm in project files
`relic-powers/cornerstone-rites-ideas.md`, idea 5). You spend blood instead of Mana. Not playtested.

- **The rite** (`core.rite.HemomancyRite`, numbers `core.hemo.HemoSpec`, runtime `hemo.Hemomancy` and `hemo.BloodPools`),
  from Rare. Two shapes:
  - *Bloodshaping* (delivery `bloodshaping`, Rare, tags `rite_cast`, `blood_rite`, `rite:hemomancy`): casting is the
    rite. Your blood takes the form picked on the panel page: **Lash** (a whip 7 blocks along your aim, everything in
    the line struck for 0.9 of a hit and hauled toward you), **Lance** (24 blocks, the first creature 1.25 of a hit,
    two more behind it 0.7 of that), and from Fabled **Shards** (five darts in a 48 degree fan, a third of a hit each)
    and **Ward** (absorption worth 1.5x the blood paid for 10 s; it bursts on the next creature that strikes you).
  - *By affinity* on any other relic (blood leans 1, beside dominion and necromancy; trigger kill): that relic only pays in blood and
    keeps a reservoir.
- **Paying.** Instant casts (and charged releases) of a hemomancy relic cost 0.5 health per Mana (0.375 alone),
  taken from blood pools within 2.5 blocks first, then the reservoir (the attuned blood first), then your health,
  never under one heart. Health you pay spills half onto the ground at your feet.
- **Pools.** Anything that bleeds and is hurt within 32 blocks of a player with a hemomancy relic equipped spills
  half the damage (up to 5) as a pool under it; pools merge within 1.2 blocks (up to 12), take the colour of the
  bigger blood, and dry up 60 s after they were last fed. Standing in one drinks 1 a second into the reservoir.
  The undead, golems, blazes, slimes, vexes and armour stands don't bleed. Drawn with the physical liquid pools
  (`client.vfx.Liquids#pool`, VfxPacket `BLOOD_POOL`); in memory only.
- **The reservoir** (on the relic stack, `RelicBlood`, `core.hemo.Reservoir`): 10/15/20 health at Rare/Fabled/Mythic
  (x1.5 alone). Every kill a player makes while one is equipped pours 25-37% of the dead's max health (1 to 8) into
  the first with room, whatever made the kill (like the ossuary). The **reservoir page** (G, `core.hemo.HemoPanel`)
  shows the blood held by type, picks which blood to spend first and which form a cast takes.
- **Blood types** (`core.hemo.BloodType`), each a rider on the forms when it's what the cast spent: Red (heals you
  15% of what it deals), Blight (half the blow jumps to the nearest creature within 4), Facsimile (the form turns
  into another of yours and hits 20% harder), Ender (drags the struck to you), Nether (sets them on fire), Brine
  (Slowness II 3 s). A creature's blood comes from what it is and where: Facsimiles, Blight kin, the End's, the
  Nether's (or fire-immune), sea creatures', else red.
- **Fabled:** the four forms and the **blood grip**: sneak-cast while looking at a creature that bleeds (16 blocks)
  roots and stuns it 2-2.5 s (+1 alone; bosses 0.5 s).
- **Mythic changes the rules.** *Sovereign*: every other relic in your core that is short of Mana pays the rest in
  blood at the hemomancy relic's rate. *Blood Moon* (panel button, the reservoir at least three quarters full, takes
  all of it): 20-28 s (+6 alone) of a blood-red sky over 48 blocks (Second Sky's painting, in blood); everything
  there bleeds twice as much, your blood casts are free and hit 25% harder while you stay inside it, and pools you
  stand in mend you 1 a second. It rests 180 s after; dying, leaving or logging out ends it early but still rests.
- **Companions.** Payload `exsanguinate` (any relic): the hit draws 25% of the relic's damage as blood into your
  reservoir, else half of it heals you; the wound spills a pool. Motif `crimson_tide` (relics with damage): a kill
  bursts, striking within 3 blocks for half a hit, swallowing nearby pools for up to double. Modifier `clotting`
  (bloodshaping only): 60% of the health its casts take heals back over 8 s. Primitives `exsanguinate` and
  `blood_burst`.
- **Bearers** with a bloodshaping relic throw a plain lance and pay nothing.

## Portals (built in rf67)

A gate is drawn as an upright oval (`WorldFx.portal`), not particles: a swirling well of the element (two spiral
layers turning against each other, deep colour at the heart, rim colour at the edge), a bright rippling rim and a
soft glow, with a flare as it opens and a pinch as it shuts. The server repeats the packet to hold it open; the
same spot renews one portal and eases its size, so a waygate is a thin slit until its twin opens, then widens.

## Server config (built in rf295)

Per world, `serverconfig/relicforge-server.toml` (config.ServerConfig), for dedicated-server admins:
Backrooms accidental entry on/off and its four chances (noclip, void, drag on kill, drag on grab),
the Annex on/off, the share of natural Facsimile spawns kept, and a multiplier on relic bearers.
Game rules and datapacks cover the rest; HANDOFF.md's "For server admins" lists all three.
Curios and Better Combat are optional dependencies; Forge 47.4 or newer is required.

## Datapacks (built)

Every axis entry lives in JSON. The mod ships its whole pool as its own datapack
(`data/relicforge/relicforge/...`, written from DefaultAxisPool by ExportShippedData; a unit test
fails if the two ever differ). data.AxisDataLoader loads all packs on every (re)load and sends
the files to clients, who rebuild the same pool; a pack that leaves no deliveries, payloads or
elements is refused and the previous pool kept. Errors (bad JSON, malformed effect ids) are
logged and that file skipped.

**Layout.** `data/<namespace>/relicforge/<axis>/<name>.json`, axis one of `delivery`, `payload`,
`motif`, `modifier`, `element`, `form`; plus `data/<namespace>/relicforge/synergies/<name>.json`
(`{"pairs": [{"a": "water", "b": "ice", "score": 2}]}`). An entry's id is its file name, prefixed
`namespace:` outside the relicforge namespace. Override a shipped entry by writing the same path
in your pack; remove one with `{"disabled": true}`.

**Entry fields** (all optional): `weight`, `min_rarity`, `provides`, `requires_any`, `excludes`
(tag lists; see DefaultAxisPool's tag vocabulary), `words` (name fragments), `order` (roll order;
overrides keep the original's), `description` (replaces the generated explanation), and:
- payloads: `effects`, a list of primitives;
- motifs: `rules`, a list of `{"when": "cast" | "hit" | "kill", "if": {...}, "do": [...]}`.
  Conditions: `chance`, `every` (every Nth cast; casts only), `health_below`, `health_above`,
  `still_for` (ticks), and since rf203 the target, caster and world (core.compose.Conditions):
  - `target`: kinds (`undead`, `arthropod`, `illager`, `aquatic`, `boss`, `player`, `animal`,
    `monster`, `golem`, `villager`, `flying`, `ally`, `baby`, `large`, `small`), states (below),
    `behind` (you stand at its back), `unaware` (a mob not hunting you), an entity id or `#tag`;
  - `self`: states, `burning`, `frozen`, `wet`, `in_water`, `underwater`, `in_lava`, `airborne`,
    `sneaking`, `sprinting`, `mounted`, `gliding`, `blocking`, `full_health`, `invisible`, `glowing`;
  - `world`: `day`, `dusk`, `night`, `dawn`, `clear`, `rain`, `snow`, `thunder`, `full_moon`,
    `new_moon`, `open_sky`, `underground`; `biome` (id or `#tag`), `dimension` (id);
  - numbers: `target_health_below` / `_above`, `target_stacks` (the relic's own, at least),
    `distance_below` / `_above`, `light_below` / `_above`, `y_below` / `_above`;
  - effects: `target_effect`, `self_effect` (status effect ids).
  Word conditions take a word or a list: any plain word holds, and a word with a leading `!` must
  not (`"target": ["undead", "!boss"]`). Keys all hold together. A rule that asks about the target
  needs one: the creature hit, killed or stacked; for a cast, the creature aimed at (a mob caster's
  own target). Unknown keys and words are refused at load with the reason, like any other typo.
  Cost rules (`cost_to_health`) can't have conditions.

Built-in deliveries, modifiers and older payloads and motifs keep their behaviour in code (found
by id); a pack can still reweight, retag, rename or disable them.

**Effect primitives** (core.compose.Primitives; runtime in cast.EffectPrimitives):
`damage` [share], `mob_effect` [effect, seconds, amplifier, target], `knockback` / `pull` /
`launch` [strength], `ignite` [seconds], `heal` [share, target], `ward` [share, seconds, target],
`cleanse` [target], `drain` / `restore` [resource, share], `root` / `fear` / `confuse` / `disarm`
/ `time_slow` / `puppet` / `mark` [seconds], `vulnerable` / `shred` [seconds, amplifier],
`gravity_well` [radius, seconds, strength], `swap`, `area` [radius, effects], `self_damage`
[share]. Motif actions: `power` [multiplier], `hit_power` [multiplier], `crescendo` [per, max,
window], `cost_to_health` [share], `refund` [share], `cycle_element`, `afterimage` [delay, power],
`rewind` [delay]. World primitives (rf204): `summon` [entity, count, seconds, target, taunt] (any
entity type; creatures are the caster's for seconds: they follow, fight its foes, never it or its
allies, drop nothing, fade after; at most 8 per caster; no players or bosses), `set_block` [block,
shape, radius, width, height, replace, seconds, target] (block `element` / `crystal` / any id; shape
`spot`, `pillar`, `wall`, `floor`, `ring`, `dome` (core.compose.BlockShapes); replace `air` (default),
`water`, `lava`, `fluid` or block ids / `#tags`; lent to the world through effect.LentBlocks: breaking,
blasting or popping one drops nothing and gives the old block back, pistons won't move one; changing
real ground needs build rights (mobs: mobGriefing)), `attribute` [attribute, amount, operation
(`add` / `multiply` / `multiply_total`), seconds, target] (transient, one modifier per relic and
attribute, so recasting refreshes), `teleport` [to: `point` / `target` / `behind`], `recall`
[seconds] (first firing anchors, next returns). Damage rules and links (rf209, core.compose.DamageRules,
effect.DamageLinks): `resist` [damage, share, seconds, target] (damage words: `any`, `fire`, `freezing`,
`lightning`, `explosion`, `fall`, `projectile`, `magic`, `wither`, `drowning`, `melee`, `relic`, the mod's damage
types, damage type ids or `#tags`; share 1 is immunity (the blow is cancelled), a negative share a weakness, down
to -1; resistances multiply, weaknesses add, at most double; never touches void or /kill damage; a resistance
only lands on you and allies, a weakness only on what you may harm), `guard` [share, seconds, target] (you take
share of your allies' blows within 24 blocks; never enough to kill you), `link` [mode, share, seconds, target]
(`split`: share of your blows lands on the linked creature, at most 90% in all, an ally never dies of it;
`echo`: a blow on one of your echo-linked creatures lands, by share, on each of the others within 32 blocks;
moved blows are never moved again). None of these are saved. The sky (rf218, core.compose.SkyRules,
effect.SkyWorks): `weather` [to, seconds] (`clear`, `rain` or `thunder` over the Overworld for seconds, default 120,
at most 600; then the weather from before comes back with what was left of its timer), `time` [to | hours, seconds]
(the sun sweeps over 3 s to `dawn`, `noon`, `dusk` or `midnight`, or on by hours; with seconds (at most 300) it holds
there and sweeps back to exactly where the day would be, without them the day runs on from there, always forward).
Players only (a relic-bearing mob never touches the sky), one weather and one time call at a time (a newer one takes
over), and anything else that changes the sky meanwhile (a command, a night slept through) wins. Game rule
`relicforgeSkyPowers` (default true; a dedicated server sets it false once on first start, rf245) turns both off. After a call no relic may call weather again for 300 s or move the sun for 1200 s (operators may). Give them `"target": "self"` to call the sky as the power is
cast, hit or miss. Items (rf220, core.compose.ItemRules, effect.ItemWorks; players only, never a relic-bearing
mob): `steal` [mode, chance] (`held`: what the creature hit holds, a player's only where you may fight them;
`pickpocket`: its loot as if it had died, once per creature ever; never bosses; target `target`), `transmute`
[into | smelt, radius, hand] (items lying within radius (at most 8) of where it strikes, a tick later so a kill's
drops count, and your offhand with `hand`; `into` maps item ids or `#tags` to item ids, `smelt: true` gives what a
furnace would; counts stay; lent and conjured things never turn), `enchant` [enchantment, level (1-5), seconds (at
most 300), slot `hand` / `armor`] (target `self`; lent where the item can take it and nothing it has clashes, never
lowering what it had; the item can't keep it: tossed, stored, dropped on death, at an anvil or grindstone, or on
logging out it comes off; its tooltip shows the time left), `repair` [share, slot `hand` / `armor` / `all`, target
`self` / `allies`] (at least a point, never past whole), `give` [item, count (at most 16)] (target `self`; real items
into your inventory, at your feet when it's full). Mob control and shapes (rf223, core.compose.MobRules, effect.Allegiance, effect.Guises; never
bosses): `taunt` [seconds (at most 30)] (the mob hit comes for the caster and won't be drawn off; lets go past 32
blocks; wrap it in `area` for a war cry), `pacify` [seconds (at most 120)] (the mob hit won't go after the caster or
their allies, pets and thralls; striking it ends the peace), `tame` [chance] (a tameable animal or horse hit is the
caster's), `shape` [entity, seconds (at most 600), ignored_by] (target `self`, players only: others see a stand-in of
the creature walking, turning and flinching with them, Truesight sees through it; creatures of its kind, or the ids
and `#tags` listed in ignored_by, leave them be until they strike one; the body, reach and hitbox stay theirs, so a
payload gives a shape its gifts alongside; dying, changing dimension or logging out ends it). Inputs (rf236, core.cast.PressRules, cast.Presses): any of a
payload's own effects may carry `input` (`tap`, `hold`, `sneak`) or `step` (1 to 3) and then fires only on that
press or that step (untagged effects fire on every press; the hit's damage can't be gated; nested and motif-rule
effects can't carry gates). A relic with a hold effect times each instant press: let go within 0.4 s for a tap, hold
it for a hold (it goes off on letting go, or by itself at 2 s; a click and gathering sparks say the hold took); an
overcharged release counts as a hold past 0.4 s. A sneak move binds sneak-cast below rite actions and the secondary.
A relic with step effects is a kit: each instant press within 2.5 s of the last is the next step (after the last, the
first); only the first step pays, steps come 0.4 s apart, and the full cooldown starts after the last step or when
the window lapses (less the time since the last step). `aim` [range (4 to 64), window (at most 10)] makes the relic
aim then confirm: the first press (affordable, nothing paid) marks the block looked at, telegraphed as a ring every
half second; a second press within window pays and brings the power down there on everything within its radius;
sneak-cast lets the mark go. Mobs press too (rf260, core.bearer.BearerRules): a kit fires its steps 0.6 s apart, a relic with a sneak move uses it about a third of the time and one with a hold holds about two thirds of the rest (the wind-up is the hold), and an aimed relic marks the spot its target stands on, telegraphed by rings that quicken, and the power falls there 1.5 s later, so a player can step out of it. Finishers (rf260): a kit's last step, or a hold let go, is a finisher, and motif rules on `"when": "finisher"` go off with it (a cast's own moment, so allowed on actives); a payload with a kit or a hold provides the `finisher` tag that finisher motifs require. Modifiers with rules (rf243): a modifier entry may carry `"rules"` exactly like a motif's, run on its relic's casts, hits,
crits, kills and stacks (not on being struck, blocking and the rest, which are reactive relics' work). Forms as data (rf242, core.conjure.FormSpec): a form entry may carry a `"settings"` block: `"like"` names the built-in
form it is made like (its item, model, handling and the delivery it needs), `"trick"` gives a melee weapon another
weapon's trick (flurry, cleave, shockwave, combo, backstab, rift, draw_cut, thrust, reap, crush, brace or none), and
damage, speed, reach, share, lifetime and charges set its own numbers (growing with rarity at most). A form the mod
doesn't know by id must have one. rf252: it may also name its own `"model"` (an item model under `item/conjured_form/`; by default `relicforge:item/conjured_form/<id>`), `"sound"` (played when its trick goes off, it is thrown or it springs) and, thrown, `"spin"` (none, tumble or flat); a trap may take a trick of its own (hobble or jaws), and kusarigama and sai bring two new weapon tricks (hook, pin). Triggers as data (rf241, core.role.TriggerSpec): a trigger entry may carry a `"settings"` block saying what sets its
reactive relic off: `"on"` a happening (struck, low_health, kill, block, landing, sprint_start, element_hit, hit for
your own melee blows, interval for a pulse), `"aim"` (source, self, ahead or victim), `"cooldown"` in seconds,
`"health"`, `"fall"` or `"every"` for the happenings that take a number, and an `"if"` of rule conditions (chance,
target, world, self and the rest; "the target" is who struck you or what you hit or killed). A trigger the mod
doesn't know by id must have one. Delivery settings (rf240, core.cast.DeliverySpec): a delivery entry may carry a `"settings"` block naming its shape
(ray, beam, chain, cone, area, around, arc, touch, dash, blink, self, trap, wall or sentinel) and its numbers: range
and radius in blocks, cooldown in seconds, cost as a multiple of the usual, targets (more creatures), angle (of a cone
or arc, degrees), hop (how far a chain jumps) and look (ring, rain or eruption, how an area is drawn). What's left out
comes from its tags as before; modifiers change the numbers afterwards. Numbers may grow with rarity (per_tier), never
with level. rf257: looks also breath (cone), nova and thorns (around or area), rail (ray), searing (beam), rift
(blink) and meteor (area: a stone falls and the hit waits 0.8 s for it); a look on the wrong shape is refused. A cone's
or arc's width and a chain's jump are profile numbers (CastProfile.angle, hop), so tweaks, affixes and sets can change
them with the stats `angle` and `hop`; shots take `pierce`, `bounces` and `fragments` the same way. Shot fields (rf257):
`drop` (blocks above the aim point a volley falls from), `trip` (a clinging shot bursts when a creature comes within it,
after half a second), `carom` (force gained per glance). Numbers that grow (rf239, core.compose.Scaling): any number an effect takes, in a payload, a motif's rule, a boon, a
trigger or nested in an area, may be written `{"base": n, "per_tier": n, "per_level": n, "min": n, "max": n}`; it is
base + per_tier x tier (Common 0 to Mythic 4) + per_level x (caster level - 1), held between min and max (a creature
counts as level 1). It is worked out where effects are applied (EffectPrimitives.apply, the relic's rules in
EffectProfile, the hit's damage share, resource spends) and anything else reads its base. The loader checks it at
the far corners (Common and Mythic, level 1 and 60) against the primitive's own limits; tooltips show it at the
relic's rarity and the holder's level, with a line saying what grows every 10 levels. Resources beside Mana and Stamina (rf238,
core.resource, cast.Resources): an entry in the `resource` folder carries a `resource` block [name, color, max (1 to
1000), start, regen (per second; below 0 it fades), delay (seconds still before regen or fading), gain {hit, kill,
struck, cast}, overheat (seconds), keep (through death), per_relic (each relic its own)]; it is never rolled, and
counts for a player only while a relic in their core names it (then it regens, gains, and shows as a strip over the
bars, pips for ten or fewer whole points; a relic's own only while it's picked). `spend` [resource, amount, all,
power_per] (a payload's own effect, so it takes gates) is checked before the relic's cost and taken after it; without
enough the relic doesn't go off; with all it takes everything held (at least amount) and each point makes the cast
power_per stronger, at most 3 times. `gain` [resource, amount] always goes to the caster (once on `self`, each
creature hit on `target`, or in a motif rule). The conditions `resource_above` / `resource_below` take
{"rage": 50}. A resource that reaches its most with overheat locks every relic that uses it while it vents evenly to
nothing. Mobs cast free and gain nothing. Shipped: rage (fades, fills on blows), heat (overheats), souls (one a kill),
charges (per relic, 3, one back every 5 s, kept), and since rf260 combo points (5, one a blow, fading after 6 s) and
arcane charge (4, one a cast, fading after 8 s); each resource has at least two relics that spend or read it. A set piece's cooldown floor now holds after tweaks too. Healing over time and coming back (rf226, core.compose.MendRules,
effect.Mending, effect.Revival): `mend` [share (at most 3), seconds (1 to 30), interrupt] (target `target`, `self`
or `allies`: share of the relic's damage heals back evenly once a second; with interrupt any hurt ends what's left;
one mend per relic on each creature, a recast starts it over), `undying` [seconds (at most 60), health (share of
their most)] (target `target`, `self` or `allies`: the next killing blow within seconds leaves them on health
instead, once, with a second's grace; not in a duel, nor against the void or /kill), `revive` [radius (at most 8),
window (at most 300), health] (target `point` or `self`, players only: a player who fell within radius and window
seconds and is still on the death screen respawns at the spot, or beside the reviver if the spot is lava, void or
solid; their drops stay where they fell; souls rise over each spot while it waits; never in hardcore). Senses and illusions
(rf225, core.compose.IllusionRules, effect.Illusions; players only): `reveal` [what `creatures` / `monsters` /
`players` / `ores` / `blocks`, radius (at most 48, or 16 for ores and blocks), seconds (at most 60), blocks (ids and
`#tags`, with `blocks` only)] (target `self`; outlines through walls only the caster sees, beside ore and life sense:
creatures red, green or white, ores in their own colours, listed blocks in the relic's), `scry` [seconds (at most
15)] (the caster's view goes into the creature hit, spider and enderman eyes included; they stand still and can't
strike or use meanwhile; sneaking, being hurt, its death or 96 blocks between them ends it), `decoy` [seconds (at
most 30), radius (at most 16), hits (1 to 5), count (1 to 4)] (target `self` or `point`: a double of the caster, in their skin, name
and gear, stands there, or with count a ring of them 2.5 blocks out, each holding the creatures nearest it; mobs within radius hunting the caster, and monsters hunting no one, are held on it as a
taunt holds them; hits blows from a creature or a shot break it, nothing else harms it; five at a time; Truesight
doesn't see it), `images` [count (1 to 5), seconds (at most 60)] (target `self`: copies of the caster circle them,
drawn to everyone; each blow from a creature or a shot has count in count + 1 odds of breaking the nearest image
instead). `target` is `target` (default), `self`, `allies` or `point`. Shares are of the
relic's damage; seconds shrink to 40% on channel and toggle pulses. Unknown types load but do
nothing, so newer packs still load on older versions.

Example payload (`data/mypack/relicforge/payload/hex.json`):

    {"weight": 4, "provides": ["debuff"], "excludes": ["self_only"],
     "effects": [{"type": "vulnerable", "seconds": 5}, {"type": "damage", "share": 0.4}]}

Example motif (`data/mypack/relicforge/motif/harvest.json`):

    {"weight": 5, "words": ["of the Harvest"],
     "rules": [{"when": "kill", "if": {"chance": 0.5}, "do": [{"type": "refund", "share": 1}]}]}

**Elements as data** (rf206, core.element.ElementBook / ElementSpec). An element file may carry an
`element` block; a datapack element names one of the thirteen built-in elements as its `like` (default
`force`) and borrows from it everything it doesn't set: motion, leanings (rites, calamities, tenets,
signature parts, flight style and wings, veil form, duel arena, kinesis material, blight spread, boon
rider), its walls' stone, its stat (a `psychic_power` stat strengthens every element like psychic), and
any look or sound it leaves out. It shows as itself: `name`, `color` (#RRGGBB), `damage_type` (one of
the mod's: slashing, scalding, cold, piercing, corrosive, psychic, shock, hemorrhage, void, kinetic,
spatial, necrotic, verdant; resistance follows the damage type), `particle` (a vanilla plain particle
for its sparks), `look` {`body`, `debris`, `accent`, `decal`} (mod particles: droplet, flame, ember,
frost, shard, rock, bubble, arc, glyph, rift, splatter, ripple, crack, puff, leaf, wisp, spark,
twinkle), `cast_sound` / `impact_sound` (sound ids), `stack_prefix` / `stack_noun` (its marks: "Gusting
Windburn"). Code that leans on an element asks `ElementBook.base(id)`; code that shows one asks the
book. Typos are load errors.

rf255 gave a data element an identity of its own beyond looks:
- `hit`: `{"effects": [...], "every": seconds, "cue": name}`. Its effects land on every creature a power of
  it strikes (depth 0, not when the target shrugged the hit off), then that creature is spared them for
  `every` seconds (default 4, at most 60), so beams and auras don't hold it forever (cast.ElementHits).
  Effects are target primitives only: mob_effect, knockback, pull, launch, ignite, root, fear, confuse,
  disarm, stun, vulnerable, mark, shred, time_slow. `cue` is how it shows (client.vfx.ElementHitFx):
  gust, peal, shrapnel, flare or shroud; none is a burst of its own particles. The explanation says what
  it does and for how long a creature is spared.
- `rider`: held effects (attribute, resist, mob_effect, `"target": "self"`) a passive relic of it keeps up
  on its wearer, renewed each second like a data boon's (role.ElementRiders). It replaces its like's
  rider; an element without one rides as its like.
- Five more damage types, any element may name: gale, sonic, rending, radiant, umbral. Each has death
  messages and is resisted by its like's resistance (gale as force, sonic psychic, rending earth, radiant
  fire, umbral void).

The mod ships five elements this way, at weight 6 (wind) or 5, a little rarer than the thirteen. Each has
synergy pairs, a demo relic, a demo passive with its rider (shadow has none), and lang names. They roll on
artifacts and essences and sit on the guide's element wheel. A second guide page, "elements that do more",
shows each hit.

| Element | Like | Damage | Hit (spared) | Rider |
|---|---|---|---|---|
| wind | force | gale | launch 0.6 (4 s), gust | Jump Boost I |
| sound | psychic | sonic | stun 0.75 s (6 s), peal | 25% less explosion and sonic damage |
| metal | earth | rending | shred 25% armour 4 s (5 s), shrapnel | +2 armour |
| radiance | fire | radiant | glowing 6 s, vulnerable 25% 2 s (6 s), flare | Night Vision |
| shadow | void | umbral | weakness 4 s, darkness 3 s (6 s), shroud | none (rides as void) |

Bearers and drops: the phantom leans wind, the warden sound and the piglin brute metal. Facsimile wings lean
wind, and the shove rune takes wind. Example (`data/mypack/relicforge/element/light.json`):

    {"weight": 10, "provides": ["element:mypack:light"], "words": ["Radiant", "Dawnlit"],
     "element": {"like": "psychic", "name": "Light", "color": "#FFF6C8", "damage_type": "scalding",
                 "look": {"body": "twinkle", "decal": "ripple"}, "stack_prefix": "Blinding", "stack_noun": "Glare"}}

**Tweaks** (rf213, core.compose.RelicTweaks). Any entry may carry `tweaks`, a list of number changes to the
relic it's on: `{"stat": "cooldown", "multiply": 1.5}` or `{"stat": "targets", "add": 1}` (stats: cost,
cooldown, damage, range, radius, targets, stack_duration, stacks_per_hit, threshold, trigger_cooldown,
trigger_cost, boon_magnitude, reserve; adds before multiplies; multiply never negative). Every profile
applies them and the explanation lists them ("Its cooldown is 50% higher."), so a modifier can be nothing but
tweaks. Built-in modifiers keep their own code. The mod ships `overcharged`, `featherweight` and `broadened`
this way. Example (`data/mypack/relicforge/modifier/scatter.json`):

    {"weight": 3, "requires_any": ["projectile"],
     "tweaks": [{"stat": "targets", "add": 1}, {"stat": "damage", "multiply": 0.75}]}

**Boons as data** (rf213, core.role.DataBoons, role.DataBoonService). A boon file (axis `boon`, provides
`boon` and `boon:<group>`, plus `physical_boon` to be paid in Stamina) with `effects` or `rules` is a whole
boon, always on while its passive relic is in the Spatial Core:
- `effects` it keeps up on `self` or `allies`: `attribute`, `resist` and `mob_effect` only, renewed every
  second without particles or sounds, gone two seconds after the relic comes off;
- `rules` on `"interval"` only (`"if": {"seconds": N}`), with any primitive; struck, block, landing and the
  other reactive triggers stay with reactive relics;
- `"scales": ["amount"]` on an effect or rule action names the numbers that grow with the boon's magnitude;
- an optional `boon` block: `group` (movement, senses, work, stance), `physical`, `cost` (share of the pool held
  back at Common, 0 to 0.4, default 0.1; rarer relics hold back less), `base`, `per_tier`, `cap` (magnitude,
  default 1 growing 0.25 a rank to 2).
The mod ships `stoneskin`, `sanctuary` and `regrowth` this way. Example (`data/mypack/relicforge/boon/owl_eyes.json`):

    {"weight": 3, "provides": ["boon", "boon:senses"], "words": ["Owl"],
     "effects": [{"type": "mob_effect", "effect": "minecraft:night_vision", "target": "self"}],
     "rules": [{"when": "interval", "if": {"seconds": 8}, "do": [{"type": "cleanse", "target": "self"}]}]}

## Relic bearers (built)

Any mob can carry relics and use them the way a player does.

- Casters: a firing's caster is any living creature (`CastContext.caster()`); `ctx.player()` is
  the player or null. `cast.Casters` holds what differs: players pay from the Spatial Core,
  bearers from their own small pool; a mob's area effects spare other monsters (unless they are
  fighting each other), its team and its owner.
- `bearer.RelicBearer` (capability on every `Mob`): up to three relic stacks, Mana 100 (4/s),
  Stamina 100 (8/s), a cooldown per relic, the spawn roll flag, the elite flag, and the live
  wind-up, channel, toggle and conjured weapon. Relics, resources and cooldowns are saved.
- Spawning (`data/<ns>/relicforge_bearers/*.json`, merged in load order, `"replace": true` to take
  over; format in `core.bearer.BearerConfig`): once per mob, on its first spawn. Chance =
  base 4% x difficulty (easy 0.5, normal 1, hard 1.6) x (1 + local difficulty) x (1 + 0.25 per
  1000 blocks from spawn, up to +2) x (1 + 0.08 per 16 blocks below sea level) x entity and
  dimension multipliers, capped at 40%. Never on Peaceful, never from spawners. Bosses, the
  warden, slimes, silverfish, endermites and vexes never carry; raiders, piglin brutes and
  wither skeletons are 1.5x; the Nether 1.4x, the End 1.8x.
- Loadout: rarity from the drop strength curve with distance counting as extra toughness;
  one relic, or an elite (10%): two or three, a rank up (never past Rare), a level or two up,
  named "<Mob>, Bearer of <relic>". Relics the mob can't use are re-rolled (no touch or blades
  for a mob without a melee attack). Affinities as for drops (a blaze leans fire bolts).
- The casting goal (`CastRelicGoal`, priority 1) weighs relics every 5 ticks
  (`BearerRules.choose`): close powers when close, ranged ones with line of sight at range, gap
  closers (blink, dash) from afar, placed ones (walls, traps, sentinels) in range, toggles when
  the fight is near, heals and wards when below half health. At least 1.5 s between casts.
- The telegraph: the mob stops, faces its target and gathers its relic's light for 0.7 to 1.5 s
  (longer for higher rarity) with a rising evoker sound. A hit for 15% of its max health breaks
  it (smoke, half the cooldown spent).
- Mobs cast at 45/60/80% power (easy/normal/hard), wait 1.8x the cooldown, and pay 60% of the
  cost. Beams are held up to 3 s; toggles switch off after 5 s without a fight. Aim leads a
  moving target; ground effects aim at the feet; lobbed things aim a little high.
- Conjuring, mob style (`BearerArms`): blades, axes, hammers, spears, gauntlets and shields go
  into the mob's hand for their lifetime (its blows deliver the relic); bows and throwables are
  loosed at once; traps are set at the target's feet; structures rise in front of it.
- The tell: watchers see motes in the relic's colours drift off a bearer (more for elites).
- Drops: when a player kills a bearer, its first relic drops 85% of the time, any others 35%.
- Control effects on players are short (fear, confusion 3 s; puppet 2 s; root, time slow and
  disarm 2.5 s) and player-shaped: fear shoves you back and won't let you step forward, with a
  heartbeat and a shaking view; confusion swaps left and right; a puppet's strings take your
  movement keys and pull you towards its master.
- Debug: `/relicforge bearer [rarity]` arms the mob you're looking at, `/relicforge bearer held`
  gives it a copy of your held relic, `/relicforge bearer clear` takes them away.

## The Facsimile (built)

Something trying to be a person and getting it wrong. Its body is rolled from parts the way a
relic is rolled from axes, so no two match.

- Parts are datapack files under `data/<ns>/relicforge/facsimile/<slot>/<id>.json`, loaded and
  synced with the relic axes. Slots: plan, torso, head, arm, leg, growth, skin, gait, quirk.
  Format in `core.facsimile.BodyJson`: weight, provides / requires_any / excludes tags (as for
  axes), stats, relic affinity, and geometry as cubes on a small bone tree in pixels (Y up, the
  body facing -Z, left on -X; limbs are written for the left side and mirrored). Sockets say
  where other parts attach; growth sockets point out of the surface.
- The mod's own parts and the texture atlas come from `tools/gen_facsimile.py` (which also writes
  `core.facsimile.FacsimileAtlas`). 6 plans (upright, hunched, crawler, dragger, stacked,
  centipede), 6 torsos, 10 heads (blank, many eyes, vertical mouth, backwards, upside down, long
  neck, a hand for a head, a grin, a mask, a slack jaw), 6 arms, 9 legs (rf138: human, backward knee, stilts, hand feet, stumps, turned feet, tiptoe,
  flayed, spindle; every leg has a knee or hock, a calf and toes), 8 growths (eye
  clusters, mouths, extra hands, bone spurs, teeth, antlers, a face on the body, an eye stalk, a
  brood sac, a spit gland; plus blade and grasping arms and a lamprey head),
  6 skins (waxy, mannequin, flayed, mottled, wallpaper, ashen), 6 gaits, 6 quirks.
  A head that's on wrong (backwards, upside down) keeps an upright `head` bone sat on the neck and
  hangs its turned-round face on a child `face` bone, so it looks and nods the right way and stays on
  a stretched neck. (Turning the head bone itself flipped its look axes and let its pivot ride the
  neck's stretch: an upside-down head floated up to 5 px clear and turned away from you.)
  `HeadMountTest` checks every head sits on its neck and turns like a plain one.
  Three more heads (13 in all):
  - **split**: cut down the middle, its two halves hinged apart at the neck with a dark gullet between
    them, teeth along both cut edges and a tongue lolling out; the halves part wider as its jaws work
    (roles `split_l`/`split_r`). Each half carries its half of the face.
  - **rent**: cut on the slant from one lower corner to the opposite upper one, in pixel steps; the
    top lifts away on a hinge at the high end (role `hinge`), gums along both sides of the cut, an eye
    on each piece, and jagged teeth spilling out of the cut every which way.
  - **borrowed**: a person's head and hat layer, cube for cube, wearing the face of a player: whoever
    it hunts, or else the nearest player within 24 blocks; it keeps a face until it hunts someone else
    (synced as `FACE`, saved). Taking a face is a wet crack and then, a little wrong, your own hurt sound.
    The renderer draws its `player_head`/`player_hat` cubes with that player's skin
    (`FacsimileFaceLayer`); until it has one the head is bare skin and the hat isn't drawn.
- Rolling (`BodyGenerator`): plan, torso, head, then arms and legs if the plan uses them (25%
  of bodies have a mismatched right limb), 0 to 3 growths on free sockets, skin, gait, one quirk
  and sometimes a second. Bone lengths stretch a little per body; overall scale 0.92 to 1.12.
- Assembly (`BodyAssembly`) builds the rest pose, stands it on its lowest point and measures it:
  the server sizes the hitbox from it, the client draws it. Stats add up from the parts
  (`BodyStats`): it's a mini-boss, about a vindicator: base 44 health, 0.24 speed, 6 attack, 2
  armour; a bloated torso is tougher and slower, stilts faster, swollen arms hit harder. Health
  goes with size squared, so a brood's half-size spawn is frail.
- It always carries relics, leaning the way its body does: eyes towards beams and psychic,
  mouths towards drains and blood, hands towards touch, bone towards spikes.
- Animation is procedural (`BodyAnimator`): stuttering gaits snap between poses and hold some a
  beat too long; gliders move without their legs keeping up; an offbeat gait swings each arm
  with the leg on the same side; crawlers and centipedes walk on their arms; heads tilt slowly as
  if puzzling over you; fingers and extra hands twitch; jaws hang and work. A rushing biped
  reaches for you; a wind-up flings its arms wide and its head back. Held still by a quirk, it
  doesn't so much as breathe.
- Footing (inverse kinematics, client only; `LimbRig`, `LimbIK`, `BodyPose`): the limbs it walks on
  (legs; arms too for crawlers, draggers and centipedes) are planted in the world and stay put while
  the body moves over them. When the body has carried a limb's home spot about half a leg-length
  away, the limb steps: it lifts, arcs to a foothold a little ahead (found by a downward ray against
  the real blocks, so feet land on steps and ledges) and plants. Limbs step in two alternating
  groups (left/right; diagonal pairs for crawlers); a centipede's steps instead run in a wave up
  its body, tail to head, left and right out of step, with short quick steps so most feet stay
  down. Two-segment limbs are solved exactly with the knee or elbow bending the way the rest pose
  does; three-segment ones (the extra-jointed arm) are solved exactly too, in a zigzag like an
  insect's leg (no iteration, so no flicker); anything longer uses FABRIK; feet stay flat. A foot
  in the air never passes through the ground (it rises over the lip of a step, and between ticks
  keeps to the higher of its two heights). Gaits shape the stepping: stutter teleports feet, glide
  never lifts them (they skate), scuttle takes quick low steps, limp scrapes its bad leg along the
  ground, drag hauls on long arm-pulls, offbeat steps a little wrong every time (too quick, too
  slow, too high). In the air, in water or dying, the feet let go and the animation takes over.
- Sitting on its feet (`BodyFit`): each walking limb votes for a height (where its ankle must be
  against where it is at rest); a gentle plane through the votes across the hips gives the body's
  height, pitch (up to 28 degrees) and roll (up to 18). Then the body moves just enough that every
  planted foot is within reach (no further than 94% of the limb, no closer than it can fold), so a
  body with mismatched legs (a stilt and a stump) sinks onto the short one, leans towards it and
  folds the long one rather than hanging a foot in the air. The fit is eased in world height, so
  the entity's own step-up snaps on stairs don't jolt it, and re-checked every frame so the easing
  never leaves a foot short. Feet step as a group (a group goes once one of its feet is a stride
  behind, taking all its drifted feet along); a foot left far behind steps out of turn; strides are
  capped by limb length; splayed limbs (centipede, crawler arms) keep their footholds within half
  a limb of the hip.
- Bending to the ground (`BodyLimbs.flexJoints`, `BodyPose.bend`): a body laid out in segments (a
  centipede) bends between them. Each segment's feet vote for its own height on top of the whole
  body's fit; front to back, each segment turns (up to 50 degrees) about its joint with the one in
  front, as far as keeps its planted feet in reach, checking again after each turn since a turn
  also swings its hips along the body. Whatever the bends can't do, the whole body takes up with
  the smallest shift that puts every planted foot back in reach. On stairs it drapes over the
  steps instead of hanging rigid above them.
- Hands (`HandRig`, client only): a biped's free hands swing as animated in the open, but in a
  tight spot (a tunnel, a low cave) they feel for walls and ceilings in reach with a fan of ray
  casts from the shoulder every few ticks and brace there, flat against the surface with the
  fingers along it (ceilings slightly preferred, and when moving, spots ahead). A braced hand stays
  put as the body passes, then lets go and grabs further on, lifting off the surface on the way.
  The tops of raised things (a ledge, a table) count; the floor under its feet doesn't. Busy hands
  (swinging, winding up, rushing, dying, swimming) let go. Wherever a swinging hand is, its
  lowest corner and fingertips stay above the ground under them, with the elbow kept bent the way
  the animation had it.
- Climbing (rf61; server `FacsimileClimbing`, client `SurfaceFrame`): anything with arms, and every
  centipede, goes up a wall it is pressed against on its way somewhere (Minecraft's spider climbing,
  with `WallClimberNavigation`); wings, fins and Mutants don't climb. A biped hauls itself up hand
  over hand in heaves (a quick pull, a slow reach): each hand grips high on the face, a little out to
  its side, and lets go to reach up again once the body has climbed past it, only while the other
  hands hold; where the wall ends the hands grip the top of the lip and it pulls itself over. Its
  feet come up under it on the wall with the knees bent, chest to the wall, leaning back a little.
  Crawlers and draggers lie flat along the wall, pressed in, and walk up it on all fours. The whole
  body eases onto the wall (and back off) with a smooth turn, never a snap; on the floor it stands
  exactly as before. A centipede crawls up the wall head first and, reaching a ceiling, rolls onto
  it and clings upside down, crawling along after its prey wherever the ceiling goes; over its
  prey (or stuck for a while) it drops on it; with no prey it lurks a while, then drops. A blow
  knocks it off a third of the time.
  It never hops up a ledge: a block high (more for a big one) it simply steps up, its body following
  a moment later so the stride shows; anything higher a climber climbs, and only one that can't
  climb jumps.
- Reaching (`Reach`, client only; the server syncs what it's after): just out of arm's reach a
  biped's hands go up towards you, fingers first, held firm (the walk's arm swing damped while
  they do); inside its reach it strikes instead. Rushing, both arms are thrown out at you, held
  straight; winding up a relic they spread wide either side of you; striking, one hand (each blow
  the next) drives at you and the body leans in behind it, feet planted. Crawlers rear up on
  their legs and claw with their arms, centipedes with their front pair, the body tipping back.
  Held still by a quirk, a reach freezes where it is. A long neck turns with the head.
- Quirks (`Hold`, a state machine that can't get stuck): unseen (holds perfectly still while
  anyone looks at it, however long, and rushes while no one does; once it drops below three
  quarters of its health it drops the act for good with a shriek and fights like any other
  Facsimile, neither freezing nor rushing; saved, so a reload doesn't restore it), stare (stops dead on first
  sight and stares 3 to 6 s, then rushes; not again for 20 s), mirror (moves only while you move,
  judged over the last 8 ticks since a player's position reaches the server in fits and starts;
  never holds more than 5 s, then lurches at you), stalker (follows at 11 to 16 blocks and
  freezes when you look at it, at most 4 s at a time before it slinks off out of sight; sooner or
  later it commits with a scream), owl (the head turns all the way round), mimic (plays player
  sounds from out of sight). Hurting it breaks any hold but unseen's; no hold but unseen's lasts
  over 10 s whatever the reason; a freeze starts with a creak, so it reads as deliberate; frozen
  by its own choice it stares straight back at you.
- Its plain blow (`MeleeReach`, `Facsimile.HandsMeleeGoal`): vanilla's melee goal hits anything within
  twice the hitbox width of its middle, which on a broad body meant blows landing 2.5 blocks past
  its edge on average (3.4 at worst). A blow now lands only where its hands get to: from each
  shoulder, as long as the arm held straight (97% of it, as `Reach` draws a strike) plus 3 pixels of
  hand, with 0.15 blocks for leaning in, and never further than vanilla's rule. Bipeds strike with
  their free arms, crawlers, draggers and centipedes (front pair) with the arms they walk on, an
  armless body bites from its head; anything within 0.15 blocks of touching its hitbox can always be
  hit (a tall body stoops). Over 600 bodies the reach past its edge fell from 2.5 to 1.3 blocks on
  average; an upright body now hits about a block past its edge with its long arms.
- Fighting moves (`FacsimileKit`, `FacsimileCombat`), given by parts, each with a wind-up tell,
  the move, and a recovery to punish; chosen by range and sight, with cooldowns, and seen through
  once begun (a relic waits):
  - blade (blade arms): the blade goes up and back, then sweeps an arc in front at up to about 3.4
    blocks, hitting everything in it (in sight, at its own level) for 1.25x and making it bleed
    (1 a second for 5 s);
  - grab (grasping hands): both hands spread either side of you, then close and pin you up in
    front of it (slowed to a crawl, squeezed for a third of its attack a second) until you hurt it
    for an eighth of its health, get pulled over 4.5 blocks off, or 2.5 s pass; one Facsimile holds
    you at a time, and you get 4 s grace after;
  - lunge (a lamprey head or a long neck): the head coils back on its neck, then shoots out 2.5 to
    7.5 blocks, the neck stretching to get there, bites (1.15x) and drags you in;
  - spit (a spit gland): the head rears back as the gland swells, then a glob of acid arcs at you
    from 4.5 to 16 blocks: poison 4 s and blindness 1.5 s (the `facsimile_spit` projectile);
  - brood (a brood sac): the sac swells and heaves to a heartbeat while the body shudders, then
    births a half-size Facsimile (rolled from the same parts, never with a brood sac of its own,
    no quirks, at most 14 health, quick, half damage, no relics, no loot). At most 3 alive and 8 in
    all per parent; they hunt what it hunts and die with it (or soon after it's gone).
- Sounds (`FacsimileSounds`): never one vanilla sound on its own. Every cue is two to four vanilla
  layers pitched low (warden, sculk, ravager, ghast, zoglin, bone, honey and a person's hurt and death
  underneath), each layer's pitch and volume jittered, some landing a few ticks after the others.
  Each body has its own voice (a fixed pitch offset from its id; a brood's spawn speaks higher).
  Cues: ambient, hurt, death, freeze, stare, lurch, scream, unmask (unseen dropping its act), and a
  tell and a hit for every move (blade, grab hold/squeeze/let go, lunge strike/bite, spit, brood
  heartbeat that swells through the wind-up, birth). The spit's splat hisses. Quiet footsteps (none
  for gliders); the mimic quirk still plays the player's own sounds, unlayered, on purpose.
  rf312: the subtitles show one line per cue in its own words ("Facsimile groans", "Facsimile crouches"),
  never the vanilla layers' ("Zombie Villager groans", "Warden roars"); the mimic's stay the player's own.
- Spawns in the dark in the Overworld (`forge/biome_modifier/facsimile_spawns.json`, weight 6),
  a third as often above y 40. A Backrooms structure of its own is a later milestone.
- **Getting about, and more parts (rf49).** Wings fold down its back like a cloak of skin and open
  to fly: it glides instead of falling (no fall damage), beats them to climb to prey above it or out
  of reach on foot (six beats, then it lands and rests), and **swoops** (climbs, then dives at you).
  Gills let it breathe water and swim after you in three dimensions; a fin makes it fast and lets it
  **drown** you (seize you in the water and swim down with you, your air draining). A rib maw (the
  chest split, ribs for teeth) gapes and snaps shut to **devour** (1.5x, it heals half, you go hungry).
  Blisters burst into a poison and nausea cloud when it's hit, and all at once when it dies. A cord
  from its belly whips its hooked hand out to **tether** you from up to 12 blocks and reels you in.
  A waterlogged skin grows only on swimmers. These are `BodyTraits` (from the tags parts provide),
  so a datapack part providing `winged` or `aquatic` works the same.
- **Sunken and Winged Facsimiles:** the same creature grown for a place. Sunken ones are fish (below)
  and spawn in deep, dark water in oceans and rivers; winged ones always have wings and
  spawn high (y 80+) under the open sky on mountains and over the badlands.
  Winged ones never land (knocked down, they take straight off again): they roam 12 to 22 blocks
  over the ground, circle high over their prey (about 9 up, 6 or 7 out), dive-bomb it from there
  and climb back; under a roof they come down to hunt. They lean into their flight (pitched forward,
  nose down to dive, banked into turns) and their wings sweep and twist as they beat, and soar.
  rf56: they glide like an elytra flier (an upright body is laid out flat along its way; nose follows
  the path, banked into turns), turning a few degrees a tick so they sweep in arcs; their legs and
  arms hang still in the air; their wings are sized to the body (wings, broad, vast). Only ground
  Facsimiles freeze under your gaze (unseen, stalker never roll on winged or sunken ones).
  rf61: their wings work as hard as the flight needs: hard and fast hovering, taking off or climbing,
  steady cruising, held out still gliding down or diving, and now and then resting a while to soar
  on a level cruise. The body heaves up with each downstroke; in a turn the outer wing beats harder
  and the inner one tucks; the head stays level as the body pitches and banks and looks into turns;
  legs trail back, dangle when it's slow, and swing forward as talons at the end of a dive; the
  body and tail ripple with the beat.
- **Sunken Facsimiles are mangled fish:** every one carries one to three remnants of people (a face
  through the flank, a sunken head, arms for fins or reaching from the back, trailing legs, a belly
  mouth, eyes, rib and spine breaches, flayed flaps); its fins are as often mismatched or torn to a
  stump as paired; mauled, lopsided and fused torsos; face-in-the-maw and skull-snout heads; torn and
  patchwork hides. They're big: common 1.4 to 1.9 scale, great 2.1 to 2.8, megalodon 3.2 to 4.2.
- **Sunken Facsimiles are fish (rf54):** a fish or eel plan with sea-only heads (shark jaws, hammerhead,
  angler, gulper, pressed face, barbelled, moray, lamprey disc), pec fins, a tail, dorsals, sails,
  spines, gill slits, photophores, a lure, barbels, barnacles and hooks, and seven tintable hides. No
  land part rolls on them and no sea part rolls on land. Sizes: small, common, great, and a rare
  megalodon (eels never), only where the water is wide and deep enough. Fast in water with a whole-body
  swim wave; on land they flop slowly toward the nearest water and dry out. Their own moves: **ram** (a
  steered charge from a crescent tail or hammerhead) and **thrash** (bite and shake). They drop fangs,
  scales, flukes, lures and barbels (more the bigger they are); a megalodon always drops its jaw.
- **Part drops:** each growth has its own loot table (`facsimile_parts/<part>`): wing membrane, gill,
  fin, rib, bile sac, cord, all artifact materials in the Facsimile set.

- **Squeezing (rf62, `Squeeze`, `SqueezeNavigation`):** it gets through any gap its torso fits. Its paths
  are found at that size; at a gap too tight to stand in it lies down on its front and crawls (an
  upright body) or presses itself flat (a crawler or centipede), at half speed, and stands once there's
  room. Caught in a wall with room to squeeze, it squeezes instead of suffocating.
- **Stoop, then crawl (rf65):** it only crawls where it can't stoop. Standing it moves in a box round its
  trunk; under a low roof it stoops (60% height, a little slower); only a gap that won't take that has it
  crawl, and its feet keep stepping on IK either way. Its trunk and head never sink into blocks
  (`BodyClearance`: the body shifts out of what it's drawn in, the legs folding to take it up).
- **Hitboxes (rf65, `HitParts`):** you hit what you see. Each head, arm, leg and trunk segment has its own
  box where it is; a blow on any of them is a blow on the Facsimile.

## The Mimic Facsimile (built)

A Facsimile trying to be a thing, and getting it slightly wrong (`entity/MimicFacsimile`, `core/facsimile/Disguise`).
It looks 6 blocks out and 3 up and down, finds a spot where a thing belongs and copies the materials it sees:

| Form | Where | Made of | Its flaw (one of) |
|---|---|---|---|
| Ore seam | a nook in rock | the rock's own ore (deepslate ore in deepslate), leaning to diamond and gold | breathes; ore in the wrong rock |
| Door | a 2-high doorway in a built wall | a door it saw, else one of the wall's wood | breathes; turns to face you; hung on the wrong side |
| Pillar | floor to a 2 to 4 high ceiling | the room's other pillars, else its ceiling | breathes; one block of the wrong thing |
| Wall | a gap in a wall line | the wall's own blocks | breathes; one block of the wrong thing |
| Seat (rf138) | against one built wall | stairs it saw, else stairs of the wall | breathes; turns to face you (any way, the stairs with it); on the ceiling half |
| Barrel (rf138) | against a built wall | a barrel | breathes; stood on its lid |
| Young tree (rf138) | on soil under open sky, among trees | the trees' own log and leaves | breathes; one leaf block of another tree; a log lying sideways in the trunk |

Natural spawns are out of the sky's sight, or under it only with a trunk within four blocks (to stand as a tree).
Disguised it is solid, silent, shadowless and pinned; it comes out within 2.5 blocks (5 with your back turned),
when used or when hit, the blocks cracking away as the body unfolds, and its first blow counts 1.5x.

**Camouflage (rf138):** out of its disguise its skin takes on the block it's pressed closest against
(`Disguise.camo`, looked up every second on the server, synced as `CAMO`), like a chameleon: its skin faces drawn
again in that block's texture, one block texel per body pixel (`client/facsimile/MimicCamoLayer`,
`FacsimileModel#renderCamo`). Keeping still it comes in to 95% over about a second and a half; moving or hurt it
thins to a 40% shimmer that ripples down its bones. Eyes, mouths and teeth never camouflage. Truesight sees through it.

## The Mutant Facsimile (built): a boss

A Facsimile grown to boss size. Numbers and body rules live in `core.facsimile.Mutant` (unit tested in
`MutantTest`); the entity is `entity.MutantFacsimile` (`relicforge:mutant_facsimile`), its moves'
effects `entity.MutantMoves`.

- **Body:** rolled like any Facsimile, then scaled 1.6 to 1.8 (4 to 5.6 blocks tall, hitbox capped at
  3 wide and 5.6 tall). Only upright, hunched, stacked and crawler plans (a centipede or dragger that
  size can't get through the world). No freezing quirks (owl and mimic stay); always at least one
  growth. A deeper, further-carrying voice (its own cue set), heavy footfalls you feel as camera jolts.
- **Numbers:** 300 health plus four times its parts' health bonuses (up to 420), attack 1.8 times its
  parts' (up to 24), +8 armour, 0.9 knockback resistance, follows from 64 blocks, no fall damage,
  never despawns, 150 XP. Its moves reach further with its size (`Mutant.rangeScale`, about 1.45x).
  (Polish package 10: a natural one, never an effigy's, a Behemoth or a named one, that nobody is fighting sinks
  away after 10 minutes with no player within 128 blocks, `Mutant.sinksAway`. Its far-off arrival roar and heartbeat
  go to each player alone, from its bearing, subtitled "Something huge stirs far off".)
- **Its own moves** (`FacsimileKit.BOSS`, on top of any its parts give it), each with a tell:
  slam (both arms raised overhead and leaning back, then brought down in front: a shockwave along the
  ground, 1.4x damage, throws and slows whatever's standing on it; jump it); leap (crouches low, growling,
  then jumps at you from 4 to 12 blocks off and crushes what's under it on landing, 1.6x); throw (hands
  close either side of you like a grab, then it hurls you); roar (head thrown back, arms flung wide: shoves
  everything back, knocks a raised shield aside and locks it for a few seconds, Weakness and a moment of
  darkness, and with mob griefing on, shatters glass, panes, leaves and lights near it:
  `#relicforge:roar_breakable`).
- **Stages:** at two thirds and one third of its health it convulses for 2.5 s (taking half damage),
  then mutates (`Mutant.mutate`): a new part grows, preferring one that gives a move it lacks (blade or
  grasping arms, a lamprey or long-neck head, a spit gland or brood sac), else any new growth. 293 of 300
  test mutants gained a move over their two mutations. It then roars, sheds lesser Facsimiles (1, then 2:
  full size, no freezing quirks, half health, no relics, no loot, die with it), and hits harder and moves
  faster (attack x1.15 then x1.3, speed x1.06 then x1.12). Health keeps its share across the change.
- **Relics:** two Rares at level 3 from the start; its Fabled relic awakens at the first mutation; at the
  second all of them gain three levels. It casts at 1.3x a bearer's power with shorter cooldowns. It never
  drops them (`#relicforge:keeps_relics` also keeps the global relic and shard drop off it).
- **Presence:** a purple boss bar (notched in sixths, so the stages fall on notches) that darkens the sky;
  a pulse of Darkness on players within 32 blocks when it finds a target and when it mutates; the ground
  jolts under its slams, landings and roars.
- **Arrival:** it rises out of the ground over 3.5 s, untouchable and still, then roars. Very rarely
  (2%) a natural Facsimile spawn below Y 0 becomes one instead, never within 160 blocks of another; every
  player within 96 blocks hears a roar and a heartbeat from its direction. Or it's summoned with a
  **Mutant Effigy** (eight Facsimile Remains around a Rare shard), set on the ground somewhere dark
  (light 7 or less) with room above it. Facsimiles drop Facsimile Remains (35% on a player kill, +10% per
  Looting level).
- **Loot:** 18 to 24 Uncommon and 8 to 12 Rare shards (more with Looting), carrying its body's
  affinities, 4 to 8 remains and some bone. On a player kill it also rolls the loot table
  `relicforge:gameplay/mutant_artifacts`, empty for now: artifacts plug in there.
- **Items:** remains and effigy are 3D cuboid models (`tools/gen_mutant_items.py`, deterministic), and
  there is a spawn egg.

## The role axis (built: core, runtime, visuals, bearers and menu)

Agreed with the user (design pass after rf28). Today every relic is cast. The **role** decides how a
relic is used:

| Role | How | Example |
|---|---|---|
| active | cast, as now (stays the most common) | Frost Bolt |
| reactive | fires by itself on a **trigger**, through the usual delivery, payload and element | when struck: ice spikes erupt around you |
| passive | always on while equipped; rolls a **boon** instead of a delivery | glide, night vision, magnetism |

**Hybrids.** Rare and up can roll a second role (more often at Fabled and Mythic): a bolt you cast that
also fires when you're struck; a glide that bursts in fire when you land. Common and Uncommon have one.

**New axes.** `ROLE` (active, reactive, passive), `BOON` (passive effects) and `TRIGGER` (what sets a
reactive off), tag-gated like every axis, inherited in forging (mixed inputs are a route to hybrids), and
datapack-driven: built-in boons and triggers keep their behaviour in code by id, packs can reweight,
retag, rename or disable them, like built-in deliveries. Old relics read as active only.

**Boons (first batch, all four groups):**
- movement: double jump, glide, wall cling and wall run, dash (double-tap a direction), slow fall, stride
  (step height), swiftness, water walking;
- senses and survival: night sight, gills (water breathing), fireproof, ore sense, life sense, a lantern
  light that follows you;
- work: quarry (mining speed), magnetism (pulls items and XP), long reach, smelting touch;
- combat stances: thorns, bloodthirst (lifesteal on melee hits), bulwark (knockback resistance and a
  little armour), evasion (sometimes slip a hit while moving).
- The element flavours a boon with a small rider: a fire glide trails embers and can't burn; water
  boons breathe water too; a void dash is a blink; ice water-walking freezes the water under you.

**Costs.**
- Always-on boons **reserve** a share of max Mana (or Stamina, for physical ones) while equipped: an
  attribute modifier per relic, so other mods see the lower max. The share grows with strength and
  falls with rarity's efficiency.
- Movement boons spend Stamina **per use** (a jump, a dash) or per second (gliding, clinging).

**Reactives** fire **automatically**: when the trigger happens they pay their cost and fire, then wait
out a cooldown (longer than casting it would be); if you can't afford it, nothing happens. A reactive can
be muted from the radial menu.
- Triggers: struck (aimed at the attacker), low health (below 35%, once per cooldown; with a heal or ward
  payload it's a last-stand save), kill (at the victim), block (with a shield, at the attacker), landing
  (a fall of 4+ blocks, at your feet), sprint start (ahead of you), element hit (when damage of its own
  element lands on you).

**Everything else it touches.**
- Spatial Core: passives and reactives take slots; the ten-slot limit is the trade-off. Shown
  differently in the radial menu.
- Bearers: mobs roll reactives and the passives that make sense for them (glide, slow fall, swiftness,
  fireproof, thorns, bulwark, evasion, bloodthirst); Facsimiles lean towards boons that suit their bodies.
- Explainer: role, trigger and boon lines ("When struck: ...", "Reserves 15% of max Mana").
- Visuals per boon (ember trails, glide wisps, magnet shimmer, ore-sense outlines) and per trigger
  (a flash as it goes off).
- Test tab: a demo relic for every boon and trigger, and a few hybrids.

**Built so far (phase 1).** Everything above except play: relics roll, forge, save and explain their
roles, boons and triggers (core.role: `Roles`, `Boons`, `Triggers`, `RoleProfile`), with demo relics for
every boon and trigger in the test tab. Numbers: roles weigh 70/15/15 (active, reactive, passive); a
second role at Rare 20%, Fabled 40%, Mythic 60%. Always-on boons reserve 6 to 20% of the pool at Common,
falling to 60% of that at Mythic (30% less with reduced cost; never over 40%). A reactive relic's
cooldown is 1.5 times its cast cooldown and at least 3 s (30 s for low health; 5 s for sprinting); it
fires below 35% health or after a fall of 4 blocks. Casting a passive or reactive relic says it
works by itself; mobs don't carry them yet.

**Built in phase 2 (runtime).** Passive and reactive relics now work in play.
- **Controls** (user's choice: everything on jump):
  - press jump in the air to double jump;
  - hold jump while falling to glide, drifting where you look;
  - hold jump while coming down against a wall to cling, slide slowly and run along it for the
    boon's distance; let go to kick off the wall (three clings before you have to land);
  - double-tap back, left or right to dash. Forward dashes only in the air, because on the ground a
    double-tap forward is vanilla's sprint. There's also an optional Dash key, unbound by default.
- **Costs:** double jumps and dashes cost Stamina each time; gliding and clinging cost Stamina every
  moment, and stop when it runs out.
- **Senses** (user's choice): ore sense and life sense outline what they find through walls, seen
  only by you. Ores are tinted by metal; creatures are red if hostile, green if not, white for players.
- **Lantern** (user's choice): an invisible vanilla light block follows your head. It only ever fills
  air and is always taken away again (unequip, logout, death, a crash).
- **Smelting touch:** it smelts ores, raw metals, sand, cobble and the like (a data tag packs can
  extend) and gives the furnace's experience. Logs and crops drop as usual.
- **Reserves:** they are real attribute modifiers on max Mana and max Stamina, so other mods see the
  lower maximum. Several reserves multiply together, and all of them never hold back more than 75%
  of a pool.
- **Duplicates:** the same boon twice doesn't stack. The strongest copy works and reserves; the other
  one idles and costs nothing.
- **Other always-on boons** work as described above:
  - effects (night sight, gills, fireproof) are quiet and go away when the relic comes out;
  - swiftness, stride, reach and bulwark are attribute modifiers;
  - slow fall, quarry, thorns, bloodthirst (melee blows only), evasion (only while moving) and
    magnetism hook into game events (sneak to pause magnetism);
  - water walking: sneak to sink in.
- **Element riders** all apply, except the fire rider's ember trail, which comes with the visuals.
- **Reactive relics** fire by themselves:
  - They pay their cost, fire a moment later through their own delivery, and say so on the action bar.
  - Each slot has its own reactive cooldown, separate from a hybrid's cast cooldown.
  - Aim: struck and block aim at the attacker. Landing aims at your feet; it counts from the top of
    the fall, so a glide that ends on the ground still sets it off. Sprint start fires ahead of you.
    A kill fires from the victim.
  - Element hit fires on damage of the relic's own element: relic damage of that type, or the
    vanilla kind (fire, freezing, lightning, drowning, explosions, falling blocks, the void, magic for
    corrosive, wither for blood).

**Built in phase 3 (visuals, bearers, menu).** User's choices:
- **Look and sound:** a burst when a boon is used, plus a faint idle shimmer, all in the relic's own colours and seen by everyone nearby.
  - **Movement boons:** a ring under a double jump, speed lines on a dash, wisps while gliding, grit while clinging, a burst off the wall on a kick. Your own client draws these at once; everyone else gets them from the server.
  - **Combat boons:** a blur when evasion slips a hit, barbs lashing back for thorns, a thread drawn back to you for bloodthirst.
  - **Idle, every half second:** embers where a fire relic walks, frost under an ice relic, a shimmer towards things a magnet is pulling, and a mote of light for the lantern.
  - Invisible creatures show none of these.
- **Reactive relics:** a flash and ring on the bearer, and a chime. A second sound on top tells you which trigger it was (an anvil for struck, a soul for a kill, a shield for a block, and so on). The action-bar line is gone.
- **Muting:** right-click a reactive or passive relic in the radial menu to switch it off or back on.
  - A muted reactive won't fire.
  - A passive that's switched off gives no boon, rider or reserve. That's handy for leaving water walking or magnetism off.
  - A cast relic has nothing to switch, so right-click still unequips it; Shift + right-click always unequips.
  - Muted slots are greyed out with a slash, and the setting is saved. A new relic in a slot starts switched on.
  - The menu says what a relic that isn't cast does, and whether it's on, off, or idle (a stronger copy of the same boon is working).
- **Mobs** now carry reactive relics and passives that suit a creature: glide, slow fall, swiftness, fireproof, thorns, bulwark, evasion and bloodthirst.
  - They don't get reactives that fire on sprinting or blocking, since mobs never do either.
  - A mob's boons are free and come without element riders.
  - Its reactives fire on struck, low health, kill, landing and element hit, at a mob's power and from its pool, with a longer cooldown than a player's.
  - Flying mobs don't glide or count as landing.
  - Facsimiles lean towards boons that suit their bodies: fast bodies towards swiftness and evasion, big or heavy ones towards bulwark and thorns, hard hitters towards bloodthirst, and small ones towards slow fall.

**Build plan.** (1) Core: axes, genome fields, generation and fusion, costs and reserves in
`CastProfile`, explainer, demo relics, shipped datapack, tests. (2) Runtime: boon behaviours (client
input for double jump, dash, glide and wall cling, with packets), reserve modifiers, trigger events.
(3) Visuals and sounds, bearers, radial menu muting.

## Depth pass: stats, level, artifacts and the forging workshop (design, not built)

The goal is deeper systems so players can pursue real builds: artifacts that change how relics behave, MMORPG-style stats
that feel impactful, a player level that pays out stat points, and a hands-on forge shared by relics and artifacts.

User's choices, from the design questions after rf32:
- **Stats:** six core attributes feed derived stats.
- **Gear:** artifact armour, weapons and tools are real gear. Trinkets get their own slots.
- **Levelling:** its own Assimilation XP.
- **Minigames:** all four kinds (heat and hammer, inscription, resonance, quench).
- **Build hooks:** relic-modifying affixes, set bonuses, and stat scaling.
- **Effect rework:** composable effect primitives.
- **Stations:** a forge workshop of several blocks.
- **Failure:** poor play costs quality, and only rarely the item.

### 1. One effect language for everything (the payload and payoff rework): built in rf33

Payloads, motifs and threshold payoffs are hand-written today; the compose layer (`core.compose`) already
describes many of them as data. That layer becomes the single language spoken by relics, artifact affixes,
set bonuses and the stat sheet, so any of them can hook into any other.

- **Rules:** when (a trigger) + if (conditions) + to what (a scope) + do (actions). This extends `MotifRule`.
  - **Triggers:**
    - Cast and hit triggers: cast, hit, crit, kill.
    - Defensive triggers: struck, block, dodge.
    - Affliction triggers: `stacks_applied`, and `stacks_reached` with a threshold.
    - The rest: low_health, landing, sprint_start, an interval, and when a boon is used.
    - These are the same triggers reactive relics already use.
  - **Scopes:** a rule applies to a filter: tags on the relic or attack. Examples: `element:fire`,
    `delivery` tags like `projectile`, `role:reactive`, `weapon:melee`, `boon:movement`.
  - **Actions:** today's primitives, plus new ones:
    - `add_stacks` and `consume_stacks`;
    - `freeze` (the Prison effect);
    - `burst` (Rupture);
    - `amplify` (Sunder);
    - `cascade` (damage grows per stack);
    - `cast_relic` (fire one of your relics).
- **Profile modifiers:** number changes rather than events, filtered by scope, applied when a
  `CastProfile` or `RoleProfile` is built.
  - They cover cost, cooldown, radius, range, projectiles, pierce, chain hops, duration, stacks per
    hit, the trigger cooldown, and a boon's magnitude.
  - Examples: "bolts fire +1 projectile", "reactive cooldowns -20%".
- **Payoffs become recipes:** Cascade, Prison, Rupture and Sunder become shipped rules. For example,
  "when stacks reach 5, consume them and burst". Packs and affixes can then add new payoffs, or move
  the threshold.
- **Compatibility:** existing payload and motif ids keep their behaviour, because they are translated
  into the shipped recipes. Old relics don't change. The explainer reads rules, so tooltips describe
  affixes and set bonuses the same way.

**Built (rf33).**
- **The language:** scopes (`core.compose.Scope`: any/all/none tag lists, written `"for"`),
  `RelicTags`, `ProfileModifier`, and `RuleBook` (rules plus modifiers from outside a relic).
  - `MotifRule` gained a scope and the new triggers: crit, stacks_applied and stacks_reached (with
    `"stacks"`), and the reactive triggers.
  - `CastProfile`, `RoleProfile` and `EffectProfile` take a `RuleBook`. It is empty until artifacts,
    sets and stats fill it.
- **Payoffs are data:** the new `payoff` datapack folder, one rule each.
  - The shipped Cascade, Prison, Rupture and Sunder are exactly the old behaviour, with the same roll
    for every existing relic (tested).
  - A pack can add payoffs, move the threshold, or write new ones: `suits:<element>` makes a payoff
    four times likelier for that element.
- **New actions:** add_stacks, consume_stacks, cascade, freeze, burst, amplify and cast_relic. These
  are the payoffs' parts, and are open to any rule.
- **Runtime:** stack rules run when stacks are added (three deep at most).
  - Crit rules ride on precision's critical hits.
  - cast_relic fires the player's selected relic, if it's a cast relic that leaves the hand, at most
    once a second.
- **Live now:** the triggers cast, hit, crit, kill, stacks_applied and stacks_reached. The reactive
  triggers go live for rule books when artifacts arrive.

### 2. Attributes and derived stats: built in rf34

- **Six attributes.** Players spend level points on these.
  - **Might:** melee damage, max Stamina, and the strength of physical boons.
  - **Finesse:** attack speed, crit chance, cooldown recovery, and a little movement speed.
  - **Vitality:** toughness (variant density, so hearts never change), health regeneration, and
    Stamina regeneration.
  - **Intellect:** element power (relic damage) and max Mana.
  - **Spirit:** Mana regeneration, healing and ward power, reactive cooldowns, and boon efficiency
    (smaller reserves).
  - **Resolve:** resistance to statuses and control, element resistances, a little armour, and
    knockback resistance.
- **Derived stats.** Each is a registered attribute, so gear, effects and other mods can change them,
  and they are what gear rolls. Points go into attributes; gear rolls both.
  - Offence: crit chance, crit damage, attack speed (vanilla), melee damage (vanilla), element power
    (overall and per element), armour penetration.
  - Recovery: cooldown recovery, max Mana and Stamina and their regeneration (existing), healing power.
  - Defence: status resistance, resistance per element, toughness.
- **Impact without runaway numbers:**
  - Every point is felt: about 2% of its main stat.
  - Percentage stats ease off towards caps: crit chance 60%, cooldown recovery 40%, resistances 75%.
  - Vanilla hearts never grow (compatibility rule).
- **Relics scale with stats:**
  - Element power multiplies relic damage.
  - Cooldown recovery shortens cast and reactive cooldowns.
  - Healing power scales heals and wards.
  - Might and Finesse scale physical boons and touch strikes.
  - Crit applies to relic hits too.
- **The character sheet** is a tab in the Spatial Core screen. It shows the attributes with + buttons
  and a derived-stat sheet, where each line explains where its value comes from.

**Built (rf34), stats and level together.** The tuning differs from the sketch above:
- **Per point:**
  - Might: +1.5% melee damage, +2 max Stamina, +1.5% physical power.
  - Finesse: +1% attack speed, +0.4% crit chance, +0.5% cooldown recovery, +0.2% movement speed.
  - Vitality: +2% toughness, +0.005 health a second (once five seconds unhurt), +2% Stamina
    regeneration.
  - Intellect: +1.5% element power, +3 max Mana.
  - Spirit: +2% Mana regeneration, +1.5% healing power, +0.5% reactive recovery, +0.5% boon
    efficiency.
  - Resolve: +1% status resistance, +0.75% element resistance, +0.15 armour, +0.3% knockback
    resistance.
- **Soft caps:** crit chance 60%, armour penetration 60%, cooldown and reactive recovery 40%, boon
  efficiency 50%, resistances 75%. Crit damage starts at +50%.
- **Relics, through the effect language:**
  - Element power, per-element power and physical power (touch, conjured, physical boons) raise
    damage.
  - Cooldown and reactive recovery shorten cooldowns; boon efficiency shrinks reserves.
  - Crits and armour penetration act on each relic hit and set off "crit" rules. Players' melee blows
    crit too.
  - Healing power scales heals, wards and lifesteal.
  - Element resistance applies to relic and natural elemental damage; physical damage is untouched.
  - Status resistance shortens harmful statuses and makes touch powers fail more often. Touch powers
    now measure toughness as the variant pool.
- **Every stat is an attribute:** `relicforge:<id>`, plus one power and one resistance per element,
  so gear and other mods can add to them. Stats that already exist (attack damage, max Mana,
  variant density...) are fed through their own attributes.
- **XP:**
  - a relic bearer gives 20 per relic, doubling per rarity step, and elites ×1.5;
  - a Facsimile gives 120 plus its relics;
  - the Mutant gives 2500 plus its relics;
  - each relic level gained at the altar gives 15;
  - each new axis entry seen in your core gives 15.
  - Total XP for a level is 50 × (level − 1)^1.8. That's 3 points a level, to level 60 (177 points).
  - Dying costs nothing.
- **The character sheet:** press J, or the Character button above the Spatial Core. It shows the
  level, the XP bar and points to spend; the six attributes with + (Shift spends five) and what a
  point buys; and every stat, with its sources on hover.
- **The Assimilation Tonic** takes back all your points. It's crafted shapelessly from a glass
  bottle, 2 amethyst shards, a ghast tear and a golden carrot, and is a 3D bottle model.

#### Resisting crowd control (rf81)

Each kind of control is resisted by one attribute: **Resolve** shrugs off fear, **Might** tears free of roots,
**Intellect** sees through confusion (and puppeting, and vanilla nausea), **Vitality** keeps you on your feet through a
stun. Every point does two things: a chance to shrug a fresh control off entirely (60% x (1 - e^(-points/45)), about 21%
at 30 points, 47% at 90) and a shorter hold when it lands (cut by up to half: 50% x (1 - e^(-points/60))). General status
resistance still shortens every harmful effect on top. A creature that shrugs a control off is spared it for as long as it
would have lasted (10 to 100 ticks), so a zone re-applying it can't reroll until it sticks; refreshing a control already
held doesn't roll. Shrugging off shows: roots burst clods of the ground underfoot, fear blows off as ash with a steadying
breath, confusion's glyphs scatter, a stun throws sparks with a clang; players read "Your Resolve holds" on the action bar.
Facsimiles have no level, so their body stands in: Might from attack and heft, Vitality from health, Resolve from armour and
height, Intellect from their rarest relic, half again for a Mutant. Other creatures have no points.

**Stunned** (new, from the `stun` effect primitive, 1.5 s by default, at most 1.5 s on players): can't walk, jump, swing or
cast, a creature drops its target and any relic it was winding up gutters out.

### 3. Player level: Variant Assimilation (built in rf34, see above)

- **A separate XP track.** Vanilla XP stays for enchanting.
  - Combat: killing relic bearers (more for rarer and elite ones), Facsimiles, and the Mutant (a lot).
  - Forging: finishing a forging, scaled by its quality.
  - Feeding relics at the altar.
  - Discovery: the first time you see or forge each axis entry, through a codex.
- **Points:** 3 attribute points per level up to level 60. The XP curve is roughly 100 × level^1.6.
  Milestone levels (every 10) might later add perk choices.
- **Respec:** a craftable Assimilation Tonic.
- **Death:** costs nothing, unless the user wants otherwise.

### 4. Artifacts

A second item family with the same five ranks, built on the same axis machinery: `ArtifactGenome`,
data-driven, rolled from a seed and saved in NBT.
- **Categories:**
  - **Armour:** helmet, chest, legs and boots, worn in the vanilla armour slots.
  - **Weapons:** blade, axe, hammer, spear and bow, plus the Better Combat archetypes (dagger,
    greatsword, katana, rapier, scythe, mace, polearm, staff, claws). They are held and fight
    normally (Better Combat weapon attributes, as conjured weapons have).
  - **Tools:** pickaxe, shovel, axe and hoe. They mine normally.
  - **Trinkets:** rings, an amulet and a charm, in new trinket slots in the Spatial Core screen, or in
    Curios slots when Curios is installed.
- **Axes:**
  - **BASE:** what the item is. It sets the implicit stats, like armour, damage, speed or mining
    tier.
  - **MATERIAL:** what it's made from. It leans the item towards elements and stats, and decides its
    set.
  - **AFFIX:** the rolled properties. Affix slots by rarity: 1/2/3/4/5, plus one from a Masterwork
    or Perfect forging.
- **Materials:**
  - vanilla metals and gems;
  - relic shards, which give an element and rarity;
  - Facsimile remains, a new drop from their body parts: plates, sinew, teeth, eyes;
  - Mutant parts.
  - The Mutant's artifact loot table finally gets filled.
- **Affixes, three kinds:**
  - **stat affixes:** "+12 Intellect", "+8% crit chance", "+15% fire power";
  - **relic affixes:** profile modifiers and rules scoped to relic tags, for example:
    - "fire relics apply +1 Burn stack";
    - "bolts fire a second projectile";
    - "when struck, your selected relic casts itself (30 s)";
    - "reactive relics cool down 20% faster";
  - **gear affixes:** on-hit and on-struck rules for the item itself, for example:
    - "this blade's hits add Frostbite stacks";
    - "this chestplate rebounds 20% to attackers".
- **Sets:** materials belong to sets, by element and by source, for example "Emberforged" or "Hollow
  Bone". Two or four pieces of a set unlock bonuses written as rules and modifiers.
- **Durability and repair:** artifacts use vanilla durability and are repaired at the anvil with their
  material. Artifacts don't level for now.

**Built (rf35).** User's answers: drops plus a test tab; own trinket slots now, Curios later; tinted
vanilla shapes (proper models in step 5).
- **Core (`core/artifact`, pure, tested in ArtifactTest):**
  - `ArtifactKind`: 16 kinds in four categories, one registered item each (`artifact_<kind>`).
  - Data: `ArtifactBase` (numbers at iron, implicit stats, nouns), `ArtifactMaterial` (power,
    durability, toughness, mining speed and tier, stat leanings, elements, set, repair item, tint,
    where it drops), `ArtifactAffix` (STAT, RELIC or GEAR; categories, kinds, min rarity, stat lines,
    profile modifiers, rules, a prefix or suffix), `ArtifactSet` (2- and 4-piece bonuses).
    `{element}` / `{Element}` stand for the piece's element (an elemental material's) or an element
    the affix rolls for itself.
  - Files under `relicforge/artifact/<base|material|affix|set>/<id>.json`, loaded by `ArtifactPool`
    beside the axes and synced the same way. The defaults are `DefaultArtifactPool`, exported by
    ExportShippedData (28 bases, 15 materials, 57 affixes, 11 sets).
  - `ArtifactGenome` keeps ids and rolls (0..1 per stat line), so retuning a pack retunes every piece.
    `ArtifactGenerator` rolls kind, base, material (by source: bearer, facsimile, mutant, forge),
    element, quality (drops: Flawed 25, Plain 45, Fine 25, Masterwork 5) and affixes (rarity + 1,
    +1 at Masterwork and Perfect), each from its own forked stream.
  - `ArtifactProfile`: numbers (material power x quality x 4% per rank), stats (implicits, leanings,
    affixes; scaled by rank 1/1.2/1.45/1.75/2.1 and quality 0.85..1.15), the relic rule book, the gear
    rules, the set key, and `relic()`: the pseudo-relic gear rules fire as.
- **Game:**
  - Armour renders with greyscale vanilla-layout layers tinted per piece (dyeable-leather style; a dye
    still overrides it). Icons have a body layer tinted by material and an accent tinted by rank
    (`tools/gen_artifacts.py`).
  - Numbers and stats arrive as the item's own attribute modifiers in its slot (vanilla's lines are
    hidden; the tooltip lists everything). Durability per stack; anvil repair with the material.
  - Trinkets: four Spatial Core slots under the ring (ring, ring, amulet, charm), saved with the core.
  - `ArtifactService` works out the loadout on equipment change and every second: trinket stats and
    active set bonuses as transient modifiers, and the relic book into the Spatial Core
    (`SpatialCore.book()` = stat book + artifact book). Cast contexts now use the player's book, so
    relic-scoped rules and modifiers are live.
  - `ArtifactRules`: gear affixes and set rules fire on hit and crit (the wearer's weapon blows:
    melee and arrows; jump crits and full-draw arrows count), kill (any kill), struck, block, dodge
    (an evasion or a dash), low_health, landing, sprint_start, interval and boon_used, a tick later,
    with per-rule cooldowns ("cooldown" in seconds; defaults per trigger). Relic affixes with a
    reactive trigger fire through the selected relic, or the first relic their scope takes.
  - Drops: `relicforge:artifact_drops` (bearers 12% + 15% elite, of their best relic's rank;
    Facsimiles 30%), the `relicforge:roll_artifact` loot function filling the Mutant's table, and new
    part items (Facsimile plate, sinew, tooth, eye; Mutant carapace and heart).
  - Test tab "Relic Forge: Artifacts" and `/relicforge artifact [rarity] [kind|any] [material|any] [quality]`.

**Armoury (Better Combat parity).** Asked for: parity with Better Combat, armour types like chain
mail, heavy plate, cloth and leather with fitting stats. Read as Better Combat's weapon archetypes
plus armour classes.
- **Armour classes** (`core/artifact/ArmorClass`, named by a base's `"class:<id>"` tag): cloth,
  leather, chain, scale, plate, heavy. Every class has a base for each slot. Full sets at iron
  (Fine): cloth 5.5 armour, leather 8.5, chain 12, scale 14, plate 17, heavy plate 17.
  - Cloth leans on casting (Intellect, Spirit, Mana regen, max Mana, cooldown recovery), leather on
    movement (Finesse, move speed, Stamina, crit), chain on Vitality and Resolve. Light classes carry
    two implicit lines a piece where plate carries one.
  - Heavy plate can't carry more armour than plate: a Mythic Masterwork netherite plate set already
    nears vanilla's cap of 30 (ArtifactTest guards it). It stands apart by +5 toughness a set, 0.15
    knockback resistance, a share of damage resisted, and a **burden**: base numbers `move_speed`
    and `stamina_regen` (negative, per piece; -10% and -15% for the set). The burden doesn't grow with
    rank or material, and better work sits lighter (x(2 - quality scale): Flawed 1.15, Perfect 0.85).
  - Base numbers for armour may now also carry `toughness` and `knockback` (resistance), added to the
    material's.
  - Looks: icons per class (cloth hood, robe, trousers, slippers; leather cap, jerkin, breeches,
    treads; mail coif, shirt, leggings, boots; heavy greathelm, warplate, cuisses, solerets) chosen by
    the `relicforge:armor_class` item property (0 unmade, then class order from 1;
    `tools/gen_artifact_models.py`). Worn, every class is its own 3D model with its own silhouette
    (see "3D worn armour" below). Leather's material colour is blended with a hide brown.
- **Weapon archetypes**, each its own item with a Better Combat moveset
  (`data/relicforge/weapon_attributes/artifact_<kind>.json`): dagger (`bettercombat:dagger`), greatsword
  (`claymore`), katana (`katana`), rapier (`rapier`), scythe (`scythe`), mace (`mace`), polearm
  (`glaive`), staff (`battlestaff`), claws (`claw`). Two bases each (dirk, stiletto; claymore,
  zweihander; katana, odachi; rapier, estoc; war scythe, reaper; flanged mace, morningstar; halberd,
  bardiche; quarterstaff, battlestaff; katars, tiger claws). Damage times attacks a second stays in
  6.5 to 10 for every melee base (ArmouryTest); daggers and claws are fastest, greatswords hit
  hardest, polearms and scythes reach. Without Better Combat the greatsword, katana and scythe sweep
  like the blade; reach comes from the base as before.
- `ArtifactGenerator.Request.base(id)` asks for one base (the creative tab shows one of every armour
  base); the anvil's pattern buttons go four to a row when there are more than 15.

### 5. The forge workshop: one process for relics and artifacts

- **The workshop:**
  - The existing Relic Forge becomes the **Hearth**. Stations within 6 blocks of it work as one
    workshop.
  - The stations are the **Bellows Furnace**, the **Anvil**, the **Resonance Altar**, the
    **Inscription Table** and the **Quench Trough**.
  - **Tiers:** Crude (iron and stone), Tempered (diamond and relic shards), and Resonant (netherite
    and 3 Rare shards). A higher tier widens the timing windows and raises the top rarity: Crude
    makes up to Uncommon, Tempered up to Fabled, Resonant up to Mythic.
- **The workpiece is physical:**
  - The forging in progress is an item, a glowing **workpiece**, carried between stations with tongs.
  - It cools over time and can be reheated.
  - It records each stage's score, and shows them in its tooltip.
- **Stages.** Relic fusion, forming a relic from shards, and artifact smithing all run through the
  same stages:
  1. **Heat (Bellows Furnace):**
     - Load the materials: relics to fuse, shards, metals and remains.
     - Pump the bellows to keep the temperature in a band; the band is narrower for volatile
       elements.
     - Time spent in the band gives **purity**.
     - Overheating far past the band is one of the two ways to lose the item.
  2. **Shape (Anvil):**
     - Strike on the beat as a marker sweeps a timing bar; streaks build **form**.
     - For an artifact, the pattern chosen at the anvil sets its base: blade, helmet and so on.
     - For a relic, it leans the delivery family (projectile, area, touch...) within what its inputs
       allow.
  3. **Resonance (Resonance Altar):**
     - Rotate one ring per component element so their notches align.
     - Aligned pairs from the synergy table give **stability** and synergies. Clashing pairs, like
       fire and ice, make the rings fight back.
     - This replaces the mana dial and `ForgeEvaluator`'s outcomes. The sweet-spot idea lives on as
       the alignment.
     - A collapse here is the other way to lose the item, shattering it into shards.
  4. **Inscribe (Inscription Table):**
     - Trace each rune with the mouse; precision sets that slot's **strength**.
     - Precision also earns a **choice**: a clean trace offers two or three candidate affixes (or
       inherited motifs and modifiers for a relic) to pick from. A sloppy one gets the roll as it
       comes.
  5. **Quench (Quench Trough):**
     - Pick a medium:
       - water is balanced;
       - oil is tougher but less potent;
       - essence infuses an element.
     - Pick the moment to quench. It trades **hardness** (armour, durability, a relic's potency)
       against **brittleness** (flaws).
- **Outcome:**
  - The seed stays deterministic, salted per world as now. The stage scores decide everything else.
  - A **quality** grade (Flawed, Plain, Fine, Masterwork, Perfect) scales the stat rolls by up to
    ±15%.
  - Masterwork and Perfect add an affix slot. A Perfect run can bump the rarity by one.
  - Poor play costs quality and can add a negative **flaw** affix. Only a disaster at the furnace or
    the altar shatters the work into shards.
- **Physical feel:**
  - Sparks, sounds and the glowing workpiece show in the world, so others can watch.
  - Each minigame has its own screen with the timing bar, bellows gauge, rings or rune.
  - Hits shake the camera.
- **Accessibility:** a config option widens the windows, or lets a player skip the minigames for a
  fixed "Plain" result.

**Built (rf37).** User's ask: "do the armour texture fix, all 3d, fully complete step 4".
- **The workshop.** The Relic Forge block is now the **Hearth** (id `relic_forge` kept, so worlds keep
  theirs; its mana dial is gone, and old contents move into the new slots). Five new station blocks:
  `bellows_furnace`, `forge_anvil`, `resonance_altar`, `inscription_table`, `quench_trough`. All six face
  their placer (`facing`) and have a `tier` (crude, tempered, resonant), shown by tinting their metal
  trim (block colour tint 0). Upgrades happen in place: a diamond plus two relic shards (any rank)
  tempers a Crude block; a netherite ingot plus 3 Rare shards makes a Tempered one Resonant (rf45; Fabled/Mythic shards never drop).
  Broken blocks keep their tier (`copy_state` loot).
- **Tiers** (`core.workshop.WorkshopTier`): Crude makes up to Uncommon, Tempered up to Fabled,
  Resonant up to Mythic; windows widen x1, x1.25, x1.5. A workshop works at the tier of its weakest
  needed block (the altar only counts when the work has two or more elements). The Hearth refuses a
  work its tier can't make, and says which tier it needs.
- **The Hearth** (ten inputs, one output) reads its contents as a `workshop.HearthPlan`:
  - 2 to 5 relics, no more than two ranks apart: a fusion (rarity as before);
  - exactly ten shards of one rank: a relic from shards (the old hold-to-fuse on shards still works);
  - 3+ of one artifact material (by the material's repair item): an artifact. Relic shards beside it
    raise its rank: three or more of a rank make it that rank (never below the material's minimum).
    Beginning takes only three of the material; the rest stays in the Hearth (rf310).
  - Elements (the altar's rings, at most five): the relics' elements, or the shards' `element:`
    affinities and an elemental material's.
  - It scans 6 blocks around itself every two seconds; the screen lists the stations found, the tier,
    what the contents make, and what's missing. "Begin" hands out the **workpiece**.
- **The workpiece** (`item/WorkpieceItem`, NBT `Work`, `workshop.WorkpieceNbt`): its `WorkState` (kind,
  rarity, seed, elements, tier, stage scores, pattern, picks, strengths, medium, hardness,
  brittleness, synergies, reheats), its inputs (for the finish or the shatter), the artifact material,
  and when it was heated. It cools over two minutes (`COOL_TICKS`); below 30% the anvil and trough
  won't take it, and the furnace reheats it for a fuel item and 5% of its purity. While hot (30%+) it
  burns a player (1 a second) unless they hold **forge tongs** in either hand. Its tooltip shows every
  score, the next station and its heat; its billet glows in its heat's colour, its rune in its rank's.
- **Stages** (`core.workshop.Stage`): heat, shape, resonance (only with 2+ elements), inscribe, quench,
  in order, each at its station within 6 blocks of a Hearth, with the workpiece in either hand. The
  server opens the stage (`StageOpenPacket`); the client plays it and reports (`StageResultPacket`); the
  server checks it opened that stage at that station for that player, clamps the scores and records
  them. Hits, pumps, rings and runes are sent as `ForgeFxPacket`s so everyone nearby sees sparks and
  hears the work. Network protocol 9.
  1. **Heat** (`HeatGame`, 15 s, costs one coal or charcoal): each pump adds 0.04 over a few ticks; the
     fire cools by 0.002 + 0.006 x temperature a tick, so about three pumps a second hold the band at
     0.62 (half-width 0.09 x window, narrower by up to 45% for volatile elements, which also flare up).
     Purity is time in the band (70% of the run is full). Two seconds above 1.0 is a meltdown.
  2. **Shape** (`AnvilGame`): pick the pattern first (an artifact's kind among those its material and
     rank allow; a fusion's delivery family among those its inputs bring, or none; nothing for shards),
     then eight strikes on a sweeping marker, quickening 7% a strike; inner third perfect, rest of the
     window good. Form is the mean strike times 0.85 + 0.15 x the longest streak's share. The lean
     makes deliveries in that family eight times likelier (`Fusion.Options`).
  3. **Resonance** (`ResonanceGame`, 20 s or sealed early): a ring per element; clashing pairs (negative
     synergy) drift each other; lined-up synergy pairs drift at half speed. Stability is the mean
     alignment plus 5% per lined-up synergy pair. Clashing rings left out of line build strain; full
     strain collapses the altar (the work shatters). A Fabled or Mythic work sealed under 45% stability
     forms one rank lower (the old "partial formation").
  4. **Inscribe** (`Rune`): one rune per affix slot up to three (an artifact), or two runes (a relic).
     Precision is accuracy times coverage squared. 80%+ offers three candidates, 55%+ two, else the
     roll: an artifact's affix for that slot (`ArtifactGenerator.choices`), or for a relic one of three
     whole-relic variants (seed salted 0, 1, 2) shown by name, delivery, payloads and elements.
     Strength pulls the slot's affix rolls up (to a third of the way to the top) or down (by up to a
     fifth) (`ArtifactGenerator.inscribe`).
  5. **Quench** (`QuenchGame`): an interrupted quench. Hold to dip the work, let go to lift it. In the
     trough the skin cools fast and the core lags; lifted, the core's heat soaks back and the gap
     closes. A gap wider than the medium's line (tolerance x (0.4 + core)) strains the work, and
     strain is brittleness. Hardness comes from how fast the core falls through the hardening band
     (0.5 to 0.2) against a plunge held throughout: hold it under for the hardest, most strained
     work; pulse it (lift at the line, dip again at 70% of it) for nearly as hard and sound. The
     score is the shortfall from that pulsed par plus strain, within the tier's window. After 30 s
     the work drops in on its own. Water (rate 1, line 0.16); oil (0.55, 0.13; shrugs off light
     strain, 0.9 hardness, 97% potency); essence (1.15, 0.13; uses a relic shard; 105% hardness,
     104% potency, infuses the work's leading element, which an artifact takes as its element; the
     most brittle). The client sends the tick of each dip and lift; the server replays them.
- **Outcome** (`core.workshop.Grading`): quality from the weighted mean (purity 1, form 1, stability 1,
  strength 0.8, quench 1.2): Perfect 0.93, Masterwork 0.82, Fine 0.64, Plain 0.42, else Flawed. Perfect
  promotes the rarity if the tier allows. Flaws: one for Flawed, one each for brittleness 0.5 and 0.8,
  two at most. Artifacts get the quality, the picked affixes, the inscription and flaw affixes
  (`flaw_cracked|warped|dull|clouded|brittle`: -1..-3 to an attribute; never rolled otherwise). Relics
  get potency x quality x (0.96 + 0.08 hardness) x medium x (1 + 2% per synergy) x (1 - 4% per flaw),
  kept in 0.6..1.45. Assimilation XP: 25 x 2^rank x quality. A shattered work leaves half its inputs
  as shards of its lowest input rank (relics), or half its materials back (artifacts).
- **Accessibility** (client config): `forgeWindow` (1 to 2) widens every window; `forgeSkip` adds a Skip
  button that finishes the work at once as Plain (no flaws, no promotion).
- **3D worn armour:** `tools/gen_armor_model.py` (with `tools/armor_kit.py`) writes
  `client/armor/ArtifactArmorMesh`: one style per armour class, each vanilla's armour shell per slot
  plus its own pieces, children of the vanilla parts so they follow the pose.
  - cloth: a pointed hood with a falling tail, a robe with cowl, shoulder mantles, bell sleeves, a sash
    and a skirt to the knee; baggy trousers; slippers with curled toes.
  - leather: a cap with ear flaps and a feather, a jerkin with a fur collar, shoulder pads, a
    bandolier, a belt with pouch and knife, laced bracers; breeches with thigh straps and pouches;
    cuffed boots.
  - chain: a conical nasal helm over a mail coif and curtain, mail under a tabard with a cross, a
    belted mail skirt; chausses with garters and knee cops; shoes with spurs.
  - scale: a lamellar helm with finial, tassel and two tiers of neck lames, a scale coat with stepped
    shoulder lames, a sash and split skirt flaps; scale leggings; boots with shin plates.
  - plate: a knight's helm with a pointed visor, bevor and plume, a ridged breastplate, three faulds,
    stepped pauldrons, couters, vambraces, straps crossing the back; tassets and knee cops; sabatons.
  - heavy: a horned, crowned great helm with a cross slit, a gorget, a bossed breastplate, huge
    three-tier spiked pauldrons, wide faulds, flared gauntlets; double tassets; big sabatons, greaves
    and spurs, in a darker, riveted steel.
  Textures `textures/models/armor/artifact_<slot>_<class>.png` (greyscale, tinted by material; 64x64,
  or 128x128 where a slot's pieces need the room) with `artifact_<slot>_<class>_overlay_<rarity>.png`:
  the rank trim, plus details that keep their own colour on every rank (leather straps, brass buckles,
  fur, horn, steel spurs) and pieces painted in the rank's colour (the cloth sash, the leather
  feather, the tabard, the scale sash and tassel, the plume). `ArtifactArmorItem` returns them from
  `getArmorTexture` and `client/armor/ArtifactArmorModels` the model (layers
  `relicforge:artifact_armor_<class>`, registered in `ClientRegistration`); an unmade piece wears plate.
  The generator asserts that every piece's UVs are clear, nothing floats or sticks out more than 2.75
  px, and no two faces of a worn set are coplanar (no z-fighting). Preview: `tools/preview/armor_worn.png`.
- **3D items and blocks:** `tools/gen_item_models.py` builds the relic (a gem in a claw mount), the
  shard cluster, the Facsimile plate, sinew, tooth and eye, the Mutant carapace and heart, the
  workpiece and the tongs, and the six workshop blocks (textures in `textures/item/model/` and
  `textures/block/workshop/`). The spawn eggs keep the vanilla template. Previews in `tools/preview/`.

**Built (rf38).** Polish after the first playtest. The bellows band drifts and is narrower (harder);
Forge Flux, blaze powder and mastery widen stage windows so a Crude workshop can still reach a
Masterwork; the Forge Anvil repairs damaged gear with its material (25/34/50% by tier, no levels);
a heat HUD and item bar show how long the work stays workable; the Smith's Guide explains the
whole system and is given on first login; every workshop screen scales to fit and keeps its hint
under the panel; long messages go to chat; the Hearth shows how to reach the next rank. See
HANDOFF.md, rf38.

**Built (rf57): the Smith's Guide as a picture book.** Every page is one live picture with a caption of
at most four lines under it, instead of pages of text. The pictures are demonstrations, not
screenshots: the stage pages play the real minigames (`HeatGame`, `AnvilGame`, `ResonanceGame`,
`Rune`, `QuenchGame`) with a bot at the controls, item icons are real stacks with tooltips, and the
Facsimile pages show live rolled bodies turning. The book lives in `core/guide` (pure Java, drawn on
a `Canvas`), so it is unit-tested and previewable; the client only supplies `GuiCanvas`. Thirteen
chapters, forty pages. See HANDOFF.md, rf57.

**Built (rf39).** The quench is two parts: plunge at the mark, then hold the work level for five
seconds against the boiling (A/D or the mouse); 60% timing, 40% steadiness, and a crooked hold
leaves it softer and more brittle. Upgraded stations have their own models: real metal, glowing
inlays in the tier's colour, and diamonds or netherite hovering over them. Overlapping textures
fixed across all models. See HANDOFF.md, rf39.

**Built (rf43).** The quench is now an interrupted quench in place of rf39's plunge and hold: dip
and lift the work to keep the skin-to-core gap under the medium's line while bringing the core
through the hardening band fast. Holding it under is hardest and most brittle; pulsing is the
craft. The server replays the dips. See HANDOFF.md, rf43.

### 6. Build order (proposed)

1. **Effect rules (core):** triggers, scopes, actions and profile modifiers; payoffs as recipes; the
   explainer reads rules. Existing behaviour is unchanged and tested.
2. **Stats and level:** attributes, derived stats, Assimilation XP, the character sheet, and relic
   scaling.
3. **Artifacts:** genome and axes (base, material, affix), items for all four categories, trinket
   slots and Curios support, sets, Facsimile remains, and loot hooks.
4. **The forge workshop:** the stations, the workpiece, the five minigames, and moving relic forging
   onto it (the mana dial retires). Built in rf37.
5. **Models and polish:** 3D item models from a generator, plus balance. (Started out of order in
   rf36, before the workshop: see below.)

**Built (rf36), step 5, first pass** (asked for ahead of step 4):
- **3D artifact models:** `tools/gen_artifact_models.py` builds every artifact kind from cuboids, as
  `gen_conjured_models.py` does for conjured forms: longsword, war axe, warhammer, winged spear,
  recurve bow (rest plus three draw frames with a nocked arrow), pick, spade, hatchet, hoe, great helm,
  cuirass with pauldrons, cuisses, sabatons, signet ring, medallion amulet and diamond talisman.
  Textures are in `textures/item/artifact/model/`: `metal` and `dark` take tintindex 0 (the material's
  colour), `trim` and `gem` tintindex 1 (the rank's), gems are full-bright; wood, leather, string and
  fletching are untinted. `ArtifactColors.tint` is unchanged. Weapons and tools use the conjured
  forms' handheld transforms; armour and trinkets are shown three-quarter on, front toward you.
  `gen_artifacts.py` still draws the flat sprites but no longer writes the `artifact_<kind>` models
  (`WRITE_FLAT_MODELS`). Worn armour still renders with the tinted vanilla-layout layers.
- **Curios:** data plus reflection, no build dependency. Rings, amulets and charms are tagged
  `curios:ring`, `curios:necklace` and `curios:charm`; `data/relicforge/curios/entities/relicforge.json`
  gives players those slots. `compat.CuriosCompat.withCurios` adds artifacts worn in Curios slots to
  the trinkets `ArtifactLoadout` counts (both sides), never more of a kind than the core's own slots
  hold (two rings, an amulet, a charm), so wearing both ways adds nothing. The Spatial Core's own
  trinket slots stay.
- **Balance:** an audit of every kind, material and rank against vanilla found the numbers well
  calibrated: a Fine (quality scale 1) piece matches its vanilla tier (iron, gold, diamond and
  netherite swords, plate sets, durability). Pinned by `ArtifactTest.finePiecesTrackTheirVanillaTier`
  and `droppedArmourNeverPassesTheArmourCap`. Observations left for playtesting: drops average about
  7% under vanilla parity before rank and affixes (70% roll Flawed or Plain); gold tools last 75 uses
  against vanilla's 32; artifact bows scale durability with material (a netherite bow lasts ~3,000
  shots); a Mythic Masterwork carapace set reaches about 30 armour (vanilla's cap) with 12 toughness.
  The Mutant's health now scales with its party (below).

## The Backrooms (built in rf60)

The Facsimiles' home: an endless office, Level 0, in its own dimension (`relicforge:backrooms`).
- **Getting in:** a rare noclip (6% when suffocating in a wall, 10% when falling into the void), a Facsimile's grab
  (6% per squeeze) or its killing blow (25%: you wake inside at 30% health). Your way home is saved where you left.
- **Getting out:** rare EXIT office doors (every other office door is locked). Dying respawns you normally.
- **Safety (rf318):** the chances and an off switch are server config (`backrooms.*`). Nobody falls in from the Annex or
  the pocket realm. Every level is sealed above its top, and anyone found up there is put back inside; ground round a
  player who logged out holds still until they return, and a redraw never leaves a player inside a wall.
- **Layout** (`core.backrooms.BackroomsLayout`, a pure function of the world seed): eight stacked floors, cells 4 to
  9 blocks cut per 72-block region so no grid repeats, every floor connected, holes that drop to the floor below.
  Each region and floor has a mood: halls, maze, open plan with pillars, dark (dead and flickering lights, more
  Facsimiles) or cramped (low ceilings), and one of three wallpapers.
- **Strangeness** (set pieces, about one region in four per floor): the Penrose stairwell that climbs forever, an
  atrium of three flights where one hangs upside-down, a closet bigger on the inside, a hall that repeats however far
  you walk, and an upside-down room. They use folds: invisible, seamless relative teleports, tested so nothing you
  can see changes as you pass one. Folds carry whatever steps into them, so a Facsimile on your heels follows you.
  Since rf136 also, without folds: a cubicle farm (partitions, desks, chairs, dead monitors, now and then one on), a
  flooded room a block deep, a gallery of doors (one in three has an exit among them) and a room with stairs to
  nowhere.
- **Wear** (rf136, plain halls only): leaks (a stained ceiling tile that drips, water streaks down the wall, the carpet
  damp under it and soaked at the heart), fallen-out ceiling tiles, ceiling and wall vents, outlets above the
  baseboard, paper torn away in a strip down two or three blocks on one face of the wall, the torn strip hanging off
  its foot (rf371). Dark and cramped regions are the worst kept, open plan the best.
- **Rooms** (2026-10-25, generation steps 1-2): about half the cells are shaped inside their walls (a stub of wall
  part way across, a corner boxed in, a wall thickened with niches, a pair of pillars either side of the light, now and
  then a sealed office in the middle of the room with a door that won't open). Things hang on the walls: clocks stopped
  at twenty past four, posters, prints, corkboards, whiteboards, evacuation plans that aren't of this floor, fire
  alarms, extinguishers, thermostats, light switches beside doorways. Furniture stands along one wall (filing
  cabinets, vending machines, water coolers, copiers, waiting-room chairs, archive boxes, stacked chairs, coat stands,
  desks) or in the middle (a pod of desks, one chair facing nowhere, a dead fern, boxes, rarely four chairs round
  nothing). Some rooms are crooked runs of cells; now and then a corridor runs straight across a region, or a great
  hall of pillars opens up under lights that mostly don't work; some rooms are two storeys tall, the floor above
  reduced to a ledge round the walls (generation steps 3-4). New layouts only appear where ground is first drawn or a
  region shuffles, so nothing changes underfoot. The School, Hotel, Boiler Rooms and Mall hang the same fittings on
  their own walls (fire alarms, extinguishers, floor plans, posters or prints, clocks, thermostats).
- **Inhabitants:** two Facsimiles kept within 48 blocks of each player (three in dark regions), spawned out of sight.
- **Look and sound:** no sky, close yellow-grey fog, fluorescent panels that buzz and flicker, a constant 120 Hz
  ballast hum and, now and then, something far off (a thud, footsteps, a door).
- **Always changing** (rf144): each region (72 blocks) has an epoch; a region nobody has been near for 5-10 minutes
  redraws itself as new rooms (doorways between regions never move, so it all stays connected). Regions where
  players have built hold still. Out of sight, walls open into doorways, doorways wall up where there's a way round,
  and lights die or come back; you hear a door slam somewhere. Every 20-40 minutes a big shift: the lights stutter,
  something thuds, and everything nobody is near rearranges at once.
- **Deeper levels** (rf150): some of the locked-looking doors open onto another level, and the door you come out
  of leads back. **The Parkade**: endless concrete decks under sodium lamps, painted bays, a dead car here and
  there, ramps between decks, stairwell doors. **The Boiler Rooms**: hot brick corridors and halls two storeys
  high round roaring boilers, catwalks, pipes, steam vents that scald, and the heat makes you hungry. **The Pool
  Rooms**: white-tiled halls and arches, still shallow pools, chutes of water falling to the storey below. Each has
  its own fog, hum and far-off noises, and shifts like the Lobby. Noclipping inside the Backrooms drops you into a
  neighbouring level.
- **Mimics** (rf151): the Backrooms watch where you spend time (where you sleep, open chests, craft, build) and
  copy it. Somewhere ahead in the Lobby, a room appears that you know: your base, rebuilt in carpet and yellow
  wallpaper, beds and chests turned to desks, furnaces to monitors, torches to ceiling panels, and wrong (mirrored,
  turned, too tall, too long, a door where there wasn't one). Mostly your own haunts, now and then someone else's
  ("Someone lived here"). Sometimes something waits inside wearing a familiar shape. Copies hold blocks only,
  never items, and always have a way in and out.
- **Fresh ground** (rf153): ground a fold takes no longer grows back as it was. New ground grows in from
  somewhere far off in the same world, raised or sunk to meet the edges of the hole: a fold in a meadow might
  grow back birch and a pumpkin patch, or a scrap of cave. Near anything players built, only the ground itself
  grows back. Rarely (mostly after Fabled and Mythic folds), the Backrooms seep in instead: the ground that was
  taken grows back as itself made of the Backrooms (damp carpet on top, ceiling tiles and panels under overhangs,
  wallpaper where it faces the air) and slightly wrong (mirrored, heaved up or sunk a block, slipped sideways), with
  an unlocked door standing in one open spot that opens onto the Lobby. After three days the world grows over it.
  Doors anchored to a fold leak violet motes round their edges, and shimmer when open.
- **Four more levels** (rf158), through the same doors. **The Mall**: three storeys of a dead shopping centre,
  tiled concourses past dark shop windows, pulled-down shutters and unlit signs, dead shrubs in planters, an
  atrium open through every storey with glass balustrades, escalators and a dry fountain, and muzak playing to
  no one. **The Hotel**: the same red-carpeted corridor on four storeys, damask and dark wainscot, brass sconces,
  numbered doors that are all locked, lift doors (some of them lead elsewhere), and now and then a ballroom two
  storeys high under chandeliers. **The School**: corridors of lockers, classrooms of desks facing a chalkboard,
  a gym with a balcony round it, and a bell that rings for a lesson that never starts. **The Library**: tall
  oak-panelled rooms whose walls are bookcases, stacks, reading rooms of green-shaded lamps, and great halls with
  a gallery. Each has its own fog, hum and far-off noises. The Lobby leads to all seven; the others lead to the
  Lobby and the levels that fit them (the Parkade to the Mall and the Hotel, the School to the Library).
- **Deeper still** (rf161). **The Parkade** has a roof: open parking under a dark that never ends, giant concrete
  columns going up past where the light gives out, lamps strapped to their sides; its cars are life size now.
  **The Hotel**'s dead ends are guest rooms you can walk into: a double bed under a painting (or a mirror),
  nightstands with fringed lamps, a wardrobe, a writing desk, an armchair drawn up to a marble fireplace that is
  burning with nobody to light it, a rug and a chandelier. **The Boiler Rooms** have processing plants (rf164): conveyor
  lines on wet red tile running with nobody at them, fed out of chutes in the ceiling, through a band saw and under a
  press into a curtained hatch. What they make has no name: pale veined lumps halved and pressed into stamped
  bricks, milky orbs pressed into tins; trays of tins labelled with nothing but an eye, papered parcels, stacked
  where nobody collects them. Wrapped forms hang from an overhead rail, dripping, some lowered into scalding vats;
  a strip curtain splits the floor. The belts carry you too, the saw cuts whoever stands on it, the press stamps
  whatever is under it. **The Mall**'s
  shops are fitted out (clothes shops, arcades still lit and chirping, eateries with counters and tables), big
  crossings are food courts, payphones ring now and then, and some atriums hold a carousel instead of a fountain.
  Its mannequins turn to face you while you aren't looking; some shops hold nothing but a crowd of them.
- **Department Heads** (rf279 step 1, rf282 step 2, rf289 step 3, rf291 step 4, rf292 step 5; design in project files backrooms/bosses/): each level's boss, a Mutant
  Facsimile built out of its level (fixture parts drawn in the level's own block textures), fighting with its room
  (room moves from its parts), stripping the room at each stage, carrying two relics of the level's provenance
  (axis entries with an `origin` that roll nowhere else) and leaving one of them. It waits in a lair (the Lobby's
  Unfinished Room) that holds still while it lives and closes when it dies; a Requisition calls a fresh one. Each level
  plugs in a BossSheet, a RoomMoves and a `LevelPlan.lairArena`. Built: the Lobby's Custodian; the Parkade's
  Attendant, the Boiler Rooms' Foreman and the Pool Rooms' Lifeguard; the Mall's Floorwalker and the Hotel's Night
  Manager; the School's Principal and the Library's Archivist. Polish package 10: a Head resets (top of its current stage,
  adds and room tricks cleared, damage forgotten) after 8 s with nobody in its room; a target 6+ blocks out of the room
  for 3 s is let go, and blows from that far out don't land; its bar shows only to players in its room (and its target);
  each Head has its own subtitled voice over the Mutant's growl, and a defeat plays a "department closed" sting. Polish package 11: every
  warning is drawn on the client as glowing shapes (rings, fans, lanes, hazard boxes, wall ghosts, lit doorways, tags
  over heads, chalk shapes, cords, the barrier arm, falling chandeliers, flying cards and balls) from one packet per
  tell, so it shows with Particles on Minimal and pulses faster in its last quarter; landings flash and shake the
  screen; every move sounds as a layered cue whose subtitle says what the Head is doing ("Barrier arm swings"). Loot (rf292): a name badge (its title, the day, its
  level's colour; pins on in the Spatial Core's charm slot for show; the Ledger's Unmade page shows the world's last
  twelve), two of its level's material, and its relic. The eight materials are the **Fixtures**, artifact materials that
  drop off nothing else (tier 3, modest, each leaning its room's way; one set with no bonus yet, a rule per level later),
  and a Requisition (seven remains, the material, a Rare shard) calls a fresh boss on its level. The Smith's Guide has a
  torn staff notice in the building's voice, a page of who's who, what they leave and the Requisition.
- **The Abyss** (Abyss step 1; design in project files backrooms/abyss/abyss-design.md, answers 96-110 all A): the
  Premises' reservoir, its own level (`relicforge:abyss`, 384 tall, `core.backrooms.AbyssLevel`). Water with no surface
  and no floor: it loops every 288 blocks. Everything is drawn from `y mod 288`, so the bottom 96 blocks and the top 96
  are the same blocks; swim below y 48 and you come out at y 336, and the other way, as one of the Backrooms' folds
  (nothing you can see changes, and riders go round with their mounts). Changes you make in either shared band are
  copied to the other; nothing with contents can be placed there. Creatures near a fold line are drawn again where they
  show from the other side. Close dark teal fog (36 blocks); Distant Horizons steps aside as in the Annex. In the water:
  diving bells (a riveted shell over a moon pool, five blocks of air, a bench, bulbs, portholes, lamps round the crown;
  some have a hatch: most locked, some onto the Pool Rooms, a few the way out), upturned lifeboats with air under the
  hull and a lamp in each side, chains hung with air bladders (burst one, by hitting or using it, for a third of your
  air; it refills slowly), lamps on long chains, buoys. Air thins out away from the middle of the level, where you
  arrive. Way in: the middle of a Pool Rooms hall's deep end is a drain grate that pulls you down when you swim onto it
  (not in the Lifeguard's lair); you come out under a bell. Regions drift when they shuffle; nothing walks there yet
  (the Sunken Facsimiles move in at step 3). `/relicforge backrooms go abyss`, `/relicforge backrooms drain`.
  Step 2 (rf365) hangs more in the water. Pump halls: dry brick machine rooms (two pumps with glowing fireboxes,
  flywheels, valves, pipes, bulbs, portholes down both sides, lamps outside), entered through a moon pool in the floor,
  some with a hatch like the bells'. Sunken floors: a slab of the Lobby, the Hotel, the Mall, the School, the Parkade or
  the Library broken off and hanging at a tilt, flooded, with its own walls, furniture and lights, its ceiling half
  fallen in, the concrete it broke away with under it. Cables and chains hanging from nowhere, some with bare bulbs,
  lit or dead; a lone chandelier. Some regions are a cable forest (most cells thick with cables) or a chandelier field
  (hotel chandeliers on long chains, some in grand clusters of five). Now and then a region's middle runs right round
  the loop: the Riser, a concrete column with a lift shaft inside, a landing every 48 blocks (the same landing, a little
  different each time), a lift car waiting at each whose controls ride you up a landing (sneak-use: down), a ladder with
  grates to rest on, a little room on its side whose floor opens onto the water (the way in and out), lamps up its
  outside; or an anchor chain, links eighteen blocks tall falling forever with lamps hung off them, and once a loop an
  anchor with lamps under its stock. Furniture, lamps and fittings can stand in water now (waterlogged), so nothing
  under water holds a dry pocket to breathe in.
  Step 3 (rf367) moves the Sunken Facsimiles in. In the Abyss they're kept round each player as the Lobby keeps its
  Facsimiles (two, three in the dark), out of sight in open water above, below and all round, and big ones far more
  often. Half are fish and eels; the rest are the Abyss's own: bells (jellyfish with someone's arms and legs trailing
  under them among stinging tendrils and a face hanging upside down in the middle; they drift on the beat of the bell,
  sting what touches them and light up once they've seen you), schools of fry (four to eight small fish with one face
  each that swim as one and bite harder in the dark), crawlers (crabs with pincers that climb walls and chains and hang
  on them) and anglers (that hang back at the edge of their lure's light and only come for you once you're close).
  Glow squid are the only other life. Water mimics hide in the open water as a buoy, a small upside-down boat, a lamp
  or a chair on a cable, or an air pocket under a hull that is really water (its bubbles sink). In the overworld,
  Sunken Facsimiles now spawn only deep in the ocean, half as often; one that drags or kills you takes you to the Abyss,
  and drowning deep in deep ocean can now and then noclip you there. The Rebreather, a utility artifact made of
  Facsimile gills, gives back air under water and halves how fast you lose it while held. The Abyss's water fog is
  kept dark (rf366: vanilla's water vision had brightened it to teal), and the specks drifting in it are silt-grey, not violet.
  Crawlers swim like crabs (rf368): claws folded in, legs paddling; on a wall or the floor they walk.
  Step 4 (rf369) adds the second batch of structures. Filter screens: grilles three layers high standing across runs
  of four regions (hundreds of blocks), the same through every shuffle, clogged on one face with furniture of every
  level, signs and the processing plants' lumps, and now and then a shut Lost Property container of some floor. The
  Aquarium tunnel: a carpeted glass tube on steel ribs, dry inside, benches and placards facing the glass, a moon pool
  by each end. Drowned escalators: a scrap of Mall floor heaped with silt, then two lanes of steps down a whole layer
  into the dark, still running (they carry you down and shed silt). Whale falls: a dead Mutant picked to the bones on
  a raft of silt, ribs standing up like a frame, lamps on cables over it, heaps of picked parts to sift once (fangs,
  scales, ribs, flukes, rarely a megalodon jaw), and fry and crabs come to feed when you're near. Sunken pools: a tiled
  pool room broken off at one end, the diving board pointing out into nothing; about a third have a drain that pulls
  you back up into the Pool Rooms. Bubble vents: gratings in nothing whose current carries you up most of a layer,
  with air to breathe in the thick of it. Lifeboats were reshaped (Jams): a pointed orange hull with a white stripe and
  grey fenders over a pocket only head-high, and solid props now hide the water against them, so the hull no longer
  looks like running water. Drowned mimics (copies of player bases) were skipped (Jams).
  Step 5 (rf372) is the Leviathan, the Abyss's Department Head: an eel-bodied Sunken Facsimile sixty to ninety blocks
  long, a link of grown torso at a time thinning to the tail, one of the sea heads at boss size, what's left of people
  down its flanks and the building lodged in it (a lit EXIT sign on a stalk for a lure, a lift car in its throat, a
  chandelier hooked through a fin, pipes down its spine, a filter screen grown in like a gill). Its lair is the Sump, a
  concrete funnel down to a grate over the impeller that keeps the water moving, one in about nine regions. Coming into
  a Sump's region wakes it, and it hunts you in open water first: circling out past the fog, lunging out of it, coiling
  round you, diving away to come back from the other end of the loop, and calling, which bursts the air near you. At two
  thirds it goes home to the Sump, where the impeller pulls you down to the grate (turning the funnel's valves eases
  it), it bites out the lamps and tears the funnel open. At a third its bite swallows you: you're held inside its head,
  losing air and health, your blows count double, and enough damage gets you spat out; too slow and it digests you.
  Its back is armoured from above. Loot is its level's badge and Abyss relics; its own material comes with step 6.
  Step 6 (rf373) is its loot and story. Its relics carry the Abyss's own entries: Swallow (a lunge with ghost jaws that
  carries what it catches), the Lure, the Coil, Crushing Depth, Sounding and the Recirculated motif, and its boon lets
  you breathe and see under water. A relic with any of them raises a small Leviathan as its sea Behemoth, which coils
  instead of slamming. It leaves baleen (the ninth Fixture, breath and sight under water), and its jaw to whoever hurt
  it most; a Requisition calls it up again. The guide gains a Torn Page from someone who went down the drain (the wet in
  the Lobby's carpet comes up from somewhere) and the reservoir's own staff notice, and three advancements: Deep End,
  Recirculated (go round the loop) and Intake.

## Relic panels (built in rf83)

User's ask: complex relic effects (fold, necromancy) shouldn't depend on prebuilt screens; UI should be generated on the
fly so relics and artifacts can offer deeper choices.

- A part of a relic with options describes a **page** (core `ui/panel`): a tree of widgets (column, row, heading, text,
  button, choice, toggle, slider, input, gauge, preview, strip, spacer), texts as translation keys. The server builds the
  panel; one client screen draws any panel; every use comes back as a `PanelAction` (page, widget, value).
- **Safety:** an action is checked against the panel as the server would build it at that moment (the widget exists, is
  enabled, the value is one it offers), then the part applies it and still checks the world. "View" widgets (which room
  is open) only change what the player sees, kept per player and page source.
- **Hooks:** a rite implements `RiteHandler.panel` and `apply` (like `actions` for cast bindings); anything else registers
  a `RelicPanels.PageSource`. Opening: G for the selected core relic, or sneak-use a relic in hand.
- **Pages so far:** the ossuary (necromancy) and rooms (pocket realm: name, access, unfold from the threshold or inside).
- **Look:** walnut and brass frame, the relic's colour as accent, animated open and tab change, hover glow, confirm-twice
  danger buttons, 3D previews.
- **Live (rf527):** a panel on screen keeps itself current. The client tells the server when it opens and closes
  (`PanelWatchPacket`); while it's up the server rebuilds it every 5 ticks and sends it again only when it changed
  (cooldowns counting down, a Prism's charge, rooms filling up), at most once a second for a very large panel. Every page
  is live this way; a page needs nothing extra, just build from the world as it is.

## Runic Awling (designed rf83; Jams's answers 2026-10-07)

Carve runes into the world with an **Awl** (a new artifact kind, tool category; material sets rune tier, rank sets runes
per array and live arrays, affixes unlock rune families). Using it on a block face opens the face's **slate** (a panel
page showing the face's texture under a hex dot lattice); drag between dots to draw strokes, each read as a rune by its
turn sequence, so rotation and direction don't matter. Runes are datapack JSON.
- **Language:** an array reads as clauses, **When** (ward, tripwire, pressure, sight, pulse, signal-in, struck), **Who**
  (kind, side, pick), **What** (emit the focus's payload, bolts, spikes, snares, pull, push, redstone, move blocks, ferry
  items, farm, craft) and **How** (amplify, repeat, delay, fork, aim, hold). Arrays link by signal runes with AND/OR/NOT,
  count and latch runes, which is how machines get logic. A full Hex-style stack language comes later as a Mythic awl unlock.
- **Power:** a **focus relic** sits in the array's socket as a real item on the block (out of the core while set) and
  supplies element, damage and payload through `CastProfile`; Mana poured in (hold use) or shards charge it.
- **Constructs:** traps (the block heaves, the payload bursts out), turrets (the top block of a pillar lifts and turns,
  recoils on firing the focus's projectile), machines (redstone in/out, block movers, item ferries, and full automation:
  farming and crafting runes).
- **Physical VFX:** carving cuts real grooves with dust and chips; charging fills the grooves with the focus's substance
  (flowing water or blood, ice crystals, embers, cracks, bent air, bone spurs); runes drain as the charge drops.
- **Limits:** runes per array 6/9/12/16/24 by awl rank, 4-12 live arrays per player, 4 links per array, a shared budget
  of 64 array executions per tick per level (round robin), at most one firing per 5 ticks per array, signal loops wait a
  tick. Carving checks build permission like folds; arrays never hurt their carver; inscriptions live in chunk data by
  block and face.
- **Rune core (built rf85):** `core/rune` (see HANDOFF rf85); runes are datapack JSON from `tools/gen_runes.py`.
- **Awl, slate and carving (built rf90):** see HANDOFF rf90.
- **Runtime and traps (built rf92):** see HANDOFF rf92.
- **Turrets (built rf94):** see HANDOFF rf94.
- **Machines (built rf102):** see HANDOFF rf102. Machine runes run once per firing; redstone and light go through an invisible field block in front of the face; every moved item is seen flying.
- **Build order:** panels (rf83), rune core (rf85), awl + slate + carving (rf90), runtime + traps (rf92), turrets (rf94), machines, Smith's Guide pages.
- **Armour awling (rf149):** any awl carves the armour piece held in the off hand. A worn array fires from its wearer on
  what happens to them (struck, landing a blow, casting, burning, falling low, a creature near or in sight, a pulse),
  casts its focus as the wearer, or mends, hardens or quickens them; it spends the charge poured into the piece. No block
  triggers or machine runes; 4-10 runes by rank. See HANDOFF rf149.
- **Flesh awling (rf149):** a Sanguine awl cuts arrays into living bodies: your own, your pets' and thralls', unowned
  animals'. It runs on blood: cutting hurts, each rune held costs half a heart of most health, each firing costs health
  (never below one heart); it hits 1.3x and rests 0.7x as long, and it dies with the body. Runes show as glowing scars.

- **Wild traps** (rf148, Jams 2026-10-08: "randomly generated runic awl carved traps that spawn in the world"): ruins
  carve arrays into themselves. Datapack `relicforge/rune_trap/*.json` are trap blueprints (spot: floor, wall or
  ceiling; rune slots with alternatives `a|b` and chances `x?0.3`; linked arrays such as walls that hear a plate's
  signal), `relicforge/rune_trap_site/*.json` say where (#relicforge:rune_trap/* structure tags since rf301, monster-room spawners, the
  Backrooms), how many per chunk and how dangerous. The planner picks runes the rolled focus relic can serve, gives
  it an awl that cuts them (rank from danger and rune count) and lays the strokes out on the slate like a carver.
  A wild array is an ordinary array whose carver is the world: it hunts players whatever the PvP setting, ignores
  monsters, runs dry as it fires, and is disarmed by lifting out its relic (the loot) or scraping it with an awl.
  Only an awl gets the relic out: breaking or blasting the stone loses it (rf158).
- **Runeworks** (rf350, steps 1-2 of the design in project files automation/runeworks-design.md; Jams 2026-10-14:
  "componentized ... more player driven engineering"): modules are grand arrays whose keystone rune (Crush, Wash,
  Sift, Kiln, Cistern, Anchor) completes a parametric shape of frame blocks (block tags `relicforge:works/<tier>`, a
  module works at its weakest block's tier; bigger is faster). Intake and Outflow faces move items into and out of the
  module or container they're carved on (Filter, Measure, Split, Overflow steer them; any gate trigger turns them off),
  Channels carry items face to face, Conduits carry Mana from Kilns to spenders and Cisterns. Ore line: crush 1.5,
  crush and wash 2 per raw ore, slurry to byproducts at the Sifter; grit smelts to its metal anywhere. Anchors keep
  9 chunks loaded for Mana (server config). Works faces don't count as live arrays; modules are capped by awl rank.
  Step 3 (rf351): Millstone, Press, Mould, Chiller, Still and Cauldron; Troughs carry fluids (water, lava, other mods'
  fluids, and Runeworks' molten metal and brew) between ports; the chain reaches 2.5 per raw ore through a Cauldron's
  purifier (2.25 milled at Resonant before it); a Cauldron steeps reagents into Plain brews (hand brewing keeps Fine to
  Perfect). A focus relic's element bends its module (data `relicforge/works_focus/<element>.json`); modules side by
  side with synergising foci run 15% faster, clashing ones make steam (faster, twice the Mana, the keystone cracks after
  3000 cycles), and a Kiln with heat warms its neighbours.
  Grit and dusts also smelt in a blast furnace (rf352), and the Smith's Guide shows every module shape as a turning 3D model.
  Step 4 (rf353): an Etcher (frame blocks round an Inscription Table) tempers, recasts or scours gear for Mana and shards,
  each etching half again the last, steered by an element flask, never a rank-up; by hand it offers 2-3 candidates.
  Appraise and Cull ports split gear by a framed mark and a bar, so reroll loops are built from ordinary ports. A
  Reliquary (four pillars round a block) condenses ten shards into a relic and feeds relics to the one framed on it.
  Step 5 (rf354): a Bore (a flat ring round a hole 1 or 3 wide) mines the column under it with its frame tier's pick
  until bedrock, protection or a block too hard; a Reaper (a ring round a field of up to 81 cells) harvests and replants
  crops, cane, cactus, bamboo, melons, pumpkins and whole trees, and plants seeds and saplings fed to it; a Gather port
  picks dropped items up. Rubbings copy a carved face, or a whole module, to carve again for 2 Mana a stroke. G opens
  the works face you look at; holding an awl, nearby modules show what they're doing.
  Polish (rf355): a formed module's frame is cut with glowing inscriptions (a trim round the machine's outline and a
  mirrored sigil per face, more cuts per frame tier) in a colour of its own; they race out and chime when it forms,
  breathe when idle, pulse out from the keystone when working, go dark without Mana and gutter when it breaks. Every
  module shows its work: items crushed, washed, sifted, swallowed, pressed under a ram head, cast, chilled, stilled,
  swirled, etched in rings of beams, mined and reaped, and a Gather's pickings fly in.
  Guide (rf356, step 6): the runes chapter ends with five example works drawn as running plans (an ore line, power,
  a brewing line, a reroll loop, a Bore and a Reaper in the field), examples to copy rather than layouts the game checks.
  Writs (rf540, design in project files automation/inscriptions/writs-design.md; Jams 2026-10-24 "complicate the runes
  ... into larger inscriptions", W1-W12 all A): an ordinary module carved from now on sleeps (problem "writ") until a
  writ cut across its wall reads whole. A writ is one hex lattice laid over the whole flat wall of frame blocks the
  module stands in or touches (tablets of frame beside it count; 6 blocks each way at most), 4 dots a block, centred
  on the block its first line was cut on; lines cross the seams between blocks. It holds: the module's own rune (the
  seal), a hub and a ring closed round it (Resonant adds a girdle), spokes from hub to ring (3 at Crude, 6 above), and
  a word in each chamber read clockwise from the top: the frame tier's mark, the module's two deed runes, what it takes
  in and gives out (Intake/Outflow, Trough for fluid modules, Not for neither) and the focus element's mark (Not with no
  focus); at Resonant six seal beads between ring and girdle. The outermost loop must reach 5/7/9 steps out by tier.
  Lines read by how they shade: lit (right), dull (the right kind, not right: a bent naming another element; the module
  wakes but runs plain), dark rust (wrong), bare (not joined up, or a blot). Each blot (a stray line inside) costs +10%
  Mana, up to five. Words: data `relicforge/writ/<module>.json` (deed, takes, gives) and marks
  `relicforge/writ_mark/<id>.json` (tier, element and rank marks, never shared with a rune's shape). Cut from the Writ
  page of any face of the wall (awl in hand, carver only), awl wear per line; breaking a block takes the lines over it.
  Whole-module rubbings carry the writ, a Mana a line. Keystones carved before writs don't need one. The Smith's Guide
  shows a writ being cut, every module's writ at each tier, and the marks.
  Grand writs (rf542): a grand keystone carved from now on needs a writ on every wall of its frame before it wakes.
  The crown (on the keystone's wall) is a Resonant-style writ: seal, the frame's matter mark and five words, a girdle
  holding the countersign as three beads (a relic core's element mark, rank mark and its trigger read as a When word;
  other cores have theirs in data). Each other folio is Tempered-style, six words, round the seal or round an eye (a
  conduit carved on its anchor block). Every writ (the crown too) runs a bond: a straight line from its outermost loop
  out to its wall's edge; bonds whose ends lie within 1.25 blocks of each other (across a frame's edge, or a thin
  side) meet, and only folios bound to the crown, directly or through others, count. Folios are read against whichever
  folio of the data they best say, so walls can be done in any order; a second folio on a wall already taken counts
  for nothing. On a narrow wall (a crown's under 7 blocks across, a folio's under 5) the writ is cut small: a Crude
  writ's notched ring (and a girdle 9 steps out on the crown), its loops reaching two steps less, so thin frames take
  a writ on a 3-wide face (1-wide columns still need a frame tablet beside them). Folio counts (crown included): Gatehouse, Orrery, Wellspring, Spire, Aegis, Choir,
  Witness 2; Deed Hall 3; Lodestar, Quickening, Garden, Breach, Apotheosis 4; Reactor 6. Narrow frames (spires,
  columns) need tablets of frame beside them to hold a folio. Lost words: two of a Fabled work's chambers (three of a
  Mythic one) hold words picked per world from its seed; the guide scratches those chambers out (players learn where,
  never what, when they join). Writ Leaves (treasure-tier chests 4%, Department Heads and the Leviathan 35%, Hold vaults
  25%, Annex site prizes 30%, one each from the Archivist finale) are
  written with one of the world's lost words when first carried; use one to see that folio with only that word in it.
  Waking rite: with the writ whole and the wake charge in, a word gutters (flickers in the world, blank on the Writ
  page) in each folio a player stands at, each player counted at the folio nearest them; whoever draws that word there
  from memory holds the folio. A wrong word or 8 s with none and the word is gone from the stone and a quarter of the
  wake charge leaks; when every folio holds, the writ flares and the work wakes. Before any word gutters the writ goes
  dark and lights by itself, the crown and then folio by folio along the bonds, a second each. Grand rubbings lay no writ but a
  stencil on each wall's Writ page to trace (never the countersign). Data: `writ/<grand>.json` (crown, folios,
  countersign).

## Support powers (built in rf86)

Heal, haste, barrier and the composed support payloads (ward, rally, cleanse, bolster, invigorate) are aimed.
- **Who gets it** (`support/Allies`, `support/SupportService.focus`): cast while looking at an ally within 24
  blocks (look ray widened 0.6 around hitboxes, walls block it) and the "lands on you" payloads go to them; "allies"
  effects spread from them (them, you, and your allies within 8 blocks of them). Centred and zone deliveries (auras,
  domains, rain) also reach your allies within 8 blocks of you. An ally, for a player: any other player unless both
  are on scoreboard teams that aren't allied, plus your pets, thralls and dominated creatures. For mobs: who they spare.
- **Barriers** (`core/support/SupportRules`): a shell that soaks damage after armour and absorption
  (`LivingDamageEvent`, low priority; `/kill` and void go through). Worth 30 + the relic's damage, times intensity and
  healing, capped at 60% of the bearer's pool; 10 s cast, 3 s renewed by a toggle's pulses (half strength). Barriers
  don't stack: a stronger one replaces, a weaker one changes nothing (a cheap toggle can't keep a strong shell up),
  and an equal renewal regrows a damaged shell. The ward primitive is now a barrier too (capped the same way, never
  under 2 hearts). The look ray only picks an ally it actually crosses. Shown in the stack display as a Barrier row (tenths left).
- **The look** (`core/visual/ShellShape`, `client/vfx/Shells`, `SupportDraw`): 18 to 48 thick hex plates on an
  ellipsoid round the bearer, wearing a block texture per element (granite, magma, amethyst, cut copper, crying
  obsidian, bone, andesite) or tinted glass (ice, water, corrosive, force, spatial, blood). Plates fly from the
  giver's hand (or in from around you) and lock in; each blow knocks loose the plate facing it as a real chunk or
  shard; broken shells burst, faded ones drop their plates. First person shows only your lower plates.
- **Healing** (`client/vfx/Mending`): chips of the same material arc from the healer's hand (or gather from around
  you) and press into the body, sinking away; the first to land clicks. The old glowing motes stay only with
  `physicalVfx` off.
- **Buffs**: every helpful effect a relic hands out (except invisibility) is a small tablet of the material circling
  its bearer with the buff's glyph inlaid in bright glass (`ShellShape.glyph`); it crumbles when the buff ends.
  Not drawn for yourself in first person.
- **New payloads**: bolster (Resistance I 8 s + a small barrier) and invigorate (Regeneration I 6 s + Stamina).
- Sync: `network/SupportPacket` (protocol 16): barrier fraction, element, seed, events RAISE/HIT/BREAK/FADE with the
  giver's hand or the blow's direction, and the buff tablets.

## Intangible forms (built in rf87)

User's ask: shade, thought, lightning and gaseous forms that make the caster intangible to attacks, held to the physical
VFX standard. Jams chose that a form still takes damage of its **bane** element and nothing else.

- **Parries, not states (Jams, rf95).** A form never lasts: a `veil` cast or a `phase` payload is a parry of
  0.5 s (Common) to 1 s (Mythic) (`VeilForm.parryTicks`), then no form of any kind for 2 s after it ends
  (`PARRY_COOLDOWN`), so parries can't be chained into immunity. A veil's parry strikes back once: the first
  creature whose blow passes through takes the relic's payloads. (Built in rf87 as a toggle; rf95 replaced that.)
- **The relic.** Delivery `veil` (Rare and up, weight 3; tags self_only, mobility): cast just before a blow lands.
  The relic's first element picks the form (`core.form.VeilForm`):
  | Form | Elements | Bane | Moves |
  |---|---|---|---|
  | Shade | void, necrotic, blood | fire | 35% faster |
  | Gaseous | corrosive, water, ice, earth, fire (smoke) | force and explosions (and relic kinetic damage) | 20% slower, 15% gravity, a 0.6 x 0.6 box that fits one-block gaps, no fall damage |
  | Lightning | lightning | water (and drowning) | 25% faster; sprinting zips 4.5 blocks along your aim every 0.8 s |
  | Thought | psychic, spatial, force | psychic | hovers 0.55 over the ground (sinking slowly over drops), walking pace; creatures over 8 blocks away drop you at once |
- **Rules** (`form.FormService`): nothing hurts a form (attacks, fire, falls, drowning alike) unless it carries the bane
  or ignores invulnerability (void, /kill), as Jams chose ("immune to everything except one element"). Melee, shooting or throwing anything by hand, or any other relic actually going off (not a press on cooldown), breaks the form (and switches the
  veil off). Mobs can't take you as a new target, and ones already after you lose the trail after 3 s. Creatures you
  pass through (gas: within 1.1 blocks of the cloud) take the relic's payloads once a second, so damage payloads on a
  veil mean something. The `phase` payload is a brief form for players: 2.5 s (Common, Uncommon), 3 s Rare, 4 s Fabled,
  5 s Mythic, or held while a sustained cast runs; mobs keep the old invisibility and Resistance III.
- **Looks** (all physical, simulated per player on the client in `core.form`, drawn by `client.form` with the entity
  translucent type so world light falls on them):
  - Shade: a hooded shape of tattered black rags, 9 cloak strips, 6 hood strips and 4 sleeves under verlet physics.
    They hang, swing and trail, drape round the body column, drag and lie on the ground, and fly aside when a blow
    passes through.
  - Gaseous: 40 lit puffs (lighter on top) churning round a low cloud, lagging when it moves and shedding a trail
    that spreads; heavy gases creep on the floor, smoke rises and sheds embers.
  - Lightning: the bones re-traced every other tick in jagged arcs, stray arcs to nearby blocks; footfalls burn
    scorch marks into the ground (10 s) and spit beads of slag that bounce and cool from white to black; a zip draws
    one long bolt and scorches both ends.
  - Thought: eight carved stone tablets with glowing runes in two counter-turning rings and a crown where the face
    was, pebbles hanging under the hover; tablets lag, tip in the draught and spin when struck.
  - Gathering and leaving take about half a second (the cloth unravels from the tips, puffs thin, tablets drop in
    turn). In first person you see your own form round you and no hands.

## Shrink and Grow (built in rf88)

User's ask: Shrink/Grow. Jams chose that it works on yourself and on targets.

- **Sizes** (`core.form.BodyScale`): Grown by tier 1.35, 1.6, 2.0, 2.5, 3.0; Shrunk 0.75, 0.6, 0.45, 0.35, 0.25 (a
  status's level is its tier). Both at once multiply. The body eases there (an eighth of the way per tick in log
  space, about a second) and never grows into a space it doesn't fit.
- **Sources:** delivery `resize` (Uncommon, toggle, self_only): switch on to take your tier's size; it grows for earth,
  force, blood, fire, lightning and necrotic relics and shrinks for the rest. Payload `shrink` (Shrunk II for 8 s on what
  it hits) and support payload `grow` (Grown I for 10 s on you and allies within 8 blocks). Packs can hand out
  `relicforge:shrunk` and `relicforge:grown` at any level.
- **What size changes** (`form.BodyScales`): the body box and eye height; speed x scale^0.35; melee damage x scale^0.8;
  reach +2.2 x (scale - 1) blocks; step height +0.6 x (scale - 1) when grown; knockback resistance 0.35 x (scale - 1);
  fall damage x scale when small. From 1.9x a giant tramples creatures under half its height (half its attack damage,
  every half second each) and its footfalls kick up the ground and shake the view of anyone near.
- **Looks** (`client.form.ClientScales`): the model scales from the feet; growing heaves the ground in a ring and throws
  up real chunks of it with a bent-air wave and a shake; shrinking gives a small pop of air and a scatter of grit.
  An intangible form scales with the body.

## Domain establishment (built in rf91)

Jams (2026-10-07) picked 1A 2A 3A 4A: a real dome in the overworld, a sure-hit beat, a new Mythic rite, and
burnout, clashes and a simple-domain counter.
- **The rite** (`core/rite/DomainRite`, kind `domain`): only the new Mythic delivery `domain_expansion` rolls it
  (the old `domain` aura is unchanged). Radius 8 to 10, 14 to 18 s, a sure-hit every 1.5 to 2 s at 50 to 65% of a
  cast, integrity 60 to 80, burnout 34 to 40 s; standing alone it is a block wider, 4 s longer, hits 15% harder,
  20 sturdier and burns out 8 s less. Named by element ("the Buried Sanctum", "the Starless Expanse").
- **The shell** (`core/rite/DomainRules.shell`): the outer skin of a ball centred on the caster's feet, so nothing
  slips between its blocks (tested by flood fill). Masonry (`relic_rampart`) walls, a crystal (`relic_wall`) crown
  above 60% of the radius. Only air, plants and fluids are replaced; ground and walls already there are part of it,
  and below the feet that seals caves and cliff edges. Walls close from the ground up over 1.5 s, the crown last.
  Whoever stands where a block lands is shoved to their side of the wall.
- **Sealed in** (`rite/DomainService`): from inside, shell blocks and the ground inside can't be broken; ender
  pearls, chorus fruit and endermen can't cross the wall either way; explosions don't break it or the ground inside.
- **Cracked from outside**: a punch or weapon blow wears it by the attack's damage, digging a block by 8, an
  explosion by 20, an arrow or other projectile by 4. Vanilla cracks spread around each blow, deeper as it wears
  (`DomainRules.crackStage`), chips fly where it was struck, and at 0 it caves in.
- **Sure-hit**: after the shell closes, every beat a shard tears out of the wall behind each enemy inside and flies
  into them; when it lands, the relic's payload applies at the rite's share (damage, stacks, control, the lot). It
  never misses. Enemies are whatever the relic may hit except your team and pets (players without teams are hit).
- **Simple domain**: a target behind a barrier shell (support, rf86) takes only the damage share, which the shell
  soaks; none of the rest of the payload lands.
- **Clash**: casting where another player's domain would overlap compares power (relic damage x (1 + element power)
  x integrity / 75). The stronger stands; the weaker collapses or never forms; within 5% both fall. The loser burns out.
- **Burnout**: whenever it falls (time up, released by casting again, cracked, clash, caster gone), every relic slot
  the caster has is put on at least the burnout cooldown.
- **The look** (`client/vfx/DomainFx`, one `DOMAIN_OPEN` packet): the shell's blocks grind up out of the ground with
  rubble and heaving turf where the wall breaks through, the crown growing shut; the floor inside plates over with
  hexagonal tiles of the element's material (the same materials as the barrier shells), rippling outward from the
  caster; sure-hit shards work loose from the wall, shedding chips, and burst into pieces on the target; when it
  falls the shell comes down crown first in chunks of itself (flung outward if cracked), the tiles sinking away.
  A title ("Domain Expansion" / its name) for every player inside.
- Players only (mobs bearing such a relic don't cast it). Blocks carry a scheduled melt as a backstop, so a restart
  mid-domain still clears them. Protocol 20.

## Binding and control (built in rf97)

Jams asked for six control powers, held "to the standard of the more physical relic VFX": things you can see and
feel in the world, not glows.
- **Chained.** Chains burst out of the blocks around the target and hold it to them. It struggles, and the chains
  snap one by one (bigger creatures and higher Might snap them sooner; a player breaks them by swinging at them).
  A chained creature can't move until every chain is broken or the hold runs out.
- **Grapple.** The same chain as a movement tool: a hook that bites terrain and reels you to it, or catches a
  creature and yanks it to your feet. Sneak to pay out line, jump to let go.
- **Telekinesis.** Hold to lift a creature or tear a block out of the ground; it floats where you look; let go
  to hurl it. Thrown things take a beating when they slam into something.
- **Quicksand.** The ground liquefies: creatures wade, sink, and smother if it closes over their heads. The caster
  walks on it. Jumping climbs out. The Deep motif makes it deeper, and a creature still under when it sets is
  entombed.
- **Nullification.** A ring of dead standing stones: inside, no relic works for anyone, its caster included.
- **Duel.** Caster and target are dragged into an arena of the relic's own (rolled from its seed and element) to
  fight to the death; if nobody falls in 60 s, both come back.

Root-like control (Chained, Quicksand) rolls the Might resistance from rf81. Bosses refuse the ones that would move
or take them (telekinesis, duel).

## True Flight (built in rf98)

- **What:** a passive boon (Jams's choice): always ready, double-tap jump in the air to take off, Stamina each
  second you're up (and per wingbeat), land to stop. Rare and up; players only.
- **Three styles by element:** wings (blood, necrotic, fire, earth, verdant): each jump is a wingbeat, sneak
  dives; hover (force, spatial, psychic, lightning): steady and precise, jump climbs, sneak sinks; soar (water,
  ice, void, corrosive): an elytra's glide from the look, dive for speed, jump to beat.
- **Physical, not glowing:** wings of the element's own material that beat, fold and shed real bits (feathers,
  embers, pebbles, shards, leaves, drips, tatters) which fall and lie; vapour trails off a fast soarer's tips; a
  hover's downwash scatters the ground's dust and loose chunks and bends the air.

## Light and stealth (built in rf100)

Light is physical: a flare is a thing that pops up, hangs under a canopy and drifts down, and its light is a real
block light that moves with it. Invisibility is "until you strike" (Jams): a toggle that hides you completely and
drains Mana, broken by any attack or other cast; close creatures still notice you, and you leave footprints and a
shimmer. Truesight is a senses boon that sees through every hiding in the mod (vanish, forms, mimics, hidden arrays).

## Navigation (built in rf101)

A cast relic (Jams): casting raises a sand model of the land around you with pins for everyone in it, rolls a
ball of thread along the walking route to your waymark, and sends a ring of dust out that settles on what it
finds. Sneak-cast or `/waymark x y z` sets the waymark. Everything is a physical thing in the world: sand, pins,
thread, pegs, a stake.

**The Minimap (rf386, Jams: "a passive minimap relic along with the suite of motifs that give it granular utility").**
A passive boon, `minimap` (Common, senses, reserves 6% Mana): a map of the land around you in the top-left corner of
the screen (top right with the `minimapRight` client setting, any size with `minimapSize`), in the walnut and brass
frame, with your arrow in the middle and your waymark's flag (on the rim with its distance when far). Its magnitude is
the radius shown: 32 blocks at Common, +12 a rank, up to 80; range modifiers grow it. Under a roof, or in a dimension
with one, it is a floor plan of your level, as the survey's map is. The land is sampled from the chunks your client
already has, so the map never loads anything and costs the server nothing.

Its suite is sixteen motifs only a minimap rolls (`core.nav.MapMotif`, tagged `boon_motif`, needing the boon's
`minimap` tag). A pure passive has no payloads, so its boon's motifs take those slots and one more (2/2/3/5/6 by
rank), and its level-up shifts may add one. Fusing two minimaps keeps their motifs first.
- **Watch**: monsters as red pips, pulsing when they come at you. **Herd**: peaceable creatures, your tamed ones green.
  **Kinship**: other players as arrows facing their way, named within 24 blocks.
- **Lodes** (Uncommon): ore within 24 blocks and 12 up or down, a gem pin a vein in the ore's colour. **Hoards**:
  containers. **Cages** (Uncommon): spawners with the 16-block ring they wake inside.
- **Fallen**: your last death; **Hearth**: your bed or the world's spawn. Both go to the rim with a distance when far.
- **Bearings**: a plaque under the map with your coordinates, facing and biome (and chunk, with Charts).
  **Helm**: the map turns with you. **Charts**: chunk borders. **Footsteps**: your trail of the last five minutes.
- **Shadows** (Uncommon): ground dark enough for monsters to rise on is hatched red. **Warning** (Uncommon): shots in
  the air streak across the map, and the rim flashes toward monsters within 12 blocks outside your view.
- **Contours**: contour lines every 4 blocks and a height tint. **Horizons** (Rare): twice the land, half the detail.

Invisible, vanished and disguised things stay off the map unless your truesight sees them. Mobs never wear it.

## Metamorph: Prototype-style shapes (built in rf122)

A Rare-and-up toggle relic (delivery `metamorph`, Stamina, touch payloads) that grows Facsimile parts out of your
own body, designed with Jams (2026-10-07; project files `metamorph/metamorph-design.md`, answers 1A to 7A). Shapes
come from the relic's seed (Uncommon 1, Rare 2, Fabled 3, Mythic 4, leaning to the relic's axes through the parts'
affinity) and sit in three slots worn together: arms (claws, blade, hammerfist, whipfist, tendrils; only while
the main hand is empty), hide (carapace, bone shield, musclemass) and senses (many eyes). Hold cast for the shape
wheel, tap to switch on or off; sneak-cast is the arms' move (pounce, whirl, slam, lash, seize). Sneak-attacking a
weakened creature devours it for health and Biomass, which pays the upkeep first. A Mythic relic spends 50 Biomass
to let the whole body go for 18 s: a Facsimile body (`core.shape.ApexBody`) drawn in your place, 3.2 blocks tall,
that tears apart in a Devastator when it ends and burns out every relic for 30 s. The new parts also roll on
Facsimiles with their own moves (claws blade, hammerfist slam, whipfist tether, bone shield frontal guard).
rf137 polish: grafts knit out bone by bone, writhing as they set; the full body's feet plant as it walks; many eyes
open flush over the temples and nape; the carapace caps the shoulders in pauldrons; the full body in the wheel's hub
takes a click, so letting go of cast never spends it.
rf147 feel and legs: grafted limbs move on their own springs (heavy arms swing late and overshoot, light ones snap),
each arms shape has its own blow, the body leans into runs and blows and squashes on landing, and sinew roots knit
the grafts into the torso. A fourth slot, legs: hindlegs (fast, step up, sprint-jump bound, safer falls), pillars
(unmovable, no fall damage, long falls land as a shockwave) and clingers (climb walls, hang on, half fall damage).

rf339 view: in first person your grafted arm is drawn smaller and lower (it used to cover the crosshair, talons
straight up), held cocked to strike (`GraftMotion.viewPose`/`viewHand`); claws hook their talons and flare them open
through a swing. Claws at rest in third person hold elbows in and wrists cocked, talons hooked forward instead of
splayed across the chest.

## Martial arts: Stamina special attacks (built in rf123)

Jams asked for special-attack deliveries to match the caster ones (design and answers 1A-6A&B:
project files `martial-arts/martial-arts-design.md`). Seventeen arts were added, and Sweeping Arc joins them. Each one is a
Stamina delivery tagged `physical` and `martial`.

**How a hit works.** An art swings the weapon in hand. Bare-handed, you punch. Each hit deals two halves:
- the weapon half: the weapon's attack damage times the art's multiplier, and it runs the weapon's own on-hit effects;
- the relic half: the relic's payloads at the art's share.

A favoured weapon class adds 25% to both halves and a flourish. Creatures in the air take 30% more from any art.
Physical Power scales arts (scope `martial`). An art's cooldown has a floor, set per art. Echo recast never rolls
on an art.

**The arts.** Common:
- Sweeping Arc
- Heavy Blow (charged; a full wind-up stuns and breaks shields)
- Flurry (5 cuts)
- Crescent Wave (a flying slash)
- Shove (a kick into walls and other creatures)

Uncommon:
- Whirlwind (channel)
- Launcher (sneak-cast to follow it into the air)
- Rend (marks; sneak-cast to rupture them)
- Weapon Throw (cast again to recall)
- Impale (lunge and carry)
- Leap Slam
- Grab (channel; let go to hurl)
- Warcry (taunts, or frightens with psychic, void, necrotic or blood)

Rare:
- Execute (scales with the target's missing health; a kill refunds)
- Riposte (a guard that parries melee and reflects projectiles)
- Blade Dance

Mythic:
- Severance (charged; a line cut through walls)
- Thousand Cuts (everything near is held still, then shatters)

**Where things live:**
- Numbers: `core/martial/MartialRules`.
- Data: `MartialArt` (weights, rarity, mode, multipliers, affinities), `WeaponClass`.
- Motion: `ArtMotion` (keyframed poses and where the weapon tip goes), `LeapPlan`.
- Server: `cast/martial/` (`Martial`, `Strikes`, `Reach`, `Footwork`, `ArtTicker`).
- Client: `client/vfx/ArtPoses` (body poses through a custom arm pose, lean and spin, the first-person hand, and
  trails drawn along the actual tip path) and `MartialFx` (waves, thrown weapons, seams, cuts, marks, guards).

## Fabled and Mythic ranks (built in rf124)

Jams asked for more advanced Fabled and Mythic relics (brainstorm and answers: project files
`fabled-mythic/fabled-mythic-ideas.md`). Fabled relics get set pieces, Mythic relics get calamities, and both can
strike a bargain and awaken.

**Fabled set pieces.** Big, controllable powers that only Fabled and Mythic relics roll. A Fabled relic leans to
this pool 35% of the time. Set pieces wait at least 20 s between casts.
- **Stasis field** (delivery): a sphere 5-7 blocks around where you aim stops for 3-4.5 s. Creatures, arrows,
  falling blocks and lit TNT hang where they are; your own shots fly in and hang too, and blows land together
  when it ends (Dio's knives).
- **Inversion** (delivery): a bubble 8-12 blocks across where gravity points the way you were looking, for 6-8 s.
  Creatures fall onto the ceiling or into the far wall and take a hit when they land; when it ends they fall
  back down. It never pulls the caster.
- **Conduit** (motif): an instant cast also fires the ready instant relics in the core slots on either side, at
  75% power, 6 ticks apart. Slot order becomes a build choice.
- **Usurp** (payload): a hit borrows one instant relic its target bears (a mob or a player) for 30 s. It goes dim
  for them, and your relic casts theirs instead. Kill them while you hold it and their relic leaves a shard.

**Mythic calamities.** Every Mythic relic carries one, set off with the Unleash key (B). It costs 40% of the pool,
rests 150 s, and when it ends every slot burns out.
- **The World Stops:** 3-5 s where only you move within 24-32 blocks. Colours drain; blows land at once, harder.
- **Starfall:** a meteor of your element's material falls on the marked block, gouges a real crater and throws
  its blocks. The crater regrows unless the relic has Permanent Terrain.
- **Armoury of Ages:** gates open behind you and every conjured weapon form rains on what you aim at.
- With the game rule `relicforgeSingularMythics` on, only the first relic of each calamity kind in a world can
  unleash it; any other goes quiet.

**Bargains.** A Fabled relic has a 30% chance and a Mythic relic a 40% chance of a price, paid while it's in your
core, for 25% more damage. The prices are Flesh (a fifth of max health), Hunted (Facsimiles track you from 48
blocks), Starving, Unmended (healing halved), Sealed (the slot before it can't cast) and Hungering (a kill every 4
minutes or it sulks at half power). Forging carries a price over 60% of the time.

**Awakening.** At level 15, a Fabled or Mythic relic's signature is 30% stronger and its calamity burns out for a
third less.

**rf125, the first batch of the rest.**
- **Fault line** (Fabled delivery, F7): the ground ahead of you splits, 12-16 blocks long, 2-3 wide and 4 deep.
  What stands on it drops in; 3.5-5 s later it grinds shut from the far end back, crushing what's inside and
  throwing it out on top. Nothing is lost (Permanent Terrain leaves it open).
- **Tidal wall** (Fabled delivery, F8): a wall of the relic's element 7-11 blocks wide rises behind you and rolls
  18-22 blocks along your aim, striking everything it meets once and carrying it until it breaks.
- **Foresight** (Fabled boon, F6): hostile creatures show a ghost of where they're going and a glint before they
  swing, shots draw their path. A shield raised within about half a second of a blow is a perfect parry: nothing
  lands, a melee attacker is stunned and thrown back, arrows fly back as yours.
- **Singularity** (calamity, M4): a black point where you aim pulls everything within 14-18 blocks into orbit,
  tears up to 24-40 real blocks from the ground into orbit with them, gnaws what reaches its heart and collapses
  after 4-5 s in a blast that throws it all back out. The ground grows back.
- **Unbound** (calamity, M8): 8-10 s with no costs and no cooldowns, then the longest burnout (80-100 s).
- **Pantheon** (calamity, M9): every ally within 64 blocks (thralls, servants, tamed animals) is called to your
  side healed and grown for 15-18 s, weak enemies nearby are swayed to fight for you, and each of their blows
  also lands your relic's payloads. No allies and nothing to sway: nothing is spent.
- Relics from before rf125 keep the calamity they had (they still compose from the first three).

**rf126, batch 2.**
- **Blight** (calamity, M7): the element creeps over the ground from where you aim for 18-22 s, 6-9 columns a tick,
  up to 24-32 blocks out, fastest the way you look (so you steer it). Ground turns to the element's stuff (packed
  ice that freezes water, moss, magma, soul soil, blackstone, amethyst, ...); a corrosive relic eats it away. Things
  standing on it are gnawed every second with a touch of the element. It all goes back when it ends.
- **Second Sky** (calamity, M10): for 28-32 s the sky over 64 blocks turns the element's (painted over the real
  sky, fog to match, its weather falling: embers, shards, rain, lightning flicker, an unlit void that pulls the fog
  in). Everything under the open sky but you is worn every 2 s; your relics hit 20-30% harder meanwhile.
- **Doppelganger** (Fabled delivery, F3): a double in your skin and copies of your gear, with 50-70% of your
  health, fights beside you for 18-22 s and casts your other self-casting relics at 50-60% power.
- **Familiar** (Fabled delivery, F9): hatches a small Facsimile of the relic's element (the same creature every
  time for that relic), a thrall with the kin perk that grows with the relic's level. Cast again to call it back.
- **Forge Heart** (Mythic motif, M11): feed it relics at the Spatial Core's altar and it keeps one payload, motif
  or element of each that it lacks and that fits, four in all.

**rf127, batch 3.**
- **Undoing** (calamity, M5): everything within 24-28 blocks winds back 8-10 s over two seconds while you watch it
  run backwards: broken, placed and blown-up blocks go back newest first, every creature (you too) walks back
  along its path and gets back the health it had. The dead stay dead; block entities and ores aren't restored, and
  every block goes through your right to change it. The recorder only runs near someone carrying one.
- **Behemoth** (calamity, M6): a Mutant Facsimile body rises out of the ground under you and you ride it for
  25-30 s. Movement keys steer it, a cast press slams the ground ahead (the relic's payloads at 1.5-2x, everything
  near thrown) once a second, jump makes it leap 9 blocks and land in a smaller slam. Blows meant for you land on
  it. It has no relics, no boss bar, no loot, and crumbles when its time is up or you get off.
  rf135: it rises with a body: anything (most), always winged, or always of the sea (a Sunken Facsimile's fish or
  eel grown big; you breathe water while you ride), leaning to winged for lightning and to the sea for water and
  ice. A winged one takes off and climbs while jump is held, flies the way you look, hovers when you let go, lands
  when you look down at the ground, and a cast makes it dive and slam where it hits. A sea one swims the way you
  look (jump held rises) and only crawls on land. A line over the hotbar shows the seconds left and what cast and
  jump do; off one high up you drift down.
- **Possession** (Fabled delivery, F2): look at a creature (not a boss, up to 40-60 max health, 80-100 on a Mythic)
  within 16 blocks and cast: your body drops where you stand and you ride it, unseen, for 15-25 s. Movement keys
  walk it, jump makes it jump, a cast press makes it strike what you look at (its own attack plus the relic's
  payloads). Blows meant for you land on it; a blow on your body lands on you and wakes you; sneak to wake early.
- **Siege engine** (Fabled delivery, F11): raises a ballista (a trebuchet for earth, force, fire and ice) of
  conjured blocks for 45-60 s. Pressing the relic's cast beside it fires (its reload, not the set piece's
  cooldown): a heavy bolt, or a boulder of the element lobbed up to 64 blocks that lands in a 3.5 block blast.
  Anyone can sneak-use it to fire.
- **Slip Stream** (Fabled delivery, F12): face a wall and you sink into it and come out the far side (through 8-12
  blocks, 16 on a Mythic). Look down and you drop into the Backrooms; cast there and you come up in the world
  above, 8 blocks displaced for every block you walked below.

**rf128, twin relics (T5).** About one Fabled forge in seven yields a bonded pair: the relic and a second from
the same seed, same rank and potency, leaning to the same lead element. Each is an ordinary relic alone. Both in one
core: casting either (an instant) echoes the other at 60% a moment later. One each in two players' cores links them:
a thread of light joins them within 64 blocks and every blow either takes is half carried by the other (never enough
to kill them); Unleash with a twin selected swaps places (same world, 256 blocks), sneak + Unleash looks through
their eyes for 8 s (96 blocks); the bond then rests 30 s. `/relicforge twin` gives a pair.

Numbers: `core/rank/RankRules`, `core/rank/Twins`. Server: `rank/`. Every idea in the brainstorm is now built.

## Alchemy (in progress, rf108 on)

Jams (2026-10-07): an alchemy system in the workshop's minigame style, mixed with Runic Awling; potions lend
effects, buffs, afflictions, restore Mana and Stamina. Full design: project file `alchemy/alchemy-design.md`.
Jams's answers: 1A separate lab (Athanor hub + Mortar, Crucible, Alembic, Sealing bench) that borrows the forge's
Resonance Altar for multi-element brews; 2A effects composed from ingredient aspects, discovered by experiment, the
Athanor previews; 3A rune seals (a When clause: the flask drinks itself) and array doses (a flask in an array instead
of a focus); 4A shard essences, Facsimile parts and vanilla reagents; 5A draught, splash and weapon oil first;
6A a toxicity meter.

- **Core (`core/alchemy`, rf108):** `Aspects` (signature facets, mana/stamina/health, elixirs, cleanse, oddities,
  invert, potency), `Reagent` and `ReagentBook` (datapack `relicforge/reagent/*.json`, written by
  `tools/gen_reagents.py`; a relic shard is an essence: its element and rank), `Base` (water, honey, spirit),
  `BrewPlan` (the Athanor's contents), `Brewing` (composition, toxicity, names, grading, signatures for play),
  `BrewState`, `AlchemyStage` (grind, steep, resonance with 2+ elements, distil, seal), `Brew`, `Toxicity`.
- **Composition:** aspects weighing 0.75+ are candidates; facets the lead element favours weigh x1.15 and are worth
  x1.1; the heaviest fill the rank's slots (1/2/2/3/4), sharing the budget (1, 0.65, 0.5, 0.42); saturation at
  weight 3. Facet value = FACET_REFERENCE x BUDGET[rank] x share x saturation x potency (capped at x1.25 for quality,
  base and potency together; never past FACET_CAP or the strongest relic of the rank). Restores 15..45% of max at
  once plus half again over 8 s; elixirs 2..6 points for 3..8 min; draught facets 60..180 s; splash x0.75 for a
  third of the time within 3 blocks; oil 8..24 blows, 5 stacks per coat, 8 s a stack.
- **Toxicity:** reagents' own plus 3 per effect share, times base, x0.6..1.4 by clarity, x1.3 Flawed; 2..60 a
  draught. Cap 100; kept as a Toxicity effect's remaining time (60 ticks a point), drains faster with Vitality.
- **The lab (rf113):** the Athanor (ten slots for reagents and one base, a slot of glass bottles, the vessel out) and
  four stations within 6 blocks, Mortar, Crucible, Alembic, Sealing Bench; Crude/Tempered/Resonant like the forge
  (same diamond and netherite upgrades, windows, rank caps), the lab's tier its weakest block the brew needs. A brew
  of two or more elements also visits the forge's Resonance Altar (the forge's own ring game). The Athanor's panel
  previews the brew as a Fine one. Flasks: 3/4/6 by tier, one fewer for a yield under half.
- **Minigames (rf113, `core/alchemy/*Game`, pure Java, tested):** Grind (circle the pestle, tip each reagent out with
  the needle in its band; wild circles scatter, past the band scorches: the brew carries sour; score Yield), Steep
  (drop each reagent as the colour wheel passes its bloom; stir down foam, faster with volatility and opposed
  aspects; a boil-over costs a fifth; Potency), Distil (flame lever, swap jars: heads, heart, tails; a hot still
  bumps; Clarity = heart caught x purity squared), Seal (choose the form; pour wax to the line, press the swinging
  stamp; Seal sets keep days 3..15). The server clamps scores and turns down results faster than the game can be
  played (a quarter of each game's honest least). Brewing mastery: +1% window per finished brew, to 25%.
- **Rune seals (rf114, `core/alchemy/SealRunes`, `SealPanel`, `alchemy/Seals`):** at the Sealing Bench with an awl in
  hand and flasks in the off hand, runes are pressed into the wax on a slate (the whole stack takes the seal; the awl
  takes a point of wear per rune). One When rune about the bearer: Wounded (below 40% health, as it crosses), Casting
  (a relic cast), Burning (catching fire), and the array runes Struck, Pulse (every 10 s for the plain rune) and
  Sight (an enemy in plain sight within 16). Room by awl rank 1/2/2/3/3 for twists: Amplify (x1.5 strength, x2
  toxicity), Delay, Every. A sealed flask in the hotbar or off hand goes off on its own, one from the stack, then
  rests 3 s: a draught drinks itself (not past the toxicity cap), a splash bursts at its bearer's feet, an oil coats
  the blade in hand (not without one). Wounded, Casting and Burning can't go in an array.
- **Array doses (rf114, `alchemy/Doses`):** a flask can be set in an array's focus socket. It holds 3/4/5/6/8 doses
  by rank; the Dose rune (What, `qeqe`) touches each target like the middle of a splash (x0.75, by freshness and
  Amplify) and spends one dose a firing; the last leaves the socket empty. A brew focus feeds only Dose (emit, bolt
  and spike need a relic).
- **Smith's Guide (rf115):** an Alchemy chapter of eleven pages: the lab's layout, the recipes, loading the Athanor,
  the four games played on the real game classes (Grind, Steep, Distil, Seal), the three forms, the toxicity meter,
  rune seals and array doses (`core/guide/visual/*Demo`, `LabMap`, shared art in `AlchemyArt`).

## The Blight (design agreed; built so far in rf168, rf169, rf175, rf177, rf179, rf182, rf185)

A hive mind that takes any creature (other mods' too), modifying it rather than replacing it, and the next danger after
Facsimiles; scales endlessly with strain. Full design in project files `blight/` (three docs). Step 1: blighted
creatures (strain, mutations rolled, hive colour by aspect) and the lattice look drawn over any model. See HANDOFF rf168.
Step 2 (rf169): the creature's own model is mangled (limbs float off at the joint, the head lifts over a lit core) and the
Blight's growths (comb, crowns, cores, chitin, buds, threads) grow on it, read from any model's part tree.
rf175 (survey: project files `blight/blight-ik-facsimile-survey.md`): feet step on the Hive's counts (the Facsimile's
LimbRig, gait `hive`), detached legs hang from their footholds, Facsimiles are blighted their own way (faces sealed,
growths taken, necks and arms apart), and strain 60+ is Hollowed (exploded diagram, husk in a cage, head ring, chitin
stilts bent by LimbIK).
rf177: blighted Facsimiles are taken apart geometrically, not retextured: limbs (and necks and torsos when deep) are
drawn as twisted slabs and recursive cells with gaps, limbs fan into shrinking copies, the head gets a spinning crown
of copies (copies of copies at Hollowed), and every face on them goes dark.
rf179 (step 3): blighted creatures hunt everything outside their Hive (a cow gets an attack; other Hives count), each
mutation does what its growth shows, a Hive alerted to you ripples, freezes for one beat and then charges, wounds
spread the Blight (game rule `relicforgeBlightSpread`), and budding creatures fall apart into buds.
rf182 (step 4): Hives. A Heart in a grown chitin chamber, a territory whose veins creep over everything, induction,
leash and strength by the Heart, victims cocooned and hatched blighted, spread to new Hives, rare seeding far out and
deep once the world is ready, and collapse when the Heart breaks.
The Blight never fights itself, whatever the Hive (Jams, 2026-10-09: it should grow, not kill its own).
rf185 (step 5, rewards): blighted creatures carry relics ranked by strain (Fabled from 30, Mythic from 75, always a
bearer from 51), kills pay Assimilation XP, Hive Ichor and ichor artifacts (Hivebound set), Hearts drop a relic and
an artifact ranked 30 strain higher.
rf304 (server polish): takeovers leave player builds, cared-for villagers (traded, named, leashed) and claimed land
alone and have their own game rule; Hives take root only in tagged dimensions (`relicforge:blight_hives`), so
another mod's dimension stays clean unless the pack opts in; Hold and Crucible builds bow to `BlightLoad` and a 3 ms
slice of the tick.
rf186: mutation attacks are real effects you can read and dodge: resin is a thrown glob, the reaching limb whips out
and back, the core telegraphs and locks its aim before a beam, tethers hook in and reel.
rf188 (step 5, forms): Amalgams wear the bodies their Hive has eaten (from strain 30, up to 3) and shed them as they
weaken; each Hive crowns a Hive Lord (from Hive strain 10): bigger, every attack, a ground pulse, a boss bar, calls
the Hive and hatches its cocoons at each third of its health, and wards its Heart (unbreakable) while it lives.
rf189 (step 5, alchemy): Hive Ichor corrupts a brew (an extra slot, stronger, more toxic, and Hive Taint on the drinker);
Hive Comb or chitin (or a fermented eye on ichor) brews Blightward, which softens the Blight's blows, hides you from it,
and when splashed cures a creature still turning.
rf190 (part 2, step 1, Holds): a Hive that has fed (40 food) for a day digs a Hold: a floor of comb rooms 18 blocks under
its Heart, reached by a spiral stair, and up to 4 deeper floors grown in the pocket behind resin seals (1 floor, one
more every 30 strain). Rooms wake as you near them (Nests, Larders of cocoons, burning Guts behind resin walls, Choirs
that call the whole floor); cutting the Knot in the farthest room opens the Ossuary's cache and the seal down.
rf192 (part 2, step 2, Sovereigns): below a Hold's last Knot is its Throne, a hexagonal hall in the pocket built in a
ribbed, spiralling style (Jams: the protomolecule from The Expanse is the reference; Holds' rooms are too biological
and get the same treatment later). Its Sovereign is one of the Hold's creatures crowned and grown to 8 to 20 blocks,
drawn as its host: a Colossus you fight by its legs (they bring its heart down), shielded by heart nodes in the walls,
with stomps, sweeps, Earthshaker rings and the Hollow's Listening (crouch or be struck). Each Knot has a Warden. When
the Sovereign falls the Hold collapses and you climb out. Holds dig new floors as their strain climbs, and pocket
floors left alone for two days regrow with new rooms.
The Mythic calamity M7 is now shown as Encroachment (id `blight` kept).

## Valid rolls (rf259)

A relic only rolls what can work where it lands:
- Relic-bearing mobs never carry anything only a player can use: sky, item, shape, taming, sense and illusion powers,
  raising the fallen, aimed powers, moves that need a hold, a sneak-cast or a kit, or Rage, Heat, Souls and Charges.
  Their healing and buffing relics are cast on themselves and their allies.
- Reactive relics never roll moves that need a particular press, or powers that spend or build those resources.
- Powers that only act on what they hit never roll on powers that only touch their caster; homing only rolls on real shots.
- A modifier never stacks with its twin (featherweight and reduced cost, overcharged and costly, broadened and widened).
- Sky powers are Rare sneak moves. A conjured give refills what you carry (a quiver tops you up to 8 arrows), at most every
  20 s; Midas-style transmutes turn at most 12 items a minute. Pulsing relics pulse only with a foe near.

## Open questions and known gaps

- Stats, player level, artifacts and the forge workshop: built (rf33 to rf37); step 5 (polish) continues.
- Player-authored graphs (Runic Glyph Array, now Runic Awling) need hard limits on size and executions per tick: see
  "Runic Awling".
- Custom set pieces: Neural Slip Stream noclip (needs mixins), Corvo's Blanket Fort (pocket
  dimension; see Compact Machines for prior art).
- Facsimile: a Backrooms-like structure as its home; body parts as artifact materials.
  - Built in rf60: see "The Backrooms".
- Mutant Facsimile: a 3-wide body needs 3-wide passages to path. (Its health scales with its party
  since rf36: `Mutant.partyHealthScale`, +50% per player past the first, counting up to four
  within 48 blocks, checked every 2 s, share of health kept.)

## Build order

1. Genome, axes, generation, fusion, forge evaluation, variant health (done).
2. Spatial Core capability: ten slots, Mana and Stamina, radial menu, casting with toggles and
   channels, placeholder effects (done).
3. Effect runtime: afflictions and payoffs, projectiles, terrain, all motifs (done).
4. Visuals through Lodestone, derived from the genome (done).
5. Forge station block with the dial (done).
6. Sacrifice levelling, together with shard drops (global loot modifier) and shard combination (done).
7. Core equip screen with the sacrifice altar (done).
8. Deepen the systems. Done: VFX overhaul (element sprites, solid geometry, sounds, shake and
   flashes), touch as charged strikes, six new deliveries, conjuration (the form axis: wielded,
   throwable, trap and structure forms with their own motifs), composed payloads and motifs,
   datapack-driven axis pools, relic bearers (any mob casts), the Facsimile (a rolled body-horror
   mob). Next: the role axis with passive and reactive powers (movement, utility), player level
   and stats, artifacts.
9. The role axis (designed: active, reactive and passive relics; see above). Then player level and stats,
   artifacts.
10. Canon fingerprinting; custom set pieces (Slip Stream phasing, Blanket Fort).

## Sigil stones (rf270)

Single-use stones set into artifacts at an anvil (artifact left, stone right; 5 + 3 per rank levels). Each artifact
has one sigil socket, Fabled and Mythic pieces two; a stone of a sigil the piece already has replaces that one in place, and otherwise a stone set into a full
piece breaks the oldest. A stone's numbers scale with its own rank, its rules fire as a relic of that rank, and it
rolls twists (0 / 0 / 1 / 1 / 2 by rank) that add lines and a word to its name. Invoke Sigil (Z) fires the held
weapon's invoke rules; sneaking, the worn pieces' and trinkets'. 21 plain sigils (Colossus grows the weapon at will,
Venom, Rift, Faultline, Well, Hourglass, Spellblade, Echo...) and 8 Blighted ones (Annex only, Fabled+, with costs
that never shrink, each a Mark). Data: `relicforge/artifact/sigil/<id>.json`, the artifact effect language plus
`"when": "invoke"`, `costs`, `twists` and `"power": "grow"`. Sources: Hegemons, the Mutant, the `relicforge:roll_sigil`
loot function, `gameplay/sigils_annex` and `SigilDrops.annex(seed, tier)` for the Annex. Full design and open
questions 72-78 in project files sigils/sigil-stones-design.md.

## Creative tabs and advancements (polish package 18)

- **Creative tabs:** "Relic Forge" (the player's items, grouped), "Relic Forge: The Blight" (Blight and Annex items,
  building blocks, the Works' machines), "Artifacts" (sample artifacts and sigil stones). Sample relics and the Test
  Powers tab are for operators only (the Operator Items Tab option). Every spawn egg is also in vanilla's Spawn Eggs tab.
- **Advancements:** one tab that walks a new player through the mod: shards and the Hearth, relics and artifacts,
  station tiers and the lab; Facsimiles and Mutants; the Backrooms and a Department Head; the Blight up to a Hegemon,
  the Annex and a Lattice ingot. Crafting recipes unlock in the recipe book once you hold an ingredient.

## Item models (polish package 17)

Every item is a 3D model; none is a flat sprite. Rewards look like what they are made of: the Annex's in black chitin
with its blue light (lit parts full-bright), Blight blocks as the blocks themselves in their Hive's colour, the Model
trophy with its Hegemon on the plinth. The Backrooms bosses' loot uses its own small palette (paper, print, stamps,
brass, clipboards) rather than vanilla block faces, so resource packs don't repaint it and small parts read cleanly.

## Debug commands (op)

- `/relicforge generate <rarity> [seed]`
- `/relicforge relic <delivery|form> [element] [rarity]` rolls until a relic with that delivery or form (and element) comes up, e.g. `/relicforge relic greataxe ice`
- `/relicforge forgecheck` and `/relicforge fuse [dialMana]` (uses relics in the hotbar)
- `/relicforge setlevel <level>` on the held relic
- `/relicforge hurt <amount> [type]` to test variant health
- `/relicforge refill` to refill Mana and Stamina and clear cooldowns
- `/relicforge inspect` lists the afflictions (stacks, burns, prison, sunder) on the creature you're looking at
- `/relicforge bearer [rarity]`, `/relicforge bearer held`, `/relicforge bearer clear` arm the mob you're looking at
- `/relicforge backrooms` noclips you in; `backrooms leave` goes home; `backrooms piece <id>` jumps to the nearest set piece
- `/relicforge artifact [rarity] [kind|any] [material|any] [quality]` rolls an artifact into your inventory
- `/relicforge sigil [any|blighted|<id>] [rarity]` rolls a sigil stone into your inventory

### Scrolling tooltips
A Relicforge item's tooltip taller than the screen scrolls with the mouse wheel while hovered: the name stays on
top, "▲ N more" and "▼ N more" show what's cut, and the tooltip keeps one height as it scrolls (`core/ui/TooltipWindow`,
`client/TooltipScroll`). Other items and tooltips that fit are untouched.

rf193 (the Blight's look, after the protomolecule): the Blight builds rather than grows. Its rooms are hex halls with
faceted roofs, lit corners, ribs and floor rings; each kind of room has a geometric centrepiece (spire, fractal ring,
sponge pillars, hanging shards, a helix round the Knot); Hives raise spires, rings, helices, arches and sponges in
their territory and hang shards from cave roofs; the Throne grows to radius 64 and nearly twice its Sovereign's height.
Holds cut their own rune traps (Hive-only blueprints) deeper and worse floor by floor. Hegemons, the hostless bosses
the Blight builds toward, are planned in project files blight/blight-hegemons-design.md.

### The Annex (Blight part 5; steps 1 to 4 built, rf264 onward)
The Annex is a whole dimension the Blight has finished taking: an endgame raid, too hard to live in, that you breach,
loot and leave. The full design is in project files blight/blight-annex-design.md. Built so far (step 1 of 7):
- Set a **Breach Gate** in your world (crying obsidian, Blight ichor, an ender eye) and use a **Breach Key** on it
  (a Hegemon Kernel and four ichor). The gate opens for a minute onto a fresh region of the Annex and grows a seal's
  frame round itself; crouch on it to go through. Everyone who goes through the same gate lands in the same region.
- Each Breach is a fresh region (never one you've seen before), 384 blocks round its Beachhead, closed by the Ward.
  This first region is the **Foundry Yards**: stepped plinths of Foundries under conduits on portal frames, Refineries,
  Masts pointing at the caged blue light in the sky, the Beachhead clear where you land.
- The Foundries print creatures near you from what this world's Hives have eaten, as strong as the key's tier
  (strain 125 at tier 1 up to 350 at tier 10). Prints you leave far behind fall apart.
- Crouch on the Beachhead's exit seal to go home to where you came in. A region closes once everyone has left.
- **Haul.** Everything you pick up in the Annex is haul (its tooltip says so, and a counter shows top left). It's only
  yours once you get out by a way out: the Beachhead's exit seal, or a **Recall Flare** (hold it ten seconds anywhere
  in the Annex; everything near comes for you while it burns). Haul doesn't stay in an ender chest, and a box or bundle
  you pack it into becomes haul too. Your own gear is never haul.
- **Dying.** The Annex keeps your haul. Your own things go into a **Death Cache** where you fell; the region waits
  three days for it and the Ledger posts a Recover. Use your Breach Gate empty-handed to go back for it, no key needed.
- **You can't live there.** Beds and respawn anchors crumble, blocks you place are taken back after a couple of
  minutes (with what's in them), and nothing there can be force-loaded.
- **No back doors (rf303).** Only the Annex's own ways lead out: a way out, a Recall Flare, a seal, death. A nether
  portal won't light there, and other mods' teleports or a relic's fold, banishment or slipstream are turned back
  ("The Annex holds you"). The same holds down in a region's Underbelly or Crucible. Ops' commands still work.
- **Ward Lantern.** Set one down and the Annex ignores a 12-block bubble for two minutes: no creature comes in and
  nothing you build there is taken. One per region at a time; it burns out.
- **Attention.** A ring at the top left fills as the Annex notices you: slowly with time, faster with fighting,
  explosions and breaking its Works; slower if you all sneak or cut its conduits; not at all inside a Lantern. At 25 it
  has noticed you (more prints, and it starts taking what you built); at 50 it prints a Hunter team for you and its
  Masts point your way; at 75 walls of light sweep the region (get under a roof); at 100 the region falls in from the
  edge over three minutes. Get out before it's gone.
- **Districts.** A region is split into 3 to 5 districts, wedges round the Beachhead, and the name of each shows over
  your hotbar as you cross into it. The **Grid** (raised causeways under pylons) runs along the borders and round the
  Beachhead. The **Foundry Yards** are always there. The **Refinery Flats** hold tanks of hot ichor that burns and
  drags, crossed on catwalks. The **Mast Forest** is thick with lens turrets on low pickets: they lock on, fire, and
  being seen raises Attention; crouching halves how far they see. The **Index Cloisters** are walled with shelves and
  specimen cases, and every noise there counts half again. In the **Siphon Fields** pits step down to the Siphons'
  bores, with a ramp up each corner and thorns on the steps. From tier 3 a region can hold the **Convergence**, a Spire
  breaking the ground.
- **Sites.** Each district has one raid site, with a lit column over it and a job; clearing it opens an exit seal
  there and raises Attention a step. One is the key's main site, and arriving tells you which way it lies. The
  **Printer Hall** prints until you break its printers, then raises its Print. The **Tank Breach** has valves: break
  them all within a minute and a half of the first, and the tank drains to let out what was in it. The **Crown** is a
  giant Mast with a stair up it: break its high lenses and the Mast Forest goes blind (turrets stop, Attention slows).
  The **Vault** sleeps: break its reliquaries quietly, or wake its Warden. The **Siphon Head** is a deep bore with a
  stair down to its knot, guarded. The **Convergence**'s Spire seal leads down into a Crucible; win it to clear.
- **Constructs.** The Annex's elites, found nowhere else: small bodies of a Hegemon's parts, 3 to 8 blocks across
  (bigger at higher tiers), each with 2 to 4 of a Hegemon's moves, which light up in a vein before they land. They
  climb out of a drained Tank Breach, guard the Siphon Head's knot, and lead every Hunter team.
- Not yet: tiers and records, the Underbelly, rewards and Blight-touched relics.
Debug: `/relicforge annex open [tier]`, `annex key [tier]`, `annex leave`, `annex regions`, `annex close`, `annex attention <0-100>`, `annex sites`, `annex sites clear <n>`, `annex construct [strain] [seed]`.

## Dimension music and ambience (polish package 14)

Our dimensions never play overworld music: every biome names its own (`replace_current_music`), with long gaps so
silence and the level's hum carry most of the time. The Backrooms get worn hold music and a sparse music box, the
Pool Rooms glass notes that agree with their hum's chords, the Annex dark drones and metallic ostinatos, the pocket a
quiet suspended pad. The Annex has its own wind-and-Hive loop, far-off Blight noises and a mood sound; the pocket a
barely-there pressure loop. Leaving any of our dimensions ends with a soft "coming home" sting where you land.

## School, Library and Parkade dressing (polish package 16)

The School and the Library get furniture of their own, as the Hotel, the Mall and the Pool Rooms did. **The School**:
classrooms in rows of desks facing a teacher's desk, a clock over the door and notices pinned up at the back; some
chalkboards span three blocks with one line written across them ("STAY IN", "YOUR SEATS", "2+2=5"); corridors of
lockers broken by trophy cases, drinking fountains, noticeboards and wall bells (which still ring now and then); a
canteen on the ground floor (red-and-cream check, a serving counter, long lunch tables with benches); the gym lit by
caged lamps under its balcony, with hoops on its end walls. **The Library**: stacks with rolling ladders, book carts
and piles of books left on the floor; reading rooms of long tables with chairs either side under green-shaded lamps;
catalogue rooms (card catalogues back to back, a lectern); studies with armchairs round a globe and a lamp; and every
great hall gets a circulation desk with lamps at its ends, catalogues either side, the dictionary on its lectern and
long tables down the hall. **The Parkade** gets a lighter pass: wheel stops in empty stalls, red sprinkler pipes
under the decks, extract fans and lit exit signs over the lanes, pay stations, bollards, extinguishers and convex
mirrors on the walls, and the odd trolley or cone. The wallpaper's peeling strips now actually peel. The School hum
has a tube light failing in it, the Library a long-case clock and a page turning a few aisles over, and each of the
three levels has two more far-off noises (a ball bouncing in the gym, a PA clicking on to say nothing; a "shh" and
slow steps on a creaking board; tyres squealing on a ramp, a barrier arm lifting for no car).

## The Archivist finale (rf418 on; design /mnt/project-files/blight/archivist-finale-design.md)

The overworld's server-ending boss. The Premises is a culture (a petri dish) kept by the Archivist, a cosmic entity
whose gaze was the sun; the Ledger's research and prizes are its. A Hegemon Kernel sent upstairs infects it with the
Blight. Stages: dormant, gated (every Department Head, the Dragon, an Annex Hegemon), prelude (its journal surfaces on
the Ledger board, 12 entries, burned once read, scraps kept in the Journal tab; the Ledger glitches; Under-Archivists
drop torn pages), opening (the sky smashed open, Act 1, the dark beyond the wall), return (Act 3, Ascension and the
set pieces), aftermath (scarred world), cured (the Godbox). Built so far: the shared state and the prelude (rf418), and the rewards (rf420): Original Ink and Vellum write a
relic or artifact of the player's choosing, within what the generator could roll, plus the Shard of the Sun and Sealed
Eye trophies.
Test with `/relicforge archivist`.

## The Archivist finale: Act 1 and the Godbox (design /mnt/project-files/blight/archivist-finale-design.md, sections 4 and 7)
- **Act 1, the Peel** runs while the finale's stage is `opening` (`archivist/fight/ArchivistFight`), on its own clock
  that only moves with someone online (`core/archivist/fight/Pace`). Three blows twenty seconds apart over the most
  people (or spawn) crack, bow and burst the dome; burning debris rains for three minutes (`FallingShard`, craters with
  glowing floors, never anyone's home); later blows every five minutes widen the tear (0.35 to 1) and bring a shorter
  shower. The sky's part of the finale draws the tear and the arms from `client/archivist/fight/FightClient`.
- **Taking**: every few minutes (faster with more online, at most 24) a blighted arm takes a ragged core of ground
  14 to 28 blocks in radius, 22 to 40 deep, 90 to 420 blocks from someone (`CoreShape`); the client copies the core
  into a GPU mesh and draws it rising out through the tear (`LiftedGround`). One in three craters shows a Backrooms
  level in its floor. After every third taking one of its own arms sets an earlier core down near someone, wrong way up.
- **Cracks**: four, round the wall, the first on the side where most people are; each splits the wall the whole way
  through (`CrackShape`, 7 to 11 wide at its foot), with the dark outside (`archivist_rift`) at its far end. Stepping
  in calls `CrackTravel.handler` (the dark beyond the wall sets it; until then it pushes you back). Unloaded wall
  chunks split when they load. `WallCracks.open(server)` lists them, `WallCracks.returnPoint` gives a way back in.
- **Bleeds**: each crack starts a Backrooms level spilling inland, a storey of the level's real plan (`Slab`) laid
  over the ground in a wandering tongue 360 to 960 blocks long, its floor following the ground two blocks a step at
  most, its rim broken short; Facsimiles come out with it.
- **Field stations** (F6A): pods on four legs, half pale shell, half Blight lattice (`Station`). They harvest the
  ground under them up into their lens, draw creatures up (players get held and hurt), keep blighted guards, and root a
  Hive after three minutes. Break the four leg nodes, then the heart (`StationBlock.SEALED`). At most 2 + players
  standing (6), 18 in all.
- **Nobody's home is touched**: takings, stations and debris keep 56 blocks from any respawn point and the world
  spawn, and skip chunks with four or more block entities; bleeds skip blocks with block entities.
- **The damage journal** (`DamageJournal`, F9A): every block the fight changes goes through `FightBlocks.set`, which
  writes what was there (with its block entity's data; containers are emptied into the journal, not dropped) and what
  the fight left, a page per chunk under `<world>/data/relicforge_archivist/journal/`. Taken cores are also kept whole
  (`TakenGround`, `.../taken/<id>.nbt`) for setting down and for the dark beyond the wall's debris islands.
- **The Godbox** (`archivist/godbox`): given to someone online when the stage reaches `aftermath`. Used in the
  overworld it asks twice, then plays the journal back a chunk at a time, bottom up, 6000 blocks a tick, under a boss
  bar (`Rewinding`): a block goes back unless a player has built there since (`Rewind.restore`: back if it is still the
  fight's block or something washable is there now). Everything the fight spawned is removed (marked
  `relicforge_archivist_fight`, also as its chunk loads) and the Hives its stations rooted collapse. Then the stage
  becomes `cured`, and the overworld Blight goes dormant (`Cure.dormant`: no spreading, digging in, new Hives or
  Convergences; standing Hives can still be cleared). Used, it is an empty box that ticks.
- Debug: `/relicforge archivist opening` (state), `opening strike|take [r]|putback|station|crack|debris|clock <n>|forget`,
  `archivist godbox` (give one), `godbox open` (play back now), `godbox reset`.

## The Archivist finale: Act 2, the dark between (design /mnt/project-files/blight/archivist-finale-design.md, Act 2; Jams F7A, F14A)
- **Getting out**: while the fight is on (`Stage.fighting()`), Act 1's rifts (`CrackTravel.handler`) take you to
  `relicforge:dark_between`, onto a gallery round the outside of the wall at the same place round the circle
  (`Beyond.enter`/`throughCrack`). Out here the dish is drawn at a tenth of its size (radius 1500, `BeyondMap`): the
  real wall and gallery are blocks, the rest of the dish, the roof, its tear and the Archivist over it are sky
  (`client/archivist/beyond/BeyondSky`). The tear, its rips, the flaps the hands peel back and hold, and the body (far
  off until the dome bursts, then down to the hole a lurch a beat) are the overworld sky's own (`ArchivistSky.frame`),
  shrunk to this dish (`BeyondView`), so both sides show the same moment. The tear sits
  over the place inside the dish the sky was struck (`ArchivistState.tearX/Z`, scaled down) and widens with the blows.
- **Falling** below y 8, or the fight ending while you're out, puts you back inside on the apron in front of the
  nearest open crack (`WallCracks.returnPoint`), or in front of the wall if none is open (F7A). No death, no fall damage.
- **Threads and anchors (W1)**: 9 anchors (black spheres of Blight lattice, 17 across), two to each of the 4 taken arms
  and one to the Heart (`BeyondMap.arm`). Every anchor has a mooring thread from the gallery, a rise up the wall's face
  and on over the roof to its limb, and a web strand to the next anchor; all are walkable blocks two wide
  (`beyond_thread`, lit blue, dark once cut). Each anchor has 5 knots (`anchor_knot`, hardness 22, pickaxe) on its
  shell; breaking one lashes everyone nearby (6 damage, thrown off), the last one cuts the anchor: its threads go dark,
  its tenders fall, every player is told, and `ArchivistState.cutAnchor` is set for the rest of the finale.
  `Beyond.armLoose(server, arm)` says when both of an arm's anchors are cut.
- **Thread-tenders**: black six-legged chitin spiders (`thread_tender`, tripod gait from `TenderBody`) that crawl the
  threads round their anchor. Up to 3, plus one per broken knot, wake when a player is within 96; they mend a broken knot in
  8 s (hitting one sets it back 3 s) unless a player is within 5, then they strike (4 damage, shove). A cut anchor's
  tenders let go and fall.
- **The Font (W3)**: a well of pale light out past the gallery on the +x side, tied to the Archivist's core by its own
  pale thread. Standing in it builds your share (`ArchivistState.share`) 5% a second, up to 25% + 75% x cut/9; Act 3's
  Ascension spends it (`Beyond.spendShare`).
- **Debris**: about 1,160 islands in the band (hills with trees, quarries with ore, screen panels, Annex and Backrooms pieces,
  with their own animals and monsters), half strung along the threads, half loose. Act 1's taken cores drift out here
  as they are lifted (`Beyond.takenCores`, from `TakenGround`), set down at free slots.
- Test with `/relicforge archivist beyond` (go, go anchor n, go font, back, cut, mend, share, reset). Offline stills:
  `tools/beyond_preview/render.sh`.

## The Archivist finale: Act 3, the set pieces and Ascension (design /mnt/project-files/blight/archivist-finale-design.md, Act 3 and section 5; Jams F8A, F14A, F15A)
- **The Return** is the finale's stage `return` (`archivist/setpieces/SetPieces`). It starts by itself during Act 1 the
  first time someone is in the overworld holding at least 10% of the Font's share while one blighted arm has both its
  anchors cut beyond the wall. Its own clock only runs while someone is online. The set pieces go in order for the
  whole server (F8A), reworked after Jams's playtest (rf441, /mnt/project-files/blight/archivist-return-rework.md,
  R1-R10 all A): the Fingers, the Wheels, the Heart. The Rim and the Falling Sky are out of the order (R7A; a later Stare
  phase folds them in) but still run from the test command. Each one won gives everyone who took part 35% more share.
  One boss bar for everyone in the overworld (R1A) is the Archivist's Blight across the whole Return: the Fingers burn
  off the first 45%, the Wheels the next 25%, the Heart the rest.
- **Ascension (W3)**: the Ascend key (U) with a share of at least 10% makes you a figure of white light 32 blocks tall
  (`client/archivist/setpieces/GiantFigure`) that flies. The body underneath stays a person's size; only the eyes move
  up into the figure's head. A whole share lasts 75 s. Swinging is the figure's blow: it lands on the first Archivist
  part (or thing the fight brought) within 56 blocks along the look for 20 damage, every 15 ticks, or throws the
  ground you carry. While Ascended you can't break or place blocks or hurt anything else (F15A), and you take a quarter
  of any damage. You come down when the share runs out, on pressing U again, on leaving the overworld, or when the
  Return ends, with slow falling.
- **The giant's moves (rf441, R5A)**: its right click is, in order, a parry (a swat coming at it), a press to hold the
  finger it has hold of (both at once on the beat), a throw of a rider along the look, or a grab at a finger's tip within
  44 blocks. A player at their own size right-clicks a giant to ride a shoulder (`ShoulderSeat`, two at most), can fight
  from there, and lands safely when thrown or getting down. A beat ring under the crosshair (`FingerFx.hud`) times it.
- **The Fingers (rf441, R2A/R3A, replaces the Reach)**: one finger at a time comes in through the hole from the next
  blighted arm, landing 90 to 220 blocks from the tear on the side toward someone's home, tip outward. It is real
  blocks (`core/archivist/setpieces/FingerShape`): the forefinger of the sky's pointing hand at scale 0.265, about 28
  wide at the base and 350 long at 45 degrees, from its base knuckle just over the build limit (the sky draws the hand
  above, `client/archivist/FingerSky`) down to the claw sunk 3 into a trench. Its back climbs a hop at a time (tested).
  It bucks every 2 beats (the tip sways up to 3 blocks), lurches 3 blocks on every 4 beats through spare ground (40
  short of a home it pounds instead), and flicks every 4 beats: the beat before, its knuckles light; then whoever is
  standing on the claw and not crouching is thrown off. It moves 7 ticks after each beat, once the wrestle's window has
  closed. An Ascended player who grabs the tip holds it still (no buck, flick or lurch) for every beat they press
  within 6 ticks of; 3 misses (or presses off the beat) and it tears free. Its blocks are rebuilt by difference, up to
  2,500 a tick, sets before clears, and anyone a block lands in is lifted on top. Three seams sit across the back of
  the middle joint; all cut, the middle and the claw fall and crumble, the stump is pulled back up, it screams, its eye
  snaps to whoever cut it and it leans in. Fingers: 3 + players, at most 8. Every second finger severed frees a
  blighted arm whose anchors are cut; the rest come free when the Fingers are won.
- **The Archivist's attacks (rf441, R4A)**: the **stare** (every 26 s, two beats of a lit line on the ground through
  someone, then a 6-wide column of light sweeps it a block a tick, 6 damage a second, scorching and latticing spare
  ground; cover overhead or a giant standing in it shades anyone within 6 blocks of the giant, and the giant's share
  burns 1.4 times as fast); the **swat** (every 18 s at the giant nearest the finger, one beat of warning, striking on
  the beat; a parry in the 8 ticks before the strike leaves the finger stunned for 6 s with its seams taking double;
  missed, 24 damage and the giant is knocked down to its own size); the **lean-in** (12 s after each finger severed:
  its sun-eye comes down into the hole to 6300, a column of light 48 across under the hole carries giants and their
  riders up under its face, three of its eyes hang there as real targets, one blow each; all struck, it reels back
  early; after, the column lets everyone down gently). Blight rain is not in yet.
- **The Font's motes (rf441, R6A)**: a seam drops one, a severed finger three (on the ground under the cut), a struck
  eye three (at the column's foot). Only players at their own size pick them up; walking up to a giant's feet or riding
  its shoulder gives it 5% of a share each. Carried motes drop where their carrier dies.
- **The Rim**: the two stair Pillars nearest round the wall to the tear are the holds (two points either side of the
  tear if the wall is off). The meter fills by 1/150 a second for each Pillar with an Ascended player within 72 blocks,
  plus 1/600 for each freed arm. It slips by 1/400 a second when nobody holds, and each climber drags it back by 1/900.
  Climbers start at the wall's foot beside the holds and climb a block every 16 ticks, leaving lattice behind; one
  that reaches the top costs 6% at once. Full meter wins.
- **The Falling Sky**: the two arms still blighted hang as pinned limbs 90 blocks out from the tear. Lumps of taken
  ground fall slowly over players within 600 blocks of the tear. Someone Ascended catches one within 18 blocks and
  throws it with the blow. 3 + (players - 1) hits on a limb whose anchors are cut frees it. Uncaught ground craters
  where it lands, or bursts to dust over a home or base.
- **The Wheels**: three rings (radius 30 to 40, 36 blocks apart, the top one 30 under the build limit) over the tear
  (`RingArena`). Each ring has four sealed eyes that travel round it. The Blight turns 10 blocks of the band to lattice
  each beat; the lattice bites (2) and blighted zombies, husks and spiders come up out of it. A column of light over
  the tear lifts people at their own size to the ring that's on. Anyone falling off is slowed. The three are the
  Witness's three inner rings, the ones the sky draws as the Blight's by the Return (the outer three and the hub ring
  are still its own, so they aren't fought).
- **Lined up with the sky** (rf426, Jams's approved sky previews: arms hang from a ring of six hubs, the body comes close
  only once the dome is open): the arms are the sky's six (0-3 the Blight's, the anchors beyond the wall tie to those),
  and `ReturnPacket` tells the client the finger's pose, the stare, the lean and the beat (`ReturnClient.F_*`), where
  each Falling Sky limb hangs, and which arms are freed, so the sky draws each from its hub down to the world.
- **The Heart**: hangs over a disc of light at the top ring's middle, and the column now lands you on the disc. Its
  health is 1200 + 500 per extra player, times 1 + 0.25 per anchor still uncut. It lashes everyone within 48 blocks
  every 3 s. At a quarter health the **Recall (W6)** goes off: the server's Findings (each dossier's paid deeds) give a
  strength of round(log2(1 + findings)), from 1 to 10. Strength 10 ends it; below 10 the Heart drops to
  2% x (10 - strength) of its health for a last stand.
- **The end**: the Heart broken moves the world to `aftermath`, every arm is freed, and everyone who took part is paid
  `WritingService.reward` once per world (`ArchivistState.rewarded`), now or when they next log in. Taking part means
  hurting a part, Ascending, holding something, catching ground, or being within 400 blocks when a piece is won.
- Every block the Return sets goes through `FightBlocks` (the Godbox's journal); its parts and creatures are marked.
  Test with `/relicforge archivist return` (start, piece, win, stare, swat, lean, motes, ascend, cut, recall).

## The Archivist finale: the sky (design /mnt/project-files/blight/archivist-finale-design.md, step 2; Jams 1A-16B, previews approved)
- **The prelude tells** scale with the journal's corruption (`client/archivist/ArchivistSky`): the sun blinks shut for
  a moment, a patch of screens goes blue and shows a hex lattice behind it, three knocks on the dome from outside (the
  screens crack in a star and shake, with sound), and late on a dim glimpse of the Witness's body through screens that
  fade out. They get more often as corruption climbs and never happen at 0.
- **The smash** (`DomeTear`) plays on the server's three blows (`Pace.tear`), mapped onto the tear's own clock: a crack,
  then a burst, then each blow rips the hole wider in abrupt steps. Panels around the hole sag, shatter and fall as
  shards and debris; torn strips peel back. On later blows (`STRIKE_LATER`) the hole grows again by 1 - 0.85^n.
- **The hands** grip held strips at the rim from outside (`DomeTear.grip`) and peel them back; they do not reach into
  the dome. Arms hang from the hub ring above. In Act 1 a reaching arm lerps from its grip down to the ground; in Act 3
  the Reach's wrist and the Rim's holds take over (`ReturnClient`): the arm being fought comes down from its own hub
  to the wrist, two freed arms (gold again) heave under the rim at the Rim's holds, and in the Falling Sky each pinned
  limb hangs from its hub down to its limb. Freed arms go back to gold by which arm came free, not how many (rf426).
- **The body** (`WitnessMesh`) sits far above the dome (y 30000) until the dome opens, then lurches down to 13500 on the
  beat. Arms taken by the Blight draw blighted (blighted - freed); in the aftermath it is clean.
- Drawn in the indoor sky (`client/sky/TornSky`): behind the screens, a dark sphere with stars, the body and the outside
  pieces; in front, the pieces that came through, the inside arms, the sun's lid and the blue lattice. Cut screens are
  rebuilt only while the tear is active. Test with `/archivistsky smash|open|return|after|knock|glimpse|blink|blue|off`
  (client, op).
- rf428: the body glides down to the hole over 30 s (no lurches); held flaps stand up at the rim and the hands close
  over their top edges; the blink's lids close over the painted sun itself.

## Cornerstone: Mimicry (built in rf443)

User's ask (Jams, 2026-10-19): cornerstone "set pieces" like necromancy and the fold that a whole build grows around;
idea 2 of `relic-powers/cornerstone-rites-ideas.md`. Rite kind `mimicry` (`core.rite.MimicryRite`), from Rare.

- **Copying.** With the relic equipped, look at a creature (within 24-32 blocks, about 30 degrees of your eye line,
  in sight) while it uses a move. Each sighting counts once per 2 s per creature and move; after 3 (a boss 4, alone 2,
  Perfect Copy one fewer) the move is copied into the relic's **library**. Copyable moves are written down in
  `core.mimicry.MoveBook`: 30 vanilla moves (shots, blasts, strikes, blinks), every Facsimile kit move, the Blight
  Hegemon's and the Leviathan's moves, every Department Head room move (read against the pool: a move that is also a
  delivery is cast as itself, a payload rides a bolt), and any other relic's cast (not a rite's or a set piece's).
- **A copy** (`core.mimicry.Technique`) is a small relic: delivery, form, up to 3 payloads, elements. It is cast as the
  mimic relic, at its rarity, level, potency and modifiers, through the normal cast path, and at 75-100% of its power
  by mastery (0-12; +1 each cast and each fresh sighting). Trophies x1.15, fused x1.2, counterfeit x1.1. A copy of a
  slower move keeps the copy's cooldown.
- **The library** (on the stack, `RelicMimicry`, `core.mimicry.Library`): 6/9/12 copies (Rare/Fabled/Mythic, +3
  alone); the oldest unreadied copy is forgotten for a new one. **Readied** copies: 3 (5 Mythic, +1 alone). Cast fires
  the current copy; sneak-cast steps on to the next and fires it (`MimicryRite.actions`, CastBindings).
- **Ranks.** Rare copies creatures; **Fabled** also bosses (their moves are **trophies**: up to 8 more, never forgotten)
  and other players' relic casts; **Mythic** readies five, fuses two copies with mastery 6+ into a new move (the
  first's delivery, both payloads alternating, both lead elements; up to 3 fused), and a kill copies its victim's last
  move at once.
- **Panel page** (G, `core.mimicry.LibraryPanel`): ready/put away each copy, which readied copy is next, forget one,
  the moves still being learned (sightings so far), and fusion at Mythic.
- **Supporting entries** (from Rare; each binds a relic to the rite, so a non-mimic relic with them answers its hits
  with the current copy, 21-27% chance, rests 3 s): payload **Read** (a hit marks the creature for 10 s; sightings of
  it count 3 times), motif **Counterfeit** (copies are also cast in this relic's lead element, 10% harder), modifier
  **Perfect Copy** (only on a mimicking relic: copies fire at full mastery, one sighting fewer).
- **Alone:** +3 library, +1 readied, one sighting fewer, +10% power. Psychic leans to it, spatial and shadow a little.

## Puppetry (cornerstone idea 7; Jams approved the ten cornerstones 2026-10-19)

A cornerstone rite like necromancy and the fold, built so it can't be mistaken for necromancy: thralls are raised, last
a while and think for themselves; puppets are **built once, kept for good and steered**.
- **Collect:** every kill leaves a frame on the relic's bench. **Shape:** on the panel's Bench tab pick a frame, graft
  parts from others (the ossuary's rules), pick a rig and build: the frames are spent. On the Puppets tab name each one,
  refit its rig, mend it with string, or scrap it (its frame goes back).
- **Play:** cast drops the troupe on its strings; cast at a creature sends them at it, at the ground holds that spot;
  sneak-cast pulls them back to guard (they strike what hits you and what you hit), and again folds them away. Strings
  drag stragglers back and reel them in past twice their length. A puppet at no health breaks and goes back in.
- **Companions:** `string` payload (ties a creature on for 8 s; binds puppetry to its relic, whose hits then steer the
  troupe), `hidden_blade` motif and `nimble_fingers` modifier (both need a puppeteer's relic).
- **Ranks:** Rare 2 fingers (blades, launcher), Fabled 5 (+ poison tank, shield), Mythic 10 (+ grapnel), and Mythic
  changes the rules: bosses leave frames and one puppet can be a fallen boss.

## Manifest, a cornerstone rite (cornerstone idea 2)
A spirit stands behind you and fights with you. Casting a `manifest` relic (Rare and up) calls it out. With it out, a
cast at a creature in its reach sends it rushing in with a barrage of blows, each carrying the relic's payloads at a
share set by its Power; a cast anywhere else sends it to that spot to fight what comes near, and casting again calls it
back. Sneak-cast has it guard you (it takes a share of each blow on you); again, it withdraws. Blows on the spirit hurt
you instead.
- **Stat sheet** (the relic's "Spirit" panel page): Power (each blow's weight), Speed (blows per rush, how fast they come
  and how fast it travels), Range (how far from you it goes), Durability (how much it takes on guard, how little of its
  hurts reach you), each E to A. Points come from the rank (Rare 3, Fabled 4, Mythic 5; 2 more standing alone), one per
  8 relic levels, and one each time its own kills reach 10, 25, 50, 100 and 200. Points can be taken back any time.
- **Fabled**: an ability from its lead element, landed by each rush's last blow (fire's Embers, psychic's Time Skip,
  spatial's Rift pulling things to you, ...).
- **Mythic**: a named deed (Giant Slayer, A Thousand Blows, Guardian, The Long Arm, Reaper). Done, the spirit evolves
  for good ("Requiem"): its ability takes its absolute form, its stats can reach S, it has 2 more points, and it
  strikes back at whatever hits you by itself.
- **Entries beside it**: payload In Sync (hits harder on what your spirit just struck, or you, for its blow), motif
  Remote (with the spirit away, the relic is cast from where it stands), modifier Automatic (Manifest relics only: it
  fights alone and reaches farther but takes no orders).

## The Patron, a cornerstone rite (built in rf448; idea 16 in relic-powers/cornerstone-rites-ideas-2.md)

Jams's ask: a pact with something bound to the relic, strong boons paid for with favour, earned by offerings and
by doing what it asks. Built on the rite pattern (necromancy, the fold).

- **Who it is** (`core.patron.PatronKind`): six patrons, each drawn by elements: the Drowned God (water, ice), the
  Starved Saint (radiance, blood), the Archivist's Echo (psychic, void), the Ash Tyrant (fire), the Green Crone
  (verdant) and the Hungering Dark (shadow, necrotic). Each has two kinds of kill it likes, the offerings it takes,
  a boon, four gifts in order and the deeds it asks for. Every relic's patron also gets its own name ("Ulmarrow, the
  Drowned God"); the signature is named for it ("the Oath of the Drowned God").
- **Which relics** (`core.rite.PatronRite`, from Rare): the `beseech` delivery performs it on cast; the `offering`
  payload and `invocation` motif bind it; radiance, psychic and shadow relics (water a little) roll it by
  affinity. Trigger: cast (beseech), kill (a relic kill may draw the boon, 20-50%, rests 20 s), or fatal on a pure
  passive (a killing blow turned aside for twice a boon's favour, rests 300 s).
- **The pact** (`core.patron.Pact`, on the relic's stack as `RelicPact`, so it goes with the relic): favour 0-100,
  fading 12 a day untended (6 with `faithful`), worked out lazily from when it was last settled. Mood is favour less
  15 per grievance: wrathful (below 0: answers nothing, gifts withheld), restless (gifts withheld), content, pleased,
  exalted (boons last x0.6/x0.85/x1/x1.15/x1.3).
- **Favour comes from** kills it likes, by any means while the relic is equipped (max health / 10, within 0.5-6, x2.5),
  kills the `offering` payload marked within 8 s (x3 more, whoever made the kill; bosses +20), offerings handed over
  on the panel (an item table per patron; it takes only what fills it, or what an offering deed still needs), and deeds.
- **Spent on** a boon (cast or the panel): its effects for 10/12/15/18 s by rank, costing 30/25/20/15 favour; Mythic
  adds a level. **Mythic** sneak-cast (or the panel) with 70 favour calls the patron itself: a great thrall (1.6x
  body, its colour, kin perk, 85% power) for 15 s.
- **Deeds** (`core.patron.PatronRequest`, Fabled and up): sneak-cast (or the panel) asks for one; take it on or refuse
  it (-5). Slay N of a kind, go to a place (Nether, End, Backrooms, below y 0, above y 150, the ocean), keep a rule
  for minutes (no damage, no eating, no armour; breaking it starts the count over) or bring N of an item. Three in-game
  days to do it; it asks more each time and pays 20-44 favour. Done: a grievance forgiven and, while it has any left
  (2 at Fabled, 4 at Mythic), a gift. Failed or abandoned: -15 favour and a grievance.
- **Gifts** are its passive effects, kept up every 5 s (16 s each, so night vision never flickers) while it's content.
- **Lone rite**: boons cost x0.8 and last x1.5, everything given is worth x1.25, one more gift, kill chance +10%.
- **The panel page (G)**: favour gauge and mood, beseech and call, its boon, what it likes and offer buttons for what
  you carry, the deed (take on, refuse, progress, time left, abandon) and its gifts (granted, withheld, locked).
- **Presses** (`PatronRite.actions`, through CastBindings): cast is the boon; sneak-cast calls it when it can come,
  else petitions it (Fabled+). With neither, sneak-cast stays free for the relic's secondary.
- **Entries**: delivery `beseech`, payload `offering` (primitive `offering_mark`), motif `invocation` (on 20% of hits
  a content patron strikes for 60% of a relic hit, 2 favour; primitive `invoke_patron`), modifier `faithful`.
- Players only: a bearer's patron relic does nothing (`RiteRuntime.PLAYER_ONLY`).

## The Exosuit (cornerstone idea 8, built in rf449; Jams approved the ten cornerstones 2026-10-19)

A cornerstone rite like necromancy and the fold: a suit of modules the player forges, racks and fits over time.
- **Collect:** modules are forged at the Hearth. An **Exo Schematic** (paper, iron, redstone and a relic shard) plus
  three of any artifact metal makes a module; the anvil's pattern picks which one, the metal's rank and the forging's
  quality set its grade (0.8 for Common metal up to 1.4 for Mythic, times 0.85-1.15).
- **Shape:** the suit's panel page (G) has a rack (4/6/8 modules at Rare/Fabled/Mythic, +1 alone) loaded from the
  inventory, six slots to fit them in, and a summary of what the fitted suit adds up to. Ejecting gives the item back.
- **Slots:** chest, arms, legs (Rare), back and right shoulder (Fabled), left shoulder (Mythic).
- **Modules:** plating (armour, toughness), servos (speed, jump, no fall damage), shield (turns part of a frontal blow
  for Heat), heat sink (vents faster), blade (extra melee damage), drone (slow heals), and from a Fabled suit
  thrusters (flight that costs Heat each second), beam (chest) and launcher (shoulders, three missiles).
- **Heat** is the shared `heat` resource: weapons, flight, shields and drones warm the suit, it vents each second, and
  overheating takes the suit offline (no flight, no weapons, slow falling if airborne) until it cools.
- **Play:** cast folds the suit out around you. While it's on, cast fires every weapon in one volley and sneak-cast
  stows it (CastBindings; with no weapons, cast also stows). Death, logout, a dimension change or losing the relic stow it.
- **Ranks:** Rare is a partial suit (armour and utility), Fabled adds flight and weapons, and Mythic changes the rules
  with a second mode: **siege** (crouch still for a second to plant: weapons hit 1.5x for half the Heat, plates hold
  1.5x, you can't move) or **phantom** (crouch still to cloak: invisible and dropped by mobs while crouched, warming
  steadily; the first volley out of the cloak hits twice as hard).
- **Supporting entries:** modifier `light_frame` (only on a suit: half the armour, faster, 1.3x venting, flight 0.6x
  Heat), motifs `afterburner` (while suited, this relic's casts hit 1.3x and add 12 Heat) and `salvage` (while suited,
  kills heal 15%). Both motifs check the new `self: suited` condition.
- **Alone:** +1 rack slot, +10% weapon power, +1 venting.
- **Look:** the suit is drawn in 3D on the player (`client.exo.ExoLayer`, boxes from `core.exo.ExoMesh`) and on the
  first-person arms: a gunmetal frame with the relic's colour, each module's own shape in its colour, glowing parts
  full-bright (dark while offline). Previews: `tools/exo_preview.py`.

## The Grove: a garden that fights (cornerstone rite, built rf450; Jams 2026-10-19, idea 14)
Spec: /mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md, idea 14. A rite kind (`core.rite.GroveRite`,
handler `grove.GroveService`) on the necromancy and fold pattern.
- **Who gets it.** From Rare. Bound by the `sow` delivery (Rare, cast: plant the picked seed where you aim) and the
  `seedling` payload; otherwise by affinity (verdant 4, earth 1, water 1), whose relics plant on a kill (49-63% of them)
  or a hit (30-40%), resting 6 s between. Name: "the Wild Grove", "the Ashen Thicket"...
- **Plants** (`grove.GrovePlant`, an entity drawn from vanilla block models by `client.grove.GrovePlantRenderer`) grow
  over real time from a seedling (a quarter size) to full: untended 4/3.5/3/2.5/2 minutes by rank (x0.8 alone, x0.5
  `fast_bloom`), times the seed's haste. A tended grove grows faster: +20% per own plant within 8 blocks (up to 3),
  +40% with the keeper within 16, x1.5 with a World Tree standing in the dimension (`core.grove.GroveSpec`). They work
  from 35% grown at half strength, full when grown; time spent unloaded counts as untended. Plants: 2/3/4/6/8 at once
  (+2 alone; the oldest withers), health 16-48 x vigour (+25% alone), strength 0.8 + 0.1 per rank (x1.2 alone) of the
  relic's hit. Allies can't hurt them; foes and blasts can, fire can't. Their roll call is `grove.GroveSavedData`.
- **Species** (`core.grove.Species`): the green four, thornwall (a solid wall: cuts and slows what pushes in), mendtree
  (heals allies 5% within 6 every 3 s), spitting pod (45% of a hit at the nearest foe within 12 in sight, every 1.5 s;
  the pod turns to it) and ward oak (Resistance I within 6, foes' projectiles stop in its crown). Wild seeds
  (`core.grove.WildSeeds`), found by cutting plant blocks (12%) or slaying creatures (8%; a blighted one gives the
  Blight's seed, 25%) in a place the library lacks: needle cactus (desert: spine burst), rimebloom (snow: slows),
  strangler vine (jungle: roots), bog lily (swamp: poison), puffcap (mushroom/dark forest: blinds), tidekelp (water and
  the Abyss: pulls foes in), emberroot (Nether: burns), chorus spire (End: blinks foes away), hum-lily (the Backrooms
  and the mod's other places: reveals foes through walls), chitin bloom (the Blight and the Annex: drains foes to heal
  allies). Plains give the mendtree, forests the oak, savanna the pod, anything else the thorn.
- **The seed library** (relic stack `RelicGrove`, `core.grove.SeedLibrary`): 4/5/6/10/14 seeds (+2 alone), starting with
  two of the green four (a verdant relic always with the thorn). The panel page (G, `core.grove.GrovePanel`) picks the
  seed planted next, throws one out, lists the plants standing (growth, distance) and, from Fabled, **crosses** two
  seeds for a level of experience (`core.grove.Crossing`): the child grows into the first's species and does the
  second's work too at 60% (its graft, shown as blooms in its crown); vigour, haste and reach are the parents' mean
  +-0.12 (a cross of one kind sharpens instead: +-0.2, keeping the graft). Each cross of the same pair breeds anew.
- **Mythic: the World Tree.** Raised from the panel where you stand (not in the mod's own dimensions), one per relic:
  300 health, Resistance I and 3% healing to everyone of yours within 10, mends your plants within 24, and every plant
  of the relic in its dimension grows x1.5. Sneak-cast beside your plants walks the **root road** to the tree; at the
  tree, it goes to your newest grove more than 24 blocks off.
- **Cast bindings** (`GroveRite.actions`): cast plants; looking at one of your plants, sneak-cast uproots it; otherwise
  with the road open, sneak-cast takes it; with neither, sneak-cast stays the relic's secondary.
- **Supporting entries:** payload `seedling` (`plant_seed`: the target is slowed by roots for 8 s; if it dies meanwhile
  your picked seed sprouts where it fell, or on a relic with no Grove a stray thornwall for 30 s), motif `overgrowth`
  (needs a garden relic; `tend_grove`: every hit grows your plants within 16 of the target by 4%), modifier
  `fast_bloom` (halves growing time). All three, and sow, carry the `garden` tag; plants are a player's (bearers never
  carry them).
- **Against bosses (rf502):** a boss fights the garden: its read counts working plants as summons (its sweep takes 35%
  of their health), it tramples plants it walks into and its blows land on plants beside what they hit, and behind pace
  it tears out the nearest plant every 8 s. Roots only still a boss that let the slowness land, walls and kelp don't
  move bosses, chorus doesn't blink them, and their shots pass ward crowns. In a boss fight you're mended by one
  mendtree at a time.
- **Damage (rf512):** a Grove relic hits at 60% of its rank's damage (its plants with it), unless it rolled the
  **Slow Growing** motif (Rare, binds the Grove): full damage, but it waits 2.5x as long between casts and its plants
  take 2.5x as long to grow. Plants carry their power and vigour once (they used to count it twice).

## Contagion, a plague you design (cornerstone idea 20, rf451)

Jams's ask (2026-10-19): a set piece that is the cornerstone of a plague-bearer's power set. Infect a creature with your
strain; it spreads between creatures on its own, wearing them down, and the strain evolves as it spreads.

- **The rite** (`contagion`, from Rare). The `sow_plague` delivery's cast infects the creature you aim at (20 blocks)
  and lands the relic's payloads on it. Other relics roll it by affinity (corrosive, verdant, necrotic) or through the
  `patient_zero` payload: then a share of hits infect (18% up, rests 4 s), or what the relic kills bursts over what's
  within 4 blocks.
- **Hosts.** Rare 8 at once for 20 s, Fabled 16 for 30 s, Mythic 24 for 40 s (alone: half again, +10 s). A host that
  recovers can't catch the same strain for a minute.
- **Symptoms** (tier I-III, every second): Rot (5/8/12% of a relic hit), Fever (3/5/8% as heat, Weakness I/I/II),
  Madness (12/20/30% a second to turn on the nearest creature), Wasting (Vulnerable I-III), Lethargy (Slowness I-III).
- **Ways to spread:** Airborne (2.5/3.5/4.5 blocks, 12/20/30% a second), Touch (50/75/100% per blow either way, brushing
  15/25/35% a second), Waterborne (while wet, to wet creatures within 5/7/9 blocks, 20/30/40%), Bloodborne (a wounded
  host spatters 2/3/4 blocks at 30/45/60%; a dying one infects everything one block farther). At most two new hosts per
  host a second.
- **Every strain differs.** The rite rolls one symptom and one way to spread (Mythic: three symptoms, one at II, and two
  ways), leaning on the relic's elements: corrosive and necrotic rot, fire fevers, psychic maddens, blood wastes, ice
  slows; wind carries it on the air, water in water, blood in blood.
- **Evolution (Fabled up).** Each new host earns a point (1.5 alone). The relic panel's Strain page (G) shows every
  symptom and way to spread with its numbers and buys the next tier: 2, 5 and 10 points. Reset gives half the points
  back. Ending the outbreak cures every host at once.
- **Pandemic (Mythic).** A switch on the panel: three times the hosts, spreading half again as often, 1.5 blocks
  farther, three new hosts a second each. Off again whenever you like.
- **Flare-up (Fabled up, sneak-cast).** Every host within 24 blocks wakes, its symptoms bite twice as hard once, and it
  sheds the plague. Rests 12 s.
- **Supporting entries.** Payload `patient_zero` (what it hits catches the strain; binds the rite). Motif `outbreak`
  (a dying host bursts over 4 blocks, infecting all of it and hurting it for half a hit). Modifier `dormant` (a new
  infection sleeps unseen for 8 s, spreading half as well, then its symptoms come on half again as hard).
- **Who's safe.** Never the owner, allies, pets, thralls or servants, armour stands, or anything under Blightward (a dose
  cures a host and keeps it clean for two minutes). Players and villagers only with the `relicforgeContagionPeople` game
  rule (off by default), and players only where PvP allows. Bosses catch it, suffer half and never go mad.
- **How it reads.** Hosts breathe a sickly puff of the element's colour tinted green (red in a pandemic); a new
  infection draws a thread from its source; dormant ones show nothing. Symptom damage has no attacker, so sick creatures
  don't know who made them sick, but your kill still counts.

## Umbral (cornerstone idea 12, built in rf452)

Jams approved idea 12 of `/mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md` (2026-10-19): living in
shadows. Built on the fold/necromancy pattern: a rite kind, a collection shaped over time (the shadow's hold), a panel
page, entries on other axes, Rare/Fabled/Mythic tiers and a lone-rite bonus. It sits near necromancy but nothing in it
is dead: the hold keeps living creatures as they were, and a servant that falls sinks back wounded rather than crumbling.

- **Which relics.** The `umbral` delivery (Rare, rite_cast) always casts it. From Rare up a relic leaning into the dark
  rolls it by affinity (shadow element 4, otherwise void 2, psychic 1); such a relic doesn't cast it, its hits do
  (trigger `hit`, 12-16% chance, rests 6 s): standing in the dark, a hit steps you through the target's shadow to come up
  behind it, or swallows it when it's worn down and the hold has room.
- **Sink** (cast, Rare up). Where the light is at or below the rite's `dark` (7; 11 with `deep_shadow`; +1 alone), or in
  a nightfall or eclipse patch, you sink into your shadow for 8/12/16 s (x1.5 alone): hidden whole (the vanish packet:
  armour and held items too), Speed II, and nothing hunts you from more than 1.5 blocks. Only an ink shadow sliding over
  the floor shows where you are. Stepping into light, a blow, your own swing or the time running out bring you up.
- **Come up** (cast while under). Looking at a creature up to `reach` blocks off (16/24/32, x1.5 alone) you come up out
  of its shadow, behind its back (else beside it), facing it, and the cast's payloads land on it. The way there must be
  connected darkness: sampled a block apart, one bright block in eight is let through, never two in a row
  (`UmbralSpec.connected`). Not looking at anything: you come up where you are. The first blow within 2 s of coming up
  is an ambush, x1.5.
- **The hold** (Fabled up; relic panel G, page "Shadow"). Stacks: 6 (Mythic 12, +3 alone), sunk from your main hand and
  taken back from the page (never a relic). Creatures: 2 (Mythic 4, +1 alone), swallowed with a sneak-cast at one within
  6 blocks under 30% health (Mythic 40%), or at any health once shadow-bound, up to 60 max health (Mythic 150). Your own
  pets go in at any health (a pet carrier). Bosses, players, thralls and others' servants or pets never.
- **Servants.** Sneak-cast (or Raise on the page) raises the next creature out of a dark spot (where you look, or your
  feet from the page) for 30/45 s (+15 alone). It is the creature itself, gear, name and all, fighting for you as a
  dominated creature does (`DominionService.bind`). Every 3 kills it makes deepen its bond (up to 5): +10% health and
  attack each, transient. When its time is up it sinks back as it is now; if it falls it sinks back at half health and
  rests 60 s. The page picks which one rises next, raises any, calls one back, or lets one go free at your feet.
- **Eclipse** (Mythic). Sneak-cast while under: the light is swallowed 14 blocks around you (17.5 alone) for 15 s,
  rests 90 s (60 alone). Inside, everything counts as dark, your foes get Darkness and lose any target more than 4
  blocks off, and you stay under as long as it lasts.
- **Entries.** Payload `shadow_bind` (roots for 3 s and pins the shadow: swallowable at any health). Motif `nightfall`
  (hits leave a 2.5-block patch of night for 6 s: dark enough to sink into or rise from, creatures inside lose targets
  past 4 blocks, players get Darkness). Modifier `deep_shadow` (needs less dark: +4 light). New primitives
  `shadow_bind` and `nightfall`.
- **Presses** (core.cast.CastBindings): above ground cast sinks; sneak-cast swallows the creature aimed at when it can be
  taken, else raises from the hold, else is left to the relic's secondary. Under, cast comes up; sneak-cast is the
  eclipse when it's ready.
- **Saved.** The hold is JSON on the relic stack (`RelicShadowHold`), creature and stack data as the game saves them.
  Sinking, ambushes, patches and servants live in memory; a servant out when the server stops (or its owner logs out)
  sinks back. The hold keeps each creature as it was when it rose, so Call back restores a servant that can't be found.

## Fortune (built in rf453; cornerstone 18)

Jams approved the second ten cornerstones on 2026-10-19 (spec: project file `relic-powers/cornerstone-rites-ideas-2.md`,
18). A luck meter you spend to bend chances; luck spent short turns into debt that comes back as bad luck.

- **The rite** (`fortune`, from Rare). Any relic can roll it by affinity (radiance leans most; psychic, void and metal a
  little). The `roll_the_bones` delivery (Rare) performs it on a cast; the `jinx` payload and `double_or_nothing` motif
  bind it. Its state lives on the relic stack (`RelicFortune`): luck, debt, the charm case, the charms set, borrowing,
  rerolls used.
- **Luck.** Meter 50/75/100 (+0-5), one point every 3/2.5/2 s while equipped, +2 a kill (+3 more when a kill-fed relic
  makes it). Alone: x1.25 meter, x1.5 refill, bends 20% cheaper, one slot more, x1.5 streaks.
- **Charms**, each bending one chance and spending luck when it does (odds and cost by grade tin/silver/gold at 1/3/6
  copies):
  - Rabbit's Foot: a blow that didn't crit crits (20/30/40%, 4/4/3 luck). Any stat crit: relic hits and melee.
  - Horseshoe: a blow aimed at you misses (10/15/20%, 6/5/5).
  - Four-Leaf Clover: a kill drops its loot twice (25/40/55%, 5/5/4). Plain stacks only; tagged items never double, nor
    anything a creature carried (chested mounts, inventory carriers, mobs that pick things up); no luck is spent on a kill
    with nothing to double.
  - Lucky Coin: a failed chance of your relic comes up (hit rites, chance rules, a double-or-nothing toss; 20/30/40%, 3/3/2).
  - Cat's Eye: a kill that dropped no relic or shard rolls again at 3x the odds (15/25/35%, 10/9/8); luck is only spent
    when the second roll draws something.
  - Wishbone: a killing blow leaves you on 20% health with a second's grace (30/25/20 luck; rests 180/120/90 s, kept
    across relogs). Never against /kill, the void or a duel, and only after free saves (undying, a fatal rite) pass.
  A relic starts with a tin rabbit's foot, horseshoe and clover. Each kill has a 4/5/6% chance to turn up a charm (x1.5
  from a Facsimile, sure from a boss); monsters lean to horseshoes, cat's eyes and coins, animals to feet and clovers,
  fliers to wishbones. Rare relics only find the starter three. Thralls, minions and summons bring no luck or charms, and a
  farmed chunk turns up charms as rarely as it gives relics (ChunkRelicBudget). Jinxes never take on bosses.
- **Slots**: 2/3/4 (+1 alone), set on the panel page (G).
- **Debt.** Short of luck, a bend borrows the shortfall (toggle on the panel) up to 50/75/100% of the meter. Luck
  gained pays debt first. While in debt, misfortune (5% up to 30% at the cap): your crits and chances fail and blows
  at you land half again as hard. Pay it with experience on the panel (10 a level), or sneak-cast `roll_the_bones` at a
  foe (a monster, something after you, a player you may fight; never a boss) to pass the curse: it's jinxed for 6-20 s
  at 20-50% strength and the debt goes with it, but if it outlives the jinx the debt comes back.
- **Lucky Streak** (casting `roll_the_bones`): 6/8/10 s in which every set charm is sure to bend (still paying).
- **Mythic**: once, with a full meter (spent), reroll one of the relic's own dormant shifts on the panel: a new shift at
  the same level as generation could roll it, never the old one or an entry the relic already has.
- **Entries.** Payload `jinx` (8 s, 25%: its blows miss that often, blows on it crit that much likelier, it drops twice
  if it dies jinxed). Motif `double_or_nothing` (every hit tosses a coin: heads x2, tails x0.1; a lucky coin turns
  tails). Modifier `loaded_dice` (bends 25% cheaper, +10% odds on every charm, 60% heads).
- Code: `core/rite/FortuneRite`, `core/fortune/*`, `rite/FortuneService`.

## Cornerstone: Release (built in rf455)

User's ask (Jams, 2026-10-19): idea 5 of `relic-powers/cornerstone-rites-ideas.md`, a sealed blade with a spirit inside;
each release stage is learned by beating the spirit in a duel. Rite kind `release` (`core.rite.ReleaseRite`), delivery
`release`, from Rare. Numbers in `core.release.ReleaseRules`.

- **The blade.** Cast draws the sealed blade (a conjured weapon of the relic: katana/blade/rapier/... by element). Each
  relic's spirit has a seeded name and release call (`SpiritNames`: "Drown, Weeping Heron!"), hidden until you first
  beat it.
- **Stages.** Rare learns the **Release** (level 1): the blade changes shape, +25% attack damage, +10% speed, 30-40 s,
  rests 20 s. Fabled adds the **Full Release** (level 6): a great weapon, +60% damage, +4 armour/+2 toughness, 20-28 s,
  then 8 s of slowness and weakness, rests 90 s. Mythic adds **Union** (level 12), a third stage nobody else gets:
  +80% damage, the spirit stands beside you as a Doppelganger in its light, and every blade blow holds the release open
  1 s longer (up to twice its length).
- **Techniques.** Released, your presses become martial arts swung with the blade (`Martial.fire(ctx, art)`): Release
  pool crescent_wave/flurry/impale/launcher/rend/sweeping_arc, Full blade_dance/execute/leap_slam, Union
  thousand_cuts. Two slots per stage (+1 alone), stronger per stage (x1, x1.3, x1.6).
- **Presses** (`ReleaseRite.actions`, CastBindings): sealed, cast draws or releases (once drawn), sneak-cast goes
  straight to the Full Release. Released, cast is the stage's technique; sneak-cast climbs to the next stage you know,
  else the second technique, else seals. Once the Full Release is learned the second Release technique moves to the
  Full Release's sneak-cast.
- **The duel** (`release.SpiritTrials`, from the page): a Duel arena (`DuelService.challenge`) against the spirit, a
  Doppelganger in your shape and its element's light, wearing your armour, holding the stage's blade, using the
  stage's first technique. Win: the stage and its first technique (or, sparring, one more technique). Lose or time out:
  the spirit spares you at 2 health (no death), and rests 2 min (spar 1 min, alone half).
- **Panel page** (G, `core.release.SpiritPanel`): the spirit's name and call, duels won/lost, stage strip, challenge,
  spar, which techniques cast and sneak-cast use, seal. The bond (`SpiritBond`) is JSON on the stack (`RelicSpirit`).
- **Supporting entries:** modifiers **Quick Release** (releases from the sheath, rests 40% less) and **Sustained
  Release** (+50% length, half exhaustion) only on the blade; on the rest of the kit, motif **Kindred Edge** (while
  your blade is released, this relic's hits land 20% again as the blade's element) and payload **Spirit Cut** (8 s:
  the released blade hits the creature 25% harder and each such blow holds the release open 1 s).
- **Alone:** +25% stage length, a third technique slot, half duel rest, +10% damage.

## Cornerstone: Arcana (built in rf456)

User's ask (Jams, 2026-10-19): cornerstone "set pieces" like necromancy and the fold that a whole build grows around;
idea 4 of `relic-powers/cornerstone-rites-ideas.md`. Rite kind `arcana` (`core.rite.ArcanaRite`), from Rare.

- **The deck.** The relic is a deck of cards kept on its stack (`RelicArcana`, `core.arcana.Deck`): the cards, a draw
  pile and a hand of 3. Its first use deals a starter deck: the 2-6 of its lead element's suit and a 3 of each other
  suit (a lone rite 2-8; a Mythic deck also the Fool). The deck holds 20/26/30 cards (Rare/Fabled/Mythic, +4 alone),
  never fewer than 5. When the pile runs dry the discard is shuffled back in.
- **Cards** (`core.arcana.Card`, `Suit`): four suits, ranks ace (1) to king (14; Page, Knight, Queen, King).
  Swords cut (damage, shredded armour), Wands force (damage, knockback), Cups mend (heal you and allies, slow the
  target), Pentacles hold (ward you, root the target); from the Eight up the status is stronger. A card's power is
  0.6 + 0.05 per rank. A card made from a shard carries its element, which adds a rider (fire sets alight, ice slows
  hard, void leaves it vulnerable... `ArcanaRules.rider`).
- **Presses** (`ArcanaRules.actions`, CastBindings): cast draws a card into the hand and it **flickers** at what you
  aim at (35% of its power); with a full hand cast plays it; sneak-cast plays a hand early. With the stacked deck, an
  empty hand's sneak-cast cuts the top card to the bottom.
- **Combos** (`core.arcana.Combo`, minors only): high card x1, suited pair x1.25, pair x1.6, flush x1.8 (plus the
  suit's bonus: swords amplify, wands a blast, cups cleanse and heal, pentacles ward allies), run x2 (each card leaps
  to the next foe within 8 blocks), trips x2.6 (every card lands on everything within 4 of the target), straight flush
  x3.2. Each played card plays at 80% of its power times the hand's multiplier.
- **Building it** (panel page G, `core.arcana.ArcanaPanel`): the hand and what it makes, the deck ten cards a page
  (pick a card to read it, take it out), a shuffle, and "Make a card" from what's in the pack: a **relic shard** makes
  a card of its element's suit with a rank from its rarity's band (Common 1-5, Uncommon 4-8, Rare 7-11, Fabled 10-13,
  Mythic 12-14); a **Facsimile part** makes a fixed card (fang the 5 of Swords, eye the Page of Cups, remains the
  Knight of Pentacles... `ArcanaRules.PARTS`), so a deck can be built towards runs and flushes. One item per card.
- **Ranks.** Rare: the deck. **Fabled**: Fabled and Mythic shards make **trumps** (play x1.5 and lift the hand's
  multiplier by 0.5 each). **Mythic** changes the rules: Mythic shards make the **Major Arcana** (`MajorArcana`, 22,
  each once per deck), which don't count towards the combo and play their own world-sized effect at the hand's
  multiplier: the Tower calls lightning and a storm, the Moon brings night, the Sun noon, the World a gravity well,
  Judgement gets fallen players up... Three bend the rules: the Fool is a joker, the Magician plays the minors twice,
  the Wheel of Fortune deals a fresh hand.
- **Other triggers.** By affinity (psychic, a little spatial and void) a non-deal relic can roll the rite on hit (30%,
  rests 0.75 s) or kill: that draws, and a full hand plays on what was hit. Creatures bearing it flicker a card.
- **Companions** (they only matter beside a deck): payload **Draw** (on shots: a hit draws a card for the first deck
  you carry, flickering at what was hit), motif **Stacked Deck** (on a deal relic: the next card shows on the HUD and
  panel, and the cut), modifier **Wild Card** (any relic: while carried, each reshuffle deals a joker into the deck,
  which counts as whatever card makes the best hand).
- **HUD** (`client.ArcanaHud`): the hand right of the hotbar as small cards in suit colours, empty places, the combo
  it makes and its multiplier, the next card with the stacked deck.

## The Swarm (cornerstone rite, rf457)

A living cloud of tiny creatures of the relic's element lives in it: wasps (verdant, corrosive, earth), sparks
(lightning, metal, force), embers (fire), crows (shadow, void, necrotic, blood), moths (ice, radiance, psychic) or
glowing motes. Send it where you aim, split it into squads, shape it, and at Mythic scatter yourself into it.

- **Build surface: breeding.** The colony grows by feeding: every kill, and an idle cloud grazes flowers, cheap ore and
  glowing things (its favourite worth double). Food fills royal jelly; a full jelly raises a queen with a trait from what
  it ate most (kills: venom or fury; flowers: speed or fecund; ore: armour; glowing things: light). Two queens cross into
  a daughter with both their traits, a shared one a level up (1-3). The reigning queen's traits shape the whole swarm.
- **Ranks.** Rare a cloud; Fabled shapes (shield, spear, wings), 2 squads, 2 queens; Mythic scatter, 3 squads, 3 queens.
  A lone rite keeps half again as many motes, stings harder and has a squad and a queen slot more.
- **Supporting entries.** `swarm` delivery; `infest` payload (a hit leaves a nest that hatches a brood); `hive_mind`
  motif (every sting is the relic's hit); `brood` modifier (bigger, faster-breeding colony).
- **Never spreads** to players or villagers unless the game rule `relicforgeSwarmSpreads` allows it.
- Numbers and code: HANDOFF.md, rf457; core in `core/swarm`, runtime `swarm/SwarmService`, client `client/vfx/SwarmFx`.

## Looking-Glass, the mirror world (cornerstone rite, rf458; spec /mnt/project-files/relic-powers/cornerstone-rites-ideas-2.md, idea 11)
Jams approved it as a cornerstone ("set piece": a build-enabling power at the heart of a power set, like necromancy or
the fold).
- **What it is.** `core.rite.LookingGlassRite`, bound to the `looking_glass` delivery (Rare, the fold's way; cost 0.35).
  Cast beside, or looking at, a mirror surface and you step behind the glass: glass of every kind, ice, still water,
  polished stone and a few shiny blocks (`core.glass.MirrorSurfaces`; packs add blocks with the tag
  `relicforge:mirror_surfaces`).
- **The mirror world is a side, not a place.** Whoever is in the glass (you, and a creature you pulled in) can see,
  target and hurt only each other; the world can't see, target or touch them, and they can't break, place, use, pick
  up or hit anything on the world's side. They walk the same ground, faster. Their screen shows the world flipped left
  to right and drained to silver with a frosted rim (`client/glass/GlassShader`, `shaders/program/looking_glass.fsh`;
  client setting `lookingGlassFlip` keeps it the right way round); everyone else's draws nothing where they are but
  their shadow (`client/glass/ClientGlass`). Chosen over a copied dimension so it costs nothing to load and every place
  in every dimension has its reflection.
- **Stepping out.** Cast beside any other surface; or sneak-cast to step out at the relic's home anchor at any distance
  (Mythic: any dimension). Time up (`seconds`), the glass lets you go where you stand, a moment slowed. Then it rests
  (`cooldown`). A death, log-out, dimension change or restart puts you back on the world's side.
- **The collection** (on the relic stack, `core.glass.GlassCollection`, tag `RelicGlass`):
  - *Anchors*: shards left in mirror surfaces from the panel (G) while standing beside one, listed like waygate
    checkpoints: name, make home, step out at it from inside, take it back. A broken mirror loses its shard.
  - *Trophies* (Fabled up): a creature you pulled in and beat in there leaves its reflection (the creature as it was,
    Facsimile bodies included). Pick one on the panel; sneak-cast outside sends it out as a decoy where you aim: it
    stands silent, draws the foes around it onto itself and breaks like glass after three blows or its time.
- **Ranks** (`core.glass.GlassSpec`): Rare step in and out (12-14 s inside, 20-22 s rest, 2 anchors, +20-25% speed).
  Fabled pull: aim at a creature within 6 blocks as you step in and it's yanked in front of you to fight you alone
  (18-20 s, 4 anchors, 4 trophies, 8 s decoys); bosses refuse. Mythic trap: step out with your foe at half health or
  less and it stays in the glass for good (it dies at your hand, its reflection kept); bosses can be pulled, and a
  boss beaten or trapped also leaves a **Trapped Reflection** item (use: its reflection as a 15 s decoy, rests 60 s).
  25-27 s, 8 anchors, 8 trophies, 12 s decoys.
- **Lone rite**: stays 1.4x longer, rests 0.75x, two more anchors (and trophies), decoys 1.5x longer.
- **Supporting entries**: payload `reflect` (Rare, anyone's: what it hits is half in the glass for 4 s, slowed, its
  blows 25% weaker, and a Looking-Glass relic pulls it from 16 blocks); motif `through_the_glass` (Fabled, Looking-Glass
  relics: relic hits from inside reach the world's side, so you strike unseen); modifier `silvered` (stay 1.5x longer).
- **Presses** (`LookingGlassRite.actions`, through CastBindings): outside, cast steps in (or pulls the creature you aim
  at in with you), sneak-cast sends a trophy (only when one is ready, else the relic's secondary keeps it); inside, cast
  steps out, sneak-cast steps out at the home anchor (only when there is one).

## Transmutation (cornerstone rite; HANDOFF rf459)

Jams 2026-10-19 approved the cornerstone pitch's idea 3: clap your hands to the ground and turn it into spears, walls or
cannons; you design the circles on the panel, and what you can make depends on the ground under you.
- **Equivalent exchange:** a shape is made of exactly the blocks of ground taken for it, and they grow back when it
  crumbles. Thin ground makes a smaller shape; too little and the circle fizzles. The ground decides the bite (metal
  blades, sand glass shards, ice, wood snares, nether fire, crystal, earth heave).
- **The book (the collection):** shapes learned with insight, circles drawn from them (shape, size 1-3, round you or
  out where you aim), one ready at a time (sneak-cast for the next). Insight comes from new grounds, mastering a ground
  (12 uses, +25%) and kills by shapes.
- **Ranks:** Rare spears, wall, pillar; Fabled lance, cannon, dome; Mythic the forbidden circles Petrify (a creature
  shut in stone) and Rebuild (the ground healing you), each taking an arm, a leg or the heart while the relic is worn.
- **Supporting entries:** motif exchange (blood makes up short ground), modifier circleless (no clap, airborne),
  payload deconstruct (armour broken into its materials).

## Sonance: a cornerstone rite (built in rf460)

Jams approved it from the second cornerstone brainstorm (2026-10-19, idea 17): sound and frequency. Every kind of
creature and block rings at its own note; you learn notes by listening and strike with them. Like the fold and
necromancy it's a rite with a collection, a panel page, entries on other relics that only matter with it, and tiers.
Code: `core.rite.SonanceRite`, `core.sonance`, `sonance.SonanceService`.

- **Notes.** A kind's note is fixed by its id (`Notes.of`): one of 24, two octaves from F#3 as a note block plays them,
  the same in every world. Chords are graded by their intervals: unisons, thirds, fourths, fifths and sixths are
  consonant; seconds, sevenths and the tritone aren't. A chord strikes 15% harder per note past the first and up to 35%
  more for harmony (`Notes.chordPower`), so which kinds chord well is something to find out.
- **The tuning library (what you collect).** Kept on the relic stack (`RelicTunings`). Hearing a kind 3 times (once
  with `perfect_pitch`) learns it; it holds 6/10/16 notes by tier (+2 alone, +4 perfect pitch). A full library holds
  the next at the edge of learning until you forget one. Up to 4 half-heard kinds are kept.
- **Hearing.** Every creature the bearer hurts, by any means, while a Sonance relic is equipped (at most once per half
  second per kind). A ping also hears whatever you look at, creature or block, within 24 blocks.
- **Sonar (Rare, the `sonar` delivery).** Cast: a ping. A sculk wave rolls out; every creature within 16/20/24 blocks
  and every block kind the library knows show through walls for 6/8/10 s.
  Sneak-cast (once a note is set; cast too if nothing else wants it): the strike. Every creature of a struck kind within
  6/7/8 blocks (+1 alone) takes 60/70/80% of a relic hit as sonic damage (x1.25 alone, x1.2 perfect pitch, x chord
  power) and is stunned 1.5/2/2.5 s; up to 12/20/32 blocks of a struck kind shatter (as hard as ore / a block of iron /
  obsidian), nearest first, never a block entity, each asking `Casters.mayEdit`. The creatures it found take the
  relic's payloads too. Your allies, pets and servants, and players PvP spares, are never struck.
- **Fabled: chords.** The panel holds a chord of 2 notes (3 at Mythic); adding one past that pushes out the first.
- **Mythic: the world's note.** Each strike that finds its kind adds 25 resonance; at 100, sneak-cast sounds the world's
  note instead: a quake that throws every foe within 14 blocks, deals 150% of a relic hit and stuns for 3 s, and shatters
  every kind the library knows (up to 64 blocks). Resonance empties.
- **The panel page (G, "Tunings").** The library to pick from (struck notes marked), what it's still hearing, the picked
  note (strike it at Rare; add to or take out of the chord at Fabled and up; forget), the chord with its harmony gauge
  and strike power, and at Mythic the world's note gauge. Pure and tested in `core.sonance.TuningPanel`.
- **On other relics.** The `resonate` payload (a hit rattles the target for 0.4 s) binds the rite to any relic, and from
  Rare an unbound relic of sound (8), metal or earth (1) may roll it. There it's a ring on hit: 15/18/22% of hits (x1.5
  alone; twice as often for a kind it has learned) send the target's note through its kin within 6/7/8 blocks, for
  40/50/60% of a relic hit and a 1 s stun, resting 4/3.5/3 s. Its page shows the library (and lets you forget).
- **Echo** (motif, Sonance relics only): strikes and rings sound again a second later at half strength (an echoed
  strike shatters nothing). **Perfect Pitch** (modifier, Sonance relics only): see above.
- **Presses** (`CastBindings`): ping takes cast; the world's note (when ready) takes sneak-cast above everything; strike
  wants sneak-cast, then cast, above the relic's secondary.
- Bearers (creatures) never cast sonar (`RiteRuntime.PLAYER_ONLY`); a bearer's ring on hit works, without a library.

## The fifth ten: Hexcraft, Fateweaver, Clay Art, Cultivation (cornerstone rites)

Jams approved 42, 43, 45 and 49 from the fifth cornerstone brainstorm (2026-10-24,
`/mnt/project-files/relic-powers/cornerstone-rites-ideas-5.md`). Same pattern as the earlier cornerstones: a rite kind,
something collected or shaped over time on a panel page (G), supporting entries, Rare/Fabled/Mythic tiers, a lone bonus,
presses through `CastBindings`, no chat text (refusals on the action bar, big moments as banners). Bearers never cast
them (`RiteRuntime.PLAYER_ONLY`). Tests: `HexcraftTest`, `FateweaverTest`, `ClayArtTest`, `CultivationTest`.

### Hexcraft (42): dolls and effigies
Code: `core.rite.HexcraftRite`, `core.hex`, `hex.HexService`.
- **Locks.** A lock of a creature goes into the pouch (4): from a hit (any relic carrying the `lock_of_hair` payload, or a
  Hexcraft relic's own hit at 25% on non-doll relics), a tooth from a snip up close (sneak-cast, 5 blocks), heart's blood
  from anything at 30% health or less. Grades link at 50/75/100% and give 6/9/12 charges. A full pouch trades its worst
  lock up. Bosses give only a tooth or blood, only to a Fabled+ relic, 3 charges and 90 s; a player's effigy holds at
  half link and 2 charges (PvP rules apply).
- **The shelf.** The panel makes locks into effigies (3/5/7, +2 alone). Cast works the readied effigy with the readied
  act: pin (share of a hit, slow), burn; Fabled adds soak, bind (rooted) and curse (frailty, wasting with no healing, or
  dread). Each act spends charges; worn through, it falls apart. Effigies reach 48/160 blocks, anywhere in the dimension
  at Mythic.
- **Mythic: a place.** The panel shapes an effigy of the ground you stand on: acts on it befall every foe within 8 blocks.
- **Sympathy** (motif): acts also reach up to 4 kin within 10 blocks at half strength. **Strong Link** (modifier): link
  x1.5, charges x1.3, reach x2. Alone: link x1.25, charges x1.5.

### Fateweaver (43): threads of fate
Code: `core.rite.FateweaverRite`, `core.fate`, `fate.FateService`, `fate.FatePacket`, client `client/vfx/FateThreads`.
- **Threads.** Cast ties a loose end to a creature (reach 16/20/24), then a second cast fastens it to another creature
  (they share 50/60/70% of what either takes) or a block (it can't stray past 5 blocks; a deadly drop or hazard reels it
  in). 2/4/6 threads, 20/25/30 s. Sneak-cast cuts what you look at: doomed 20/30/40 s (+15% harm taken, no healing).
- **The loom (what you collect).** Patterns are learned from what fate does: chain (15 blows shared across threads), web
  (one blow kills two tied creatures), noose (a creature tied to a hazard dies). From Fabled the readied pattern ties up
  to 4/6 creatures in one cast. Mythic threads hold bosses and a cut dooms one for five minutes.
- Only the `weave` delivery performs it. The `knot` payload (any relic) knots what it hits to your next foe hit.
  **Shared Fate** (motif): +25% share. **Long Thread** (modifier): x1.5 time, reach and doom, +2 slack. Alone: +1 thread,
  +10% share, x1.5 time, +1 pattern size.

### Clay Art (45): explosive sculptures
Code: `core.rite.ClayArtRite`, `core.clay`, `clay.ClayService`, `clay.ClayContent`, `entity.ClayFigure`, client
`client/ClayFigureRenderer`.
- **Clay.** The pouch (16/24/32, x1.5 alone) fills from your pack on the panel (a clay ball 1, a clay block 4) or by
  sneak-casting at clay (4), mud or terracotta (2), where you may build. A relic shard with an element mixed in tints and
  arms the next 6 figures (fire burns, ice slows, corrosive weakens, necrotic withers, psychic confuses).
- **The sculpture book (what you shape).** Each design is sculpted once on a 7x7 board on the panel and fired (rf534,
  `core.clay.ClaySculpt`). Sculpting takes the design's clay from the pouch as a lump packed in the middle (given back if
  put down). Clay is moved, never added: pick a cell up and set it on an empty cell touching the rest (corners count);
  any bit left unjoined crumbles away and is lost. Score lines (eyes, wing edges: the `o` cells of a silhouette) in the
  clay as a finishing step. Each move or score is a touch and the clay dries: touches = the fewest that shape and line it,
  x1.5, +2 (fine clay x1.25); at 0 it fires as it stands. Both hands mirrors a touch across the middle column for one
  touch; squash returns it to the lump for 2 touches; dampen buys 3 touches for 1 clay. Quality = the silhouette match
  (cells shared over cells either has) x (80% + 20% of the line match), fine clay x1.1, so unlined work tops out rough
  of masterful; a blast hits at 70-130% by quality. Firing again keeps the best. The panel shows the figure turning.
- **Figures.** Cast looses the readied design at what you look at (32 blocks): a sparrow flies, a spider scuttles and
  climbs, a snake slithers and leaps (Rare); a centipede bursts in four segments, an owl you ride by looking (Fabled); a
  self-portrait walks out, swells 3 s and wipes the area, once a day (Mythic). 3/4/5 out at once (the oldest bursts for
  a new one, +1 alone). Sneak-cast sets every figure and clay seed off; anything striking a figure sets it off.
- Blasts never touch the maker, allies, or players PvP spares. Medium and bigger blasts tear a bowl of ground out
  (`Earthworks`, so claims hold) that grows back after 8 s. A figure whose maker leaves crumbles harmlessly.
- Only the `sculpt` delivery performs it. The `clay_seed` payload (any relic) leaves clay that bursts after 4 s or with
  the sneak-cast. **Chain Blast** (motif): a blast sets off your clay within twice its radius, each link 15% bigger.
  **Fine Clay** (modifier): +25% blast, a clay cheaper, sculpting counts better. Alone: +20% blast.

### Cultivation (49): realms and breakthroughs
Code: `core.rite.CultivationRite`, `core.cultivate`, `cultivate.CultivationService`.
- **Qi.** Crouching still on the ground with the relic equipped meditates: 2 qi a second, x1.25 per realm, +25% for each
  other meditator within 6 blocks (it's built for sitting together). Kills give half the creature's health (bosses 300).
  The `qi_strike` payload gathers 2 a hit. Qi holds at the next realm's need (100 x 1.6^realm), then a chime.
- **Tribulation.** Sneak-cast with full qi: a dark cloud gathers 3 s, then 3+realm lightning strikes 1.5 s apart, each 18%
  of your greatest health (x1.04 a realm, x0.7 steady heart). Allies within 3 blocks split each strike with you; anyone
  else within 4 is struck too (mobs double). Die, or stray 12 blocks, and half the qi is lost. Survive: one realm up,
  full health, a banner.
- **Paths** (panel; the first free, a change costs all qi): body (health, armour, toughness, knockback resistance),
  sword (blow damage, swing speed), spirit (speed, technique damage). Every realm gives a heart and a little of each
  besides. Applied as transient attribute modifiers while equipped.
- **Techniques** (cast performs the readied one): Qi Palm (1), Iron Skin / Sword Qi / Spirit Surge by path (2), Light Step
  (3), Mountain Stomp / Sword Rain / Spirit Bind by path (5), Heavenly Palm (7).
- **Ranks.** Rare caps at realm 3, Fabled 6, Mythic 9, then an ascension (15 strikes at 12%): an ascended cultivator
  flies while it's equipped. Alone: x1.5 qi, x1.25 gains.
- Only the `cultivate` delivery performs it. **Foundation** (motif): relic damage +4% per realm. **Steady Heart**
  (modifier): strikes land 30% softer.

## Alloying (rf490)

A piece can be forged from a clutch of two or three materials. The base metal (most units, three or more) sets what
the piece is; the others lend their leanings by share. Every material has a property that only a pure piece carries;
the right mixes in the right shares are named alloys with a property of their own, found by trying and written into
the Smith's Guide once made. At the furnace each material melts in turn, and one melted badly goes in as inclusions and
spoils the name. Alloys are only ever forged, and the rank never comes from a minor. Details in HANDOFF rf490.

## Backrooms PvP (rf492)

Players can fight each other in the Backrooms (every level and the Abyss); a server config keeps PvP off everywhere
else by default, whatever server.properties says. Department Head rooms stay PvP-free while their fight is on. Arriving
on a level gives 15 seconds no player can hurt you (you flicker like an uncaught tube); hurting someone ends it.

A player kill is a research deed for the killer, worth what the power gap says: each player has a Standing (level
plus the ranks of their core relics, worn artifacts and worn titles, gear capped at +40). Killing an equal is a Note,
someone 10 above a Finding, 20 above a Discovery; someone clearly weaker pays nothing. It's paid from the killer's own
research fund as a Research Satchel and can roll one of four PvP titles (Giant-Killer, Hostile Workplace, Grievance,
Holdout). Repeat kills of the same player halve; trading kills, idle or just-arrived victims and victims under level 5
pay nothing. Killing far weaker players again and again gets you Noticed: you shed red ink, Facsimiles drift to you,
and you're worth more to whoever kills you. Whoever kills you, you hold a Grievance against for three days: your next
kill of them counts for more. Nothing is said in chat; the Ledger's Research page carries the notes, and a torn
noticeboard page in the Smith's Guide is the only warning.

## Crews (rf493)

Players group up as a Crew (four by default): sneak-use someone with an empty hand to offer, or invite from the Crew
page on the character sheet. Crew-mates can't hurt each other, their creatures leave each other alone, and support
powers favour them. You see your Crew down the left of the screen (health, Mana, Stamina, a few lasting effects), a pip
at the screen's edge points to each (not in the Backrooms), and you can inspect a Crew-mate's sheet, core and gear.
A killing blow near a Crew-mate leaves you down for 20 seconds instead: they hold use on you for 3 seconds to pick you
up, anything else that hits you finishes you. Kills give everyone who took part their own research and their own
relic roll. Two Crew-mates landing different elements on one target in quick succession set off a combo (18 of
them, found by playing). Some new bond signatures count Crew-mates nearby. In the Backrooms a Crew shares one Overtime
clock, and killing a recent Crew-mate pays nothing. Leaving a Crew locks you out of joining another for a few
minutes. Details in HANDOFF rf493.


## Hold windows and a sky that feels the Blight (rf508, mid-game plan E2 and E3)

Every Hold's Knot chamber has a Lattice Pane set into its wall. Through it lies the Annex, long before anyone can reach
it: the Lattice overhead, the caged light, a Mast forest with signals arcing between the crowns on the Blight's beat,
a blocky skyline and the Index lit up far off. It stands at its depth as you walk about the room. You can't pass it or
break it, and nothing explains it. Everyone standing there sees the same view.

The overworld's sky screens slip oftener the more Blight strain there is round the place you stand (the strongest
Hive near, fading out past its territory), and under a Convergence they now and then show the Lattice for one beat.
The slips are rolled from the place and the clock, so players together see the same slip at the same moment.
Details in HANDOFF rf508.

## The Apotheosis Engine (grand work, rf519)
The slow, sure road to Fabled and Mythic beside the Hearth's gamble. A towering Resonant crucible (inside 7-13 across,
20-40 tall) with Kilns round its foot, a Department Head's badge framed on its keystone and the Rare or Fabled relic or
artifact to raise framed above it. Relics poured in become Essence (x3 per rank). With 240 Essence and 240,000 Mana
(Fabled) or 800 Essence and 1,200,000 Mana plus a Halo of eight pylons (Mythic) the piece rises one rank for certain:
it keeps everything it has, and only the new slots roll, leaning towards what was poured in. A Mythic artifact also
eats a Lattice Ingot. The last fifth of a Mythic rising throws a beam the whole dimension sees and draws the Blight to
the Halo; a crowded pylon goes dark and pauses it. Only the carver and allies may touch its frames.

## Transcendent, the rank above Mythic (rf520 onward)
A Mythic relic can be raised once more, only by the Transcendence rite at an Apotheosis Engine wired into an Empyrean
Array: a Ladder carved up to the build limit and four Witness Spires far out across the world, each lit by a boss trophy.
A Transcendent relic keeps everything it had and gains a payload, a motif and an element slot (4/3/3/4), reads its numbers
one tier past Mythic, shows in white gold, and is never forged, fed, etched, burnt or used as Essence. In the code it is a
Mythic with a mark (`RankTraits.transcendent`), so nothing sized to the five ranks changes.
The rite (rf521-rf523): four Witness Spires (3x3 frame columns, a boss trophy framed on the keystone, 768-4096 blocks out,
one per quarter, four different houses) bank 1.5M Mana each and hold a fresh Tithe; after the Archivist is cured, with a
plain Mythic framed on the largest Engine, its Halo, a Ladder of frame rings to near the build limit and 3,600 Essence, the
bearer kindles a 40-minute Climb that pauses whenever anything goes dark and draws hostiles to the Spires. At the top a
rift tears open in the air over a platform and the relic's Reflection (a double of its bearer casting the relic) steps
out; beaten, the relic comes down Transcendent and bound to its bearer, a star appears in the sky and the Ledger records it.
Fallen Ladder ruins, murals, the Archivist's Climb memories and leaning too-close Spires teach it without text.


## The third cornerstones, 24 to 30 (rf524)

Jams approved seven of the third ten on 2026-10-24 (spec: project file `relic-powers/cornerstone-rites-ideas-3.md`, 24 to
30; 21 Chronicle, 22 Repertoire and 23 Devotion were left out). Each follows the Signature rites pattern: a `RiteKind`
bound only by its own delivery (`rite:<id>`, cast, never rolled by affinity), a `RiteHandler` with presses through
CastBindings (cast and sneak-cast), a relic panel page, a payload, a motif and a modifier for other relics, Rare/Fabled/
Mythic tiers and a lone bonus. No chat text: refusals are action-bar thunks, the rest is sound, props and VFX. State on
the relic's stack where it should last; props (cast.Props, display entities) and charges live in memory and are dropped
if they come back from disk.

- **Atlas (24, `atlas`)**: a living map on the stack (core.atlas). It charts regions as you explore; sneak-cast inks a
  mark where you point (2/3/4/6 marks, +2 alone); a cast acts on the mark the pen rests on from anywhere in its world:
  a storm over it, a trap on it, from Fabled a fold to step onto it, at Mythic the land round it levelled or raised.
  Structures, the Backrooms and Holds give special inks. Entries `charted`, `cartographer`, `fine_nib`.
- **Dreamwalker (25, `dreamwalk`)**: lull a creature asleep and walk into its dream, a pocket arena built from what it
  is (core.dream.DreamTheme), where its fears come in waves. Win a memory (its loot), a weakness or, once you know its
  kind, its loyalty. At night a sleeping villager or ally can be visited for a buff. Fabled: drowsy bosses; Mythic: your
  crew standing close walk in too (and are paid when it's won). A death in a dream only wakes you. Entries `drowse`, `nightmare`, `lucid`.
- **Seals (26, `seal`)**: seal what you aim at into a talisman (a shot, a block or lava; Fabled a worn creature, a
  relic shot, a fresh lightning bolt; Mythic part of a boss's power, weakening it); sneak-cast lets the chosen one out.
  Talismans come out of the case as items (`seal_talisman`) anyone can use or trade. Entries `seal_mark`, `trap_seal`
  (laid traps), `iron_seal`.
- **Magnetism (27, `polarity`)**: cast charges north, sneak-cast south; opposites pull and slam, likes push; worn iron
  makes things more magnetic, bosses barely move. Carry a pole yourself to be moved by fields and bend shots. Fabled:
  blocks and lodestones; Mythic: flip every pole round you. Entries `polarize`, `attraction`, `field_strength`.
- **Prism (28, `prism`)**: soaks sunlight while worn under an open day sky (half in rain, a little by bright lamps) up
  to 100/140/200 (x1.5 alone); a cast spends 10 (8 wide) on a beam. Crystals set in on the panel for good change the
  lens: blaze powder heat, amethyst healing (mends allies it passes, sears undead), glowstone blinding. Fabled: up to 4/6
  amethyst prisms set where you look or on an ally's shoulder, each bending a beam to the nearest foe it sees,
  splitting it 3 ways or focusing it (core.prism.PrismOptics, at most 6 hops). Mythic: looking straight up with the
  relic 80% full, sneak-cast calls 30 s of noon round you. Entries `glare`, `prismatic`, `wide_lens`.
- **Flash Marks (30, `flash_marks`)**: cast throws a marked blade (an iron sword item prop stepped by the server) that
  sticks in a wall or creature (allies unhurt) as a mark: 3/5/7 marks (+2 alone) for 60/120/300 s. Sneak-cast flashes to
  the mark nearest your look (25 degree cone, 48/96/256 blocks), on a fitting spot on the near side of walls; a foe's mark
  puts you behind it and is spent on a strike. Ink the weapon in your hand on the panel (1/2/3): whoever carries it is a
  mark. The panel picks the next flash's mark. Fabled: your crew and pets touching you come along. Mythic: a mark picked on the panel
  can be in another world (never into or out of the mod's own worlds). Entries `flash_mark` (flash behind what it hits,
  every 3 s), `flash_image` (an image left where you stood strikes round it; `afterimage` was taken), `many_marks`.
- Code: `core/rite/{Atlas,Dreamwalker,Seals,Magnetism,Prism,FlashMarks}Rite`, `core/{atlas,dream,seal,magnet,
  prism,flash}/*`, runtimes in `atlas/`, `dream/`, `seal/`, `magnet/`, `prism/`, `flash/`.
- rf528 polish: Bound Beast (29) was removed (Jams: it doesn't fit the mod). Anything that moves other people with you
  (Atlas folds, Flash Marks carry, shared dreams, prisms on a shoulder, a Magnetism charge on a player outside a fight)
  takes only your crew, your team, your pets and your servants (`Allies.takesAlong`), never a stranger who happens to
  stand near. Seals lets blocks and fluids out only where you may build (`Casters.mayEdit`) and won't seal villagers or
  named creatures. Prism light no longer reaches a prism through a wall (`PrismOptics.trace` takes a `clear` test).

## Cornerstones 32-40 (rf525)

Ritualist, Warband, Ravenous Edge, Phoenix, Starchart, Mindlink and Barrier Arts (HANDOFF rf525). Phoenix is the only
one with a deliberate cost: the life it saves is paid for with Ashen (no outside healing or revives) and days of sleep
counted only while the bearer plays, so it can't be waited out offline.

## Together in the Backrooms (polish audit 2026-10-25 P8, Q10-Q12 A)

- Falling in, noclipping between levels or being rescued lands you near someone already on that level (2-6 regions
  away, out of sight), or near the level's middle when nobody's there; one arrival in ten still lands anywhere, for the
  lost-and-alone feel.
- Dying in the Backrooms hands what you carried in to Lost Property. On your next trip one of your own turns up nearby
  (you hear a drawer shut), and any Lost Property you open gives it back. A shuffle never destroys a dropped item.
- A Lost Property opened by someone in a Crew holds a find for each Crew-mate on the floor for 30 seconds.
- PvP stays on in the Backrooms, but blasts, clouds and other area hits spare players you aren't fighting: only a
  direct blow (melee, a shot, a pet, a power aimed right at them) starts a fight, which lasts 30 s past the last one.
  Falling in by accident gives 60 s of grace instead of 15. Outside the Backrooms, PvP follows server.properties.
- Department Heads and the Leviathan have 35% more health per extra player in the room when the fight starts (up to
  four players). The Leviathan takes a Formal Complaint like any Head.
## Facsimiles and mobs, audit polish (rf557)

- A relic never makes a mob invisible: mobs draw little or nothing under Invisibility, so they get the veil (Resistance and a
  smoky shimmer). Players keep the real thing.
- Every land Facsimile has at least one move it can make on land; a body whose parts give none rakes, grabs or slams with
  its arms. Sea moves stay with bodies that swim.
- Thralls are grave-grey and carry their owner's name, so a friend's thralls never read as a wild pack.
- Tells over text: the unseen Facsimile's release and rush are audible, bearer wind-ups sound like their element and allow
  for ping, bodies sound like their shape (chitter, heavy, airy). A hardened mob shows one quiet word in Jade, never a number.
- No full-health one-shots: above 90% health, one Facsimile-family blow takes at most 70%. Megalodons are the Abyss's.


## Chunk holds (rf559)

Everything that keeps chunks loaded with nobody near (Anchors, open gates and tears, Mythic Warband banners) comes out
of one per-player budget (Jams, audit 2026-10-25 Q5 A), and a player long away lets their holds go until they return,
so a shared server's load doesn't grow with everyone who ever played on it.
Polish P10 (HANDOFF rf559) caught the seven up with the earlier cornerstones. Each has a first-use and a Mythic
advancement, they count toward Card Catalogue and Polymath, seating one earns the Cornerstones root, and their presses
are in the bindings test. The cornerstone list now lives in one place, `Rites.cornerstones()`, and the advancement data,
the press test and the root award all check it, so the list can't drift again.

### Ritualist (32, `inscribe`)

Slow, prepared power. A cast draws a circle; candles lit inside and offerings laid in it, at the ritual's hour
(`Ritual.Window`: dawn, day, dusk, night), and a vigil kept in it, finish a ritual no quick cast can match. Better
offerings, more candles, kills anointed with the `anoint` payload and more players keeping the vigil make it stronger
(`RitualMath`). Grimoire pages come with practice and can be copied to a crew-mate's grimoire. Rare has the small
rituals (kindling, mending, bounty, warding light), Fabled the area ones (rain for a day, a hex on the monsters around,
an iron guardian), and Mythic the great rite (the land round the circle turns into another biome for a day). `vigil`
makes the circle a place to fight from, and `quick_rite` halves the vigil. Advancements: Candlelight (finish a ritual)
and Lay of the Land (finish the great rite).

### Warband (33, `muster`)

A commander. Sneak-cast at a willing creature to recruit it (villagers who think well of you, iron and snow golems,
wolves). Cast at a foe and the company attacks it; cast at the ground and it holds there; cast at the sky and it comes
back to you. Formations and orders are set on the panel. Soldiers rank up by fighting (recruit, soldier, veteran,
captain: more health and harder blows), and kit is handed over with a sneak-use. The fallen stay on the roster's roll.
Rare leads 4, Fabled 8 and plants a banner where the company holds, and Mythic leads 12 and holds that ground while
you're away. Since P10 a soldier wears its company's look (`client.companion.ClientCompanions`): a red tabard with a
brass stripe per rank, and the helmet it was handed (vanilla villagers, golems and wolves draw none), or a plain cap
from veteran up. Advancements: Fall In and Hold the Line.

### Ravenous Edge (34, `devour`)

A weapon that evolves by what it eats. Each kill is sorted into a diet (`core.ravenous.Diet`: undead, Facsimile, Blight,
beast, arthropod, aquatic, Nether, Ender, illager, boss), and each diet feeds its own branch. A branch opens at 20
meals and grows at 60 and 160 (3/4/5 branches by rank). Fabled can fuse two grown branches, and Mythic reaches a
final form named for what it ate most. Since P10:
- **Bigger numbers** (Jams, Q20 A): every branch works twice as hard as at rf525 (drain 12%, edges 30%, rot 10%,
  bleed 16% per level, and so on).
- **The gorge press**: every meal also goes into a belly (up to 30). With 10 stored, sneak-cast gorges: one bite at
  what's in front of you (4 blocks) for 1.5x the relic's damage, with every grown branch working 2.5x as hard, up to
  5x on a full belly. The belly is spent; the branches stay. It's free and off the cooldown, but silence stops it. It
  sits above the relic's secondary only while the belly is full, and a growl says when it's ready.
- **It visibly grows**: the relic's model gains a stage per open branch (`relic_ravenous_1..5`). Fangs come first,
  then a crown of spines, then sinew over the prongs, and at five branches a jaw. The models stay blocky; the life is
  in the growl and the bite.
Advancements: Appetiser (a branch opens) and Full Course (its final form).

### Phoenix (36, `cinder`)

When the bearer falls, they burst into flame and rise where they died at full health, scorching what's near. The
relic then sleeps for three in-game days of its bearer's online play (Fabled 2.5, Mythic 2), and nothing shortens
that. The price is Ashen: ten minutes at half max health, no healing from others, hunger, and hurt by water. Dying
while Ashen is final. Since P10 Ashen shows as a status icon with its time left (`ModEffects.ASHEN`, refreshed each
second from the real state), and crew-mates near an Ashen player who dies hear the refusal thunk and read why on
their action bar. Advancements: From the Ashes, and Kindred Flame (Mythic: rise with a crew-mate in the fire's healing).

### Starchart (37, `star_call`)

On clear nights, cast at a star to chart it. Lines drawn between charted stars on the panel make constellations, and
a constellation's shape decides what calling it does (`core.star.Shape`): a blink, a falling star, a ward, a road, a
crown, a hunt. It works at full strength by night with the constellation up, and at half by day. Fabled names the big
constellations, and Mythic brings a star down to the ground with a sneak-cast by night. Since P10 falling stars are the
mod's own meteor (`STAR_FALL`/`STAR_IMPACT`, as rank.Starfall uses) and land a beat after they're called. The Mythic
starfall gets a banner. Charting needs a look at least 25 degrees up with no creature in the crosshair, so a call aimed
at a foe never turns into a chart. Advancements: Stargazer and Shooting Star.

### Mindlink (38, `mind_reach`)

Link minds: allies, tamed and dominated creatures, crew-mates. Linked minds hear when one of them is hurt, share some
of each other's blows and buffs, and from Fabled share sight. A cast speaks a thought, and linked creatures go for
what you look at. Sneak-cast at an ally links or cuts it. Mythic adds one mind (sneak-cast at nothing linkable): for a
few seconds the web fights as one. Since P10, with one mind on the relic, an ally must stay under your crosshair for
6 ticks before sneak-cast links or cuts them, so a crew-mate running across your aim in a fight is never cut by
accident. Advancements: Party Line and One Mind.

### Barrier Arts (40, `box_in`)

Cubes of force: box a creature in, crush the box, cross on a slab, stand on a pillar, hide behind a wall, climb a
stair. Techniques are learned by practice and chained on the panel. The closer a box fits what it closes, the longer
it holds. Rare holds one box, Fabled three plus the cage and nested boxes, and Mythic four, where a crushed box erases
what it closes. The erase gets a banner. Advancements: Boxed In and Outside the Box.

### Across the cornerstones (P10)

- **Mythic banners**: `Juice.mythic(player, kind, rgb)` earns a rite's Mythic advancement and shows its name as a
  banner every time the moment happens. It covers Hemomancy, Umbral, Patron, Looking-Glass, Sonance, Puppetry,
  Nullspace, Seals, Magnetism, Flash Marks, Clay Art, Starchart and Barrier Arts.
- **Companion looks** (`support.CompanionMarks` to `client.companion`): soldiers wear tabards and helmets, a puppet
  wears a wood varnish shell, and a Covenant spirit a pale glow that breathes (`client.facsimile.CompanionLayer`).
  Thralls come next (P11) through the same packet.
- **Magnetism's armature**: its collection. Metal attuned into the relic on the panel changes its field for good:
  iron pulls harder, copper reaches further, gold slams harder, netherite holds a charge longer, and a lodestone does a
  little of the first two. It holds 3/5/7 pieces by rank (`core.magnet.Armature`).
- **Hexcraft**: a player's effigy reaches at most 48 blocks whatever the tier. A player worked through one feels the
  pin and sees a short trail pointing to the hexer.

## The Interstice: Strands and Seams (rf571, Nether/End expansion step 4)

The End's dark between islands is crossed by Strands: square fibre bundles, three to five blocks across, tied in
knots and gathered at the Knot over the main island. Each Strand belongs to one room of the building (the overworld,
the Plenum, the eight Backrooms floors, the Abyss, the Annex) and wears its colours. Partway along each, its room
bleeds into an island hung off its side: a Seam, with a Stitch holding a tear shut. Unpicking a Stitch (held, staple
by staple, for fibre or a Rare shard) opens a one-way door into that room, once a day per person. The Annex's Seam is a
Breach Gate. Strands stand still up close; the far web sways, ripples run along them and they thrum.

## The Plenum: Mains and pressure (rf572, Nether/End expansion step 1)

The Nether is the building's plant room. Great pipes, the Mains, run across it on a rough grid over the lava sea,
dark riveted steel with brass bands, a hot seam down the floor, hatches in the roof and gauges on the side, meeting in
boxed junctions. Each Main holds pressure, shared by everyone on the server: it builds up over days and its gauges
show it, hissing near the red. A Plenum Tap, a ring of frame round a roof hatch, draws Mana off that pressure; one Tap
keeps a Main high, several share it. In the Nether, conduits carry Mana eight times as far, and a Ley Wellspring by a
Main draws twice as hard.

## The Plenum's staff and halls (rf573, Nether/End expansion step 2)

The plant is staffed. Stokers, Facsimiles in welder's visors, gauge faces and firebox mouths, with tongs and shovels for
hands, mind the Mains and leave you alone until you touch the plant; then they come to fix it, you included. Some of the
pipework isn't pipework. Under some Mains hang Valve Halls: boiler rooms and catwalks down to a wall of valve wheels.
Their gauges show the pressure in each pipe, the wheels move it about, and when every needle stands at the mark the
sealed door in the floor grinds open onto the control room. Its master wheel holds the Main's pressure up for days for
everyone drawing on it; its Plant Cache has something for each player once. A Main nobody draws on climbs back to
bursting and blows at a Junction: you hear it from far off, steam jets fire on a rhythm the gauges and whistles give
away, Stokers pour out, and whoever turns the relief valves shut gets a share of the Pressure Cores. Some exit doors in
the Boiler Rooms open onto the plant instead of home, and getting stuck in the Nether's bedrock ceiling can drop you
into the Boiler Rooms.

## The Blight's roots (rf575, Nether/End expansion step 3)

The Blight reaches down through the 8:1. A Nether Hive under an overworld Hive is its root: the Hive above ages faster,
its Hold sends spare Wardens up with its Knots' own, and a thread of lit comb grows down from under its Heart, found only
by caving or digging under it. Break the root's Heart and the Hive above shudders and drops a strain band, its spare
Wardens gone: for a Crew stuck on a Hold that's too strong, the way round is underneath. A wounded overworld Hive may
send its own root down (at the calm pace only once someone has wounded it); the root takes hold in solid rock once
someone loads the Nether ground under it, never near spawn's point, a portal or anyone's home. Nether Hives eat
piglins and hoglins anywhere in their territory, grow their plating over the Mains near them (a plated Main never climbs
past a quarter: the Blight is drinking it, and cutting the Hive gives it back) and sink a lit drill into the lava sea
that feeds them. Drawing on a Main and cutting a root are firsts on the mid-game spine; the Ledger posts errands to
read three Mains' gauges, break plating off the Mains and cut a root.

## Traffic and the Strands' keepers (rf579, Nether/End expansion step 5)

The glue is busy. Every trip anyone makes between the rooms runs along one of that room's Strands as a lump of light,
so standing in the Interstice you see the server's comings and goings; a Facsimile dragging someone through runs dark.
Strands can be cut for fibre but grow back in a few minutes, and cutting one brings the Splicers: Facsimiles in end
stone and purpur with lamp faces, hooks and awls, climbing legs and spools of fibre, who ignore you until you cut, then
come for you, and otherwise go about mending the cuts. Some of what sits on a Strand is a mimic: a binding in the wrong
room's colours, a chorus plant growing flower-first, an end rod upside down. The End cities were their quarters: each
has a Splice Locker every player opens once, and a shulker box of real treasure that bites the first hand to lift its
lid. And the mod's accidents (the void, falling out of a Backrooms level, a slipstream walk past the world's edge) now
and then leave you on a Strand instead, lost between rooms, with only the Seams for a way on.

## The Blight's road (rf580, Nether/End expansion step 6)

The Annex's Strand is plated end to end in ribbed lattice, and its traffic runs dark. As the overworld's Blight grows
stronger, the plating creeps out from it along the web over days, toward the overworld's Strand and the rest, and pulls
back slowly as the Hives are beaten: from the Knot you can read the world's strain off the web. Plating left alone does
nothing. Each stretch carries lit knots and small Clamps guarding them; break a stretch's knots and it falls away
clean for a couple of days, dropping Lattice Filings, which file a Breach Key a tier higher at an anvil (twice a key).
On Convergence days the Couriers can be seen walking the Annex's Strand, and caught there. A Breach Key turned in the
Annex's Seam opens a Breach a tier deeper than at home. The End's islands no longer grow Hives: the Interstice's Blight
is its road.

## The Nether and the End in everything else (rf581, Nether/End expansion step 7)

The plant and the web now run through the rest of the mod. Relics roll slag, splices, stitches and slips through walls,
conjure vents, valves, pipe runs, Strands and knots, and grow stronger bred in the plant, left to build pressure, just
off a trip or at full stretch. Mainsteel and Strand fibre are artifact bases with a dozen alloys of their own. The binder
has two new dividers, the Ledger asks for fibre and for plating cut back on a named Strand, and turned-in Filings show
what the Annex's Index keeps. Piglins take gold relics like gold, and every bastion keeps a Hoard for each player who
finds it. One grey Strand climbs out of the web to a frayed stump and empty sockets. During the Peel the Mains shudder
and the overworld's Strand thrashes; after the cure the plant runs clean.

## The Dragon and the Wither (rf582-rf587, Nether/End expansion step 8)

The two vanilla bosses are Relicforge bosses now. They read the fight like the rest, scale to who's near them, and pay
everyone who struck them their own share: a Knot Scale or Incinerator Ash, and a relic and an artifact that grow rarer
the more often you've been paid. A Wither held still in a cage pays its material and nothing else. The Dragon hauls on
the Knot: it tears open a room you've been to, holds the tear with three knots while that room's things pour through,
and drops stunned when the knots are cut; its breath takes the room's colour. Every new Valve Hall hides an Incinerator
under its control room, where a Wither raised on the firebed is stoked by the Main's pressure and the flues are your
weapon; its skulls burn Blight and char the relic you hold. The Nether Star fuels reactors and Taps and feeds the
Apotheosis Engine. A Gatehouse keyed with the Dragon Egg becomes the world's Seam Gate.

Lay a Rare or better relic at the altar as the boss rises (the Wither's soul sand, the exit portal's rim) and the boss
carries it, and casts it at you. Strike it down and the relic comes back evolved: Ashen from the Wither, with its price,
one entry or a third of its calamity's burnout burnt away; Knotted from the Dragon, tied to a partner in your core whose
payloads ride every cast at half strength. Nothing is risked: a relic whose owner didn't strike, or whose boss went
without dying, comes back as it was, waiting at the altar.

## Sundries (rf591, design docs/design/sundries-design.md v2.1)

Sundries are trinkets that hold one relic power for a few uses, paid in uses instead of Mana or Stamina. Most are rolled
the way relics are, from a narrowed pool (no seat-bound kits, aims, toggles or cornerstones), and the power decides the
body: a figurine you set down, a packet you throw, a charge you loose, a ration you eat, a fuse you arm, a stone you
crush, a lens you hold to your eye, a bell you ring. A few are set pieces with their own runtime: the Golem Figurine, the
Lustral Stone, the Feather Loaf, the Pocket Bridge, the Pocket Shelter, the Homing Stone, the Stitched Doll, and the
Backrooms' own stock (the Exit Sign Sticker, the Carpark Ticket; Almond Water and the Complimentary Mint were dropped 2026-10-28, they are real food already).

Common and Uncommon sundries crumble with their last use. A Rare one goes dull and wakes with a use at dawn; a Fabled or
Mythic one charges back while carried, carries its rank's price, and a Mythic used again before it's full may let its
calamity loose. Made sundries stop at Uncommon (three shards make three alike, one spare relic is pressed into three
of its power); Rare and up are finds (treasure chests, Lost Property, bosses, satchels, bearers that use one on you
first) or made with a Mainspring, a boss drop every fighter rolls for, which sets the rank. Three ride in the Spatial
Core's Kit and are used from its fan. What one does isn't written on it until you, or a crewmate beside you, have seen
that power used.

## The Smith's Guide, found over time (rf592)

The book opens with what a new player needs and a teaser page for each system they haven't touched; the rest is written
in the first time they meet it (a keystone carved, an Athanor built, a first Finding, a Kernel shard, arriving in the
Plenum or the Interstice). A page written in since the reader last looked wears a red ribbon on its tab, its dot and its
corner, and the book itself wears one in the inventory; a soft page turn sounds as it's written in. No words announce it.

Pages that answer a choice the player is making read the live rules and react to the mouse: what a pool of Mana can
cast, what a fusion makes and what it asks, which shards go where, what each workshop tier allows, what each material
leans to, which martial art suits a weapon, how strong a Hive's crown says it is, and what a Breach Key's risks pay.
The Plenum's pressure, Valve Halls and Blowdowns, the Interstice's Strands, plating and Couriers, and the Backrooms'
doors out each get a page on arrival. Advancements now mark the mid-game spine (the Blight waking, Heart Seeds, Summons,
Couriers, Regalia), Crews, Fabled forging, alloys, blueprints, cinders, Apotheosis, and every tenth level to 60.

## The journey log (rf716)

A server-side record of how each player moves through the mod, for reading a test server's funnel (progression review
finding 1). Per player, one line per event in `<world>/relicforge/journey/<uuid>.jsonl`: sessions (level and
dimension at start and end), time in each dimension, deaths by cause, killer and dimension, and the first time they
touch each system (first cast, the guide, the Hearth and forging, Athanor, keystone, writ, emblem, Pocket, the
Backrooms and each level, each Department Head, Hives and Holds, the Plenum, a Breach and the Annex, the Interstice,
the Research Floor, New Leaf, levels 10-60). `/relicforge journey report` (ops) prints how many players reached each
step and the median hours online when they first did. Players never see any of it; `journey.enabled` turns it off.

## UI/UX: the player asks, the mod shows (rf774, rf776, design doc https://claude.ai/artifact/YJZUYzVGtC3TfzKYMKX6p9)

Jams 2026-11-07: bring the mod up to the standard of the Create mods (3D displays, demo scenes, intuitive mechanics).
The rule: what a player pulls with a hover, Shift, a key or a held tool is answered fully and shown with the real
blocks; nothing is pushed into chat or onto the HUD unasked (players still learn the rest from tells).
- **Forge Kit** (`core/ui/ForgeKit`): one palette by job, the lens colours (green where something could go, gold what
  counts, red what's close but doesn't), and the tooltip ladder: one grey line saying what a thing is for, the summary
  on Shift.
- **Ponder scenes** (Create's Ponder library, bundled in the jar with the Flywheel it needs): every workshop station, its body and
  its parts say "Hold [W] to Ponder" in their tooltips; the scene builds the station block by block on a Tempered
  footing (footing, core, body, then each part with what it changes, then the level it works at), and a whole foundry
  has its own. The Ponder key (default `.`) opens the scenes of the Relicforge block you're looking at. The scenes come
  from the same examples as the guide's Example builds page, so they follow the station rules.
- Next in the plan: the Smith's Square lens and the workshop tooltips (the workshop thread), stations showing their
  state on the block, every screen on the Kit, and more guide pictures turned into scenes.

## rf778: workshop rooms (Jams 2026-11-07, K1-K4, K9 A)

Design doc: https://claude.ai/artifact/9N473jyZVzNL7339Q44ors ("Workshop rooms and kiln stones"). Not playtested.
- **The floor is the footing.** A station's air is flooded (`core/workshop/WorkshopRoom`, at most 2,048 blocks of air);
  if it closes, the station is in a closed room and three in four of the room's whole floor set its grade, so one good
  floor grades every station in it. A flood that runs on is the open air: three in four of the floor under the body and
  one block round it (`WorkshopRoom.openGrade`). Floors are found under each column's lowest air, looking down through
  rugs, furniture, block entities, non-full blocks, the mod's own blocks and station parts (`Rooms.floorGrade`), at most
  3 blocks. Slabs and stairs grade as their stone everywhere (`Stations.grade` -> `baseOf`). The Attunement Circle (still
  on the ladder) reads its room the same way. Reads are kept 40 ticks per start (`Rooms.of`); the Square reads afresh.
- **Bolted and room parts** (`StationBody.Part.room`). Bolted parts must touch the body (rf775). Room parts count on any
  surface of the closed room within 16 blocks of the core, or within 6 blocks (2 up or down) in the open; every station
  in reach that uses one counts it. Bolted parts are counted first, then room parts, nearest first, into the same slots
  (`StationBody.assemble(spec, size, grade, bolted, room)`). The split: kiln shelves; anvil brazier/hammer rack/slack
  tub; trough ice chest; every Armourer's stake and rivet set; beam lantern; Stitching spool racks and loom; font
  candles and soul lanterns; Jeweller's cleaving block/iron lap/felt buff; Wire annealing furnace/tallow pot; Inlay
  bookshelves/rune book/amethyst. The kiln's Forge Shelves are drawn from `Kiln.partAt` (touching first, then room).
- **Hall cooling** is the room: a smith in a closed room with a Casting Forge in its walls cools hot works at half pace
  (`Rooms.forgeHall`, cached per room); the 12-block roofed rule is gone.
- **The Square** washes the floor that grades the station in its grade's colour (`WorkshopSurveyPacket.FLOOR`, nearest
  160), marks floor that grades nothing, draws room parts that count with a thread to the core (`ROOM`), and its card
  says closed room or open air. Part tooltips say Bolted part / Room part (`tooltip.relicforge.kit.kind.*`).
- Test: `WorkshopRoomTest`.

## rf780: kiln stones (Jams 2026-11-07, K5-K8 A)

Not playtested. A kiln's walls keep their grade and now also give a quirk by stone family, the writ families
(`WritStone`). `core/workshop/KilnStone`: each family's `Quirk` (pace, unstoked pace, coal and lava draught, stoke
length, cold/stoked purity, a cold floor, capacity, heat ceiling, duct pace, fuel-free melting, essence pace and purity,
other-metal purity, pour window). `KilnStone.mix`: the biggest family full, a second with a quarter of the walls at half,
the rest trim; red nether bricks count as nether bricks, dark prismarine as prismarine, crying obsidian as obsidian,
purpur as end stone, weathered copper as copper at half. Slabs and stairs count as their stone.
- Families (better / costs): firebrick pump +50% / 10% slower unstoked; mud capacity +25% / fuel +25%; andesite cold
  purity +0.08 / stoked -0.04; granite pace +25% / fuel +25%; diorite window +20% / pace -10%; tuff fuel lasts 30% longer /
  capacity -15%; calcite purity +0.05 / pace -15%; mossy purity +0.08 / pace -25%; sandstone capacity +25% / heat -1;
  deepslate fuel and stoke +20% / pace -10%; dripstone pace +15% / capacity -15%; copper duct pace x2 / capacity -10%;
  netherrack melts at a quarter pace with no fuel / purity -0.05; nether bricks stoke x2 / fuel +15%; blackstone lava
  lasts 50% longer / coal +20%; gilded blackstone as blackstone + essence pace +25%; basalt capacity +20% / pace -10%;
  magma unstoked never under 0.65 / fuel +20%; quartz purity +0.1 / pace -20%; amethyst essence purity +0.1 / other
  -0.05; prismarine window +30% / pace -20%; obsidian lava lasts twice as long / stoke -25%; end stone and purpur
  capacity +50% / fuel +20%. Design-doc changes: dripstone and prismarine had pour speed and cast set time, which don't
  exist (pours are instant), so they got pace and window instead.
- Wiring: `KilnStore.tick(now, level, pace, quirk)` (fractional fuel burn, fuel-free melt, purity by
  `KilnStone.purity`); `Stations.flood` counts families and ice; `Reading.stone()/quirk()/ceiling()`; capacity times
  `room`; `Kilns` stoke length, duct pace, ceiling, family tells (`Kilns.tell`: sparks, steam, mist, motes...). Pour
  window in both cast paths. Grade tags widened: tuff, calcite, raw granite/andesite/diorite, mossy, dripstone,
  packed mud, netherrack, copper (stone); quartz (Nether); end stone, prismarine (resonant).
- Ice and packed ice in a kiln wall turn to water when the kiln is read while it has fuel (K8 A).
- The Square's kiln card lists up to three families with share and what each does (full, half or trim).
- Test: `KilnStoneTest`.

## rf782: rooms and kiln stones in the guide and Ponder (Jams 2026-11-07, step 4)

Not playtested. `StationViewer.example` lays a floor (the footing) a block round the whole build with a rug on it, and
sets room parts two blocks off the station (behind it; in front of a kiln, the room its Casting Forge faces), so the
guide's Example builds page and every station's Ponder scene show a station in a room. Ponder: the footing line is
`guide.relicforge.demo.floor`, room parts say `demo.room_part`; a new scene `kiln_stones` (component Casting Forge)
builds a granite and a firebrick kiln side by side and says what each does and how mixes count. Guide page
`KilnStoneChart` (workshop chapter, after Example builds) lists each kiln family with what it does (same lang as the
Square's card). Regenerate with tools/ponder_demos/run.sh after changing examples or demo lang.

## rf783: forging minigame visual pass (Jams 2026-11-07: Tinkers/Create quality, one shared look, tactile like Jacksmith and Potion Craft)

Physical tells replace bars wherever the game has one: a pour too fast brims the cup, too slow skins the front; a quench's
core shows as a glow line inside the work; the balance tips on a heavy spring with a spirit level; the hammer's lift and a
swing dial show the blow; wire sags, trembles under strain and whips on a snap; stitches lie crooked off the beat and pucker
when overdrawn. Everything moves on damped springs and particles (sparks, shavings, filings, steam, embers), so the scenes
settle like objects rather than snap like widgets. Readouts that stay are bench instruments (dials, rails, tallies, brass
plates) in the Forge Kit colours.

## rf806: one forging system, kept charges, the forge's own sounds (Jams 2026-11-13, workshop review items 1 to 3)

The workshop had two systems side by side: the body/parts/rooms stations, and the remains of the Hearth (its screen, its
six-block scan, a fixture ladder only the Resonance Altar still climbed). The remains are removed, and the Attunement
Circle is built like every other station: it rests on Circle Flagstones (each forgives the rings a little more), candles
anywhere in its room steady it, amethyst makes it sing and clash louder, and its standing stones still steady one ring
each. A cast's loaded charge is written onto its Casting Forge until the cast ends, so only the pour itself can lose
metal, never a crash. The forge has a sound family of its own (hammer, bellows, fire, pour, quench, grind, lathe, thread,
wire, gem, ring, soul, set and knock-out), synthesised like the mod's other families, so the stations stop sounding like
vanilla blocks.

## rf807: the workshop joins the rest of the game (Jams 2026-11-13, workshop review items 4 to 9)

- **Redstone reads and pours, it doesn't play.** Comparators read the melt, the fuel and a waiting casting; a powered
  Faucet casts ingots and blocks by itself. Nothing automated plays a minigame, so automated metal is plain metal and
  quality stays a smith's work.
- **A second pair of hands is worth a little.** A friend on the bellows lifts a played melt by a few points, capped, so
  helping is felt but a crowd can't carry a bad melt.
- **A doorway is part of the room.** A room with a door or a window is still a room; only a missing wall is open air.
  Players build rooms with doors, so the rule follows them.
- **Fittings wear the kiln's stone.** A drain or duct in a wall of quirky stone looks like that wall with its iron and
  bore, so a kiln reads as one build. Plain stone keeps the seared brick.
- **Asked, not told.** The stone tooltip is under Shift with a Square in the bag; the Jade lines sit on the block you
  look at. Nothing is pushed.

## Living workshop blocks (Create-tier plan 01, phase A, 2026-11-15)

Workshop and lab blocks move when they work, for everyone near, from the same station moments that already draw their
particles. A moving part is its own model, taken out of the block's model and drawn by a block entity renderer about a
real axle or hinge; motion is client-only, cosmetic and never saved, and the server never ticks for it. Three kinds:
idle (slow, constant, out of step between neighbours: a water wheel in water), impulse (fast attack, slow settle, one
small overshoot: a bellows pump), run (spins up, holds while beats keep coming, spins down slowly: a grinding wheel).
Blocks placed before are healed when their chunk loads. Rules live in core.living (LivingSpecs is the table).
Phase B (2026-11-15) finished the table: treadle, flywheel, lathe, anvil heads, quench hoist, balance beam, stitching
needle and loom beater, wire ratchet and draw plate, laps, the Resonance Altar's rings, the lab mortar's pestle, the
alembic's and drip cooler's drops, and own fire in the crucible and athanor. Two more kinds join the three: a rock
(a treadle going while the work runs) and a ratchet step (each beat moves it on a tooth and it stops on a spring).
Each kind of work sends its own beat while a player does it, so an onlooker sees the right machine answer. Nothing
moves when nobody works except the water wheel, the drips and the fire.
## rf809: overworld sites (create-tier plan 06, phase A)

The overworld gets small, common ruins that teach by being looked at, with no text. The first is the **Abandoned Smithy**
(about one per 500 blocks in forests, taiga, plains, meadows and hills): a timber and stone smithy with a brick chimney,
its Reheating Forge under the hood, a Forge Anvil on its bed in front, a hammer rack on the back wall, a Quench Trough or
a shelf on the dry side and a barrel in the dry corner. One roof corner and half a side wall have fallen in. Mended, it is
a closed workshop room on a stone floor, so the stations work. Everything in it may be taken; the barrel holds raw iron
and copper, coal, flint, sometimes a station part and a Common shard or two. Templates come from `core/site/SitePlans`.
## rf810: decor from the places you have been (create-tier plan 05, phase A)

- **The place stays the place.** Backrooms, Annex, Archivist and Vault blocks stay unbreakable. Decor is a separate set
  of blocks that wears their textures, so a base can show where its builders have been without strip-mining a level.
- **Earned in the place, shared freely.** Each place has a Swatch, from its Department Head (one to every striker, every
  kill) or now and then its Lost Property. Crafting never uses it up, so one Swatch can be lent around a server and a
  late joiner is never locked out. The Workshop's seared brick needs none: the workshop is the player's own place.
- **No secrets.** Nothing from the Archivist, the Annex, the Research Floor, Off-Plan or any Vault becomes decor.
- **Clean by default.** Decor uses the cleanest variant of each place texture; worn looks will be separate blocks
  (phase B), so the builder chooses the mood.
## The recipe viewer (create-tier plan 02, phase A, 2026-11-15)

With JEI installed (and EMI, which shows JEI's categories), the recipe and uses keys open the mod's own categories,
drawn in the Forge Kit's walnut and brass. Phase A has the Crushing Wheel: every raw ore and ore block a furnace smelts
to an ingot (1 grit sure, a second at 50%; worked Rich, 1 dust) and every crush data recipe, with chances under the
outputs. The viewer shows only what a player learns by working a thing once; no secret content, no info pages of text.
The mod runs the same with no viewer installed.

Phase B (2026-12-06) adds every other Works module (wash, sift, mill, press, chill, the ore chain end to end), the kiln
(what melts, at what heat), named alloys with each part's share, casting (molds, ingot, block), Athanor reagents and
grit smelting. What a player learns by doing stays theirs: a named alloy appears once they have made it, and a reagent
shows its aspects, element and toxicity only once they (or a crewmate beside them) have put it in a brew. Blight, Annex
and Vault materials are never listed.


## rf811: the settings screen (plan 08, create-tier 2026-11-15)

Relic Forge's client settings have their own screen, reached from the Mods list's Config button and from a brass cog
on the Spatial Core screen. It is an Instrument screen (walnut and brass): five tabs (Effects, Sound, Sky and world,
HUD, Forging), one row per option with a lever, a slider in the option's own units ("x1.5", "50%", "24 blocks",
"80 px") or a cycling plaque, and a footer that says what the hovered option does. Changes apply at once and are saved
when the screen closes; Defaults resets only the open tab, after a confirm. Every client option appears there, from
`ClientConfig.OPTIONS`. Server options stay in the server's toml (per world, the owner's call).

## Block feel (Create-tier plan 07, 2026-11-15)

The mod's blocks sound like what they are made of: six own sound sets (seared brick, brass fittings, office carpet,
ceiling tile, chitin, lab glass), synthesised dry so Sound Physics adds the room. Workshop parts, stations and lab
blocks sit in water without an air pocket, except those that hold fire or their own liquid. Every block that faces a
way turns with a structure or schematic. Timber benches keep vanilla wood sounds and plain iron vanilla metal.

## rf819: screen house rules (plan 08 part 1)

Every Relic Forge screen belongs to one of two families and says which in its class comment. Instrument screens
(walnut and brass) take every colour from `ForgeKit`; Document screens (cards, binder, Ledger, writing, guide) take
theirs from their own art class. Every press makes a sound through `UiSounds` (paper screens sound like paper: page,
card, pin, stamp), and moving onto something pressable ticks once. Escape and the inventory key both close a screen;
none pauses the game. `ScreenRulesTest` keeps these true.

## Workshop guidance (Jams 2026-12-17, all A; design doc https://claude.ai/artifact/Jttc17hbkVYPoyFTgpwG8D)

Players learn each forging step in the world, never from chat: the piece looks unfinished in the way that names its next
step, the station that wants it answers, and a wordless route tag (the Traveller) rides on every cast. Built in steps.
- **H. Heat only while forging.** An artifact cast leaves its mold cold, with no cooling clock and no heat bar; it keeps as
  long as the smith likes. The Forge Anvil heats it at any level and the hammering opens straight from the fire (a Brazier
  in its room heats without coal; the first heat costs no purity). The hot stretch runs from the anvil to the trough; a
  piece that cools before the quench goes back to the anvil or a Reheating Forge. Nothing after the quench needs heat.
  Relic and sundry casts keep their own setting rules.
- **T1 + T3 (step 1). The piece and its Traveller.** A cast piece is drawn in its kind's own shape from the pour (the bare
  core for kinds with fittings, the whole model for the rest), tinted by where it is on its route: rough sand-grey with a
  sprue stub fresh from the mold, black scale after the hammer, blued once quenched, bright once finished, a faint violet
  glint once bound, and glowing toward the heat's colour while hot. A Traveller card hangs from its grip on a cord. In the
  tooltip the card draws the route's stations as their block icons joined by a cord: done ones punched and faded, the next
  one framed in brass, one not standing within 12 blocks a dashed ghost; Shift with the next one missing turns the card
  over to that station's recipe. It replaces the "Next: the X" line. No words on it.
- **T2 + T7 (step 2). Stations answer and settle,** on the smith's own client only (`client/workshop/ClientGuidance`).
  Holding a workpiece, the nearest station within 12 blocks that its next stage wants gives its tell every three seconds,
  and soon after each stage: the anvil a faint ring and a glance of its head, the trough a hiss and splash, the mill a turn
  of its wheel, the beam a tip, the font's flames leaning toward the piece, the Inlay Bench a puff of chalk, the altar a
  chime and a turn of its rings, the Jeweller's lap a spin, a furnace a flare. A cold cast due at the hammer or the trough
  is answered by the anvil. Using the piece on the wrong station gives only the refused thunk, and the right one answers at
  once. The "wrong station", "too cold" and "Next: the X" lines are gone; a stage's score still shows. A station core
  below level 1 now and then knocks dully, glances loose and breathes ash; when its build reaches level 1 it settles with
  a true ring, a set and a ring of sparks, and each later level answers with a smaller chime.
- **T8 + T6 (step 3). The book meets the smith where they are.** Opened with a workpiece in either hand, the Smith's Guide
  opens on the forging path page, held still on the piece's next stop (the gear or relic path as fits) instead of playing
  the whole path. A station's pages are written in once the reader has met it, not only worked it: every station on the
  Traveller of a piece they carry, and every station whose game someone else opens within 8 blocks of them (a newcomer
  learns the route by standing by a friend). Both grant the display-less `workshop/seen/<station>`; the book reads it
  beside `workshop/station/<station>`, so the red ribbon and page sound mark the new page as before.
- **T5 (step 4). A stranger's job in every Abandoned Smithy.** A Forge Shelf beside the ruin's anvil holds a cold Common iron
  cast (a blade, dagger, hatchet, pickaxe, shovel or hoe), poured and set but never hammered, its Traveller punched once.
  The shelf sets it out when the site first loads (`SiteJob` tag, `workshop/SiteJobs`), so every ruin rolls its own. A new
  player's first forging is finishing it at a smithy that already stands: the anvil heats it, then hammer and quench. The
  floor shows where the missing stations stood: a scorched blackstone square where a grinding mill was, a ring of four spent
  candles where a font stood.
- **T4 (step 5). A short first route.** A cast piece is done after its quench and finishing pass (Common rank, no runes),
  usable at once. The Soul Font and the Inlay Bench are a second loop: using a finished piece on a Soul Font with a
  sacrifice laid on it, or on an Inlay Bench, takes it back up as a work (its Traveller now showing the two loop stops),
  keeping its fittings, enchantments, name and wear. Finishing it again pays only the XP the loop added. The guide's gear
  path marks both stops as optional.
