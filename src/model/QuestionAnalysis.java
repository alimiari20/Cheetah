package model;

import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Compares actual question prompts. The engine is initialized only for semantic work. */
public final class QuestionAnalysis {
    public static final double DUPLICATE_THRESHOLD = .83;
    private static final Pattern COMPOUND = Pattern.compile("\\b\\p{L}{2,}(?:[-–]\\p{L}{2,}){1,5}\\b");
    private static final Pattern NEGATION = Pattern.compile(
            "(?iu)(?<![\\p{L}])(?:not|never|without|avoid|non[-–]|cannot|לא|בלי|אינו|אינה)(?![\\p{L}])");
    public record Match(Question existing,double score,boolean exact) {}
    public record DuplicateCheck(Optional<Match> match, boolean textOnly) {}
    public record DifficultySuggestion(Difficulty difficulty,boolean closeChoices) {}
    private static final List<List<String>> RUBRIC=List.of(
            List.of("What does this term mean? Recall the definition.",
                    "What is the purpose of this component? Identify its basic function.",
                    "Which term names the concept described here?",
                    "Recall a known fact or identify a standard example."),
            List.of("Compare the two concepts and explain how they differ.",
                    "Given a simple example, apply the appropriate concept to this situation.",
                    "Interpret this scenario and choose the appropriate method.",
                    "Explain why the expected result occurs when the rule is applied."),
            List.of("Analyze competing constraints and trade-offs and justify the best solution.",
                    "Diagnose a failure from conflicting evidence and select a fix that preserves the invariants.",
                    "Reason through multiple interacting steps to predict the result and explain it.",
                    "Evaluate alternative designs under several constraints and explain the consequences."));
    @FunctionalInterface
    interface Encoder { float[] embed(String prompt) throws Exception; }

    private final Encoder encoder;
    private QuestionEmbeddings embeddings;

    public QuestionAnalysis() {
        encoder = prompt -> {
            if (embeddings == null) embeddings = new QuestionEmbeddings();
            return embeddings.embed(prompt);
        };
    }

    QuestionAnalysis(Encoder encoder) { this.encoder = Objects.requireNonNull(encoder); }

    private boolean textOnly;
    private final Map<String,float[]> cache = new LinkedHashMap<>(128,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,float[]> entry) { return size()>512; }
    };

    /** Keep the comparison and its availability status together across concurrent editor requests. */
    public synchronized DuplicateCheck checkDuplicate(Question draft, List<Question> bank) throws IOException {
        return new DuplicateCheck(duplicate(draft, bank), textOnly);
    }

    public synchronized Optional<Match> duplicate(Question draft,List<Question> bank) throws IOException {
        textOnly = false;
        String normalized = normalize(draft.text());
        List<Question> candidates=bank.stream().filter(q->!q.id().equals(draft.id())).toList();
        for (Question q:candidates) {
            if (normalize(q.text()).equals(normalized)) return Optional.of(new Match(q,1,true));
        }
        if (candidates.isEmpty()) return Optional.empty();
        try {
            Match best = null, contextual = null;
            var context = diagramConcepts(normalized);
            for (Question q : candidates) {
                if (negative(draft.text()) != negative(q.text())) continue;
                double score = similarity(draft.text(), q.text());
                // Keep the raw cosine for review. Only use domain synonyms after successful inference.
                var other = context.isEmpty() ? Set.<String>of() : diagramConcepts(normalize(q.text()));
                // Skip only a different kind of diagram. An extra non-distinguishing word ("objects" in a
                // sequence-diagram prompt) must not hide a paraphrase that passes the threshold (L3-R1).
                if (!other.isEmpty() && !diagramKind(context).equals(diagramKind(other))) continue;
                if (!context.isEmpty() && context.equals(other)
                        && (contextual == null || score > contextual.score())) {
                    contextual = new Match(q, score, false);
                }
                if (meetsDuplicateThreshold(score) && (best == null || score > best.score())) {
                    best = new Match(q, score, false);
                }
            }
            return Optional.ofNullable(contextual != null ? contextual : best);
        } catch (IOException unavailable) {
            // Exact comparison completed for every candidate before inference began.
            textOnly = true;
            return Optional.empty();
        }
    }

    // Only compare complete, recognized diagram-identification intents. Other prompts
    // keep the ordinary embedding comparison, including any unrecognized qualifiers.
    private static Set<String> diagramConcepts(String text) {
        if (!text.matches("(?:which|what|איזה|איזו) (?:uml )?(?:diagram|תרשים|דיאגרמה) .*")) return Set.of();
        var terms = new HashSet<String>();
        for (String word : text.split(" ")) {
            switch (word) {
                case "which","what","uml","diagram","best","shows","depicts","represents","illustrates",
                     "the","in","of","among","between","exchanged","exchange","over",
                     "איזה","איזו","תרשים","דיאגרמה","מציג","מציגה","מתאר","מתארת","את","בין","שמוחלפים",
                     "מייצגת","בצורה","הטובה","ביותר","לאורך" -> {}
                case "time","ordered","order","chronological","chronologically","סדר","בסדר","כרונולוגי","זמן" -> terms.add("order");
                case "messages","interactions","מסרים","המסרים","אינטראקציות" -> terms.add("interaction");
                case "objects","עצמים","אובייקטים" -> terms.add("object");
                case "classes","מחלקות" -> terms.add("class");
                case "relationships","associations","קשרים","היחסים" -> terms.add("relation");
                case "states","מצבים" -> terms.add("state");
                case "transitions","מעברים" -> terms.add("transition");
                default -> { return Set.of(); }
            }
        }
        return terms.size() >= 2 && (terms.contains("interaction") || terms.contains("relation")
                || terms.contains("transition")) ? terms : Set.of();
    }

    /** The UML diagram a recognized intent asks for. Only a different kind vetoes a semantic match. */
    static String diagramKind(Set<String> concepts) {
        if (concepts.contains("order")) return "sequence";
        if (concepts.contains("state") || concepts.contains("transition")) return "state";
        if (concepts.contains("class")) return "class";
        if (concepts.contains("object") && concepts.contains("relation")) return "object";
        if (concepts.contains("object") && concepts.contains("interaction")) return "communication";
        return new TreeSet<>(concepts).toString();
    }

    static boolean meetsDuplicateThreshold(double score) {
        return score >= DUPLICATE_THRESHOLD;
    }

    /** True when the last duplicate check could only compare exact text (the AI model is not available). */
    public synchronized boolean lastCheckWasTextOnly() { return textOnly; }

    public synchronized double similarity(String a,String b) throws IOException {
        return cosine(vector(expand(a,b)),vector(expand(b,a)));
    }

    public synchronized DifficultySuggestion suggest(String editingId,String prompt,List<String> choices,
                                                       int correctIndex,List<Question> bank) throws IOException {
        if(prompt.isBlank()||choices.size()!=4||choices.stream().anyMatch(String::isBlank)
                ||correctIndex<0||correctIndex>=choices.size()) {
            throw new IllegalArgumentException("Enter a question, four answers, and select the correct answer.");
        }
        float[] question=vector(prompt);
        float[] context=vector(prompt+"\n"+choices.get(correctIndex));
        float[] correct=vector(choices.get(correctIndex));
        double closeness=0;
        for(int i=0;i<choices.size();i++) {
            if(i!=correctIndex) closeness+=Math.max(0,cosine(correct,vector(choices.get(i))))/3;
        }
        var neighbors=new EnumMap<Difficulty,List<Double>>(Difficulty.class);
        for(Difficulty level:Difficulty.questionLevels()) neighbors.put(level,new ArrayList<>());
        for(Question example:bank) {
            if(example.id().equals(editingId)) continue;
            double similarity=cosine(question,vector(example.text()));
            neighbors.get(example.difficulty()).add(similarity);
        }
        Difficulty best=Difficulty.EASY;
        double bestScore=Double.NEGATIVE_INFINITY;
        for(Difficulty level:Difficulty.questionLevels()) {
            var anchors=new ArrayList<Double>();
            for(String anchor:RUBRIC.get(level.ordinal())) {
                float[] embedding=vector(anchor);
                anchors.add(.85*cosine(question,embedding)+.15*cosine(context,embedding));
            }
            double evidence=.78*strongest(anchors,2)+.22*strongest(neighbors.get(level),3)
                    +.04*(level.ordinal()-1)*(closeness-.35);
            if(evidence>bestScore) {
                bestScore=evidence;
                best=level;
            }
        }
        return new DifficultySuggestion(best,closeness>=.55);
    }

    private static double strongest(List<Double> similarities,int count) {
        return similarities.stream().sorted(Comparator.reverseOrder()).limit(count)
                .mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static boolean negative(String text) {
        return NEGATION.matcher(text.replaceAll("(?iu)\\bnon[-–](?=\\p{L})"," not ")).find();
    }

    private static String expand(String text,String reference) {
        var compounds=COMPOUND.matcher(reference);
        while(compounds.find()) {
            String compound=compounds.group();
            StringBuilder initials=new StringBuilder();
            for(String word:compound.split("[-–]")) initials.append(Character.toUpperCase(word.charAt(0)));
            text=text.replaceAll("\\b"+Pattern.quote(initials.toString())+"\\b",
                    java.util.regex.Matcher.quoteReplacement(compound));
        }
        return text;
    }

    private float[] vector(String text) throws IOException {
        String key=Normalizer.normalize(text.strip(),Normalizer.Form.NFKC);
        float[] vector=cache.get(key);
        if(vector!=null)return vector;
        try {
            vector=encoder.embed(key);
            cache.put(key,vector);
            return vector;
        } catch(Exception | LinkageError ex) {
            throw new IOException("Offline question analysis is unavailable.",ex);
        }
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}\\p{M}]+"," ").strip();
    }

    private static double cosine(float[] a,float[] b) {
        double sum=0;
        for(int i=0;i<a.length;i++)sum+=(double)a[i]*b[i];
        return Math.max(-1,Math.min(1,sum));
    }
}
