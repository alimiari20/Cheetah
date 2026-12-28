package model;

import java.io.IOException;
import java.util.*;
import model.QuestionHealth.Topic;

/**
 * Builds questions out of study material and chooses the best of them. Every word comes from the material; the
 * offline AI only compares meanings, so that a second answer that could also be right is never offered.
 */
public final class QuestionGenerator {
    /** Two meanings that are closer than this may describe the same thing. */
    static final double TOO_CLOSE = .60, SAME_WORDS = .34;
    private static final double GIVEAWAY_RATIO = 1.35;

    /** One question for the administrator to judge, and the term it was made from. */
    public record Suggestion(Question question, StudyTerm source) {}
    /** {@code textOnly}: the AI is not available on this computer, so only words were compared. */
    public record Result(List<Suggestion> suggestions, boolean textOnly) {}

    @FunctionalInterface
    interface Similarity { double of(String a, String b) throws IOException; }

    private enum Style {
        TERM(Difficulty.EASY), MEANING(Difficulty.MEDIUM), PAIR(Difficulty.HARD);
        final Difficulty level;
        Style(Difficulty level) { this.level = level; }
    }
    private record Candidate(Suggestion suggestion, Topic topic, double closeness) {}

    private final Similarity similarity;
    private final Random random;
    private boolean textOnly;

    public QuestionGenerator(QuestionAnalysis analysis, Random random) { this(analysis::similarity, random); }

    QuestionGenerator(Similarity similarity, Random random) {
        this.similarity = similarity;
        this.random = random;
    }

    /** At most {@code limit} questions, those for the thinnest topics and levels first; none whose text is in {@code seen}. */
    public Result suggest(List<StudyTerm> terms, List<Question> bank, Set<String> seen, int limit) {
        textOnly = false;
        var candidates = new ArrayList<Candidate>();
        for (StudyTerm term : terms) for (Style style : Style.values()) {
            var made = make(style, term, terms);
            if (made != null && !seen.contains(made.suggestion().question().text()) && !asked(made, style, bank)) candidates.add(made);
        }
        // A wrong pair can be nearly right, and words alone do not show that.
        if (textOnly) candidates.removeIf(made -> made.suggestion().question().difficulty() == Style.PAIR.level);
        var health = QuestionHealth.of(bank);
        var chosen = new ArrayList<Suggestion>();
        var inCell = new HashMap<String, Integer>();
        var ofTerm = new HashMap<StudyTerm, Integer>();
        while (chosen.size() < limit && !candidates.isEmpty()) {
            var best = Collections.min(candidates, Comparator
                    .comparingInt((Candidate c) -> ofTerm.getOrDefault(c.suggestion().source(), 0))
                    .thenComparingInt(c -> health.questions(c.topic(), c.suggestion().question().difficulty()).size()
                            + inCell.getOrDefault(cell(c), 0))
                    .thenComparingDouble(c -> -c.closeness()));
            candidates.remove(best);
            var question = best.suggestion().question();
            if (chosen.stream().anyMatch(other -> alike(question.text(), other.question().text(), QuestionAnalysis.DUPLICATE_THRESHOLD))) continue;
            chosen.add(best.suggestion());
            inCell.merge(cell(best), 1, Integer::sum);
            ofTerm.merge(best.suggestion().source(), 1, Integer::sum);
        }
        return new Result(List.copyOf(chosen), textOnly);
    }

    private static String cell(Candidate c) { return c.topic() + " " + c.suggestion().question().difficulty(); }

    /** The bank already asks this: the same answer to the same kind of question, or almost the same text. */
    private boolean asked(Candidate made, Style style, List<Question> bank) {
        var question = made.suggestion().question();
        var term = made.suggestion().source();
        return bank.stream().anyMatch(old -> alike(question.text(), old.text(), QuestionAnalysis.DUPLICATE_THRESHOLD)
                || style == Style.TERM && !Collections.disjoint(words(old.choices().get(old.correctIndex())), words(term.name()))
                    && words(term.name()).containsAll(words(old.choices().get(old.correctIndex())))
                || style != Style.PAIR && alike(term.name() + ": " + term.meaning(),
                    old.text() + " " + old.choices().get(old.correctIndex()), .80));
    }

    private Candidate make(Style style, StudyTerm term, List<StudyTerm> terms) {
        var others = wrong(style, term, terms);
        if (others == null) return null;
        var options = new ArrayList<List<String>>();                        // the right one first, English and Hebrew together
        String text, hebrew;
        var all = new ArrayList<StudyTerm>(List.of(term));
        all.addAll(others);
        switch (style) {
            case TERM -> {
                for (var one : all) options.add(List.of(one.name(), one.hebrewName()));
                text = "Which term means: \"" + term.meaning() + "\"?";
                hebrew = "איזה מונח מתאים לתיאור: \"" + term.hebrewMeaning() + "\"?";
            }
            case MEANING -> {
                for (var one : all) options.add(List.of(one.meaning(), one.hebrewMeaning()));
                text = "What does the term \"" + term.name() + "\" mean?";
                hebrew = "מה פירוש המונח \"" + term.hebrewName() + "\"?";
            }
            default -> {
                options.add(List.of(pair(term.name(), term.meaning()), pair(term.hebrewName(), term.hebrewMeaning())));
                for (int i = 0; i < 3; i++) {
                    var name = others.get(i);
                    var meaning = others.get((i + 1) % 3);
                    options.add(List.of(pair(name.name(), meaning.meaning()), pair(name.hebrewName(), meaning.hebrewMeaning())));
                }
                var sorted = all.stream().sorted(Comparator.comparing(StudyTerm::name)).toList();
                text = "Only one of these terms has its right meaning: "
                        + String.join(", ", sorted.stream().map(StudyTerm::name).toList()) + ". Which one?";
                hebrew = "רק לאחד מהמונחים האלה מוצמד הפירוש הנכון: "
                        + String.join(", ", sorted.stream().map(StudyTerm::hebrewName).toList()) + ". לאיזה?";
            }
        }
        var right = options.get(0);
        Collections.shuffle(options, random);
        int correct = options.indexOf(right);
        var translation = term.translated() ? new QuestionTranslation(hebrew, options.stream().map(o -> o.get(1)).toList(),
                term.hebrewName() + ": " + term.hebrewMeaning() + ".") : null;
        var question = new Question("q-made-" + UUID.randomUUID(), style.level, term.topic(), text,
                options.stream().map(o -> o.get(0)).toList(), correct, term.name() + ": " + term.meaning() + ".", translation);
        double closeness = others.stream().mapToDouble(other -> similar(term.meaning(), other.meaning())).average().orElse(0);
        return new Candidate(new Suggestion(question, term), Topic.of(term.topic()).orElseThrow(), closeness);
    }

    private static String pair(String name, String meaning) { return name + " – " + meaning; }

    /** Three terms for the wrong answers, or null: from the same topic first, close to the right one but never as right. */
    private List<StudyTerm> wrong(Style style, StudyTerm term, List<StudyTerm> terms) {
        var clue = shared(term.name(), term.meaning());
        clue.addAll(shared(term.hebrewName(), term.hebrewMeaning()));
        if (style == Style.PAIR && !clue.isEmpty()) return null;
        var topic = Topic.of(term.topic());
        var ranked = terms.stream().filter(other -> !other.equals(term) && (!term.translated() || other.translated()))
                .filter(other -> !confusing(term, other))
                .filter(other -> style == Style.TERM ? mentions(other.name() + " " + other.hebrewName(), clue)
                        : mentions(other.meaning() + " " + other.hebrewMeaning(), clue))
                .filter(other -> style == Style.TERM || balanced(term.meaning(), other.meaning())
                        && balanced(term.hebrewMeaning(), other.hebrewMeaning()))
                .sorted(Comparator.comparing((StudyTerm other) -> !Topic.of(other.topic()).equals(topic))
                        .thenComparingDouble(other -> -similar(term.meaning(), other.meaning()))).toList();
        var chosen = new ArrayList<StudyTerm>();
        for (var other : ranked) {
            if (chosen.stream().noneMatch(one -> confusing(one, other))) chosen.add(other);
            if (chosen.size() == 3) return chosen;
        }
        return null;
    }

    /** One of the two could be a right answer for the other. */
    private boolean confusing(StudyTerm a, StudyTerm b) {
        var first = words(a.name());
        var second = words(b.name());
        return first.containsAll(second) || second.containsAll(first) || a.translated() && a.hebrewName().equals(b.hebrewName())
                || alike(a.meaning(), b.meaning(), TOO_CLOSE)
                || alike(a.name(), b.meaning(), TOO_CLOSE) || alike(b.name(), a.meaning(), TOO_CLOSE);
    }

    /** A right answer that is the longest by far, or the shortest by far, could be guessed. */
    private static boolean balanced(String right, String wrong) {
        return right.length() <= wrong.length() * GIVEAWAY_RATIO + 4 && wrong.length() <= right.length() * GIVEAWAY_RATIO + 4;
    }

    private boolean alike(String a, String b, double limit) {
        return common(a, b) > (limit == TOO_CLOSE ? SAME_WORDS : .75) || similar(a, b) > limit;
    }

    private double similar(String a, String b) {
        if (!textOnly) {
            try {
                return similarity.of(a, b);
            } catch (IOException unavailable) {
                textOnly = true;
            }
        }
        return common(a, b);
    }

    /** The part of the words that both texts have. */
    private static double common(String a, String b) {
        var first = words(a);
        var second = words(b);
        if (first.isEmpty() || second.isEmpty()) return 0;
        long both = first.stream().filter(word -> second.stream().anyMatch(other -> related(word, other))).count();
        return (double) both / (first.size() + second.size() - both);
    }

    private static List<String> shared(String name, String meaning) {
        var meaningWords = words(meaning);
        return new ArrayList<>(words(name).stream().filter(word -> meaningWords.stream().anyMatch(other -> related(word, other))).toList());
    }

    private static boolean mentions(String text, List<String> clue) {
        var inText = words(text);
        return clue.stream().allMatch(word -> inText.stream().anyMatch(other -> related(word, other)));
    }

    private static final Set<String> SMALL = Set.of("that", "this", "with", "from", "into", "when", "which", "what", "does",
            "mean", "term", "have", "they", "their", "were", "been", "before", "after", "only", "more", "than", "each", "every",
            "של", "את", "על", "עם", "לא", "כל", "או", "אחרי", "לפני", "כדי", "בלי", "ללא", "בין", "הוא", "היא");

    private static Set<String> words(String text) {
        var words = new LinkedHashSet<String>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
            if (word.length() > 2 && !SMALL.contains(word)) words.add(word);
        return words;
    }

    /** The same word in another form: test and testing, בדיקה and הבדיקות. */
    private static boolean related(String a, String b) {
        return a.equals(b) || sameStart(a, b) || sameStart(root(a), root(b)) || sameStart(a, root(b)) || sameStart(root(a), b);
    }

    private static boolean sameStart(String first, String second) {
        int least = Math.min(first.length(), second.length()), same = 0;
        while (same < least && first.charAt(same) == second.charAt(same)) same++;
        return same >= Math.max(4, least - 1);
    }

    private static String root(String word) {
        return word.length() > 4 && "ובלמהכש".indexOf(word.charAt(0)) >= 0 ? word.substring(1) : word;
    }
}
