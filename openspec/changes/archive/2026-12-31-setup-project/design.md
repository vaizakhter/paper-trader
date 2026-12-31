# Design

## Context

The repository has specs, `CLAUDE.md`, the rules in `docs/`, lint settings and design pictures, but no code. The versions in `docs/code.md` have not been built together yet.

## Goals / Non-Goals

**Goals:**
- One command each for lint, the Fast gate and the Full gate. CI runs lint and the Fast gate with the same commands. The Full gate runs on a local Mac.
- Debug, Profile and Release builds that differ only as the spec says.

**Non-Goals:**
- Any trading, price or chart code.
- A script for a check that a compiler setting or linter already does.

## Decisions

1. **The first pull request proves the versions.** It saves one row with SQLDelight and shows it in SwiftUI through SKIE, with a Ktor client created. If a pair does not fit, stop and ask (K-15).
2. **Small shell scripts, not a build framework.** CI calls the same scripts, so a pass on a computer means the same as in CI. CI has only Linux, so what needs Xcode runs on a local Mac.

| Script | Does |
|---|---|
| `tools/format.sh` | Formats Kotlin with ktlint and Swift with `swift format` |
| `tools/lint.sh` | Runs both linters without changing files, then `tools/rules.sh` |
| `tools/rules.sh` | The searches in T-15 |
| `tools/fast.sh` | Lint, then every Fast gate test |
| `tools/full.sh` | Fast, then the Full gate |
| `tools/pr-check.sh` | R-1 size, R-3 test files, R-9 protected files, R-10 proof commit, R-13 last part, and which branch may go where |

3. **`fakes/` is a separate Kotlin module.** The Debug and Profile apps link a framework that contains it; Release links one that does not. A build flag inside one framework was rejected, because the code would still be in the file.
4. **The debug list is Swift data.** Each state has a name and a function that makes its screen. The screenshot tests read the same list.

## Risks / Trade-offs

- [Versions do not fit together] → Found in the first pull request, before other code exists.
- [GitHub does not show that the app builds] → The reviewer runs `tools/full.sh` itself on the same commit and posts the output, before it approves.
- [The Full gate gets slow] → The 10-minute target is measured on the first real feature. Never drop tests.
