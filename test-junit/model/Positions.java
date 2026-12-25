package model;

import java.util.Random;

/** Test helper for the screens: puts heroes on squares and rolls a chosen number. */
public final class Positions {
    private Positions() {}

    public static void place(GameSession game, String hero, int at) {
        game.findPiece(hero).place(game.board(), at);
    }

    /** An Easy roll of exactly this number. */
    public static void roll(GameEngine engine, GameSession game, int number) {
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return number - 1; }
        });
    }
}
