package model;

import java.util.*;

/** Checks the whole question bank: which topics and levels are thin, which questions need work, and one score. */
public final class QuestionHealth {
    /** Two questions, so that a topic does not repeat the same one at once. */
    public static final int ENOUGH = 2;
    private static final double GIVEAWAY_RATIO = 1.4;
    private static final int GIVEAWAY_GAP = 10;

    /** The six topics of the course. A category belongs to the first topic with a word that starts like one of its words. */
    public enum Topic {
        METHODS("Development methods", "process", "scrum", "agile", "cycle", "method", "waterfall"),
        REQUIREMENTS("Requirements", "requirement"),
        REVIEWS("Reviews", "review", "inspection", "walkthrough"),
        TESTING("Testing", "test", "quality"),
        MAINTENANCE("Maintenance", "maintenance", "refactor"),
        ARCHITECTURE("Architecture and design", "architect", "design", "pattern", "uml");

        private final String label;
        private final List<String> words;

        Topic(String label, String... words) {
            this.label = label;
            this.words = List.of(words);
        }

        public String label() { return label; }

        public static Optional<Topic> of(String category) {
            var parts = category.toLowerCase(Locale.ROOT).split("[^\\p{L}]+");
            return Arrays.stream(values()).filter(topic -> Arrays.stream(parts)
                    .anyMatch(part -> topic.words.stream().anyMatch(part::startsWith))).findFirst();
        }
    }

    /** In the order in which the problems are listed. */
    public enum Kind { MISSING, GIVEAWAY, UNKNOWN_TOPIC, NO_HEBREW, SINGLE }

    /** A gap has a topic and a level; any other problem has a question. */
    public record Problem(Kind kind, Topic topic, Difficulty difficulty, Question question) {}

    private record Cell(Topic topic, Difficulty difficulty) {}

    private final Map<Cell, List<Question>> map = new HashMap<>();
    private final List<Problem> problems = new ArrayList<>();
    private final int total, toFix, score;

    private QuestionHealth(List<Question> bank) {
        total = bank.size();
        var broken = new HashSet<String>();
        for (Question question : bank) {
            var topic = Topic.of(question.category());
            topic.ifPresent(found -> map.computeIfAbsent(new Cell(found, question.difficulty()),
                    cell -> new ArrayList<>()).add(question));
            var kinds = new ArrayList<Kind>();
            if (givesAway(question)) kinds.add(Kind.GIVEAWAY);
            if (topic.isEmpty()) kinds.add(Kind.UNKNOWN_TOPIC);
            if (question.hebrew() == null) kinds.add(Kind.NO_HEBREW);
            for (Kind kind : kinds) problems.add(new Problem(kind, topic.orElse(null), question.difficulty(), question));
            if (!kinds.isEmpty()) broken.add(question.id());
        }
        toFix = broken.size();
        int covered = 0, needed = 0;
        for (Topic topic : Topic.values()) {
            for (Difficulty level : Difficulty.questionLevels()) {
                int count = questions(topic, level).size();
                covered += Math.min(count, ENOUGH);
                needed += ENOUGH;
                if (count < ENOUGH) problems.add(new Problem(count == 0 ? Kind.MISSING : Kind.SINGLE, topic, level, null));
            }
        }
        problems.sort(Comparator.comparing(Problem::kind));
        // Half for the topics and levels, half for the questions. Rounded down: only a bank without problems has 100.
        score = total == 0 ? 0 : (int) (50L * (covered * (long) total + (total - toFix) * (long) needed) / (needed * (long) total));
    }

    public static QuestionHealth of(List<Question> bank) { return new QuestionHealth(bank); }

    /** From 0 to 100. */
    public int score() { return score; }
    public int total() { return total; }
    public int questionsToFix() { return toFix; }
    public List<Problem> problems() { return List.copyOf(problems); }

    /** Topics and levels with fewer than two questions. */
    public int gaps() { return (int) problems.stream().filter(problem -> problem.question() == null).count(); }

    public List<Question> questions(Topic topic, Difficulty difficulty) {
        return List.copyOf(map.getOrDefault(new Cell(topic, difficulty), List.of()));
    }

    /** The correct answer is so much longer than the others that a player can guess it without reading. */
    private static boolean givesAway(Question question) {
        return standsOut(question.choices(), question.correctIndex())
                || question.hebrew() != null && standsOut(question.hebrew().choices(), question.correctIndex());
    }

    private static boolean standsOut(List<String> answers, int correct) {
        int length = answers.get(correct).length(), longest = 0;
        for (int i = 0; i < answers.size(); i++) if (i != correct) longest = Math.max(longest, answers.get(i).length());
        return length > longest * GIVEAWAY_RATIO && length - longest >= GIVEAWAY_GAP;
    }
}
