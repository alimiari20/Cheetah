package view;

import model.PlayerColor;

import java.util.HashMap;
import java.util.Map;

/**
 * Colour-blind mode: every team wears its own sign on the head of its heroes, so the teams can be
 * told apart without their colours: red horns, yellow crown, green feather and blue heart.
 * The sign sits half on the head. The castle always keeps room for it, so a hero has the same size with or without it.
 * The wizard wears it on his hat: horns from the sides, the crown on the brim, the feather at the side, the heart on the tip.
 * Letters are the hero letters (see BoardPanel.heroColor): O outline, L white, T light grey, G gold, R red.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class TeamMarks {
    private TeamMarks() {}

    private static final int WIZARD = 1;

    private static final String[] HORNS = {
        "OO.........OO",
        "OLO.......OLO",
        "OLLO.....OLLO",
        "OTLLO...OLLTO",
        ".OTLLOOOLLTO.",
        "..OOOOOOOOO..",
    };
    /** The wizard's horns grow from the sides of his hat, which stays free in the middle. */
    private static final String[] WIZARD_HORNS = {
        "O...................O",
        "OO.................OO",
        "OLO...............OLO",
        "OTLO.............OLTO",
        ".OTLO...........OLTO.",
        "..OTLO.........OLTO..",
    };
    private static final String[] CROWN = {
        "O....O....O",
        "OGO.OGO.OGO",
        "OGGOGGGOGGO",
        "OGGGGGGGGGO",
        "OGGROGORGGO",
        "OOOOOOOOOOO",
    };
    private static final String[] FEATHER = {
        "......OO",
        ".....OLO",
        "....OLLO",
        "...OLLO.",
        "..OLTO..",
        ".OLO....",
        "OO......",
    };
    private static final String[] HEART = {
        ".OOO.OOO.",
        "OLLLOLLLO",
        "OLLLLLLTO",
        ".OLLLLTO.",
        "..OLLTO..",
        "...OTO...",
        "....O....",
    };

    /** Small signs for the small heroes on small squares. */
    private static final String[] SMALL_HORNS = {
        "O.....O",
        "OO...OO",
        "OLO.OLO",
        ".OOOOO.",
    };
    private static final String[] SMALL_WIZARD_HORNS = {
        "O.........O",
        "OLO.....OLO",
        ".OLO...OLO.",
    };
    private static final String[] SMALL_CROWN = {
        "O..O..O",
        "OGOGOGO",
        "OGGGGGO",
        "OOOOOOO",
    };
    private static final String[] SMALL_FEATHER = {
        "...OO",
        "..OLO",
        ".OLO.",
        ".OLO.",
        "OO...",
    };
    private static final String[] SMALL_HEART = {
        ".OO.OO.",
        "OLLOLLO",
        "OLLLLLO",
        ".OLLLO.",
        "..OLO..",
        "...O...",
    };

    /** Filled 9-pixel-wide icons of the signs for LAST MOVES ('#' is drawn in the team colour). */
    private static final String[] HORNS_ICON = {
        "#.......#", "##.....##", "###...###", ".#######.", "#########", "#########", "##.....##",
    };
    private static final String[] CROWN_ICON = {
        "#...#...#", "##.###.##", "#########", "#########", "#########",
    };
    private static final String[] FEATHER_ICON = {
        ".......##", "......###", ".....###.", "....###..", "...###...", "..###....", ".##......", "#........",
    };
    private static final String[] HEART_ICON = {
        ".##...##.", "####.####", "#########", "#########", ".#######.", "..#####..", "...###...", "....#....",
    };

    /** The icon of a team's sign for LAST MOVES. */
    static String[] icon(PlayerColor team) {
        return switch (team) {
            case RED -> HORNS_ICON;
            case YELLOW -> CROWN_ICON;
            case GREEN -> FEATHER_ICON;
            case BLUE -> HEART_ICON;
        };
    }

    /** The sign of a team, big or small. */
    static String[] mark(PlayerColor team, boolean small) {
        return switch (team) {
            case RED -> small ? SMALL_HORNS : HORNS;
            case YELLOW -> small ? SMALL_CROWN : CROWN;
            case GREEN -> small ? SMALL_FEATHER : FEATHER;
            case BLUE -> small ? SMALL_HEART : HEART;
        };
    }

    /** Name of a team's sign. */
    static String name(PlayerColor team) {
        return switch (team) {
            case RED -> "horns";
            case YELLOW -> "crown";
            case GREEN -> "feather";
            case BLUE -> "heart";
        };
    }

    private record Key(PlayerColor team, int who, boolean small) {}
    private static final Map<Key, String[]> MARKED = new HashMap<>();

    /**
     * The hero art with the team's sign drawn on the head. Rows are added on top when the sign
     * needs room, so the hero's feet keep their row counted from the bottom.
     *
     * @param art    the hero art (big or small)
     * @param who    0 knight, 1 wizard, 2 archer, 3 lancer
     * @param body   column of the hero's body centre
     */
    static String[] withMark(String[] art, int who, int body, boolean small, PlayerColor team) {
        synchronized (MARKED) {
            return MARKED.computeIfAbsent(new Key(team, who, small), key -> stamp(art, who, body, small, team));
        }
    }

    private static String[] stamp(String[] art, int who, int body, boolean small, PlayerColor team) {
        String[] mark = mark(team, small);
        // half on the head and half above it: the sign stays clear but needs little room above the hero
        int bottom = headTop(art, body) + 3, left = body - mark[0].length() / 2;
        if (who == WIZARD && team != PlayerColor.BLUE) {       // on the hat just above the brim (the heart sits on the tip)
            bottom = brim(art) - 1;
            if (team == PlayerColor.RED) {
                mark = small ? SMALL_WIZARD_HORNS : WIZARD_HORNS;
                left = body - mark[0].length() / 2;
            }
            if (team == PlayerColor.GREEN) left = body + 1;    // the feather is tucked in at the side
        }
        int extra = Math.max(0, mark.length - 1 - bottom);
        int width = Math.max(art[0].length(), left + mark[0].length());
        char[][] cells = new char[art.length + extra][width];
        for (char[] row : cells) java.util.Arrays.fill(row, '.');
        for (int row = 0; row < art.length; row++) art[row].getChars(0, art[row].length(), cells[row + extra], 0);
        int top = bottom + extra - (mark.length - 1);
        for (int row = 0; row < mark.length; row++) for (int col = 0; col < mark[row].length(); col++) {
            char ch = mark[row].charAt(col);
            if (ch != '.' && left + col >= 0) cells[top + row][left + col] = ch;
        }
        String[] marked = new String[cells.length];
        for (int row = 0; row < cells.length; row++) marked[row] = new String(cells[row]);
        return marked;
    }

    /** First row of the head: the first row with any pixel near the body centre. */
    private static int headTop(String[] art, int body) {
        for (int row = 0; row < art.length; row++)
            for (int col = Math.max(0, body - 3); col <= body + 3 && col < art[row].length(); col++)
                if (art[row].charAt(col) != '.') return row;
        return 0;
    }

    /** The wizard's hat brim: the first row made only of outline that is wider than the hat above it. */
    private static int brim(String[] art) {
        for (int row = 1; row < art.length; row++)
            if (art[row].replace(".", "").chars().allMatch(c -> c == 'O') && art[row].replace(".", "").length() >= 12) return row;
        return 0;
    }
}
