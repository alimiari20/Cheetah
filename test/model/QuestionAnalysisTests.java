package model;

import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

public final class QuestionAnalysisTests {
    public static final String EXISTING="What does a functional requirement describe?";
    public static final String PARAPHRASE="What information is specified by a functional requirement?";

    public static void main(String[] args) throws Exception {
        var analysis=new QuestionAnalysis();
        var bank=new QuestionRepository().readExcel();
        String sequence="Which diagram best represents messages exchanged over time between objects?";
        verify(analysis,sequence,"Which UML diagram shows interactions between objects in chronological order?",true);
        verify(analysis,sequence,"Which UML diagram depicts the time-ordered exchange of messages among objects?",true);
        var contextual = analysis.checkDuplicate(draft("new",
                "Which UML diagram shows interactions between objects in chronological order?"), bank);
        check(!contextual.textOnly() && !contextual.match().orElseThrow().exact()
                && contextual.match().orElseThrow().existing().text().equals(sequence), "Review the correct bank entry");
        verify(analysis,sequence,"Which diagram shows relationships between classes?",false);
        verify(analysis,sequence,"Which diagram shows messages exchanged between objects without regard to time?",false);
        verify(analysis,"Which diagram shows relationships between classes?",
                "What UML diagram depicts associations among classes?",true);
        verify(analysis,"איזו דיאגרמה מציגה קשרים בין מחלקות?",
                "איזה תרשים מתאר את היחסים בין מחלקות?",true);
        verify(analysis,"איזו דיאגרמה מציגה קשרים בין מחלקות?",
                "איזה תרשים מציג את סדר המסרים בין עצמים?",false);
        verify(analysis,"איזה תרשים מציג את סדר המסרים בין עצמים?",
                "איזו דיאגרמה מתארת אינטראקציות בין אובייקטים בסדר כרונולוגי?",true);
        verify(analysis,"איזה תרשים מציג את סדר המסרים בין עצמים?",
                "איזה תרשים לא מציג את סדר המסרים בין עצמים?",false);
        verify(analysis,"Which diagram shows transitions between states?",
                "איזה תרשים מציג מעברים בין מצבים?",true);
        verify(analysis,"איזה תרשים מציג מעברים בין מצבים?",
                "Which diagram shows relationships between classes?",false);
        check(bank.stream().map(Question::difficulty).distinct().count()==3,"Workbook spans all difficulties");
        var existing=bank.stream().filter(q->q.text().equals(EXISTING)).findFirst().orElseThrow();
        var duplicate=analysis.duplicate(draft(" EXACT: ", "WHAT does a functional requirement describe!!"),bank).orElseThrow();
        check(duplicate.exact(),"Case and punctuation normalize to exact");
        check(analysis.duplicate(draft(existing.id(),EXISTING),List.of(existing)).isEmpty(),"Edit excludes its ID");
        var paraphrase=analysis.duplicate(draft("new",PARAPHRASE),bank).orElseThrow();
        check(!paraphrase.exact() && paraphrase.existing().equals(existing),"Reported Excel paraphrase matches across difficulties");
        verify(analysis,EXISTING,"Define a functional requirement.",true);
        verify(analysis,"What does an operating system manage?","What resources does an operating system control?",true);
        verify(analysis,"What is the purpose of the MVC architecture?","Why do developers use the Model-View-Controller pattern?",true);
        verify(analysis,EXISTING,"How do you bake a sourdough loaf?",false);
        verify(analysis,PARAPHRASE,"What information is specified by a non-functional requirement?",false);
        verify(analysis,EXISTING,"What does a functional requirement not describe?",false);
        System.out.printf(Locale.ROOT,"Workbook questions: %d. Reported pair cosine %.6f; threshold %.3f.%n",
                bank.size(),paraphrase.score(),QuestionAnalysis.DUPLICATE_THRESHOLD);
        String model=System.getProperty("cheetah.questionModel");
        var missing=Files.createTempDirectory("missing-question-model-");
        try {
            System.setProperty("cheetah.questionModel",missing.toString());
            // Without the model the save is not blocked: the exact-text check still runs and the
            // administrator is told that only exact duplicates were checked (not silent).
            var withoutModel=new QuestionAnalysis();
            check(withoutModel.duplicate(draft("new",PARAPHRASE),bank).isEmpty()
                    && withoutModel.lastCheckWasTextOnly(),"Missing model falls back to the exact-text check");
            check(withoutModel.duplicate(draft(" EXACT: ", "WHAT does a functional requirement describe!!"),bank)
                    .orElseThrow().exact(),"Exact duplicate is still found without the model");
        } finally {
            if(model==null)System.clearProperty("cheetah.questionModel");
            else System.setProperty("cheetah.questionModel",model);
            Files.delete(missing);
        }
    }

    static void verify(QuestionAnalysis model,String original,String entered,boolean expected) throws Exception {
        var comparison = model.checkDuplicate(draft("a",entered),List.of(draft("b",original)));
        check(!comparison.textOnly() && comparison.match().isPresent()==expected,
                "Unexpected comparison for "+original+" | "+entered);
    }

    private static Question draft(String id,String prompt) {
        return new Question(id,Difficulty.HARD,"Test",prompt,List.of("a","b","c","d"),0,"Explanation.");
    }
    private static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
}
