package view;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.*;

/** Three short, genuine model-driven practice turns. Nothing here changes a real match. */
final class FirstPlayPractice extends JPanel {
  private final BoardPanel board = new BoardPanel();
  private final JLabel progress = Theme.label("", 16, Font.BOLD, Theme.Tone.ACCENT),
      instruction = Theme.label("", 23, Font.BOLD, Theme.Tone.TEXT),
      face = Theme.label("–", 42, Font.BOLD, Theme.Tone.ACCENT);
  private final JTextArea explanation = UiKit.area("", 4), result = UiKit.area("", 2);
  private final JLabel turn = Theme.label("", 16, Font.BOLD, Theme.Tone.TEXT);
  private final DefaultListModel<D13Game.Action> actions = new DefaultListModel<>();
  final JList<D13Game.Action> choices =
      new JList<>(actions) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
          return true;
        }
      };
  private final JScrollPane scroll = new JScrollPane(choices);
  final JButton primary = Theme.button("Roll the practice die", true),
      close = Theme.button("Back", false);
  private final JButton showAll = Theme.button("Show all choices", false);
  private final JButton again = Theme.button("Practice again", false);
  private D13Game game;
  private int lesson; // 0: first hero, 1: partner, 2: split
  private boolean rolled, complete;
  private String filter;
  private final Runnable onClose;

  // Only a practice die is scripted; the live D13Game keeps its ordinary random generator.
  private static final class PracticeRandom extends Random {
    private final int[] results = {0, 1, 0, 1, 6};
    private int index;

    @Override
    public int nextInt(int bound) {
      if (bound == 13 && index < results.length) return results[index++];
      return super.nextInt(bound);
    }
  }

  FirstPlayPractice(Runnable onClose) {
    super(new BorderLayout(14, 12));
    this.onClose = onClose;
    setBorder(new EmptyBorder(16, 18, 16, 18));
    setOpaque(false);
    JPanel header = UiKit.transparent(new BorderLayout(8, 0));
    header.add(progress, BorderLayout.WEST);
    header.add(close, BorderLayout.EAST);
    add(header, BorderLayout.NORTH);
    board.setPreferredSize(new Dimension(590, 590));
    JPanel center = new UiKit.GlassCard(new BorderLayout(0, 5));
    center.setBorder(new EmptyBorder(8, 8, 8, 8));
    center.add(board, BorderLayout.CENTER);
    center.add(
        UiKit.sub("The star squares protect heroes. HOME is in the center."), BorderLayout.SOUTH);
    add(center, BorderLayout.CENTER);
    JPanel side = new UiKit.GlassCard(new BorderLayout(0, 10));
    side.setPreferredSize(new Dimension(350, 520));
    side.setBorder(new EmptyBorder(16, 16, 16, 16));
    JPanel top = UiKit.transparent(new BorderLayout(0, 9));
    top.add(turn, BorderLayout.NORTH);
    JPanel title = UiKit.transparent(new BorderLayout(10, 2));
    face.setHorizontalAlignment(SwingConstants.CENTER);
    face.setPreferredSize(new Dimension(66, 66));
    face.setBorder(BorderFactory.createLineBorder(Theme.Tone.ACCENT.color(), 2));
    title.add(face, BorderLayout.WEST);
    instruction.setFont(Theme.font(20, Font.BOLD));
    title.add(instruction, BorderLayout.CENTER);
    top.add(title, BorderLayout.CENTER);
    configure(explanation, 16);
    top.add(explanation, BorderLayout.SOUTH);
    side.add(top, BorderLayout.NORTH);
    JPanel mid = UiKit.transparent(new BorderLayout(0, 6));
    choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    choices.setFixedCellHeight(70);
    Messages.bind(
        choices,
        () -> {
          choices.getAccessibleContext().setAccessibleName(Messages.get("Legal practice moves"));
          board
              .getAccessibleContext()
              .setAccessibleName(
                  Messages.get("Practice board. Select a glowing hero or use the action list."));
        });
    Theme.background(choices, Theme.Tone.BACKGROUND);
    Theme.listSelection(choices);
    choices.setCellRenderer(
        (list, a, index, selected, focus) -> {
          JTextArea t = UiKit.area(BeginnerGuide.action(game, a), 2);
          t.setEditable(false);
          t.setFont(Theme.font(16, selected ? Font.BOLD : Font.PLAIN));
          t.setBorder(new EmptyBorder(5, 9, 5, 9));
          t.setMargin(new Insets(0, 0, 0, 0));
          t.setForeground((selected ? Theme.Tone.ACCENT : Theme.Tone.TEXT).color());
          t.setBackground((selected ? Theme.Tone.SECONDARY : Theme.Tone.BACKGROUND).color());
          return t;
        });
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.setBorder(BorderFactory.createLineBorder(Theme.Tone.BORDER.color()));
    mid.add(scroll, BorderLayout.CENTER);
    configure(result, 15);
    mid.add(result, BorderLayout.SOUTH);
    side.add(mid, BorderLayout.CENTER);
    JPanel buttons = UiKit.transparent();
    buttons.setLayout(new BoxLayout(buttons, BoxLayout.Y_AXIS));
    for (JButton b : new JButton[] {showAll, again, primary}) {
      b.setFont(Theme.font(16, Font.BOLD));
      b.setAlignmentX(Component.CENTER_ALIGNMENT);
      b.setPreferredSize(new Dimension(300, 44));
      b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
      buttons.add(b);
    }
    side.add(buttons, BorderLayout.SOUTH);
    add(side, BorderLayout.EAST);
    close.addActionListener(e -> onClose.run());
    again.addActionListener(e -> reset());
    showAll.addActionListener(
        e -> {
          filter = null;
          updateChoices();
        });
    primary.addActionListener(e -> advance());
    choices.addListSelectionListener(
        e -> {
          if (!e.getValueIsAdjusting()) selectionChanged();
        });
    choices.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "practiceConfirm");
    choices
        .getActionMap()
        .put(
            "practiceConfirm",
            new AbstractAction() {
              public void actionPerformed(java.awt.event.ActionEvent e) {
                if (primary.isEnabled()) primary.doClick();
              }
            });
    board.setMovePreview(
        id -> rolled && !complete ? BeginnerGuide.destinations(game, allowed(), id) : List.of());
    board.setOnSelect(
        id -> {
          if (rolled && !complete) {
            filter = null;
            if (allowed().stream().noneMatch(a -> a.involves(id))) return;
            filter = id;
            updateChoices();
            if (actions.size() == 1) choices.setSelectedIndex(0);
          }
        });
    reset();
  }

  private static void configure(JTextArea a, int size) {
    a.setEditable(false);
    a.setFocusable(false);
    a.setOpaque(false);
    a.setBorder(null);
    a.setFont(Theme.font(size, Font.PLAIN));
  }

  static JPanel content(FirstPlayPractice panel) {
    JPanel root = new UiKit.GradientPage(new BorderLayout());
    root.add(panel);
    root.setPreferredSize(new Dimension(1080, 700));
    return root;
  }

  /** The lesson fills the game window; the back arrow of the page leaves it. */
  static void open(Window owner) {
    var page = GameDialog.page(owner, "Learn by playing · LUDO 13");
    page.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    page.getRootPane()
        .registerKeyboardAction(
            event -> page.goBack(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
    var lesson = new FirstPlayPractice(page::dispose);
    lesson.close.setVisible(false);
    GlobalHeader.install(page, content(lesson));
    page.pack();
    page.setLocationRelativeTo(owner);
    page.setVisible(true);
  }

  private void reset() {
    game = D13Game.practice(new PracticeRandom());
    lesson = 0;
    rolled = false;
    complete = false;
    filter = null;
    draw();
  }

  private void draw() {
    board.setReducedMotion(FamilySettings.reduced);
    board.setSession(game.session());
    board.setTacticalHighlights(List.of());
    // Bound, so a language change recomputes them instead of restoring their first text.
    Messages.bind(
        progress,
        () ->
            progress.setText(
                Messages.isHebrew()
                    ? (complete ? "התרגול הושלם" : "תרגול · " + (lesson + 1) + " מתוך 3")
                    : (complete
                        ? "Practice complete"
                        : "Learn by playing  ·  " + (lesson + 1) + " of 3")));
    Messages.bind(
        turn,
        () ->
            turn.setText(
                Messages.isHebrew()
                    ? (complete
                        ? "מוכנים למשחק"
                        : "קבוצה 1 · " + (lesson == 1 ? "השותף הצהוב" : "אתם באדום"))
                    : (complete
                        ? "Ready for a real match"
                        : "Team 1  ·  "
                            + game.session().current().name()
                            + " ("
                            + game.session().current().color().label()
                            + ")")));
    Messages.bind(face, () -> face.setText(rolled ? game.face().symbol() : "–"));
    again.setVisible(complete);
    scroll.setVisible(rolled && !complete);
    if (complete) {
      Messages.set(instruction, "You did it!");
      Messages.set(
          explanation,
          "You learned how to start a hero and share a move with a teammate. In a real game, bring"
              + " all eight team heroes HOME.");
      Messages.set(
          result,
          "You can always use Help me choose during a match. Each roll explains what it does.");
      actions.clear();
      choices.setEnabled(false);
      Messages.set(primary, "Finish practice");
      primary.setEnabled(true);
      showAll.setVisible(false);
      return;
    }
    if (!rolled) {
      Messages.set(
          instruction,
          switch (lesson) {
            case 0 -> "Get a hero out";
            case 1 -> "Your teammate";
            default -> "Share 7 steps";
          });
      Messages.set(
          explanation,
          switch (lesson) {
            case 0 ->
                "You are Red; Yellow is your teammate. A, 6 or K lets a hero leave its castle (the"
                    + " colored corner).";
            case 1 ->
                "Nice! Your Red hero is on the track. After the other team takes a practice turn,"
                    + " your Yellow teammate rolls.";
            default ->
                "Both teammates now have a hero on the track. A roll of 7 can be shared between two"
                    + " friendly heroes.";
          });
      actions.clear();
      choices.setEnabled(false);
      showAll.setVisible(false);
      Messages.set(
          result, "Press the gold button to roll. Practice rolls are planned for learning.");
      Messages.set(primary, "Roll the practice die");
      primary.setEnabled(true);
    } else {
      Messages.set(instruction, lesson == 2 ? "Choose two heroes" : "Choose a hero");
      Messages.set(
          explanation,
          lesson == 2
              ? "You rolled 7. Share seven steps between Red and Yellow. Pick any listed split."
              : "You rolled A! Pick a glowing hero on the board, or choose its name from the"
                  + " list.");
      updateChoices();
    }
  }

  private List<D13Game.Action> allowed() {
    return game.legal().stream()
        .filter(a -> lesson != 2 || a.legs().size() == 2)
        .filter(
            a ->
                lesson != 2
                    || a.legs().stream()
                        .noneMatch(
                            l -> {
                              String cell =
                                  game.session()
                                      .findPiece(l.piece())
                                      .route(game.session().board())
                                      .get(l.to());
                              String symbol = game.session().board().cell(cell).symbol();
                              return "question".equals(symbol) || "surprise".equals(symbol);
                            }))
        .filter(a -> filter == null || a.involves(filter))
        .toList();
  }

  private void updateChoices() {
    choices.clearSelection();
    actions.clear();
    allowed().forEach(actions::addElement);
    choices.setEnabled(true);
    showAll.setVisible(filter != null);
    showAll.setEnabled(filter != null);
    board.setTacticalHighlights(List.of());
    Messages.set(result, "Choose a move. The board will show where your hero will land.");
    Messages.set(primary, "Choose a move first");
    primary.setEnabled(false);
  }

  private void selectionChanged() {
    D13Game.Action a = choices.getSelectedValue();
    if (!rolled || complete || a == null) return;
    choices.ensureIndexIsVisible(choices.getSelectedIndex());
    board.setTacticalHighlights(BeginnerGuide.destinations(game, a));
    Messages.set(
        result, "The bright outline shows the destination. Press the gold button to move.");
    Messages.set(primary, BeginnerGuide.confirmLabel(a));
    primary.setEnabled(true);
  }

  private void advance() {
    if (complete) {
      onClose.run();
      return;
    }
    if (!rolled) {
      game.roll();
      rolled = true;
      filter = null;
      draw();
      return;
    }
    D13Game.Action action = choices.getSelectedValue();
    if (action == null || !game.legal().contains(action)) return;
    game.play(action);
    if (lesson == 2) {
      complete = true;
      draw();
      return;
    }
    if (game.resolving())
      throw new IllegalStateException("Practice start square must not trigger an effect");
    // Opposing team's scripted roll cannot deploy a hero, so it legally passes.
    game.roll();
    if (!game.legal().isEmpty()) throw new IllegalStateException("Unexpected practice move");
    game.pass();
    lesson++;
    rolled = false;
    filter = null;
    draw();
  }

  int lesson() {
    return lesson;
  }

  boolean complete() {
    return complete;
  }

  D13Game game() {
    return game;
  }
}
