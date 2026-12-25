# Cheetah local match controls

## Starting the next match

After Regular Ludo or a cooperative Cheetah game, choose **Rematch** to keep the starting roster, colors, human and computer assignments, difficulty and mode. The normal first-player roll still determines who starts. Close that roll to stay on the results screen. Choose **Play Again** to edit the next setup, including waiting players.

A rematch uses fresh pieces, dice, board generation, question rotation, clock, effects, AI scheduling and replay recording. Temporary substitutes end with the previous match. A new draw can coincidentally produce the same board or question. Regular results and replays remain in history. If saving fails, use the existing retry prompt before moving on. A rematch does not recover a result whose save was declined. Cooperative Cheetah games still do not create regular history records.

In **Ludo 13**, use the victory screen's rematch control to replay with the same team names, colors, membership and current controller choices. Restarting an unfinished team match still asks for confirmation and leaves the previous save under Resume. Each new team match has its own identity and question rotation.

## Hiding the answer indicator

In **Game Setup**, enable **Privacy mode** under the board preview. Ludo 13 also offers the option in Game settings. The preference starts off and is stored with the local appearance settings. Set it before opening the question.

Choose an answer with the mouse or keyboard. The four indicators look alike. A message acknowledges the selection without naming it. Change the selection as often as necessary and use **Check Answer** to confirm. The existing feedback, explanation and movement rules then apply. The game still records the confirmed answer for its normal purposes.

This is visual concealment on a shared display. A person watching the pointer, finger, keyboard or focus movement may infer a choice. Assistive technology can announce the selected answer. Use headphones for spoken feedback. The setting does not hide recorded answers in replay or protect the screen from observers.

## Waiting players

1. Open **Waiting players** in setup, or pause a match and open the waiting list. During play the list only manages future participants.
2. Enter a name and press **Add player** or Enter. Names must fit the existing 24-character limit. Empty names, control characters and duplicates of seated or waiting players are rejected.
3. Select a waiting player. **Move up** and **Move down** change priority. **Remove** takes the selected name out of the list.
4. In setup, select a destination seat and press **Use seat**. Confirm the replacement. This edits the draft and changes that seat to human control. For Regular Ludo choose the player count first. Ludo 13 keeps its four seats and team assignments.
5. Return to setup, review names, colors and controllers, then start. The game asks for confirmation when the roster contains waiting names, including names typed manually. Only those names leave the queue on successful startup. For Ludo 13 that happens after the opening save succeeds.

The list belongs to the current game window. Closing the application clears it. Canceling setup or the opening roll keeps the waiting list. Draft seat changes can remain in the setup form. Removing a waiting name does not undo a previously edited draft seat. Rematch never promotes someone automatically. Existing step-away, return and idle controls are independent.

## Maintenance

* `GameController` retains the immutable setup and validates terminal-session identity. Both regular start paths call the same initialization code. `GameFrame` owns one `PlayerQueue` and the result controls.
* `SetupPage` and `D13MatchSetup` use the same `PlayerQueuePanel`. The queue model owns validation and ordering. `D13Mode` continues to use the existing asynchronous checkpoint transaction.
* `QuestionDialog` changes radio icons while keeping the original selection model. `FamilySettings` uses the existing preferences mechanism. `HebrewMessages` supplies translations.
* The review scope has no schema migration, new runtime dependency or separate queue file. See [verification evidence](BONUS_VERIFICATION.md) for the tested cases and gaps.
