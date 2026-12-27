package model;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Chooses from authorized IDs. Evaluation reads public board state only. */
@FunctionalInterface
public interface AiMoveStrategy {
    String choose(GameEngine engine, GameSession game, Random decisionRandom);

    /** Tuning values for the AI. Kept in one place so each number has a name. */
    final class Weights {
        private Weights() {}

        // Move scoring
        /** A move that reaches the last square of the path. */
        private static final double FINISH_SCORE = 120;
        /** Points per square moved forward. */
        private static final double PROGRESS_PER_STEP = 1.3;
        /** Points per square of distance already travelled along the path. */
        private static final double DISTANCE_PER_SQUARE = .27;
        private static final double LEAVE_CASTLE_BONUS = 16;
        private static final double SAFE_SQUARE_BONUS = 10;
        private static final double HOME_PATH_BONUS = 10;
        /** Hard AI: joining exactly one ally forms a double block. */
        private static final double DOUBLE_BLOCK_BONUS = 14;
        /** Hard AI: stacking on two or more allies. */
        private static final double CROWDING_PENALTY = 4;
        /** Landing on a lone opponent piece captures it. */
        private static final double CAPTURE_BONUS = 30;
        private static final double HARD_THREAT_PENALTY = 55;
        private static final double MEDIUM_THREAT_PENALTY = 20;
        /** Team mode: standing alone where the cheetah will arrive. */
        private static final double CHEETAH_DANGER = 55;
        /** Medium AI: flat threat when any opponent can reach the square within one die. */
        private static final double MEDIUM_THREAT = .20;
        /** Hard AI: base bonus for a piece on its home path close to the finish. */
        private static final int FINISH_POTENTIAL_BASE = 8;

        /** The highest value of a regular die. */
        private static final int DIE_FACES = 6;

        // Question answering: chance (out of 100) that the AI looks for the best answer
        private static final int PERCENT = 100;
        private static final int MEDIUM_AI_EASY_QUESTION = 65;
        private static final int MEDIUM_AI_MEDIUM_QUESTION = 45;
        private static final int MEDIUM_AI_HARD_QUESTION = 25;
        private static final int HARD_AI_EASY_QUESTION = 90;
        private static final int HARD_AI_MEDIUM_QUESTION = 75;
        private static final int HARD_AI_HARD_QUESTION = 55;
        /** Shorter words are ignored when matching an answer to the prompt. */
        private static final int MIN_KEYWORD_LENGTH = 4;
    }

    static AiMoveStrategy forLevel(AiLevel level) {
        return switch (level) {
            case EASY -> (engine, game, random) -> randomChoice(game.legalPieceIds(), random);
            case MEDIUM -> (engine, game, random) -> best(engine, game, false);
            case HARD -> (engine, game, random) -> best(engine, game, true);
            case HUMAN -> throw new IllegalArgumentException("A player has no AI strategy");
        };
    }

    static String opponent(AiLevel level, GameSession game, Set<String> eligible, Random random) {
        if (level == AiLevel.EASY) return randomChoice(eligible, random);
        return eligible.stream().max(Comparator.<String>comparingInt(id -> game.findPiece(id).pathIndex())
                .thenComparing(Comparator.naturalOrder())).orElse(null);
    }

    /** This policy receives only the displayed prompt and choices, never the answer key. */
    static int answer(AiLevel level, Difficulty difficulty, String prompt, List<String> choices, Random random) {
        int chance = answerChance(level, difficulty);
        if (random.nextInt(Weights.PERCENT) >= chance) return random.nextInt(choices.size());
        List<Integer> candidates = bestMatchingChoices(prompt, choices);
        return candidates.get(random.nextInt(candidates.size()));
    }

    /**
     * Indices of the choices sharing the most keywords with the prompt, in choice order.
     * When no choice shares a keyword, every choice is a candidate.
     */
    private static List<Integer> bestMatchingChoices(String prompt, List<String> choices) {
        Set<String> words = words(prompt);
        int best = 0;
        var candidates = new java.util.ArrayList<Integer>();
        for (int i = 0; i < choices.size(); i++) {
            Set<String> answer = words(choices.get(i));
            int matches = (int) answer.stream().filter(words::contains).count();
            if (matches > best) {
                candidates.clear();
                best = matches;
            }
            if (matches == best) candidates.add(i);
        }
        return candidates;
    }

    /** Chance (out of 100) that the AI looks for the best answer; 0 for players without an answer policy. */
    private static int answerChance(AiLevel level, Difficulty difficulty) {
        return switch (level) {
            case MEDIUM -> switch (difficulty) {
                case EASY -> Weights.MEDIUM_AI_EASY_QUESTION;
                case MEDIUM -> Weights.MEDIUM_AI_MEDIUM_QUESTION;
                case HARD -> Weights.MEDIUM_AI_HARD_QUESTION;
            };
            case HARD -> switch (difficulty) {
                case EASY -> Weights.HARD_AI_EASY_QUESTION;
                case MEDIUM -> Weights.HARD_AI_MEDIUM_QUESTION;
                case HARD -> Weights.HARD_AI_HARD_QUESTION;
            };
            default -> 0;
        };
    }

    private static Set<String> words(String text) {
        return new java.util.HashSet<>(List.of(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")))
                .stream().filter(word -> word.length() >= Weights.MIN_KEYWORD_LENGTH)
                .collect(java.util.stream.Collectors.toSet());
    }

    private static String randomChoice(Set<String> ids, Random random) {
        return ids.isEmpty() ? null : List.copyOf(ids).get(random.nextInt(ids.size()));
    }

    private static String best(GameEngine engine, GameSession game, boolean hard) {
        // Score each piece once; comparing inside max() would score both sides of every comparison again.
        Map<String, Double> scores = new HashMap<>();
        for (String id : game.legalPieceIds()) scores.put(id, score(engine, game, game.findPiece(id), hard));
        return game.legalPieceIds().stream()
                .max(Comparator.<String>comparingDouble(scores::get)
                        .thenComparing(Comparator.naturalOrder())).orElse(null);
    }

    private static double score(GameEngine engine, GameSession game, Piece piece, boolean hard) {
        Board board = game.board();
        List<String> track = board.path(piece.color());
        int index = engine.previewLandingIndex(game, piece);
        String square = track.get(index);
        if (index == track.size() - 1) return Weights.FINISH_SCORE;
        boolean homePath = board.isHome(piece.color(), square);
        boolean safe = board.isSafe(square) || homePath;
        double value = (index - piece.pathIndex()) * Weights.PROGRESS_PER_STEP + index * Weights.DISTANCE_PER_SQUARE;
        if (piece.state() == Piece.State.CASTLE) value += Weights.LEAVE_CASTLE_BONUS;
        if (safe) value += Weights.SAFE_SQUARE_BONUS;
        if (homePath) value += Weights.HOME_PATH_BONUS;
        if (game.cheetah() != null) return value + cheetahScore(game, piece, square, homePath)
                + (hard ? finishPotential(board, piece, index) : 0);
        long allies = occupying(game.current(), board, square, piece);
        if (hard && allies == 1) value += Weights.DOUBLE_BLOCK_BONUS;
        if (hard && allies > 1) value -= Weights.CROWDING_PENALTY;
        if (safe || allies > 0) return value + (hard ? finishPotential(board, piece, index) : 0);
        for (Player opponent : game.players()) {
            if (opponent.color() == piece.color()) continue;
            long occupying = occupying(opponent, board, square, null);
            if (occupying == 1) value += Weights.CAPTURE_BONUS;
            value -= threat(game, opponent, square, hard)
                    * (hard ? Weights.HARD_THREAT_PENALTY : Weights.MEDIUM_THREAT_PENALTY);
        }
        return value + (hard ? finishPotential(board, piece, index) : 0);
    }

    /** Against the cheetah: leave the square it runs to, do not stop there alone, and prefer company. */
    private static double cheetahScore(GameSession game, Piece piece, String square, boolean homePath) {
        String danger = game.cheetah().target();
        double value = 0;
        if (CheetahHunt.isExposed(game, piece) && piece.squareId(game.board()).equals(danger)) {
            value += Weights.CHEETAH_DANGER;
        }
        if (homePath || game.board().isSafe(square)) return value;
        if (!CheetahHunt.heroesOn(game, square).isEmpty()) return value + Weights.SAFE_SQUARE_BONUS;
        return square.equals(danger) ? value - Weights.CHEETAH_DANGER : value;
    }

    /** How many of the player's pieces on the board stand on {@code square}, not counting {@code exclude}. */
    private static long occupying(Player player, Board board, String square, Piece exclude) {
        return player.pieces().stream()
                .filter(p -> p != exclude)
                .filter(AiMoveStrategy::isOnBoard)
                .filter(p -> square.equals(p.squareId(board)))
                .count();
    }

    /** Neither waiting in the castle nor finished. */
    private static boolean isOnBoard(Piece piece) {
        return piece.state() != Piece.State.CASTLE && piece.state() != Piece.State.FINISHED;
    }

    private static double threat(GameSession game, Player opponent, String square, boolean hard) {
        Board board = game.board();
        if (board.isHome(opponent.color(), square)) return 0;
        Set<String> blocks = null;   // built only once some foe can actually reach the square
        Set<Integer> reaches = new HashSet<>();
        for (Piece foe : opponent.pieces()) {
            if (foe.state() != Piece.State.TRACK) continue;
            List<String> path = foe.route(board);
            int first = foe.pathIndex() + 1;
            int offset = path.subList(first, path.size()).indexOf(square);
            if (offset < 0) continue;
            int target = first + offset;
            int distance = offset + 1;
            if (!hard && distance > Weights.DIE_FACES) continue;
            if (blocks == null) blocks = GameEngine.opponentDoubleBlocks(game, opponent.color());
            if (path.subList(foe.pathIndex() + 1, target + 1).stream().noneMatch(blocks::contains)) {
                if (!hard) return Weights.MEDIUM_THREAT;
                reaches.add(distance);
            }
        }
        if (!hard) return 0;
        int outcomes = 0;
        var rolls = DiceStrategies.forDifficulty(game.difficulty()).profile().outcomes();
        for (DiceRoll roll : rolls) {
            if (reaches.contains(roll.movement())) outcomes++;
        }
        return (double) outcomes / rolls.size();
    }

    private static double finishPotential(Board board, Piece piece, int index) {
        List<String> path = board.path(piece.color());
        boolean onHomePath = board.isHome(piece.color(), path.get(index));
        if (!onHomePath) return 0;
        int squaresToFinish = path.size() - index - 1;
        if (squaresToFinish > Weights.DIE_FACES) return 0;
        return Weights.FINISH_POTENTIAL_BASE + (Weights.DIE_FACES - squaresToFinish);
    }
}
