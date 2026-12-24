# Hebrew strings for native-reader review

Swing lays out these strings by the Unicode bidirectional algorithm. Each one starts or ends with a symbol (an icon, arrow, bracket or bullet), or mixes Latin text into Hebrew, so a symbol may appear on an unexpected side. Ordinary closing punctuation (`?`, `!`, `:`) is not listed. Automated tests confirm the text is translated, right to left and unclipped; they cannot judge wording or where a symbol reads naturally.

Source: `src/view/HebrewMessages.java`. `{0}` and `{0t}` are placeholders filled at run time; [LRM] is an invisible left-to-right mark that keeps numbers in order. Screens: [hebrew/](hebrew/).

54 strings.

| # | English key | Hebrew | Why listed | Reviewer: OK / fix |
| ---: | --- | --- | --- | --- |
| 1 | Pause [Esc] | השהיה [Esc] | ends with a symbol, mixes Latin text | |
| 2 | Roll [R] | הטלה [R] | ends with a symbol | |
| 3 | ★   VICTORY   ★ | ★   ניצחון   ★ | starts with a symbol, ends with a symbol | |
| 4 | ★ VICTORY ★ | ★ ניצחון ★ | starts with a symbol, ends with a symbol | |
| 5 | Rolling the dice… | מטילים את הקובייה… | ends with a symbol | |
| 6 | ← BACK TO MENU | חזרה לתפריט → | ends with a symbol | |
| 7 | ♙  NUMBER OF PLAYERS (2–4) | ♙  מספר שחקנים ([LRM]2–4[LRM]) | starts with a symbol | |
| 8 | {0} PLAYERS  ✓ | {0} שחקנים  ✓ | ends with a symbol | |
| 9 | EASY  ✓ | קל  ✓ | ends with a symbol | |
| 10 | MEDIUM  ✓ | בינוני  ✓ | ends with a symbol | |
| 11 | HARD  ✓ | קשה  ✓ | ends with a symbol | |
| 12 | PROCEED TO FIRST PLAYER ROLL   → | להגרלת השחקן הראשון  ← | ends with a symbol | |
| 13 | ★ Safe squares      ? Questions      ◈ Surprises | ★ משבצות מוגנות     ? שאלות     ◈ הפתעות | starts with a symbol | |
| 14 | START GAME  → | התחלת משחק ← | ends with a symbol | |
| 15 | ★  {0} STARTS!  ★ | ★  {0} מתחיל!  ★ | starts with a symbol, ends with a symbol | |
| 16 | ROLL DICE  ⚄ | ⚄ הטלת קובייה | starts with a symbol | |
| 17 | ⌂  MENU | ⌂ תפריט | starts with a symbol | |
| 18 | Pause (Esc) | השהיה (Esc) | mixes Latin text | |
| 19 | Accessibility settings (Alt+A) | הגדרות נגישות (Alt+A) | mixes Latin text | |
| 20 | ♿  ACCESSIBILITY | ♿  נגישות | starts with a symbol | |
| 21 | Close (Esc) | סגירה (Esc) | mixes Latin text | |
| 22 | Player symbols: Red ◆  Green ▲  Blue ●  Yellow ■ | סמלי שחקנים: אדום ◆  ירוק ▲  כחול ●  צהוב ■ | ends with a symbol | |
| 23 | Readable font (Verdana) | גופן קריא (Verdana) | mixes Latin text | |
| 24 | No legal moves. Passing the turn… | אין מהלכים חוקיים. התור עובר… | ends with a symbol | |
| 25 | ▶  CONTINUE | ▶ המשך | starts with a symbol | |
| 26 | ★  GAME COMPLETED!  ★ | ★ המשחק הסתיים! ★ | starts with a symbol, ends with a symbol | |
| 27 | ↺  PLAY AGAIN | ↺ משחק נוסף | starts with a symbol | |
| 28 | ⌂  MAIN MENU | ⌂ תפריט ראשי | starts with a symbol | |
| 29 | ✦  SURPRISE SQUARE  ✦ | ✦ משבצת הפתעה ✦ | starts with a symbol, ends with a symbol | |
| 30 | APPLY SURPRISE EFFECT  → | החלת ההפתעה ← | ends with a symbol | |
| 31 | ?  QUESTION CHALLENGE | ? אתגר שאלה | starts with a symbol | |
| 32 | ✓  CORRECT!  MOVE {0} SQUARES FORWARD | ✓ תשובה נכונה! התקדמות של {0} משבצות | starts with a symbol | |
| 33 | ✕  INCORRECT. MOVE {0} SQUARES BACK. | ✕ תשובה שגויה. חזרה של {0} משבצות | starts with a symbol | |
| 34 | APPLY MOVEMENT & CONTINUE  → | ביצוע המהלך והמשך ← | ends with a symbol | |
| 35 | ← BACK | חזרה → | ends with a symbol | |
| 36 | EXPORT CSV ↗ | ייצוא CSV ↗ | ends with a symbol, mixes Latin text | |
| 37 | Export Cheetah Ludo results as CSV | ייצוא תוצאות צ׳יטה לודו לקובץ CSV | mixes Latin text | |
| 38 | Checking {0}... | מתבצעת בדיקה של {0t}… | ends with a symbol | |
| 39 | Creating administrator account… | חשבון המנהל נוצר כעת… | ends with a symbol | |
| 40 | No local administrator account exists. Run the following command in a terminal:\\njava -jar CheetahLudo.jar --setup-admin | לא נמצא חשבון מנהל מקומי. הריצו את הפקודה הבאה במסוף:\\njava -jar CheetahLudo.jar --setup-admin | mixes Latin text | |
| 41 | ← DASHBOARD | חזרה ללוח הניהול → | ends with a symbol | |
| 42 | + NEW QUESTION | + שאלה חדשה | starts with a symbol | |
| 43 | ★  CLASSIC DESKTOP EDITION  ★ | ★ גרסת מחשב קלאסית ★ | starts with a symbol, ends with a symbol | |
| 44 | Roll 6 to bring a piece out of its castle. A six grants an extra roll, but three consecutive sixes end the turn.\\n\\nClick one highlighted piece to move. You need an exact roll to reach Home.\\n\\nMedium: regular die × (boost − 1). Hard: regular die × (UltraBoost − 1).\\n\\nProtected star squares prevent captures. Double blocks stop opponent pieces from passing.\\n\\nQuestion squares ask a question and move you forward/backward. Surprise squares have random effects.\\n\\nEach human turn has 30 seconds (the line around your card). If time runs out before you roll, your turn is skipped, except that a required surprise UltraBoost roll happens automatically. If time runs out after you roll and a legal move is available, the game makes one for you. If there is no legal move, the game skips the move and gives you any extra roll you earned.\\n\\nWin by getting all four pieces Home. Keyboard: R rolls dice, Esc pauses. | הטילו 6 כדי להוציא כלי מהטירה. 6 מקנה הטלה נוספת, אבל שלושה רצופים מסיימים את התור.\\n\\nבחרו כלי מודגש כדי להזיז אותו. נדרשת תוצאה מדויקת כדי להגיע הביתה.\\n\\nבינוני: תוצאת הקובייה הרגילה כפול (בוסט פחות 1). קשה: תוצאת הקובייה הרגילה כפול (אולטרה־בוסט פחות 1).\\n\\nמשבצות כוכב מגינות מפני לכידה. חסימה כפולה מונעת מכלי היריב לעבור.\\n\\nבמשבצת שאלה, תשובה נכונה מקדמת את הכלי ותשובה שגויה מחזירה אותו לאחור. למשבצות הפתעה השפעות אקראיות.\\n\\nלכל תור של שחקן אנושי יש 30 שניות (הקו סביב הכרטיס שלכם). אם הזמן נגמר לפני שהטלתם, התור מדולג, למעט הטלת אולטרה־בוסט חובה בעקבות הפתעה, שמתבצעת אוטומטית. אם הזמן נגמר אחרי שהטלתם ויש מהלך חוקי, המשחק מבצע עבורכם מהלך חוקי. אם אין מהלך חוקי, המשחק מדלג על המהלך ומאפשר לכם לבצע כל הטלה נוספת שקיבלתם.\\n\\nמנצחים כשכל ארבעת הכלים מגיעים הביתה. במקלדת: R להטלה, Esc להשהיה. | mixes Latin text | |
| 45 | ★ STARTS FIRST ★ | ★ מתחיל ראשון ★ | starts with a symbol, ends with a symbol | |
| 46 | ROLLING... | מטיל קובייה… | ends with a symbol | |
| 47 | Change recorded. Excel update pending. Close the workbook and reopen the question bank. Do not submit the change again. | השינוי נרשם. עדכון קובץ Excel ממתין להשלמה. סגרו את הקובץ ופתחו מחדש את מאגר השאלות. אין לשלוח את השינוי שוב. | mixes Latin text | |
| 48 | ■ Successful attempts | ■ ניסיונות מוצלחים | starts with a symbol | |
| 49 | ■ Failed attempts | ■ ניסיונות כושלים | starts with a symbol | |
| 50 | Enter dates in YYYY-MM-DD format. | הזינו תאריכים בפורמט YYYY-MM-DD. | mixes Latin text | |
| 51 | AI is thinking… | המחשב חושב… | ends with a symbol | |
| 52 | Analyzing question offline… | השאלה נבדקת במחשב המקומי… | ends with a symbol | |
| 53 | SQLite is unavailable. The game is using the local Excel question bank. Question changes will be saved only in Excel. Check the SQLite installation before editing. | מסד הנתונים SQLite אינו זמין. המשחק משתמש במאגר השאלות המקומי בקובץ Excel. שינויים בשאלות יישמרו בקובץ Excel בלבד. לפני עריכה, מומלץ לבדוק את התקנת SQLite. | mixes Latin text | |
| 54 | The question workbook was recovered from its authenticated backup.\\n\\nSQLite is unavailable. The game is using the local Excel question bank. Question changes will be saved only in Excel. Check the SQLite installation before editing. | חוברת השאלות שוחזרה מהגיבוי המאומת שלה.\\n\\nמסד הנתונים SQLite אינו זמין. המשחק משתמש במאגר השאלות המקומי בקובץ Excel. שינויים בשאלות יישמרו בקובץ Excel בלבד. לפני עריכה, מומלץ לבדוק את התקנת SQLite. | mixes Latin text | |
