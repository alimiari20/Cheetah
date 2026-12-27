package view;

import java.awt.Color;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import model.ShopItem;

/**
 * The six looks of the shop, stamped on the pixel art of a hero before it is painted. The board, the player cards, a
 * capture and the shop therefore show the same picture. The letters of a look are explained in {@link #color}; the
 * other letters are those of the hero art in {@link BoardPanel}. The team colour of the hero is never covered.
 */
final class HeroCosmetics {
    /** Free rows above and free columns before a dressed hero, for a high crown or a wide cape. */
    static final int TOP = 9, LEFT = 6;
    private static final int WIZARD = 1, ARCHER = 2, LANCER = 3;

    private HeroCosmetics() {}

    /** Where the parts of one size of the four heroes are: knight, wizard, archer and lancer. */
    private record Body(double[] head, int[] brow, int[] shoulder, int[] left, int[] right, int[] weapon) {}
    private static final Body BIG = new Body(new double[]{13.5, 15.5, 14.5, 19.5}, new int[]{9, 12, 5, 7},
            new int[]{17, 21, 16, 17}, new int[]{2, 4, 3, 8}, new int[]{19, 20, 19, 25}, new int[]{26, 28, 26, 33});
    private static final Body SMALL = new Body(new double[]{9, 9, 9, 10}, new int[]{3, 6, 2, 4},
            new int[]{10, 13, 9, 10}, new int[]{2, 3, 3, 3}, new int[]{12, 12, 12, 14}, new int[]{17, 17, 17, 19});

    private static final String[] CROWN = {
        ".OO....OO....OO.", "OGGO..OGGO..OGGO", "OGGGOOGGGGOOGGgO", "OGGGGGGGGGGGGGgO", "OGGGGGXXXXGGGGgO",
        "OGGGGGXXXXGGGGgO", "OggggggggggggggO", "OOOOOOOOOOOOOOOO"};
    private static final String[] SMALL_CROWN = {"O...O...O", "GO.OGO.OG", "GGOGGGOGG", "GGGGXGGGg", "ggggggggg"};
    private static final String[] HAT = {
        ".......OOOOOOOOOO.......", "......O1111111122O......", ".....O111111111122O.....", ".....OXXXXXXXXXXXXO.....",
        "..OOOOXXXXXXXXXXXXOOOO..", "OO11111111111111112222OO", ".O22222222222222222222O.", "..OOOOOOOOOOOOOOOOOOOO.."};
    private static final String[] SMALL_HAT = {"...OOOOOOO...", "..O1111122O..", "..OXXXXXXXO..", "OO111111122OO", ".O222222222O."};
    private static final String[] EAR = {"..OOO..", ".OCCCO.", "OCCCCCO", "OCwwwCO", "OCwwwCO", "OCCwCCO", "OCCCCCO"};
    private static final String[] SMALL_EAR = {".OO.", "OCCO", "OwwO", "OCCO"};
    private static final String[] PLATE = {".OOOOO.", "OAAAAaO", "OAAAAaO", "OAAaaaO", "OaaaaaO", ".OOOOO."};
    private static final String[] SMALL_PLATE = {"OOOO", "OAAO", "OaaO", "OOOO"};
    private static final String[] BRIGHT_STAR = {
        "....!....", "...!*!...", "...!*!...", ".!!***!!.", "!***+***!", ".!!***!!.", "...!*!...", "...!*!...", "....!...."};
    private static final String[] STAR = {"..!..", ".!*!.", "!***!", ".!*!.", "..!.."};
    private static final String[] SMALL_STAR = {".!.", "!*!", ".!."};

    /** The colour of a letter that only the looks use, or null. */
    static Color color(char letter) {
        return switch (letter) {
            case '1' -> new Color(226, 184, 112);                   // straw
            case '2' -> new Color(184, 136, 74);
            case 'C' -> new Color(244, 168, 58);                    // the fur of the cheetah
            case 'c' -> new Color(72, 42, 24);
            case 'w' -> new Color(255, 240, 212);
            case 'V' -> new Color(98, 62, 178);                     // the night
            case 'v' -> new Color(66, 40, 132);
            case '*' -> new Color(255, 250, 225);
            case 'A' -> new Color(222, 229, 242);                   // silver
            case 'a' -> new Color(150, 163, 192);
            case '+' -> new Color(196, 164, 255);                   // the edge of a star
            case '!' -> new Color(112, 72, 214);
            case 'g' -> new Color(206, 140, 20);                    // gold in the shade
            default -> null;
        };
    }

    private record Key(ShopItem look, int who, boolean small) {}
    private static final Map<Key, String[]> READY = new ConcurrentHashMap<>();

    /** The art of a hero with its look: {@link #TOP} rows and {@link #LEFT} columns are added before it. */
    static String[] dress(ShopItem look, int who, boolean small, String[] art) {
        return READY.computeIfAbsent(new Key(look, who, small), key -> draw(look, who, small, art));
    }

    private static String[] draw(ShopItem look, int who, boolean small, String[] art) {
        int width = Arrays.stream(art).mapToInt(String::length).max().orElse(0);
        char[][] picture = new char[art.length + TOP][width + 2 * LEFT];
        for (char[] row : picture) Arrays.fill(row, '.');
        for (int row = 0; row < art.length; row++) art[row].getChars(0, art[row].length(), picture[row + TOP], LEFT);
        Body body = small ? SMALL : BIG;
        double head = body.head[who] + LEFT;
        int brow = body.brow[who] + TOP;
        switch (look) {
            case CROWN -> crown(picture, small, head, brow);
            case HAT -> hat(picture, who, small, head, brow);
            case EARS -> ears(picture, who, small, head, brow);
            case ARMOUR -> armour(picture, body, who, small);
            case CAPE -> cape(picture, small, head, body.shoulder[who] + TOP);
            case STARS -> stars(picture, small, (int) head);
        }
        return Arrays.stream(picture).map(String::new).toArray(String[]::new);
    }

    /** Puts a stamp on the picture; {@code behind} keeps every pixel of the hero. */
    private static void stamp(char[][] picture, String[] stamp, int top, int left, boolean behind) {
        for (int row = 0; row < stamp.length; row++) for (int col = 0; col < stamp[row].length(); col++) {
            int y = top + row, x = left + col;
            char letter = stamp[row].charAt(col);
            if (letter == '.' || y < 0 || x < 0 || y >= picture.length || x >= picture[0].length) continue;
            if (!behind || picture[y][x] == '.') picture[y][x] = letter;
        }
    }
    private static int centred(String[] stamp, double middle) { return (int) Math.round(middle - (stamp[0].length() - 1) / 2.0); }

    private static void crown(char[][] picture, boolean small, double head, int brow) {
        String[] crown = small ? SMALL_CROWN : CROWN;
        stamp(picture, crown, brow - crown.length + 1, centred(crown, head), false);
        if (small) for (int row = brow - 3; row <= brow; row++) picture[row][(int) head - 5] = picture[row][(int) head + 5] = 'O';
    }

    private static void hat(char[][] picture, int who, boolean small, double head, int brow) {
        String[] hat = small ? SMALL_HAT : HAT;
        int lower = 0;
        if (who == WIZARD) {                                        // the straw hat is worn instead of the pointed one
            for (int row = 0; row <= TOP + (small ? 7 : 13); row++) Arrays.fill(picture[row], 0, LEFT + (small ? 16 : 26), '.');
            lower = small ? 1 : 2;
        }
        stamp(picture, hat, brow - hat.length + 1 + lower, centred(hat, head), false);
    }

    private static void ears(char[][] picture, int who, boolean small, double head, int brow) {
        String[] ear = small ? SMALL_EAR : EAR;
        boolean wizard = who == WIZARD;
        int half = small ? who == LANCER ? 4 : 5 : who == 0 ? 10 : who == LANCER ? 7 : 9;
        int top = brow - (small ? 4 : wizard ? 7 : 8) + (wizard ? 1 : 0);
        int left = (int) Math.round(head - half) - (small ? 0 : 1), right = (int) Math.round(head + half) - (small ? 3 : 5);
        if (wizard) {
            left -= small ? 1 : 0;
            right += small ? 1 : 0;
        }
        stamp(picture, ear, top, left, false);
        stamp(picture, ear, top, right, false);
        if (small || wizard) return;
        for (int col = left + 7; col < right; col++) {              // a spotted band between the ears
            picture[brow - 3][col] = 'O';
            picture[brow - 2][col] = col % 4 == 1 ? 'c' : 'C';
            picture[brow - 1][col] = col % 4 == 3 ? 'c' : 'C';
        }
    }

    private static void armour(char[][] picture, Body body, int who, boolean small) {
        for (int row = 0; row < picture.length; row++) for (int col = 0; col < body.weapon[who] + LEFT; col++) {
            char letter = picture[row][col];
            if (letter == 'S' || letter == 'M' || letter == 'B') picture[row][col] = 'A';
            else if (letter == 's' || letter == 'N' && row > TOP + (small ? 16 : 29)) picture[row][col] = 'a';
        }
        String[] plate = small ? SMALL_PLATE : PLATE;
        stamp(picture, plate, body.shoulder[who] + TOP, body.left[who] + LEFT, false);
        stamp(picture, plate, body.shoulder[who] + TOP, body.right[who] + LEFT, false);
        // a silver band on the hat of the wizard and on the hood of the archer
        if (who == WIZARD && small) band(picture, 7, 4, 14, 15);
        else if (who == WIZARD) {
            band(picture, 12, 5, 23, 16);
            band(picture, 11, 8, 21, 16);
            picture[11 + TOP][7 + LEFT] = picture[11 + TOP][22 + LEFT] = 'O';
        } else if (who == ARCHER && small) band(picture, 2, 6, 12, 13);
        else if (who == ARCHER) {
            band(picture, 4, 9, 20, 21);
            band(picture, 5, 9, 20, 9);
        }
    }
    private static void band(char[][] picture, int row, int from, int to, int shade) {
        for (int col = from; col <= to; col++) picture[row + TOP][col + LEFT] = col < shade ? 'A' : 'a';
    }

    private static void cape(char[][] picture, boolean small, double middle, int from) {
        int to = picture.length - (small ? 2 : 4), width = picture[0].length;
        double narrow = small ? 6 : 10.5, wide = small ? 9 : 15.5;
        boolean[][] cloth = new boolean[picture.length][width];
        for (int row = from; row <= to; row++) {
            double half = narrow + (wide - narrow) * Math.min(1, (row - from) / (double) (to - from) * 1.15);
            for (int col = 0; col < width; col++)
                cloth[row][col] = Math.abs(col - middle) <= half && !(row == to && col % 5 == 0);
        }
        for (int row = from; row <= to; row++) for (int col = 0; col < width; col++) {
            if (!cloth[row][col] || picture[row][col] != '.') continue;      // it hangs behind the hero
            boolean edge = row == to || !cloth[row - 1][col] || !cloth[row + 1][col]
                    || col == 0 || !cloth[row][col - 1] || col + 1 >= width || !cloth[row][col + 1];
            boolean star = small ? (row * 5 + col * 3) % 19 == 0 : (row * 7 + col * 5) % 31 == 0;
            picture[row][col] = edge ? 'O' : (col - (int) middle) % 6 == 0 ? 'v' : star ? '*' : 'V';
        }
        int collar = small ? 3 : 7;                                 // in front, with a gold clasp
        for (int col = (int) Math.ceil(middle - collar); col <= middle + collar; col++) {
            boolean clasp = Math.abs(col - middle) < 1;
            picture[from][col] = clasp ? 'G' : 'V';
            if (!small) picture[from + 1][col] = clasp ? 'G' : 'v';
        }
    }

    private static void stars(char[][] picture, boolean small, int middle) {
        int foot = picture.length;
        if (small) {
            for (int[] place : new int[][]{{foot - 4, -9}, {foot - 9, -10}, {foot - 15, -9}, {foot - 3, 6}})
                stamp(picture, SMALL_STAR, place[0], middle + place[1], true);
            return;
        }
        stamp(picture, BRIGHT_STAR, foot - 10, middle - 20, true);
        for (int[] place : new int[][]{{foot - 18, -18}, {foot - 6, 11}, {TOP + 4, -18}})
            stamp(picture, STAR, place[0], middle + place[1], true);
        for (int[] place : new int[][]{{foot - 25, -17}, {TOP - 1, -14}})
            stamp(picture, SMALL_STAR, place[0], middle + place[1], true);
    }
}
