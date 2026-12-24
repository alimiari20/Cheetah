package view;

import java.awt.*;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import model.MatchStatistics;

final class StatisticsDialog {
  private static String percent(long good, long total) {
    return total <= 0 ? "—" : Math.round(100.0 * good / total) + "%";
  }

  static void show(GameFrame owner, MatchStatistics stats) {
    var model =
        new DefaultTableModel() {
          public boolean isCellEditable(int r, int c) {
            return false;
          }
        };
    for (String key :
        new String[] {
          "Match",
          "Seat",
          "Player",
          "Team",
          "Wins",
          "Losses",
          "Win rate",
          "Team wins",
          "Captures",
          "Home",
          "Correct",
          "Incorrect",
          "Accuracy"
        }) model.addColumn(Messages.get(key));
    long right = 0, wrong = 0, home = 0, captures = 0, wins = 0, teamWins = 0;
    int unknown = 0;
    for (var s : stats.seats()) {
      boolean missing = s.right() < 0;
      if (missing) unknown++;
      else {
        right += s.right();
        wrong += s.wrong();
        home += s.home();
        captures += s.captures();
      }
      if (s.won()) {
        wins++;
        if (s.team() != 0) teamWins++;
      }
      model.addRow(
          new Object[] {
            s.id(),
            s.seat(),
            s.name(),
            s.team() == 0 ? "—" : s.team(),
            s.won() ? 1 : 0,
            s.won() ? 0 : 1,
            s.won() ? "100%" : "0%",
            s.team() > 0 && s.won() ? 1 : 0,
            missing ? "—" : s.captures(),
            missing ? "—" : s.home(),
            missing ? "—" : s.right(),
            missing ? "—" : s.wrong(),
            percent(s.right(), s.right() + s.wrong())
          });
    }
    int n = stats.seats().size();
    var table = new JTable(model);
    table.setAutoCreateRowSorter(true);
    table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    table.setRowHeight(32);
    for (int i = 0; i < table.getColumnCount(); i++)
      table.getColumnModel().getColumn(i).setPreferredWidth(i == 0 ? 300 : i == 2 ? 190 : 100);
    var root = new JPanel(new BorderLayout(0, 10));
    root.add(new JScrollPane(table));
    var summary = UiKit.area("", 5);
    summary.setEditable(false);
    summary.setText(
        String.format(
            TeamBoard.t(
                "Games %d · Average duration %.1f s · Team wins %d%nSeat wins %d · Losses %d · Win"
                    + " rate %s%nCaptures %d · Home %d · Correct %d · Incorrect %d · Accuracy"
                    + " %s%nOne row per match seat. Missing replay totals excluded for %d seats.",
                "משחקים %d · משך ממוצע %.1f שניות · ניצחונות קבוצתיים %d%nניצחונות שחקנים %d ·"
                    + " הפסדים %d · שיעור ניצחונות %s%nתפיסות %d · בבית %d · נכונות %d · שגויות %d"
                    + " · דיוק %s%nכל שורה מייצגת מושב במשחק. אין נתוני הקלטה עבור %d מושבים."),
            stats.games(),
            stats.averageMillis() / 1000.0,
            teamWins / 2,
            wins,
            n - wins,
            percent(wins, n),
            captures,
            home,
            right,
            wrong,
            percent(right, right + wrong),
            unknown));
    root.add(summary, BorderLayout.NORTH);
    root.setPreferredSize(new Dimension(Math.min(owner.getWidth() - 90, 1150), 440));
    root.applyComponentOrientation(Messages.orientation());
    Messages.orientRenderers(table);
    JOptionPane.showMessageDialog(
        owner, root, Messages.get("Statistics"), JOptionPane.PLAIN_MESSAGE);
  }
}
