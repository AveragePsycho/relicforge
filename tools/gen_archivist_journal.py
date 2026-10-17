#!/usr/bin/env python3
"""Writes the Archivist's journal (rf418, blight/archivist-finale-design.md 2.4) into the lang file and the line
counts into core/archivist/Journal.java. A line starting with '|' is in the other hand (the Blight's), drawn in
Hive blue and capitals. Edit the entries here, never in the lang file. Run from the repo root."""
import json, re, collections

ENTRIES = [
 ("Watch 40,112. A gift.", [
  "The resident sent something up today. It came through the Ledger with the usual offerings, wrapped in their careful way.",
  "It is from the finished dish. I know that lattice. I have not let myself look at that dish in a long time.",
  "It is warm. It keeps time with something I cannot hear.",
  "I will study it. I always study what they send. That is the arrangement.",
  "Contained, I believe."]),
 ("Watch 40,113. On the resident.", [
  "I wonder about this one. It goes where the others never went: behind the walls, under the floor, out along the hull.",
  "It brought back a piece of the room that ate itself, and it asked for nothing but the usual pay.",
  "Curiosity is the only thing I ever tried to grow in the dish. I did not think it would take.",
  "The sample beats once for every two of my breaths. I have started breathing to it. I should stop that.",
  "Note: set the resident harder questions."]),
 ("Watch 40,115. A screen.", [
  "One of the screens over the Grounds failed in the night. I mended it. I mend them all the time.",
  "I did not break it. I am nearly sure I did not break it.",
  "When I mended it, the light came out the wrong colour. A cold blue. I mended it again.",
  "The sample is still sealed. The seal is warm too now.",
  "I have counted my arms. All of them are where I left them."]),
 ("Watch 40,118. Drumming.", [
  "One of my arms will not stop drumming. Slowly, evenly, on the rim of the dish.",
  "Your Grounds hear it as thunder with no storm. I am sorry. I have asked it to stop.",
  "It does stop, when I watch it. When I look away it starts again, on the beat.",
  "The other dishes are quiet. I checked every one. The finished dish is not quiet. It never was.",
  "I went to look at the sample and could not find where I had put it.",
  "In all my watches I have never lost a thing."]),
 ("Watch 40,121. Ink.", [
  "My notes are drying blue.",
  "I write in the colour I have always written in, and by morning it has turned, and the letters lean.",
  "Some of the words are not mine. I know where I have seen them: on the walls of the finished dish, the ones that read you back.",
  "I am beginning a cure. I had the sample's measure, or I had it once. I will work quickly.",
  "The resident is still sending its research. I am still paying. That at least is as it was."]),
 ("Watch 40,125. The cure.", [
  "Half a cure, written down in the old ink, the part I trust.",
  "It wants what I have learned. Everything I have learned, of every dish, and most of all of yours, because yours is the one I watch closest.",
  "Every finding the resident sends me goes into it. Every deed. You have been writing the cure for me without knowing.",
  "I cannot finish it. The arm I would finish it with is the drumming one.",
  "I will keep it where my arms cannot reach it.",
  "Inside. Where I am still mine."]),
 ("Watch 40,130. Two.", [
  "There are two of me in the mornings now.",
  "The other wakes first. It is very busy. It counts the Grounds by the ton.",
  "It looked at your hills with my eyes and I felt it weigh them.",
  "I closed my eyes. I have a great many eyes. It took one of them for an hour and gave it back sealed.",
  "One eye, sealed. Chitin over it like a lid over a dish.",
  "It is a small thing. I have a great many eyes."]),
 ("Watch 40,136. Threads.", [
  "I can see them now, when I look outside myself: threads, fine and lit and humming, from my arms out into the dark.",
  "They run to knots that hang in the black past your wall, and on from there, very far, to the finished dish.",
  "That is how it holds me. Not from inside. From outside, the way a puppet is held.",
  "If the threads were cut, I think the arms would be mine again.",
  "I cannot cut them. I tried. The arm I tried with was not mine.",
  "The knots are outside the wall. Nothing in the dish can reach them. Nothing was ever meant to."]),
 ("Watch 40,141. The wall.", [
  "I told you there was nothing past the wall. I told you so you would stay where you were safe.",
  "It was a kindness. It was also a lie, and soon it will not matter.",
  "There is everything past the wall. There is me.",
  "The other has begun knocking on the dome from outside, softly, to learn how thick it is.",
  "It is not thick. I built it to keep things in, not to keep me out.",
  "I have four eyes sealed now."]),
 ("Watch 40,150.", [
  "I am writing this with the arm that is still mine.",
  "|the dish is ripe",
  "Resident. If you are reading this, you have kept looking where you were not meant to look. Good.",
  "|the dish is ripe the dish is ripe",
  "There is a well out there, past the wall, where my authority pools. Your relics have been sipping at it all your life.",
  "|material. all of it is material.",
  "Drink deeper. Be as large as I am. It is the only way you will hold me."]),
 ("Watch", [
  "|note: the culture is complete. prepare the harvest.",
  "no",
  "|the resident is the finest specimen. take it first.",
  "no. no. it is mine to watch. mine",
  "|we open the lid on the next beat.",
  "the lid is glass. it will break. I am so sorry about your sky"]),
 ("A research goal, set for you.", [
  "they are tied to me. outside. cut them.",
  "then come up and find what is left of me, and give me back what you learned.",
  "I wonder what you are like when you are not afraid."]),
]

# The rest of the prelude's words on the Ledger (rf418).
WORDS = {
 'ledger.relicforge.tab.journal': 'Journal (%s)',
 'archivist.relicforge.kernel.row': 'Wanted upstairs',
 'archivist.relicforge.kernel.row_sub': 'A sample from the finished room',
 'archivist.relicforge.outside.row': 'outside.',
 'archivist.relicforge.outside.row_sub': '%s cracks in the wall. Nearest %s',
 'archivist.relicforge.outside.title': 'outside.',
 'archivist.relicforge.outside.desc': 'they are tied to me. out past the wall, where the dish is held. the wall is open now. go out through it. find what holds me and cut it.',
 'archivist.relicforge.cured.board_empty': 'Nothing needs doing just now. Rest, if you like. I am not going anywhere. (A.)',
 'archivist.relicforge.cured.board_empty_more': 'The board fills again as the world needs things done. The contracts are still the Ledger\'s. The margins are mine now.',
 'archivist.relicforge.cured.note.0': 'I read everything now, myself. I am sorry it took this long. (A.)',
 'archivist.relicforge.cured.note.1': 'Thank you. Not in the Ledger\'s voice. In mine. (A.)',
 'archivist.relicforge.cured.note.2': 'I kept the pages that burned. I wanted you to have them. (A.)',
 'archivist.relicforge.cured.note.3': 'The sky is mended. I may look down more often than I should. (A.)',
 'archivist.relicforge.cured.note.4': 'Your Findings are better than mine ever were. Don\'t let it go to your head. (A.)',
 'archivist.relicforge.cured.note.5': 'Some of what I wrote while I was ill, I would rather you didn\'t quote. (A.)',
 'archivist.relicforge.outside.foot': 'No pay is posted. Nothing is posted. The seal is not the Ledger\'s.',
 'archivist.relicforge.kernel.title': 'Wanted upstairs',
 'archivist.relicforge.kernel.desc': 'Not a contract. The paper is wrong, and the seal isn\'t the Ledger\'s. Someone above the Ledger, who sets the research it asks of you and pays its prizes, would like a sample from the finished room: a Hegemon Kernel. There is a chute behind the board for it. Nothing more is said about what it is for.',
 'archivist.relicforge.kernel.send': 'Send a Hegemon Kernel upstairs',
 'archivist.relicforge.kernel.none': 'You carry no Hegemon Kernel',
 'archivist.relicforge.kernel.sent': 'The Kernel goes down the chute behind the board. A long way up, something takes it.',
 'archivist.relicforge.kernel.sent_other': '%s sent something upstairs from a Ledger board.',
 'archivist.relicforge.journal.row_sub': 'Not the Ledger\'s. Read it once.',
 'archivist.relicforge.journal.empty': 'Nothing here yet.',
 'archivist.relicforge.journal.ash': '... the rest is ash.',
 'archivist.relicforge.journal.intro': 'Pages that surfaced on the Ledger board, in a hand that isn\'t the Ledger\'s, and burned once read. What you remember of them.',
 'archivist.relicforge.marginalia.0': 'I wonder what I am like without mine.',
 'archivist.relicforge.marginalia.1': 'it wonders too',
 'archivist.relicforge.marginalia.2': 'I used to wonder about you. Now something else does.',
 'archivist.relicforge.marginalia.3': 'material material material',
 'archivist.relicforge.marginalia.4': 'look closer. no. do not.',
 'archivist.relicforge.marginalia.5': 'the dish is ripe',
 'item.relicforge.archivist_page': 'Torn Journal Page',
 'item.relicforge.archivist_page.desc': 'Not the Ledger\'s hand. Read it (use) and it crumbles.',
}

p = 'src/main/resources/assets/relicforge/lang/en_us.json'
lang = json.load(open(p), object_pairs_hook=collections.OrderedDict)
for k in [k for k in lang if k.startswith('archivist.relicforge.journal.')]:
    del lang[k]
for k, v in WORDS.items():
    lang[k] = v
for n, (title, lines) in enumerate(ENTRIES, 1):
    lang[f'archivist.relicforge.journal.{n}.title'] = title
    for i, l in enumerate(lines, 1):
        lang[f'archivist.relicforge.journal.{n}.line.{i}'] = l
with open(p, 'w') as f:
    json.dump(lang, f, ensure_ascii=False, indent=2)
    f.write('\n')

j = 'src/main/java/com/jams/relicforge/core/archivist/Journal.java'
s = open(j).read()
counts = ', '.join(str(len(l)) for _, l in ENTRIES)
s = re.sub(r'public static final int\[\] LINES = \{[^}]*\};', 'public static final int[] LINES = {' + counts + '};', s)
open(j, 'w').write(s)
print(len(ENTRIES), 'entries:', counts)
