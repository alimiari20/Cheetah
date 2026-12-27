package model;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** The single source of truth for one match. */
public final class GameSession implements GameSubject {
    private static final System.Logger OBSERVER_LOG = System.getLogger(GameSession.class.getName());
    public enum Phase { ROLL, SELECT_PIECE, FINISHED }
    private final Board board;
    private MatchRewards rewards;

    public void attachProfiles(Map<PlayerColor,PlayerProfile> seats) {
        if (seats.isEmpty()) return;
        if (cheetah!=null || rewards!=null || phase==Phase.FINISHED) throw new IllegalStateException();
        seats.forEach((color,profile) -> {
            var player = findPlayer(color);
            if (player==null || !player.name().equals(profile.name())) throw new IllegalArgumentException();
        });
        rewards = new MatchRewards(seats);
        addObserver(rewards);
    }

    public ShopItem appearance(PlayerColor color) { return rewards==null ? null : rewards.look(color); }
    MatchRewards rewards() { return rewards; }
    public void profileControl(PlayerColor color, AiLevel control) {
        if (rewards!=null && !ranking.contains(color)) rewards.control(color,control.automated());
    }
    private final List<Player> players;
    private final Instant started = Instant.now();
    private Instant finished;
    private long pausedMillis;   // paused time already closed by resumeClock
    private Instant pausedAt;    // set while the pause screen is open
    private final List<String> events = new ArrayList<>();
    private final List<PlayerColor> ranking = new ArrayList<>();
    private final EnumSet<PlayerColor> skips = EnumSet.noneOf(PlayerColor.class);
    private final Set<String> legalPieceIds = new LinkedHashSet<>();
    // Read-only live views, made once: they always show the current contents of the collections above.
    private final List<String> eventsView = Collections.unmodifiableList(events);
    private final List<PlayerColor> rankingView = Collections.unmodifiableList(ranking);
    private final Set<String> legalPieceIdsView = Collections.unmodifiableSet(legalPieceIds);
    private int currentPlayer = 0;
    private int turn = 1;
    private int consecutiveSixes = 0;
    private Phase phase = Phase.ROLL;
    private DiceRoll dice;
    private boolean ultraNextRoll;
    // Earned normal extra rolls wait while immediate surprise rolls resolve.
    private int pendingExtraRolls;
    private boolean surpriseRollInProgress;
    private final Deque<Integer> effectPlayerStack = new ArrayDeque<>();
    private record TurnState(
            int currentPlayer,
            int turn,
            int consecutiveSixes,
            Phase phase,
            DiceRoll dice,
            boolean ultraNextRoll,
            int pendingExtraRolls,
            boolean surpriseRollInProgress,
            Set<String> legalPieceIds,
            String status
    ) {
        boolean hasPendingRoll() {
            return ultraNextRoll || pendingExtraRolls > 0;
        }

        TurnState withoutNextRoll() {
            return new TurnState(currentPlayer, turn, consecutiveSixes, phase, dice, false,
                    ultraNextRoll ? pendingExtraRolls : pendingExtraRolls - 1,
                    surpriseRollInProgress, legalPieceIds, status);
        }
    }

    private final List<TurnState> suspendedTurns = new ArrayList<>();
    private CheetahHunt cheetah;   // only in the team mode; null in an ordinary match

    /** The cheetah everyone plays against together, or null in an ordinary match. */
    public CheetahHunt cheetah() { return cheetah; }
    void cheetah(CheetahHunt value) { cheetah = value; }

    void suspendCurrentTurn() {
        suspendedTurns.add(new TurnState(
                currentPlayer, turn, consecutiveSixes, phase, dice, ultraNextRoll, pendingExtraRolls,
                surpriseRollInProgress, new LinkedHashSet<>(legalPieceIds), status));
    }

    void resumeSuspendedTurn() {
        if (suspendedTurns.isEmpty()) {
            throw new IllegalStateException("No suspended turn to resume");
        }
        TurnState saved = suspendedTurns.remove(suspendedTurns.size() - 1);

        currentPlayer = saved.currentPlayer();
        turn = saved.turn();
        consecutiveSixes = saved.consecutiveSixes();
        phase = saved.phase();
        dice = saved.dice();
        ultraNextRoll = saved.ultraNextRoll();
        pendingExtraRolls = saved.pendingExtraRolls();
        surpriseRollInProgress = saved.surpriseRollInProgress();

        legalPieceIds.clear();
        legalPieceIds.addAll(saved.legalPieceIds());
        status = saved.status();
    }

    private String status = "Roll the dice to begin!";
    private final Set<GameObserver> observers = new LinkedHashSet<>();
    private java.util.function.Consumer<String> replayObserver;

    GameSession(Board board, List<Player> players) {
        this.board = board;
        this.players = List.copyOf(players);
        record("New " + board.difficulty().label() + " game with " + players.size() + " players.");
    }

    /** Copy state on the match owner thread. No model objects escape to the storage worker. */
    public Properties checkpoint(Map<PlayerColor,AiLevel> controls,Map<Integer,AiLevel> delegated) {
        var fields = new Properties();
        fields.setProperty("format","1");
        if (rewards!=null) rewards.checkpoint(fields);
        fields.setProperty("current",Integer.toString(currentPlayer));
        fields.setProperty("turn",Integer.toString(turn));
        fields.setProperty("phase",phase.name());
        fields.setProperty("dice",Objects.toString(dice,""));
        fields.setProperty("sixes",Integer.toString(consecutiveSixes));
        fields.setProperty("ultra",Boolean.toString(ultraNextRoll));
        fields.setProperty("extra",Integer.toString(pendingExtraRolls));
        fields.setProperty("surpriseRoll",Boolean.toString(surpriseRollInProgress));
        fields.setProperty("effects",effectPlayerStack.toString());
        var substitutes=new java.util.TreeMap<Integer,String>();   // the constant names, like the seats: not their labels
        delegated.forEach((seat,level)->substitutes.put(seat,level.name()));
        fields.setProperty("delegated",substitutes.toString());
        fields.setProperty("status",status);
        fields.setProperty("skips",skips.toString());
        fields.setProperty("legal",legalPieceIds.toString());
        fields.setProperty("ranking",ranking.toString());
        fields.setProperty("pausedAt",Objects.toString(pausedAt,""));
        fields.setProperty("pausedMillis",Long.toString(pausedMillis));
        for (int i=0;i<players.size();i++) {
            var player=players.get(i);
            String key="seat."+i+".";
            fields.setProperty(key+"name",player.name());
            fields.setProperty(key+"color",player.color().name());
            fields.setProperty(key+"control",controls.getOrDefault(player.color(),AiLevel.HUMAN).name());
            for (Piece piece : player.pieces()) {
                fields.setProperty(piece.id()+".position",Integer.toString(piece.pathIndex()));
                fields.setProperty(piece.id()+".state",piece.state().name());
            }
        }
        for (int i=0;i<suspendedTurns.size();i++)
            fields.setProperty("suspended."+i,suspendedTurns.get(i).toString());
        for (int i=0;i<events.size();i++) fields.setProperty("event."+i,events.get(i));
        if (arrivedPiece!=null) fields.setProperty("arrival",arrivedPiece.id());
        if (arrivalSquare!=null) fields.setProperty("square",arrivalSquare);
        if (opponentSelection!=null) {
            fields.setProperty("opponent.trigger",opponentSelection.trigger().id());
            fields.setProperty("opponent.square",opponentSelection.square());
            fields.setProperty("opponent.die",Integer.toString(opponentSelection.choice().die()));
            fields.setProperty("opponent.targets",opponentSelection.choice().targets().toString());
        }
        if (pendingQuestion!=null) {
            fields.setProperty("question",pendingQuestion.question.id());
            fields.setProperty("question.piece",pendingQuestion.piece.id());
            for (int i=0;i<pendingQuestion.question.choices().size();i++)
                fields.setProperty("choice."+i,pendingQuestion.question.choices().get(i));
            if (pendingQuestion.answer!=null)
                fields.setProperty("selected",Integer.toString(pendingQuestion.answer.selected()));
        }
        return fields;
    }

    public Board board() { return board; }
    public Difficulty difficulty() { return board.difficulty(); }
    public List<Player> players() { return players; }
    public Player current() { return players.get(currentPlayer); }
    public int currentIndex() { return currentPlayer; }
    public int turn() { return turn; }
    public int consecutiveSixes() { return consecutiveSixes; }
    public Phase phase() { return phase; }
    public DiceRoll dice() { return dice; }
    public boolean isUltraNextRoll() { return ultraNextRoll; }
    public int pendingExtraRolls() { return pendingExtraRolls; }
    public boolean isSurpriseRollInProgress() { return surpriseRollInProgress; }
    public String status() { return status; }
    

    public boolean hasTemporaryEffectPlayer() {
        return !effectPlayerStack.isEmpty();
    }

    public int temporaryEffectDepth() { return effectPlayerStack.size(); }

    public Integer effectPlayerIndex() {
        return effectPlayerStack.peek();
    }
    public List<String> events() { return eventsView; }
    public Set<String> legalPieceIds() { return legalPieceIdsView; }
    public List<PlayerColor> ranking() { return rankingView; }
    public Instant started() { return started; }
    Instant finished() { return finished; }

    /** Stops the game clock while the pause screen is open. A second call changes nothing. */
    public void pauseClock(Instant now) {
        if (pausedAt == null && finished == null) pausedAt = Objects.requireNonNull(now);
    }

    /** Starts the game clock again and adds the paused time to the total. */
    public void resumeClock(Instant now) {
        if (pausedAt == null) return;
        pausedMillis += Math.max(0, Duration.between(pausedAt, Objects.requireNonNull(now)).toMillis());
        pausedAt = null;
    }

    public boolean clockPaused() { return pausedAt != null; }

    /**
     * Time actually played: from the start to the end of the match (or to {@code now} while it
     * is running), without the paused time. The on-screen clock and the history file both use it.
     */
    public Duration playTime(Instant now) {
        Instant end = finished != null ? finished : Objects.requireNonNull(now);
        long paused = pausedMillis + (pausedAt == null ? 0 : Math.max(0, Duration.between(pausedAt, end).toMillis()));
        return Duration.ofMillis(Math.max(0, Duration.between(started, end).toMillis() - paused));
    }

    @Override public synchronized void addObserver(GameObserver observer) {
        observers.add(Objects.requireNonNull(observer));
    }

    @Override public synchronized void removeObserver(GameObserver observer) {
        observers.remove(observer);
    }

    private final Deque<GameEvent> queuedEvents = new ArrayDeque<>();
    private boolean deliveringEvents;

    /** Publishes on the session owner's thread (the EDT in desktop play). */
    @Override public void notifyObservers(GameEvent event) {
        queuedEvents.addLast(Objects.requireNonNull(event));
        if (deliveringEvents) return;
        deliveringEvents = true;
        try {
            while (!queuedEvents.isEmpty()) {
                deliverToObservers(queuedEvents.removeFirst());
            }
        } finally {
            queuedEvents.clear();
            deliveringEvents = false;
        }
    }

    /** Sends one event to every observer registered now; a failing observer does not stop the others. */
    private void deliverToObservers(GameEvent event) {
        for (GameObserver observer : observerSnapshot()) {
            try {
                observer.update(event);
            } catch (RuntimeException failure) {
                OBSERVER_LOG.log(System.Logger.Level.WARNING, "Game observer failed ({0}).",
                        failure.getClass().getSimpleName());
            }
        }
    }

    private synchronized List<GameObserver> observerSnapshot() {
        return List.copyOf(observers);
    }

    private PendingQuestion pendingQuestion;
    private Piece arrivedPiece;
    private String arrivalSquare;
    private OpponentSelection opponentSelection;
    private SurpriseCommand authorizedCommand;

    record OpponentSelection(Piece trigger, String square, GameEngine.OpponentBackwardSelection choice) {}

    void recordArrival(Piece piece, int origin) {
        if (piece.pathIndex() == origin) return;
        clearArrival();
        if (piece.state() != Piece.State.TRACK && piece.state() != Piece.State.HOME) return;
        var square = board.cell(piece.squareId(board));
        if (square != null && ("surprise".equals(square.symbol()) || "question".equals(square.symbol()))) {
            arrivedPiece = piece;
            arrivalSquare = square.id();
        }
    }

    private boolean hasArrival(Piece piece, String symbol) {
        if (piece == null || arrivedPiece != piece || phase == Phase.FINISHED
                || (piece.state() != Piece.State.TRACK && piece.state() != Piece.State.HOME)
                || !arrivalSquare.equals(piece.squareId(board))) return false;
        return symbol.equals(board.cell(arrivalSquare).symbol());
    }

    void requireSurpriseArrival(Piece piece) {
        if (!hasArrival(piece, "surprise") || current().color() != piece.color()
                || opponentSelection != null || pendingQuestion != null) {
            throw new IllegalStateException("No unresolved surprise arrival for this piece");
        }
    }

    void consumeSurprise(Piece piece) {
        requireSurpriseArrival(piece);
        clearArrival();
    }

    void clearArrival() {
        arrivedPiece = null;
        arrivalSquare = null;
    }

    void requireNoPendingSurprise() {
        if (opponentSelection != null || hasArrival(arrivedPiece, "surprise")) {
            throw new IllegalStateException("Resolve the pending surprise first");
        }
    }

    void requireNoPendingQuestion() {
        if (pendingQuestion != null || hasArrival(arrivedPiece, "question")) {
            throw new IllegalStateException("Resolve the pending question first");
        }
    }

    void openOpponentSelection(Piece trigger, GameEngine.OpponentBackwardSelection choice) {
        consumeSurprise(trigger);
        if (!choice.targets().isEmpty()) opponentSelection = new OpponentSelection(trigger, trigger.squareId(board), choice);
    }

    OpponentSelection opponentSelection() {
        if (opponentSelection == null || phase == Phase.FINISHED
                || current().color() != opponentSelection.trigger().color()
                || !opponentSelection.square().equals(opponentSelection.trigger().squareId(board))) {
            throw new IllegalStateException("No unresolved Opponent Backward selection");
        }
        return opponentSelection;
    }

    void closeOpponentSelection() { opponentSelection = null; }

    public Optional<GameEngine.OpponentBackwardSelection> pendingOpponentBackwardSelection() {
        return Optional.ofNullable(opponentSelection).map(OpponentSelection::choice);
    }

    SurpriseCommand.Result executeSurprise(GameEngine.SurpriseExecution execution) {
        if (execution == null) throw new IllegalStateException("No authorized surprise execution for this session");
        return executeSurprise(execution.claim(this));
    }

    private SurpriseCommand.Result executeSurprise(SurpriseCommand command) {
        authorizedCommand = command;
        try {
            return command.execute();
        } finally {
            authorizedCommand = null;
        }
    }

    void requireSurpriseAuthorization(SurpriseCommand command) {
        if (command == null || authorizedCommand != command) {
            throw new IllegalStateException("Command requires an authorized surprise");
        }
        authorizedCommand = null;
    }

    /** An issued challenge is bound to this match, piece, and turn. */
    public static final class PendingQuestion {
        private final Question question;
        private final Piece piece;
        private final int turn;
        private final String square;
        private final int currentPlayer;
        private final Integer effectPlayer;
        private GameEvent.QuestionAnswered answer;

        private PendingQuestion(GameSession session, Piece piece, Question question) {
            this.question = question;
            this.piece = piece;
            this.turn = session.turn;
            this.square = piece.squareId(session.board);
            this.currentPlayer = session.currentPlayer;
            this.effectPlayer = session.effectPlayerIndex();
        }

        public Question question() { return question; }
    }

    PendingQuestion openQuestion(Piece piece, Question question) {
        if (pendingQuestion != null) throw new IllegalStateException("A question is already active.");
        if (!hasArrival(piece, "question")) {
            throw new IllegalStateException("No unresolved question arrival for this piece");
        }
        pendingQuestion = new PendingQuestion(this, piece, question);
        clearArrival();
        return pendingQuestion;
    }

    public void submitAnswer(PendingQuestion pending, int selected) { submitAnswer(pending, selected, false); }

    /** @param bought the player paid the computer for this answer */
    public void submitAnswer(PendingQuestion pending, int selected, boolean bought) {
        requireActiveQuestion(pending);
        if (pending.answer != null) throw new IllegalStateException("This question has already been answered.");
        pending.answer = gradeAnswer(pending.question, selected);
        if (rewards!=null) rewards.submitted(pending.piece.color(),pending.answer,bought);
        notifyObservers(pending.answer);
    }

    /** Reads the authoritative answer for presentation recovery without publishing or consuming it. */
    public GameEvent.QuestionAnswered submittedAnswer(PendingQuestion pending) {
        requireActiveQuestion(pending);
        if (pending.answer == null) throw new IllegalStateException("This question has not been answered.");
        return pending.answer;
    }

    public void cancelQuestion(PendingQuestion pending) {
        if (pendingQuestion == pending) pendingQuestion = null;
    }

    GameEvent.QuestionAnswered consumeAnswer(PendingQuestion pending, Piece piece) {
        requireActiveQuestion(pending);
        if (pending.piece != piece) throw new IllegalArgumentException("Wrong piece for this question.");
        if (pending.answer == null) throw new IllegalStateException("This question has not been answered.");
        pendingQuestion = null;
        return pending.answer;
    }

    private void requireActiveQuestion(PendingQuestion pending) {
        if (pending == null || pendingQuestion != pending || pending.turn != turn
                || pending.currentPlayer != currentPlayer || phase == Phase.FINISHED
                || !pending.square.equals(pending.piece.squareId(board))
                || !Objects.equals(pending.effectPlayer, effectPlayerIndex())) {
            throw new IllegalStateException("No active question for this submission.");
        }
    }

    // Package-local event fixture. Gameplay requires an issued PendingQuestion.
    void submitAnswer(Question question, int selected) {
        notifyObservers(gradeAnswer(question, selected));
    }

    private static GameEvent.QuestionAnswered gradeAnswer(Question question, int selected) {
        if (selected < 0 || selected >= question.choices().size()) {
            throw new IllegalArgumentException("Invalid answer index");
        }
        return new GameEvent.QuestionAnswered(question, selected, selected == question.correctIndex());
    }

    /** Publishes the committed movement at the boundary before capture playback. */
    public boolean publishMovement(CaptureMove.Before before, CaptureMove capture) {
        Piece piece = before.attacker();
        int destination = piece.pathIndex();
        if (before.origin() == destination && capture == null) return false;
        List<String> captured = capture == null ? List.of()
                : capture.victims().stream().map(Piece::id).toList();
        notifyObservers(new GameEvent.TokenMoved(piece.id(), before.origin(), destination, captured));
        return true;
    }

    void status(String value) {
        status = value;
        if (replayObserver != null) replayObserver.accept(value);
    }
    void observeReplay(java.util.function.Consumer<String> observer) { replayObserver = observer; }
    void phase(Phase value) {
        if (value == Phase.FINISHED && finished == null) {
            // A terminal effect must never resume the turn that triggered it.
            effectPlayerStack.clear();
            suspendedTurns.clear();
            finished = Instant.now();
            resumeClock(finished);   // a pause still open ends with the match
        }
        phase = value;
    }
    void dice(DiceRoll value) { dice = value; }
    boolean applyTurnLoss(PlayerColor color) {
        boolean canceledExtraRoll = cancelPendingRoll(color);
        if (!canceledExtraRoll) skips.add(color);
        return canceledExtraRoll;
    }

    private boolean cancelPendingRoll(PlayerColor color) {
        if (current().color() == color) {
            // Immediate UltraBoost takes precedence over the ordinary bonus queue.
            if (ultraNextRoll) {
                ultraNextRoll = false;
                return true;
            }
            if (pendingExtraRolls > 0) {
                pendingExtraRolls--;
                return true;
            }
        }
        // An opponent effect can reach a player whose turn is already suspended.
        var turns = suspendedTurns.listIterator(suspendedTurns.size());
        while (turns.hasPrevious()) {
            TurnState saved = turns.previous();
            if (players.get(saved.currentPlayer()).color() == color && saved.hasPendingRoll()) {
                turns.set(saved.withoutNextRoll());
                return true;
            }
        }
        return false;
    }
    void currentPlayer(int index) { currentPlayer = index; }
    void turn(int value) { turn = value; }
    void consecutiveSixes(int value) { consecutiveSixes = value; }
    void ultraNextRoll(boolean value) { ultraNextRoll = value; }
    void scheduleUltraBoost() { ultraNextRoll = true; }
    void pendingExtraRolls(int value) {
        if (value < 0) throw new IllegalArgumentException("Negative extra rolls");
        pendingExtraRolls = value;
    }
    void surpriseRollInProgress(boolean value) {
        surpriseRollInProgress = value;
    }
   
    void beginTemporaryEffect(int playerIndex) {
        if (playerIndex < 0 || playerIndex >= players.size()) {
            throw new IllegalArgumentException("Invalid effect player");
        }

        suspendCurrentTurn();
        effectPlayerStack.push(playerIndex);

        currentPlayer = playerIndex;
        consecutiveSixes = 0;
        phase = Phase.ROLL;
        dice = null;
        ultraNextRoll = false;
        pendingExtraRolls = 0;
        surpriseRollInProgress = false;
        legalPieceIds.clear();
    }

    void endTemporaryEffect() {
        if (effectPlayerStack.isEmpty()) {
            throw new IllegalStateException(
                "No temporary effect to end"
            );
        }

        effectPlayerStack.pop();
        resumeSuspendedTurn();
    }
    Set<String> mutableLegalMoves() { return legalPieceIds; }
    boolean hasSkippedTurn(PlayerColor color) { return skips.contains(color); }
    boolean consumeSkippedTurn(PlayerColor color) { return skips.remove(color); }
    List<PlayerColor> mutableRanking() { return ranking; }
    void record(String action) {
        events.add(String.format(Locale.ROOT, "#%02d  %s", turn, action));
        if (events.size() > 120) events.remove(0);
        status = action;
        if (replayObserver != null) replayObserver.accept(action);
    }
    /** Adds a line to the move history and the replay that is not a game action, so the status stays as it was. */
    public void note(String text) {
        events.add(String.format(Locale.ROOT, "#%02d  %s", turn, text));
        if (events.size() > 120) events.remove(0);
        if (replayObserver != null) replayObserver.accept(text);
    }
    public Piece findPiece(String id) {
        for (Player player : players) for (Piece piece : player.pieces()) if (piece.id().equals(id)) return piece;
        return null;
    }
    public Player findPlayer(PlayerColor color) {
        for (Player p : players) if (p.color() == color) return p;
        return null;
    }
}
