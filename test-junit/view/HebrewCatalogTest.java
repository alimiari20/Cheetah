package view;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Stream;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;

/**
 * Static and behavioral localization checks: every English literal handed to a translating call
 * has Hebrew, the catalog is well formed, questions without Hebrew are announced and laid out
 * left to right, and the language choice survives a restart.
 */
class HebrewCatalogTest {
  /** Calls whose literal argument is shown to the player through Messages. */
  private static final Pattern SINK =
      Pattern.compile(
          "(?:Messages\\.get|Theme\\.button|Theme\\.label|UiKit\\.title|UiKit\\.sub|UiKit\\.goldLabel"
              + "|MenuStyle\\.button|MenuStyle\\.label|new DeluxeButton|centered|showInfo|showSurprise)\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*([,)+])"
              + "|(?:Messages\\.set\\([^,()]+,|Dialogs\\.(?:show\\w+|choose)\\([^()\"]*,)\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*([,)+])");

  private static final Pattern ENGLISH = Pattern.compile("[A-Za-z]{2,}");
  private boolean wasHebrew;

  @BeforeEach
  void hebrew() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          wasHebrew = Messages.isHebrew();
          Messages.apply(true);
        });
  }

  @AfterEach
  void restore() throws Exception {
    SwingUtilities.invokeAndWait(() -> Messages.apply(wasHebrew));
  }

  record Literal(String file, int line, String text) {}

  static List<Literal> literals() throws IOException {
    var result = new ArrayList<Literal>();
    try (Stream<Path> files =
        Stream.concat(Files.list(Path.of("src/view")), Files.list(Path.of("src/controller")))) {
      for (Path f : (Iterable<Path>) files.sorted()::iterator) {
        if (!f.toString().endsWith(".java") || f.endsWith("HebrewMessages.java")) continue;
        // Whole file, so a literal formatted onto the line after its call is still found.
        String source = Files.readString(f);
        var m = SINK.matcher(source);
        while (m.find()) {
          String text = m.group(1) != null ? m.group(1) : m.group(3);
          String next = m.group(1) != null ? m.group(2) : m.group(4);
          // A literal followed by + is only part of a message; templates cover those at run time.
          if (next.equals("+") || !ENGLISH.matcher(text).find()) continue;
          int line = (int) source.substring(0, m.start()).chars().filter(c -> c == '\n').count() + 1;
          result.add(new Literal(f.getFileName().toString(), line, unescape(text)));
        }
      }
    }
    return result;
  }

  private static String unescape(String s) {
    return s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
  }

  @Test
  void everyTranslatedLiteralHasHebrew() throws Exception {
    var found = literals();
    assertTrue(found.size() > 250, "the scan found only " + found.size() + " literals");
    var missing = new ArrayList<String>();
    for (var l : found)
      if (Messages.get(l.text()).equals(l.text()))
        missing.add(l.file() + ":" + l.line() + "  " + l.text().replace('\n', ' '));
    assertTrue(missing.isEmpty(), missing.size() + " untranslated:\n" + String.join("\n", missing));
  }

  @Test
  void catalogKeysAreUniqueAndEveryValueIsHebrew() {
    var keys = new HashMap<String, Integer>();
    var bundle = new HebrewMessages();
    for (Object[] pair : bundle.getContents()) keys.merge((String) pair[0], 1, Integer::sum);
    var duplicates = keys.entrySet().stream().filter(e -> e.getValue() > 1).map(Map.Entry::getKey).toList();
    assertTrue(duplicates.isEmpty(), "duplicate catalog keys: " + duplicates);
    var hebrew = Pattern.compile("[\\u0590-\\u05FF]");
    var english = new ArrayList<String>();
    for (Object[] pair : bundle.getContents()) {
      String key = (String) pair[0], value = (String) pair[1];
      // Values that only repeat symbols, numbers or acronyms (for example UML) are intended.
      if (!hebrew.matcher(value).find() && ENGLISH.matcher(value).find() && !value.equals("UML"))
        english.add(key + " => " + value);
    }
    assertTrue(english.isEmpty(), "catalog values without Hebrew:\n" + String.join("\n", english));
  }

  @Test
  void templatesTranslateTheirNestedArguments() {
    // {0t} slots translate their argument; a raw English reason inside a Hebrew sentence is a leak.
    String failure =
        Messages.get(
            "Could not save local history: The history file could not be written. Try again later.");
    assertFalse(ENGLISH.matcher(failure).find(), failure);
    String heading = Messages.get("Maintenance  •  EASY QUESTION");
    assertFalse(ENGLISH.matcher(heading).find(), heading);
  }

  @Test
  void bundledQuestionsAllHaveHebrewAndCategoriesAreTranslated() {
    var questions = new QuestionBank(new Random(1)).all();
    assertFalse(questions.isEmpty());
    for (var q : questions) {
      assertNotNull(q.hebrew(), "no Hebrew for " + q.id());
      assertEquals(4, q.answers(true).size());
      assertNotEquals(q.text(), q.prompt(true), q.id());
      String category = Messages.get(q.category());
      assertTrue(
          !ENGLISH.matcher(category).find() || category.equals("UML"),
          "category not translated: " + q.category());
    }
  }

  @Test
  void aQuestionWithoutHebrewIsAnnouncedAndKeepsItsDirection() throws Exception {
    var english =
        new Question(
            "imported-1",
            Difficulty.EASY,
            "Testing",
            "What does TDD stand for?",
            List.of("Test-driven development", "Type design", "Total defects", "None"),
            0,
            "Tests are written first.",
            null);
    var bilingual = new QuestionBank(new Random(1)).all().get(0);
    SwingUtilities.invokeAndWait(
        () -> {
          assertFalse(QuestionDialog.translated(english));
          assertTrue(QuestionDialog.translated(bilingual));
          assertEquals(
              java.awt.ComponentOrientation.LEFT_TO_RIGHT, QuestionDialog.contentOrientation(english));
          assertEquals(
              java.awt.ComponentOrientation.RIGHT_TO_LEFT,
              QuestionDialog.contentOrientation(bilingual));
          String notice = Messages.get(QuestionDialog.NO_TRANSLATION);
          assertNotEquals(QuestionDialog.NO_TRANSLATION, notice);
          Messages.apply(false);
          assertTrue(QuestionDialog.translated(english), "English mode needs no notice");
          Messages.apply(true);
        });
  }

  @Test
  void theUntranslatedNoticeAppearsInTheRealDialog() throws Exception {
    Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
    var english =
        new Question(
            "imported-2",
            Difficulty.EASY,
            "Imported",
            "Which document lists the requirements?",
            List.of("SRS", "UML", "README", "Changelog"),
            0,
            "The SRS.",
            null);
    var shown = new ArrayList<String>();
    var orientation = new ArrayList<java.awt.ComponentOrientation>();
    SwingUtilities.invokeAndWait(
        () -> {
          var frame = new GameFrame();
          try {
            javax.swing.Timer timer =
                new javax.swing.Timer(
                    120,
                    e -> {
                      for (var d : HebrewAudit.showingDialogs()) {
                        collect(d, shown, orientation);
                        d.dispose();
                      }
                    });
            timer.start();
            try {
              QuestionDialog.askTeam(frame, english, (i, saved, failed) -> saved.run());
            } finally {
              timer.stop();
            }
          } finally {
            frame.dispose();
          }
        });
    assertTrue(
        shown.contains(Messages.get(QuestionDialog.NO_TRANSLATION)), "notice missing: " + shown);
    assertTrue(shown.contains("Which document lists the requirements?"), shown.toString());
    assertTrue(
        orientation.contains(java.awt.ComponentOrientation.LEFT_TO_RIGHT),
        "the English prompt must render left to right");
  }

  @Test
  void bothReplaysAnnounceAQuestionWithoutHebrew() throws Exception {
    Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
    var english =
        new Question(
            "imported-3",
            Difficulty.EASY,
            "Imported",
            "Which document lists the requirements?",
            List.of("SRS", "UML", "README", "Changelog"),
            0,
            "The SRS.",
            null);
    var finished = RegularFixtures.finished(List.of("Maya", "Noa"), english);
    var seen = new ArrayList<String>();
    SwingUtilities.invokeAndWait(
        () -> {
          var page = new ReplayPage(() -> {});
          page.open(finished.replay());
          var next = HebrewScreenAuditTest.findButton(page, Messages.get("NEXT EVENT"));
          var details = (JTextArea) field(page, "details");
          for (int i = 0; i < finished.replay().frames().size(); i++) {
            seen.add(details.getText());
            if (next.isEnabled()) next.doClick(0);
          }
        });
    String notice = Messages.get(QuestionDialog.NO_TRANSLATION);
    assertTrue(
        seen.stream().anyMatch(t -> t.contains(notice) && t.contains("Which document")),
        "regular replay: " + seen);
    // Ludo 13: a recorded match whose bank has no Hebrew; the replay names the gap at a question.
    var englishOnly =
        new QuestionBank(new Random(1)).all().stream().map(Question::primaryOnly).toList();
    var frames =
        TeamFrames.play(
            31, List.of("Maya", "Noa", "Omar", "Lina"), new QuestionBank(new Random(2), englishOnly));
    int question = -1;
    for (int i = 0; i < frames.size() && question < 0; i++)
      if (frames.get(i).containsKey("qid")) question = i;
    assertTrue(question >= 0, "no question in the recording");
    assertFalse(frames.get(question).containsKey("he"));
    var shown = new ArrayList<String>();
    int at = question;
    SwingUtilities.invokeAndWait(
        () -> {
          var owner = new GameFrame();
          owner.setSize(1100, 800);
          try {
            var timer =
                new javax.swing.Timer(
                    150,
                    e -> {
                      for (var d : HebrewAudit.showingDialogs()) {
                        var slider = HebrewScreenAuditTest.find(d, JSlider.class);
                        slider.setValue(at);
                        collect(d, shown, new ArrayList<>());
                        d.dispose();
                      }
                    });
            timer.start();
            try {
              TeamHistory.replay(owner, frames);
            } finally {
              timer.stop();
            }
          } finally {
            owner.dispose();
          }
        });
    assertTrue(
        shown.stream().anyMatch(t -> t.contains(notice)), "Ludo 13 replay: " + shown);
  }

  /** Both CSV exports open a save chooser: its main button must say Save, in either language. */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void theSaveChooserOffersSaveNotOpen(boolean hebrew) throws Exception {
    Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless());
    var buttons = new ArrayList<String>();
    var labels = new ArrayList<String>();
    SwingUtilities.invokeAndWait(
        () -> {
          Messages.apply(hebrew);
          var owner = new GameFrame();
          try {
            var chooser = Dialogs.fileChooser();
            javax.swing.Timer timer =
                new javax.swing.Timer(
                    120,
                    e -> {
                      for (var d : HebrewAudit.showingDialogs()) {
                        texts(d, buttons, labels);
                        d.dispose();
                      }
                    });
            timer.start();
            try {
              chooser.showSaveDialog(owner);
            } finally {
              timer.stop();
            }
          } finally {
            owner.dispose();
            Messages.apply(true);
          }
        });
    Messages.apply(hebrew);
    try {
      assertTrue(buttons.contains(Messages.get("Save")), "buttons " + buttons);
      assertFalse(buttons.contains(Messages.get("Open")), "buttons " + buttons);
      assertTrue(labels.contains(Messages.get("Save In:")), "labels " + labels);
    } finally {
      Messages.apply(true);
    }
  }

  private static void texts(java.awt.Container root, List<String> buttons, List<String> labels) {
    for (var c : root.getComponents()) {
      if (c instanceof JButton b && b.getText() != null && !b.getText().isEmpty()) buttons.add(b.getText());
      if (c instanceof JLabel l && l.getText() != null) labels.add(l.getText());
      if (c instanceof java.awt.Container k) texts(k, buttons, labels);
    }
  }

  private static Object field(Object owner, String name) {
    try {
      var f = owner.getClass().getDeclaredField(name);
      f.setAccessible(true);
      return f.get(owner);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private static void collect(
      java.awt.Container root, List<String> texts, List<java.awt.ComponentOrientation> prompts) {
    for (var c : root.getComponents()) {
      if (c instanceof JLabel l && l.isVisible()) texts.add(l.getText());
      if (c instanceof JTextArea a) {
        texts.add(a.getText());
        if (a.getText().startsWith("Which document")) prompts.add(a.getComponentOrientation());
      }
      if (c instanceof java.awt.Container k) collect(k, texts, prompts);
    }
  }

  @Test
  void theLanguageChoiceSurvivesARestart() throws Exception {
    var preferences = Theme.preferences();
    String before = preferences.get("language", null);
    try {
      SwingUtilities.invokeAndWait(
          () -> {
            try {
              Messages.select(true);
            } catch (Exception e) {
              throw new AssertionError(e);
            }
          });
      assertEquals("he", Theme.preferences().get("language", null));
      SwingUtilities.invokeAndWait(
          () -> {
            Messages.apply(false);
            Messages.install(); // what startup does
            assertTrue(Messages.isHebrew());
            try {
              Messages.select(false);
            } catch (Exception e) {
              throw new AssertionError(e);
            }
            Messages.install();
            assertFalse(Messages.isHebrew());
          });
    } finally {
      if (before == null) preferences.remove("language");
      else preferences.put("language", before);
      preferences.flush();
    }
  }
}
