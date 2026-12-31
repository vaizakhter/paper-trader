# Independent verification

For verifiers. Read `CLAUDE.md` first.

The agent that builds something never decides that it is correct. A separate agent checks it against the spec in OpenSpec.

| Role | Gets | Does | Must not |
|---|---|---|---|
| Test writer (V-2: money, orders, saved data, live price) | The spec | Writes tests before the code exists | See the code |
| Builder | The spec and those tests | Writes the code and its other tests | Change the test writer's tests, or mark its own work as verified |
| Reviewer (every small pull request) | The spec, the code change and the builder's explanation | Approves it or asks for changes (R-1 to R-8) | Edit the code, or review its own work |
| Verifier (every finished feature) | The spec and the commit, in a new session | Tries to prove that the work is wrong | Read the builder's report or chat before giving its verdicts, edit code or tests, or accept "it should work" |
| The owner | The proof file and the app | Tries it, answers questions, accepts it | |

**The verifier, for each finished feature:**

1. List every requirement ID and state the feature covers, from the spec and not from the builder's list.
2. Start from a fresh copy of the commit. Run the tests itself. Never reuse the builder's output.
3. For each ID, read the code and the test. Ask: "Could this test pass while the requirement is broken?"
4. Use the app as in V-7, including failures from Scenarios.
5. Try at least three things the tests do not cover, chosen to break this feature.
6. In a throwaway copy, plant one bug of its own in each risky rule. A test must fail.
7. Look for anything built that the spec does not ask for.
8. Write the proof file.

**Proof file:** `proof/<feature>.md`, with its screenshots beside it. It starts with the line `Commit: <40 characters>`, then the date, device and iOS version. Then one row per ID:

| ID | Verdict | Proof |
|---|---|---|
| M-5 (example) | Pass | Test name, the command and its real output, `code file:line`, and the planted bug that made the test fail |
| F-51 (example) | Fail | Steps to repeat it, what the spec says, what happened, screenshot |
| N-9 (example) | Not proven | Why, and what is needed, such as a real iPhone |

| ID | Rule |
|---|---|
| V-11 | There are only three verdicts: Pass, Fail and Not proven. Without proof that someone else can repeat, the verdict is Not proven. Never use "mostly" or "looks good". |
| V-12 | Screen rules need a screenshot, logic rules a test output, saved data the rows read from the database, and speed and memory the measured numbers. Reading the code is never proof by itself. |
| V-13 | A feature is verified only when every ID is Pass. A Not proven ID may wait only if its test runs before release. It stays on the list and blocks release. |
| V-14 | After a Fail, the builder fixes it and a new verifier session checks that feature again in full. After two failed rounds on the same ID, stop and ask the owner, because the spec may be unclear. |
| V-15 | Proof belongs to one commit. If later code changes a part, features using that part are verified again. Before release, everything is verified on the final commit. |
| V-16 | If the verifier and builder read a rule differently, neither wins. It goes to `QUESTIONS.md`, and the owner decides. |
| V-17 | Test the verifier too, twice, each time with a copy that has five hidden bugs. Before its first use, hide them in the parts that exist by then, such as the saved row, the three builds and the rule checks. Before release, hide one each in money, orders, live price, saved data and a screen. It is not told that they exist. If it misses any, improve its steps and repeat with new bugs before trusting its verdicts. |

A separate agent can share the same blind spots, so its Pass does not replace the outside check (T-20), Binance's official data (CT-2) or the owner.

## Done means

- Every B, L, C, F, M, N and X item has a passing test.
- All three gates pass on the release commit.
- Every ID is Pass in a proof file for the release commit, written by a verifier that caught all five hidden bugs (V-17).
- The owner has tried every feature (V-8).
- The code follows K-1 to K-17.
- Any missed budget is written in the README with its measured value.
- The owner understands every file.
- M-1 to M-11 hold after every order, failure, crash and restart. Breaking any of them blocks release.
