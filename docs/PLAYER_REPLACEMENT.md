# Player replacement (bonus)

One feature in three parts: the AI plays for a human who leaves, the game notices a silent player, and a player who
comes back reads what happened. The rules of the game do not change: the AI plays through the same `GameEngine`
actions as a human, with the same pieces, dice, question and turn.

## For the players

| Situation | What happens |
|---|---|
| A player leaves | They press the computer face on their player card, or **Game > Players** (Ctrl+P). It works in every phase: before the roll, after it, during an opponent choice, and in an open question (**LET AI ANSWER**). |
| They come back | **I'M BACK** gives them their pieces in the state the AI left, also in the middle of a turn. |
| Nobody reacts for 15 seconds | "Are you still here?" with **WAIT** and **LET AI PLAY**. Any game action answers it too. WAIT restarts the 30 second turn time once per turn. |
| Nobody reacts in a question | The same question after 45 seconds, because questions have no time limit. |
| The last human leaves | The game pauses. A match always has at least one human at the computer. |
| After coming back | A summary: turns, moves, answers, surprises, pieces lost, pushed back, captured and brought Home. Nothing happened: no window. |
| The match ends while a player is away | **WHILE YOU WERE AWAY** in the final ranking opens the same summary. |

The players agree before the match, in **IF A PLAYER IS AWAY** on the setup screen:

- **Ask: wait or AI** (default): the question stays until somebody answers. The turn time still applies.
- **AI takes over**: the same question with a countdown of 10 seconds (15 in a question).
- **Always wait**: nobody is asked.
- The level of the substitute: Easy, Medium (default) or Hard AI.

## In the code

| Class | Task |
|---|---|
| `model/AwayRules` | The agreement of the setup screen |
| `model/IdleWatch` | Counts silence and says when to ask or take over; no Swing and no clock |
| `model/ReturnSummary` | Reads the summary from the recorded frames, so it agrees with the replay |
| `controller/GameController` | `stepAway`, `comeBack`: changes who decides for a color, and nothing else |
| `view/AwayPrompt`, `SeatButton`, `SeatsDialog`, `ReturnSummaryDialog`, `Activity` | The screen parts |

`playerControls` is the only authority for who decides, as before. A human who is away has the level of the substitute
there; `awaySince` remembers who is away and since which frame.

Data formats are unchanged. The history CSV has the same columns, and history and replay keep the player as a human.
The automatic checkpoint also keeps the seat as `HUMAN` and names the substitute in its existing `delegated` field.

## Tests

`IdleWatchTest`, `ReturnSummaryTest`, `PlayerReplacementTest` (the production controller, including matches where players
come and go at random) and `AwayPlayerViewTest` (prompt, buttons, setup, Hebrew texts, bigger text).
