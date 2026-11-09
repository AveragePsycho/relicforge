# Relicforge text style guide

Every player-facing line follows this guide: Smith's Guide pages, Ponder captions, tooltips,
item/block names, screens, relic explainers, Works lines, advancements, banners, plaques and the
few chat lines left. New text follows it from 2026-11-09; old text is being rewritten in passes
(see the end). Check your lines with `python3 tools/lang_style_check.py`.

The no-spoon-feeding rule still holds: this guide is about *how* we say things, not saying more.
If a tell, sound or visual can teach it, write nothing.

## Core rules

1. **Describe how things work; don't give orders.** Present-tense cause and effect:
   "Building a machine out of Tempered stone, like deepslate bricks, allows the use of Tempered
   glyphs for more complex logic like sorting." Not "Build the wheel of Tempered stone...".
   - Commands only for a single control step in tooltips and screen hints ("Right-click to open
     the slate."), and for advancement descriptions (vanilla convention).
   - Past tense only for things that already happened: journal pages, lore, death and haul notes.
2. **General rule first, example second.** "A frame's stone sets which glyphs it can read. This
   wheel is Crude, so it reads only Crude glyphs." Never word a rule as if it only applies to the
   one machine in the picture.
3. **One idea per sentence**, under 25 words. No semicolons; at most one colon per line.
4. **Say why it matters** when the payoff isn't obvious ("Larger frames fit longer writs").
5. **"you" only when a person is needed.** Prefer the thing as subject ("The Kiln burns fuel
   into Mana"). Never "the player" or "one".
6. **Plain modern English.** "around" not "round", "is ignored" not "is looked through",
   "three of every four" not "three in four". Flavour lives in names and lore, not grammar.
7. **Complete sentences** with a full stop. Fragments only in labels, names, buttons, stat lines.
8. **British spelling** as the mod already uses: armour, colour, grey.

## Word choice

One thing has one name everywhere (guide, tooltip, Ponder, panel). Add new systems here.

| Term | Write it as | Not |
| --- | --- | --- |
| Ranks | Common, Uncommon, Rare, Fabled, Mythic (always capitalised; there is no Epic) | rarity tier |
| Grades | Crude, Tempered, Resonant (capitalised, also before "stone"/"glyphs") | tier 1/2/3 |
| Resources | Mana, Stamina | mana, MP |
| Placed blocks, items, stations, carved runes | Awl, Mana Kiln, Cistern, Conduit, Channel, Intake, Outflow, Forge Anvil | awl, kiln, pipe |
| System words | relic, artifact, rune, rune array, glyph, writ, quill, frame, keystone, seal, cell, slate, panel (lowercase) | Relic, Glyph |
| A built rune machine | machine | module, contraption, build |
| Relic screen | panel | menu, GUI |
| Mouse | right-click, left-click ("Right-click" only starting a sentence) | use, RMB |
| Crouching | sneak, sneak-cast, sneak and right-click (Shift only as a key name in screen hints) | crouch |
| Mod keys | `{key.relicforge.*}` tokens / `Component.keybind` | (G), press G |

Settled name clashes (Jams 2026-11-09): the rune-carved Mana burner is the **Mana Kiln**; the
workshop smeltery stays the (lowercase) kiln, with its Kiln Drain/Tank/Duct/Bellows blocks. The
Blight's glowing cables are **Blight Lines**; carved Mana lines stay Conduits.

Plain words: "the usage of" -> "using"; "a 7 wide wheel" -> "a wheel 7 blocks wide";
"unstoked", "the hollow", "the run" -> name the thing. Contractions are fine. No borrowed game
jargon ("hexes", "aggro", "proc", "DPS") unless the mod implements and names that exact thing.

## Styling

- **Sentence case** for headings, scene titles, page titles, tabs, buttons ("A writ that
  sorts"). Item, block, relic and advancement names keep Title Case.
- **Colour codes**, Smith's Guide and screens only (Ponder captions, tooltip first lines and
  chat stay plain): `§6` a named block/item/station, first mention on a page only; `§e` the one
  thing to remember, at most once a page; `§c` real loss or danger only; always close with `§r`.
  No other colours, except a colour that matches how the thing already looks in game (Mana `§9`, blessings `§d`,
  Afflictions `§b`, Variant Assimilation `§5`); no `§l`/`§o`.
- **Numbers**: digits for anything measured ("3 by 3", "7 blocks wide", "25% faster"). Spell
  units in sentences ("4 seconds"); `4s` only in compact stat lines and tooltips. Ranges use
  "to" ("9 to 15 blocks across").
- **Punctuation**: full stops (minigame shout-outs like "Perfect!" keep their "!"); one colon per line, only label-then-meaning ("When: Ward.");
  no semicolons in captions or tooltips; no ellipses, exclamation marks or em dashes.

## Links

Smith's Guide captions link their keywords to the page that explains them: drawn underlined in light brass,
clicking opens that page, hovering names its chapter. Links are automatic from one table,
`src/main/resources/assets/relicforge/guide/links.json` (term -> page id, `guide.relicforge.page.<id>`), handled by
`core.guide.GuideLinks`.
- A term links at its first mention in a caption only, never to its own page, and only once the reader has the page
  it points at (unfound pages stay secret). Plurals with -s match; a lowercase term also matches capitalised.
- Text already coloured with a `§` code is never linked; it's the page naming its own subject.
- When you add a page that explains a term, add the term to `links.json` (GuideLinksTest checks every target exists).
  Use the exact glossary name. Leave out words that mean something else elsewhere ("Hold" the verb, Blight "Tenders").
- Write sentences that work without the link. Never write "see page X" or "click here".

## Per surface

| Surface | Shape | Length |
| --- | --- | --- |
| Ponder caption | 1-2 sentences: general rule, then what the scene shows | < 35 words |
| Ponder part caption (station builds) | "Part name: one sentence on what it adds." | < 20 words |
| Ponder scene title | sentence case, names the goal ("Sorting items with a writ") | 2-6 words |
| Smith's Guide page | paragraphs of 1-3 sentences, rule first | < 80 words a page |
| Tooltip first line | what it is or does, a phrase | < 12 words |
| Tooltip control hint | action then result ("Sneak and right-click to dowse.") | one line |
| Relic explainer | present tense, what happens; numbers via `%s` | 1-2 sentences |
| Demo relic "try this" line (creative tab) | a short test script, so orders are fine ("Shoot a zombie."), then what happens | 1-4 sentences, no semicolons |
| Works problem/status | what is wrong and what it should be | one sentence |
| Advancement | Title Case name; description is the goal as a command | < 12 words |
| Banner, plaque, refusal | title only, no instructions | 1-4 words |
| Journal, lore, death/haul notes | in-world voice, past tense allowed | as needed |
| Chat | only the kept exceptions (death cache, Ledger, Forge Heart meals) | one line |
| Sound subtitles | vanilla "Thing does action" form | short |

Control hints appear only where the player looks for how to do something (tooltips, screen
hints, the guide): never in chat, on the action bar in fights, or as advance warnings.

## Before and after

| Before | After |
| --- | --- |
| Build the wheel of Tempered stone, such as deepslate bricks, and it can read Tempered glyphs too. A 7 wide wheel has room for a longer writ. | Building a machine out of Tempered stone, like deepslate bricks, allows the use of Tempered glyphs for more complex logic like sorting. Larger frames also fit longer writs. |
| Carve Conduits face to face from a block of the Kiln to a block of the machine. Long runs lose some Mana. | Conduits carry Mana along a line of touching faces, from the Kiln to a machine. The longer the line, the more Mana is lost on the way. |
| Stone walls round the hollow. More air holds more metal. | Stone walls around an empty space make the melting chamber. The more air inside, the more metal it holds. |
| Two armour off for %ss, stacking five times. | Removes 2 armour for %s seconds, stacking up to five times. |

## Retroactive pass

One pass at a time (they all edit `en_us.json`), each pushed to master:
0 this file + checker; 1 Ponder captions and their guide demo twins; 2 Smith's Guide;
3 tooltips, names, screens, workshop, Works; 4 relic text (explain, payload, motif, delivery,
rite, panel, signature, modifier, form); 5 progression (ascend, margin, quire, leaf, research,
title, advancements); 6 world/story (message, ledger, archivist, annex, blight, death) and
hard-coded Java strings. Keys, `%s` args and `{key.*}` tokens never change in a rewrite.

All six passes were done on 2026-11-09. Left as they are on purpose: Ledger contract goals and
Ascension trials (goals, worded like advancements), screen buttons and key legends, demo relic
lines (orders kept, semicolons removed), lore and memos, and `/relicforge` admin command replies
(operator text, not player text).
