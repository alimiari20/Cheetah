package view;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.*;

/** Local special-mode coordinator; uses the real Cheetah frame, board and hero graphics. */
final class D13Mode {
  private final GameFrame parent;
  private final TeamBoard frame = new TeamBoard();
  private TeamMatch match;
  private final Random random = new Random();
  private final QuestionBank questions;
  private final List<String> names;
  private final List<PlayerColor> colors;
  private final Map<PlayerColor, Integer> membership;
  private Map<PlayerColor, AiLevel> controls;
  private D13Game game;
  private final TacticalDie die = new TacticalDie();
  private final D13Soundscape audio = new D13Soundscape();
  private final JButton choose = Theme.button("Move selected hero", true),
      help = Theme.button("Show all moves", false),
      hint = Theme.button("Help me choose", false);
  private final JLabel ability = Theme.label("Ready to roll", 18, Font.BOLD, Theme.Tone.TEXT);
  private final JTextArea explanation = UiKit.area("", 4), detail = UiKit.area("", 2);
  private final DefaultListModel<D13Game.Action> options = new DefaultListModel<>();
  private final JList<D13Game.Action> actionList =
      new JList<>(options) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
          return true;
        }
      };
  private final JPanel meaning = UiKit.transparent(new BorderLayout(0, 3));
  private String filter;
  private boolean updatingList;
  private java.util.List<D13Game.Action> displayed = List.of();
  private final JLabel teammate = Theme.label("", 15, Font.PLAIN, Theme.Tone.MUTED);
  private final JProgressBar[] progress = {new JProgressBar(0, 8), new JProgressBar(0, 8)};
  private final JLabel[] teamLabels = {
    Theme.label("", 14, Font.BOLD, Theme.Tone.TEXT), Theme.label("", 14, Font.BOLD, Theme.Tone.TEXT)
  };
  private final JLabel preview = UiKit.sub("13 equally likely outcomes");
  private final JPanel panel = UiKit.transparent(new BorderLayout(0, 8));
  private final javax.swing.Timer animation = new javax.swing.Timer(55, e -> tickRoll()),
      next = new javax.swing.Timer(850, e -> continuePlay());
  private int ticks;
  private boolean busy, closed, choosing;

  static void open(GameFrame parent) {
    String[] menu =
        Messages.isHebrew()
            ? new String[] {"תרגול", "משחק חדש", "המשך", "חזרה"}
            : new String[] {"Practice", "New match", "Resume", "Back"};
    int option =
        JOptionPane.showOptionDialog(
            parent,
            TeamBoard.t(
                "Four players · two teams. Stars ask Easy questions.",
                "ארבעה שחקנים בשתי קבוצות. בכוכבים יש שאלות קלות."),
            Messages.get("LUDO 13"),
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE,
            null,
            menu,
            menu[0]);
    if (option == 0) {
      FirstPlayPractice.open(parent);
      SwingUtilities.invokeLater(() -> open(parent));
      return;
    }
    if (option == 2) {
      TeamHistory.resume(parent);
      return;
    }
    if (option != 1) return;
    var setup = new D13MatchSetup();
    Messages.refresh(setup);
    while (JOptionPane.showConfirmDialog(
            parent, setup, Messages.get("LUDO 13"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
        == 0) {
      if (!setup.validNames()) {
        JOptionPane.showMessageDialog(
            parent, Messages.get("Enter four different names, up to 24 characters each."));
        continue;
      }
      launch(
          parent,
          new TeamMatch(setup.names(), setup.colors(), setup.membership(), setup.controls()),
          false);
      break;
    }
  }

  static void launch(GameFrame parent, TeamMatch match, boolean resume) {
    TeamHistory.work(
        parent,
        () -> {
          new HistoryRepository().teamDatabase();
          return new QuestionBank(
              new Random(), new QuestionRepository().loadForPlay().questions(), new Random());
        },
        bank -> new D13Mode(parent, match, bank).start(resume));
  }

  D13Mode(GameFrame parent, TeamMatch match, QuestionBank bank) {
    this.parent = parent;
    this.match = match;
    questions = bank;
    names = match.names;
    controls = match.controls;
    colors = match.colors;
    membership = match.membership;
    explanation.setColumns(13);
    explanation.setEditable(false);
    explanation.setFocusable(false);
    explanation.setOpaque(false);
    explanation.setBorder(null);
    explanation.setFont(Theme.font(14, Font.PLAIN));
    detail.setColumns(18);
    detail.setEditable(false);
    detail.setFocusable(false);
    detail.setOpaque(false);
    detail.setBorder(null);
    detail.setFont(Theme.font(15, Font.PLAIN));
    meaning.add(ability, BorderLayout.NORTH);
    meaning.add(explanation, BorderLayout.CENTER);
    JPanel section = UiKit.transparent(new BorderLayout(0, 4));
    preview.setHorizontalAlignment(SwingConstants.LEFT);
    preview.setFont(Theme.font(13, Font.BOLD));
    section.add(preview, BorderLayout.NORTH);
    actionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    actionList.getAccessibleContext().setAccessibleName(Messages.get("Legal moves"));
    actionList.addComponentListener(
        new java.awt.event.ComponentAdapter() {
          public void componentResized(java.awt.event.ComponentEvent e) {
            if (actionList.getSelectedIndex() >= 0)
              actionList.ensureIndexIsVisible(actionList.getSelectedIndex());
          }
        });
    actionList.setVisibleRowCount(2);
    actionList.setFixedCellHeight(55);
    actionList.setFont(Theme.font(14, Font.PLAIN));
    Theme.background(actionList, Theme.Tone.BACKGROUND);
    Theme.foreground(actionList, Theme.Tone.TEXT);
    Theme.listSelection(actionList);
    actionList.setCellRenderer(
        (list, value, index, isSelected, focus) -> {
          JTextArea text = UiKit.area(BeginnerGuide.action(game, value), 2);
          text.setEditable(false);
          text.setFont(
              Theme.font(FamilySettings.large ? 17 : 15, isSelected ? Font.BOLD : Font.PLAIN));
          text.setBorder(new EmptyBorder(5, 9, 5, 9));
          text.setMargin(new Insets(0, 0, 0, 0));
          text.setBackground((isSelected ? Theme.Tone.SECONDARY : Theme.Tone.BACKGROUND).color());
          text.setForeground((isSelected ? Theme.Tone.ACCENT : Theme.Tone.TEXT).color());
          return text;
        });
    JScrollPane scroll = new JScrollPane(actionList);
    scroll.setBorder(BorderFactory.createLineBorder(Theme.Tone.BORDER.color()));
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.setMinimumSize(new Dimension(120, 70));
    scroll.getVerticalScrollBar().setUnitIncrement(28);
    section.add(scroll, BorderLayout.CENTER);
    section.add(detail, BorderLayout.SOUTH);
    panel.add(section, BorderLayout.CENTER);
    JPanel buttons = UiKit.transparent(new GridLayout(1, 2, 4, 0));
    for (JButton button : new JButton[] {help, hint}) {
      button.setPreferredSize(new Dimension(140, 43));
      buttons.add(button);
    }
    panel.add(buttons, BorderLayout.SOUTH);
    actionList.addListSelectionListener(
        e -> {
          if (!e.getValueIsAdjusting() && !updatingList) selectionChanged();
        });
    choose.addActionListener(
        e -> {
          var a = actionList.getSelectedValue();
          if (a != null) commit(a);
          else if (available() && BeginnerGuide.humanMustPass(game, automated())) {
            String who = game.session().current().name();
            game.pass();
            persist(who + " · Pass");
          }
        });
    help.addActionListener(e -> choose(null));
    hint.addActionListener(e -> recommend());
    actionList.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "confirmMove");
    actionList
        .getActionMap()
        .put(
            "confirmMove",
            new AbstractAction() {
              public void actionPerformed(java.awt.event.ActionEvent e) {
                if (choose.isEnabled()) choose.doClick();
              }
            });
    next.setRepeats(false);
    frame.installTactical(this, die, panel);
    Messages.bind(
        frame,
        () ->
            SwingUtilities.invokeLater(
                () -> {
                  if (game != null && !closed) render(message());
                }));
    applySettings();
  }

  int teamOf(PlayerColor color) {
    return membership.getOrDefault(color, 0);
  }

  private String teamColors(int t) {
    return Arrays.stream(PlayerColor.values())
        .filter(c -> teamOf(c) == t)
        .map(c -> Messages.get(c.label()))
        .reduce((a, b) -> a + " + " + b)
        .orElse("");
  }

  TeamBoard page() {
    return frame;
  }

  void start(boolean resume) {
    game = match.game;
    parent.openTeams(this, frame);
    die.value = game.face() == null ? "?" : game.face().symbol();
    if (resume) {
      match.resumeQuestions(questions);
      afterSave();
    } else persist("Start");
  }

  private void newMatch() {
    filter = null;
    die.value = "?";
    die.angle = 0;
    next.stop();
    frame.tacticalPreview(List.of());
    match = new TeamMatch(names, colors, membership, controls);
    controls = match.controls;
    frame.last.setText("");
    game = match.game;
    persist("Start");
  }

  private void persist(String event) {
    persist(event, this::afterSave, () -> {});
  }

  private void persist(String event, Runnable saved, Runnable failed) {
    busy = true;
    next.stop();
    render(TeamBoard.t("Saving…", "שומר…"));
    var state = match.frame(event, questions);
    new SwingWorker<Void, Void>() {
      protected Void doInBackground() throws Exception {
        TeamMatch.save(new HistoryRepository().teamDatabase(), state);
        return null;
      }

      protected void done() {
        if (closed) return;
        try {
          get();
        } catch (Exception failure) {
          failed.run();
          System.getLogger("Ludo13")
              .log(System.Logger.Level.WARNING, "Team checkpoint failed", failure);
          JOptionPane.showMessageDialog(
              parent,
              Messages.get("Could not save. Reopen the last saved turn from Resume."),
              Messages.get("LUDO 13"),
              JOptionPane.ERROR_MESSAGE);
          closeAndReturn();
          return;
        }
        saved.run();
      }
    }.execute();
  }

  void pause() {
    if (closed || busy || choosing) return;
    frame.paused = true;
    game.session().pauseClock(java.time.Instant.now());
    next.stop();
    choosing = true;
    String[] options = {
      Messages.get("Resume"),
      Messages.get("Change seats"),
      Messages.get("Restart"),
      Messages.get("Save & exit")
    };
    int choice;
    Map<PlayerColor, AiLevel> change = null;
    try {
      choice =
          JOptionPane.showOptionDialog(
              parent,
              Messages.get("Your turn is saved."),
              Messages.get("GAME PAUSED"),
              JOptionPane.DEFAULT_OPTION,
              JOptionPane.PLAIN_MESSAGE,
              null,
              options,
              options[0]);
      if (choice == 1) change = seatChoices();
    } finally {
      frame.paused = false;
      choosing = false;
      game.session().resumeClock(java.time.Instant.now());
    }
    if (change != null && !controls.equals(change)) {
      match.replace(change);
      persist("Seats changed");
    } else if (choice == 2) rematch();
    else if (choice == 3) leave();
    else availabilityChanged();
  }

  private Map<PlayerColor, AiLevel> seatChoices() {
    var boxes = new EnumMap<PlayerColor, JComboBox<AiLevel>>(PlayerColor.class);
    JPanel grid = new JPanel(new GridLayout(4, 2, 12, 10));
    for (var c : colors) {
      grid.add(
          Theme.label(
              PlayerSymbols.letter(c) + " " + names.get(colors.indexOf(c)),
              16,
              Font.BOLD,
              Theme.Tone.TEXT));
      var box = new JComboBox<>(AiLevel.values());
      Messages.renderCombo(box);
      box.setSelectedItem(controls.get(c));
      boxes.put(c, box);
      grid.add(box);
    }
    grid.applyComponentOrientation(Messages.orientation());
    if (JOptionPane.showConfirmDialog(
            parent,
            grid,
            Messages.get("Change seats"),
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE)
        != 0) return null;
    var choices = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    boxes.forEach((c, b) -> choices.put(c, (AiLevel) b.getSelectedItem()));
    return choices;
  }

  private boolean automated() {
    return controls.getOrDefault(game.session().current().color(), AiLevel.HUMAN).automated();
  }

  private boolean available() {
    return !closed
        && !frame.isPaused()
        && frame.isShowing()
        && !busy
        && !choosing
        && game != null
        && !game.finished();
  }

  JComponent diceMeaning() {
    return meaning;
  }

  JButton confirmButton() {
    return choose;
  }

  JComponent teammateLabel() {
    teammate.setToolTipText(Messages.get("Your teammate's name and hero color"));
    return teammate;
  }

  JLabel teamLabel(int i) {
    return teamLabels[i];
  }

  JProgressBar progress(int i) {
    progress[i].setStringPainted(true);
    progress[i].setFont(Theme.font(13, Font.BOLD));
    progress[i].getAccessibleContext().setAccessibleName(TeamBoard.t("Team ", "קבוצה ") + (i + 1));
    return progress[i];
  }

  private void render(String message) {
    if (closed || game == null) return;
    GameSession s = game.session();
    boolean selecting = s.phase() == GameSession.Phase.SELECT_PIECE && !game.resolving();
    boolean canAct = !busy && !choosing && !automated() && !frame.isPaused() && selecting;
    frame.familyPrimary(selecting);
    frame.roster(match);
    Messages.bind(
        teammate,
        () ->
            teammate.setText(
                (game.helpingPartner()
                        ? TeamBoard.t("Helping: ", "עזרה ל־")
                        : TeamBoard.t("Teammate: ", "שותף: "))
                    + BeginnerGuide.partner(game)));
    teammate.setToolTipText(teammate.getText());
    actionList.getAccessibleContext().setAccessibleName(Messages.get("Legal moves"));
    frame.renderTactical(
        teamOf(s.current().color()),
        s,
        message,
        !busy
            && !choosing
            && !automated()
            && !frame.isPaused()
            && s.phase() == GameSession.Phase.ROLL);
    if (!selecting || busy) filter = null;
    List<D13Game.Action> list =
        canAct
            ? game.legal().stream().filter(a -> filter == null || a.involves(filter)).toList()
            : List.of();
    if (!list.equals(displayed)) {
      frame.tacticalPreview(List.of());
      updatingList = true;
      options.clear();
      list.forEach(options::addElement);
      displayed = list;
      updatingList = false;
    }
    actionList.setEnabled(canAct);
    help.setEnabled(canAct && filter != null);
    hint.setEnabled(canAct && !game.legal().isEmpty());
    Messages.set(
        preview,
        canAct
            ? (list.isEmpty()
                ? "No move this turn"
                : (filter == null
                        ? Messages.get("Choose a move")
                        : Messages.get("Moves for selected hero"))
                    + " · "
                    + list.size())
            : automated() ? "Computer turn" : "Moves appear after rolling");
    Messages.set(
        ability,
        busy
            ? "Please wait"
            : selecting && game.face() != null
                ? FamilySettings.title(game.face())
                : game.finished() ? "Match complete" : "Roll the die");
    Messages.set(
        explanation,
        busy
            ? "Watch the board."
            : selecting && game.face() != null
                ? FamilySettings.describe(game.face())
                : game.finished() ? "Well played!" : "A, 6 or K lets a hero leave the castle.");
    if (!canAct || actionList.getSelectedValue() == null)
      Messages.set(
          detail,
          busy
              ? "Watch your heroes move."
              : automated()
                  ? "The computer is playing its turn."
                  : canAct && !list.isEmpty()
                      ? "Choose a glowing hero or a move above."
                      : selecting
                          ? "No move available. Press End turn."
                          : "Roll to see your choices.");
    Messages.set(
        choose,
        canAct && game.legal().isEmpty()
            ? "End turn"
            : actionList.getSelectedValue() == null
                ? "Move selected hero"
                : BeginnerGuide.confirmLabel(actionList.getSelectedValue()));
    choose.setEnabled(canAct && (actionList.getSelectedValue() != null || game.legal().isEmpty()));
    if (canAct && list.size() == 1 && actionList.getSelectedValue() == null)
      actionList.setSelectedIndex(0);
    for (int i = 0; i < 2; i++) {
      int n = (int) game.teamProgress(i + 1);
      Messages.set(
          teamLabels[i], TeamBoard.t("Team ", "קבוצה ") + (i + 1) + " · " + teamColors(i + 1));
      progress[i].setValue(n);
      progress[i].setString(n + TeamBoard.t(" / 8 home", " / 8 בבית"));
    }
    die.repaint();
  }

  private void selectionChanged() {
    D13Game.Action a = actionList.getSelectedValue();
    boolean valid = a != null && available() && !automated() && game.legal().contains(a);
    choose.setEnabled(valid || (available() && BeginnerGuide.humanMustPass(game, automated())));
    if (valid) {
      highlight(a);
      Messages.set(choose, BeginnerGuide.confirmLabel(a));
      Messages.set(
          detail,
          a.captures().isEmpty()
              ? "The bright outline shows where your hero goes. Press the gold button."
              : TeamBoard.t("Heroes sent back: ", "גיבורים שיוחזרו לטירה: ")
                  + a.captures().size()
                  + " · "
                  + TeamBoard.t("Confirm to move", "אשרו לביצוע"));
    } else frame.tacticalPreview(List.of());
  }

  private void recommend() {
    if (!available() || automated() || game.legal().isEmpty()) return;
    filter = null;
    render(message());
    actionList.setSelectedValue(game.bestAction(), true);
    Messages.set(detail, "Suggested move selected. Press the gold button if you want to play it.");
  }

  void roll() {
    if (!available() || automated() || game.session().phase() != GameSession.Phase.ROLL) return;
    beginRoll();
  }

  private void beginRoll() {
    filter = null;
    audio.cue(D13Soundscape.Cue.ROLL);
    busy = true;
    ticks = 0;
    frame.tacticalPreview(List.of());
    render("Rolling the dice…");
    if (FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION)) {
      ticks = 11;
      tickRoll();
    } else {
      animation.setDelay(FamilySettings.slow ? 100 : 55);
      animation.start();
    }
  }

  private void tickRoll() {
    if (closed) {
      animation.stop();
      return;
    }
    if (frame.isPaused()) return;
    die.value = D13Game.Face.values()[random.nextInt(13)].symbol();
    die.angle = Math.sin(ticks * .65) * .27;
    die.repaint();
    if (++ticks >= 12) {
      animation.stop();
      die.angle = 0;
      String who = game.session().current().name();
      game.roll();
      die.value = game.face().symbol();
      persist(
          who
              + " · "
              + game.face().ability
              + (game.session().phase() == GameSession.Phase.ROLL ? " · Third six canceled" : ""));
    }
  }

  private String message() {
    if (game.finished()) return "Team victory! Eight heroes reached Home.";
    if (game.resolving()) return "A star asks an Easy question. Correct +1, incorrect −1.";
    if (game.session().phase() == GameSession.Phase.ROLL)
      return automated()
          ? "Computer is getting ready to roll."
          : game.helpingPartner()
              ? "Roll to help your teammate."
              : "Press the gold Roll the die button.";
    return game.legal().isEmpty()
        ? (automated()
            ? "Computer has no move; passing turn."
            : "No move this turn. Press End turn.")
        : (automated()
            ? "Computer is choosing a move."
            : "Choose a glowing hero or a move on the right.");
  }

  void hover(String id) {
    if (!available() || game.session().phase() != GameSession.Phase.SELECT_PIECE || automated())
      return;
    if (actionList.getSelectedValue() != null) return;
    if (id == null) {
      frame.tacticalPreview(List.of());
      return;
    }
    List<D13Game.Action> list = game.legal().stream().filter(a -> a.involves(id)).toList();
    if (list.size() == 1) highlight(list.get(0));
    else frame.tacticalPreview(List.of());
  }

  void select(String id) {
    if (available() && !automated() && game.session().phase() == GameSession.Phase.SELECT_PIECE)
      choose(id);
  }

  private void highlight(D13Game.Action a) {
    frame.tacticalPreview(BeginnerGuide.destinations(game, a));
  }

  private void choose(String id) {
    if (!available() || automated() || game.session().phase() != GameSession.Phase.SELECT_PIECE)
      return;
    List<D13Game.Action> list =
        game.legal().stream().filter(a -> id == null || a.involves(id)).toList();
    if (list.isEmpty()) return;
    filter = id;
    render(message());
    if (list.size() == 1) actionList.setSelectedIndex(0);
    else {
      actionList.clearSelection();
      frame.tacticalPreview(List.of());
    }
  }

  private void commit(D13Game.Action a) {
    if (!available() || !game.legal().contains(a)) return;
    busy = true;
    next.stop();
    filter = null;
    frame.tacticalPreview(List.of());
    String feedback =
        game.face().symbol() + " · " + BeginnerGuide.action(game, a).replace("\n", " ");
    if (!a.captures().isEmpty())
      feedback = TeamBoard.t("Captured ", "נתפסו ") + a.captures().size() + " · " + feedback;
    frame.last.setText(feedback);
    frame.last.setToolTipText(feedback);
    audio.cue(
        a.skip() != null
            ? D13Soundscape.Cue.SKIP
            : !a.captures().isEmpty()
                ? D13Soundscape.Cue.CAPTURE
                : game.face() == D13Game.Face.J ? D13Soundscape.Cue.SWAP : D13Soundscape.Cue.MOVE);
    String event =
        game.session().current().name()
            + " · "
            + game.face().symbol()
            + " · "
            + a
            + " "
            + a.legs()
            + " "
            + a.captures();
    match.play(a);
    persist(event);
  }

  private void afterSave() {
    busy = false;
    render(message());
    schedule();
  }

  private void schedule() {
    next.stop();
    if (closed || game == null || busy || choosing || frame.isPaused()) return;
    if (game.finished() || game.resolving() || automated()) next.restart();
  }

  private void continuePlay() {
    if (closed || frame.isPaused() || busy || choosing) return;
    if (game.finished()) {
      victory();
      return;
    }
    if (game.resolving()) {
      resolveEffect();
      return;
    }
    if (automated()
        && game.session().phase() == GameSession.Phase.SELECT_PIECE
        && game.legal().isEmpty()) {
      String who = game.session().current().name();
      game.pass();
      persist(who + " · Pass");
      return;
    }
    if (automated()) {
      if (game.session().phase() == GameSession.Phase.ROLL) beginRoll();
      else {
        AiLevel level = controls.getOrDefault(game.session().current().color(), AiLevel.HARD);
        commit(game.choose(level, random));
      }
    }
  }

  private void resolveEffect() {
    busy = true;
    Question q = match.pending;
    String actor = game.session().current().name() + " · ";
    if (automated()) {
      int index = random.nextDouble() < .7 ? q.correctIndex() : (q.correctIndex() + 1) % 4;
      persist(actor + match.answer(index));
      return;
    }
    QuestionDialog.askTeam(
        parent, q, (index, saved, failed) -> persist(actor + match.answer(index), saved, failed));
    if (!closed) afterSave();
  }

  private void victory() {
    audio.cue(D13Soundscape.Cue.WIN);
    String names =
        game.session().players().stream()
            .filter(p -> game.winners().contains(p.color()))
            .map(Player::name)
            .reduce((a, b) -> a + " & " + b)
            .orElseThrow();
    int result =
        JOptionPane.showOptionDialog(
            frame,
            victoryContent(names),
            Messages.get("★ VICTORY ★"),
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.INFORMATION_MESSAGE,
            null,
            new String[] {Messages.get("Rematch"), Messages.get("Main menu")},
            Messages.get("Rematch"));
    if (result == 0) newMatch();
    else closeAndReturn();
  }

  private JComponent victoryContent(String names) {
    JPanel p = new JPanel(new BorderLayout(0, 14));
    p.setBorder(new EmptyBorder(14, 20, 14, 20));
    JLabel crown = Theme.label(Messages.get("★   VICTORY   ★"), 30, Font.BOLD, Theme.Tone.ACCENT);
    crown.setHorizontalAlignment(SwingConstants.CENTER);
    p.add(crown, BorderLayout.NORTH);
    JTextArea result =
        UiKit.area(
            TeamBoard.t("Team ", "קבוצה ")
                + teamOf(game.winners().get(0))
                + " · "
                + names
                + "\n"
                + TeamBoard.t("All eight heroes made it Home!", "כל שמונת הגיבורים הגיעו הביתה!")
                + TeamBoard.t("\n\nTurns played: ", "\n\nמספר תורות: ")
                + game.session().turn(),
            5);
    result.setFont(Theme.font(18, Font.BOLD));
    result.setEditable(false);
    p.add(result);
    p.applyComponentOrientation(Messages.orientation());
    return p;
  }

  void availabilityChanged() {
    if (game != null && !closed) {
      render(message());
      schedule();
    }
  }

  private void modal(Runnable run) {
    if (closed || busy || choosing) return;
    choosing = true;
    next.stop();
    try {
      run.run();
    } finally {
      choosing = false;
      render(message());
      schedule();
    }
  }

  void rules() {
    modal(() -> FamilySettings.guide(parent));
  }

  void settings() {
    modal(
        () -> {
          FamilySettings.show(parent);
          applySettings();
        });
  }

  private void applySettings() {
    frame.board.setReducedMotion(FamilySettings.reduced);
    next.setInitialDelay(FamilySettings.slow ? 1350 : 850);
    audio.setEnabled(FamilySettings.sound);
    audio.setMusic(FamilySettings.music);
    actionList.setFixedCellHeight(FamilySettings.large ? 86 : 72);
    explanation.setFont(Theme.font(FamilySettings.large ? 17 : 15, Font.PLAIN));
    detail.setFont(Theme.font(FamilySettings.large ? 16 : 14, Font.PLAIN));
  }

  void rematch() {
    if (confirm(
        Messages.get("Rematch"),
        "START A NEW MATCH?",
        "The current match remains available under Resume.",
        "NEW MATCH")) newMatch();
  }

  private boolean confirm(String title, String heading, String text, String button) {
    if (closed || busy || choosing) return false;
    if (game.finished()) return true;
    next.stop();
    choosing = true;
    try {
      return UiKit.confirm(parent, title, heading, text, button);
    } finally {
      choosing = false;
      schedule();
    }
  }

  void leave() {
    if (confirm(
        Messages.get("Leave"),
        "RETURN TO MAIN MENU?",
        "Your match is saved. Choose Resume to continue.",
        "LEAVE MATCH")) closeAndReturn();
  }

  private void closeAndReturn() {
    close();
    parent.leaveTeams(frame);
  }

  boolean isBusy() {
    return busy || choosing;
  }

  void close() {
    if (closed) return;
    closed = true;
    audio.close();
    animation.stop();
    next.stop();
  }

  private static final class TacticalDie extends JComponent {
    String value = "?";
    double angle;

    TacticalDie() {
      setPreferredSize(new Dimension(106, 106));
      setMinimumSize(new Dimension(70, 70));
      setToolTipText(Messages.get("D13 dice result"));
    }

    @Override
    public void paintComponent(Graphics graphics) {
      Graphics2D g = (Graphics2D) graphics.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      double scale = Math.min(getWidth() / 112.0, getHeight() / 112.0);
      g.translate((getWidth() - 112 * scale) / 2, (getHeight() - 112 * scale) / 2);
      g.scale(scale, scale);
      g.translate(3, 3);
      g.rotate(angle, 53, 53);
      int[] x = {53, 92, 103, 77, 29, 3, 14}, y = {3, 22, 65, 99, 99, 65, 22};
      Polygon p = new Polygon(x, y, x.length);
      g.setColor(new Color(0, 0, 0, 85));
      g.translate(1, 4);
      g.fillPolygon(p);
      g.translate(-1, -4);
      g.setPaint(new GradientPaint(0, 0, new Color(0x345581), 90, 100, new Color(0x101B32)));
      g.fillPolygon(p);
      g.setColor(new Color(0xF0C36A));
      g.setStroke(new BasicStroke(2));
      g.drawPolygon(p);
      g.drawLine(14, 22, 34, 36);
      g.drawLine(92, 22, 72, 36);
      g.drawLine(3, 65, 34, 36);
      g.drawLine(103, 65, 72, 36);
      g.drawLine(29, 99, 53, 87);
      g.drawLine(77, 99, 53, 87);
      g.setFont(Theme.font(42, Font.BOLD));
      FontMetrics m = g.getFontMetrics();
      g.drawString(value, (106 - m.stringWidth(value)) / 2, 76);
      g.dispose();
    }
  }
}
