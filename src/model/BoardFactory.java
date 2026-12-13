package model;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.Function;

import static model.SpecialSquareGenerator.MIDDLE_TRACK;
import static model.SpecialSquareGenerator.ORIGINAL_TRACK;
import static model.SpecialSquareGenerator.OUTER_TRACK;
import static model.SpecialSquareGenerator.Placement.protection;
import static model.SpecialSquareGenerator.Placement.question;
import static model.SpecialSquareGenerator.Placement.surprise;

import model.SpecialSquareGenerator.Placement;

/**
 * Design pattern: Factory Method (Iteration 2, US7).
 *
 * Each difficulty has its own factory that creates the game board for that
 * difficulty. The caller only asks for a board; the concrete factory decides
 * which tracks and how many special squares the board gets
 * (SRS 3.2.2.3.2 - 3.2.2.3.4 and the board diagrams of the project specification).
 */
public abstract class BoardFactory {

    /** Square colors of the three question levels (easy, medium, hard). */
    private static final String EASY_QUESTION = "green";
    private static final String MEDIUM_QUESTION = "yellow";
    private static final String HARD_QUESTION = "red";

    /** Protection squares on each track that has them. */
    private static final int PROTECTION_PER_TRACK = 4;
    /** Middle track (Medium and Hard): questions of each level, and surprise squares. */
    private static final int MIDDLE_QUESTIONS_PER_LEVEL = 2;
    private static final int MIDDLE_SURPRISES = 2;
    /** Outer track (Hard only): questions of each level, and surprise squares. */
    private static final int OUTER_QUESTIONS_PER_LEVEL = 1;
    private static final int OUTER_SURPRISES = 1;

    private final Function<Difficulty, Board> templateFor;
    private final SpecialSquareGenerator generator = new SpecialSquareGenerator();

    protected BoardFactory(BoardRepository repository) {
        this(Objects.requireNonNull(repository, "repository")::load);
    }

    BoardFactory(Function<Difficulty, Board> templateFor) {
        this.templateFor = Objects.requireNonNull(templateFor, "templateFor");
    }

    /** Returns the factory that creates boards of the given difficulty. */
    public static BoardFactory forDifficulty(Difficulty difficulty, BoardRepository repository) {
        return switch (Objects.requireNonNull(difficulty, "difficulty")) {
            case EASY -> new EasyBoardFactory(repository);
            case MEDIUM -> new MediumBoardFactory(repository);
            case HARD -> new HardBoardFactory(repository);
        };
    }

    public abstract Difficulty difficulty();

    /** The factory method: creates a new board with randomly placed special squares. */
    public abstract Board createBoard(Random random);

    /** Shared step: loads the fixed board diagram and places the given special squares. */
    protected final Board randomBoard(Random random, Placement... placements) {
        return generator.generate(templateFor.apply(difficulty()), random, List.of(placements));
    }

    private static final class EasyBoardFactory extends BoardFactory {
        EasyBoardFactory(BoardRepository repository) { super(repository); }

        @Override public Difficulty difficulty() { return Difficulty.EASY; }

        /** SRS 3.2.2.3.2: 4 protection squares, no question or surprise squares. */
        @Override public Board createBoard(Random random) {
            return randomBoard(random,
                protection(ORIGINAL_TRACK, PROTECTION_PER_TRACK));
        }
    }

    private static final class MediumBoardFactory extends BoardFactory {
        MediumBoardFactory(BoardRepository repository) { super(repository); }

        @Override public Difficulty difficulty() { return Difficulty.MEDIUM; }

        /** Medium board diagram (project specification): 8 protection, 6 question (2 per level) and 2 surprise squares. */
        @Override public Board createBoard(Random random) {
            return randomBoard(random,
                protection(ORIGINAL_TRACK, PROTECTION_PER_TRACK),
                protection(MIDDLE_TRACK, PROTECTION_PER_TRACK),
                question(MIDDLE_TRACK, EASY_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                question(MIDDLE_TRACK, MEDIUM_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                question(MIDDLE_TRACK, HARD_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                surprise(MIDDLE_TRACK, MIDDLE_SURPRISES));
        }
    }

    private static final class HardBoardFactory extends BoardFactory {
        HardBoardFactory(BoardRepository repository) { super(repository); }

        @Override public Difficulty difficulty() { return Difficulty.HARD; }

        /** SRS 3.2.2.3.4: 12 protection, 9 question (3 per level) and 3 surprise squares. */
        @Override public Board createBoard(Random random) {
            return randomBoard(random,
                protection(ORIGINAL_TRACK, PROTECTION_PER_TRACK),
                protection(MIDDLE_TRACK, PROTECTION_PER_TRACK),
                protection(OUTER_TRACK, PROTECTION_PER_TRACK),
                question(MIDDLE_TRACK, EASY_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                question(MIDDLE_TRACK, MEDIUM_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                question(MIDDLE_TRACK, HARD_QUESTION, MIDDLE_QUESTIONS_PER_LEVEL),
                question(OUTER_TRACK, EASY_QUESTION, OUTER_QUESTIONS_PER_LEVEL),
                question(OUTER_TRACK, MEDIUM_QUESTION, OUTER_QUESTIONS_PER_LEVEL),
                question(OUTER_TRACK, HARD_QUESTION, OUTER_QUESTIONS_PER_LEVEL),
                surprise(MIDDLE_TRACK, MIDDLE_SURPRISES),
                surprise(OUTER_TRACK, OUTER_SURPRISES));
        }
    }
}
