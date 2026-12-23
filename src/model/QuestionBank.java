package model;

import java.io.IOException;
import java.util.*;

/** Question rotation: every question is used once per difficulty before repeating. */
public final class QuestionBank {
    private final Map<Difficulty, List<Question>> bank = new EnumMap<>(Difficulty.class);
    private final Map<Difficulty, List<Question>> remaining = new EnumMap<>(Difficulty.class);
    private final Random random;
    private final Random choiceRandom;
    /** The four answers in the order they are stored; {@code Presentation.order} starts from it. */
    private static final List<Integer> STORED_ANSWER_ORDER = List.of(0, 1, 2, 3);

    public QuestionBank(Random random) {
        this(random, bundledQuestions());
    }

    /** Alternative bank from the editable local question repository. */
    public QuestionBank(Random random, List<Question> questions) {
        this(random, questions, null);
    }

    /** Gameplay bank with an independent random source for choice order. */
    public QuestionBank(Random random, List<Question> questions, Random choiceRandom) {
        this.random = Objects.requireNonNull(random);
        this.choiceRandom = choiceRandom;
        for (Difficulty d : Difficulty.questionLevels()) bank.put(d, new ArrayList<>());
        for (Question question : questions) bank.get(question.difficulty()).add(question);
        for (Difficulty d : Difficulty.questionLevels()) {
            if (bank.get(d).isEmpty()) throw new IllegalStateException("Missing questions for " + d);
            remaining.put(d, new ArrayList<>(bank.get(d)));
        }
    }

    public List<Question> all() {
        List<Question> result = new ArrayList<>();
        for (Difficulty difficulty : Difficulty.questionLevels()) result.addAll(bank.get(difficulty));
        return List.copyOf(result);
    }

    public Question next(Difficulty difficulty) {
        List<Question> available = remaining.get(difficulty);
        if (available.isEmpty()) available.addAll(bank.get(difficulty));
        return available.remove(random.nextInt(available.size()));
    }
    public Presentation nextForPlay(Difficulty difficulty) {
        Question original = next(difficulty);
        if (choiceRandom == null) return new Presentation(original, original, STORED_ANSWER_ORDER);

        var order = new ArrayList<>(STORED_ANSWER_ORDER);
        Collections.shuffle(order, choiceRandom);
        return new Presentation(original, reorderedChoices(original, order), order);
    }

    /**
     * Copy of {@code original} whose English and Hebrew choices follow {@code order}
     * (display position -> original index), with the correct index moved to match.
     */
    private static Question reorderedChoices(Question original, List<Integer> order) {
        return new Question(original.id(), original.difficulty(), original.category(),
                original.text(), order.stream().map(original.choices()::get).toList(),
                order.indexOf(original.correctIndex()), original.explanation(),
                original.hebrew() == null ? null : original.hebrew().inOrder(order));
    }

    /** The displayed choice indices, in order, refer back to the original question. */
    public record Presentation(Question original, Question displayed, List<Integer> order) {
        public Presentation {
            order = List.copyOf(order);
        }

        public int displayIndex(int originalIndex) {
            return order.indexOf(originalIndex);
        }
    }

    public void checkpoint(Properties fields) {
        remaining.forEach((level,available) -> {
            String key="remaining."+level.name()+".";
            fields.setProperty(key+"count",Integer.toString(available.size()));
            for (int i=0;i<available.size();i++) fields.setProperty(key+i,available.get(i).id());
        });
    }

    void restoreRotation(Properties fields, Difficulty level) {
        String key="remaining."+level.name()+".";
        int count=Integer.parseInt(fields.getProperty(key+"count","0"));
        if(count<0||count>100000) throw new IllegalArgumentException("Invalid question count");
        Set<String> ids=new HashSet<>();
        for(int i=0;i<count;i++) ids.add(fields.getProperty(key+i));
        var available=remaining.get(level);
        available.clear();
        for(Question question:bank.get(level)) if(ids.contains(question.id())) available.add(question);
    }

    public int total() { return bank.values().stream().mapToInt(List::size).sum(); }

    private static List<Question> bundledQuestions() {
        try {
            return QuestionRepository.readBundledWorkbook();
        } catch (IOException workbook) {
            throw new IllegalStateException("No valid question bank is available.", workbook);
        }
    }
}
