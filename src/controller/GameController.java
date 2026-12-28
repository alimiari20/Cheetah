package controller;

import view.Dialogs;

import view.*;

import javax.swing.*;

import model.*;
import security.AdminAuthService;
import security.AdminAudit;
import view.AdminAccountDialog;
import security.AdminEmailRepository;
import security.AdminAuthService.Factor;
import security.AdminSession;
import java.awt.Component;
import java.io.IOException;
import java.io.UncheckedIOException;

import java.nio.file.*;

import java.util.*;

/**

 * Handles GUI actions and connects the View to the Model.

 */

public final class GameController

        implements GameFrame.Actions {

    private final GameFrame view;

    private final GameEngine engine;

    private final HistoryRepository history;
    private final ReplayRepository replays;
    private ReplayRecorder recorder;
    private database.ProfileData.Checkpoint checkpoint;

    private void storeCheckpoint() {
        if (checkpoint==null || session==null || session.phase()==GameSession.Phase.FINISHED) return;
        var seats = new EnumMap<>(playerControls);
        var delegated = new TreeMap<Integer, AiLevel>();
        for (PlayerColor color : awaySince.keySet()) {
            seats.put(color, AiLevel.HUMAN);
            delegated.put(session.players().indexOf(session.findPlayer(color)), control(color));
        }
        var state = session.checkpoint(seats, delegated);
        questions.checkpoint(state);
        view.checkpointClock(state);
        checkpoint.save(state);
    }

    private void closeCheckpoint() {
        if (checkpoint!=null) checkpoint.close();
        checkpoint=null;
    }
    private long replayRequest;

    private final Random random;
    private final Random aiRandom = new Random();
    private final Random questionChoiceRandom = new Random();
    /** Who decides for each colour now. A human who stepped away has their substitute's level here. */
    private final Map<PlayerColor, AiLevel> playerControls = new EnumMap<>(PlayerColor.class);
    /** The humans who are away, each with the number of match frames recorded when they left. */
    private final Map<PlayerColor, Integer> awaySince = new EnumMap<>(PlayerColor.class);
    /** Summaries of players who came back during a move; shown as soon as the move is complete. */
    private final Deque<ReturnSummary> returned = new ArrayDeque<>();

    /** A question has no time limit, so a silent player is asked later than on the board. */
    private static final int QUESTION_ASK_AFTER = 60_000, QUESTION_TAKE_OVER_AFTER = 30_000;
    private final javax.swing.Timer aiDelay = new javax.swing.Timer(550, event -> runAiTurn());
    private int actionDepth;

    private final QuestionRepository questionRepository =

        new QuestionRepository();
    private final AdminSession adminSession = new AdminSession();
    private final AdminAuthService adminAuthService = new AdminAuthService();
    private final AdminAudit adminAudit = new AdminAudit();
    private final AdminEmailRepository adminEmailRepository =
            new AdminEmailRepository();
    private QuestionBank questions;

    private GameSession session;

    private boolean matchSaved;
    private GameSession handledCompletion;
    private SetupDialog.Config startingSeats;
    @Override public ProfileRepository shop() { return history.shop(); }
    private boolean startingMatch;

    private boolean resolvingDialog;
    private boolean isSelectingOpponentPiece() {
        return session != null && session.pendingOpponentBackwardSelection().isPresent();
    }

    public GameController(

            GameFrame view,

            GameEngine engine,

            HistoryRepository history,

            Random random) {

        this.view = Objects.requireNonNull(view);

        this.engine = Objects.requireNonNull(engine);

        this.history = Objects.requireNonNull(history);
        this.replays = new ReplayRepository(history);

        this.random = Objects.requireNonNull(random);
        aiDelay.setRepeats(false);

        view.setActions(this);

    }

    /**

     * Show the original main menu.

     * Do not randomize a board here.

     */

    public void start() {

        view.showMainMenu();

        view.setVisible(true);

    }

    /**

     * Starts an actual match.

     * Special squares are randomized ONLY here.

     */

    private void startSession(

            SetupDialog.Config config,

            int firstPlayer, List<String> openingRolls) {

        QuestionRepository.GameplayQuestions bank;
        try {
            bank = questionRepository.loadForPlay();
        } catch (IOException ex) {
            throw new IllegalStateException(ex.getMessage(), ex);
        }
        if (bank.recovered()) {
            Dialogs.showMessageDialog(view, "The question workbook was recovered from its authenticated backup.",
                    "Question bank", JOptionPane.WARNING_MESSAGE);
        }
        var nextQuestions = new QuestionBank(random, bank.questions(), questionChoiceRandom);
        var nextSession = engine.startNewGame(config.difficulty(), config.players(), firstPlayer, config.colors(), random);
        if (config.cheetah()) GameEngine.releaseCheetah(nextSession, random);
        nextSession.attachProfiles(config.profiles());
        var nextCheckpoint = config.cheetah() ? null : history.checkpoint(nextSession);

        aiDelay.stop();
        closeCheckpoint();
        session = nextSession;
        startingSeats = config;
        var repository=history.shop();
        if (repository!=null && !config.profiles().isEmpty()) {
            var ids=config.colors().stream().map(config.profiles()::get).filter(Objects::nonNull)
                    .map(PlayerProfile::id).toList();
            database.ProfileSync.submit(() -> repository.used(ids));
        }
        questions = nextQuestions;
        checkpoint = nextCheckpoint;
        matchSaved = false;
        handledCompletion = null;
        playerControls.clear();
        for (int i = 0; i < config.colors().size(); i++) {
            playerControls.put(config.colors().get(i), config.controls().get(i));
        }
        awaySince.clear();
        returned.clear();
        view.setSeatsOpen(true);
        view.setPlayerControls(playerControls);
        recorder = new ReplayRecorder(session, playerControls, openingRolls);
        


view.setOpponentSelectionIds(Set.of());


        observeSession();
        refresh();

    }

    @Override

    public void newGame() {

        if (resolvingDialog || isSelectingOpponentPiece()) {
            return;
        }

        if (view.isGameVisible()

                && session != null

                && session.turn() > 1

                && session.phase()

                    != GameSession.Phase.FINISHED

                && !confirmLeave("Start a new match?")) {

            return;

        }

        abandonUnfinishedMatch();
        view.showSetup();

    }

    /**

     * IMPORTANT:

     * Setup preview uses the original STATIC board.

     */

    @Override

    public GameSession preview(

            Difficulty difficulty,

            List<PlayerColor> colors) {

        List<String> names = new ArrayList<>();

        for (int i = 0; i < colors.size(); i++) {

            names.add("Player " + (i + 1));

        }

        return engine.start(

            difficulty,

            names,

            0,

            colors

        );

    }

    /**

     * Starting a real game triggers board randomization.

     */

    @Override

    public void startConfiguredGame(SetupDialog.Config config) {
        begin(config);
    }

    @Override public boolean canRematch(GameSession completed) {
        return completed != null && completed == session && completed == handledCompletion
                && completed.phase() == GameSession.Phase.FINISHED && startingSeats != null
                && view.isGameVisible() && !startingMatch;
    }

    @Override public boolean rematch(GameSession completed) {
        if (!canRematch(completed)) return false;
        begin(startingSeats);
        return session != completed;
    }

    private void begin(SetupDialog.Config config) {
        if (startingMatch) return;

        if (view.isCapturePlaying() || resolvingDialog || isSelectingOpponentPiece()) {
    	    return;
    	}

        startingMatch = true;
        try {
            tryAction(() -> {
                var selection = FirstPlayerDialog.chooseRecordedStarter(
                        view, config.players(), config.colors(), config.controls(), random);
                if (selection.starter() < 0 || !view.isDisplayable()) return;
                var rolls = selection.rolls().stream()
                        .map(roll -> "First-player roll: " + roll.player() + " rolled " + roll.die() + ".").toList();
                startSession(config, selection.starter(), rolls);

                view.showGame();
                if (config.cheetah()) view.showCheetahOpening();
            });
        } finally {
            startingMatch = false;
        }

    }

    @Override

    public void showMenu() {

        if (resolvingDialog) {

            return;

        }

        if (view.isGameVisible()

                && session != null

                && session.turn() > 1

                && session.phase()

                    != GameSession.Phase.FINISHED

                && !confirmLeave("Leave this match?")) {

            return;

        }
        
        abandonUnfinishedMatch();
        view.showMainMenu();

    }

    private void abandonUnfinishedMatch() {
        if (!view.isGameVisible() || session == null || session.phase() == GameSession.Phase.FINISHED) return;
        aiDelay.stop();
        closeCheckpoint();
        session = null;
        recorder = null;
        questions = null;
        playerControls.clear();
        awaySince.clear();
        returned.clear();
        view.setSeatsOpen(false);
        view.setOpponentSelectionIds(Set.of());
    }

    /**
     * A human may leave while another human stays: a match always has at least one human player. Someone who already
     * brought every piece Home has no more turns, so there is nothing to hand over.
     */
    @Override public boolean canStepAway(PlayerColor color) {
        return isPresentHuman(color) && !session.findPlayer(color).hasFinished()
                && anotherHumanIsPresent(color);
    }

    private boolean anotherHumanIsPresent(PlayerColor color) {
        return session.players().stream().map(Player::color).anyMatch(c -> c != color && isPresentHuman(c));
    }

    private boolean isPresentHuman(PlayerColor color) {
        return session != null && session.phase() != GameSession.Phase.FINISHED
                && session.findPlayer(color) != null && !control(color).automated();
    }

    /** The computer plays for this human from the exact state they left, until they come back. */
    @Override public void stepAway(PlayerColor color, AiLevel substitute) {
        if (!substitute.automated()) throw new IllegalArgumentException("A substitute must be a computer player");
        if (resolvingDialog || !view.isGameVisible() || !isPresentHuman(color)) return;
        if (!canStepAway(color)) {
            if (!session.findPlayer(color).hasFinished()) view.pauseForLastPlayer();
            return;
        }
        // During a capture animation the move in progress continues with the new control and draws the screen itself.
        if (actionDepth > 0) handOver(color, substitute);
        else tryAction(() -> { handOver(color, substitute); refresh(); });
    }

    private void handOver(PlayerColor color, AiLevel substitute) {
        awaySince.put(color, recorder.frames().size());
        playerControls.put(color, substitute);
        session.profileControl(color,substitute);
        String name = session.findPlayer(color).name();
        session.note(name + " stepped away. " + substitute.standIn(name) + " plays for them.");
        view.setPlayerControls(playerControls, awaySince.keySet());
    }

    /** The human takes their pieces back in the state the computer left them, and reads what happened. */
    @Override public void comeBack(PlayerColor color) {
        if (resolvingDialog || !view.isGameVisible() || session == null || !awaySince.containsKey(color)
                || session.phase() == GameSession.Phase.FINISHED) return;
        Runnable takeBack = () -> {
            aiDelay.stop();
            ReturnSummary summary = summaryFor(color);
            awaySince.remove(color);
            playerControls.put(color, AiLevel.HUMAN);
            session.profileControl(color,AiLevel.HUMAN);
            session.note(session.findPlayer(color).name() + " is back.");
            view.setPlayerControls(playerControls, awaySince.keySet());
            returned.add(summary);                 // also when nothing happened: the button always answers
        };
        if (actionDepth > 0) takeBack.run();
        else tryAction(() -> { takeBack.run(); refresh(); });
    }

    private ReturnSummary summaryFor(PlayerColor color) {
        return ReturnSummary.of(session, color, control(color), recorder.frames(), awaySince.get(color));
    }

    private void showReturnSummaries() {
        while (!returned.isEmpty() && view.isGameVisible()) {
            resolvingDialog = true;
            try {
                view.showReturnSummary(List.of(returned.poll()));
            } finally {
                resolvingDialog = false;
            }
        }
    }

    private boolean confirmLeave(String prompt) {
        resolvingDialog = true;
        aiDelay.stop();
        try {
            return UiKit.confirm(view, "Exit current game", "LEAVE CURRENT MATCH?",
                    prompt + "\nYour unfinished progress will not be saved.", "LEAVE GAME");
        } finally {
            resolvingDialog = false;
            gameAvailabilityChanged();
        }
    }

    /** The right answer, which a player may buy in the regular game; null where there are no paws. A computer never gets this offer. */
    private PaidAnswer paidAnswer(PlayerColor owner, Question question) {
        ProfileRepository shop = history.shop();
        if (shop == null || session.cheetah() != null || !isPresentHuman(owner)) return null;
        PlayerProfile profile = startingSeats == null ? null : startingSeats.profiles().get(owner);
        int price = RewardRules.answerPrice(question.difficulty());
        GameSession match = session;
        return new PaidAnswer() {
            @Override public int price() { return price; }

            @Override public long paws() {
                if (profile == null) return NO_WALLET;
                try {
                    return shop.paws(profile.id());
                } catch (java.io.IOException failure) {
                    return NO_WALLET;
                }
            }

            @Override public boolean pay() throws java.io.IOException {
                // The paws of a player who left stay untouched: only somebody who is here can buy.
                if (profile == null || match != session || !isPresentHuman(owner) || !shop.pay(profile.id(), price)) return false;
                session.note(profile.name() + " bought an answer for " + price + " paws.");
                return true;
            }

            @Override public int choose() { return question.correctIndex(); }
        };
    }

    private AiLevel control(PlayerColor color) {
        return playerControls.getOrDefault(color, AiLevel.HUMAN);
    }

    /**
     * Control of an effect's decisions. Every nested effect belongs to the player whose piece triggered it, at any
     * depth: a human decides for themselves and an AI decides with its own configured level, whoever started the
     * chain. Questions use the same owner control.
     */
    private AiLevel effectControl(PlayerColor color) {
        return control(color);
    }

    private void completeTurnEffect() {
        engine.completeMove(session);
        recorder.record(Replay.Kind.TURN);
    }

    private AiLevel activeControl() {
        if (session == null) return AiLevel.HUMAN;
        return effectControl(session.current().color());
    }

    private boolean readyForAi() {
        return actionDepth == 0 && !resolvingDialog && view.isGameVisible() && !view.isPaused()
                && !view.isCapturePlaying() && !view.isCheetahOpening() && session != null && session.phase() != GameSession.Phase.FINISHED
                && activeControl().automated();
    }

    @Override public void gameAvailabilityChanged() {
        syncPauseClock();
        if (!view.isHistoryVisible()) replayRequest++;
        aiDelay.stop();
        if (readyForAi()) aiDelay.restart();
    }

    /** Tells the match when the pause screen opens or closes, so paused time is not counted as play time. */
    private void syncPauseClock() {
        if (session == null) return;
        boolean changed = session.clockPaused()!=view.isPaused();
        if (view.isPaused()) session.pauseClock(java.time.Instant.now());
        else session.resumeClock(java.time.Instant.now());
        if (changed && actionDepth==0) storeCheckpoint();
    }

    private void runAiTurn() {
        if (!readyForAi()) return;
        AiLevel level = activeControl();
        var selection = session.pendingOpponentBackwardSelection();
        if (selection.isPresent()) {
            String target = AiMoveStrategy.opponent(level, session, selection.orElseThrow().targets(), aiRandom);
            performSelection(target);
        } else if (session.phase() == GameSession.Phase.ROLL) {
            performRoll();
        } else if (session.legalPieceIds().isEmpty()) {
            performPass();
        } else {
            performSelection(AiMoveStrategy.forLevel(level).choose(engine, session, aiRandom));
        }
    }








    private boolean loginAdmin() {
        try {
            if (!adminAuthService.isProvisioned()) {
                adminAuthService.importEvaluationBundle(security.EvaluationBundle.path());
            }

            boolean signedIn = adminSession.signIn(() -> {
                try {
                    return verifyAdminFactor(view, Factor.PASSWORD, true);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            }, () -> {
                try {
                    if (adminAuthService.codeVersion() == null) {
                        // Existing password-only installations enroll after proving the saved password.
                        return changeAdminCode(view, null, false, adminSession.guardCurrentGeneration());
                    }
                    return verifyAdminFactor(view, Factor.CODE, true);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
            if (signedIn) adminAudit.signedIn();
            return signedIn;
        } catch (IOException | RuntimeException ex) {
            view.showError(ex instanceof java.io.UncheckedIOException u && u.getCause() != null ? u.getCause() : ex);
            return false;
        }
    }

    private boolean verifyAdminFactor(Component parent, Factor factor, boolean login) throws IOException {
        var attempts = adminAuthService.attempts(factor);
        if (attempts.lockedSeconds() > 0) {
            adminAudit.blocked(factor);
            Dialogs.showMessageDialog(parent,
                    "Administrator authentication is locked. Try again in "
                            + attempts.lockedSeconds() + " seconds.",
                    "Admin Account Locked", JOptionPane.WARNING_MESSAGE);
            return false;
        }

        boolean code = factor == Factor.CODE;
        return AdminLoginDialog.showLogin(parent,
                code ? "Authentication Code" : "Admin Login",
                code ? "Authentication Code" : "Administrator password",
                code ? "code" : "password",
                value -> {
                    try {
                        return adminAudit.verify(adminAuthService, factor, value, login);
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                }, attempts.remaining(), AdminAuthService.LOCKOUT_MINUTES);
    }

    private boolean changeAdminCode(Component parent, byte[] version, boolean generate, Runnable authorizeWrite) throws IOException {
        char[] code = generate ? adminAuthService.generateCode()
                : AdminLoginDialog.askNewCode(parent, version == null);
        if (code == null) {
            return false;
        }

        try {
            authorizeWrite.run();
            adminAuthService.replaceCode(version, code);
            if (generate) {
                AdminAccountDialog.showGeneratedCode(parent, code);
            }
            return true;
        } finally {
            Arrays.fill(code, '\0');
        }
    }

    @Override
    public void logoutAdmin() {
        adminSession.logout();
        invalidateQuestionEditor();
        view.setAdminMode(false);
    }

    @Override
    public void openAdminDashboard() {
        if (!adminSession.isAuthenticated() && !loginAdmin()) {
            return;
        }
        view.setAdminMode(true);
        view.showAdminEmail(loadAdminProfileEmail());
    }

    private String loadAdminProfileEmail() {
        try {
            return adminEmailRepository.loadOrInitialize();
        } catch (IOException ex) {
            view.showError(ex);
            return "";
        }
    }

    @Override
    public void showAdminSecurity() {
        tryAction(() -> {
            requireAdmin();
            view.showAdminSecurity(AdminAuthService.MAX_ATTEMPTS, AdminAuthService.LOCKOUT_MINUTES);
        });
    }

    @Override
    public void showSecurityDashboard() {
        tryAction(() -> {
            try {
                view.showSecurityDashboard(adminAudit.read(adminSession));
            } catch (IOException ex) {
                view.showInfo("Security Dashboard", "Security activity could not be read.");
            }
        });
    }

    @Override
    public void requirementsMap() {
        tryAction(() -> {
            requireAdmin();
            try {
                view.showRequirementsMap(RequirementsMap.load(java.nio.file.Path.of("")));
            } catch (IOException ex) {
                view.showInfo("Requirements Map", "The test results could not be read.");
            }
        });
    }

    private void requireAdmin() {
        adminSession.requireAuthenticated();
    }


    @Override
    public void questionAdmin() {
        if(view.isCapturePlaying()) return;

        tryAction(() -> {
            requireAdmin();
            var authorized = adminSession.captureAuthorization();
            if (!view.confirmQuestionExit(this::questionAdmin) || !authorized.getAsBoolean()) return;

            try {

                var latest = questionRepository.list();
                invalidateQuestionEditor();
                editorQuestions = latest;
                view.showQuestionAdmin(editorQuestions);

            } catch (IOException ex) {

                throw new IllegalStateException(

                    ex.getMessage(),

                    ex

                );

            }

        });

    }

    @Override
    public void questionControl() { openBankPage(this::questionControl, view::showQuestionControl); }

    @Override
    public void questionGenerator() { openBankPage(this::questionGenerator, view::showQuestionGenerator); }

    private void openBankPage(Runnable again, java.util.function.Consumer<List<Question>> show) {
        tryAction(() -> {
            requireAdmin();
            var authorized = adminSession.captureAuthorization();
            if (!view.confirmQuestionExit(again) || !authorized.getAsBoolean()) return;
            try {
                var latest = questionRepository.list();
                invalidateQuestionEditor();
                show.accept(latest);
            } catch (IOException ex) {
                throw new IllegalStateException(ex.getMessage(), ex);
            }
        });
    }

    private static final int SUGGESTIONS = 10;
    private boolean generatorBusy;

    /** Runs {@code work} beside the screen; its result is only used while the same administrator is still on the page. */
    private <T> void generatorTask(java.util.function.Function<java.util.function.BooleanSupplier, java.util.concurrent.Callable<T>> work,
                                   java.util.function.Consumer<T> show) {
        tryAction(() -> {
            requireAdmin();
            if (generatorBusy || !view.isQuestionGeneratorVisible()) return;
            var login = adminSession.captureAuthorization();
            java.util.function.BooleanSupplier allowed = () -> login.getAsBoolean() && view.isQuestionGeneratorVisible();
            var task = work.apply(allowed);
            generatorBusy = true;
            view.setQuestionGeneratorBusy(true);
            new SwingWorker<T, Void>() {
                @Override protected T doInBackground() throws Exception { return task.call(); }

                @Override protected void done() {
                    generatorBusy = false;
                    view.setQuestionGeneratorBusy(false);
                    if (!allowed.getAsBoolean()) return;
                    try {
                        show.accept(get());
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (java.util.concurrent.ExecutionException ex) {
                        view.showError(new IllegalStateException(ex.getCause().getMessage(), ex.getCause()));
                    }
                }
            }.execute();
        });
    }

    @Override
    public void openStudyMaterial() {
        tryAction(() -> {
            requireAdmin();
            var login = adminSession.captureAuthorization();
            JFileChooser chooser = Dialogs.fileChooser();
            chooser.setDialogTitle(Messages.get("Open study material"));
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("TXT", "txt"));
            if (chooser.showOpenDialog(view) != JFileChooser.APPROVE_OPTION || !login.getAsBoolean()) return;
            Path file = chooser.getSelectedFile().toPath();
            generatorTask(allowed -> () -> StudyTerm.open(file), view::setStudyMaterial);
        });
    }

    private record Made(StudyTerm.Material material, QuestionGenerator.Result result) {}

    @Override
    public void makeQuestions(String material, Set<String> decided) {
        generatorTask(allowed -> () -> {
            var read = StudyTerm.read(material);
            return new Made(read, new QuestionGenerator(questionAnalysis, new Random())
                    .suggest(read.terms(), questionRepository.list(), decided, SUGGESTIONS));
        }, made -> view.showSuggestions(made.material(), made.result()));
    }

    private record Added(WriteResult result, List<Question> bank) {}

    /** Adds one approved question with the checks of every other save; a question is never added without this press. */
    @Override
    public void addSuggestion(Question question) {
        generatorTask(allowed -> () -> {
            var bank = questionRepository.list();
            if (bank.stream().anyMatch(old -> old.id().equals(question.id()) || old.text().equalsIgnoreCase(question.text())))
                throw new IllegalArgumentException("This question is already in the bank.");
            var updated = new ArrayList<>(bank);
            updated.add(question);
            QuestionRepository.validate(updated);
            try {
                boolean saved = questionRepository.saveIfUnchanged(bank, updated, () -> verifyOnScreen(allowed));
                return new Added(saved ? WriteResult.SAVED : WriteResult.CONFLICT, updated);
            } catch (QuestionRepository.PublicationPendingException committed) {
                return new Added(WriteResult.PENDING, updated);
            }
        }, added -> {
            if (added.result() == WriteResult.CONFLICT) {
                Dialogs.showMessageDialog(view, "The question bank changed. Press ADD again.");
                return;
            }
            view.suggestionAdded(added.bank());
            if (added.result() == WriteResult.PENDING) showPendingPublication();
        });
    }

    @Override
    public void editSuggestion(Question question) {
        if (generatorBusy) return;
        questionAdmin();
        if (view.isQuestionAdminVisible()) view.startDraft(question);
    }

    @Override
    public void addQuestion(QuestionHealth.Topic topic, Difficulty difficulty) {
        questionAdmin();
        if (view.isQuestionAdminVisible()) view.startQuestion(topic.label(), difficulty);
    }

    @Override
    public void fixQuestion(String questionId) {
        questionAdmin();
        if (view.isQuestionAdminVisible() && !view.selectQuestion(questionId)) {
            Dialogs.showMessageDialog(view,
                    "This question has already been removed. The latest question bank has been loaded.");
        }
    }

    private final QuestionAnalysis questionAnalysis = new QuestionAnalysis();
    private boolean questionAnalysisBusy;
    private long questionEditorVersion;
    private List<Question> editorQuestions;
    private record QuestionOperation(long editorVersion, java.util.function.BooleanSupplier authorized) {}
    private record QuestionSave(List<Question> baseline,List<Question> update,
                                Question comparisonDraft, Optional<QuestionAnalysis.Match> duplicate, boolean textOnly) {}

    @Override
    public void suggestQuestionDifficulty(String editingId,String prompt,List<String> choices,int correctIndex) {
        tryAction(() -> {
            requireAdmin();
            if(questionAnalysisBusy || !view.isQuestionAdminVisible()) return;
            var operation = startQuestionOperation();
            new SwingWorker<QuestionAnalysis.DifficultySuggestion,Void>() {
                @Override protected QuestionAnalysis.DifficultySuggestion doInBackground() throws IOException {
                    return questionAnalysis.suggest(editingId,prompt,choices,correctIndex,questionRepository.list());
                }

                @Override protected void done() {
                    if (view.deferQuestionCompletion(this::done)) return;
                    try {
                        if (!canCompleteQuestionOperation(operation)) return;
                        var suggestion=get();
                        if (QuestionReviewDialog.confirmDifficulty(view,suggestion)
                                && canCompleteQuestionOperation(operation)) {
                            view.applySuggestedDifficulty(suggestion.difficulty());
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (java.util.concurrent.ExecutionException ex) {
                        if (canCompleteQuestionOperation(operation)) {
                            view.showError(new IllegalStateException(ex.getCause().getMessage(),ex.getCause()));
                        }
                    } finally {
                        finishQuestionOperation(operation);
                    }
                }
            }.execute();
        });
    }

    @Override
    public void saveQuestion(Question question) {
        tryAction(() -> {
            requireAdmin();
            if (questionAnalysisBusy || !view.isQuestionAdminVisible() || editorQuestions == null) return;
            var operation = startQuestionOperation();
            var displayed = editorQuestions;
            new SwingWorker<QuestionSave,Void>() {
                private QuestionTranslation.Alignment alignment;
                @Override protected QuestionSave doInBackground() throws IOException {
                    var baseline = displayed;
                    var updated = new ArrayList<>(baseline);
                    int index = -1;
                    for(int i=0;i<updated.size();i++) if (updated.get(i).id().equals(question.id())) {
                        index=i;
                        break;
                    }
                    if (index<0) updated.add(question);
                    else updated.set(index,question);
                    QuestionRepository.validate(updated);
                    if (index >= 0) {
                        alignment = QuestionTranslation.alignEdit(baseline.get(index), question);
                        updated.set(index, alignment.proposed());
                        QuestionRepository.validate(updated);
                    }
                    var candidates = new ArrayList<>(baseline);
                    baseline.stream().filter(candidate -> candidate.hebrew() != null)
                            .map(GameController::hebrewForAnalysis).forEach(candidates::add);
                    var first = questionAnalysis.checkDuplicate(question, candidates);
                    if (question.hebrew() == null || first.match().filter(QuestionAnalysis.Match::exact).isPresent()) {
                        return new QuestionSave(baseline, updated, question, first.match(), first.textOnly());
                    }
                    var localized = hebrewForAnalysis(question);
                    var translated = questionAnalysis.checkDuplicate(localized, candidates);
                    // An exact match in either language must take precedence over a semantic warning.
                    if (first.match().isPresent() && translated.match().filter(QuestionAnalysis.Match::exact).isEmpty()) {
                        return new QuestionSave(baseline, updated, question, first.match(),
                                first.textOnly() || translated.textOnly());
                    }
                    return new QuestionSave(baseline, updated, localized, translated.match(),
                            first.textOnly() || translated.textOnly());
                }

                @Override protected void done() {
                    if (view.deferQuestionCompletion(this::done)) return;
                    try {
                        if (!canCompleteQuestionOperation(operation)) return;
                        QuestionSave pending=get();
                        if (pending.duplicate().isPresent()
                                && !QuestionReviewDialog.confirmDuplicate(view,pending.comparisonDraft(),pending.duplicate().get())) return;
                        if (!canCompleteQuestionOperation(operation)) return;
                        if (alignment != null && alignment.needsReview()
                                && !view.confirmQuestionAlignment(alignment.proposed())) return;
                        if (!canCompleteQuestionOperation(operation)) return;
                        var result = writeQuestions(operation, pending.baseline(), pending.update());
                        if (!canCompleteQuestionOperation(operation)) return;
                        if (result == WriteResult.CONFLICT) {
                            if (pending.baseline().stream().anyMatch(q -> q.id().equals(question.id()))) {
                                offerQuestionReload(operation, question.id());
                            } else {
                                offerBankReload(operation,
                                        "The question bank changed. Reload the latest questions and review your draft before saving again? Your draft will be kept.",
                                        view::updateQuestionAdmin);
                            }
                            return;
                        }
                        editorQuestions = List.copyOf(pending.update());
                        view.showSavedQuestion(editorQuestions, alignment == null ? question : alignment.proposed());
                        if (result == WriteResult.PENDING) showPendingPublication();
                        else Dialogs.showMessageDialog(view, pending.textOnly()
                                ? "Question saved. The similar-meaning check is not available on this computer, so only exact duplicates were checked."
                                : "Question saved successfully.","Question bank",JOptionPane.INFORMATION_MESSAGE);
                        if (canCompleteQuestionOperation(operation)) view.questionSaveCompleted();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (java.util.concurrent.ExecutionException ex) {
                        if (canCompleteQuestionOperation(operation)) {
                            view.showError(new IllegalStateException(ex.getCause().getMessage(),ex.getCause()));
                        }
                    } catch (IOException | RuntimeException ex) {
                        if (canCompleteQuestionOperation(operation)) view.showError(ex);
                    } finally {
                        finishQuestionOperation(operation);
                    }
                }
            }.execute();
        });
    }

    private void offerQuestionReload(QuestionOperation operation, String id) throws IOException {
        int choice = Dialogs.showConfirmDialog(view,
                "The question bank changed during analysis. Please save again.\n\n"
                        + "Discard your draft and reload the latest version for review? No keeps your draft.",
                "Question bank", JOptionPane.YES_NO_OPTION);
        if (choice != JOptionPane.YES_OPTION || !canCompleteQuestionOperation(operation)) return;

        // Read before replacing the draft. Only a separate, reviewed save may write.
        editorQuestions = questionRepository.list();
        view.reloadQuestionForReview(editorQuestions, id);
    }

    private void offerBankReload(QuestionOperation operation, String message,
                                 java.util.function.Consumer<List<Question>> review) {
        int choice = Dialogs.showConfirmDialog(view, message, "Question bank", JOptionPane.YES_NO_OPTION);
        if (choice != JOptionPane.YES_OPTION || !canCompleteQuestionOperation(operation)) return;

        // Transfer the busy state to the reload while retaining the original login.
        var reload = new QuestionOperation(++questionEditorVersion, operation.authorized());
        new SwingWorker<List<Question>, Void>() {
            @Override protected List<Question> doInBackground() throws IOException {
                // The EDT fast path can return cached rows without checking SQLite.
                return questionRepository.list();
            }

            @Override protected void done() {
                try {
                    var latest = get();
                    if (!canCompleteQuestionOperation(reload)) return;
                    editorQuestions = latest;
                    review.accept(latest);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    if (canCompleteQuestionOperation(reload)) {
                        view.showError(new IllegalStateException(ex.getCause().getMessage(), ex.getCause()));
                    }
                } finally {
                    finishQuestionOperation(reload);
                }
            }
        }.execute();
    }

    private void setQuestionAnalysisBusy(boolean busy) {
        questionAnalysisBusy=busy;
        view.setQuestionAnalysisBusy(busy);
    }

    private static Question hebrewForAnalysis(Question question) {
        return new Question(question.id(), question.difficulty(), question.category(), question.prompt(true),
                question.answers(true), question.correctIndex(), question.rationale(true));
    }

    private QuestionOperation startQuestionOperation() {
        var operation = new QuestionOperation(questionEditorVersion, adminSession.captureAuthorization());
        setQuestionAnalysisBusy(true);
        return operation;
    }

    private boolean canCompleteQuestionOperation(QuestionOperation operation) {
        return operation.editorVersion() == questionEditorVersion
                && operation.authorized().getAsBoolean() && view.canCompleteQuestionEdit();
    }

    private enum WriteResult { SAVED, PENDING, CONFLICT }

    private WriteResult writeQuestions(QuestionOperation operation, List<Question> baseline,
                                       List<Question> update) throws IOException {
        view.beginQuestionWrite();
        var authorized = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            return questionRepository.saveIfUnchanged(baseline, update, () -> {
                verifyQuestionWrite(operation);
                authorized.set(true);
            })
                    ? WriteResult.SAVED : WriteResult.CONFLICT;
        } catch (QuestionRepository.PublicationPendingException committed) {
            return WriteResult.PENDING;
        } catch (IOException failure) {
            // Recovery of an older transaction can fail before this request is authorized.
            if (!authorized.get()) throw new IOException("Change not saved. Your draft is still in the editor. Close any open workbook and retry.", failure);
            throw new IOException("Could not confirm the change. Your draft is still here. Check the question bank before retrying.", failure);
        }
    }

    private void showPendingPublication() {
        Dialogs.showMessageDialog(view, "Change recorded. Excel update pending. Close the workbook and reopen the question bank. Do not submit the change again.",
                "Question bank", JOptionPane.WARNING_MESSAGE);
    }

    private void verifyQuestionWrite(QuestionOperation operation) { verifyOnScreen(() -> canCompleteQuestionOperation(operation)); }

    private static void verifyOnScreen(java.util.function.BooleanSupplier allowed) {
        if (SwingUtilities.isEventDispatchThread()) {
            if (!allowed.getAsBoolean()) throw new SecurityException("Question edit authorization expired");
            return;
        }
        try {
            SwingUtilities.invokeAndWait(() -> verifyOnScreen(allowed));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SecurityException("Question edit interrupted", ex);
        } catch (java.lang.reflect.InvocationTargetException ex) {
            throw new SecurityException("Question edit authorization expired", ex.getCause());
        }
    }

    private void finishQuestionOperation(QuestionOperation operation) {
        if (operation.editorVersion() == questionEditorVersion) setQuestionAnalysisBusy(false);
    }

    private void invalidateQuestionEditor() {
        questionEditorVersion++;
        editorQuestions = null;
        if (questionAnalysisBusy) setQuestionAnalysisBusy(false);
    }

    @Override
    public void deleteQuestion(String questionId) {
        if (questionAnalysisBusy) return;
        tryAction(() -> {
            requireAdmin();
            if (!view.isQuestionAdminVisible() || editorQuestions == null) return;

            var operation = startQuestionOperation();
            try {

                List<Question> baseline = editorQuestions;
                List<Question> list = new ArrayList<>(baseline);

                if (!list.removeIf(

                        question -> question.id().equals(questionId))) {

                    throw new IllegalArgumentException(

                        "Question not found."

                    );

                }

                var result = writeQuestions(operation, baseline, list);
                if (!canCompleteQuestionOperation(operation)) return;
                if (result == WriteResult.CONFLICT) {
                    offerBankReload(operation,
                            "The question bank changed. Reload the latest questions and review the selection before deleting? This will discard unsaved edits.",
                            latest -> {
                                view.reloadQuestionForReview(latest, questionId);
                                if (latest.stream().noneMatch(q -> q.id().equals(questionId))) {
                                    Dialogs.showMessageDialog(view,
                                            "This question has already been removed. The latest question bank has been loaded.");
                                }
                            });
                    return;
                }

                editorQuestions = List.copyOf(list);
                view.reloadQuestionForReview(editorQuestions, questionId);
                if (result == WriteResult.PENDING) {
                    showPendingPublication();
                    return;
                }

                Dialogs.showMessageDialog(

                    view,

                    "Question deleted.",

                    "Question bank",

                    JOptionPane.INFORMATION_MESSAGE

                );

            } catch (IOException ex) {

                throw new IllegalStateException(

                    ex.getMessage(),

                    ex

                );

            } finally {
                finishQuestionOperation(operation);
            }

        });

    }

    @Override

    public void roll() {
        if (session == null || activeControl().automated()) return;
        performRoll();
    }

    private void performRoll() {
        if (view.isCapturePlaying() || resolvingDialog || isSelectingOpponentPiece()) {
    	    return;
    	}

        tryAction(() -> {

            if (session.phase()

                    != GameSession.Phase.ROLL) {

                return;

            }

            recorder.roll(engine.roll(session, random));

            refresh();

            postMatchCheck();

        });

    }

    @Override

    public void pass() {
        if (!canRunHumanTimerAction()) return;
        performPass();
    }

    private void performPass() {
        if (view.isCapturePlaying() || resolvingDialog || isSelectingOpponentPiece()) {
    	    return;
    	}

        tryAction(() -> {

            engine.pass(session);
            recorder.record(Replay.Kind.PASS);

            refresh();

            postMatchCheck();

        });

    }

    private boolean canRunHumanTimerAction() {
        return actionDepth == 0 && !resolvingDialog && !isSelectingOpponentPiece()
                && view.isGameVisible() && !view.isPaused() && !view.isCapturePlaying()
                && session != null && session.phase() != GameSession.Phase.FINISHED
                && !activeControl().automated();
    }

    /** Resolves an accepted roll or skips an unrolled turn when the clock expires. */
    @Override
    public void timeOut() {
        if (!canRunHumanTimerAction()) return;
        // SRS 3.2.4.3.3 and 3.2.6.3.8: a legal move may not be skipped by waiting.
        // When the time runs out during a compulsory move, the game makes that move for the player.
        if (session.isUltraNextRoll() && session.phase() == GameSession.Phase.ROLL) {
            performRoll();                              // the surprise UltraBoost roll is compulsory too;
            return;                                     // the timer then asks for the move on its next tick
        }
        if (session.phase() == GameSession.Phase.SELECT_PIECE) {
            if (session.legalPieceIds().isEmpty()) {
                performPass();
            } else {
                performSelection(AiMoveStrategy.forLevel(AiLevel.EASY).choose(engine, session, aiRandom));
            }
            return;
        }
        tryAction(() -> {
            engine.timeOut(session);
            recorder.record(Replay.Kind.TURN);
            refresh();
            postMatchCheck();
        });
    }

    @Override

    public void selectPiece(String pieceId) {
        if (session == null || activeControl().automated()) return;
        performSelection(pieceId);
    }

    private void performSelection(String pieceId) {
        if (view.isCapturePlaying()) return;

        if (isSelectingOpponentPiece()) {
            tryAction(() -> resolveOpponentSelection(pieceId));
            return;
        }

        if (!canMovePiece(pieceId)) return;

        tryAction(() -> {

            CaptureMove.Before before = CaptureMove.observe(session, pieceId);
            GameEngine.MoveFeedback move =

                engine.move(session, pieceId);

            refreshCapture(before, Replay.Kind.MOVE, null, null, 0);


            resolveSpecial(pieceId, move.squareId());

if (isSelectingOpponentPiece()) {
    return;
}


completeTurnEffect();
refresh();
postMatchCheck();

        });

    }

    /** A normal move: no dialog is open, the dice are rolled, and the piece is one of the highlighted ones. */
    private boolean canMovePiece(String pieceId) {
        return !resolvingDialog
                && session.phase() == GameSession.Phase.SELECT_PIECE
                && session.legalPieceIds().contains(pieceId);
    }

    /**

     * Reads special squares from the SAME board

     * that the player sees in GameFrame.

     */

private void resolveOpponentSelection(String opponentPieceId) {

    var selection = session.pendingOpponentBackwardSelection().orElse(null);
    if (selection == null || !selection.targets().contains(opponentPieceId)) {
        return;
    }

    Piece opponent = session.findPiece(opponentPieceId);
    if (opponent == null || opponent.state() != Piece.State.TRACK) {
        return;
    }

    AiLevel initiator = activeControl();
    int die = selection.die();

    CaptureMove.Before before = CaptureMove.observe(session, opponentPieceId);
    GameEngine.MoveFeedback result = engine.applyOpponentBackward(session, opponentPieceId);
    boolean opponentMoved =
            result.steps() != 0
            && result.squareId() != null;
    view.setOpponentSelectionIds(Set.of());

    refreshCapture(before, Replay.Kind.OPPONENT, null, SurpriseOutcome.OPPONENT_BACKWARD, die);

    resolvingDialog = true;
    try {
        view.showSurprise(
                "Opponent Backward!\n"
                + "Die result: " + die + "\n"
                + opponent.color().label()
                + " piece " + (opponent.number() + 1)
                + " moved " + Math.abs(result.steps())
                + " squares backward.", initiator.automated()
        );
    } finally {
        resolvingDialog = false;
    }
    if (opponentMoved) {
        Board.Cell landing = session.board().cell(result.squareId());

        if (landing != null
                && ("question".equals(landing.symbol())
                    || "surprise".equals(landing.symbol()))) {
            // The displaced piece's owner now controls the nested effect (effectControl); the initiator does not.
            engine.beginOpponentEffect(session, opponentPieceId);
            recorder.record(Replay.Kind.TURN);
        }
    }
    if (opponentMoved) {
        Board.Cell landingCell =
                session.board().cell(result.squareId());

        if (landingCell != null) {
            String symbol = landingCell.symbol();

            if ("question".equals(symbol)
                    || "surprise".equals(symbol)) {

                // The opponent's special square must be resolved
                // before the original player's turn continues.
            	resolveSpecial(opponentPieceId, result.squareId());

            	// Another OPPONENT_BACKWARD is waiting for a piece selection.
            	// Do not complete any suspended turn yet.
                if (isSelectingOpponentPiece()) {
            	    refresh();
            	    return;
            	}
            }
        }
    }

 // Complete the current effect.
 // GameEngine handles earned rolls and suspended turns.
 completeTurnEffect();

 refresh();
 postMatchCheck();
}

/** A human presses to roll the die of a surprise. A computer player rolls by itself. */
private void askForSurpriseRoll(PlayerColor roller, String message) {
    if (effectControl(roller).automated()) return;
    resolvingDialog = true;
    try {
        view.askSurpriseRoll(message);
    } finally {
        resolvingDialog = false;
    }
}

private void resolveSpecial(
        String pieceId,
        String squareId) {

	if (squareId == null
	        || session.phase() == GameSession.Phase.FINISHED) {
	    return;
	}

	while (squareId != null
	        && session.phase() != GameSession.Phase.FINISHED) {

	    String nextSquare = null;

	    Piece piece = session.findPiece(pieceId);

        if (piece == null

                || piece.state() == Piece.State.CASTLE

                || piece.state() == Piece.State.FINISHED) {

            return;

        }

        Board.Cell square =

            session.board().cell(squareId);

        if (square == null) {
            return;
        

        }

        if ("question".equals(square.symbol())) {

            var presentation = questions.nextForPlay(engine.questionLandingDifficulty(session, pieceId));
            Question question = presentation.displayed();
            var pending = engine.beginQuestion(session, pieceId, question);
            try {
                QuestionDialog.Result result;
                resolvingDialog = true;
                try {
                    PlayerColor owner = piece.color();
                    java.util.function.ToIntFunction<AiLevel> computerAnswer = level -> {
                        Question original = presentation.original();
                        int answer = AiMoveStrategy.answer(level, original.difficulty(), original.text(),
                                original.choices(), aiRandom);
                        return presentation.displayIndex(answer);
                    };
                    if (control(owner).automated()) {
                        result = QuestionDialog.askRecorded(view, session, pending, computerAnswer.applyAsInt(control(owner)));
                    } else {
                        // The player may leave while the question is open: the computer then answers this same question.
                        var absence = new QuestionDialog.Absence(session.findPlayer(owner).name(),
                                new IdleWatch(QUESTION_ASK_AFTER, QUESTION_TAKE_OVER_AFTER),
                                () -> canStepAway(owner), substitute -> {
                                    handOver(owner, substitute);
                                    return computerAnswer.applyAsInt(substitute);
                                }, session.cheetah() == null && anotherHumanIsPresent(owner));   // against the cheetah all are one team
                        result = QuestionDialog.askRecorded(view, session, pending, absence,
                                paidAnswer(owner, question));
                        if (!control(owner).automated()) view.playerActed(owner);
                    }
                } finally {
                    resolvingDialog = false;
                }
                if (result.selected() < 0) return;

                CaptureMove.Before before = CaptureMove.observe(session, pieceId);
                var accepted = engine.applyPendingQuestion(session, pieceId, pending);
                refreshCapture(before, Replay.Kind.QUESTION,
                        new Replay.Answer(accepted.question(), accepted.selected(), accepted.correct()), null, 0);
            } finally {
                session.cancelQuestion(pending);
            }

            Piece updated = session.findPiece(pieceId);
            if (updated != null
                    && updated.state() != Piece.State.CASTLE
                    && updated.state() != Piece.State.FINISHED
                    && !updated.squareId(session.board()).equals(squareId)) {

            	nextSquare = updated.squareId(session.board());

            }

        

} else if ("surprise".equals(square.symbol())) {
    SurpriseOutcome outcome = SurpriseOutcome.draw(random);

    if (outcome == SurpriseOutcome.OPPONENT_BACKWARD && session.cheetah() != null) {
        askForSurpriseRoll(piece.color(), "Roll the die to push the cheetah back.");
        int die = random.nextInt(6) + 1;
        String message = "Die result: " + die + "\n" + engine.pushCheetahBack(session, pieceId, die).message();
        recorder.record(Replay.Kind.SURPRISE, null, null, outcome, 0);
        refresh();
        resolvingDialog = true;
        try {
            view.showSurprise(message, effectControl(piece.color()).automated());
        } finally {
            resolvingDialog = false;
        }
        return;
    }

    if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) {
        askForSurpriseRoll(piece.color(), "Roll the die to move an opponent's piece backward.");
        var selection = engine.beginOpponentBackward(session, pieceId, random);
        int die = selection.die();
        view.setOpponentSelectionIds(selection.targets());
        recorder.note(isSelectingOpponentPiece() ? "Opponent selection started."
                : "No eligible opponent piece. Surprise canceled.");
        recorder.record(Replay.Kind.SURPRISE,null,null,outcome,die);

        resolvingDialog = true;
        try {
            if (isSelectingOpponentPiece()) {
                view.showSurprise(
                    "Opponent die: " + die + "\n" + (effectControl(piece.color()).automated()
                            ? (session.cheetah() == null ? AiLevel.COMPUTER : "AI") + " is choosing an opponent piece."
                            : "Choose a red highlighted opponent piece on the board."),
                    effectControl(piece.color()).automated()
                );
            } else {
                view.showSurprise(
                    "Opponent die: " + die + "\nNo eligible opponent piece. Surprise canceled.",
                    effectControl(piece.color()).automated()
                );
            }
        } finally {
            resolvingDialog = false;
        }
        return;
    }

    CaptureMove.Before before = CaptureMove.observe(session, pieceId);
    GameEngine.SurpriseFeedback feedback =
            engine.applySurprise(session, pieceId, outcome, random);

    refreshCapture(before, Replay.Kind.SURPRISE, null, outcome, 0);

    resolvingDialog = true;
    try {
        view.showSurprise(feedback.message(), effectControl(piece.color()).automated());
    } finally {
        resolvingDialog = false;
    }

    if (feedback.landingSquare() != null
            && !feedback.landingSquare().equals(squareId)) {
        nextSquare = feedback.landingSquare();
    }

    } // End surprise

    squareId = nextSquare;

    } // End while

    } // End resolveSpecial

    private void postMatchCheck() {

        if (session.phase() != GameSession.Phase.FINISHED || matchSaved || handledCompletion == session) return;
        // Claim this completion before a modal retry dialog can dispatch another callback.
        handledCompletion = session;
        if (session.cheetah() != null) {
            view.stopObservingSession();
            view.showTeamEnd(session, awaySince.keySet().stream().map(this::summaryFor)
                    .filter(ReturnSummary::hasNews).toList());
            return;
        }

        String info;
        while (true) {
            try {
                var entry = history.save(session);
                matchSaved = true;
                closeCheckpoint();
                info = saveReplay(entry);
                break;
            } catch (IOException | SecurityException ex) {
                info = historySaveFailure(ex);
                if (Dialogs.showConfirmDialog(view, info, "Retry saving history?",
                        JOptionPane.YES_NO_OPTION, JOptionPane.ERROR_MESSAGE) != JOptionPane.YES_OPTION) break;
            }
        }
        view.stopObservingSession();
        view.showMatchEnd(session, info, awaySince.keySet().stream().map(this::summaryFor)
                .filter(ReturnSummary::hasNews).toList());

    }

    /**
     * Why the match history could not be saved, in words a player understands. The message of the exception
     * holds the full paths of the files on this computer, so it is not shown. Windows refuses the change
     * (access denied) while another program, such as Excel, keeps the history file open.
     */
    public static String historySaveFailure(Exception failure) {
        String reason = failure instanceof java.nio.file.AccessDeniedException
                ? "The history file is open in another program. Close it and try again."
                : "The history file could not be written. Try again later.";
        return "Could not save local history: " + reason;
    }

    /**
     * Saves the finished match's replay next to its history entry and returns the message for the end screen.
     * A replay that cannot be saved does not undo the saved history.
     */
    private String saveReplay(HistoryRepository.Entry entry) {
        try {
            replays.save(entry, recorder.complete());
            return "Game saved in your local match history.";
        } catch (IOException | RuntimeException ex) {
            return "Game saved, but its replay could not be saved.";
        }
    }

    @Override

    public void history() {
        if(view.isCapturePlaying()) return;

        tryAction(() -> {

            try {

                var entries = history.readEntries();
                view.showHistory(entries, replays.available(entries));

            } catch (IOException ex) {

                throw new IllegalStateException(

                    "Could not read history",

                    ex

                );

            }

        });

    }

    @Override

    public void exportHistory() {
        if(view.isCapturePlaying()) return;

        JFileChooser chooser = Dialogs.fileChooser();

        chooser.setDialogTitle(

            "Export Cheetah Ludo results as CSV"

        );

        chooser.setSelectedFile(

            new java.io.File("cheetah-ludo-history.csv")

        );

        if (chooser.showSaveDialog(view)

                != JFileChooser.APPROVE_OPTION) {

            return;

        }

        Path path =

            chooser.getSelectedFile().toPath();

        if (!path.getFileName()

                .toString()

                .toLowerCase(Locale.ROOT)

                .endsWith(".csv")) {

            path = path.resolveSibling(

                path.getFileName() + ".csv"

            );

        }

        if (Files.exists(path)) {

            int confirm =

                Dialogs.showConfirmDialog(

                    view,

                    "Replace existing file?",

                    "Export",

                    JOptionPane.YES_NO_OPTION

                );

            if (confirm != JOptionPane.YES_OPTION) {

                return;

            }

        }

        try {

            history.export(path);

            Dialogs.showMessageDialog(

                view,

                "Saved to:\n" + path.toAbsolutePath()

            );

        } catch (IOException ex) {

            view.showError(ex);

        }

    }

    @Override public void watchReplay(HistoryRepository.Entry entry) {
        if (!view.isHistorySelection(entry)) return;
        long request = ++replayRequest;
        new SwingWorker<Optional<Replay>,Void>() {
            @Override protected Optional<Replay> doInBackground() { return replays.load(entry); }
            @Override protected void done() {
                if (request != replayRequest || !view.isHistorySelection(entry)) return;
                try {
                    var replay = get();
                    if (replay.isPresent()) view.showReplay(replay.get());
                    else view.markReplayUnavailable(entry.gameId());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ex) {
                    view.markReplayUnavailable(entry.gameId());
                }
            }
        }.execute();
    }

    private void refreshCapture(CaptureMove.Before before, Replay.Kind kind,
                                Replay.Answer answer, SurpriseOutcome surprise, int opponentDie) {
        CaptureMove capture = before.resolved();
        recorder.record(kind,capture,answer,surprise,opponentDie);
        if (!session.publishMovement(before, capture)) refresh();
        if (capture != null && !view.playCapture(capture)) {
            throw new java.util.concurrent.CancellationException();
        }
    }

    private void observeSession() {
        view.observeSession(session, () -> activeControl().automated());
    }

    private void refresh() {

        view.render(session, activeControl().automated());

    }

    private void tryAction(Runnable action) {
        actionDepth++;
        boolean finished = false;
        try {

            action.run();
            finished = true;

        } catch (java.util.concurrent.CancellationException abandonedMatch) {
            // Leaving the board cancels the rest of this move, including chained dialogs.
        } catch (RuntimeException ex) {

            ex.printStackTrace();

            view.showError(ex);

        } finally {
            if (--actionDepth == 0 && finished) {
                showReturnSummaries();
                gameAvailabilityChanged();
                if (view.isGameVisible()) storeCheckpoint();
            }
        }

    }
    @Override
    public void editAdminAccount() {
        tryAction(() -> {
            requireAdmin();
            try {
                Runnable authorizeWrite = adminSession.guardCurrentGeneration();
                new AdminAccountDialog(view, loadAdminProfileEmail(),
                        adminAuthService.codeVersion() != null, email -> {
                            authorizeWrite.run();
                            return updateAdminProfileEmail(email);
                        }, (parent, generate) -> updateAdminCode(parent, generate, authorizeWrite)).setVisible(true);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
    }

    private String updateAdminProfileEmail(String email) {
        requireAdmin();
        try {
            String saved = adminEmailRepository.updateEmail(email);
            view.showAdminEmail(saved);
            return saved;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private boolean updateAdminCode(Component parent, boolean generate, Runnable authorizeWrite) {
        try {
            authorizeWrite.run();
            byte[] version = adminAuthService.codeVersion();
            if (!verifyAdminFactor(parent, Factor.PASSWORD, false)
                    || (version != null && !verifyAdminFactor(parent, Factor.CODE, false))) {
                return false;
            }
            return changeAdminCode(parent, version, generate, authorizeWrite);
        } catch (IOException | RuntimeException ex) {
            Dialogs.showMessageDialog(parent, ex.getMessage(),
                    "Admin Security", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }
}
