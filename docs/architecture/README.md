# Architecture model

A picture of the app's design, written as code with [LikeC4](https://likec4.dev). It is drawn from the specs in `openspec/`. If the model and a spec disagree, the spec wins.

## Look at it

You need Node 22.24 or newer. Run this from the root of the repository:

```bash
npx likec4@1.62.0 start docs/architecture
```

Then open the address it prints. LikeC4 only draws the pictures. The app does not use it.

## Files

| File | Holds |
|---|---|
| `spec.c4` | The kinds of boxes and arrows, and their colours |
| `model.c4` | The app, its parts, its data and Binance |
| `states.c4` | The seven state machines and their pictures |
| `views.c4` | The C4 levels, the flows and the three builds |

## Change it

When a spec changes a part, a connection or a state, change the model too. Then check it:

```bash
npx likec4@1.62.0 validate docs/architecture
```

## Left out or assumed

- The state pictures leave out events that change nothing. Some also leave out events that lead to the same state from everywhere, such as going to the background. The description of each picture says which. The tables in the specs have every cell.
- The model puts saved candles in the same database file as the money. The specs do not say this (C-3).
