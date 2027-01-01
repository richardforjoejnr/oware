# Lelu TroTro: build plan

The third Lelu game: a native iPhone 3D arcade race, Circle to Makola, two laps, four racers.
Planned 2026-12-31. Status in §9; the owner's decisions in §7 override anything else here.

The brief is the owner's `Lelu_TroTro_Turbo_iOS` pack (spec, five pictures, `Menu.html`). This plan
follows it, and says where it changes it and why (§2). When the app is scaffolded, the brief goes in
`ios/apps/lelu-trotro/docs/BRIEF.md` and the pictures in that app's `art/reference/`.

## 1. Summary

- **Build it natively, in this repo**, as `ios/apps/lelu-trotro` plus a pure Swift package,
  `ios/packages/RaceEngine`. RealityKit draws; SwiftUI does the menus and controls. iOS 18, iPhone only.
- **The driving comes first.** The game fails if the van is dull to steer, whatever the scenery. Stage 2
  is a grey-box track on the owner's phone, and nothing later starts until it is fun.
- **The biggest risk is 3D art, above all people**, not code (§5). The plan has a cheap answer to test
  early: painted cut-out figures.
- **The second risk is RealityKit's frame rate** in a full scene on an older iPhone. Stage 1 measures it
  before anything depends on it.
- **First release:** one course, one driver, two partners, offline, £2, no accounts, no multiplayer.

## 2. What the investigation found

### Changes to the brief

| Brief says | Problem | Plan |
|---|---|---|
| 960 m lap, race of 80–110 s | At 25 m/s, two laps take 78 s with no boosts and about 74–76 s with them. Every good race is under the target | **1,200 m lap**: about 93–97 s. Sector distances scale by 1.25 |
| Spanner cuts outward pull by 70% | Pull costs nothing unless you hit a barrier, so the water (+9 m) would always win | Measure distance along the line actually driven. Holding 3 m inside through a 90° bend saves 4.7 m, so grip earns its place over two bends |
| Provisional colours and a new theme | Oware's real tokens exist (`shared/tokens/tokens.json`, `Theme.swift`) | Use those. Only the racing colours are new |
| Raised buttons with depth, as `Menu.html` | [DESIGN_PRINCIPLES.md](DESIGN_PRINCIPLES.md) rules out raised glossy buttons | Flat matte wooden tiles, one dominant **Race now** |
| Tap to enter on the splash | Oware's splash moves on by itself in under 2 s | Same here; a tap skips it. One action fewer before driving |
| `LeluTroTroTurbo`, `RaceCore`, own project | The repo has a scaffold, naming and CI for this | `make new-app NAME=lelu-trotro`, `RaceEngine` beside `OwareEngine` and `LudoEngine` |
| City panorama and route pictures | The concept pictures show real brands (MTN, Telecel, AT, GCB) | Reference only, never shipped. The app's pictures are rendered from its own 3D scene |

### Choosing between the two pasted briefs
The pasted chat holds an older idea (browser game, PlayCanvas, Supabase, "surviving Accra", dumsor and
goat power-ups, patience and damage meters) and the newer pack. **The pack wins**: native, one festival
race, traders as partners. Kept for later from the older one: more drivers, East Legon and Labadi
courses, daily challenge, and racing a friend's ghost through a shared link.

### Technical checks

| Check | Result |
|---|---|
| Virtual camera, shadows, generated meshes, per-frame updates | Compile for iOS 18 with the installed Xcode 27.3 |
| Custom shaders and `LowLevelMesh` | Compile for iOS 18 |
| GPU instancing (`LowLevelInstanceData`) | **iOS 26 and later only.** On iOS 18 repeated scenery must be merged into a few large meshes |
| SceneKit instead | In maintenance mode since 2025; Apple points new games to RealityKit |
| Frame rate in a real scene | **Not measured.** Stage 1 |
| Blender | Not installed. Needed from stage 5 |
| `make test` for any iOS app | **Broken since the move to `ios/`** (#133): each app's Makefile and the template look in `ios/scripts`, but the scripts are in `scripts/`. Fix in step 0. CI uses its own path and is not affected |

### The market
Trotro games exist, but the ones found are not kart races: *Trotro Driver Minibus Game* (October 2026,
fares and upgrades) and *Troskers* (December 2026, a 3D runner in Accra and Kumasi) on the App Store.
*RWC Racing*, a Ghanaian car racer, is the closest in kind. No "TroTro Turbo" turned up in a web search
or in App Store results. That is not a trademark check: do one before the name goes on a store page.

## 3. How it is built

```
ios/packages/RaceEngine/        pure Swift, tested on Linux
  RaceEngine                    track, cars, items, laps, results
  RaceAI                        the three rivals
ios/apps/lelu-trotro/
  LeluTrotro/Sources/World      RealityKit scene, camera, effects
  LeluTrotro/Sources/Race       session: engine + input + clock
  LeluTrotro/Sources/Screens    menus, HUD, results, partners
  LeluTrotro/Sources/Support    save, sound, haptics, settings
```

- **Cars live in track coordinates**: distance along the centreline and offset from it, not free 3D
  physics. Barriers, laps, ranking, drafting and AI become simple arithmetic, nobody can drive the wrong
  way or skip a sector, and the engine needs no physics library.
- **Fixed 60 Hz steps, drawn in between.** The same seed and inputs give the same race at any frame rate.
  That makes bugs repeatable and later gives ghosts almost free: a ghost is a seed and a list of inputs.
- **The engine is the only source of truth.** RealityKit and the HUD read it; they never decide anything.
- **Course as data**: sectors, widths, landmarks and pickups in one file, so a second course is content.
- **Shared look**: a small `ios/packages/AkanKit` (the name DESIGN_PRINCIPLES already reserves) with the
  colours, type and wooden tile. TroTro uses it first. Oware and Ludo are not touched.
- **Save**: one versioned file, written atomically. A stamp is earned once per race ID.
- **Android later**: RealityKit does not exist there. The engine would be ported with shared vectors as
  Oware's was; the 3D world would be written again.

Names: bundle `com.richardforjoe.lelutrotro`, store name and icon label
"Lelu TroTro", release tags `trotro-v*`.

## 4. Stages

*From 2027-01-01 the order of work for the track is §10. Stages 4 to 7 below still list what a release needs.*

Each stage is one or two pull requests, tests first, with a playable build at the end.

| # | Stage | Done when |
|---|---|---|
| 0 | **Repo ready.** Fix the Makefile path in the template and both apps. Scaffold the app, `trotro-ci.yml` (engine on Linux) | `make test` passes for Oware, Ludo and the new app |
| 1 | **Rendering test.** A throwaway scene as heavy as the real one: road, 60 buildings, 40 stalls, 4 vans, one shadow light | Measured on a real iPhone for 10 minutes: 60 fps on the owner's phone, 30 on the oldest supported. If not, cut shadows and scenery before going on |
| 2 | **Drive.** Engine: track, steering, barriers, drift, laps. Grey-box course, chase camera, touch controls, countdown, finish, restart | **Owner plays it on a phone and wants another go.** Tuning repeats here until that is true |
| 3 | **Race.** Three rivals, drafting, water and spanner, contact, recovery, ranking, HUD | 1,000 simulated races: neither lane wins more than 55%, each rival wins some, none gets stuck, all finish in 80–110 s |
| 4 | **Shell.** Splash, Home, pre-race, How to play, settings, pause, results, save | Fresh install to steering in two taps. Works offline, at 375×667, 393×852 and 852×393, with VoiceOver and Reduce Motion |
| 5 | **Accra.** Van number 23, flyover, Makola arcade, workshop, street vignettes, sound effects | Someone who knows Accra watches it silently and says where it is, what each trader does and what made them smile |
| 6 | **Partners.** Adjoa and Nii, stamps, upgrades visible on the next race, Abena at the finish | Three stamps change the stall. Reopening results cannot earn a second stamp. A damaged save recovers |
| 7 | **Release.** Icon, store page, privacy and support pages, TestFlight, App Review | All release checks in §7 of the brief pass on real iPhones |

**Test weight** follows the other apps: most tests in the engine (laps, backwards crossing, same-tick
finish, item and drift timers, seeded replays), fewer on the session and save, a handful of UI tests. UI
tests use launch flags (`--reset-state --seed= --autopilot --fast`), so none has to steer in 3D.

**Time.** The code is not the slow part: Claude writes each stage in minutes, and most of a stage's
working time is builds, simulator runs and fixes. The calendar is set by the owner's steps: tuning on a
phone in stage 2, art in stage 5, cultural review, and App Review.

## 5. Art and sound

| Need | Plan |
|---|---|
| Van, buildings, stalls, palms, flyover | Stages 1–4: generated in Swift from simple shapes. Stage 5: modelled by Blender scripts kept in `art/`, as Ludo's `make_art.py` does for pictures |
| **People** | Rigged 3D people are the most expensive item here. Try **painted cut-out figures** first: flat illustrations standing in the scene with one or two poses, like carved toys. They suit a wooden family of games and use the owner's usual way of making art |
| Portraits: Kwame, Adjoa, Nii, Abena | Owner, from a written art brief as for Ludo |
| Motorbike carrying a motorbike | A garage mural, as the brief says |
| Sound effects | Made from code, as Ludo's: engine, drift, horn, pickup, crowd |
| Music | None at launch. The owner rejected generated tunes in Ludo; music arrives only as a commissioned track |
| Voices | Text lines first. Recordings later, with local speakers and permission |
| Kente | On the van's side panel only |

## 6. Risks

| Risk | Answer |
|---|---|
| Driving feels flat | Stage 2 is a gate. All handling numbers sit in one file and can be changed from a debug panel on the phone |
| RealityKit too slow or too hot | Stage 1 measures. Merged meshes, one shadow light, no reflections, fewer distant stalls on older phones |
| 3D looks cheap beside Oware | One strong style (toy-like, warm light, few materials). A still beside Oware's Home for approval before modelling everything |
| Too little to do: six races complete both partners | Accepted for the first release; best time carries on. The second course is the first update |
| Accra shown wrongly or as a joke | Owner reviews a silent storyboard before stage 5's modelling. Festival course, traders as partners, nobody to hit |
| CI cost of 3D on Mac runners | Engine on Linux; the Mac job runs only when this app changes |

## 7. Owner's decisions (2026-12-31)

- **Name: Lelu TroTro.** Trademark check before the store page.
- **£2, paid up front.** No purchases inside, no ads. This needs Apple's Paid Apps Agreement to be active
  (tax and bank details), so check that early. A paid app has to look worth it in its screenshots.
- **Simple, easy and fun.** The van drives itself; you steer, and there is **one button**, which uses what
  you picked up. The brief's drift button goes: holding a good line through a bend charges the boost by
  itself, and following a rival pulls you along with no explanation needed. No meters or tutorials
  beyond three short tips.
- **Painted cut-outs for people**: being tried, see §9.
- **Scenery must look like Accra**, not a generic city.

Still open: the oldest iPhone to support (iPhone XR assumed; none measured).

## 8. After the first release

East Legon evening course, then Osu to Labadi. More drivers with equal performance. Daily seeded race.
Racing a friend's ghost from a shared link, before any live multiplayer. Android after that.

## 9. Status

**2026-12-31, stages 0 and 1** (branch `feat/lelu-trotro-foundation`)
- Makefiles fixed. App scaffolded, `trotro-ci.yml` added.
- `RaceEngine` has the real 1,200 m course, with tests: length, smooth joins, no bend under 40 m radius,
  never crossing itself.
- The street: Circle with its interchange, shops, Makola, fitters' yards, festival straight. Four vans
  drive themselves; there is no racing or steering yet.
- **Speed on an iPhone 16e**, Release build, upright, one minute: 60 fps, slowest 1% of frames 55 fps,
  134,000 triangles, 438 figures. The phone reported slight warming (thermal state 1).
- Not measured yet: ten minutes, landscape, or any older phone.

**2026-12-31, stage 2, first version** (same branch; the owner wants all changes there)
- Three laps against three rivals, 3-2-1 start, place, speed, finish, best time kept, Race again, pause.
  Hold the left or right side of the screen to steer.
- The owner played the first version and found: presses missed at the start, a boost earned by steering into
  bends that made no sense (and hardly ever came from the left, as nearly every bend turns right), not fast,
  nobody to race. So the bend boost is gone; **water sachets on the road** speed you up at once, every time.
  The wheels turn during the countdown, touches are read raw, cruising went from 25 to 34 m/s with a lower,
  wider camera and marks on the road, and there is engine, water and bump sound (Pause has a switch).
- Rivals ease off when well ahead and push on when behind, and never beat the player's own top speed.
- Every handling number is in `Handling`, every rival in `Driver.rivals` (`RaceEngine/Race.swift`).
- **The gate: the owner plays it on a phone and wants another go.** Tuning repeats here until then.
- Next, the rest of stage 3: the spanner pickup, if the race needs it.

**2027-01-01, one track, done properly** (same branch; replaces the course and camera above)
- The owner's direction: perfect one track, in the spirit of Super Cars 2. Under and over a flyover, tyre
  smoke, sellers, single races, Oware's wood for the menus, as close to real Accra roads as we can get.
  **No Unity for now:** the game stays in Swift and RealityKit.
- The course is a 1,000 m figure of eight: under the flyover at Circle, round Makola, over the flyover, past
  the fitters, through red earth and back up the festival straight. Best times start again.
- Raised camera. The flyover turns to glass while you are under it.
- The owner's van models, with wheels that roll and steer; tyre smoke, skid marks and a skid sound.
- Wood Home screen (Race, How to play, Sound) and wood cards for pause and finish.
- Vans side by side can no longer pass through each other.
- What the road is based on, and what is still unconfirmed: `ios/apps/lelu-trotro/docs/CULTURE_SOURCES.md`.
- **Speed on an iPhone 16e**, Release build, upright, 30 seconds of the street with four vans: 60 fps, slowest 1% of frames 57 fps, 271,000 triangles, no warming.
  That run has no tyre smoke or race screen in it. Not measured: landscape, ten minutes, an older phone.

**2027-01-01, the "solid" batch** (same branch)
- The finish is an event: horns, the vans roll on over the line, then the card. Medals (gold under 1:14, silver
  1:19, bronze 1:26), who beat you and by how much, and the next time to aim for.
- "Last lap!" with the horn. Beeps for 3, 2, 1. A 3, 2, 1 after a pause too.
- Bumps knock at most twice a second, as hard as the hit. Barriers throw sparks, grind and shake the view.
  Each sound has its own player, so a knock no longer cuts off the water.
- Rivals with habits: 7 hugs the inside, 41 goes for the water, 58 gets in the way. Without water none goes
  more than 3% faster than the player.
- Smaller, fainter arrows; speed in the corner; signs well above the camera.
- Red and white kerbs at Circle, yellow taxi corners.
- Simulated, 80 races a driver: one who takes 60% of the water wins 40, 30% wins 6, all of it wins 80. Simulated
  drivers are not people: medals and rivals need real thumbs.
- iPhone 16e, the street without the race: 60 fps, slowest 1% of frames 56 fps.

**2027-01-01, Accra in the race** (same branch; steps B to F and H of section 10, built for the owner to review later)
- B: your best run drives beside you as a faint van. After a win, "Faster rivals" can be switched on.
- C: water, kelewele (short and fierce) and sobolo (long and smooth) on the road. A tro-tro pulls in to load at
  Circle, a handcart at Makola, potholes in the red earth, leaves before a broken-down lorry.
- D: the mate leans out on the right, circles a finger at the start, points into bends, dances when you win.
- E: a market lane opens on lap 2. The festival crowd comes on lap 3.
- F: the monument at Circle, phone stall, marked drains, red dust.
- H: day, evening and rain from race to race (only the look changes). Race of the day: the same rivals and light
  for everybody on that date. Pass the phone: two to four people, two laps each, the quickest wins.
- H: "Mirrored road", after the first win: the same race with left and right swapped. Times count the same.
- F: people who wave and fitters at work. They move, they stay on the pavement.
- Medals are now gold under 1:13, silver 1:18, bronze 1:25, and best times start again.
- The cloth on the home picture and on the spare van is plain: both looked like Kente.
- Simulated, 60 races a driver: one who takes 80% of the treats wins all 60, 60% wins 33, 40% wins 3. Faster rivals:
  all of them wins 47 (57 through the lane), 60% wins 1. Real thumbs still have to say.
- Left of B to H: a warmer daylight (the evening look covers some of it), and G, which needs real people: the
  mate's voice, market and crowd recordings, a highlife tune.
- Not measured: speed on a phone with all this in it (no phone was connected), and everything listed before.

**2027-01-01, after playing it through on the simulator** (the owner asked what would make it run better)
- Judged with simulated thumbs: hard left, hard right or nothing, and 0.2 to 0.4 s late. A rough guide; real
  thumbs decide.
- **Calmer steering:** sideways speed 13 to 10 m/s, answering as fast as before. Barrier hits a race: first-timer
  28 to 12, casual 21 to 10, practised 29 to 14.
- **The leader is chased.** A rival left behind goes for more treats and takes the market lane. Practised drivers
  win 71% of races (90% with calm steering alone), and are alone for 2 s at most, not 14.
- **"Faster rivals" is a smaller step:** practised drivers win 57%; casual ones come last in 43% of races, not 95%.
- **The van stays in the picture.** Upright, the camera now moves across with it.
- **The start:** a dark first screen, and the city is built behind the menu.
- Tried and dropped: simply letting rivals drive faster when behind. It hardly changed anything.

**2027-01-01, slipstream** (the owner asked for "a short boost from being behind, like F1 or Mario Kart")
- Drive in the wind lines behind another tro-tro for 0.7 s. They fill with gold, then push you: 12 m/s more for
  1.3 s, with a sign, a gust and a tap in the hand. It reaches 18 m back. No button.
- It comes every time. Wobbling out of line loses a little, not all of it. It waits while another boost lasts.
- Every van can use it, rivals too, also behind the player. It needs about 72 km/h, so not in the first second or so.
- Simulated, 150 races a driver: about 6 a race for a casual driver, 3 for a practised one. Who wins hardly changes
  (practised 67% to 64-69%, casual 20% to 20-25%); places change hands more (casual 17 to 28 times a race).
- Races are 1.5 to 3 s quicker, so medals are now gold under 1:12, silver 1:16, bronze 1:23. Best times stay.
- Every number is in `Handling` (`wake...`).

## 10. The plan for this track

**The bar, in the owner's words:** fun and "forever loved like Mario Kart", but for Accra: our culture, life
style and roads. One track until it is loved. Five research reports were made on 2027-01-01; what follows is
what they mean for this game. "Judgement" marks what no source proves.

### What makes these games last
- **Easy at once, with more to find.** Nintendo's stated aim for Mario Kart 7
  ([Iwata Asks](https://www.nintendo.com/en-gb/Iwata-Asks/Iwata-Asks-Mario-Kart-7/Vol-2-In-house-Staff/2-Instantly-Enjoyable-But-Deep/2-Instantly-Enjoyable-But-Deep-231022.html)).
  Two thumbs stay; the depth is in the line and in what you go for.
- **Never nothing to do.** Coins were added to Mario Kart 7 to fill empty stretches (same page).
- **Close races, with the help hidden and fading at the end**
  ([Game Developer, on Pure](https://gamedeveloper.com/design/the-pure-advantage-advanced-racing-game-ai)).
- **Sound tells the story of the race**
  ([Iwata Asks](https://www.nintendo.com/en-gb/Iwata-Asks/Iwata-Asks-Mario-Kart-7/Vol-2-In-house-Staff/4-The-Go-go-Track/4-The-Go-go-Track-231113.html)).
- **The place changes the driving.** Micro Machines made rulers into bridges
  ([Time Extension](https://www.timeextension.com/features/the-making-of-micro-machines-the-best-racer-on-the-nes)).
  A review of the Nigerian game Lagos Run warned of "an endless runner in a danfo costume"
  ([TechNext](https://technext24.com/reviews/lagos-run-danfo-game-review-nigeria/)). Accra must be in the race, not only beside it.

### Order of work

| # | Step | What the player gets | Done when |
|---|---|---|---|
| A | Solid (done, above) | Every hit, boost and finish is felt | The owner says it feels solid |
| B | **A reason to race again** | Your best run drives beside you as a faint van. Win, and "Faster rivals" opens | A player who wins easily still presses Race again |
| C | **Accra in the race** | Six waters a lap, and two new things to go for: kelewele (short and fierce) and sobolo (long and smooth). A tro-tro pulls in to load, with brake lights and the mate's arm as warning. A handcart at Makola. Potholes in the red earth, always in the same places. Leaves on the road before a broken-down lorry | No more than 3 seconds without a choice; each thing seen in time by a new player |
| D | **The mate** | Leans out on the right, circles a finger at the start for Circle, points into the next bend, calls the last lap, dances when you win | A Ghanaian player smiles without being told why |
| E | **The track changes each lap** | Lap 2 a market lane opens as a shorter, tighter way. Lap 3 the festival crowd fills the straight | The last lap feels different from the first |
| F | **The place** | Nkrumah Circle's monument and fountain, phone stalls, open drains marked with a tyre and stick, mechanics at work, dust behind vans on red earth, people who wave, warmer light | Someone from Accra names each stretch from a still |
| G | **Sound by people** | The mate's voice, market and crowd recordings, one commissioned highlife tune that lifts on the last lap | Nothing in it is made by a computer except the van's own noises |
| H | **More from one track** | Evening, rain as a look, the other way round, a race of the day, pass the phone | |
| I | Release | §4, stages 4 to 7 | |

Nearby play comes after that; it is the most work. A second track comes last.

Rules for everything above:
- It is seen on the road before it happens, and it works every time. No hidden boosts, no new button.
- Nobody is ever hurt. People stay on the pavement and cannot be hit; animals always get away. Ghana counted
  2,949 road deaths in 2025 ([Graphic](https://www.graphic.com.gh/news/general-news/road-crashes-killed-2-949-in-ghana-in-2025-the-highest-in-35-years-road-safety-authority.html)).
- Sellers are adults. No jokes about religion, ethnic groups, the Kantamanto fire or stadium disasters. No
  party colours. No fantasy coffins in a crash game.

### True to the road: found, and still open
- Kerbs round the interchange were repainted
  ([MyJoyOnline](https://www.myjoyonline.com/ama-kerb-and-median-repainting-gathers-momentum-across-accra/)); red and
  white comes from one outlet. **Owner to confirm.**
- Taxi wings "a shade of yellow"
  ([Graphic](https://www.graphic.com.gh/features/opinion/uber-branding-saga-why-ghana-mot-and-gprtu-got-it-wrong.html)). The
  rules changed in 2026; not checked. **Owner to confirm.**
- Hand signals: a circling finger for Circle; the mate leans out on the right
  ([Columbia](https://news.climate.columbia.edu/2010/09/29/report-from-the-field-the-tro-tro-an-essential-mode-of-transport-in-accra-ghana/)).
- Statue at Circle, and a fountain that was dry in September 2026
  ([MyJoyOnline](https://www.myjoyonline.com/is-nkrumahs-glory-fading-nkrumahs-iconic-fountain-at-circle-runs-dry/)).
- Uncovered drains marked with tyres, sticks and stones
  ([Graphic](https://www.graphic.com.gh/features/features/where-are-the-drain-covers-on-our-roads.html)).
- No source found: the colour of direction signs, the mate's exact calls, bunting or arches at a festival.

### Needs somebody's permission first
- **Folklore.** Ghana's National Folklore Board says commercial use of folklore needs its permission
  ([GNA](https://gna.org.gh/2023/07/seek-permission-before-using-folklore-expressions-for-commercial-purposes-folklore-board/)),
  and a headline names Adinkra. It is unclear how this reaches an app sold from abroad. So: no
  Adinkra, Kente designs, kpanlogo or other traditional rhythm in this game. Lelu Oware and Lelu Ludo drop theirs on this branch too.
- **Por por**, the horn music of Accra's drivers
  ([Smithsonian notes](https://folkways-media.si.edu/docs/folkways/artwork/SFW40541.pdf)): mostly played at drivers'
  funerals. Ask the La group before using it. The horns in the game now are ordinary horns.
- Ga and Twi speakers check every word that is spoken or written.

### Could it move to Unity later?
**Yes, it is possible; it is not worth it now.** Checked 2027-01-01, nothing installed.
- Unity 6.7 LTS builds for iOS 16 and later
  ([requirements](https://docs.unity.com/en-us/engine/6000.7/manual/get-started/install-and-upgrade/getting-started-installing-unity/system-requirements)).
  Not confirmed: that it works with our Xcode.
- Unity Personal is free below $200,000 in twelve months; Pro is $210 a month
  ([pricing](https://unity.com/products/pricing-updates)).
- The rules (about 400 lines), the numbers, models and figures would carry over. The city drawing, menus, race
  screen and app tests would be written again.
- It pays off if Android or consoles become a real goal, or if RealityKit cannot do something we need. Compare
  Godot then too.
- Use a personal Mac, and check the employer's rules on software and ownership first. Cloud builds do not
  replace the editor.
- Keep the door open cheaply: the engine stays free of Apple code; shared test vectors for TroTro and the
  course in a data file, which an Android version needs anyway; originals kept of every model.
