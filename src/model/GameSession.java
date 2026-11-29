package model;

import java.time.Instant;
import java.util.*;

/** The single source of truth for one match. */
public final class GameSession implements GameSubject {
    public enum Phase { ROLL, SELECT_PIECE, FINISHED }
    private final Board board;
    private final List<Player> players;
    private final Instant started = Instant.now();
    private final List<String> events = new ArrayList<>();
    private final List<PlayerColor> ranking = new ArrayList<>();
    private final EnumSet<PlayerColor> skips = EnumSet.noneOf(PlayerColor.class);
    private final Set<String> legalPieceIds = new LinkedHashSet<>();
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
    	) {}

    	private final Deque<TurnState> suspendedTurns = new ArrayDeque<>();void suspendCurrentTurn() {
    	    suspendedTurns.push(new TurnState(
    	            currentPlayer,
    	            turn,
    	            consecutiveSixes,
    	            phase,
    	            dice,
    	            ultraNextRoll,
    	            pendingExtraRolls,
    	            surpriseRollInProgress,
    	            new LinkedHashSet<>(legalPieceIds),
    	            status
    	        ));
    	    }
    	void resumeSuspendedTurn() {
    	    if (suspendedTurns.isEmpty()) {
    	        throw new IllegalStateException("No suspended turn to resume");
    	    }

    	    TurnState saved = suspendedTurns.pop();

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
    public List<String> events() { return Collections.unmodifiableList(events); }
    public Set<String> legalPieceIds() { return Collections.unmodifiableSet(legalPieceIds); }
    public List<PlayerColor> ranking() { return Collections.unmodifiableList(ranking); }
    public Instant started() { return started; }

    @Override public void addObserver(GameObserver observer) {
        observers.add(Objects.requireNonNull(observer));
    }

    @Override public void removeObserver(GameObserver observer) {
        observers.remove(observer);
    }

    @Override public void notifyObservers(GameEvent event) {
        for (GameObserver observer : List.copyOf(observers)) observer.update(event);
    }

    public void submitAnswer(Question question, int selected) {
        if (selected < 0 || selected >= question.choices().size()) {
            throw new IllegalArgumentException("Invalid answer index");
        }
        notifyObservers(new GameEvent.QuestionAnswered(question, selected, selected == question.correctIndex()));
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
    void phase(Phase value) { phase = value; }
    void dice(DiceRoll value) { dice = value; }
    void currentPlayer(int index) { currentPlayer = index; }
    void turn(int value) { turn = value; }
    void consecutiveSixes(int value) { consecutiveSixes = value; }
    void ultraNextRoll(boolean value) { ultraNextRoll = value; }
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
    Set<PlayerColor> mutableSkips() { return skips; }
    List<PlayerColor> mutableRanking() { return ranking; }
    void record(String action) {
        events.add(String.format("#%02d  %s", turn, action));
        if (events.size() > 120) events.remove(0);
        status = action;
        if (replayObserver != null) replayObserver.accept(action);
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
