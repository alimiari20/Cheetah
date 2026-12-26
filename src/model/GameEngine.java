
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

        int count = validatePlayerCount(names);
        return start(
            difficulty,
            names,
            starterIndex,
            Arrays.asList(PlayerColor.values())
                  .subList(0, count)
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

        validatePlayers(difficulty, names, starterIndex, selectedColors);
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

        validatePlayers(difficulty, names, starterIndex, selectedColors);
        if (random == null) {
            throw new IllegalArgumentException("A random source is required");
        }

        return createSession(
            boards.createGameBoard(difficulty, random),
            names,
            starterIndex,
            selectedColors
        );
    }

    private static int validatePlayerCount(List<String> names) {
        if (names == null || names.size() < 2
                || names.size() > 4) {
            throw new IllegalArgumentException(
                "Choose 2 to 4 players"
            );
        }
        return names.size();
    }

    private static void validatePlayers(
            Difficulty difficulty,
            List<String> names,
            int starterIndex,
            List<PlayerColor> selectedColors) {
        int count = validatePlayerCount(names);
        if (difficulty == null) {
            throw new IllegalArgumentException("Choose a difficulty");
        }
        if (selectedColors == null
                || selectedColors.size() != count
                || new HashSet<>(selectedColors).size()
                    != selectedColors.size()
                || selectedColors.stream()
                    .anyMatch(Objects::isNull)) {

            throw new IllegalArgumentException(
                "Each player must have a unique color"
            );
        }

        if (starterIndex < 0 || starterIndex >= count) {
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

    /**
     * Turns a new match into the team mode: nobody captures a teammate, a cheetah moved by the computer hunts
     * everybody, and the players win or lose together. Every other rule of the board stays the same.
     */
    public static void releaseCheetah(GameSession session, Random random) {
        if (session.turn() != 1 || session.dice() != null || session.cheetah() != null) {
            throw new IllegalStateException("The cheetah joins only before a match begins");
        }
        session.cheetah(new CheetahHunt(session.board(), random));
    }

    /** The cheetah runs when every player has had a turn. Returns whether it has won the match. */
    private static boolean cheetahWinsRound(GameSession session) {
        CheetahHunt cheetah = session.cheetah();
        List<String> caught = cheetah.run(session).caught();
        for (String id : caught) {
            Piece piece = session.findPiece(id);
            session.record("The cheetah caught " + session.findPlayer(piece.color()).name() + "'s piece "
                    + (piece.number() + 1) + ". Hearts left: " + cheetah.livesLeft() + ".");
        }
        if (cheetah.hasWon()) {
            endMatch(session);
            session.record("Game over! The cheetah won.");
            return true;
        }
        cheetah.planNextRun(session);
        return false;
    }

    /**
     * "Opponent backward" in the team mode: the only opponent is the cheetah, so it goes back the way it came,
     * the same number of squares as an opponent's piece would. Nobody has to choose a piece.
     */
    public SurpriseFeedback pushCheetahBack(GameSession session, String pieceId, Random random) {
        return pushCheetahBack(session, pieceId, random.nextInt(6) + 1);
    }

    /** The same with a die that was already rolled, so that the player can see it. */
    public SurpriseFeedback pushCheetahBack(GameSession session, String pieceId, int die) {
        Objects.requireNonNull(session.cheetah(), "cheetah");
        session.consumeSurprise(session.findPiece(pieceId));
        int steps = session.cheetah().goBack(session,
                OpponentBackwardCommand.backwardDistance(die));
        String text = steps == 0 ? "Surprise: The cheetah stays where it is."
                : steps == 1 ? "Surprise: The cheetah goes back one square!"
                : "Surprise: The cheetah goes back " + steps + " squares!";
        session.record(text);
        return new SurpriseFeedback(SurpriseOutcome.OPPONENT_BACKWARD, text, null);
    }

    public DiceRoll roll(GameSession session, Random random) {
        requirePhase(session, GameSession.Phase.ROLL);
        Objects.requireNonNull(random, "random");
        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();
        session.clearArrival();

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

    /** The rule that stops a hero of the current player from moving with this roll. */
    public enum MoveBlock {
        CASTLE_NEEDS_SIX, START_BLOCKED, NO_MOVEMENT, EXACT_ROLL_HOME, BLOCK_AHEAD, FULL_MOVE_FIRST, FINISHED
    }

    /**
     * Why a hero of the current player cannot be picked now, using the same checks as
     * {@link #calculateLegalMoves}; null when it can move or when no roll is waiting for a move.
     */
    public static MoveBlock moveBlock(GameSession session, Piece piece) {
        DiceRoll dice = session.dice();
        if (dice == null || session.phase() != GameSession.Phase.SELECT_PIECE
                || session.consecutiveSixes() >= 3
                || piece.color() != session.current().color()
                || session.legalPieceIds().contains(piece.id())) {
            return null;
        }
        if (piece.state() == Piece.State.FINISHED) return MoveBlock.FINISHED;
        if (piece.state() == Piece.State.CASTLE) {
            return dice.regular() == 6 ? MoveBlock.START_BLOCKED : MoveBlock.CASTLE_NEEDS_SIX;
        }
        List<String> track = session.board().path(piece.color());
        int movement = calculatedSteps(session, piece);
        if (movement <= 0) return MoveBlock.NO_MOVEMENT;
        if (piece.pathIndex() + movement >= track.size()) return MoveBlock.EXACT_ROLL_HOME;
        if (firstBlockedStep(track, piece.pathIndex(), movement,
                opponentDoubleBlocks(session, piece.color())) == 1) {
            return MoveBlock.BLOCK_AHEAD;
        }
        return MoveBlock.FULL_MOVE_FIRST;
    }

    private static int landingIndex(GameSession session, Piece piece) {
        if (!session.legalPieceIds().contains(piece.id())) {
            throw new IllegalArgumentException("A preview requires a legal move");
        }
        if (piece.state() == Piece.State.CASTLE) return 0;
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
        boolean hasFullOnBoardMove = false;

        for (Piece piece : current.pieces()) {
            if (piece.state() == Piece.State.FINISHED) {
                continue;
            }

            if (piece.state() == Piece.State.CASTLE) {
                if (canExitCastle(session, current, dice, blocked)) {
                    full.add(piece.id());
                }
                continue;
            }

            int movement = stepsFor(session, piece);
            if (!isMoveWithinTrack(piece, movement, track)) {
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
                hasFullOnBoardMove = true;
            } else if (firstBlocked > 1) {
                truncated.add(piece.id());
            }
        }

        if (full.isEmpty()) {
            return truncated;
        }
        // On a six with any dice, a castle exit can coexist with a block-limited move.
        if (!hasFullOnBoardMove) {
            full.addAll(truncated);
        }
        return full;
    }

    /**
     * A piece must move forward and may land at most on the last square of its track:
     * finishing needs an exact roll, so a move past the end is not legal.
     */
    private static boolean isMoveWithinTrack(
            Piece piece,
            int movement,
            List<String> track) {

        return movement > 0
                && piece.pathIndex() + movement < track.size();
    }

    /**
     * A castle piece may enter the board on a regular six, unless an opponent's
     * double block occupies the player's start square.
     */
    private static boolean canExitCastle(
            GameSession session,
            Player player,
            DiceRoll dice,
            Set<String> blocked) {

        return dice.regular() == 6
                && !blocked.contains(session.board().start(player.color()));
    }

    public MoveFeedback move(GameSession session, String pieceId) {

        requirePhase(
            session,
            GameSession.Phase.SELECT_PIECE
        );
        session.requireNoPendingSurprise();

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
        int origin = piece.pathIndex();
        List<String> captures = List.of();

        boolean wasCastle =
            piece.state() == Piece.State.CASTLE;

        if (wasCastle) {

            piece.place(board, 0);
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

            captures = captureOpponents(session, piece);
        }

        session.mutableLegalMoves().clear();

        String position = piece.squareId(board);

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
        session.recordArrival(piece, origin);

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
        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();
        if (session.phase() == GameSession.Phase.FINISHED
                || piece == null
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
        if (delta > path.size() - 1 - old) {
            return new MoveFeedback("Shifted 0 squares", null, 0, List.of(), false);
        }

        Set<String> blocked = opponentDoubleBlocks(
            session,
            piece.color()
        );

        int index = shiftedIndex(path, old, delta, blocked);
        if (index != old) session.clearArrival();
        piece.place(board, index);

        // A piece that did not actually move (blocked at once, or a 0 shift) captures nobody.
        List<String> captures = index == old ? List.of() : captureOpponents(session, piece);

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

    private static int shiftedIndex(List<String> path, int index, int delta, Set<String> blocked) {
        int direction = Integer.compare(delta, 0);
        for (int i = 0; i < Math.abs(delta); i++) {
            int candidate = index + direction;
            if (candidate < 0 || candidate >= path.size() || blocked.contains(path.get(candidate))) break;
            index = candidate;
            if (index == path.size() - 1) break;
        }
        return index;
    }

    public Set<String> eligibleOpponentBackwardTargets(GameSession session, int die) {
        int required = OpponentBackwardCommand.backwardDistance(die);
        Set<String> full = new LinkedHashSet<>();
        Set<String> partial = new LinkedHashSet<>();
        for (Player player : session.players()) {
            if (player == session.current()) continue;
            Set<String> blocked = opponentDoubleBlocks(session, player.color());
            for (Piece piece : player.pieces()) {
                if (piece.state() != Piece.State.TRACK) continue;
                var path = piece.route(session.board());
                int destination = shiftedIndex(path, piece.pathIndex(), -required, blocked);
                int steps = piece.pathIndex() - destination;
                if (steps == 0) continue;
                (steps == required ? full : partial).add(piece.id());
            }
        }
        return Collections.unmodifiableSet(full.isEmpty() ? partial : full);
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
        session.requireNoPendingSurprise();
        if (question.difficulty() != questionLandingDifficulty(session, pieceId)) {
            throw new IllegalArgumentException("Question difficulty does not match the square.");
        }
        if (question.choices().size() != 4) throw new IllegalArgumentException("A question requires four answers.");
        return session.openQuestion(session.findPiece(pieceId), question);
    }

    public GameEvent.QuestionAnswered applyPendingQuestion(GameSession session, String pieceId,
            GameSession.PendingQuestion pending) {
        if (pending == null) throw new IllegalStateException("No active question for this submission.");
        if (questionLandingDifficulty(session, pieceId) != pending.question().difficulty()) {
            throw new IllegalArgumentException("Question difficulty does not match the square.");
        }
        var answer = session.consumeAnswer(pending, session.findPiece(pieceId));
        Piece piece = session.findPiece(pieceId);
        int origin = piece.pathIndex();
        resolveQuestion(session, pieceId, answer.question(), answer.correct());
        session.recordArrival(piece, origin);
        if (session.rewards()!=null) session.rewards().accepted(answer);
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
            ? shiftPiece(session, piece, steps)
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
        ? shiftPiece(session, piece, steps)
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

        Objects.requireNonNull(outcome, "outcome");
        if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) {
            throw new IllegalStateException("Opponent Backward requires a pending selection");
        }
        Piece piece = session.findPiece(pieceId);
        session.consumeSurprise(piece);

        var result = executeSurprise(session, piece, SurpriseCommands.immediate(this, session, piece, outcome));
        String text = SurpriseFeedbackText.describe(outcome, piece, session, result);
        session.record(text);
        String square = result.movement().filter(move -> move.steps() != 0)
                .map(MoveFeedback::squareId).orElse(null);
        return new SurpriseFeedback(outcome, text, square);
    }

    /** A single execution approved by the engine after validating the arrival or selection. */
    static final class SurpriseExecution {
        private final GameSession session;
        private SurpriseCommand command;

        private SurpriseExecution(GameSession session, SurpriseCommand command) {
            this.session = session;
            this.command = command;
        }

        SurpriseCommand claim(GameSession invoker) {
            if (session != invoker || command == null) {
                throw new IllegalStateException("No authorized surprise execution for this session");
            }
            SurpriseCommand approved = command;
            command = null;
            return approved;
        }
    }

    private SurpriseCommand.Result executeSurprise(GameSession session, Piece piece, SurpriseCommand command) {
        int origin = piece.pathIndex();
        var result = session.executeSurprise(new SurpriseExecution(session, command));
        if (result.movement().isPresent()) session.recordArrival(piece, origin);
        return result;
    }

    public record OpponentBackwardSelection(int die, Set<String> targets) {
        public OpponentBackwardSelection {
            targets = Collections.unmodifiableSet(new LinkedHashSet<>(targets));
        }
    }

    public OpponentBackwardSelection beginOpponentBackward(GameSession session, String pieceId, Random random) {
        Objects.requireNonNull(random, "random");
        Piece trigger = session.findPiece(pieceId);
        session.requireSurpriseArrival(trigger);
        int die = random.nextInt(6) + 1;
        var choice = new OpponentBackwardSelection(die, eligibleOpponentBackwardTargets(session, die));
        session.openOpponentSelection(trigger, choice);
        return choice;
    }

    public MoveFeedback applyOpponentBackward(GameSession session, String targetId) {
        var choice = session.opponentSelection().choice();
        if (!choice.targets().contains(targetId)
                || !eligibleOpponentBackwardTargets(session, choice.die()).contains(targetId)) {
            throw new IllegalArgumentException("Ineligible Opponent Backward target");
        }
        Piece target = session.findPiece(targetId);
        SurpriseCommand command = SurpriseCommands.opponentBackward(this, session, target, choice.die());
        session.closeOpponentSelection();
        return executeSurprise(session, target, command).movement().orElseThrow();
    }

    public void beginOpponentEffect(
            GameSession session,
            String opponentPieceId) {

        if (session.phase() == GameSession.Phase.FINISHED) {
            throw new IllegalStateException("Cannot start an opponent effect in a finished game");
        }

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

        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();
        session.clearArrival();
        session.endTemporaryEffect();
    }
    /**
     * Completes a move after special effects are resolved.
     */
    public void completeMove(GameSession session) {
        if (session.phase() == GameSession.Phase.FINISHED) return;
        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();
        if (session.phase() == GameSession.Phase.SELECT_PIECE && !session.legalPieceIds().isEmpty()) {
            throw new IllegalStateException("Select a legal piece before completing the move");
        }
        session.clearArrival();

        // A surprise UltraBoost must run before any queued regular bonus.
        if (session.isUltraNextRoll()) {
            prepareNextRoll(session, "Immediate surprise UltraBoost roll!");
            return;
        }
        if (canUseExtraRoll(session)) {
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

    /** The current player has an earned extra roll waiting and still has pieces to move. */
    private static boolean canUseExtraRoll(GameSession session) {
        return session.pendingExtraRolls() > 0 && !session.current().hasFinished();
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
        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();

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
        session.requireNoPendingSurprise();
        session.requireNoPendingQuestion();
        session.clearArrival();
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

        resetTurnState(session);

        PlayerColor[] clockwise = PlayerColor.values();
        int currentColor = session.current().color().ordinal();
        // A round ends when the turn comes back to the seat that opened the match, also if that player has finished.
        boolean roundPending = session.cheetah() != null;
        for (int offset = 1; offset <= clockwise.length * 2; offset++) {
            Player player = session.findPlayer(clockwise[(currentColor + offset) % clockwise.length]);
            if (roundPending && player == session.players().get(0)) {
                roundPending = false;
                if (cheetahWinsRound(session)) return;
            }
            if (!isStillPlaying(player)) {
                continue;
            }

            if (session.consumeSkippedTurn(player.color())) {

                session.record(
                    player.name()
                    + " forfeits their turn (surprise penalty)."
                );

                continue;
            }

            session.currentPlayer(session.players().indexOf(player));
            session.turn(session.turn() + 1);
            session.phase(GameSession.Phase.ROLL);

            session.status(
                player.name() + "'s turn — roll the dice."
            );

            return;
        }

        
        


     throw new IllegalStateException("No eligible player found");
    }

    /** A color that is in this match (not an empty seat) whose player has not finished yet. */
    private static boolean isStillPlaying(Player player) {
        return player != null && !player.hasFinished();
    }

    /** Clears the dice, pending rolls, legal moves and six counter before the next player's turn. */
    private static void resetTurnState(GameSession session) {
        session.dice(null);
        session.ultraNextRoll(false);
        session.pendingExtraRolls(0);
        session.surpriseRollInProgress(false);
        session.mutableLegalMoves().clear();
        session.consecutiveSixes(0);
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

        if (session.cheetah() != null) {       // one team, no places: the match goes on until every hero is Home
            session.record(player.name() + " brought all four heroes Home!");
            if (session.ranking().size() == session.players().size()) {
                endMatch(session);
                session.record("Game over! The team won.");
            }
            return;
        }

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

            endMatch(session);

            session.record(
                "Game over! Winner: "
                + session.findPlayer(
                    session.ranking().get(0)
                  ).name()
                + "."
            );
        }
    }

    private static void endMatch(GameSession session) {
        session.phase(GameSession.Phase.FINISHED);
        // The match is over: no extra roll, surprise UltraBoost roll or selectable piece is left waiting.
        session.pendingExtraRolls(0);
        session.ultraNextRoll(false);
        session.mutableLegalMoves().clear();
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
        if (session.cheetah() != null || board.isSafe(square)) {   // teammates share a square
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
