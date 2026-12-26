package view;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.regex.Pattern;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.TableCellRenderer;
import javax.swing.text.JTextComponent;

/**
 * Collects the text a player can see or hear (labels, buttons, tooltips, accessible names, borders,
 * table headers and cells, combo and list items, window titles) and reports any that still contains
 * English words while the interface is in Hebrew.
 */
final class HebrewAudit {
  private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z'’]+");
  private static final Pattern TAGS = Pattern.compile("<[^>]*>|&[a-zA-Z]+;|&#\\d+;");

  /** Words that are not English prose: user data, product codes and file formats. */
  private final Set<String> allowed = new HashSet<>();

  private final Map<String, Set<String>> leaks = new TreeMap<>();

  /** Whole texts that are correct as they are, such as a language naming itself. */
  private final Set<String> exact = new HashSet<>();

  /** Match identities (R12, T plus a UUID) are keys, not prose. */
  private static final Pattern IDENTITY =
      Pattern.compile("[RT](\\d+|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

  HebrewAudit allowExact(String... texts) {
    exact.addAll(Arrays.asList(texts));
    return this;
  }

  /** Allows the English terms that curated Hebrew question translations keep on purpose. */
  HebrewAudit allowQuestionTerms(Collection<model.Question> questions) {
    for (var q : questions) {
      if (q.hebrew() == null) continue;
      var parts = new ArrayList<String>(q.answers(true));
      parts.add(q.prompt(true));
      parts.add(q.rationale(true));
      for (var part : parts) {
        var m = WORD.matcher(part);
        while (m.find()) allowed.add(m.group().toLowerCase(Locale.ROOT));
      }
    }
    return this;
  }

  HebrewAudit allow(String... words) {
    for (String w : words) allowed.add(w.toLowerCase(Locale.ROOT));
    return this;
  }

  private final Map<String, Integer> inspected = new TreeMap<>();

  /** How many non-empty texts each screen contributed; a hidden screen contributes almost none. */
  Map<String, Integer> inspected() {
    return inspected;
  }

  Map<String, Set<String>> leaks() {
    return leaks;
  }

  /** Scans a component tree under the given screen name. */
  void scan(String screen, Component root) {
    if (root instanceof Window w) {
      if (w instanceof Frame f) text(screen, "title", f.getTitle());
      if (w instanceof Dialog d) text(screen, "title", d.getTitle());
    }
    walk(screen, root);
    if (checkLayout) layout(screen, root);
    capture(screen, root);
  }

  /**
   * With -Daudit.screenshots=DIR, paints the scanned window into DIR/screen-name.png. A later scan
   * of the same screen replaces the image, so a sampled screen keeps its latest state.
   */
  private static void capture(String screen, Component root) {
    String dir = System.getProperty("audit.screenshots");
    if (dir == null || !root.isShowing() || !Messages.isHebrew()) return;
    JComponent target =
        root instanceof RootPaneContainer r ? r.getRootPane() : root instanceof JComponent j ? j : null;
    if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return;
    var image =
        new java.awt.image.BufferedImage(
            target.getWidth(), target.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    try {
      target.paint(g);
    } finally {
      g.dispose();
    }
    String name = screen.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-") + ".png";
    try {
      java.nio.file.Files.createDirectories(java.nio.file.Path.of(dir));
      javax.imageio.ImageIO.write(image, "png", java.nio.file.Path.of(dir, name).toFile());
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  private boolean checkLayout;

  HebrewAudit checkLayout() {
    checkLayout = true;
    return this;
  }

  /** Scans a stand-alone string such as a message or a summary. */
  void text(String screen, String where, String value) {
    if (value == null || value.isBlank()) return;
    inspected.merge(screen, 1, Integer::sum);
    if (Boolean.getBoolean("audit.dump")) System.out.println("AUDIT[" + screen + "] " + where + ": " + value.replace('\n', ' '));
    if (exact.contains(value.strip())) return;
    if (IDENTITY.matcher(value.strip()).matches()) return;
    String plain = TAGS.matcher(value).replaceAll(" ");
    var m = WORD.matcher(plain);
    while (m.find()) {
      if (allowed.contains(m.group().toLowerCase(Locale.ROOT))) continue;
      leaks.computeIfAbsent(screen, k -> new TreeSet<>()).add(where + ": " + plain.strip());
      return;
    }
  }

  private void walk(String screen, Component c) {
    if (!c.isVisible()) return;
    String kind = c.getClass().getSimpleName();
    if (c instanceof JLabel l) text(screen, kind, l.getText());
    if (c instanceof AbstractButton b) text(screen, kind, b.getText());
    if (c instanceof JTextComponent t && !t.isEditable()) text(screen, kind, t.getText());
    if (c instanceof JProgressBar p && p.isStringPainted()) text(screen, kind, p.getString());
    if (c instanceof JComponent j) {
      text(screen, kind + " tooltip", j.getToolTipText());
      border(screen, j.getBorder());
      var ctx = j.getAccessibleContext();
      if (ctx != null) {
        text(screen, kind + " accessible", ctx.getAccessibleName());
        text(screen, kind + " description", ctx.getAccessibleDescription());
      }
    }
    if (c instanceof JTabbedPane tabs)
      for (int i = 0; i < tabs.getTabCount(); i++) text(screen, "tab", tabs.getTitleAt(i));
    if (c instanceof JTable table) table(screen, table);
    if (c instanceof JComboBox<?> box) combo(screen, box);
    if (c instanceof JList<?> list) list(screen, list);
    if (c instanceof JMenu menu)
      for (var item : menu.getMenuComponents()) walk(screen, item);
    if (c instanceof Container container)
      for (Component child : container.getComponents()) walk(screen, child);
  }

  private void border(String screen, Border b) {
    if (b instanceof TitledBorder t) text(screen, "border", t.getTitle());
    if (b instanceof CompoundBorder cb) {
      border(screen, cb.getOutsideBorder());
      border(screen, cb.getInsideBorder());
    }
  }

  private void table(String screen, JTable table) {
    for (int c = 0; c < table.getColumnCount(); c++) {
      var header = table.getColumnModel().getColumn(c).getHeaderValue();
      var renderer = table.getTableHeader() == null ? null : table.getTableHeader().getDefaultRenderer();
      if (renderer != null) rendered(screen, "header", renderer.getTableCellRendererComponent(table, header, false, false, -1, c));
      else text(screen, "header", String.valueOf(header));
    }
    for (int r = 0; r < Math.min(table.getRowCount(), 25); r++)
      for (int c = 0; c < table.getColumnCount(); c++) {
        TableCellRenderer renderer = table.getCellRenderer(r, c);
        rendered(screen, "cell", table.prepareRenderer(renderer, r, c));
      }
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private void combo(String screen, JComboBox box) {
    ListCellRenderer renderer = box.getRenderer();
    JList list = new JList();
    for (int i = 0; i < box.getItemCount(); i++) {
      // Folder names come from the operating system (Desktop, This PC), not from the game.
      if (box.getItemAt(i) instanceof java.io.File) continue;
      rendered(screen, "combo", renderer.getListCellRendererComponent(list, box.getItemAt(i), i, false, false));
    }
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private void list(String screen, JList list) {
    ListCellRenderer renderer = list.getCellRenderer();
    var model = list.getModel();
    for (int i = 0; i < Math.min(model.getSize(), 25); i++) {
      // The names of the player's own files and folders are not text of the game.
      if (model.getElementAt(i) instanceof java.io.File) continue;
      rendered(screen, "list", renderer.getListCellRendererComponent(list, model.getElementAt(i), i, false, false));
    }
  }

  private void rendered(String screen, String where, Component c) {
    if (c instanceof JLabel l) text(screen, where, l.getText());
    else if (c instanceof AbstractButton b) text(screen, where, b.getText());
    else if (c instanceof JTextComponent t) text(screen, where, t.getText());
  }

  /** Every showing dialog, scanned and then closed so a modal call can return. */
  static List<JDialog> showingDialogs() {
    var result = new ArrayList<JDialog>();
    for (Window w : Window.getWindows())
      if (w instanceof JDialog d && d.isShowing()) result.add(d);
    return result;
  }

  /**
   * Runs an action that opens modal dialogs. Each dialog is scanned under the screen name, then
   * closed. Nested dialogs are handled in the order they appear.
   */
  void modal(String screen, Runnable action) {
    var seen = Collections.newSetFromMap(new IdentityHashMap<JDialog, Boolean>());
    var timer =
        new javax.swing.Timer(
            120,
            e -> {
              for (var d : showingDialogs()) {
                if (!seen.add(d)) continue;
                d.validate();
                scan(screen, d);
                d.dispose();
              }
            });
    timer.start();
    try {
      action.run();
    } finally {
      timer.stop();
    }
  }

  private static final Pattern HEBREW = Pattern.compile("[\\u0590-\\u05FF]");
  private final Map<String, Set<String>> layout = new TreeMap<>();

  Map<String, Set<String>> layout() {
    return layout;
  }

  /**
   * Records text that Swing truncates and Hebrew text laid out left to right. The board and the
   * global header are left to right on purpose, so their subtrees are skipped.
   */
  void layout(String screen, Component root) {
    if (!root.isShowing()) return;
    if (root instanceof BoardPanel || root instanceof GlobalHeader) return;
    String text = null;
    int align = SwingConstants.CENTER;
    if (root instanceof JLabel l) {
      text = l.getText();
      align = l.getHorizontalAlignment();
    } else if (root instanceof AbstractButton b && !(b instanceof JMenuItem)) {
      text = b.getText();
      align = b.getHorizontalAlignment();
    } else if (root instanceof JTextArea a) {
      text = a.getText();
      align = SwingConstants.LEADING;
    }
    if (text != null && !text.isBlank()) {
      boolean html = text.startsWith("<html");
      var size = root.getSize();
      var preferred = root.getPreferredSize();
      if (!html && root instanceof JComponent j && size.width > 0 && clipped(j, text))
        layout
            .computeIfAbsent(screen, k -> new TreeSet<>())
            .add("clipped at " + size.width + " px: " + text.strip());
      // Left to right is only visible when the text starts at the left: LEADING or LEFT.
      boolean startsLeft = align == SwingConstants.LEADING || align == SwingConstants.LEFT;
      boolean declaresRtl = html && text.contains("dir='rtl'");
      // A component sized to its text shows no alignment at all; only spare width reveals it.
      boolean slack = root instanceof JTextArea || size.width > preferred.width + 2;
      boolean hebrewText = HEBREW.matcher(text).find();
      boolean ltr = root.getComponentOrientation().isLeftToRight();
      if (Messages.isHebrew() && hebrewText && ltr && startsLeft && slack && !declaresRtl)
        layout
            .computeIfAbsent(screen, k -> new TreeSet<>())
            .add("left to right " + root.getClass().getSimpleName() + ": " + text.strip());
      // In English the mirror image: text that starts at the right edge of a wide component.
      if (!Messages.isHebrew() && !hebrewText && !ltr && startsLeft && slack)
        layout
            .computeIfAbsent(screen, k -> new TreeSet<>())
            .add("right to left " + root.getClass().getSimpleName() + ": " + text.strip());
    }
    if (root instanceof JTable table && table.getRowCount() > 0)
      for (int col = 0; col < table.getColumnCount(); col++) {
        var cell = table.prepareRenderer(table.getCellRenderer(0, col), 0, col);
        if (cell.getComponentOrientation().isLeftToRight() == Messages.isHebrew())
          layout
              .computeIfAbsent(screen, k -> new TreeSet<>())
              .add("table cell against the language direction, column " + table.getColumnName(col));
      }
    if (root instanceof Container c) for (var child : c.getComponents()) layout(screen, child);
  }

  /** Lays the text out the way Swing paints it and reports whether it would end in an ellipsis. */
  private static boolean clipped(JComponent c, String text) {
    if (c instanceof JTextArea) return false;
    var insets = c.getInsets();
    var view = new Rectangle(insets.left, insets.top,
        c.getWidth() - insets.left - insets.right, c.getHeight() - insets.top - insets.bottom);
    Icon icon = null;
    int va = SwingConstants.CENTER, ha = SwingConstants.CENTER, vt = SwingConstants.CENTER,
        ht = SwingConstants.TRAILING, gap = 4;
    if (c instanceof JLabel l) {
      icon = l.getIcon();
      va = l.getVerticalAlignment();
      ha = l.getHorizontalAlignment();
      vt = l.getVerticalTextPosition();
      ht = l.getHorizontalTextPosition();
      gap = l.getIconTextGap();
    } else if (c instanceof AbstractButton b) {
      icon = b.getIcon();
      va = b.getVerticalAlignment();
      ha = b.getHorizontalAlignment();
      vt = b.getVerticalTextPosition();
      ht = b.getHorizontalTextPosition();
      gap = b.getIconTextGap();
    }
    String shown =
        SwingUtilities.layoutCompoundLabel(
            c, c.getFontMetrics(c.getFont()), text, icon, va, ha, vt, ht,
            view, new Rectangle(), new Rectangle(), gap);
    return !shown.equals(text);
  }

  String layoutReport() {
    var out = new StringBuilder();
    layout.forEach(
        (screen, items) -> {
          out.append("\n== ").append(screen).append('\n');
          for (var i : items) out.append("   ").append(i.replace('\n', ' ')).append('\n');
        });
    return out.toString();
  }

  String report() {
    var out = new StringBuilder();
    leaks.forEach(
        (screen, items) -> {
          out.append("\n== ").append(screen).append('\n');
          for (var i : items) out.append("   ").append(i.replace('\n', ' ')).append('\n');
        });
    return out.toString();
  }
}
