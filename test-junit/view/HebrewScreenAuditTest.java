package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.*;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/**
 * Opens the major screens and dialogs of both modes in Hebrew and fails if visible text still
 * contains English words. Player names are user data and are allowed.
 */
class HebrewScreenAuditTest {
  static final String[] NAMES = {"Maya", "Noa", "Omar", "Lina"};

  /** Checks of a single generated string rather than of a screen. */
  private static final Set<String> SINGLE_TEXTS = Set.of("Ludo 13 summary", "Ludo 13 title");
  @TempDir Path home;
  private String previousHome;
  private boolean wasHebrew, wasReduced;
  private GameFrame frame;
  /** Names are user data; Esc and Alt are key caps; CSV and UML are standard terms in Hebrew. */
  private final HebrewAudit audit =
      new HebrewAudit()
          .allow(NAMES)
          .allow("Esc", "Alt", "CSV", "UML")
          .allowExact("English")
          .allowQuestionTerms(new QuestionBank(new Random(1)).all())
          .checkLayout();

  @BeforeEach
  void isolateProfile() throws Exception {
    assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing desktop");
    Theme.preferences(); // Java keeps the folder of the first use, which must not be the temporary home
    previousHome = System.setProperty("user.home", home.toString());
    database.DatabaseManager.start(home.resolve(".cheetah-ludo"));
    wasHebrew = Messages.isHebrew();
    wasReduced = FamilySettings.reduced;
    onEdt(
        () -> {
          Theme.install();
          FamilySettings.reduced = true; // after install, which loads the saved settings
          Messages.apply(true);
          frame = new GameFrame();
          frame.setSize(1280, 820);
          new controller.GameController(
              frame,
              new GameEngine(new BoardRepository()),
              new HistoryRepository(home.resolve(".cheetah-ludo/history.csv")),
              new Random(1));
          frame.setVisible(true);
        });
  }

  @AfterEach
  void restore() throws Exception {
    if (previousHome == null) return;
    try {
      onEdt(
          () -> {
            for (var w : java.awt.Window.getWindows()) w.dispose();
            Messages.apply(wasHebrew);
          });
    } finally {
      FamilySettings.reduced = wasReduced;
      System.setProperty("user.home", previousHome);
    }
  }

  static void onEdt(Runnable r) throws Exception {
    try {
      SwingUtilities.invokeAndWait(r);
    } catch (InvocationTargetException e) {
      if (e.getCause() instanceof Error err) throw err;
      if (e.getCause() instanceof RuntimeException run) throw run;
      throw e;
    }
  }

  private void check() {
    System.out.println("HEBREW AUDIT inspected " + audit.inspected() + audit.report());
    System.out.println("HEBREW LAYOUT" + audit.layoutReport());
    audit
        .inspected()
        .forEach(
            (screen, n) ->
                assertTrue(
                    n >= 3 || SINGLE_TEXTS.contains(screen), screen + " was not visible: " + n));
    assertTrue(audit.leaks().isEmpty(), "English text in Hebrew mode:" + audit.report());
    assertTrue(audit.layout().isEmpty(), "Hebrew layout problems:" + audit.layoutReport());
  }

  @Test
  @Timeout(120)
  void regularLudoScreensAreHebrew() throws Exception {
    regularScreens(audit);
    check();
  }

  private void regularScreens(HebrewAudit audit) throws Exception {
    var frames = TeamFrames.play(17, List.of(NAMES));
    var last = frames.get(frames.size() - 1);
    onEdt(
        () -> {
          frame.showMainMenu();
          frame.validate();
          audit.scan("Main menu", frame);
          frame.showSetup();
          frame.validate();
          audit.scan("Regular setup", frame);
          var regular =
              new HistoryRepository.Entry(
                  "03/01/2026; 10:00:00", "HARD", 2, "Maya", "Maya > Noa", 754, 1);
          frame.showHistory(List.of(regular), Set.of(1));
          var history = find(frame, HistoryPage.class);
          history.setTeamEntries(List.of(last));
          frame.validate();
          var table = find(history, JTable.class);
          for (int row = 0; row < table.getRowCount(); row++) {
            table.setRowSelectionInterval(row, row);
            audit.scan("History", frame);
          }
          audit.modal("Rules", frame::showRules);
          var finished = RegularFixtures.finished(List.of("Maya", "Noa"));
          frame.showReplay(finished.replay());
          frame.validate();
          audit.scan("Regular replay", frame);
          // The messages GameController passes after saving, or failing to save, the match.
          for (String saved :
              List.of(
                  "Game saved in your local match history.",
                  "Game saved, but its replay could not be saved.",
                  "Could not save local history: The history file could not be written. Try again"
                      + " later."))
            audit.modal("Regular match end", () -> frame.showMatchEnd(finished.session(), saved));
          frame.setAdminMode(true);
          frame.validate();
          audit.scan("Admin dashboard", frame);
          frame.showQuestionAdmin(new QuestionBank(new Random(1)).all());
          frame.validate();
          audit.scan("Question admin", frame);
          frame.showQuestionControl(new QuestionBank(new Random(1)).all());
          frame.validate();
          audit.scan("Question control center", frame);
          frame.setAdminMode(false);
          audit.modal(
              "Statistics",
              () ->
                  StatisticsDialog.show(
                      frame, new MatchStatistics(1, 60000, MatchStatistics.team(last))));
        });
  }

  @Test
  @Timeout(120)
  void ludo13DialogsAndHistoryAreHebrew() throws Exception {
    ludo13Dialogs(audit);
    check();
  }

  private void ludo13Dialogs(HebrewAudit audit) throws Exception {
    var frames = TeamFrames.play(17, List.of(NAMES));
    var last = frames.get(frames.size() - 1);
    onEdt(
        () -> {
          var setup = new D13MatchSetup();
          Messages.refresh(setup);
          // Presented the way D13Mode.open shows it, so layout and screenshots see a real window.
          audit.modal(
              "Ludo 13 setup",
              () ->
                  JOptionPane.showConfirmDialog(
                      frame,
                      setup,
                      Messages.get("LUDO 13"),
                      JOptionPane.OK_CANCEL_OPTION,
                      JOptionPane.PLAIN_MESSAGE));
          audit.modal("Ludo 13 practice", () -> FirstPlayPractice.open(frame));
          var practice = new FirstPlayPractice(() -> {});
          Messages.refresh(practice);
          audit.scan("Ludo 13 practice", practice);
          for (int i = 0; i < 3; i++) {
            practice.primary.doClick(0);
            audit.scan("Ludo 13 practice", practice);
            if (practice.choices.getModel().getSize() > 0) practice.choices.setSelectedIndex(0);
            practice.primary.doClick(0);
            audit.scan("Ludo 13 practice", practice);
          }
          audit.modal("Ludo 13 menu", () -> D13Mode.open(frame));
          audit.modal("Ludo 13 settings", () -> FamilySettings.show(frame));
          audit.text("Ludo 13 summary", "summary", TeamHistory.summary(last));
          audit.text("Ludo 13 title", "title", TeamHistory.title(last));
          for (int i = 0; i < frames.size(); i++)
            audit.text(
                "Ludo 13 replay events",
                "event",
                TeamHistory.describe(frames, i, TeamMatch.restore(frames.get(i)).game));
          audit.modal("Ludo 13 replay", () -> TeamHistory.replay(frame, frames));
          var bank = new QuestionBank(new Random(5));
          var question = bank.nextForPlay(Difficulty.EASY).displayed();
          audit.modal(
              "Ludo 13 question",
              () -> QuestionDialog.askTeam(frame, question, (index, saved, failed) -> saved.run()));
        });
  }

  /** Every visible text of a window, keyed by component identity. */
  private static Map<java.awt.Component, String> texts(java.awt.Container root) {
    var out = new HashMap<java.awt.Component, String>();
    collectTexts(root, out);
    return out;
  }

  private static void collectTexts(java.awt.Component c, Map<java.awt.Component, String> out) {
    if (!c.isShowing()) return;
    String t =
        c instanceof JLabel l
            ? l.getText()
            : c instanceof AbstractButton b
                ? b.getText()
                : c instanceof javax.swing.text.JTextComponent x && !x.isEditable() ? x.getText() : null;
    if (t != null) out.put(c, t);
    if (c instanceof java.awt.Container k) for (var child : k.getComponents()) collectTexts(child, out);
  }

  /**
   * Switches to English and back, letting queued UI work run in between, and reports every text
   * that did not come back. A label bound to its first text but later set directly reverts here.
   */
  private List<String> roundTrip(String screen, java.awt.Container root) throws Exception {
    var before = new Map[1];
    var changed = new ArrayList<String>();
    settle(root);
    changed.addAll(roundTripAtOnce(screen, root));
    onEdt(() -> before[0] = texts(root));
    onEdt(() -> Messages.apply(false));
    onEdt(() -> {});
    onEdt(() -> {});
    onEdt(
        () -> texts(root).values().stream()
            .filter(text -> !text.equals("עברית") && text.codePoints().anyMatch(ch -> ch >= 0x5D0 && ch <= 0x5EA))
            .forEach(text -> changed.add(screen + " · still Hebrew in English: \"" + text + "\"")));
    onEdt(() -> Messages.apply(true));
    onEdt(() -> {});
    onEdt(() -> {});
    onEdt(
        () -> {
          @SuppressWarnings("unchecked")
          Map<java.awt.Component, String> was = before[0];
          compare(screen, was, texts(root), changed);
        });
    return changed;
  }

  /** Waits until nothing on the screen changes by itself any more: counters that run up, a first save. */
  private void settle(java.awt.Container root) throws Exception {
    var last = new Map[1];
    var still = new int[1];
    for (int i = 0; i < 300 && still[0] < 5; i++) {
      Thread.sleep(100);
      onEdt(
          () -> {
            var now = texts(root);
            still[0] = now.equals(last[0]) ? still[0] + 1 : 0;
            last[0] = now;
          });
    }
    assertTrue(still[0] >= 5, "the screen never came to rest");
  }

  /** The same in one step: no timer may first have to repair a text that the player already saw wrong. */
  private List<String> roundTripAtOnce(String screen, java.awt.Container root) throws Exception {
    var changed = new ArrayList<String>();
    onEdt(
        () -> {
          var was = texts(root);
          Messages.apply(false);
          Messages.apply(true);
          compare(screen + ", at once", was, texts(root), changed);
        });
    return changed;
  }

  private static void compare(String screen, Map<java.awt.Component, String> was,
      Map<java.awt.Component, String> now, List<String> changed) {
    was.forEach(
        (c, text) -> {
          String after = now.get(c);
          if (!Objects.equals(text, after))
            changed.add(screen + " · " + c.getClass().getSimpleName() + ": \"" + text + "\" became \"" + after + "\"");
        });
  }

  @Test
  @Timeout(180)
  void switchingLanguageAndBackRestoresEveryText() throws Exception {
    var changed = new ArrayList<String>();
    var frames = TeamFrames.play(17, List.of(NAMES));
    var last = frames.get(frames.size() - 1);
    onEdt(frame::showMainMenu);
    changed.addAll(roundTrip("Main menu", frame));
    onEdt(frame::showSetup);
    changed.addAll(roundTrip("Regular setup", frame));
    onEdt(
        () -> {
          frame.showHistory(
              List.of(
                  new HistoryRepository.Entry(
                      "03/01/2026; 10:00:00", "HARD", 2, "Maya", "Maya > Noa", 754, 1)),
              Set.of(1));
          find(frame, HistoryPage.class).setTeamEntries(List.of(last));
        });
    changed.addAll(roundTrip("History", frame));
    // A regular match on every board, while the player chooses a piece: the dice and the time stay readable.
    for (var difficulty : model.Difficulty.values()) {
      onEdt(() -> frame.showGame());
      onEdt(() -> frame.render(afterARoll(difficulty)));
      changed.addAll(roundTripAtOnce("Regular match, " + difficulty, frame));
    }
    var finished = RegularFixtures.finished(List.of("Maya", "Noa"));
    onEdt(() -> frame.showReplay(finished.replay()));
    changed.addAll(roundTrip("Regular replay", frame));
    // Practice, after one roll, in a non-modal window so the test thread can switch languages.
    var window = new JDialog[1];
    onEdt(
        () -> {
          var practice = new FirstPlayPractice(() -> {});
          window[0] = new JDialog(frame, "practice", false);
          window[0].setContentPane(FirstPlayPractice.content(practice));
          Messages.refresh(window[0].getRootPane());
          window[0].setSize(1080, 720);
          window[0].setVisible(true);
          practice.primary.doClick(0);
        });
    changed.addAll(roundTrip("Ludo 13 practice", window[0]));
    onEdt(window[0]::dispose);
    // Ludo 13 board, computer seats paused so nothing moves during the round trip.
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var c : PlayerColor.values()) ai.put(c, AiLevel.HUMAN);
    var mode = new D13Mode[1];
    onEdt(
        () -> {
          var match =
              new TeamMatch(
                  List.of(NAMES), List.of(PlayerColor.values()), D13Game.defaultTeams(), ai);
          mode[0] = new D13Mode(frame, match, new QuestionBank(new Random(3)));
          mode[0].start(false);
        });
    changed.addAll(roundTrip("Ludo 13 board", frame));
    onEdt(() -> mode[0].close());
    assertTrue(changed.isEmpty(), "texts lost on a language round trip:\n" + String.join("\n", changed));
  }

  private static model.GameSession afterARoll(model.Difficulty difficulty) {
    for (int seed = 1; ; seed++) {
      var engine = new GameEngine(new BoardRepository());
      var session = engine.start(difficulty, List.of("Maya", "Noa"), 0, List.of(PlayerColor.RED, PlayerColor.BLUE));
      engine.roll(session, new Random(seed));
      if (!session.legalPieceIds().isEmpty()) return session;
    }
  }

  /** The same screens in English must read left to right and must not cut text either. */
  @Test
  @Timeout(180)
  void englishScreensAreLeftToRightAndUnclipped() throws Exception {
    var english = new HebrewAudit().checkLayout();
    onEdt(() -> Messages.apply(false));
    regularScreens(english);
    ludo13Dialogs(english);
    System.out.println("ENGLISH LAYOUT" + english.layoutReport());
    assertTrue(english.layout().isEmpty(), "English layout problems:" + english.layoutReport());
    assertFalse(english.inspected().isEmpty());
  }

  @Test
  @Timeout(180)
  void ludo13BoardPauseAndVictoryAreHebrew() throws Exception {
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var c : PlayerColor.values()) ai.put(c, AiLevel.HARD);
    var holder = new D13Mode[1];
    onEdt(
        () -> {
          var match =
              new TeamMatch(
                  List.of(NAMES), List.of(PlayerColor.values()), D13Game.defaultTeams(), ai);
          holder[0] = new D13Mode(frame, match, new QuestionBank(new Random(3)));
          holder[0].start(false);
        });
    // Computer seats play on their own; sample the board while turns, moves and saves happen.
    for (int i = 0; i < 25; i++) {
      Thread.sleep(400);
      onEdt(
          () -> {
            frame.validate();
            audit.scan("Ludo 13 board", frame);
          });
    }
    onEdt(
        () -> {
          audit.modal("Ludo 13 pause", holder[0]::pause);
          holder[0].close();
        });
    // A restored finished match opens the real victory dialog.
    var frames = TeamFrames.play(23, List.of(NAMES));
    var done = TeamMatch.restore(frames.get(frames.size() - 1));
    onEdt(
        () -> {
          holder[0] = new D13Mode(frame, done, new QuestionBank(new Random(3)));
          holder[0].start(true);
        });
    long until = System.currentTimeMillis() + 30_000;
    var seen = new boolean[1];
    while (!seen[0] && System.currentTimeMillis() < until) {
      Thread.sleep(200);
      onEdt(
          () -> {
            for (var d : HebrewAudit.showingDialogs()) {
              audit.scan("Ludo 13 victory", d);
              seen[0] = true;
              d.dispose();
            }
          });
    }
    onEdt(() -> holder[0].close());
    assertTrue(seen[0], "victory dialog did not appear");
    check();
  }

  /** A real start through the controller: the first-player dialog, then the live board. */
  @Test
  @Timeout(120)
  void aRegularGameStartedByTheControllerIsHebrew() throws Exception {
    var controller = new controller.GameController[1];
    onEdt(
        () -> {
          controller[0] =
              new controller.GameController(
                  frame,
                  new GameEngine(new BoardRepository()),
                  new HistoryRepository(home.resolve(".cheetah-ludo/history.csv")),
                  new Random(1));
          var config =
              new SetupDialog.Config(
                  Difficulty.MEDIUM,
                  List.of("Maya", "Noa", "Omar"),
                  List.of(PlayerColor.RED, PlayerColor.BLUE, PlayerColor.GREEN),
                  List.of(AiLevel.HUMAN, AiLevel.HUMAN, AiLevel.HUMAN));
          long deadline = System.nanoTime() + 20_000_000_000L;
          var timer =
              new javax.swing.Timer(
                  150,
                  e -> {
                    for (var d : HebrewAudit.showingDialogs()) {
                      d.validate();
                      audit.scan("Regular first player", d);
                      if (System.nanoTime() > deadline) {
                        d.dispose();
                        continue;
                      }
                      var start = findButton(d, Messages.get("START GAME  →"));
                      if (start != null && start.isEnabled()) start.doClick(0);
                      var roll = d.getRootPane().getActionMap().get("rollDie");
                      if (roll != null && d.isShowing())
                        roll.actionPerformed(new java.awt.event.ActionEvent(d, 0, "ENTER"));
                    }
                  });
          timer.start();
          try {
            controller[0].startConfiguredGame(config);
          } finally {
            timer.stop();
          }
        });
    for (int i = 0; i < 4; i++) {
      Thread.sleep(300);
      onEdt(
          () -> {
            frame.validate();
            audit.scan("Regular game", frame);
          });
    }
    assertTrue(frame.isGameVisible(), "the game screen did not open");
    check();
  }

  static JButton findButton(java.awt.Container root, String text) {
    for (var c : root.getComponents()) {
      if (c instanceof JButton b && text.equals(b.getText())) return b;
      if (c instanceof java.awt.Container k) {
        var f = findButton(k, text);
        if (f != null) return f;
      }
    }
    return null;
  }

  /** The CSV export choosers: Swing ships no Hebrew, so every label comes from the catalog. */
  @Test
  @Timeout(60)
  void fileChoosersAreHebrew() throws Exception {
    // Folder names along the current path are file-system data, not interface text.
    for (var part : home.toAbsolutePath()) audit.allowExact(part.toString());
    // So are the folders in it. A Mac and Linux hide the folder of the game, Windows shows it.
    java.nio.file.Files.createDirectory(home.resolve("Holiday pictures"));
    onEdt(
        () -> {
          var save = Dialogs.fileChooser();
          save.setCurrentDirectory(home.toFile());
          audit.modal("Save file chooser", () -> save.showSaveDialog(frame));
          var open = Dialogs.fileChooser();
          open.setCurrentDirectory(home.toFile());
          audit.modal("Open file chooser", () -> open.showOpenDialog(frame));
        });
    check();
  }

  /** Admin, security, away-player and question-review dialogs, which earlier walks did not open. */
  @Test
  @Timeout(120)
  void adminSecurityAndAwayDialogsAreHebrew() throws Exception {
    var finished = model.RegularFixtures.finished(List.of(NAMES).subList(0, 2));
    var bank = new QuestionBank(new Random(1)).all();
    var red = PlayerColor.RED;
    audit.allowExact("ABCD-1234"); // a generated code is data, not interface text
    audit.allow("YYYY", "MM", "DD"); // the date format the filter fields require
    onEdt(
        () -> {
          audit.modal("Admin login", () -> view.AdminLoginDialog.showLogin(frame, "Admin Login",
              "Administrator password", "password", v -> false, 3, 5));
          audit.modal("Authentication code", () -> view.AdminLoginDialog.showLogin(frame, "Authentication Code",
              "Authentication Code", "code", v -> false, 3, 5));
          audit.modal("New authentication code", () -> view.AdminLoginDialog.askNewCode(frame, true));
          audit.modal("Generated code", () -> view.AdminAccountDialog.showGeneratedCode(frame, "ABCD-1234".toCharArray()));
          audit.modal("Account settings", () -> new AdminAccountDialog(frame, null, true, e -> null, (c, b) -> false).setVisible(true));
          audit.modal("Security settings", () -> AdminAccountDialog.showSecurity(frame, 5, 15));
          frame.setAdminMode(true);
          var now = java.time.Instant.now();
          frame.showSecurityDashboard(new security.AdminAudit.Snapshot(List.of(
              new security.AdminAudit.Event(now, security.AdminAudit.Type.SIGN_IN, security.AdminAudit.Method.BOTH, true),
              new security.AdminAudit.Event(now.minusSeconds(60), security.AdminAudit.Type.LOGIN_CHECK, security.AdminAudit.Method.PASSWORD, false),
              new security.AdminAudit.Event(now.minusSeconds(120), security.AdminAudit.Type.BLOCKED, security.AdminAudit.Method.CODE, false)),
              true));
          frame.validate();
          audit.scan("Security dashboard", frame);
          frame.setAdminMode(false);
          var controls = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
          audit.modal("Players", () -> SeatsDialog.choose(frame, finished.session(), controls, Set.of(), c -> true));
          audit.modal("Substitute", () -> SubstituteChoice.choose(frame, NAMES[0]));
          var away = new AwayPrompt(() -> {}, level -> {});
          away.ask(NAMES[0], 20);
          var host = new JPanel(new java.awt.BorderLayout());
          host.add(away);
          host.setSize(640, 420);
          Messages.refresh(host);
          host.doLayout();
          host.validate();
          audit.scan("Away prompt", host);
          audit.modal("While you were away", () -> ReturnSummaryDialog.show(frame, List.of(new ReturnSummary(
              NAMES[0], red, AiLevel.EASY, 9, 8, 2, 1, Map.of(SurpriseOutcome.LOSE_NEXT_TURN, 2), 1, 2, 3, 4, 1, 4, 0, 2))));
          audit.modal("Difficulty review", () -> QuestionReviewDialog.confirmDifficulty(frame,
              new QuestionAnalysis.DifficultySuggestion(Difficulty.HARD, true)));
          audit.modal("Duplicate review", () -> QuestionReviewDialog.confirmDuplicate(frame, bank.get(0),
              new QuestionAnalysis.Match(bank.get(1), 0.91, false)));
        });
    check();
  }

  /** Negative control: the same scan must report English when the interface is English. */
  @Test
  void theAuditDetectsEnglish() throws Exception {
    onEdt(
        () -> {
          Messages.apply(false);
          frame.showMainMenu();
          frame.validate();
          audit.scan("English control", frame);
          Messages.apply(true);
        });
    assertFalse(audit.leaks().isEmpty(), "the scanner found no English on an English screen");
    assertTrue(audit.leaks().get("English control").size() > 5, audit.report());
  }

  static <T> T find(java.awt.Container root, Class<T> type) {
    if (type.isInstance(root)) return type.cast(root);
    for (var c : root.getComponents())
      if (c instanceof java.awt.Container k) {
        var f = find(k, type);
        if (f != null) return f;
      }
    return null;
  }
}
