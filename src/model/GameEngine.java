
package model;

import java.util.*;

/**
 * All gameplay rules live here.
 * No Swing imports, files, or UI callbacks.
 */
public final class GameEngine {

    public record MoveFeedback(
            String message,
            String squareId,
            int steps,
            List<String> captures,
            boolean finished) {

        public MoveFeedback {
            captures = List.copyOf(captures);
        }
    }

    public record SurpriseFeedback(
            SurpriseOutcome outcome,
            String message,
            String landingSquare) {}

    private final BoardRepository boards;

    public GameEngine(BoardRepository boards) {
        this.boards = Objects.requireNonNull(boards);
    }

    public GameSession start(
            Difficulty difficulty,
            List<String> names) {

        return start(difficulty, names, 0);
    }

    public GameSession start(
            Difficulty difficulty,
            List<String> names,
            int starterIndex) {

        return start(
            difficulty,
            names,
            starterIndex,
            Arrays.asList(PlayerColor.values())
                  .subList(0, names.size())
        );
    }

    /**
     * STATIC BOARD: used for the setup-screen preview.
     */
    public GameSession start(
            Difficulty difficulty,
            List<String> names,
            int starterIndex,
            List<PlayerColor> selectedColors) {

        return createSession(
            boards.load(difficulty),
            names,
            starterIndex,
            selectedColors
        );
    }

    /**
     * DYNAMIC BOARD: called once when a real match begins.
     */
    public GameSession startNewGame(
            Difficulty difficulty,
            List<String> names,
            int starterIndex,
            List<PlayerColor> selectedColors,
            Random random) {

        validatePlayers(names, starterIndex, selectedColors);

        return createSession(
            boards.createGameBoard(difficulty, random),
            names,
            starterIndex,
            selectedColors
        );
    }

    private static void validatePlayers(
            List<String> names,
            int starterIndex,
            List<PlayerColor> selectedColors) {

        if (names == null || names.size() < 2
                || names.size() > 4) {
            throw new IllegalArgumentException(
                "Choose 2 to 4 players"
            );
        }

        if (selectedColors == null
                || selectedColors.size() != names.size()
                || new HashSet<>(selectedColors).size()
                    != selectedColors.size()
                || selectedColors.stream()
                    .anyMatch(Objects::isNull)) {

            throw new IllegalArgumentException(
                "Each player must have a unique color"
            );
        }

        if (starterIndex < 0 || starterIndex >= names.size()) {
            throw new IllegalArgumentException(
                "Invalid first player"
            );
        }
    }

    private GameSession createSession(
            Board board,
            List<String> names,
            int starterIndex,
            List<PlayerColor> selectedColors) {

        validatePlayers(names, starterIndex, selectedColors);

        List<Player> players = new ArrayList<>();

        for (int i = 0; i < names.size(); i++) {

            int index = (starterIndex + i) % names.size();

            String name = names.get(index) == null
                ? "" : names.get(index).trim();

            if (name.isBlank()) {
                name = selectedColors.get(index).label();
            }

            players.add(
                new Player(name, selectedColors.get(index))
            );
        }

        return new GameSession(board, players);
    }

    public DiceRoll roll(GameSession session, Random random) {
        requirePhase(session, GameSession.Phase.ROLL);
        Objects.requireNonNull(random, "random");

        // An awarded surprise roll is independent of the ordinary six counter.
        boolean surprise = session.isUltraNextRoll();
        DiceRoll roll = nextDiceStrategy(session).roll(random);
        session.ultraNextRoll(false);
        session.surpriseRollInProgress(surprise);
        session.dice(roll);

        if (!surprise) {
            int count = roll.rolledSix()
                ? session.consecutiveSixes() + 1 : 0;
            session.consecutiveSixes(count);

            if (count >= 3) {
                session.record(session.current().name()
                        + " rolled three consecutive regular sixes; third roll canceled.");

                session.pendingExtraRolls(0);
                session.ultraNextRoll(false);
                session.surpriseRollInProgress(false);

                if (session.hasTemporaryEffectPlayer()) {
                    session.endTemporaryEffect();

                    // Finish the suspended player's already completed move.
                    completeMove(session);
                } else {
                    advanceTurn(session);
                }

                return roll;
            }
        }

        if (roll.rolledSix()) {
            // A six earns a normal extra roll even with zero movement or no legal piece.
            session.pendingExtraRolls(session.pendingExtraRolls() + 1);
        }

        session.mutableLegalMoves().clear();
        session.mutableLegalMoves().addAll(calculateLegalMoves(session));
        session.phase(GameSession.Phase.SELECT_PIECE);
        session.record(session.current().name()
                + (surprise ? " used an immediate surprise UltraBoost and rolled " : " rolled ")
                + roll.description(session.difficulty())
                + (session.legalPieceIds().isEmpty()
                    ? ". No legal move; pass to continue."
                    : ". Select a highlighted piece."));
        return roll;
    }

    /** Selects the upcoming roll strategy without consuming a pending surprise. */
    public static DiceStrategy nextDiceStrategy(GameSession session) {
        return session.isUltraNextRoll()
                ? DiceStrategies.surpriseUltraBoost()
                : DiceStrategies.forDifficulty(session.difficulty());
    }

    /** Return the steps applicable to the SPECIFIC piece being considered. */
    public int stepsFor(GameSession session, Piece piece) {
        return calculatedSteps(session, piece);
    }

    private static int calculatedSteps(GameSession session, Piece piece) {
        if (session.dice() == null) {
            throw new IllegalStateException("Dice have not been rolled");
        }
        DiceStrategy strategy = session.isSurpriseRollInProgress()
                ? DiceStrategies.surpriseUltraBoost()
                : DiceStrategies.forDifficulty(session.difficulty());
        return strategy.stepsFor(piece, session.dice());
    }

    /** Read-only destination of a currently legal selection, including truncated moves. */
    int previewLandingIndex(GameSession session, Piece piece) {
        return landingIndex(session, piece);
    }

    /** Steps available for a piece in the current selection, using the default route. */
    public static int legalStepsFor(GameSession session, Piece piece) {
        if (!session.legalPieceIds().contains(piece.id()) || piece.state() == Piece.State.CASTLE) {
            return 0;
        }
        return landingIndex(session, piece) - piece.pathIndex();
    }

    private static int landingIndex(GameSession session, Piece piece) {
        if (!session.legalPieceIds().contains(piece.id())) {
            throw new IllegalArgumentException("A preview requires a legal move");
        }
        if (piece.state() == Piece.State.CASTLE) return 0;
        if (session.difficulty() == Difficulty.THUNDER) {
            var move = availableThunderMoves(session, piece).get(0);
            int target = piece.pathIndex() + move.steps();
            return ThunderEffects.shieldGuard(session, piece, move.path().get(target)) == null
                    ? target : piece.pathIndex();
        }
        return piece.pathIndex() + unblockedSteps(session, piece);
    }

    private static int unblockedSteps(GameSession session, Piece piece) {
        int requested = calculatedSteps(session, piece);
        int firstBlocked = firstBlockedStep(session.board().path(piece.color()), piece.pathIndex(),
                requested, opponentDoubleBlocks(session, piece.color()));
        return firstBlocked > 0 ? firstBlocked - 1 : requested;
    }

    /**
     * Full movement has priority over stopping at a block.
     */
    public Set<String> calculateLegalMoves(
            GameSession session) {

        DiceRoll dice = session.dice();

        if (dice == null || session.consecutiveSixes() >= 3) {
            return Set.of();
        }

        Player current = session.current();

        Set<String> blocked = opponentDoubleBlocks(
            session,
            current.color()
        );

        List<String> track =
            session.board().path(current.color());

        Set<String> full = new LinkedHashSet<>();
        Set<String> truncated = new LinkedHashSet<>();

        for (Piece piece : current.pieces()) {
            if (session.difficulty() == Difficulty.THUNDER && piece.frozenDuring(session.turn())
                    && session.temporaryEffectDepth() == 0) continue;

            if (piece.state() == Piece.State.FINISHED) {
                continue;
            }

            if (piece.state() == Piece.State.CASTLE) {

                if (dice.regular() == 6
                        && !blocked.contains(
                            session.board().start(current.color())
                        )) {

                    full.add(piece.id());
                }

                continue;
            }

            int movement = stepsFor(session, piece);
            if (session.difficulty() == Difficulty.THUNDER) {
                var alternatives = ThunderRoutes.moves(session.board(), piece, movement, blocked);
                if (!alternatives.isEmpty()) {
                    (alternatives.get(0).full() ? full : truncated).add(piece.id());
                }
                continue;
            }
            if (movement <= 0
                    || piece.pathIndex() + movement
                        >= track.size()) {

                continue;
            }

            int firstBlocked = firstBlockedStep(
                track,
                piece.pathIndex(),
                movement,
                blocked
            );

            if (firstBlocked == 0) {
                full.add(piece.id());
            } else if (firstBlocked > 1) {
                truncated.add(piece.id());
            }
        }

        return full.isEmpty() ? truncated : full;
    }

    public record RouteChoice(String crossroad, List<String> squares, boolean risky) {}

    public enum LandingEffect { NORMAL, TRAP, SHIELD, PORTAL, QUESTION, SURPRISE, SHIELD_BLOCKED }

    public record RoutePreview(List<RouteChoice> branches, String destination, LandingEffect effect,
                               int captures) {}

    @FunctionalInterface
    public interface RouteSelector {
        int choose(List<List<RouteChoice>> options);

        default int choose(List<List<RouteChoice>> options,
                           java.util.function.Supplier<List<RoutePreview>> previews) {
            return choose(options);
        }
    }

    List<ThunderRoutes.Move> thunderMoves(GameSession session, Piece piece) {
        return availableThunderMoves(session, piece);
    }

    private static List<ThunderRoutes.Move> availableThunderMoves(GameSession session, Piece piece) {
        return ThunderRoutes.moves(session.board(), piece, calculatedSteps(session, piece),
                opponentDoubleBlocks(session, piece.color()));
    }

    public List<List<RouteChoice>> routeOptions(GameSession session, String pieceId) {
        Piece piece = session.findPiece(pieceId);
        if (session.difficulty() != Difficulty.THUNDER || !session.legalPieceIds().contains(pieceId)
                || piece.state() == Piece.State.CASTLE) return List.of();
        return thunderMoves(session, piece).stream().map(ThunderRoutes.Move::branches).toList();
    }

    public List<RoutePreview> routePreviews(GameSession session, String pieceId) {
        if (session.difficulty() != Difficulty.THUNDER || !session.legalPieceIds().contains(pieceId)) return List.of();
        Piece piece = session.findPiece(pieceId);
        if (piece.state() == Piece.State.CASTLE) return List.of();
        return previewRoutes(session, piece, thunderMoves(session, piece));
    }

    private static List<RoutePreview> previewRoutes(GameSession session, Piece piece, List<ThunderRoutes.Move> moves) {
        Board board = session.board();
        return moves.stream().map(move -> {
            int index = piece.pathIndex() + move.steps();
            String destination = move.path().get(index);
            if (ThunderEffects.shieldGuard(session, piece, destination) != null) {
                return new RoutePreview(move.branches(), piece.squareId(board), LandingEffect.SHIELD_BLOCKED, 0);
            }
            if (index == move.path().size() - 1) {
                return new RoutePreview(move.branches(), destination, LandingEffect.NORMAL, 0);
            }
            boolean home = board.isHome(piece.color(), destination);
            LandingEffect effect = switch (board.cell(destination).symbol()) {
                case "trap" -> home ? LandingEffect.NORMAL : LandingEffect.TRAP;
                case "shield" -> home ? LandingEffect.NORMAL : LandingEffect.SHIELD;
                case "portal" -> home ? LandingEffect.NORMAL : LandingEffect.PORTAL;
                case "question" -> LandingEffect.QUESTION;
                case "surprise" -> LandingEffect.SURPRISE;
                default -> LandingEffect.NORMAL;
            };
            return new RoutePreview(move.branches(), destination, effect,
                    captureTargets(session, piece, destination).size());
        }).toList();
    }

    public MoveFeedback move(GameSession session, String pieceId) {
        return move(session, pieceId, 0);
    }

    public MoveFeedback move(GameSession session, String pieceId, int routeOption) {

        requirePhase(
            session,
            GameSession.Phase.SELECT_PIECE
        );

        if (!session.legalPieceIds().contains(pieceId)) {
            throw new IllegalArgumentException(
                "Not a legal move: " + pieceId
            );
        }

        Piece piece = session.findPiece(pieceId);
        Player player = session.current();

        if (piece == null || piece.color() != player.color()) {
            throw new IllegalArgumentException("Wrong player");
        }

        Board board = session.board();

        int steps = 0;
        List<String> captures = new ArrayList<>();

        boolean wasCastle =
            piece.state() == Piece.State.CASTLE;

        if (wasCastle) {

            piece.place(board, 0);
        } else if (session.difficulty() == Difficulty.THUNDER) {
            var choice = thunderMoves(session, piece).get(routeOption);
            steps = choice.steps();
            int destination = piece.pathIndex() + steps;
            recordThunderChoices(session, choice);
            if (ThunderEffects.breakShield(session, piece, choice.path().get(destination))) {
                steps = 0;
            } else {
                if (!choice.branches().isEmpty()) piece.route(choice.path());
                piece.place(board, destination);
                captures.addAll(captureOpponents(session, piece));
            }
        } else {

            steps = unblockedSteps(session, piece);

            if (steps < 1) {
                throw new IllegalStateException(
                    "Move blocked at the first square"
                );
            }

            piece.place(
                board,
                piece.pathIndex() + steps
            );

            if (piece.state() != Piece.State.FINISHED
                    && !board.isSafe(piece.squareId(board))) {

                for (Player opponent : session.players()) {

                    if (opponent.color() == player.color()) {
                        continue;
                    }

                    List<Piece> occupying = new ArrayList<>();

                    for (Piece target : opponent.pieces()) {

                        if ((target.state() == Piece.State.TRACK
                                || target.state() == Piece.State.HOME)
                                && target.squareId(board).equals(
                                    piece.squareId(board))) {

                            occupying.add(target);
                        }
                    }

                    if (occupying.size() == 1) {

                        occupying.get(0).returnCastle();

                        captures.add(
                            opponent.name() + "'s "
                            + (occupying.get(0).number() + 1)
                        );
                    }
                }
            }
        }

        session.mutableLegalMoves().clear();

        String position = session.difficulty() == Difficulty.THUNDER && !wasCastle && steps == 0
                ? null : piece.squareId(board);

        String action = wasCastle
            ? player.name() + " entered the board with piece "
                + (piece.number() + 1)
            : player.name() + " moved piece "
                + (piece.number() + 1)
                + " by " + steps + " squares";

        if (!captures.isEmpty()) {
            action += " and captured "
                + String.join(", ", captures);
        }

        if (piece.state() == Piece.State.FINISHED) {
            action += " — reached HOME!";
        }

        session.record(action + ".");

        registerFinish(session, player);

        return new MoveFeedback(
            action,
            position,
            steps,
            captures,
            piece.state() == Piece.State.FINISHED
        );
    }

    /**
     * Movement from questions and surprise effects.
     */
    public MoveFeedback shiftPiece(
            GameSession session,
            Piece piece,
            int delta) {
        return shiftPiece(session, piece, delta, options -> 0);
    }

    private MoveFeedback shiftPiece(GameSession session, Piece piece, int delta, RouteSelector chooser) {
        if (piece == null
                || piece.state() == Piece.State.CASTLE
                || piece.state() == Piece.State.FINISHED) {

            return new MoveFeedback(
                "Piece cannot move",
                null,
                0,
                List.of(),
                false
            );
        }

        Board board = session.board();

        int old = piece.pathIndex();

        List<String> path = piece.route(board);

        Set<String> blocked = opponentDoubleBlocks(
            session,
            piece.color()
        );

        int index = old;
        ThunderRoutes.Move chosen = null;
        int direction = Integer.compare(delta, 0);
        if (session.difficulty() == Difficulty.THUNDER && delta > 0) {
            var moves = ThunderRoutes.moves(board, piece, delta, blocked, true);
            if (!moves.isEmpty()) {
                int option = moves.size() > 1
                        ? chooser.choose(moves.stream().map(ThunderRoutes.Move::branches).toList(),
                                () -> previewRoutes(session, piece, moves))
                        : 0;
                chosen = moves.get(option);
                recordThunderChoices(session, chosen);
                path = chosen.path();
                index += chosen.steps();
            }
        } else for (int i = 0; i < Math.abs(delta); i++) {

            int candidate = index + direction;

            if (candidate < 0
                    || candidate >= path.size()
                    || blocked.contains(path.get(candidate))) {
                break;
            }

            index = candidate;

            if (index == path.size() - 1) {
                break;
            }
        }

        if (session.difficulty() == Difficulty.THUNDER && index != old
                && ThunderEffects.breakShield(session, piece, path.get(index))) {
            return new MoveFeedback("Shifted 0 squares", null, 0, List.of(), false);
        }
        if (chosen != null && !chosen.branches().isEmpty()) piece.route(chosen.path());
        piece.place(board, index);

        List<String> captures = session.difficulty() == Difficulty.THUNDER && index == old
                ? List.of() : captureOpponents(session, piece);

        if (!captures.isEmpty()) {
            session.record(
                piece.color().label()
                + " captured "
                + String.join(", ", captures)
                + "."
            );
        }

        registerFinish(
            session,
            session.findPlayer(piece.color())
        );

        return new MoveFeedback(
            "Shifted " + (index - old) + " squares",
            piece.squareId(board),
            index - old,
            captures,
            piece.state() == Piece.State.FINISHED
        );
    }

    private void recordThunderChoices(GameSession game, ThunderRoutes.Move choice) {
        for (RouteChoice branch : choice.branches()) {
            game.record((branch.risky() ? "Thunder shortcut selected at " : "Thunder safer route selected at ")
                    + branch.crossroad() + ".");
        }
    }

    public MoveFeedback moveBackward(GameSession session, Piece piece, int steps) {
        if (steps < 0) {
            throw new IllegalArgumentException("Backward steps must be nonnegative");
        }
        return shiftPiece(session, piece, -steps);
    }

    public Difficulty questionLandingDifficulty(GameSession session, String pieceId) {
        Piece piece = Objects.requireNonNull(session.findPiece(pieceId));
        if (session.phase() == GameSession.Phase.FINISHED
                || piece.state() == Piece.State.CASTLE || piece.state() == Piece.State.FINISHED) {
            throw new IllegalStateException("The piece is not on a question square.");
        }
        if (!canResolveQuestion(session, piece)) throw new IllegalArgumentException("Wrong player");
        var cell = session.board().cell(piece.squareId(session.board()));
        if (cell == null || !"question".equals(cell.symbol())) {
            throw new IllegalStateException("The piece is not on a question square.");
        }
        return switch (cell.specialColor()) {
            case "green" -> Difficulty.EASY;
            case "yellow" -> Difficulty.MEDIUM;
            case "red" -> Difficulty.HARD;
            default -> throw new IllegalStateException("Unknown question square color: " + cell.specialColor());
        };
    }

    public GameSession.PendingQuestion beginQuestion(GameSession session, String pieceId, Question question) {
        if (question.difficulty() != questionLandingDifficulty(session, pieceId)) {
            throw new IllegalArgumentException("Question difficulty does not match the square.");
        }
        if (question.choices().size() != 4) throw new IllegalArgumentException("A question requires four answers.");
        return session.openQuestion(session.findPiece(pieceId), question);
    }

    public GameEvent.QuestionAnswered applyPendingQuestion(GameSession session, String pieceId,
            GameSession.PendingQuestion pending, RouteSelector chooser) {
        if (pending == null) throw new IllegalStateException("No active question for this submission.");
        if (questionLandingDifficulty(session, pieceId) != pending.question().difficulty()) {
            throw new IllegalArgumentException("Question difficulty does not match the square.");
        }
        var answer = session.consumeAnswer(pending, session.findPiece(pieceId));
        resolveQuestion(session, pieceId, answer.question(), answer.correct(), chooser);
        return answer;
    }

    private static boolean canResolveQuestion(GameSession session, Piece piece) {
        Integer effectPlayer = session.effectPlayerIndex();
        Player owner = effectPlayer == null ? session.current() : session.players().get(effectPlayer);
        return owner.color() == piece.color();
    }

    void resolveQuestion(
            GameSession session,
            String pieceId,
            Question question,
            boolean correct) {
        resolveQuestion(session, pieceId, question, correct, options -> 0);
    }

    void resolveQuestion(GameSession session, String pieceId, Question question, boolean correct,
                                RouteSelector chooser) {
    	
    	
    	
    	

        Piece piece = Objects.requireNonNull(
            session.findPiece(pieceId)
        );

        boolean isCurrentPlayer =
        	    piece.color() == session.current().color();

        	boolean isAuthorizedEffectPlayer =
        	    session.hasTemporaryEffectPlayer()
        	    && session.effectPlayerIndex() != null
        	    && session.players()
        	        .get(session.effectPlayerIndex())
        	        .color() == piece.color();

        	if (!isCurrentPlayer && !isAuthorizedEffectPlayer) {
        	    throw new IllegalArgumentException("Wrong player");
        	}

        int steps = question.movementReward();
        MoveFeedback move = correct
            ? shiftPiece(session, piece, steps, chooser)
            : moveBackward(session, piece, steps);

        session.record(
        	    session.findPlayer(piece.color()).name()
        	    + " answered "
            + (correct ? "correctly" : "incorrectly")
            + " ("
            + question.difficulty().name().toLowerCase(java.util.Locale.ROOT)
            + "). "
            + move.message()
            + "."
        );
    }



    MoveFeedback resolveOpponentQuestion(
        GameSession session,
        String pieceId,
        Question question,
        boolean correct) {
        return resolveOpponentQuestion(session, pieceId, question, correct, options -> 0);
    }

    MoveFeedback resolveOpponentQuestion(GameSession session, String pieceId, Question question,
                                                boolean correct, RouteSelector chooser) {
    Piece piece = Objects.requireNonNull(
        session.findPiece(pieceId)
    );

    if (!session.hasTemporaryEffectPlayer()
            || session.effectPlayerIndex() == null
            || session.players()
                .get(session.effectPlayerIndex())
                .color() != piece.color()) {

        throw new IllegalStateException(
            "No authorized opponent effect for this piece"
        );
    }

    int steps = question.movementReward();
    MoveFeedback move = correct
        ? shiftPiece(session, piece, steps, chooser)
        : moveBackward(session, piece, steps);

    session.record(
        session.findPlayer(piece.color()).name()
        + " answered "
        + (correct ? "correctly" : "incorrectly")
        + " ("
        + question.difficulty().name().toLowerCase(java.util.Locale.ROOT)
        + "). "
        + move.message()
        + "."
    );
    return move;
}

    public SurpriseFeedback applySurprise(
            GameSession session,
            String pieceId,
            SurpriseOutcome outcome,
            Random random) {

        Piece piece = Objects.requireNonNull(
            session.findPiece(pieceId)
        );

        boolean isCurrentPlayer =
                piece.color() == session.current().color();

        boolean isAuthorizedEffectPlayer =
                session.hasTemporaryEffectPlayer()
                && session.effectPlayerIndex() != null
                && session.players()
                    .get(session.effectPlayerIndex())
                    .color() == piece.color();

        if (!isCurrentPlayer && !isAuthorizedEffectPlayer) {
            throw new IllegalArgumentException("Wrong player");
        }

        String text;
        String square = null;

        switch (outcome) {

        case DIRECT_FINISH -> {
            new DirectFinishCommand(this, session, piece).execute();

            text = "Surprise: Direct finish! Piece "
                + (piece.number() + 1)
                + " reached HOME.";
        }

        case OPPONENT_BACKWARD -> {
            throw new IllegalStateException(
                "OPPONENT_BACKWARD requires player selection in GameController"
            );
        }

            case RETURN_TO_CASTLE -> {
                new ReturnToCastleCommand(piece).execute();

                text = "Surprise: Piece "
                    + (piece.number() + 1)
                    + " returned to the castle!";
            }

            case BACKWARD_THREE -> {
                BackwardThreeCommand command =
                    new BackwardThreeCommand(this, session, piece);

                command.execute();

                MoveFeedback adjusted = command.getResult();

                square = adjusted.steps() == 0
                    ? null : adjusted.squareId();

                text = "Surprise: "
                    + Math.abs(adjusted.steps())
                    + " squares backward.";
            }

            case LOSE_NEXT_TURN -> {

            	new LoseNextTurnCommand(session, piece.color()).execute();
               

            	text = "Surprise: "
            	        + session.findPlayer(piece.color()).name()
            	        + " loses their next turn!";
            }

            case ULTRABOOST -> {

            	new UltraBoostCommand(session).execute();

                text = "Surprise: Immediate UltraBoost "
                    + "extra roll granted!";
            }

            default -> throw new IllegalArgumentException(
                "Unknown outcome"
            );
        }

        session.record(text);

        return new SurpriseFeedback(
            outcome,
            text,
            square
        );
    }
    public void beginOpponentEffect(
            GameSession session,
            String opponentPieceId) {

        Piece piece = Objects.requireNonNull(
            session.findPiece(opponentPieceId),
            "Opponent piece not found"
        );

        int opponentIndex = -1;

        for (int i = 0; i < session.players().size(); i++) {
            if (session.players().get(i).color() == piece.color()) {
                opponentIndex = i;
                break;
            }
        }

        if (opponentIndex < 0) {
            throw new IllegalStateException("Opponent player not found");
        }

        if (opponentIndex == session.currentIndex()) {
            throw new IllegalArgumentException(
                "Effect target must be an opponent"
            );
        }

        session.beginTemporaryEffect(opponentIndex);
    }
    public void finishOpponentEffect(GameSession session) {
        if (!session.hasTemporaryEffectPlayer()) {
            throw new IllegalStateException(
                "No temporary opponent effect to finish"
            );
        }

        session.endTemporaryEffect();
    }
    /**
     * Completes a move after special effects are resolved.
     */
    public void completeMove(GameSession session) {
        if (session.phase() == GameSession.Phase.FINISHED) return;

        // A surprise UltraBoost must run before any queued regular bonus.
        if (session.isUltraNextRoll()) {
            prepareNextRoll(session, "Immediate surprise UltraBoost roll!");
            return;
        }
        if (session.pendingExtraRolls() > 0 && !session.current().hasFinished()) {
            session.pendingExtraRolls(session.pendingExtraRolls() - 1);
            prepareNextRoll(session, session.current().name() + " gets an extra roll!");
            return;
        }
        if (session.hasTemporaryEffectPlayer()) {
            session.endTemporaryEffect();

            // The suspended player's move was already performed.
            // Finish that move instead of returning to SELECT_PIECE.
            completeMove(session);
            return;
        }

        advanceTurn(session);
    }

    private void prepareNextRoll(GameSession session, String message) {
        session.phase(GameSession.Phase.ROLL);
        session.dice(null);
        session.surpriseRollInProgress(false);
        session.mutableLegalMoves().clear();
        session.status(message);
    }

    public void pass(GameSession session) {

        requirePhase(
            session,
            GameSession.Phase.SELECT_PIECE
        );

        if (!session.legalPieceIds().isEmpty()) {
            throw new IllegalStateException(
                "Select a legal piece instead of passing"
            );
        }

        session.record(
            session.current().name()
            + " has no legal move."
        );

        completeMove(session);
    }

    /** The current player ran out of time: the rest of the turn is skipped. */
    public void timeOut(GameSession session) {
        if (session.phase() == GameSession.Phase.FINISHED) {
            return;
        }
        session.record(
            session.current().name()
            + " ran out of time — turn skipped."
        );
        if (session.hasTemporaryEffectPlayer()) {
            session.ultraNextRoll(false);
            session.pendingExtraRolls(0);
            completeMove(session);
        } else {
            advanceTurn(session);
        }
    }

    private void advanceTurn(GameSession session) {

        session.dice(null);
        session.ultraNextRoll(false);
        session.pendingExtraRolls(0);
        session.surpriseRollInProgress(false);
        session.mutableLegalMoves().clear();
        session.consecutiveSixes(0);

        PlayerColor[] clockwise = PlayerColor.values();
        int currentColor = session.current().color().ordinal();
        if (session.difficulty() == Difficulty.THUNDER) ThunderEffects.endTurn(session);
        for (int offset = 1; offset <= clockwise.length * 2; offset++) {
            Player player = session.findPlayer(clockwise[(currentColor + offset) % clockwise.length]);
            if (player == null || player.hasFinished()) {
                continue;
            }

            if (session.mutableSkips().remove(player.color())) {

                session.record(
                    player.name()
                    + " forfeits their turn (surprise penalty)."
                );

                continue;
            }

            session.currentPlayer(session.players().indexOf(player));
            session.turn(session.turn() + 1);
            if (session.difficulty() == Difficulty.THUNDER) ThunderEffects.startTurn(session);
            session.phase(GameSession.Phase.ROLL);

            session.status(
                player.name() + "'s turn — roll the dice."
            );

            return;
        }

        
        


     throw new IllegalStateException("No eligible player found");
    }
    void finishPieceDirectly(GameSession session, Piece piece) {
        piece.place(
            session.board(),
            piece.route(session.board()).size() - 1
        );

        registerFinish(session, session.findPlayer(piece.color()));
    }
    private void registerFinish(
            GameSession session,
            Player player) {

        if (!player.hasFinished()
                || session.ranking().contains(player.color())) {
            return;
        }

        session.mutableRanking().add(player.color());

        session.record(
            player.name()
            + " finished in place "
            + session.ranking().size()
            + "!"
        );

        if (session.ranking().size()
                == session.players().size() - 1) {

            for (Player last : session.players()) {

                if (!session.ranking().contains(last.color())) {
                    session.mutableRanking().add(last.color());
                }
            }

            session.phase(GameSession.Phase.FINISHED);

            session.record(
                "Game over! Winner: "
                + session.findPlayer(
                    session.ranking().get(0)
                  ).name()
                + "."
            );
        }
    }

    private static void requirePhase(
            GameSession session,
            GameSession.Phase phase) {

        if (session.phase() != phase) {

            throw new IllegalStateException(
                "Expected " + phase
                + ", got " + session.phase()
            );
        }
    }

    private static int firstBlockedStep(
            List<String> path,
            int atIndex,
            int movement,
            Set<String> blocked) {

        for (int step = 1; step <= movement; step++) {

            if (blocked.contains(path.get(atIndex + step))) {
                return step;
            }
        }

        return 0;
    }

    public static Set<String> opponentDoubleBlocks(
            GameSession session,
            PlayerColor color) {

        Set<String> blocked = new HashSet<>();
        Board board = session.board();

        for (Player player : session.players()) {

            if (player.color() == color) {
                continue;
            }

            Map<String, Integer> counts = new HashMap<>();

            for (Piece piece : player.pieces()) {

                if (piece.state() != Piece.State.CASTLE
                        && piece.state() != Piece.State.FINISHED) {

                    counts.merge(
                        piece.squareId(board),
                        1,
                        Integer::sum
                    );
                }
            }

            counts.forEach((square, total) -> {
                if (total >= 2) {
                    blocked.add(square);
                }
            });
        }

        return blocked;
    }

    List<String> captureOpponents(
            GameSession session,
            Piece piece) {

        List<String> captures = new ArrayList<>();

        if (piece.state() == Piece.State.CASTLE
                || piece.state() == Piece.State.FINISHED) {
            return captures;
        }

        for (Piece captured : captureTargets(session, piece, piece.squareId(session.board()))) {
            captured.returnCastle();
            captures.add(session.findPlayer(captured.color()).name() + "'s " + (captured.number() + 1));
        }
        return captures;
    }

    private static List<Piece> captureTargets(GameSession session, Piece piece, String square) {
        List<Piece> captures = new ArrayList<>();
        Board board = session.board();
        if (board.isSafe(square)) {
            return captures;
        }

        for (Player opponent : session.players()) {

            if (opponent.color() == piece.color()) {
                continue;
            }

            List<Piece> occupying = new ArrayList<>();

            for (Piece target : opponent.pieces()) {

                if ((target.state() == Piece.State.TRACK
                        || target.state() == Piece.State.HOME)
                        && square.equals(
                            target.squareId(board)
                        )) {

                    occupying.add(target);
                }
            }

            if (occupying.size() == 1) {

                captures.add(occupying.get(0));
            }
        }

        return captures;
    }
}
