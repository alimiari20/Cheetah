package view;

import static view.Theme.Tone.*;

import java.util.LinkedHashSet;
import javax.swing.*;
import javax.swing.border.*;

import model.*;
import security.AdminAudit;
import java.util.Set;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Prototype-inspired desktop shell: real menu/setup/game/history/admin screens. */
public final class GameFrame extends JFrame implements GameObserver {
    private GameSession observedSession;
    private BooleanSupplier observedAutomation;
    private Consumer<GameEvent.QuestionAnswered> questionFeedback;

    public void observeSession(GameSession session, BooleanSupplier automated) {
        stopObservingSession();
        observedSession = Objects.requireNonNull(session);
        observedAutomation = Objects.requireNonNull(automated);
        observedSession.addObserver(this);
    }

    public void stopObservingSession() {
        if (observedSession != null) observedSession.removeObserver(this);
        observedSession = null;
        observedAutomation = null;
        questionFeedback = null;
    }

    void setQuestionFeedback(Consumer<GameEvent.QuestionAnswered> feedback) {
        questionFeedback = feedback;
    }

    void clearQuestionFeedback(Consumer<GameEvent.QuestionAnswered> feedback) {
        if (questionFeedback == feedback) questionFeedback = null;
    }

    @Override public void update(GameEvent event) {
        if (event instanceof GameEvent.QuestionAnswered answer && questionFeedback != null) {
            questionFeedback.accept(answer);
        } else if (event instanceof GameEvent.TokenMoved && observedSession != null) {
            render(observedSession, observedAutomation.getAsBoolean());
        }
    }

    public interface Actions {
        default ProfileRepository shop() { return null; }
        void openAdminDashboard();
        void showAdminSecurity();
        void showSecurityDashboard();
    	void logoutAdmin();
        void newGame();
        default boolean canRematch(GameSession completed) { return false; }
        default boolean rematch(GameSession completed) { return false; }
        void startConfiguredGame(SetupDialog.Config config);
        GameSession preview(Difficulty difficulty,List<PlayerColor> colors);
        void showMenu();
        void editAdminAccount();
        void roll();
        void pass();
        void timeOut();
        void selectPiece(String id);
        void history();
        default void watchReplay(HistoryRepository.Entry entry) {}
        void exportHistory();
        void questionAdmin();
        /** The state of the whole question bank, and the two ways from there into the editor. */
        default void questionControl() {}
        /** The requirements of the SRS with their tests and the results of the last run, read again at every call. */
        default void requirementsMap() {}
        default void addQuestion(QuestionHealth.Topic topic,Difficulty difficulty) {}
        default void fixQuestion(String questionId) {}
        /** Questions made from study material: make them, then add or change them one at a time. */
        default void questionGenerator() {}
        default void openStudyMaterial() {}
        default void makeQuestions(String material,Set<String> decided) {}
        default void addSuggestion(Question question) {}
        default void editSuggestion(Question question) {}
        void saveQuestion(Question question);
        default void suggestQuestionDifficulty(String editId,String prompt,List<String> choices,int correct) {}
        void deleteQuestion(String questionId);
        default void gameAvailabilityChanged() {}
        /** The computer may play for this player now: they are here, still playing, and another human stays. */
        default boolean canStepAway(PlayerColor color) { return false; }
        default void stepAway(PlayerColor color,AiLevel substitute) {}
        default void comeBack(PlayerColor color) {}
    }
    /** Humans the computer plays for at the moment; {@link #playerControls} has the substitute's level for them. */
    private Set<PlayerColor> awayPlayers=Set.of();
    private boolean seatsOpen;                   // a match is running in which players may leave and come back
    private IdleWatch idle;
    private record IdleTurn(GameSession session,Player player,int turn,int depth,GameSession.Phase phase,boolean choosingOpponent){}
    private IdleTurn idleTurn;
    private long idleTick;
    private final Timer idleTimer=new Timer(250,e->tickIdle());
    private Runnable stopListening=()->{};
    private final AwayPrompt awayPrompt=new AwayPrompt(this::waitForPlayer,this::leaveFromPrompt);
    private final Timer seatRetry=new Timer(100,null);   // a leave button pressed during a capture waits for its end
    /** Own turns in a row that a human let run out without doing anything; only then the game asks whether they are there. */
    private final java.util.Map<PlayerColor,Integer> missedTurns=new java.util.EnumMap<>(PlayerColor.class);
    private final java.util.Map<PlayerColor,Integer> lastMissedTurn=new java.util.EnumMap<>(PlayerColor.class);
    static final int MISSED_BEFORE_ASKING=2;
    private Actions actions;
    private String previewPieceId;
    private String blockedPieceId;   // a hero of the current player under the mouse that cannot move
    private java.util.Map<PlayerColor,AiLevel> playerControls = java.util.Map.of();
    private final CardLayout screenLayout=new CardLayout();
    private final JPanel screens=new JPanel(screenLayout);
    private final GlobalHeader header=new GlobalHeader();
    private final SecurityDashboardPage securityDashboard = new SecurityDashboardPage(this::showMainMenu);
    private final SetupPage setupPage;
    private final HistoryPage historyPage;
    private final ReplayPage replayPage = new ReplayPage(() -> show("HISTORY"));
    private final QuestionAdminPage adminPage;
    private final BoardPanel boardPanel=new BoardPanel();
    private final BoardGuide boardGuide = new BoardGuide();
    private final JLabel turnLabel=Theme.label("Player 1",14,Font.BOLD,ACCENT);
    private final JLabel turnCounter=Theme.label("TURN 01",11,Font.BOLD,MUTED);
    /** Live total game duration (SRS 3.2.2.3.8), refreshed every second while a match is running. */
    private final JLabel clockLabel=Theme.label("TIME  00:00",12,Font.BOLD,ON_SCENE);
    private final Timer clock=new Timer(1000,e->updateClock());
    private GameSession clockSession;
    // pause: the screen is covered, buttons and keys do nothing, and the clock does not count the paused time
    private JButton accessButton;                                     // ♿ in the top row; it still works while paused
    private final PauseOverlay pauseOverlay=new PauseOverlay();
    private boolean paused;                    // the paused time itself is kept by GameSession
    private final JLabel diceDetails=Theme.label("Roll to begin",12,Font.BOLD,TEXT);
    private final JLabel resultValue =
            Theme.label("–", 30, Font.BOLD, ACCENT);

    	private final JLabel movementValue =
            Theme.label("READY", 14, Font.BOLD, ACCENT);
    private final JLabel phaseLabel=Theme.label("READY TO ROLL",12,Font.BOLD,SUCCESS);
    private final JLabel instruction=Theme.label("Choose Roll Dice to begin",13,Font.BOLD,MUTED);
    private final JButton rollButton=Theme.button("ROLL DICE  ⚄",true);
    // no pass button: with no legal move the turn passes by itself after a short moment
    private static final int AUTO_PASS_MILLIS=1500;
    // turn timer: each player has 30 seconds; a coloured line around their card runs down
    private static final int TURN_SECONDS=30;
    // three turns in a row lost on time: nobody is playing, so the game pauses itself
    private static final int IDLE_TIMEOUTS=3;
    private int timeoutsInRow;
    private final Timer turnTimer=new Timer(100,e->tickTurnTimer());   // the time itself comes from the clock, not from the ticks
    private GameSession timerSession;
    private Player timerPlayer;
    private int timerTurn,timerEffectDepth;
    private GameSession.Phase timerPhase;
    private long turnElapsed,noMoveElapsed,lastTick;
    private boolean renderedAutomated,selectingOpponent;
    private PlayerCard activeCard;
    private final JPanel leftPlayers=UiKit.transparent();
    private final JPanel rightPlayers=UiKit.transparent();
    // cards of the players whose castle is in a bottom corner stand at the bottom of the column, beside their castle
    private final JPanel leftBottomPlayers=UiKit.transparent(), rightBottomPlayers=UiKit.transparent();
    private final DieFace regularFace=new DieFace(),specialFace=new DieFace();
    /** The roll the dice show: a different roll object is a new roll, and the dice tumble. */
    private DiceRoll shownRoll;
    // the game screen has no header row, so the board gets its height: MENU, pause and the eye stand on top of the
    // left column; the clock, the day/night switch and the language box (lent by the header) on top of the right one
    private final JPanel gameTopLeft=UiKit.transparent(new FlowLayout(FlowLayout.LEADING,6,0)), gameTopRight=UiKit.transparent(new ClockRow());
    private final JLabel multiplier=Theme.label("",12,Font.BOLD,ACCENT);
    // seconds left in the turn, written as a number above the dice (red in the last 10 seconds)
    private final JLabel countdown=Theme.label(" ",20,Font.BOLD,ACCENT);
    private boolean countdownHurry;
    // how the two dice give the movement: "5 × 2 = 10", with the reason in two small lines under it
    private final JLabel formula=Theme.label(" ",22,Font.BOLD,ACCENT);
    private final JLabel formulaHint=Theme.label(" ",11,Font.PLAIN,MUTED);
    private static final String EMPTY_HINT="<html><center>&nbsp;<br>&nbsp;</center></html>";   // keeps the two lines, so nothing jumps
    private final JLabel specialDieLabel =
            Theme.label("BOOST DIE", 11, Font.BOLD, MUTED);
    private final PlayerMenuPage menuPage;
    private final CheetahCard.Status cheetahStatus=new CheetahCard.Status();
    /** Move history: one short, coloured line per event, newest first, grouped by turn. */
    private final JPanel history=new JPanel();
    private final AdminDashboardPage dashboard;
    private final QuestionControlPage controlPage;
    private final RequirementsMapPage requirementsPage = new RequirementsMapPage(this::showMainMenu, () -> actions.requirementsMap());
    private Runnable editorBack=()->actions.showMenu();      // where the editor's back button returns to
    private final QuestionGeneratorPage generatorPage;
    private JMenuItem homeMenuItem;
    private JMenuItem newGameMenuItem;
    private JMenuItem playersMenuItem;
    private boolean adminMode;
    private String currentScreen="MENU";

    public GameFrame(){
        super("Cheetah Ludo");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        Rectangle r=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1390,r.width),Math.min(910,r.height));
        Dimension smallest=new Dimension(Math.min(890,r.width),Math.min(670,r.height));
        setMinimumSize(smallest);
        keepAtLeast(smallest);
        setLocationRelativeTo(null);
        screens.add(menuPage=new PlayerMenuPage(
                () -> actions.newGame(), () -> actions.history(),
                () -> actions.openAdminDashboard(),
                this::showRules, this::confirmExit), "MENU");
        dashboard = new AdminDashboardPage(
                () -> actions.logoutAdmin(), () -> actions.questionAdmin(),
                () -> actions.history(), () -> actions.editAdminAccount(),
                () -> actions.showAdminSecurity(), () -> actions.showSecurityDashboard(),
                () -> actions.questionControl(), () -> actions.requirementsMap());
        screens.add(dashboard, "DASHBOARD");
        screens.add(securityDashboard, "SECURITY");
        controlPage = new QuestionControlPage(this::showMainMenu, (topic, level) -> actions.addQuestion(topic, level),
                question -> actions.fixQuestion(question.id()), () -> actions.questionGenerator());
        generatorPage = new QuestionGeneratorPage(() -> actions.questionControl(), () -> actions.openStudyMaterial(),
                (material, decided) -> actions.makeQuestions(material, decided),
                question -> actions.addSuggestion(question), question -> actions.editSuggestion(question));
        screens.add(generatorPage, "GENERATOR");
        screens.add(controlPage, "CONTROL");
        screens.add(requirementsPage, "REQUIREMENTS");
        setupPage=new SetupPage(()->{if(actions!=null)actions.showMenu();},config->{if(actions!=null)actions.startConfiguredGame(config);});
        screens.add(setupPage,"SETUP");
        screens.add(buildGameScreen(),"GAME");
        historyPage=new HistoryPage(()->{if(actions!=null)actions.showMenu();},()->{if(actions!=null)actions.exportHistory();},
                entry -> {if(actions!=null)actions.watchReplay(entry);});
        screens.add(historyPage,"HISTORY");
        screens.add(replayPage,"REPLAY");
        adminPage=new QuestionAdminPage(()->{if(actions!=null)editorBack.run();},
                q->{if(actions!=null)actions.saveQuestion(q);},id->{if(actions!=null)actions.deleteQuestion(id);},
                (id,prompt,choices,correct)->{if(actions!=null)actions.suggestQuestionDifficulty(id,prompt,choices,correct);});
        screens.add(adminPage,"ADMIN");
        JPanel shell=GlobalHeader.wrap(screens,header);
        Messages.bind(shell, () -> setTitle(Messages.get("Cheetah Ludo")));
        setContentPane(shell);
        boardPanel.setOnPreview(id -> {
            if (Objects.equals(previewPieceId, id)) return;
            previewPieceId = id;
            Messages.refresh(movementValue);
            Messages.refresh(instruction);
        });
        boardPanel.setOnBlockedHover(id -> {
            if (Objects.equals(blockedPieceId, id)) return;
            blockedPieceId = id;
            Messages.refresh(instruction);
        });
        boardPanel.setOnSelect(id->{playerActed();if(actions!=null)actions.selectPiece(id);});
        rollButton.addActionListener(e->{playerActed();if(actions!=null)actions.roll();});
        bindShortcut(KeyEvent.VK_R,"roll",()->{if(tactical!=null){tactical.roll();return;}if(actions!=null && isGameVisible() && !paused){playerActed();actions.roll();}});
        bindShortcut(KeyEvent.VK_ESCAPE,"pause",()->{if(tactical!=null){tactical.pause();return;}if(isGameVisible())setPaused(!paused);});
        setGlassPane(pauseOverlay);
        getLayeredPane().add(awayPrompt,JLayeredPane.PALETTE_LAYER);
        seatRetry.setRepeats(false);
        buildMenu();
        Messages.refresh(this);
    }
    /** A short greeting with a melody when the game opens. It goes away by itself, or at once with a click or a key. */
    public void showWelcome(){
        if(!"MENU".equals(currentScreen))return;
        WelcomeBanner.show(getLayeredPane(),this::showStory);
        sounds.setEnabled(FamilySettings.sound);
        sounds.cue(D13Soundscape.Cue.WELCOME);
    }
    private boolean storyMusic;
    /** The story of the cheetah behind the buttons of the menu. Its music plays only this once; later it is silent. */
    private void showStory(){
        menuPage.playStory();
        if(!isShowing() || !"MENU".equals(currentScreen) || SoftUi.still())return;
        storyMusic=true;
        sounds.hush();
        sounds.setEnabled(FamilySettings.sound);
        sounds.story(()->FamilySettings.sound && !SoftUi.still());
    }
    private CheetahOpening opening;
    /** A picture of the match in the blue look of the usual game. The opening shows it until the cheetah has run past. */
    private java.awt.image.BufferedImage usualLook(){
        JLayeredPane pane=getLayeredPane();
        double scale=Math.max(1,getGraphicsConfiguration().getDefaultTransform().getScaleX());
        var picture=new java.awt.image.BufferedImage((int)Math.ceil(pane.getWidth()*scale),(int)Math.ceil(pane.getHeight()*scale),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g=picture.createGraphics();
        g.scale(scale,scale);
        Theme.setSunset(false);
        try { pane.paint(g); } finally { g.dispose();Theme.setSunset(true); }
        return picture;
    }
    /** The start of a match against the cheetah: the look of the game changes behind it while it walks over the screen, and it says "Try to beat me!". The match waits. */
    public void showCheetahOpening(){
        if(!isGameVisible() || isCheetahOpening() || clockSession==null || clockSession.cheetah()==null)return;
        cheetahStatus.away(!CheetahMedal.still());
        opening=CheetahOpening.show(getLayeredPane(),clockSession.cheetah().lives(),this::usualLook,()->cheetahStatus.medalIn(getLayeredPane()),()->{
            opening=null;
            cheetahStatus.away(false);
            sounds.hush();
            if(actions!=null)actions.gameAvailabilityChanged();   // a computer player may start now
        });
        if(actions!=null)actions.gameAvailabilityChanged();
        sounds.setEnabled(FamilySettings.sound);
        sounds.cue(D13Soundscape.Cue.CHEETAH);
    }
    public boolean isCheetahOpening(){return opening!=null;}
    public void openCaptureLab(GameEngine engine) {
        setJMenuBar(null);
        JPanel shell=GlobalHeader.wrap(new CaptureLab(engine, boardPanel),header);
        Messages.bind(shell, () -> setTitle(Messages.get("Cheetah Ludo — Capture Lab")));
        setContentPane(shell);
        Messages.refresh(this);
        setVisible(true);
    }
    private D13Mode tactical;
    /** The pages before a 2 vs 2 match have its look too; after them the look is that of the screen below. */
    void deluxe(boolean on){Theme.setDeluxe(on || "LUDO13".equals(currentScreen));}
    void openTeams(D13Mode mode,TeamBoard page) {
        tactical=mode;
        screens.add(page,"LUDO13");
        Messages.refresh(page);   // added after the frame's own refresh: take the current language and direction
        if(getJMenuBar()!=null)getJMenuBar().setVisible(false);
        show("LUDO13");
        SwingUtilities.invokeLater(() -> Passage.letGo(this));
    }
    void leaveTeams(TeamBoard page) {
        tactical=null;
        screens.remove(page);
        if(getJMenuBar()!=null)getJMenuBar().setVisible(true);
        showMainMenu();
    }
    @Override public void dispose() {
        if(tactical!=null)tactical.close();
        stopObservingSession();
        currentScreen = "MENU";
        if(opening!=null)opening.close();
        Theme.setSunset(false);
        Theme.setDeluxe(false);
        stopTurnTimer();
        syncIdleTimer();
        warningSound.stop();
        sounds.close();
        replayPage.close();
        boardPanel.cancelCapture();
        boardPanel.cancelHop();
        clock.stop();
        if (actions != null) actions.gameAvailabilityChanged();
        super.dispose();
    }
    public void setActions(Actions a){
        actions=Objects.requireNonNull(a);
        if (setupPage!=null) setupPage.setShop(a.shop());
    }

    void openShop() {
        var repository = actions==null ? null : actions.shop();
        if (repository==null) Dialogs.showMessageDialog(this,"Profiles are unavailable.");
        else Dialogs.showPage(this,new ShopPage(repository),"CHEETAH SHOP");
    }
    public boolean isGameVisible(){return "GAME".equals(currentScreen);}
    private void show(String key){
        if (!"ADMIN".equals(key) && !confirmQuestionExit(() -> show(key))) return;
        if (isGameVisible() && !"GAME".equals(key)) stopObservingSession();
        currentScreen=key;
        if(storyMusic && !"MENU".equals(key)){storyMusic=false;sounds.hush();}
        if(!isGameVisible() && opening!=null)opening.close();
        Theme.setSunset(isGameVisible() && clockSession!=null && clockSession.cheetah()!=null);
        Theme.setDeluxe("LUDO13".equals(key));
        if(!"REPLAY".equals(key))replayPage.close();
        if(!isGameVisible()){
            stopTurnTimer();
            clock.stop();
            boardPanel.cancelCapture();
            boardPanel.cancelHop();
            if(paused)setPaused(false);
        }else if(clockSession!=null){
            updateTurnTimer(clockSession,renderedAutomated);
            updatePlayers(clockSession);
            if(!paused && clockSession.phase()!=GameSession.Phase.FINISHED)clock.start();
        }
        syncIdleTimer();
        newGameMenuItem.setEnabled(!adminMode && !"REPLAY".equals(key) && tactical==null);
        header.lendControls(isGameVisible()?gameTopRight:null);
        if(isGameVisible()){Messages.refresh(gameTopLeft);Messages.refresh(gameTopRight);}
        screenLayout.show(screens,key);
        screens.revalidate();
        screens.repaint();
        if(actions!=null)actions.gameAvailabilityChanged();
    }
    public void showMainMenu(){show(adminMode ? "DASHBOARD" : "MENU");}
    public void showSetup(){setupPage.setPreviewProvider((diff,colors)->actions.preview(diff,colors));show("SETUP");}
    public void showGame(){show("GAME");}
    public void showHistory(List<HistoryRepository.Entry> entries){showHistory(entries,Set.of());}
    public void showHistory(List<HistoryRepository.Entry> entries,Set<Integer> replayIds){historyPage.setEntries(entries,replayIds);show("HISTORY");}
    public boolean isHistoryVisible(){return "HISTORY".equals(currentScreen);}
    public boolean isHistorySelection(HistoryRepository.Entry entry){
        return isHistoryVisible() && entry.equals(historyPage.selectedEntry());
    }
    public void markReplayUnavailable(int id){historyPage.markReplayUnavailable(id);}
    public void showReplay(Replay replay){replayPage.open(replay);show("REPLAY");}
    public void showQuestionAdmin(List<Question> questions){editorReturns("← DASHBOARD",()->actions.showMenu());adminPage.openQuestions(questions);show("ADMIN");}
    public void showQuestionControl(List<Question> questions){
        adminPage.openQuestions(List.of());          // the draft was already saved or given up
        controlPage.show(questions);
        show("CONTROL");
    }
    public void startQuestion(String category,Difficulty difficulty){backToControl();adminPage.startQuestion(category,difficulty);}
    public boolean selectQuestion(String id){backToControl();return adminPage.select(id);}
    private void backToControl(){editorReturns("← CONTROL CENTER",()->actions.questionControl());}
    private void editorReturns(String label,Runnable back){editorBack=back;adminPage.backLabel(label);}

    public void showQuestionGenerator(List<Question> bank){
        adminPage.openQuestions(List.of());
        generatorPage.open(bank);
        show("GENERATOR");
    }
    public boolean isQuestionGeneratorVisible(){return "GENERATOR".equals(currentScreen);}
    public void setQuestionGeneratorBusy(boolean busy){generatorPage.busy(busy);}
    public void setStudyMaterial(String text){generatorPage.setMaterial(text);}
    public void showSuggestions(StudyTerm.Material material,QuestionGenerator.Result result){generatorPage.show(material,result);}
    public void suggestionAdded(List<Question> bank){generatorPage.open(bank);}
    public void startDraft(Question draft){editorReturns("← QUESTION GENERATOR",()->actions.questionGenerator());adminPage.startDraft(draft);}
    public void reloadQuestionForReview(List<Question> questions, String id) {
        adminPage.reloadForReview(questions, id);
    }
    public boolean isQuestionAdminVisible(){return "ADMIN".equals(currentScreen);}
    public boolean confirmQuestionExit(Runnable proceed){
        return !adminMode || !isQuestionAdminVisible() || adminPage.confirmDiscard(proceed);
    }
    public boolean deferQuestionCompletion(Runnable task){return adminPage.deferCompletion(task);}
    public void beginQuestionWrite(){adminPage.beginWrite();}
    public void questionSaveCompleted(){adminPage.saved();}
    public boolean canCompleteQuestionEdit(){return isQuestionAdminVisible() && adminPage.canComplete();}

    /** The answer pairs to confirm, with the heading and the correct-answer marker in the chosen language (TQ-1). */
    static String alignmentReview(Question proposed) {
        var review = new StringBuilder(Messages.get("Check the English and Hebrew answer pairs before saving.")).append('\n');
        for (int i = 0; i < 4; i++) {
            review.append(i == proposed.correctIndex() ? "\n" + Messages.get("Correct") + ": " : "\n")
                    .append((char) ('A' + i)).append(". ").append(proposed.choices().get(i))
                    .append("\n").append(proposed.hebrew().choices().get(i)).append("\n");
        }
        return review.toString();
    }

    public boolean confirmQuestionAlignment(Question proposed) {
        var text = new JTextArea(alignmentReview(proposed), 16, 42);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        text.setCaretPosition(0);
        return Dialogs.showConfirmDialog(this, new JScrollPane(text), "Save these answer pairs?",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    @Override protected void processWindowEvent(java.awt.event.WindowEvent event) {
        // The X of the window goes back from an open page or prompt; one that must be answered stays.
        if(event.getID()==WindowEvent.WINDOW_CLOSING && GameDialog.top(this)!=null){GameDialog.top(this).goBack();return;}
        if(event.getID()==WindowEvent.WINDOW_CLOSING && tactical!=null){tactical.leave();return;}
        if (event.getID() == java.awt.event.WindowEvent.WINDOW_CLOSING && !confirmQuestionExit(() -> dispatchEvent(event))) return;
        super.processWindowEvent(event);
    }
    public void setQuestionAnalysisBusy(boolean busy){adminPage.analysisBusy(busy);}
    public void applySuggestedDifficulty(Difficulty difficulty){adminPage.applySuggestedDifficulty(difficulty);}
    public void updateQuestionAdmin(List<Question> questions){adminPage.showQuestions(questions);}
    public void showSavedQuestion(List<Question> questions, Question saved){adminPage.showSaved(questions, saved);}

    private void confirmExit() {
        if (UiKit.confirm(this, "Exit", "EXIT CHEETAH LUDO?",
                "Are you sure you want to close the game?", "EXIT GAME")) dispose();
    }
    private JPanel buildGameScreen(){
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(10,6),true);
        root.setBorder(new EmptyBorder(4,14,4,14));                // thin edges: the board gets the height
        // MENU leaves the game (the pause screen can leave it too), so there is no separate EXIT GAME button
        JButton menu=Theme.button("⌂  MENU",false);menu.addActionListener(e->{if(actions!=null)actions.showMenu();});
        JButton pause=Theme.button("",false);pause.addActionListener(e->setPaused(true));
        pause.setIcon(new PauseIcon());Messages.bind(pause, () -> pause.setToolTipText(Messages.get("Pause (Esc)")));               // just the pause symbol
        // no header row on this screen: these controls stand on top of the side columns (see gameTopLeft / gameTopRight)
        menu.setFont(Theme.font(11,Font.BOLD));menu.setPreferredSize(new Dimension(Math.min(menu.getPreferredSize().width,110),30));
        pause.setPreferredSize(new Dimension(48,30));
        JButton access=AccessibilityPanel.button();                 // accessibility: colour profiles and player symbols
        accessButton=access;
        Accessibility.whenChanged(this,GameFrame::accessibilityChanged);
        for(JButton fixed:new JButton[]{menu,pause,access}) fixed.putClientProperty(TextScale.KEEP_SIZE,true);   // the row keeps all three, with any text size
        gameTopLeft.add(menu);gameTopLeft.add(pause);gameTopLeft.add(access);
        clockLabel.setBorder(new EmptyBorder(0,4,0,0));
        gameTopRight.add(clockLabel,BorderLayout.LINE_START);       // the header lends its day/night switch and language box (LINE_END)

        // centre: the board itself, as big as possible: it takes the whole height of the window
        boardPanel.setOpaque(false);boardPanel.setPreferredSize(new Dimension(640,640));
        root.add(boardPanel,BorderLayout.CENTER);

        // left side: players + the dice
        leftPlayers.setLayout(new BoxLayout(leftPlayers,BoxLayout.Y_AXIS));
        rightPlayers.setLayout(new BoxLayout(rightPlayers,BoxLayout.Y_AXIS));
        leftBottomPlayers.setLayout(new BoxLayout(leftBottomPlayers,BoxLayout.Y_AXIS));
        rightBottomPlayers.setLayout(new BoxLayout(rightBottomPlayers,BoxLayout.Y_AXIS));
        // Hebrew swaps the two columns: the cards move so each one still stands on its castle's side
        Messages.bind(rightBottomPlayers,()->{if(clockSession!=null)SwingUtilities.invokeLater(()->{if(clockSession!=null)updatePlayers(clockSession);});});
        JPanel diceCard=UiKit.transparent(new GridBagLayout());
        GridBagConstraints c=new GridBagConstraints();
        c.gridx=0;c.fill=GridBagConstraints.HORIZONTAL;c.weightx=1;c.insets=new Insets(0,0,8,0);
        JLabel diceTitle=UiKit.goldLabel("REGULAR DIE");diceTitle.setHorizontalAlignment(SwingConstants.CENTER);
        turnLabel.setHorizontalAlignment(SwingConstants.CENTER);
        diceCard.add(turnLabel,c);
        countdown.setHorizontalAlignment(SwingConstants.CENTER);
        c.insets=new Insets(0,0,4,0);diceCard.add(countdown,c);c.insets=new Insets(0,0,8,0);
        JPanel faces=UiKit.transparent(new GridLayout(1,2,6,0));            // the two dice always side by side
        diceTitle.setFont(Theme.font(10,Font.BOLD));specialDieLabel.setFont(Theme.font(10,Font.BOLD));
        JPanel regularGroup=UiKit.transparent(new BorderLayout(0,4));
        JPanel regularHolder=UiKit.transparent(new FlowLayout(FlowLayout.CENTER,0,0));regularHolder.add(regularFace);
        Messages.bind(regularFace, () -> regularFace.setToolTipText(Messages.get(
                "Regular die (1–6). Used alone on ordinary Easy rolls and in the Home lane.")));
        regularGroup.add(regularHolder,BorderLayout.CENTER);regularGroup.add(diceTitle,BorderLayout.SOUTH);
        JPanel specialGroup=UiKit.transparent(new BorderLayout(0,4));
        specialDieLabel.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel specialHolder=UiKit.transparent(new FlowLayout(FlowLayout.CENTER,0,0));specialHolder.add(specialFace);
        specialGroup.add(specialHolder,BorderLayout.CENTER);specialGroup.add(specialDieLabel,BorderLayout.SOUTH);
        faces.add(regularGroup);faces.add(specialGroup);
        faces.setMinimumSize(new Dimension(160,90));
        diceCard.add(faces,c);
        formula.setHorizontalAlignment(SwingConstants.CENTER);formulaHint.setHorizontalAlignment(SwingConstants.CENTER);
        c.insets=new Insets(2,0,0,0);diceCard.add(formula,c);
        c.insets=new Insets(0,0,0,0);diceCard.add(formulaHint,c);
        // one clear message under the dice (what to do now and how far you can move)
        instruction.setHorizontalAlignment(SwingConstants.CENTER);instruction.setFont(Theme.font(14,Font.BOLD));
        c.insets=new Insets(10,0,4,0);diceCard.add(instruction,c);
        rollButton.setPreferredSize(new Dimension(190,46));
        c.insets=new Insets(0,0,0,0);c.weighty=1;diceCard.add(Box.createVerticalGlue(),c);
        // the dice scroll if big text or a low window leaves too little room; the roll button under them is always visible
        JPanel turnCard=new UiKit.GlassCard(new BorderLayout(0,4));
        turnCard.setBorder(new EmptyBorder(12,12,12,12));
        turnCard.add(FitWidthPanel.scroll(diceCard),BorderLayout.CENTER);turnCard.add(rollButton,BorderLayout.SOUTH);
        root.add(sideColumn(gameTopLeft,leftPlayers,turnCard,leftBottomPlayers),BorderLayout.LINE_START);

        // right side: players + the history of the game, as long as there is room
        JPanel historyCard=new UiKit.GlassCard(new BorderLayout(0,6));
        historyCard.setBorder(new EmptyBorder(14,14,14,14));
        historyCard.add(UiKit.goldLabel("LAST MOVES"),BorderLayout.NORTH);
        history.setLayout(new BoxLayout(history,BoxLayout.Y_AXIS));history.setOpaque(false);
        JPanel historyTop=UiKit.transparent(new BorderLayout());historyTop.add(history,BorderLayout.NORTH);
        JScrollPane log=new JScrollPane(historyTop,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        log.setOpaque(false);log.getViewport().setOpaque(false);log.setBorder(BorderFactory.createEmptyBorder());
        log.getVerticalScrollBar().setUnitIncrement(12);
        historyCard.add(log,BorderLayout.CENTER);
        // under the history: the legend of the special squares (it used to take a row under the board)
        JPanel infoCard=new UiKit.GlassCard(new BorderLayout());
        infoCard.setBorder(new EmptyBorder(10,14,10,14));
        infoCard.add(boardGuide,BorderLayout.CENTER);
        JPanel rightCards=UiKit.transparent(new BorderLayout(0,12));
        rightCards.add(cheetahStatus,BorderLayout.NORTH);
        rightCards.add(historyCard,BorderLayout.CENTER);rightCards.add(infoCard,BorderLayout.SOUTH);
        root.add(sideColumn(gameTopRight,rightPlayers,rightCards,rightBottomPlayers),BorderLayout.LINE_END);
        return root;
    }
    /** Legend of the special squares in two columns at the side of the board, drawn with the same pixel icons as the board. */
    static final class BoardGuide extends JComponent {
        static final String[][] ITEMS={{"star","Protected"},{"question","Question"},{"surprise","Surprise"},{"start","Start"},{"arrow","Home entry"}};
        static final int ROW=22;
        BoardGuide(){
            int rows=(ITEMS.length+1)/2;
            setPreferredSize(new Dimension(180,rows*ROW));setMinimumSize(new Dimension(150,rows*ROW));
        }
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();
            d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            d.setFont(Theme.font(11,Font.BOLD));
            boolean rtl=!getComponentOrientation().isLeftToRight();      // Hebrew: the columns read from the right
            int column=getWidth()/2;
            for(int i=0;i<ITEMS.length;i++){
                int left=(i%2==0)!=rtl ? 0 : column, y=(i/2)*ROW+ROW/2;
                String text=Messages.get(ITEMS[i][1]);
                if(rtl){
                    int iconX=left+column-11, textWidth=d.getFontMetrics().stringWidth(text);
                    BoardPanel.paintLegendIcon(d,ITEMS[i][0],iconX,y,20);
                    d.setColor(MUTED.color());d.drawString(text,iconX-14-textWidth,y+4);
                }else{
                    BoardPanel.paintLegendIcon(d,ITEMS[i][0],left+10,y,20);
                    d.setColor(MUTED.color());d.drawString(text,left+24,y+4);
                }
            }
            d.dispose();
        }
    }
    private static final String[] HERO_NAMES={"Knight","Wizard","Archer","Lancer"};
    private static final java.util.regex.Pattern EVENT=java.util.regex.Pattern.compile("#(\\d+)\\s+(.*)");
    /** The match, the events and the look for which the move history was built last. */
    private GameSession historySession;
    private List<Object> historyShown=List.of();
    /** Rebuilds the move history if it changed: a small "TURN n" header for each turn and one clear line per event. */
    private void updateHistory(GameSession session){
        List<String> events=session.events();
        List<Object> shown=List.of(List.copyOf(events),Messages.isHebrew(),Theme.isDarkMode(),Theme.isSunset(),Accessibility.key());
        if(session==historySession && shown.equals(historyShown))return;
        historySession=session;historyShown=shown;
        history.removeAll();
        String lastTurn=null;
        for(int i=events.size()-1;i>=0;i--){
            java.util.regex.Matcher m=EVENT.matcher(events.get(i));
            String turnNo=m.matches()?m.group(1):"", body=m.matches()?m.group(2):events.get(i);
            if(!turnNo.equals(lastTurn)){
                JLabel head=Theme.label("TURN "+Integer.parseInt(turnNo.isEmpty()?"0":turnNo),10,Font.BOLD,ACCENT);
                head.setBorder(new EmptyBorder(history.getComponentCount()==0?0:8,0,3,0));leading(head);
                history.add(head);lastTurn=turnNo;
            }
            history.add(eventRow(session,body));
        }
        history.revalidate();history.repaint();
    }
    /** One history line: a coloured marker for the player and a short sentence about what happened. */
    private JLabel eventRow(GameSession session,String body){
        Player who=null;
        for(Player p:session.players())                           // longest matching name wins ("Raghad K" before "Raghad")
            if((body.startsWith(p.name()+" ")||body.startsWith(p.name()+"'")) && (who==null||p.name().length()>who.name().length())) who=p;
        Player player = who;
        String rest=player==null?body:body.substring(player.name().length()).trim();
        JLabel row=new JLabel();
        row.setFont(Theme.font(12,Font.PLAIN));Theme.foreground(row,TEXT);
        Runnable update = () -> {
            String name=player==null?"":"<b style='color:"+hex(Theme.playerText(player.color()).color())+"'>"+esc(player.name())+"</b> ";
            String text=Messages.isHebrew() ? esc(Messages.get(body)) : name+describe(rest,body);
            row.setText("<html><div dir='"+(Messages.isHebrew()?"rtl":"ltr")
                    +"' style='width:118px;text-align:"+(Messages.isHebrew()?"right":"left")+"'>"+text+"</div></html>");
            row.setIcon(new Marker(player==null?null:player.color()));
        };
        Theme.onAppearance(row, update);
        Messages.bind(row, update);
        row.setIconTextGap(7);
        row.setVerticalTextPosition(SwingConstants.TOP);leading(row);
        row.setBorder(new EmptyBorder(2,0,4,0));
        return row;
    }
    /** History lines start on the side where the language starts: in Hebrew at the right edge, clear of the scroll bar. */
    private static void leading(JLabel line){
        line.putClientProperty("cheetah.leadingAlignment",Boolean.TRUE);
        line.setComponentOrientation(Messages.orientation());              // the marker stands on that side too
        line.setAlignmentX(Messages.isHebrew()?RIGHT_ALIGNMENT:LEFT_ALIGNMENT);
    }
    /** Turns the engine's long event text into a short, clear sentence. */
    private static String describe(String rest,String full){
        java.util.regex.Matcher m;
        if(full.startsWith("New ")) return "<b>New game</b> "+esc(full.substring(4).replace(" game with ",", ").replace(".",""));
        if((m=java.util.regex.Pattern.compile("(?:used an immediate surprise UltraBoost and )?rolled Regular: (\\d+).*?(?:×(\\d+).*?)?Move: (\\d+)\\. (No legal move.*|Select.*)").matcher(rest)).find()){
            String roll="rolled <b>"+m.group(1)+"</b>"+(m.group(2)!=null?" ×"+m.group(2)+" = <b>"+m.group(3)+"</b>":"");
            return roll+(m.group(4).startsWith("No")?" <span style='color:" + hex(DANGER.color()) + "'>— no move possible</span>":"");
        }
        if(rest.startsWith("has no legal move")) return "<span style='color:" + hex(DANGER.color()) + "'>passed the turn (no move)</span>";
        if(rest.startsWith("ran out of time")) return "<span style='color:" + hex(DANGER.color()) + "'>ran out of time — turn skipped</span>";
        if((m=java.util.regex.Pattern.compile("entered the board with piece (\\d)(.*)").matcher(rest)).find())
            return "<b>"+hero(m.group(1))+"</b> left the castle"+extras(m.group(2));
        if((m=java.util.regex.Pattern.compile("moved piece (\\d) by (\\d+) squares(.*)").matcher(rest)).find())
            return "<b>"+hero(m.group(1))+"</b> moved "+m.group(2)+" squares"+extras(m.group(3));
        if(rest.startsWith("answered ")) return "<span style='color:"+hex((rest.contains("incorrectly")?DANGER:SUCCESS).color())+"'>"+esc(rest)+"</span>";
        if(full.startsWith("Surprise: ")) return "<b style='color:" + hex(SURPRISE.color()) + "'>Surprise!</b> "+esc(full.substring(10));
        if(rest.startsWith("rolled three consecutive")) return "rolled three 6s in a row — roll canceled";
        if(rest.startsWith("finished in place") || rest.startsWith("brought all four")) return "<b style='color:" + hex(ACCENT.color()) + "'>"+esc(rest)+"</b>";
        if(full.startsWith("Game over")) return "<b style='color:" + hex(ACCENT.color()) + "'>"+esc(full)+"</b>";

        if((m=java.util.regex.Pattern.compile("(The cheetah caught .+'s) piece (\\d)(.*)").matcher(full)).matches())
            return "<b style='color:"+hex(DANGER.color())+"'>"+esc(m.group(1))+" "+hero(m.group(2))+esc(m.group(3))+"</b>";
        return esc(rest);
    }
    /** Captures and reaching home, written after a move. */
    private static String extras(String tail){
        StringBuilder out=new StringBuilder();
        java.util.regex.Matcher c=java.util.regex.Pattern.compile("captured ([^—.]+)").matcher(tail);
        if(c.find()){
            StringBuilder victims=new StringBuilder();
            for(String v:c.group(1).split(",\\s*")){
                java.util.regex.Matcher pv=java.util.regex.Pattern.compile("(.+)'s (\\d)").matcher(v.trim());
                if(victims.length()>0)victims.append(", ");
                victims.append(pv.matches()?esc(pv.group(1))+"'s "+hero(pv.group(2)):esc(v.trim()));
            }
            out.append(" and <b style='color:" + hex(DANGER.color()) + "'>captured ").append(victims).append("</b> — sent back to the castle");
        }
        if(tail.contains("reached HOME")) out.append(" and <b style='color:" + hex(ACCENT.color()) + "'>reached HOME ★</b>");
        return out.toString();
    }
    private static String hero(String number){int n=Integer.parseInt(number)-1;return n>=0&&n<HERO_NAMES.length?HERO_NAMES[n]:"piece "+number;}
    private static String esc(String t){return t.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}
    private static String hex(Color c){return String.format("#%02x%02x%02x",c.getRed(),c.getGreen(),c.getBlue());}
    /** Whose turn it is: the player symbol (or a dot) in the team colour, then the name. */
    private String turnText(Player player){
        String name=player.name();
        if(awayPlayers.contains(player.color()))name=Messages.get(playerControls.get(player.color()).standIn(name));
        String mark=Accessibility.symbols()?PlayerSymbols.letter(player.color()):"●";
        return "<html><span style='color:"+hex(onDark(Theme.player(player.color())))+"'>"+mark+"</span> "+esc(name)+"</html>";
    }
    /** A team colour light enough to read on the dark dice card (the greyscale profile has a very dark team). */
    static Color onDark(Color c){
        Color light=c;
        for(float k=.15f;luminance(light)<.2 && k<=1f;k+=.15f) light=Theme.blend(c,Color.WHITE,k);
        return light;
    }
    private static double luminance(Color c){
        return (.2126*c.getRed()+.7152*c.getGreen()+.0722*c.getBlue())/255;
    }
    /** The name in the turn line: the team text colour, or the plain text colour with a new colour profile. */
    private void turnColour(Player player){
        Theme.foreground(turnLabel,Accessibility.profile()==Accessibility.Profile.DEFAULT?Theme.playerText(player.color()):TEXT);
    }
    /** A new colour profile or symbols setting: the turn line, the player cards and the board are painted again. */
    private void accessibilityChanged(){
        Messages.refresh(turnLabel);
        if(clockSession!=null) turnColour(clockSession.current());
        if(clockSession!=null) updatePlayers(clockSession);
        repaint();
    }
    /** Pause symbol: two white rounded bars. */
    private static final class PauseIcon implements Icon {
        public int getIconWidth(){return 18;} public int getIconHeight(){return 20;}
        public void paintIcon(Component c,Graphics g,int x,int y){
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            d.setColor(ON_BUTTON.color());d.fillRoundRect(x+1,y,6,20,3,3);d.fillRoundRect(x+11,y,6,20,3,3);d.dispose();
        }
    }
    /** Small round marker in the player's colour at the start of a history line. */
    private static final class Marker implements Icon {
        private final PlayerColor team; Marker(PlayerColor team){this.team=team;}
        public int getIconWidth(){return 10;} public int getIconHeight(){return 16;}
        public void paintIcon(Component c,Graphics g,int x,int y){
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            if(team!=null && Accessibility.symbols()) PlayerSymbols.paint(d,team,x+5,y+8.5,10);   // accessibility: the player symbol
            else {d.setColor(team==null?ACCENT.color():Theme.player(team));d.fillOval(x,y+4,9,9);}
            d.dispose();
        }
    }
    /** Width of a side column: a little wider with bigger text (accessibility), so the board keeps most of the room. */
    static int columnWidth(){return (int)Math.round(236*(1+(Math.min(TextScale.textFactor(),2)-1)*.3));}
    /**
     * On a screen with a scale of 150% Java gives Windows the smallest size without the scale, so the window could
     * become a third smaller than planned. A short moment after the last change it grows back to the smallest size.
     */
    private void keepAtLeast(Dimension smallest){
        Timer restore=new Timer(150,e->{
            if(getExtendedState()==NORMAL && (getWidth()<smallest.width || getHeight()<smallest.height))
                setSize(Math.max(getWidth(),smallest.width),Math.max(getHeight(),smallest.height));
        });
        restore.setRepeats(false);
        addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent e){restore.restart();}
        });
    }
    /** Side column: a row of controls and the top players, the given card fills the middle, the bottom players at the foot. */
    private static JPanel sideColumn(JPanel controls,JPanel players,JComponent card,JPanel bottomPlayers){
        JPanel column=new JPanel(new BorderLayout(0,12)){
            @Override public Dimension getPreferredSize(){return new Dimension(columnWidth(),400);}
        };
        column.setOpaque(false);
        controls.setPreferredSize(new Dimension(236,36));                    // the same height on both sides
        JPanel top=UiKit.transparent(new BorderLayout(0,10));
        top.add(controls,BorderLayout.NORTH);top.add(players,BorderLayout.CENTER);
        column.add(top,BorderLayout.NORTH);column.add(card,BorderLayout.CENTER);column.add(bottomPlayers,BorderLayout.SOUTH);
        return column;
    }
    public void render(GameSession session){
        render(session,playerControls.getOrDefault(session.current().color(),AiLevel.HUMAN).automated());
    }

    public void render(GameSession session, boolean automated){
        previewPieceId = null;
        blockedPieceId = null;
        boardPanel.setSession(session);
        Messages.set(turnCounter,"TURN  "+String.format(Locale.ROOT,"%02d",session.turn()));
        Player player=session.current();
        Messages.bind(turnLabel, () -> turnLabel.setText(turnText(player)));
        turnColour(player);
        Messages.set(phaseLabel,switch(session.phase()){
            case ROLL->"ROLL THE DICE TO BEGIN YOUR TURN";
            case SELECT_PIECE->"CHOOSE A HIGHLIGHTED PIECE";
            case FINISHED->"GAME COMPLETED";
        });Theme.foreground(phaseLabel,session.phase()==GameSession.Phase.FINISHED?ACCENT:SUCCESS);
        renderedAutomated=automated;
        rollButton.setEnabled(!automated && session.phase()==GameSession.Phase.ROLL);
        DiceRoll roll=session.dice();
        if(roll!=null && roll!=shownRoll){regularFace.roll(roll.regular());specialFace.roll(roll.special());}   // a new roll: the dice tumble
        else{regularFace.setValue(roll==null?0:roll.regular());specialFace.setValue(roll==null?0:roll.special());}
        shownRoll=roll;
        DiceProfile nextProfile = roll == null ? GameEngine.nextDiceStrategy(session).profile() : null;
        boolean showSpecial = roll == null ? nextProfile.hasSpecialDie()
                : session.difficulty() != Difficulty.EASY || roll.ultraBoost();
        specialDieLabel.setVisible(showSpecial);
        specialFace.setVisible(showSpecial);

        boolean ultra = roll == null ? nextProfile.isUltraBoost() : roll.ultraBoost();
        Messages.bind(specialFace, () -> specialFace.setToolTipText(!showSpecial ? null : Messages.get(ultra
                ? "UltraBoost die (1–6). Shared track: regular die × (UltraBoost − 1). An UltraBoost of 1 gives 0."
                : "Boost die (1–3). Shared track: regular die × (Boost − 1). A Boost of 1 gives 0.")));
        String boost = ultra ? "ULTRABOOST" : "BOOST";
        Messages.set(specialDieLabel,showSpecial && roll != null ? boost+"  ×"+roll.multiplier() : boost);   // multiplier shown next to its die
        boolean explain=showSpecial && roll!=null;             // Easy has one die only: nothing to explain
        formula.setText(explain ? roll.regular()+" × "+roll.multiplier()+" = "+roll.movement() : " ");
        Messages.bind(formulaHint, () -> formulaHint.setText(!explain ? EMPTY_HINT
                : "<html><center>"+Messages.get((ultra?"UltraBoost":"Boost")+" die "+roll.special()+" − 1 = ×"+roll.multiplier())
                  +"<br>"+Messages.get("Home lane: "+roll.regular()+" (regular die only)")+"</center></html>"));
        multiplier.setText(showSpecial && roll != null ? "×" + roll.multiplier() : "");
        Messages.set(diceDetails,roll==null ? "READY TO ROLL" : "SHARED " + roll.movement() + "  |  HOME " + roll.regular());
        resultValue.setText(roll == null ? "–" : Integer.toString(roll.regular()));
        Messages.bind(movementValue, () -> movementValue.setText(localizeMoves(availableMovesText(session))));

        // a single message for the player: what to do now, and how far the dice let them move
        String text; Theme.Tone color;
        if (session.phase() == GameSession.Phase.FINISHED) { text = "Game completed!"; color = ACCENT; }
        else if (automated) { text = session.cheetah()==null ? AiLevel.COMPUTER+" is thinking…" : "AI is thinking…"; color = ACCENT; }
        else if (session.phase() == GameSession.Phase.ROLL) { text = "Roll the dice!"; color = ACCENT; }
        else if (session.legalPieceIds().isEmpty()) { text = "No legal moves. Passing the turn…"; color = DANGER; }
        else { text = null; color = SUCCESS; }
        Messages.bind(instruction, () -> {
            String moves=availableMovesText(session);
            String blocked=automated || text != null || selectingOpponent ? null : blockedPieceText(session, blockedPieceId);
            if (!automated && session.phase() == GameSession.Phase.SELECT_PIECE
                    && movementPreview(session) != null) {
                instruction.setText(localizeMoves(moves));
            } else if (blocked != null) {
                instruction.setText(Messages.get(blocked));
            } else {
                instruction.setText(text == null
                        ? Messages.get("Move " + (Messages.isHebrew()
                                ? localizeMoves(moves) : moves.toLowerCase(java.util.Locale.ROOT))
                                + ". Pick a glowing hero.")
                        : Messages.get(text));
            }
            wrap(instruction,135);
        });
        Theme.foreground(instruction,color);

        warnOfCheetah(session,automated);
        updateHistory(session);
        updateTurnTimer(session,automated);
        updatePlayers(session);
        if(clockSession!=session){timeoutsInRow=0;if(paused)setPaused(false);}   // a new game starts unpaused
        clockSession=session;updateClock();
        if(!isGameVisible() || paused || session.phase()==GameSession.Phase.FINISHED)clock.stop();
        else if(!clock.isRunning())clock.start();
        followIdleTurn();
        arenaRepaint();
    }
    // Team mode: a person whose hero is within reach of the cheetah sees it, and hears it once in a turn.
    private final D13Soundscape sounds=new D13Soundscape();
    private GameSession warnedSession;
    private int warnedTurn;
    private boolean targetWarning;
    private final javax.swing.Timer warningSound=new javax.swing.Timer(80,e->soundWarning());
    private void warnOfCheetah(GameSession session,boolean automated){
        boolean choosing=session.phase()==GameSession.Phase.ROLL || session.phase()==GameSession.Phase.SELECT_PIECE;
        List<CheetahHunt.Danger> dangers=session.cheetah()==null || automated || !choosing ? List.of()
                : session.cheetah().dangers(session,session.current().color());
        cheetahStatus.show(session.cheetah(),dangers);
        boardPanel.setDangers(dangers);
        if(dangers.isEmpty()){warningSound.stop();return;}
        if(!isGameVisible() || (warnedSession==session && warnedTurn==session.turn()))return;
        warnedSession=session;warnedTurn=session.turn();
        targetWarning=dangers.stream().anyMatch(CheetahHunt.Danger::target);
        warningSound.restart();
    }
    /** Waits for the cheetah to finish its run, then plays the warning; it follows the "Sound effects" setting. */
    private void soundWarning(){
        if(boardPanel.cheetahRunning())return;
        warningSound.stop();
        if(!isGameVisible() || paused)return;
        sounds.setEnabled(FamilySettings.sound);
        sounds.cue(targetWarning?D13Soundscape.Cue.DANGER:D13Soundscape.Cue.CAUTION);
    }
    /** Lets a centred label wrap onto two lines instead of being cut with "...". */
    private static void wrap(JLabel label,int width){
        String t=label.getText();
        if(!t.startsWith("<html>")) label.setText("<html><p style='width:"+width+"px' align=center>"+t+"</p></html>");
    }
    /** Pauses or resumes the game: the overlay blocks the screen and the clock stops counting. */
    public boolean playCapture(CaptureMove move){
        boolean rollEnabled=rollButton.isEnabled();
        rollButton.setEnabled(false);
        // Leave time inside the one-second move budget for rendering and EDT dispatch.
        if(Accessibility.on(Accessibility.Option.REDUCE_MOTION)){rollButton.setEnabled(rollEnabled);return true;}   // no attack animation
        try{return boardPanel.playCapture(move, 2.5);}
        finally{rollButton.setEnabled(rollEnabled);}
    }
    public boolean isCapturePlaying(){return boardPanel.isCapturePlaying();}
    public void setPaused(boolean pause){
        if(isCapturePlaying())return;
        if(pause==paused)return;
        paused=pause;
        lastTick=monotonicMillis();
        if(pause)clock.stop();
        else{if(isGameVisible() && clockSession!=null && clockSession.phase()!=GameSession.Phase.FINISHED)clock.start();}
        updateClock();
        followIdleTurn();
        pauseOverlay.explain("The timer is stopped. Continue the game or leave it.");
        pauseOverlay.setVisible(pause && GameDialog.top(this)==null);
        if(pause)pauseOverlay.focusResume();
        if(actions!=null)actions.gameAvailabilityChanged();
    }
    /** A page or prompt opened or closed inside this window: it lies over the pause screen, which returns after it. */
    void dialogsChanged(){pauseOverlay.setVisible(paused && GameDialog.top(this)==null);}
    /** Behind a page or prompt the game stands still, as it does behind another window. */
    @Override public boolean isActive(){return super.isActive() && GameDialog.top(this)==null;}
    /** The last human at the computer leaves: a match needs a human, so it waits instead of playing on alone. */
    public void pauseForLastPlayer(){
        setPaused(true);
        if(paused)pauseOverlay.explain("You are the only player here, so the game waits until you come back.");
    }

    /** A match starts (true) or is left (false): players may leave and come back, and silence is noticed. */
    public void setSeatsOpen(boolean open){
        seatsOpen=open;
        idle=null;
        syncIdleTimer();                         // stops the watch of the match before
        idle=open?new IdleWatch(2_000,15_000):null;   // two seconds: who is back and rolls at once is not asked
        missedTurns.clear();
        lastMissedTurn.clear();
        awayPlayers=Set.of();
        seatRetry.stop();
        playersMenuItem.setEnabled(open);
        syncIdleTimer();
    }
    /** The silent-player watch runs only while a match is on the screen. */
    private void syncIdleTimer(){
        boolean watch=idle!=null && isGameVisible();
        if(watch==idleTimer.isRunning())return;
        stopListening.run();
        stopListening=()->{};
        if(watch){
            idleTick=Activity.now();
            stopListening=Activity.listen(idle::activity);
            idleTimer.start();
        }else{
            idleTimer.stop();
            idleTurn=null;
            awayPrompt.close();
        }
    }
    /** Starts again when somebody else must act or the same player must do something else. False: nobody to watch. */
    private boolean followIdleTurn(){
        if(idle==null)return false;
        GameSession s=clockSession;
        IdleTurn now=s==null || !isGameVisible() || paused || renderedAutomated || s.phase()==GameSession.Phase.FINISHED ? null
                : new IdleTurn(s,s.current(),s.turn(),s.temporaryEffectDepth(),s.phase(),selectingOpponent);
        if(!Objects.equals(now,idleTurn)){
            idleTurn=now;
            idle.reset();
            awayPrompt.close();
        }
        return now!=null;
    }
    private void tickIdle(){
        long now=Activity.now(),passed=now-idleTick;idleTick=now;
        if(!followIdleTurn())return;
        awayPrompt.place();
        // like the turn time: another window over the game is not silence
        if(!isActive() || isCapturePlaying() || actions==null)return;
        PlayerColor silent=idleTurn.player().color();
        // Thinking is not silence: the turn time is never interrupted before two missed turns in a row. The last
        // human is not asked either, because nobody may replace them; the pause after missed turns is for them.
        if(missedTurns.getOrDefault(silent,0)<MISSED_BEFORE_ASKING || !actions.canStepAway(silent)){
            idle.reset();
            awayPrompt.close();
            return;
        }
        switch(idle.tick(passed)){
            case ASK->awayPrompt.ask(idleTurn.player().name(),idle.secondsLeft());
            case TAKE_OVER->handOverSilentPlayer(AiLevel.SUBSTITUTE);
            case NONE->{if(idle.asking())awayPrompt.count(idle.secondsLeft());}
        }
    }
    /** The player whose turn it is did something, so they are there. */
    private void playerActed(){
        timeoutsInRow=0;
        if(clockSession!=null)missedTurns.remove(clockSession.current().color());
    }
    /** This human answered a question in its own window. */
    public void playerActed(PlayerColor color){timeoutsInRow=0;missedTurns.remove(color);}
    /** The time ran out. A turn with several rolls or moves counts once. */
    private void turnMissed(PlayerColor color,int turn){
        if(!Objects.equals(lastMissedTurn.put(color,turn),turn))missedTurns.merge(color,1,Integer::sum);
    }
    /** So many missed turns in a row mean that nobody is playing: all the humans who still play, and at least three. */
    private int timeoutsBeforePause(){
        if(!seatsOpen || clockSession==null)return IDLE_TIMEOUTS;
        return Math.max(IDLE_TIMEOUTS,(int)clockSession.players().stream().filter(p->!p.hasFinished()
                && !playerControls.getOrDefault(p.color(),AiLevel.HUMAN).automated()).count());
    }
    private void handOverSilentPlayer(AiLevel substitute){
        timeoutsInRow=0;
        PlayerColor silent=idleTurn.player().color();
        missedTurns.remove(silent);
        awayPrompt.close();
        actions.stepAway(silent,substitute);
    }
    /** I'M HERE, WAIT: the turn time starts again, and the player is not asked before two more missed turns. */
    private void waitForPlayer(){
        playerActed();
        if(timerSession!=null){turnElapsed=0;showCountdown();}
        idle.reset();
        awayPrompt.close();
    }
    private void leaveFromPrompt(AiLevel substitute){
        if(!isCapturePlaying() && idleTurn!=null)handOverSilentPlayer(substitute);
    }
    /** The Players window. The game stands still behind it, so no turn is played while somebody chooses. */
    private void showPlayers(){
        if(!seatsOpen || clockSession==null || !isGameVisible() || isCapturePlaying()
                || clockSession.phase()==GameSession.Phase.FINISHED)return;
        boolean wasPaused=paused;
        setPaused(true);
        PlayerColor chosen;
        try{chosen=SeatsDialog.choose(this,clockSession,playerControls,awayPlayers,actions::canStepAway);}
        finally{if(!wasPaused)setPaused(false);}
        if(chosen!=null)changeSeat(chosen);
    }
    /** Comes back at once; leaving first asks which computer plays, and the game stands still meanwhile. */
    private void changeSeat(PlayerColor color){
        playerActed(color);
        if(!seatsOpen || !isGameVisible())return;
        if(awayPlayers.contains(color)){actions.comeBack(color);return;}
        if(!actions.canStepAway(color)){actions.stepAway(color,AiLevel.SUBSTITUTE);return;}   // the last player: explains and pauses
        if(isCapturePlaying() || modalOpen()){
            for(var old:seatRetry.getActionListeners())seatRetry.removeActionListener(old);
            seatRetry.addActionListener(e->{if(!awayPlayers.contains(color))changeSeat(color);});
            seatRetry.restart();
            return;
        }
        boolean wasPaused=paused;
        setPaused(true);
        AiLevel substitute;
        try{substitute=SubstituteChoice.choose(this,clockSession.findPlayer(color).name());}
        finally{if(!wasPaused)setPaused(false);}
        if(substitute!=null)actions.stepAway(color,substitute);
    }
    private static boolean modalOpen(){
        for(Window w:Window.getWindows())if(w instanceof JDialog d && d.isModal() && d.isShowing())return true;
        return false;
    }
    public void showReturnSummary(List<ReturnSummary> summaries){ReturnSummaryDialog.show(this,summaries);}
    public boolean isPaused(){return paused;}
    /** Dark layer over the whole window with a "PAUSED" card and three choices: EXIT GAME, ACCESSIBILITY or CONTINUE. It swallows all clicks. */
    private final class PauseOverlay extends JPanel {
        private final JButton resume=Theme.button("▶  CONTINUE",true);
        private final JButton players=Theme.button("PLAYERS",false);           // step away or come back
        private final JLabel reason=UiKit.sub("The timer is stopped. Continue the game or leave it.");
        PauseOverlay(){
            super(new GridBagLayout());setOpaque(false);
            addMouseListener(new MouseAdapter(){});addMouseMotionListener(new MouseMotionAdapter(){});  // block the game underneath
            JPanel card=new UiKit.GlassCard(new BorderLayout(0,18),22);
            card.setBorder(new EmptyBorder(26,40,26,40));
            JPanel heading=UiKit.transparent(new GridLayout(2,1,0,8));
            heading.add(UiKit.title("GAME PAUSED",30));
            heading.add(reason);
            card.add(heading,BorderLayout.NORTH);
            JButton leave=Theme.button("EXIT GAME",false);
            leave.addActionListener(e->{setPaused(false);if(actions!=null)actions.showMenu();});
            resume.addActionListener(e->setPaused(false));
            JButton access=Theme.button("♿  ACCESSIBILITY",false);   // the accessibility sidebar can be changed while paused
            access.addActionListener(e->AccessibilityPanel.show(accessButton!=null&&accessButton.isShowing()?accessButton:access));
            players.addActionListener(e->showPlayers());
            for(JButton b:new JButton[]{leave,access,players,resume})b.setPreferredSize(new Dimension(190,48));
            JPanel buttons=UiKit.transparent(new GridLayout(2,2,14,12));
            buttons.add(leave);buttons.add(access);buttons.add(players);buttons.add(resume);
            card.add(buttons,BorderLayout.CENTER);
            add(card);
        }
        void explain(String text){Messages.set(reason,text);players.setEnabled(seatsOpen);}
        void focusResume(){SwingUtilities.invokeLater(resume::requestFocusInWindow);}
        // the whole window goes dark, the top row too: the pause card has its own ACCESSIBILITY button
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();
            d.setColor(SCRIM.color());
            d.fillRect(0,0,getWidth(),getHeight());
            d.dispose();
            super.paintComponent(g);
        }
    }
    private void updateClock(){
        if(clockSession==null)return;
        clockTime=playedTime();
        showClock();
    }
    /** The play time last shown, and whether the word TIME is left out because the row is too narrow for it. */
    private String clockTime="00:00";
    private boolean shortClock;
    private void showClock(){
        if(shortClock)Messages.bind(clockLabel,()->clockLabel.setText(clockTime));
        else Messages.set(clockLabel,"TIME  "+clockTime);
    }
    /**
     * The row above the right column: the clock at the start, the day/night switch and the language box at the end.
     * The switch and the box keep their size; the clock takes the room that is left, so it is never covered by them.
     * When the words "TIME  00:00" do not fit (big text or larger buttons), only the time is shown.
     */
    private final class ClockRow extends BorderLayout {
        ClockRow(){super(6,0);}
        @Override public void layoutContainer(Container row){
            super.layoutContainer(row);
            boolean leftToRight=row.getComponentOrientation().isLeftToRight();
            Component end=getLayoutComponent(row,leftToRight?BorderLayout.EAST:BorderLayout.WEST);   // the switch and the language box
            if(end==null || end==clockLabel || clockLabel.getParent()!=row)return;
            Insets in=row.getInsets();
            int from=leftToRight?in.left:end.getX()+end.getWidth()+getHgap();
            int to=leftToRight?end.getX()-getHgap():row.getWidth()-in.right;
            int room=Math.max(0,to-from);
            Insets pad=clockLabel.getInsets();
            int full=pad.left+pad.right+clockLabel.getFontMetrics(clockLabel.getFont()).stringWidth(Messages.get("TIME  "+clockTime));
            boolean tooNarrow=full>room;
            if(tooNarrow!=shortClock){shortClock=tooNarrow;showClock();}   // the new text has the same answer next time
            int width=Math.min(clockLabel.getPreferredSize().width,room);
            clockLabel.setBounds(leftToRight?from:to-width,clockLabel.getY(),width,clockLabel.getHeight());
        }
    }
    /** Time played in the current game without the paused time, as mm:ss (or h:mm:ss after an hour). */
    private String playedTime(){
        return clockText(clockSession.playTime(java.time.Instant.now()));
    }
    /** A play time as mm:ss, or h:mm:ss after an hour. */
    static String clockText(java.time.Duration time){
        long seconds=Math.max(0,time.toSeconds());
        long h=seconds/3600,m=(seconds%3600)/60,sec=seconds%60;
        return h>0?String.format(Locale.ROOT,"%d:%02d:%02d",h,m,sec):String.format(Locale.ROOT,"%02d:%02d",m,sec);
    }
    /** The line under "GAME COMPLETED!": the level that was played and, when known, how long the game took. */
    static String matchSummary(GameSession session,String playTime){
        return "Difficulty: "+session.difficulty().label()+(playTime==null?"":"   •   Game time: "+playTime);
    }
    private void arenaRepaint(){screens.revalidate();screens.repaint();}
    private String availableMovesText(GameSession session) {
        if (session.phase() != GameSession.Phase.SELECT_PIECE || session.dice() == null) return "-";
        Piece preview = movementPreview(session);
        if (preview != null) return pieceMovementText(session, preview);
        Set<String> options = new LinkedHashSet<>();
        for (String id : session.legalPieceIds()) {
            options.add(pieceMovementText(session, session.findPiece(id)));
        }
        return options.isEmpty() ? "NO LEGAL MOVES" : String.join(" / ", options);
    }

    private Piece movementPreview(GameSession session) {
        if (selectingOpponent) return null;
        return previewPiece(session, previewPieceId);
    }

    /** The hovered hero whose move is previewed: only a legal choice of the current player after the roll. */
    static Piece previewPiece(GameSession session, String pieceId) {
        if (pieceId == null || session.phase() != GameSession.Phase.SELECT_PIECE
                || !session.legalPieceIds().contains(pieceId)) return null;
        Piece piece = session.findPiece(pieceId);
        return piece != null && piece.color() == session.current().color() ? piece : null;
    }

    /** A short reason, in English for Messages, why the hovered hero cannot move; null when there is none. */
    static String blockedPieceText(GameSession session, String pieceId) {
        Piece piece = pieceId == null ? null : session.findPiece(pieceId);
        GameEngine.MoveBlock block = piece == null ? null : GameEngine.moveBlock(session, piece);
        if (block == null) return null;
        return switch (block) {
            case CASTLE_NEEDS_SIX -> "Roll a 6 to leave the castle.";
            case START_BLOCKED -> "An opponent's double block is on your start square.";
            case NO_MOVEMENT -> "This roll gives no movement on the shared track.";
            case EXACT_ROLL_HOME -> "You need an exact roll to reach Home.";
            case BLOCK_AHEAD -> "A double block stops this hero on the next square.";
            case FULL_MOVE_FIRST -> "Another hero can make a full move. Pick a glowing hero.";
            case FINISHED -> "This hero is already Home.";
        };
    }

    private String pieceMovementText(GameSession session, Piece piece) {
        if (piece.state() == Piece.State.CASTLE && session.legalPieceIds().contains(piece.id())) return "EXIT";
        return GameEngine.legalStepsFor(session, piece) + (piece.state() == Piece.State.HOME ? " HOME" : " TRACK");
    }

    private String localizeMoves(String text) {
        return java.util.Arrays.stream(text.split(" / ")).map(Messages::get)
                .collect(java.util.stream.Collectors.joining(" / "));
    }
    private void updatePlayers(GameSession session){
        JPanel[] slots={leftPlayers,rightPlayers,leftBottomPlayers,rightBottomPlayers};
        for(JPanel slot:slots)slot.removeAll();
        boolean running=session.phase()!=GameSession.Phase.FINISHED;
        activeCard=null;
        for(int i=0;i<session.players().size();i++){
            Player p=session.players().get(i);
            boolean active=p==session.current()&&running;
            JPanel target=cardSlot(session.board(),p.color(),i);
            PlayerCard card=new PlayerCard(p,active,running&&!active,
                    playerControls.getOrDefault(p.color(),AiLevel.HUMAN),session.cheetah()!=null,seatButton(p,running),session.appearance(p.color()));
            if(active && timerSession==session){
                card.remaining=turnRemaining();
                activeCard=card;
            }
            // the column already keeps 12 pixels between the player cards and the dice card: a space is only
            // added between two cards in one place, so the dice card has room to show everything without scrolling
            if(target.getComponentCount()>0)target.add(Box.createVerticalStrut(12));
            target.add(card);
        }
        for(JPanel slot:slots){slot.revalidate();slot.repaint();}
    }
    /** The step away / I'M BACK button of a human's card; null for a computer player and for a human who has finished. */
    private SeatButton seatButton(Player player,boolean running){
        if(!seatsOpen || !running)return null;
        boolean away=awayPlayers.contains(player.color());
        if(!away && (player.hasFinished()
                || playerControls.getOrDefault(player.color(),AiLevel.HUMAN).automated()))return null;
        return new SeatButton(player.name(),away,()->{if(!paused)changeSeat(player.color());});
    }
    /**
     * The card of a player stands beside its castle: on the castle's side of the board (left or right on the
     * screen, also in Hebrew where the two columns swap) and at the top or the foot of that column.
     */
    private JPanel cardSlot(Board board,PlayerColor color,int index){
        double[] castle=BoardPanel.castleArea(board,color,0,0,1);
        if(castle==null)return index%2==0?leftPlayers:rightPlayers;
        double middle=board.size()/2.0;
        boolean leftOnScreen=castle[0]+castle[2]/2<middle, top=castle[1]+castle[3]/2<middle;
        boolean startColumn=leftOnScreen==Messages.orientation().isLeftToRight();
        if(top)return startColumn?leftPlayers:rightPlayers;
        return startColumn?leftBottomPlayers:rightBottomPlayers;
    }
    /** Restarts the 30 seconds when a new player starts, or the same player gets a new roll (for example after a 6). */
    private void updateTurnTimer(GameSession session,boolean automated){
        if(!isGameVisible() || automated || selectingOpponent || session.phase()==GameSession.Phase.FINISHED){
            stopTurnTimer();
            return;
        }
        if(!sameTimedTurn(session) || (session.phase()==GameSession.Phase.ROLL && timerPhase!=GameSession.Phase.ROLL)){
            turnElapsed=0;
            noMoveElapsed=0;

            lastTick=monotonicMillis();
        }
        if(timerPhase!=session.phase()){
            noMoveElapsed=0;
            lastTick=monotonicMillis();
        }
        timerSession=session;
        timerPlayer=session.current();
        timerTurn=session.turn();
        timerEffectDepth=session.temporaryEffectDepth();
        timerPhase=session.phase();
        showCountdown();
        if(!turnTimer.isRunning())turnTimer.start();
    }

    /** Writes the seconds left above the dice; nothing is written when no human turn is being timed. */
    private void showCountdown(){
        boolean timed=timerSession!=null;
        int seconds=(int)Math.ceil((TURN_SECONDS*1000L-turnElapsed)/1000.0);
        String text=timed?"0:"+String.format(Locale.ROOT,"%02d",Math.max(0,seconds)):" ";
        boolean hurry=timed && seconds<=10;
        if(hurry!=countdownHurry || !timed){countdownHurry=hurry;Theme.foreground(countdown,hurry?DANGER:ACCENT);}
        if(!text.equals(countdown.getText()))countdown.setText(text);
    }

    private boolean sameTimedTurn(GameSession session){
        return session==timerSession && session.current()==timerPlayer && session.turn()==timerTurn
                && session.temporaryEffectDepth()==timerEffectDepth;
    }

    public void checkpointClock(java.util.Properties state) {
        state.setProperty("timer.active",Boolean.toString(timerSession!=null));
        state.setProperty("timer.elapsed",Long.toString(turnElapsed));
        state.setProperty("timer.noMove",Long.toString(noMoveElapsed));
        state.setProperty("timer.timeouts",Integer.toString(timeoutsInRow));
    }

    private void stopTurnTimer(){
        turnTimer.stop();
        timerSession=null;
        timerPlayer=null;
        timerPhase=null;
        turnElapsed=0;
        noMoveElapsed=0;
        activeCard=null;
        showCountdown();
    }

    private static long monotonicMillis(){
        return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }
    /** Part of the turn time still left, from 1 (full) to 0. */
    private double turnRemaining(){return Math.max(0,1-turnElapsed/(TURN_SECONDS*1000.0));}
    private void tickTurnTimer(){
        long now=monotonicMillis(),passed=now-lastTick;lastTick=now;
        if(timerSession==null || !isGameVisible() || renderedAutomated || selectingOpponent
                || !sameTimedTurn(timerSession) || timerSession.phase()!=timerPhase)return;
        // the time stands still while the game is paused or a window (question, surprise...) is open over the game
        if(paused||!isActive()||isCapturePlaying()||isCheetahOpening()||actions==null)return;
        turnElapsed+=passed;
        if(activeCard!=null){activeCard.remaining=turnRemaining();activeCard.repaint();}
        showCountdown();
        if(turnElapsed>=TURN_SECONDS*1000L){
            // "are you still here?" is open: its countdown decides, so a silent player gets the computer, not a lost turn
            if(idle!=null && followIdleTurn() && idle.asking() && actions.canStepAway(timerPlayer.color()))return;
            turnElapsed=0;
            noMoveElapsed=0;
            turnMissed(timerPlayer.color(),timerTurn);
            actions.timeOut();
            if(++timeoutsInRow>=timeoutsBeforePause()){   // nobody is playing: wait for the players, and start counting again
                timeoutsInRow=0;missedTurns.clear();setPaused(true);
            }
        }else if(timerPhase==GameSession.Phase.SELECT_PIECE && timerSession.legalPieceIds().isEmpty()){
            noMoveElapsed+=passed;
            if(noMoveElapsed>=AUTO_PASS_MILLIS){
                noMoveElapsed=0;
                actions.pass();
            }
        }
    }
    /**
     * Player card: the name on a ribbon in the player's colour and the player's four heroes.
     * Heroes still in the castle are bright; a hero that left the castle is shown switched off (pale),
     * and one that reached home also gets a gold star.
     * The player whose turn it is has the tag, the tinted card and the timer line around it.
     */
    private static final class PlayerCard extends JComponent {
        /** Card text grows with the text size up to 125 %: the card keeps its size, so its lines still fit. */
        private static Font cardFont(float size,int style){return Theme.font((float)(size*Math.min(1,1.25/TextScale.textFactor())),style);}
        private final Player player;
        private final boolean active,dimmed;
        private final AiLevel control;
        private final String controlName;
        private final SeatButton seat;     // may be null
        private final ShopItem look;       // of the shop; null is the original hero
        private double remaining=-1; // No countdown on inactive cards or automated turns.

        PlayerCard(Player player,boolean active,boolean dimmed,AiLevel control,boolean againstCheetah,SeatButton seat,ShopItem look){
            this.seat=seat;
            this.look=look;
            if(seat!=null)add(seat);
            this.player=player;
            this.active=active;
            this.dimmed=dimmed;
            this.control=control;
            this.controlName=control.label(againstCheetah);
            int height=seat==null && !computer()?96:100;                   // the button, or the name of the computer, needs its own row below the heroes
            setPreferredSize(new Dimension(234,height));setMaximumSize(new Dimension(236,height));setAlignmentX(LEFT_ALIGNMENT);
        }
        private boolean computer(){return seat==null && control.automated();}
        private boolean away(){return seat!=null && control.automated();}
        /** The button stands at the foot of the card, so the name and YOUR TURN keep the whole ribbon. */
        private int seatRoom(){return seat==null?0:seat.chipWidth()+8;}
        @Override public void doLayout(){
            if(seat!=null)seat.setBounds(getWidth()-4-8-seat.chipWidth(),getHeight()-6-SeatButton.HEIGHT,seat.chipWidth(),SeatButton.HEIGHT);
        }
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            float light=dimmed?.94f:1f;                                   // the others stay easy to read
            d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,light));
            int w=getWidth()-4,h=getHeight()-6,top=6;
            Color team=Theme.player(player.color());
            // the active card is tinted with its team colour; its wide edge is the track of the timer line
            UiKit.frame(d,0,top-2,w+2,h+2,16,active?4:3,
                    active?Theme.blend(team,SURFACE.color(),.62f):BORDER.color(),
                    active?Theme.blend(SURFACE.color(),team,.14f):SURFACE.color());
            if(active && remaining>=0) drawTimerLine(d,team,4,top+2,w-6,h-6);
            // name ribbon
            boolean plain=seat==null && !computer();                                     // nothing below the heroes but the counts
            int ribbon=plain?top:top-3;
            d.setColor(team);d.fill(new RoundRectangle2D.Double(10,ribbon+8,w-20,24,10,10));
            d.setColor(Theme.teamInk(team));d.setFont(cardFont(13,Font.BOLD));
            String name=player.name();FontMetrics fm=d.getFontMetrics();
            String title=away()?" · "+Messages.get(control.title()):"";                   // whoever plays for them keeps their name
            int maxName=active && !away()?w-110:w-40;
            int nameX=20;
            if(Accessibility.symbols()){                                                  // accessibility: the player symbol before the name
                PlayerSymbols.paint(d,player.color(),27,ribbon+20,15,Color.WHITE);
                nameX=40;maxName-=20;
                d.setColor(Theme.teamInk(team));d.setFont(cardFont(13,Font.BOLD));
            }
            if(away()){                                                                   // and is clearly a computer
                d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,Math.max(light,.85f)));   // readable on a dimmed card too
                SeatButton.paintComputer(d,nameX+6,ribbon+10,Theme.teamInk(team),team);
                nameX+=20;maxName-=20;
                d.setColor(Theme.teamInk(team));
            }
            while(fm.stringWidth(name+title)>maxName && name.length()>3) name=name.substring(0,name.length()-2)+"…";
            d.drawString(name+title,nameX,ribbon+25);
            d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,light));
            if(active && !away()){                                                        // "YOUR TURN" tag on the ribbon
                d.setFont(cardFont(10,Font.BOLD));
                int tw=d.getFontMetrics().stringWidth(Messages.get("YOUR TURN"))+14, tx=w-14-tw;
                d.setColor(Color.WHITE);d.fill(new RoundRectangle2D.Double(tx,ribbon+11,tw,18,9,9));
                d.setColor(team);d.drawString(Messages.get("YOUR TURN"),tx+7,ribbon+24);
            }
            // the four heroes
            double slot=(w-20)/4.0;
            for(Piece piece:player.pieces()){
                double cx=10+slot*(piece.number()+.5), cy=plain?top+52:top+50;                 // room for the row below
                boolean home=piece.state()==Piece.State.FINISHED, out=piece.state()!=Piece.State.CASTLE;
                // draw the hero on its own small image first, so a pale hero fades evenly
                java.awt.image.BufferedImage img=new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D h2=img.createGraphics();
                BoardPanel.paintDressed(h2,piece.number(),team,32,32,28,false,1,look);
                h2.dispose();
                Composite old=d.getComposite();
                if(out) d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,.3f*light));    // left the castle: shown switched off
                d.drawImage(img,(int)Math.round(cx-32),(int)Math.round(cy-32),null);
                d.setComposite(old);
                if(home){d.setColor(ACCENT.color());d.setFont(cardFont(15,Font.BOLD));d.drawString("★",(int)cx-6,(int)cy+6);}
            }
            // counts
            d.setColor(MUTED.color());
            String counts=player.finishedCount()+"/4 HOME   •   "+player.castleCount()+" IN CASTLE";
            counts=Messages.get(counts);
            int room=w-seatRoom();
            if(computer()){                                                              // its long name has a line of its own
                drawLine(d,Messages.get(controlName),room,top+h-18);
                drawLine(d,counts,room,top+h-7);
            }else drawLine(d,plain?Messages.get(controlName)+"  ·  "+counts:counts,room,top+h-9);   // the button already says who is human
            d.dispose();
        }
        private static void drawLine(Graphics2D d,String text,int room,int y){
            d.setFont(cardFont(10,Font.BOLD));
            for(float size=10;d.getFontMetrics().stringWidth(text)>room-12 && size>7;size-=.5f) d.setFont(cardFont(size,Font.BOLD));   // bigger text: still one line
            d.drawString(text,(room-d.getFontMetrics().stringWidth(text))/2,y);
        }
        /** The time line: starts full around the card at the top centre and shrinks clockwise; red in the last 10 seconds. */
        private void drawTimerLine(Graphics2D d,Color team,double x,double y,double w,double h){
            double r=8;
            Path2D edge=new Path2D.Double();
            edge.moveTo(x+w/2,y);
            edge.lineTo(x+w-r,y);edge.quadTo(x+w,y,x+w,y+r);
            edge.lineTo(x+w,y+h-r);edge.quadTo(x+w,y+h,x+w-r,y+h);
            edge.lineTo(x+r,y+h);edge.quadTo(x,y+h,x,y+h-r);
            edge.lineTo(x,y+r);edge.quadTo(x,y,x+r,y);
            edge.closePath();
            double length=0,lx=0,ly=0,sx=0,sy=0;double[] p=new double[6];
            for(PathIterator it=edge.getPathIterator(null,.5);!it.isDone();it.next()){   // measure the whole edge
                int type=it.currentSegment(p);
                if(type==PathIterator.SEG_MOVETO){sx=lx=p[0];sy=ly=p[1];continue;}
                if(type==PathIterator.SEG_CLOSE){p[0]=sx;p[1]=sy;}
                length+=Math.hypot(p[0]-lx,p[1]-ly);lx=p[0];ly=p[1];
            }
            float shown=(float)(length*remaining);
            if(shown<=0.5f)return;
            boolean hurry=remaining*TURN_SECONDS<=10;
            d.setColor(hurry?new Color(255,70,80):team);
            d.setStroke(new BasicStroke(4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,10f,
                    new float[]{shown,(float)length+20f},0f));
            d.draw(edge);
        }
    }
    public void showMatchEnd(GameSession session,String persistenceMessage){showMatchEnd(session,persistenceMessage,List.of());}
    /** @param absences what happened to the players who had not come back when the match ended */
    public void showMatchEnd(GameSession session,String persistenceMessage,List<ReturnSummary> absences){
        JDialog dialog=new GameDialog(this,"CHEETAH LUDO  •  FINAL RANKINGS");
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(0,16));
        root.setBorder(new EmptyBorder(25,30,25,30));
        JPanel title=UiKit.transparent(new GridLayout(3,1,0,6));
        title.add(UiKit.title("★  GAME COMPLETED!  ★",27));
        title.add(UiKit.sub(session.findPlayer(session.ranking().get(0)).name()+" won by finishing all four pieces!"));
        // the level that was played and how long the game took (the match keeps its own play time)
        title.add(UiKit.sub(matchSummary(session,clockText(session.playTime(java.time.Instant.now())))));
        JPanel head=UiKit.transparent(new BorderLayout(0,PARTY_GAP));head.add(title,BorderLayout.NORTH);   // the celebration comes below the title
        root.add(head,BorderLayout.NORTH);
        JPanel board=new UiKit.GlassCard(new BorderLayout(0,12));board.setBorder(new EmptyBorder(20,23,20,23));
        board.add(UiKit.goldLabel("FINAL RANKINGS"),BorderLayout.NORTH);
        JPanel scores=UiKit.transparent(new GridLayout(session.ranking().size(),1,0,8));int rank=1;
        for(PlayerColor color:session.ranking()){
            JLabel line=Theme.label("#"+rank+"     "+session.findPlayer(color).name()+"   •   "+color.label().toUpperCase(Locale.ROOT)+
                         (rank==1?"   ★ WINNER":rank==session.ranking().size()?"   ✖ LOSER":""),15,Font.BOLD,
                         rank==1?ACCENT:rank==session.ranking().size()?DANGER:TEXT);
            scores.add(line);rank++;
        }
        board.add(scores,BorderLayout.CENTER);
        // A save failure explains itself in a full sentence: wrap it inside the dialog instead of cutting it off.
        JLabel saved=UiKit.sub("");
        Messages.bind(saved,()->saved.setText("<html><div style='text-align:center;width:430px'>"
                +Messages.get(persistenceMessage).replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")+"</div></html>"));
        saved.getAccessibleContext().setAccessibleName(Messages.get(persistenceMessage));
        board.add(saved,BorderLayout.SOUTH);
        root.add(board,BorderLayout.CENTER);
        openMatchEnd(dialog,root,absences,540,head,session.ranking().get(0));
    }
    /** The end of a match against the cheetah: one result for the whole team, without places, a winner or a loser. */
    public void showTeamEnd(GameSession session,List<ReturnSummary> absences){
        if(boardPanel.cheetahRunning()){                       // first show the run that ended the match
            Timer wait=new Timer(100,null);
            wait.addActionListener(e->{
                if(!isGameVisible() || clockSession!=session){wait.stop();return;}
                if(boardPanel.cheetahRunning())return;
                wait.stop();showTeamEnd(session,absences);
            });
            wait.start();
            return;
        }
        CheetahHunt cheetah=session.cheetah();
        boolean lost=cheetah.hasWon();
        JDialog dialog=new GameDialog(this,"CHEETAH LUDO  •  TEAM RESULT");
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(0,10));
        root.setBorder(new EmptyBorder(14,22,18,22));
        JPanel title=UiKit.transparent(new GridLayout(2,1,0,2));
        title.add(UiKit.title(lost?"THE CHEETAH WON THIS TIME":"★  YOUR TEAM WON!  ★",27));
        title.add(UiKit.sub(lost?"The team has no hearts left. Try again together!":"All your heroes are Home. You won together!"));
        root.add(title,BorderLayout.NORTH);
        JPanel board=UiKit.transparent(new BorderLayout(0,10));
        CheetahMedal medal=new CheetahMedal(176).lively(lost);medal.set(cheetah.livesLeft(),cheetah.lives());
        JLabel hearts=Theme.label("Hearts left: "+cheetah.livesLeft(),14,Font.BOLD,TEXT);
        hearts.setIcon(CheetahMedal.heart(2,cheetah.livesLeft()>0));hearts.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel top=UiKit.transparent(new BorderLayout(0,4));
        top.add(medal,BorderLayout.CENTER);top.add(hearts,BorderLayout.SOUTH);
        board.add(top,BorderLayout.CENTER);
        JPanel team=UiKit.GlassCard.soft(new GridLayout(1,session.players().size(),4,0));team.setBorder(new EmptyBorder(8,8,12,8));
        for(Player player:session.players()){
            long home=player.pieces().stream().filter(piece->piece.state()==Piece.State.FINISHED).count();
            team.add(new CheetahMedal.Seat(player.name(),player.color(),(int)home));
        }
        JPanel notes=UiKit.transparent(new GridLayout(2,1,0,3));
        notes.add(UiKit.sub(matchSummary(session,clockText(session.playTime(java.time.Instant.now())))));
        notes.add(UiKit.sub("Matches against the cheetah are not saved in the history yet."));
        JPanel below=UiKit.transparent(new BorderLayout(0,10));
        below.add(team,BorderLayout.CENTER);below.add(notes,BorderLayout.SOUTH);
        board.add(below,BorderLayout.SOUTH);
        root.add(board,BorderLayout.CENTER);
        dialog.getRootPane().putClientProperty(GameDialog.ROUND,true);
        openMatchEnd(dialog,root,absences,630,null,null);
    }
    private static final int PARTY_GAP=8;

    private void openMatchEnd(JDialog dialog,JPanel root,List<ReturnSummary> absences,int height,JPanel head,PlayerColor winner){
        JPanel controls=UiKit.transparent(new GridLayout(1,0,8,0));
        boolean round=dialog.getRootPane().getClientProperty(GameDialog.ROUND)!=null;
        GameSession completed=clockSession;

        if(actions!=null && actions.canRematch(completed)){
            JButton rematch=round
                    ? new SoftUi.Pill("Rematch",true)
                    : Theme.button("Rematch",true);

            rematch.addActionListener(e->{
                if(!dialog.isShowing() || !rematch.isEnabled())return;
                rematch.setEnabled(false);
                try {
                    if(actions.rematch(completed))dialog.dispose();
                } finally {
                    rematch.setEnabled(true);
                }
            });
            controls.add(rematch);
        }

        JButton again=round
                ? new SoftUi.Pill("↺  PLAY AGAIN",true)
                : Theme.button("↺  PLAY AGAIN",true);

        JButton menu=round
                ? new SoftUi.Pill("⌂  MAIN MENU",false)
                : Theme.button("⌂  MAIN MENU",false);
        again.addActionListener(e->{dialog.dispose();if(actions!=null)actions.newGame();});
        menu.addActionListener(e->{dialog.dispose();if(actions!=null)actions.showMenu();});
        controls.add(again);controls.add(menu);
        if(absences.isEmpty())root.add(controls,BorderLayout.SOUTH);
        else{
            JButton absence=Theme.button("WHILE YOU WERE AWAY",false);
            absence.addActionListener(e->showReturnSummary(absences));
            JPanel foot=UiKit.transparent(new BorderLayout(0,10));
            foot.add(absence,BorderLayout.NORTH);foot.add(controls,BorderLayout.CENTER);
            root.add(foot,BorderLayout.SOUTH);
        }
        GlobalHeader.install(dialog,root);
        int tall=absences.isEmpty()?height:height+55;

        if(head!=null){
            TextScale.apply(dialog);
            int room=getLayeredPane().getHeight()-16;
            int needed=dialog.getRootPane().getPreferredSize().height;
            int party=WinnerCelebration.heightIn(room-needed-PARTY_GAP);

            if(party>0)
                head.add(new WinnerCelebration(winner,party),BorderLayout.CENTER);

            tall=Math.min(room,Math.max(tall,needed)+(party>0?party+PARTY_GAP:0));
        }

        int width=Math.max(570,controls.getPreferredSize().width+60);
        dialog.setSize(Math.min(width,getWidth()),tall);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
    public void showInfo(String heading,String message){
        JTextArea area=UiKit.area("",16);Messages.set(area,message);area.setEditable(false);
        JScrollPane s=new JScrollPane(area);s.setPreferredSize(new Dimension(625,380));
        Dialogs.showMessageDialog(this,s,heading,JOptionPane.INFORMATION_MESSAGE);
    }
    public void showSurprise(String message){
        // The effect already happened, so a message nobody reads does not hold the match.
        UiKit.notice(this,"SURPRISE EFFECT","✦  SURPRISE SQUARE  ✦",message,"APPLY SURPRISE EFFECT  →",0,seatsOpen?UNREAD_MILLIS:0);
    }
    /** Waits until the player presses to roll the die of a surprise; after the turn time the game rolls for them. */
    public void askSurpriseRoll(String message){
        UiKit.notice(this,"SURPRISE EFFECT","✦  SURPRISE SQUARE  ✦",message,"ROLL DICE  ⚄",TURN_SECONDS*1000);
    }
    /** How long a message that only needs a click may stay without any sign of life. */
    static final int UNREAD_MILLIS=45_000;
    public void showSurprise(String message, boolean automated){
        if (!automated) { showSurprise(message); return; }
        UiKit.notice(this,"SURPRISE EFFECT","✦  SURPRISE SQUARE  ✦",message,"APPLY SURPRISE EFFECT  →",1250);
    }
    public void setPlayerControls(java.util.Map<PlayerColor,AiLevel> controls) {
        setPlayerControls(controls,Set.of());
    }
    public void setPlayerControls(java.util.Map<PlayerColor,AiLevel> controls,Set<PlayerColor> away) {
        playerControls=java.util.Map.copyOf(controls);
        awayPlayers=Set.copyOf(away);
    }
    public void showError(Exception ex){Dialogs.showMessageDialog(this,ex.getMessage(),"CHEETAH LUDO  •  ERROR",JOptionPane.ERROR_MESSAGE);}
    private static <T extends AbstractButton> T localizedMenu(T item, String text) {
        Messages.set(item,text);
        return item;
    }
    private void buildMenu(){
        JMenuBar b=new JMenuBar();JMenu game=localizedMenu(new JMenu(),"Game");
        homeMenuItem = localizedMenu(new JMenuItem(),"Main Menu");
        homeMenuItem.addActionListener(e -> { if (actions != null) actions.showMenu(); });
        game.add(homeMenuItem);
        newGameMenuItem = localizedMenu(new JMenuItem(),"New Game");
        newGameMenuItem.setAccelerator(KeyStroke.getKeyStroke(
                KeyEvent.VK_N, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        newGameMenuItem.addActionListener(e -> {
            if (actions != null && !adminMode) actions.newGame();
        });
        game.add(newGameMenuItem);
        playersMenuItem = localizedMenu(new JMenuItem(),"Players (step away / come back)");
        playersMenuItem.setAccelerator(KeyStroke.getKeyStroke(
                KeyEvent.VK_P, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()));
        playersMenuItem.setEnabled(false);
        playersMenuItem.addActionListener(e -> showPlayers());
        game.add(playersMenuItem);
        JMenuItem hist=localizedMenu(new JMenuItem(),"History");hist.addActionListener(e->{if(actions!=null)actions.history();});game.add(hist);
        JMenuItem exp=localizedMenu(new JMenuItem(),"Export History");exp.addActionListener(e->{if(actions!=null)actions.exportHistory();});game.add(exp);
        JMenuItem exit=localizedMenu(new JMenuItem(),"Exit");exit.addActionListener(e->{if(confirmQuestionExit(this::dispose))dispose();});game.add(exit);
        JMenu help=localizedMenu(new JMenu(),"Help");JMenuItem rules=localizedMenu(new JMenuItem(),"Rules & Controls");
        rules.addActionListener(e -> { if (!isCapturePlaying()) showRules(); });
        help.add(rules);b.add(game);b.add(help);setJMenuBar(b);
    }

    void showRules() {
        RulesDialog.show(this,
          "Roll 6 to bring a piece out of its castle. A six grants an extra roll, but three consecutive sixes end the turn.\n\n"+
          "Click one highlighted piece to move. You need an exact roll to reach Home.\n\n"+
          "Medium: regular die × (boost − 1). Hard: regular die × (UltraBoost − 1).\n\n"+
          "Protected star squares prevent captures. Double blocks stop opponent pieces from passing.\n\n"+
          "Question squares ask a question and move you forward/backward. Surprise squares have random effects.\n\n"+
          "You have "+TURN_SECONDS+" seconds for each turn (the line around your card). "+
          "If time runs out before you roll, your turn is skipped, except that a required surprise UltraBoost roll happens automatically. "+
          "If time runs out after you roll and a legal move is available, the game makes one for you. "+
          "If there is no legal move, the game skips the move and gives you any extra roll you earned.\n\n"+
          "Win by getting all four pieces Home. Keyboard: R rolls dice, Esc pauses.");
    }
    private void bindShortcut(int key,String id,Runnable action){
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key,0),id);
        getRootPane().getActionMap().put(id,new AbstractAction(){public void actionPerformed(ActionEvent e){action.run();}});
    }
    static final class DieFace extends JComponent {
        private int value;
        /** The face drawn now: while the die tumbles it shows other faces before it settles on {@code value}. */
        private int shown;
        private double tilt, shrink;
        private long rolledAt;
        private int frame;
        /** Half a second of tumbling after a roll; only the die itself is drawn again, and only during that time. */
        private static final double TUMBLE_SECONDS=.5;
        private final Timer tumble=new Timer(40,e->tumbleStep());
        private final java.util.Random faces=new java.util.Random();
        DieFace(){setPreferredSize(new Dimension(62,62));}
        void setValue(int v){value=v;if(!tumble.isRunning())shown=v;repaint();}
        /** A new roll: the die tumbles a little and settles on {@code v} (at once with Reduce motion). */
        void roll(int v){
            value=v;
            if(v<=0 || !isDisplayable() || Accessibility.on(Accessibility.Option.REDUCE_MOTION)){tumble.stop();settle();return;}
            rolledAt=System.nanoTime();frame=0;
            tumble.start();
            tumbleStep();
        }
        boolean isTumbling(){return tumble.isRunning();}
        private void settle(){tilt=0;shrink=0;shown=value;repaint();}
        private void tumbleStep(){
            double t=(System.nanoTime()-rolledAt)/1e9/TUMBLE_SECONDS;
            if(t>=1 || !isDisplayable()){tumble.stop();settle();return;}
            tilt=Math.sin(t*Math.PI*4)*.12*(1-t);                 // rocks from side to side, less and less
            shrink=.2*Math.sin(t*Math.PI);                         // a little smaller while it moves, so it stays inside its box
            if(t<.7 && frame++%2==0){int next=1+faces.nextInt(5);shown=next>=shown?next+1:next;}   // another face each time
            else if(t>=.7)shown=value;
            repaint();
        }
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            if(tilt!=0 || shrink!=0){d.translate(31,31);d.rotate(tilt);d.scale(1-shrink,1-shrink);d.translate(-31,-31);}
            d.setColor(SHADOW.color());d.fillRoundRect(5,6,55,55,13,13);
            d.setPaint(new GradientPaint(0,0,new Color(255,255,255),55,55,Theme.DIE));
            d.fillRoundRect(2,1,55,55,12,12);d.setColor(Theme.INK);d.setStroke(new BasicStroke(2));d.drawRoundRect(2,1,55,55,12,12);
            d.setColor(Theme.INK);
            if(shown<=0){d.setFont(Theme.font(25,Font.BOLD));d.drawString("?",21,37);}
            else{int[][] pts={{15,14},{29,14},{43,14},{15,28},{29,28},{43,28},{15,42},{29,42},{43,42}};
                 int[][] index={{4},{0,8},{0,4,8},{0,2,6,8},{0,2,4,6,8},{0,2,3,5,6,8}};
                 for(int i:index[Math.min(6,shown)-1])d.fillOval(pts[i][0]-3,pts[i][1]-4,8,8);}
            d.dispose();
        }
    }
    public void setOpponentSelectionIds(Set<String> ids) {
        selectingOpponent=!ids.isEmpty();
        if(selectingOpponent)stopTurnTimer();
        boardPanel.setOpponentSelectionIds(ids);
    }


    public void setAdminMode(boolean enabled) {
        adminMode = enabled;
        Messages.set(homeMenuItem,enabled ? "Admin Dashboard" : "Main Menu");
        newGameMenuItem.setEnabled(!enabled);
        if (!enabled) {
            if (isQuestionAdminVisible()) adminPage.openQuestions(List.of());
            dashboard.setEmail(null);
            securityDashboard.clear();
            controlPage.show(List.of());
        }
        showMainMenu();
    }

    public void showAdminEmail(String email) {
        dashboard.setEmail(email);
    }

    public void showAdminSecurity(int attempts, long minutes) {
        AdminAccountDialog.showSecurity(this, attempts, minutes);
    }

    public void showSecurityDashboard(AdminAudit.Snapshot snapshot) {
        if (!adminMode) return;
        securityDashboard.setSnapshot(snapshot);
        show("SECURITY");
    }

    public void showRequirementsMap(model.RequirementsMap map) {
        if (!adminMode) return;
        requirementsPage.show(map);
        show("REQUIREMENTS");
    }
}
