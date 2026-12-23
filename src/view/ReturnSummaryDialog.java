package view;

import static view.Theme.Tone.*;

import model.ReturnSummary;
import model.SurpriseOutcome;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Tells players who were away what the computer did for them and what happened to their pieces. */
final class ReturnSummaryDialog {
    private ReturnSummaryDialog() {}

    static void show(JFrame owner, List<ReturnSummary> summaries) {
        JDialog dialog = new JDialog(owner, "WHILE YOU WERE AWAY", true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var root = new UiKit.GradientPage(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(18, 24, 18, 24));
        root.add(UiKit.title(summaries.size() == 1 ? "Welcome back, " + summaries.get(0).player() + "!"
                : "WHILE YOU WERE AWAY", 22), BorderLayout.NORTH);

        JPanel cards = UiKit.transparent();
        cards.setLayout(new BoxLayout(cards, BoxLayout.Y_AXIS));
        for (ReturnSummary summary : summaries) {
            if (cards.getComponentCount() > 0) cards.add(Box.createVerticalStrut(12));
            cards.add(card(summary));
        }
        JScrollPane scroll = FitWidthPanel.scroll(cards);
        root.add(scroll, BorderLayout.CENTER);

        JButton close = Theme.button("CONTINUE THE GAME", true);
        if (summaries.get(0).place() > 0) Messages.set(close, "CLOSE");
        close.addActionListener(e -> dialog.dispose());
        root.add(close, BorderLayout.SOUTH);
        GlobalHeader.install(dialog, root);
        dialog.getRootPane().setDefaultButton(close);
        dialog.pack();
        Rectangle screen = owner.getGraphicsConfiguration().getBounds();
        dialog.setSize(Math.max(470, dialog.getWidth() + 20), Math.min(dialog.getHeight() + 10, screen.height - 90));
        dialog.setLocationRelativeTo(owner);
        SubstituteChoice.ignoreDoubleClick(dialog);
        dialog.setVisible(true);
    }

    private static JPanel card(ReturnSummary s) {
        var card = new UiKit.GlassCard(new BorderLayout(0, 10));
        card.setBorder(new EmptyBorder(14, 18, 16, 18));
        JLabel who = Theme.label("", 14, Font.BOLD, ACCENT);
        who.putClientProperty("html.disable", true);
        Messages.set(who, "Played for you: " + s.substitute().standIn(s.player()));
        card.add(who, BorderLayout.NORTH);
        JPanel rows = UiKit.transparent(new GridLayout(0, 1, 0, 6));
        if (!s.hasNews()) {
            rows.add(Theme.label("Nothing changed yet: the AI had no turn.", 13, Font.PLAIN, TEXT));
            rows.add(Theme.label("Your pieces are where you left them.", 13, Font.PLAIN, TEXT));
        }
        for (Row row : rows(s)) rows.add(line(row));
        card.add(rows, BorderLayout.CENTER);
        return card;
    }

    record Row(String label, String value, Theme.Tone tone) {}

    /** Turns and moves are told when there is news; the rest only when it happened. The last line is how things stand now. */
    static List<Row> rows(ReturnSummary s) {
        var rows = new ArrayList<Row>();
        if (s.hasNews()) {
            rows.add(new Row("Turns played", "" + s.turns(), TEXT));
            rows.add(new Row("Moves", "" + s.moves(), TEXT));
        }
        int answers = s.correctAnswers() + s.wrongAnswers();
        if (answers > 0) rows.add(new Row("Questions answered correctly", s.correctAnswers() + " / " + answers,
                s.wrongAnswers() == 0 ? SUCCESS : TEXT));
        s.surprises().forEach((surprise, times) ->
                rows.add(new Row("Surprise: " + name(surprise), "×" + times, SURPRISE)));
        if (s.piecesLost() > 0) rows.add(new Row("Your pieces that were captured", "" + s.piecesLost(), DANGER));
        if (s.pushedBack() > 0) rows.add(new Row("Your pieces pushed back by opponents", "" + s.pushedBack(), DANGER));
        if (s.piecesCaptured() > 0) rows.add(new Row("Opponent pieces captured", "" + s.piecesCaptured(), SUCCESS));
        if (s.opponentsPushed() > 0) rows.add(new Row("Opponent pieces pushed back", "" + s.opponentsPushed(), SUCCESS));
        if (s.reachedHome() > 0) rows.add(new Row("Pieces that reached Home", "" + s.reachedHome(), SUCCESS));
        rows.add(new Row("Now at Home", s.homeNow() + " / 4", ACCENT));
        rows.add(new Row("Now in the castle", s.castleNow() + " / 4", ACCENT));
        if (s.place() > 0) rows.add(new Row("Finished in place", "" + s.place(), ACCENT));
        return rows;
    }

    static String name(SurpriseOutcome surprise) {
        return switch (surprise) {
            case DIRECT_FINISH -> "direct finish";
            case OPPONENT_BACKWARD -> "opponent moves back";
            case RETURN_TO_CASTLE -> "return to the castle";
            case BACKWARD_THREE -> "three squares back";
            case LOSE_NEXT_TURN -> "lose the next turn";
            case ULTRABOOST -> "UltraBoost roll";
        };
    }

    private static JPanel line(Row row) {
        JPanel line = UiKit.transparent(new BorderLayout(24, 0));
        line.add(Theme.label(row.label(), 13, Font.PLAIN, TEXT), BorderLayout.LINE_START);
        JLabel value = Theme.label(row.value(), 14, Font.BOLD, row.tone());
        value.setHorizontalAlignment(SwingConstants.TRAILING);
        line.add(value, BorderLayout.LINE_END);
        return line;
    }
}
