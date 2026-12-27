package view;

import java.io.IOException;

/** The right answer to one question, which a player buys with the paws of the Cheetah Shop. */
public interface PaidAnswer {
    long NO_WALLET = -1;

    int price();

    /** What the player has now, or {@link #NO_WALLET} for a seat without a saved player. */
    long paws();

    /** Takes the price once and saves it. False when there are too few paws: then nothing was taken. */
    boolean pay() throws IOException;

    /** The right answer, by its place on the screen. */
    int choose();
}
