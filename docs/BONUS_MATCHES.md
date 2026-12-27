# Cheetah local match controls

## Starting the next match

After Regular Ludo or a cooperative Cheetah game, choose **Rematch** to keep the starting roster, colors, human and computer assignments, difficulty and mode. The normal first-player roll still determines who starts. Close that roll to stay on the results screen. Choose **Play Again** to edit the next setup.

A rematch uses fresh pieces, dice, board generation, question rotation, clock, effects, AI scheduling and replay recording. Temporary substitutes end with the previous match. A new draw can coincidentally produce the same board or question. Regular results and replays remain in history. If saving fails, use the existing retry prompt before moving on. A rematch does not recover a result whose save was declined. Cooperative Cheetah games still do not create regular history records.

In **Ludo 13**, use the victory screen's rematch control to replay with the same team names, colors, membership and current controller choices. Restarting an unfinished team match still asks for confirmation and leaves the previous save under Resume. Each new team match has its own identity and question rotation.

## Hiding the question until the player is ready

There is nothing to switch on. When at least two people play against each other at the same screen, the game covers every question by itself. With one person against computers there is nobody to hide it from, and in **Everyone vs the Cheetah** all players are one team, so the question opens directly.

When a person lands on a question square, the cheetah covers the question and the game asks "{name}, ready to answer?". The others can look away. **Show Question** sends the cheetah away and opens the question, which is then answered as usual. Until then the question and its answers are not in the window at all, so a screen reader cannot find them and Read Aloud stays silent. With reduced motion the cheetah sits still and the question opens at once.

Computer players skip this screen. A player who does not react is asked whether they are still here, and the computer then answers as in every other question. Rules, rewards and saving are unchanged. Recorded answers stay visible in the replay.

## Maintenance

* `GameController` retains the immutable setup and validates terminal-session identity. Both regular start paths call the same initialization code. `GameFrame` owns the result controls.
* `D13Mode` continues to use the existing asynchronous checkpoint transaction.
* `QuestionCurtain` covers the question of `QuestionDialog`; `GameController` and `D13Mode` decide whether somebody else could read it. `HebrewMessages` supplies translations.
* The review scope has no schema migration or new runtime dependency. See [verification evidence](BONUS_VERIFICATION.md) for the tested cases and gaps.
