# Lelu TroTro

A simple, fun race through Accra in tro-tro number 23. iPhone, iOS 18 or later. Bundle id
`com.richardforjoe.lelutrotro`. Plan and status: [docs/TROTRO_TURBO.md](../../../docs/TROTRO_TURBO.md).

```bash
make open APP=lelu-trotro
make test APP=lelu-trotro
swift test --package-path ios/packages/RaceEngine     # the course, from the repo root
swift art/make_cutouts.swift                          # redraw the painted figures, from this folder
```

Launch flags: `--race` skips the menu. `--autopilot`, `--laps=1` and `--fast=6` run a race for tests;
`--keep` saves its time and run, to race against. `--light=1` is evening, `2` is rain, `--mirror` swaps left and right. These open the street
without a race: `--at=560` holds still 560 m along the course, `--close=1` with it looks at the
pavement, `--measure=60` prints the frame rate after a minute.
