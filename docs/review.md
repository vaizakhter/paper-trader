# Branches, review and CI

For builders, reviewers and verifiers. Read `CLAUDE.md` first.

Agents do everything between an approved spec and a finished feature. The owner decides what the app does. The lead agent, which starts the builders and reviewers and builds nothing itself, merges their work.

```
main                       openspec/changes/<feature>/     approved, not built yet
 └─ feature/<feature>
      ├─ part/<feature>/01-...   small pull request -> CI -> reviewer -> merged by itself
      ├─ part/<feature>/02-...   the same
      ├─ verifier checks the whole feature and writes proof/<feature>.md
      ├─ the spec moves to openspec/specs/ and openspec/changes/archive/
      └─ pull request to main    merged by the lead agent after the proof
```

**Small pull requests**

| ID | Rule |
|---|---|
| R-1 | A part changes at most 600 lines of app code. 200 to 400 is better. Tests, generated files and saved test data are not counted, but tests may cover only that part. CI refuses more than 600. |
| R-2 | Each part works alone: it builds, its tests pass, and nothing in the app is broken after merging it. Split by behaviour, such as "age of a price" and then "reconnecting", never "code" and then "tests". The list of parts is in the feature's `tasks.md`. |
| R-3 | For risky parts (V-2), the test writer's tests are the first commits on the part's branch, written against the names in the feature's `design.md`. Their titles start with "Tests: ". CI fails if the builder changes those files. |
| R-4 | The builder's pull request says: which requirement IDs, what changed and why, how it works in simple words, what could go wrong, what was not tested, and the real test output. |
| R-5 | The reviewer is a new session. It reads the change against the spec first and writes down what the code does. Only then does it read the explanation. If the two differ, that is a finding. |
| R-6 | A finding names the file and line, the requirement or rule ID, and a real case that goes wrong. Findings that break the spec, lose data, or break K-1 to K-17 block the merge. Taste does not. |
| R-7 | The verdict is Approve or Changes needed, and it belongs to one commit. The reviewer writes it on the pull request, then sets the check `agent-review` on that commit. Any new commit needs CI and review again. It merges only when CI and `agent-review` are both green and the lead agent's Full gate passed. |
| R-8 | After two rounds of Changes needed on the same point, that feature stops (V-14). |

**The reviewer checks, in this order:** every ID in the pull request is really built; nothing extra is built; wrong input, failure, cancel and two things at once; money and saved data; the tests would fail if the code were wrong (break about five lines and see); code rules; names and size.

**A part with only screens (not named in V-2) gets a short review:** read the change against the spec, look at every picture, use the app once, and break about three lines.

**Known weakness:** all agents use the owner's GitHub account, so GitHub cannot stop a builder from setting `agent-review` itself. Therefore:
- Only a reviewer session may set it. A builder that does has broken the rules, and its pull request is reviewed again.
- The written review must be there, with the session's name, the commit and the line it broke on purpose (see the reviewer's list above).
- The verifier checks this for every small pull request of the feature. A missing or empty review is a Fail.

**Screenshots: who decides they are right**

| Where | Who decides | How |
|---|---|---|
| Small pull request | The reviewer, an AI agent | Compares each new or changed picture with the spec and `design/` |
| Finished feature | The verifier, an AI agent | Takes every picture again and checks it without seeing the reviewer's answers |
| Pull request to `main` | The lead agent | Sees every picture of the feature, and merges only if they are right. The owner can look at any time |

| ID | Rule |
|---|---|
| R-15 | For each picture, the AI writes what it sees: the words, the numbers, the colours, what is on or off, and anything cut, overlapping or missing. It compares that with the spec line by line. "Looks good" is not a check. If it cannot tell, it says Not proven. |
| R-16 | The builder may propose a picture but never approve it. A picture approved by the AI is saved in `screenshots/`, and every later run must match it. |
| R-17 | If a later change alters an approved picture, the test fails. The pull request shows before, after and the difference, and names the requirement that caused the change. With no such requirement, it is a bug. |
| R-18 | Pictures are compared on the same device, iOS and Xcode version, with a fixed clock and example data. More than 0.1% of pixels different is a fail. They are saved at 2 pixels per point to keep the repository small. |
| R-19 | Pictures needed: every state in the debug page's Screens on iPhone 17e, in light and dark, plus the ten main states on every other setup in the T-10 matrix. That is about 450 in all, split over the features. |

**The ten main states:** Home in profit; Home with the price not live; Home when data cannot open; Bitcoin screen with a live chart; Bitcoin screen that could not refresh; Buy ticket with $500 and the number pad open; Confirm buy; Order filled; Order didn’t go through; Order history with one running, one filled and one not filled order.

**CI (GitHub Actions)** runs on Linux only. The checks that need Xcode run on a local Mac, because waiting for GitHub's Macs would slow the work down.

| When | Where | Runs |
|---|---|---|
| Every pull request | GitHub, Linux | Fast gate, R-1, R-3, protected files. To `main` also R-10 |
| Small pull request | Local Mac | `tools/full.sh`, by the lead agent on the commit under review |
| Finished feature | Local Mac | `tools/full.sh --all-builds`, by the verifier on the commit it proves |

The builder runs the Fast gate and the tests of its own part. Its run of the Full gate never counts. The lead agent builds nothing itself, so it runs the Full gate, writes the real output on the pull request, and merges only if it passed on that commit.

| ID | Rule |
|---|---|
| R-9 | A part may not change `.github/`, the gates, or any spec. Only the first setup feature and the owner may. Otherwise an agent could pass by weakening the checks. |
| R-10 | The proof file's commit is the last commit that changed code. After it, only `proof/`, `screenshots/` and `openspec/` may change. The branch must be up to date with `main`. If `main` brings in new code, the feature is verified again. |
| R-11 | CI never calls the real Binance. It uses the fakes and saved data, so it cannot fail because of the internet. The real checks (LT-10, T-14) run on a local Mac before the feature's proof is written. |
| R-12 | CI holds no secrets, has read-only access to the code, and uses other people's actions only at an exact commit. |
| R-14 | The repository is public and describes only the app: what it does, how to build it and how it was tested. No personal names, email addresses, private links, paths from someone's computer, or background about why it was made. This covers files, commit messages, branch names, pull requests, issues and screenshots. Commits use GitHub's no-reply address. Before every push, a local check compares everything with a private word list kept outside the repository. |
| R-13 | GitHub requires a pull request, green CI and a green `agent-review` on feature branches, and blocks direct pushes there and to `main`. The proof file, its pictures and the move of the spec come in one last small pull request, which may contain nothing else. It is the one exception to R-9. |

**The pull request to `main`** is what the owner reads. It has, in this order:

1. What the feature does, in three sentences, and a short recording of it working.
2. **Every screenshot**, grouped by screen and state, each with its requirement ID and the AI's verdict. New and changed pictures come first, and changed ones show before and after.
3. Count of Pass, Fail and Not proven. Any Fail blocks it, and so does a missing screenshot.
4. **Every edge case:** one row for each state, failure and numbered case in the spec, with what happened and its proof. CI compares this list with the spec, so a missing case blocks the merge.
5. **Real numbers:** tests run, random orders or events run, planted bugs caught out of planted, coverage, and each budget with its measured value and device.
6. What is not proven and why, such as anything that needs a real iPhone.
7. Findings from every review round and how each was fixed.
8. How to try it in five minutes, using Scenarios.

All of it is in the feature branch under `proof/` and `screenshots/`, so the owner can check it without running anything. Item 8 is for trying it anyway.

**When agents must stop.** They never guess, so a question that the spec does not answer still needs the owner. That feature stops and the question goes in `QUESTIONS.md` and in a GitHub issue. Other features that do not depend on it continue. A changed answer goes into the spec on `main` first.
