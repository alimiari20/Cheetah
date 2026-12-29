package view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import model.CheetahHunt;
import model.D13Game;
import model.Difficulty;
import model.PlayerColor;

/** What the rules map tells about the two modes: short texts, and small scenes that show each rule on the board. */
final class RulesMap {
    /** A hero in its castle; every other place is a square of red's path, whatever the colour of the hero. */
    static final int CASTLE = -1;
    /** The end of the path. */
    static final int HOME = 56;

    /** One figure of a scene and where it stands picture by picture. The cheetah has no colour. */
    record Actor(PlayerColor color, int number, List<Integer> places) {}

    /** @param kind the squares of the board that belong to it, or null for a side of the die */
    record Topic(String sign, Kind kind, String title, String hebrewTitle, String text, String hebrewText, List<Actor> scene) {
        String heading() { return TeamBoard.t(title, hebrewTitle); }
        String rule() { return TeamBoard.t(text, hebrewText); }
    }

    enum Kind { CASTLE, START, STAR, TRACK, PATH_HOME, HOME, CHEETAH }

    private RulesMap() {}

    private static final PlayerColor RED = PlayerColor.RED, GREEN = PlayerColor.GREEN, YELLOW = PlayerColor.YELLOW;

    private static Actor hero(PlayerColor color, int number, Integer... places) { return new Actor(color, number, List.of(places)); }
    private static Actor cheetah(Integer... places) { return new Actor(null, 0, List.of(places)); }
    private static Actor walk(PlayerColor color, int number, int from, int to) {
        int way = to < from ? -1 : 1;
        return new Actor(color, number, IntStream.rangeClosed(0, Math.abs(to - from)).mapToObj(i -> from + way * i).toList());
    }
    /** All figures of a scene move together; one that has arrived waits for the others. */
    private static List<Actor> scene(Actor... actors) {
        int length = Arrays.stream(actors).mapToInt(actor -> actor.places().size()).max().orElse(1);
        return Arrays.stream(actors).map(actor -> {
            var places = new ArrayList<>(actor.places());
            while (places.size() < length) places.add(places.get(places.size() - 1));
            return new Actor(actor.color(), actor.number(), List.copyOf(places));
        }).toList();
    }

    static List<Topic> jackaroo() {
        var topics = new ArrayList<>(List.of(
            new Topic("", Kind.CASTLE, "Castle", "טירה",
                "Your four heroes wait here. A hero leaves the castle with A, 6 or K.\n\nA captured hero comes back here and starts again.",
                "כאן מחכים ארבעת הגיבורים שלכם. גיבור יוצא מהטירה עם A,‏ 6 או K.\n\nגיבור שנתפס חוזר לכאן ומתחיל מחדש.",
                scene(hero(RED, 0, CASTLE, CASTLE, 0, 1, 2), hero(RED, 1, CASTLE), hero(RED, 2, CASTLE), hero(RED, 3, CASTLE))),
            new Topic("", Kind.START, "Start square", "משבצת יציאה",
                "A hero that leaves its castle stands here first. Nobody can be captured on a start square.",
                "גיבור שיוצא מהטירה עומד קודם כאן. אי אפשר להיתפס על משבצת יציאה.",
                scene(hero(RED, 0, CASTLE, 0, 0, 0), hero(GREEN, 0, 49, 50, 0, 1))),
            new Topic("", Kind.STAR, "Star", "כוכב",
                "A hero on a star is safe.\n\nThe star also asks an Easy question. A correct answer moves the hero one step forward,"
                    + " a wrong one moves it one step back, when that move is allowed.",
                "גיבור על כוכב מוגן.\n\nהכוכב גם שואל שאלה קלה. תשובה נכונה מקדמת את הגיבור בצעד אחד,"
                    + " ותשובה שגויה מחזירה אותו בצעד אחד, אם המהלך מותר.",
                scene(hero(RED, 0, 6, 7, 8, 8, 8, 9))),
            new Topic("", Kind.TRACK, "Track and captures", "מסלול ותפיסות",
                "Land exactly on an opponent on an ordinary square and it goes back to its castle. Teammates never capture each other.\n\n"
                    + "Two heroes of the other team on one square are a block: nobody of your team can pass.",
                "נוחתים בדיוק על יריב במשבצת רגילה, והוא חוזר לטירה. שותפים לא תופסים זה את זה.\n\n"
                    + "שני גיבורים של הקבוצה השנייה על אותה משבצת הם מחסום: אף אחד מהקבוצה שלכם לא עובר.",
                scene(hero(RED, 0, 3, 4, 5, 6, 6), hero(GREEN, 0, 6, 6, 6, 6, CASTLE))),
            new Topic("", Kind.PATH_HOME, "Path to HOME", "הדרך הביתה",
                "Only heroes of this color walk here, and nobody can capture them.\n\nThe last roll must be exact: a hero cannot go past HOME.",
                "רק גיבורים בצבע הזה הולכים כאן, ואי אפשר לתפוס אותם.\n\nההטלה האחרונה חייבת להיות מדויקת: גיבור לא עובר את הבית.",
                scene(walk(RED, 0, 49, 54))),
            new Topic("", Kind.HOME, "HOME", "הבית",
                "Two teammates win together: bring all eight heroes of your team here.\n\nWhen your own four are Home, you use your turns to help your teammate.",
                "שני שותפים מנצחים יחד: הביאו לכאן את כל שמונת הגיבורים של הקבוצה.\n\nכשארבעת הגיבורים שלכם בבית, אתם עוזרים לשותף בתורות שלכם.",
                scene(walk(RED, 0, 52, HOME)))));
        for (var face : D13Game.Face.values())
            topics.add(new Topic(face.symbol(), null, "The die shows " + face.symbol(), "הקובייה מראה " + face.symbol(),
                    english(face), hebrew(face), scene(face)));
        return List.copyOf(topics);
    }

    private static List<Actor> scene(D13Game.Face face) {
        return switch (face) {
            case A, SIX -> scene(hero(RED, 0, CASTLE, CASTLE, 0));
            case TWO -> scene(walk(RED, 0, 3, 5));
            case THREE -> scene(walk(RED, 0, 3, 6));
            case FOUR -> scene(walk(RED, 0, 14, 10));
            case FIVE -> scene(hero(RED, 0, 12), walk(GREEN, 0, 2, 7));
            case SEVEN -> scene(walk(RED, 0, 1, 5), walk(YELLOW, 0, 27, 30));
            case EIGHT -> scene(walk(RED, 0, 3, 11));
            case NINE -> scene(walk(RED, 0, 3, 12));
            case TEN -> scene(walk(RED, 0, 1, 11));
            case J -> scene(hero(RED, 0, 3, 3, 16, 16), hero(GREEN, 0, 16, 16, 3, 3));
            case Q -> scene(walk(RED, 0, 3, 15));
            case K -> scene(walk(RED, 0, 2, 15), hero(GREEN, 0, 5, 5, 5, 5, CASTLE), hero(GREEN, 1, 10, 10, 10, 10, 10, 10, 10, 10, 10, CASTLE));
        };
    }

    private static String english(D13Game.Face face) {
        return switch (face) {
            case A -> "Bring a hero out of its castle, or move one hero 1 or 11 steps.";
            case FOUR -> "Move one hero 4 steps back. Useful to get away, or to capture somebody behind you.";
            case FIVE -> "Move one hero 5 steps. It may be yours, your teammate's, or even an opponent without protection.";
            case SIX -> "Bring a hero out or move 6 steps, and roll again.\n\nThe third 6 in a row is canceled and your turn ends.";
            case SEVEN -> "Move one hero 7 steps, or share the 7 steps between two heroes of your team, for example 4 and 3.";
            case TEN -> "Move one hero 10 steps, or let the next opponent miss a turn.";
            case J -> "Two heroes swap places. Both must stand on the track without protection.";
            case Q -> "Move one hero 12 steps.";
            case K -> "Bring a hero out, or move 13 steps. The King sends every unprotected opponent on its way back to the castle, not only the one where it lands.";
            default -> "Move one hero " + face.symbol() + " steps.";
        };
    }

    private static String hebrew(D13Game.Face face) {
        return switch (face) {
            case A -> "מוציאים גיבור מהטירה, או מתקדמים צעד אחד או 11 צעדים.";
            case FOUR -> "גיבור אחד חוזר 4 צעדים לאחור. טוב כדי לברוח, או לתפוס מישהו שמאחור.";
            case FIVE -> "מזיזים גיבור אחד 5 צעדים. הוא יכול להיות שלכם, של השותף, או אפילו יריב לא מוגן.";
            case SIX -> "מוציאים גיבור או מתקדמים 6 צעדים, ומטילים שוב.\n\nה־6 השלישי ברצף מבוטל והתור נגמר.";
            case SEVEN -> "גיבור אחד מתקדם 7 צעדים, או שמחלקים את 7 הצעדים בין שני גיבורים מהקבוצה, למשל 4 ו־3.";
            case TEN -> "גיבור אחד מתקדם 10 צעדים, או שהיריב הבא מפסיד תור.";
            case J -> "שני גיבורים מחליפים מקום. שניהם צריכים לעמוד על המסלול בלי הגנה.";
            case Q -> "גיבור אחד מתקדם 12 צעדים.";
            case K -> "מוציאים גיבור, או מתקדמים 13 צעדים. המלך מחזיר לטירה כל יריב לא מוגן שבדרך, ולא רק את זה שעליו נוחתים.";
            default -> "גיבור אחד מתקדם " + face.symbol() + " צעדים.";
        };
    }

    static List<Topic> cheetah() {
        int easy = CheetahHunt.lives(Difficulty.EASY), medium = CheetahHunt.lives(Difficulty.MEDIUM), hard = CheetahHunt.lives(Difficulty.HARD);
        return List.of(
            new Topic("", Kind.CHEETAH, "The cheetah", "הצ׳יטה",
                "Everyone is one team, and the computer plays the cheetah. It runs once after every round: up to 2 squares, on the Hard board up to 4.\n\n"
                    + "The orange square shows where it will go, so everybody has a turn to get away.",
                "כולם קבוצה אחת, והמחשב משחק את הצ׳יטה. היא רצה פעם אחת בסוף כל סבב: עד 2 משבצות, ובלוח הקשה עד 4.\n\n"
                    + "המשבצת הכתומה מראה לאן היא תרוץ, כך שלכולם יש תור לברוח.",
                scene(cheetah(14, 14, 15, 16, 16), hero(RED, 0, 16, 18, 18, 18, 18))),
            new Topic("", Kind.TRACK, "How it catches", "איך היא תופסת",
                "A hero that stands alone on an ordinary square is caught when the cheetah ends its run there. It goes back to its castle, and the team loses one heart.",
                "גיבור שעומד לבד על משבצת רגילה נתפס כשהצ׳יטה מסיימת שם את הריצה. הוא חוזר לטירה, והקבוצה מאבדת לב אחד.",
                scene(cheetah(14, 14, 15, 16, 16), hero(RED, 0, 16, 16, 16, 16, CASTLE))),
            new Topic("", Kind.STAR, "Safe squares", "משבצות מוגנות",
                "On a star, a start square or a surprise square, and on your path to HOME, the cheetah cannot catch you.",
                "על כוכב, על משבצת יציאה, על משבצת הפתעה ובדרך הביתה הצ׳יטה לא יכולה לתפוס אתכם.",
                scene(cheetah(10, 10, 9, 9, 9), hero(RED, 0, 8))),
            new Topic("", null, "Stay together", "נשארים ביחד",
                "Two heroes on one square protect each other, also when they belong to two players. Teammates never capture each other here.",
                "שני גיבורים על אותה משבצת מגינים זה על זה, גם אם הם של שני שחקנים. כאן שותפים לא תופסים זה את זה.",
                scene(cheetah(14, 14, 14, 15, 15), hero(RED, 0, 16), hero(GREEN, 1, 15, 16, 16, 16, 16))),
            new Topic("", null, "Careful!", "זהירות!",
                "A frame warns you on your turn. Yellow: the cheetah is close enough to reach this hero. Red: it will run exactly there.\n\nMove that hero, or bring a friend to it.",
                "מסגרת מזהירה אתכם בתור שלכם. צהוב: הצ׳יטה קרובה מספיק כדי להגיע לגיבור. אדום: היא תרוץ בדיוק לשם.\n\nהזיזו את הגיבור, או הביאו אליו חבר.",
                scene(cheetah(14), hero(RED, 0, 16, 16, 17, 18, 19, 20))),
            new Topic("", null, "Hearts", "לבבות",
                "The whole team shares the hearts: " + easy + " on Easy, " + medium + " on Medium and " + hard + " on Hard. Every caught hero costs one. With no heart left, the cheetah wins.",
                "לכל הקבוצה יש לבבות משותפים: " + easy + " בלוח הקל, " + medium + " בבינוני ו־" + hard + " בקשה. כל גיבור שנתפס עולה לב אחד. כשלא נשאר לב, הצ׳יטה מנצחת.",
                scene(cheetah(3, 4, 5, 5, 5), hero(GREEN, 0, 5, 5, 5, CASTLE, CASTLE))),
            new Topic("", null, "Push it back", "דוחפים אותה אחורה",
                "On the Medium and Hard boards, the surprise “opponent backward” sends the cheetah 1 to 3 squares back the way it came. It catches nobody on the way.",
                "בלוח הבינוני ובלוח הקשה, ההפתעה ״יריב אחורה״ מחזירה את הצ׳יטה 1 עד 3 משבצות בדרך שבה באה. היא לא תופסת אף אחד בדרך.",
                scene(cheetah(17, 17, 16, 15, 14))),
            new Topic("", Kind.HOME, "Win together", "מנצחים ביחד",
                "The team wins when all the heroes of all the players are HOME. The last roll must be exact.",
                "הקבוצה מנצחת כשכל הגיבורים של כל השחקנים בבית. ההטלה האחרונה חייבת להיות מדויקת.",
                scene(walk(RED, 0, 52, HOME))),
            new Topic("", Kind.CASTLE, "Castle", "טירה",
                "A caught hero waits here until its player rolls a 6. The cheetah never enters a castle.",
                "גיבור שנתפס מחכה כאן עד שהשחקן שלו מטיל 6. הצ׳יטה אף פעם לא נכנסת לטירה.",
                scene(hero(RED, 0, CASTLE, CASTLE, 0), hero(RED, 1, CASTLE), hero(RED, 2, CASTLE), hero(RED, 3, CASTLE))),
            new Topic("", Kind.START, "Start square", "משבצת יציאה",
                "A hero leaves its castle here, and the cheetah cannot catch it on this square.",
                "כאן יוצאים מהטירה, והצ׳יטה לא יכולה לתפוס גיבור על המשבצת הזאת.",
                scene(hero(RED, 0, CASTLE, 0, 0, 0), cheetah(3, 2, 1, 1))),
            new Topic("", Kind.PATH_HOME, "Path to HOME", "הדרך הביתה",
                "Only heroes of this color walk here. The cheetah stays outside.",
                "רק גיבורים בצבע הזה הולכים כאן. הצ׳יטה נשארת בחוץ.",
                scene(walk(RED, 0, 49, 54), cheetah(47, 48, 49))));
    }
}
