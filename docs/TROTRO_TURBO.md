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
