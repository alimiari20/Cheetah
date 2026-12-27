# Player replacement (bonus)

One feature in three parts: the AI plays for a human who leaves, the game notices a silent player, and a player who
comes back reads what happened. The rules of the game do not change: the AI plays through the same `GameEngine`
actions as a human, with the same pieces, dice, question and turn. There is nothing to set up before the match:
every choice is made in the game, when it is needed.

## For the players

| Situation | What happens |
|---|---|
| A player leaves | They press **SWAP** on their player card, or **Game > Players** (Ctrl+P), and choose who plays: see below. It works in every phase: before the roll, after it and during an opponent choice. The game stands still while they choose. |
| A player wants help with a question | **LET AI ANSWER** buys one answer with paws of the Cheetah Shop: 3 for an easy, 5 for a medium and 10 for a hard question. The player stays in the game. The bought answer is always right but earns no paws, and the paws are taken only together with the answer. Computers, also substitutes, never spend paws. Not in Ludo 13 and Everyone vs the Cheetah, which have no paws. |
| They come back | **I'M BACK** on the same card gives them their pieces in the state the AI left, also in the middle of a turn. |
| A player thinks | Nothing interrupts the 30 seconds of a turn. When they run out, the turn passes as always. |
| A player misses two of their own turns in a row | At their next turn: "Dana, are you still here?" with **I'M HERE, WAIT** and the three levels. Any action of the player starts the count again; **I'M HERE, WAIT** also gives the full 30 seconds. |
| Nobody answers that | After 15 seconds the Regular level plays, so the match goes on. |
| Nobody touches a question | After 60 seconds a line in the question asks, and 30 seconds later the AI answers, because questions have no time limit. A mouse movement is enough to go on thinking. |
| Everybody is away | The game pauses after three missed turns in a row, or four when four humans play. Then nobody is replaced. |
| The last human leaves | The game pauses. A match always has at least one human at the computer. |
| After coming back | A summary: turns, moves, answers, surprises, pieces lost, pushed back, captured and brought Home. If the AI had no turn yet, it says that nothing changed. |
| The match ends while a player is away | **WHILE YOU WERE AWAY** in the final ranking opens the same summary. |

The substitute keeps the name of the player, with the level as a title and a computer face:

| Shown as | Level | How it plays |
|---|---|---|
| Dana · Beginner | Easy AI | Moves at random |
| Dana · Regular | Medium AI | Captures and looks for safe squares |
| Dana · Pro | Hard AI | Also protects the pieces from being captured |

The final ranking, the saved history and the replay show the plain name.

## In the code

| Class | Task |
|---|---|
| `model/AiLevel` | `standIn`: the name with the title; `SUBSTITUTE`: the level when nobody chooses |
| `model/IdleWatch` | Counts silence and says when to ask or take over; no Swing and no clock |
| `model/ReturnSummary` | Reads the summary from the recorded frames, so it agrees with the replay |
| `controller/GameController` | `stepAway`, `comeBack`: changes who decides for a color, and nothing else |
| `view/SubstituteChoice` | The three levels, in the "still here?" card and as a window |
| `view/AwayPrompt`, `SeatButton`, `SeatsDialog`, `ReturnSummaryDialog`, `Activity` | The other screen parts |

`playerControls` is the only authority for who decides, as before. A human who is away has the level of the substitute
there; `awaySince` remembers who is away and since which frame.

Data formats are unchanged. The history CSV has the same columns, and history and replay keep the player as a human.
The automatic checkpoint also keeps the seat as `HUMAN` and names the substitute in its existing `delegated` field.

## Tests

`IdleWatchTest`, `ReturnSummaryTest`, `PlayerReplacementTest` (the production controller, including matches where players
come and go at random) and `AwayPlayerViewTest` (prompt, level choice, buttons, Hebrew texts, bigger text).
