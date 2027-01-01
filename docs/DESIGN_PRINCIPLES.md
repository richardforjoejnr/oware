# Design principles for every app in this repo

Distilled from the owner's brief (2026-09-26) and what has worked in Lelu Oware. Indie feel,
authentically Ghanaian, native iOS. Shared code for this will live in `ios/packages/AkanKit`.

## Feel
- **The object is the screen.** The board, page or instrument fills the display; controls float
  over its edges as small glass chips. Nothing competes with the play area.
- **Quiet, warm, real.** Dark wood browns, bone-white text, one gold accent, one muted green. A
  faint vignette and aged sheen on textures; no gaudy filters, no particle showers.
- **Every tap answers at once.** Lift, carry, drop: motion tells the truth about the model. Haptics
  and sound are tied to physical events (a seed landing), never to UI chrome.
- **No gimmicks, no dark patterns.** No timers, streaks, pop-ups or paywalls. A tip jar at most.
- **Communal.** Oware is played with people around the board; layouts stay centred and uncluttered
  so a phone can be passed across a table.

## Restraint (owner's direction, 2026-09-26 evening)
Ghana is felt through **craftsmanship, place, language, story and material** — not through
symbols on every surface. No flag colours everywhere, and no Adinkra or Kente designs at all (see
"Protected designs"). The wood is the identity. During play the screen should communicate only: **wood → pits → seeds → whose turn**.

Game screen structure: quiet dark wood background · opponent HUD (~7 % height) · board (~78 %)
built from parts — hardwood texture, trough, twelve pit sprites with seed sprites, trough — so hit
areas and animation stay exact · player HUD (~7 %). Never one flat photograph as the play surface.

Motion: 120–160 ms per sow step, a small lift, a small wooden landing sound, a subtle haptic. No
trails, particles, glow or arcade bounce. A pressed house answers with a 2–3 % lift and warmer light,
never yellow or neon.

## Opening and menu (owner's direction, 2026-09-26 night)
Launch → carved-map splash with the title and a thin loading line, 1.2–1.8 s at most → menu. The
menu is quiet and strong: title, one dominant Continue (or Play), then a 2×2 grid of flat matte
wooden tiles (New game / Journey / New here? / More). Red · gold · green only as tiny inlays. No
raised glossy buttons — that reads as a casino game within minutes. Controls 56–64 pt tall with
generous gaps; nothing important near the Dynamic Island or the home indicator. Once you tap
Continue, all of this disappears and the board is the whole experience.

## Ghanaian material
- **Wood first.** West African hardwoods (mahogany, obeche, osese): pronounced grain, hand-tool
  marks, bevelled pit edges, carved trays. Textures at 1024² or better, tiled invisibly.
- **Seeds and objects from life.** Nickernuts, cowries, brass weights, calabashes — from reference
  photographs, not imagination.
- **Language.** Akan greetings and thanks where natural (Akwaaba, Medaase, Ayekoo), always with
  the English beside them the first time.

## Protected designs (owner's decision, 2027-01-01)
Ghana's Copyright Act, 2005 (Act 690) names **Adinkra and Kente designs** as folklore: using them
commercially needs permission from the National Folklore Board, and a fee. So no Lelu app ships one:
no Adinkra symbol (drawn, carved or as an icon), no Kente pattern, no pattern that copies either.
- Use instead: plain wood, brass, the black star, chevrons and notches of our own, plain line icons.
- The colours red, gold and green are fine, and so is *writing about* Adinkra or Kente as a fact.
- The same care for traditional tunes, drum pieces and stories: write our own, or ask first.
- This is caution, not legal advice. With written permission from the Board, this can change.

## Game pieces (from the owner's second note)
- **Pits**: twelve carved hollows with bevelled rims and a soft shadow inside; **troughs**: two
  half-round carved bowls at the ends in the same style, big numerals for captured seeds.
- **Seeds**: small, reflective, dark polished beads or nuts (nickernuts today; onyx-like stones
  are an acceptable alternative look).
- **Capture**: lift, fly, drop into the bowl, one flip as the seed settles. No glows, no neon.
- **Turn**: a tiny three-colour mark (red · gold · green) beside the player to move; the only HUD colour.
- **Sound**: wooden percussion for moves — a seed landing is an impact click plus the hollow's
  resonances, brighter when it lands on other seeds, never twice the same (detuned takes). Sounds
  follow the phone's Silent switch. Optional soft acoustic music (kalimba, guitar) defaults off.
- **Type**: light text on dark wood, big enough to read at a glance. A retro pixel or rounded
  sans is an option for the *scoreboard numerals only*; a carved display face for the title.

## Palette (tokens in `Theme`)
| Token | Hex | Use |
|---|---|---|
| `bark` | #4A2C2A | deep wood brown, panels |
| `barkLight` | #5A3E36 | raised wood, cards |
| `bone` | #EDE3D2 | primary text on wood |
| `brass` | #C49627 | the one accent: actions, current turn |
| `olive` | #708238 | secondary accent: success, growth |
| Red / green / gold | existing | stripes and rules only |

## Type
- Titles in the system serif (New York): warm and legible.
- Controls and body in the system sans (SF) via Dynamic Type; never below 13 pt.
- Bone on dark wood, contrast ≥ 4.5:1. No thin weights on textures.

## Native
- SwiftUI + SpriteKit/Rive for motion; system button styles (Liquid Glass on iOS 26, bordered
  before); 44 pt targets; Reduce Motion honoured; VoiceOver labels on every element.
- No web-style cards or full-width coloured pills.
