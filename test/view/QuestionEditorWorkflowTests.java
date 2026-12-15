package view;

import controller.GameController;
import model.*;
import security.AdminSession;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Drives the actual Swing buttons, controller authorization, analysis worker and repository. */
public final class QuestionEditorWorkflowTests {
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("question-editor-");
        String home=System.getProperty("user.home");
        String cache=System.getProperty("DJL_CACHE_DIR");
        String model=System.getProperty("cheetah.questionModel");
        if(cache==null) System.setProperty("DJL_CACHE_DIR",Path.of(home,".djl.ai").toString());
        System.setProperty("user.home",root.toString());
        try {
            SwingUtilities.invokeAndWait(()->{
                Theme.install();
                Messages.apply(false);
                var frame=new GameFrame();
                try { verify(root,frame, List.of(args).contains("--exact-only")); }
                catch(Exception e){throw new AssertionError(e);}
                finally {frame.dispose();}
            });
        } finally {
            System.setProperty("user.home",home);
            if(cache==null) System.clearProperty("DJL_CACHE_DIR");
            if(model==null) System.clearProperty("cheetah.questionModel");
            else System.setProperty("cheetah.questionModel",model);
            try(var paths=Files.walk(root)){
                for(var file:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.delete(file);
            }
        }
        System.out.println("Save Question workflow passed.");
    }

    private static void verify(Path root,GameFrame frame, boolean exactOnly)throws Exception {
        var controller=new GameController(frame,new GameEngine(new BoardRepository()),new HistoryRepository(),new Random(1));
        ((AdminSession)get(controller,"adminSession")).signIn(true,()->true);
        frame.addNotify();
        frame.setAdminMode(true);
        controller.questionAdmin();
        var page=(QuestionAdminPage)get(frame,"adminPage");
        var prompt=(JTextArea)get(page,"prompt");
        ((JTextArea)get(page,"explanation")).setText("A fixture explanation.");
        var choices=(JTextField[])get(page,"options");
        for(int i=0;i<4;i++)choices[i].setText("Option "+i);
        var repository = new QuestionRepository();
        Path local = repository.workbookPath();
        byte[] initialized = Files.readAllBytes(local);
        JButton save=(JButton)get(page,"save");
        prompt.setText("How should a gardener prune dormant rose bushes in winter?");
        rejectDuplicateChoices(frame, save, choices);
        check(java.util.Arrays.equals(initialized, Files.readAllBytes(local)), "Duplicate choices do not change the workbook");
        prompt.setText(QuestionAnalysisTests.EXISTING.toUpperCase(java.util.Locale.ROOT));
        clickAndObserve(frame,save,"Duplicate question review",dialog->{
            check(button(dialog,"SAVE AS INTENTIONALLY DIFFERENT")==null,"Exact duplicates cannot be saved");
            button(dialog,"EDIT QUESTION").doClick(0);
        });
        check(java.util.Arrays.equals(initialized, Files.readAllBytes(local)), "Exact duplicate did not write");
        if (exactOnly) {
            // Exercise a genuinely missing model independently of the real-model suite.
            System.setProperty("cheetah.questionModel", root.resolve("missing-model").toString());
            var initialQuestions = repository.list();
            String addedId = null;
            for (boolean hebrew : new boolean[] {false, true}) {
                Messages.apply(hebrew);
                String text = hebrew ? "Which river crosses the city?" : "Which building houses the observatory?";
                prompt.setText(text);
                clickAndObserve(frame,save,Messages.get("Question bank"), dialog -> {
                    String notice = Messages.get("Question saved. The similar-meaning check is not available on this computer, so only exact duplicates were checked.");
                    check(find(dialog,JTextArea.class).stream().anyMatch(area -> notice.equals(area.getText())),
                            "Localized exact-only notice is visible");
                    dialog.dispose();
                });
                var saved = repository.list().stream().filter(q -> q.text().equals(text)).findFirst().orElseThrow();
                if (addedId == null) addedId = saved.id();
                else check(addedId.equals(saved.id()), "Edit retains the added question ID");
                check(repository.list().size() == initialQuestions.size() + 1, "Edit cannot add a second row");
                ((JList<?>)get(page,"list")).setSelectedValue(saved, true);
            }
            Messages.apply(false);
            String selectedId = addedId;
            var delete = new JButton("Delete selected question");
            delete.addActionListener(event -> controller.deleteQuestion(selectedId));
            clickAndObserve(frame, delete, "Question bank", JDialog::dispose);
            check(new QuestionRepository().list().equals(initialQuestions), "Delete restores the original question list");
            check(java.util.Arrays.equals(Files.readAllBytes(local), Files.readAllBytes(repository.backupPath())),
                    "Primary workbook and backup agree after deletion");
            verifyEditConflict(frame, page, repository, (AdminSession) get(controller, "adminSession"));
            return;
        }
        prompt.setText(QuestionAnalysisTests.PARAPHRASE);
        clickAndObserve(frame,save,"Duplicate question review",dialog->{
            check(find(dialog,JTextArea.class).stream().anyMatch(a->a.getText().equals(QuestionAnalysisTests.EXISTING)),
                    "Actual Excel prompt in warning");
            check(find(dialog,JTextArea.class).stream().anyMatch(a->a.getText().equals(QuestionAnalysisTests.PARAPHRASE)),
                    "Entered prompt in warning");
            check(find(dialog,JLabel.class).stream().anyMatch(a->a.getText().contains("0.877")
                    && a.getText().contains("Existing difficulty:")),"Measured score and source difficulty appear");
            button(dialog,"CANCEL").doClick(0);
        });
        check(java.util.Arrays.equals(initialized, Files.readAllBytes(local)), "Cancel prevents a write");
        JButton suggest=(JButton)get(page,"suggest");
        var difficulty=(JComboBox<?>)get(page,"difficulty");
        choices[0].setText("");
        clickAndObserve(frame,suggest,"CHEETAH LUDO  •  ERROR",JDialog::dispose);
        choices[0].setText("To identify the expected system behavior");
        choices[1].setText("To tune the radio");
        choices[2].setText("To plant flowers");
        choices[3].setText("To bake a cake");
        difficulty.setSelectedItem(Difficulty.HARD);
        clickAndObserve(frame,suggest,"Difficulty recommendation",dialog->
                button(dialog,"USE RECOMMENDATION").doClick(0));
        check(difficulty.getSelectedItem()==Difficulty.EASY,"Accept changes only the selected difficulty");
        check(java.util.Arrays.equals(initialized, Files.readAllBytes(local)), "Recommendation does not save");
        difficulty.setSelectedItem(Difficulty.HARD);
        ((JTextArea)get(page,"hebrewPrompt")).setText("מה מטרת הדרישה?");
        ((JTextArea)get(page,"hebrewExplanation")).setText("הדרישה מתארת את התנהגות המערכת.");
        var hebrewOptions = (JTextField[]) get(page,"hebrewOptions");
        for (int i=0; i<4; i++) hebrewOptions[i].setText("אפשרות " + i);
        clickAndObserve(frame,save,"Duplicate question review",dialog->
                button(dialog,"SAVE AS INTENTIONALLY DIFFERENT").doClick(0));
        var edited=new QuestionRepository().list().stream().filter(q->q.text().equals(QuestionAnalysisTests.PARAPHRASE)).findFirst().orElseThrow();
        check(edited.difficulty()==Difficulty.HARD,"Explicit save preserves the administrator's override");
        check(edited.hebrew().prompt().equals("מה מטרת הדרישה?"), "Bilingual Admin save persists to the reopened workbook");
        check(!java.util.Arrays.equals(initialized, Files.readAllBytes(local)), "Admin add changes the physical workbook");
        var list=(JList<?>)get(page,"list");
        list.setSelectedValue(edited,true);
        byte[] saved=Files.readAllBytes(local);
        rejectDuplicateChoices(frame, save, choices);
        check(java.util.Arrays.equals(saved, Files.readAllBytes(local)), "An edit with duplicate choices does not change the bank");
        clickAndObserve(frame,suggest,"Difficulty recommendation",dialog->
                button(dialog,"CANCEL").doClick(0));
        check(difficulty.getSelectedItem()==Difficulty.HARD,"Dismissing a suggestion leaves the edited difficulty");
        check(new QuestionRepository().list().contains(edited),"Analyzing an edit does not change persisted data");
        try {
            for(boolean dark:new boolean[]{true,false}) {
                for(boolean hebrew:new boolean[]{false,true}) {
                    Theme.applyAppearance(dark);
                    Messages.apply(hebrew);
                    check(suggest.getText().equals(Messages.get("AI Suggest Difficulty")),"Suggestion button localized");
                    clickAndObserve(frame,suggest,Messages.get("Difficulty recommendation"),dialog->{
                        check(dialog.getContentPane().getComponentOrientation().isLeftToRight()!=hebrew,
                                "Recommendation direction matches language");
                        button(dialog,Messages.get("CANCEL")).doClick(0);
                    });
                }
            }
        } finally {
            Messages.apply(false);
        }
        prompt.setText("How should a gardener prune dormant rose bushes in winter?");
        clickAndObserve(frame,save,"Question bank",JDialog::dispose);
        check(new QuestionRepository().list().stream().anyMatch(q->q.id().equals(edited.id())
                && q.text().equals(prompt.getText())),"Unrelated prompt saves through the edit workflow");
        String deleted = repository.list().stream().filter(q->q.text().equals(QuestionAnalysisTests.EXISTING))
                .findFirst().orElseThrow().id();
        byte[] beforeDelete = Files.readAllBytes(local);
        var delete = new JButton("Delete selected question");
        delete.addActionListener(event -> controller.deleteQuestion(deleted));
        clickAndObserve(frame, delete, "Question bank", JDialog::dispose);
        check(!java.util.Arrays.equals(beforeDelete, Files.readAllBytes(local)), "Admin delete rewrites the workbook");
        check(repository.list().stream().noneMatch(q -> q.id().equals(deleted)), "Admin delete survives a new read");
        controller.questionAdmin();
        ((JButton)get(page,"add")).doClick(0);
        prompt.setText(QuestionAnalysisTests.PARAPHRASE);
        ((JTextArea)get(page,"explanation")).setText("An explanation for this draft.");
        for(int i=0;i<4;i++) choices[i].setText("Option "+i);
        clickAndObserve(frame,save,"Question bank",JDialog::dispose);
        check(new QuestionRepository().list().stream().anyMatch(q->q.text().equals(QuestionAnalysisTests.PARAPHRASE)),
                "A removed factory question does not compete with the authoritative workbook during analysis");
        byte[] latest = Files.readAllBytes(local);
        check(java.util.Arrays.equals(latest, Files.readAllBytes(repository.backupPath())), "Backup contains the latest Admin changes");
        Files.delete(local);
        var recovered = new QuestionRepository().loadForPlay();
        check(recovered.recovered(), "Gameplay recovers without a primary");
        check(recovered.questions().stream().noneMatch(q->q.id().equals(deleted)), "Recovery preserves Admin deletion");
        check(recovered.questions().stream().anyMatch(q->q.id().equals(edited.id()) && q.hebrew()!=null),
                "Recovery preserves the edited bilingual question");
        check(java.util.Arrays.equals(latest, Files.readAllBytes(local)), "Recovery restores the exact Excel workbook bytes");

        controller.logoutAdmin();
        var unauthorized = new JButton("Synthetic unauthorized save");
        unauthorized.addActionListener(event -> controller.saveQuestion(edited));
        clickAndObserve(frame, unauthorized, "CHEETAH LUDO  •  ERROR", JDialog::dispose);
        check(java.util.Arrays.equals(latest, Files.readAllBytes(local)), "Unauthenticated call cannot change the workbook");
        check(java.util.Arrays.equals(latest, Files.readAllBytes(repository.backupPath())), "Unauthenticated call cannot change the backup");

        var start = GameController.class.getDeclaredMethod("startSession", SetupDialog.Config.class,
                int.class, List.class);
        start.setAccessible(true);
        start.invoke(controller, new SetupDialog.Config(Difficulty.HARD, List.of("Player", "Computer"),
                List.of(PlayerColor.RED, PlayerColor.BLUE), List.of(AiLevel.HUMAN, AiLevel.HARD)), 0, List.of());
        var matchBank = (QuestionBank) get(controller, "questions");
        check(matchBank.all().stream().noneMatch(q -> q.id().equals(deleted)), "Mixed human and AI match reads the workbook deletion");
        check(matchBank.all().stream().anyMatch(q -> q.id().equals(edited.id()) && q.hebrew()!=null),
                "Mixed human and AI match shares the recovered bilingual workbook entries");
    }

    private static void verifyEditConflict(GameFrame frame, QuestionAdminPage page,
                                           QuestionRepository repository, AdminSession session) throws Exception {
        var latest = new ArrayList<>(repository.list());
        var original = latest.get(0);
        var list = (JList<?>) get(page, "list");
        var explanation = (JTextArea) get(page, "explanation");
        var save = (JButton) get(page, "save");
        list.setSelectedValue(original, true);
        explanation.setText("Unsaved draft");

        var external = new Question(original.id(), original.difficulty(), original.category(),
                original.text(), original.choices(), original.correctIndex(), "Saved elsewhere", original.hebrew());
        latest.set(0, external);
        repository.saveAll(latest);
        byte[] committed = Files.readAllBytes(repository.workbookPath());

        // Neither declining nor closing the prompt may refresh the stale baseline.
        clickAndObserve(frame, save, "Question bank", dialog -> button(dialog, "No").doClick(0));
        check("Unsaved draft".equals(explanation.getText()), "No preserves the draft");
        check(original.equals(list.getSelectedValue()), "No preserves the selected snapshot");
        clickAndObserve(frame, save, "Question bank", JDialog::dispose);
        check("Unsaved draft".equals(explanation.getText()), "Closing preserves the draft");
        check(java.util.Arrays.equals(committed, Files.readAllBytes(repository.workbookPath())), "Cancel preserves primary");
        check(java.util.Arrays.equals(committed, Files.readAllBytes(repository.backupPath())), "Cancel preserves backup");

        // A replacement login during the modal prompt cannot authorize the pending reload.
        Messages.apply(true);
        try {
            clickAndObserve(frame, save, Messages.get("Question bank"), dialog -> {
                check(find(dialog, JTextArea.class).stream().anyMatch(text -> text.getText().contains("טיוטה")),
                        "Hebrew conflict notice explains the draft choice");
                session.logout();
                check(session.signIn(true, () -> true), "Replacement login succeeds");
                button(dialog, Messages.get("Yes")).doClick(0);
            });
        } finally {
            Messages.apply(false);
        }
        check("Unsaved draft".equals(explanation.getText()), "Revoked operation cannot replace the draft");
        check(original.equals(list.getSelectedValue()), "Revoked operation cannot refresh the editor");

        clickAndObserve(frame, save, "Question bank", dialog -> button(dialog, "Yes").doClick(0));
        check(external.equals(list.getSelectedValue()), "Reload selects the current version of the same question");
        check(external.explanation().equals(explanation.getText()), "Reload replaces the draft for review");
        check(java.util.Arrays.equals(committed, Files.readAllBytes(repository.workbookPath())), "Reload cannot save");
        check(java.util.Arrays.equals(committed, Files.readAllBytes(repository.backupPath())), "Reload preserves backup");

        // Another writer can still win between review and Save. Move the edited row as well.
        var other = latest.get(1);
        latest.set(1, new Question(other.id(), other.difficulty(), other.category(), other.text(),
                other.choices(), other.correctIndex(), "Another administrator's edit", other.hebrew()));
        java.util.Collections.swap(latest, 0, 1);
        repository.saveAll(latest);
        byte[] secondCommit = Files.readAllBytes(repository.workbookPath());
        explanation.setText("Draft against the first reload");
        clickAndObserve(frame, save, "Question bank", dialog -> button(dialog, "Yes").doClick(0));
        check(java.util.Arrays.equals(secondCommit, Files.readAllBytes(repository.workbookPath())),
                "A second conflict cannot overwrite the newer bank");
        check(java.util.Arrays.equals(secondCommit, Files.readAllBytes(repository.backupPath())),
                "A second conflict cannot overwrite the newer backup");
        check(external.equals(list.getSelectedValue()), "Reload follows the question ID across reordered rows");

        explanation.setText("Reviewed edit");
        clickAndObserve(frame, save, "Question bank", JDialog::dispose);
        latest.set(latest.indexOf(external), new Question(external.id(), external.difficulty(), external.category(),
                external.text(), external.choices(), external.correctIndex(), "Reviewed edit", external.hebrew()));
        check(new QuestionRepository().list().equals(latest), "Reviewed edit saves without reopening the editor");
        check(java.util.Arrays.equals(Files.readAllBytes(repository.workbookPath()),
                Files.readAllBytes(repository.backupPath())), "Reviewed edit updates both copies");
    }

    private static void rejectDuplicateChoices(GameFrame frame,JButton save,JTextField[] choices) {
        String original=choices[1].getText();
        choices[1].setText(" "+choices[0].getText().toUpperCase(java.util.Locale.ROOT)+" ");
        try {
            clickAndObserve(frame,save,"CHEETAH LUDO  •  ERROR",dialog->{
                check(find(dialog,JTextArea.class).stream().anyMatch(area->area.getText().contains("four distinct answers")),
                        "The validation dialog explains how to correct duplicate choices");
                dialog.dispose();
            });
        } finally {
            choices[1].setText(original);
        }
    }

    static void clickAndObserve(GameFrame frame,JButton trigger,String title,Consumer<JDialog> inspect) {
        var loop=Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        var failure=new AtomicReference<Throwable>();
        var complete=new AtomicBoolean();
        long limit=System.nanoTime()+25_000_000_000L;
        var timer=new Timer(15,event->{
            if (failure.get() != null) { loop.exit(); return; }
            for(Window window:frame.getOwnedWindows()) {
                if(!(window instanceof JDialog dialog)||!dialog.isShowing())continue;
                try {
                    if (!complete.get() && title.equals(dialog.getTitle())) {
                        inspect.accept(dialog);
                        complete.set(true);
                        return;
                    }
                    if (!complete.get())throw new AssertionError("Unexpected dialog " + dialog.getTitle()+" "+find(dialog,JTextArea.class).stream().map(JTextArea::getText).toList());
                    dialog.dispose();
                } catch(Throwable error){failure.set(error);dialog.dispose();loop.exit();return;}
            }
            if(complete.get()&&trigger.isEnabled())loop.exit();
            if(System.nanoTime()>=limit){
                failure.set(new AssertionError("Timed out waiting for " + title));
                for(Window window:frame.getOwnedWindows())window.dispose();
                loop.exit();
            }
        });
        timer.start();
        trigger.doClick(0);
        loop.enter();
        timer.stop();
        if(failure.get()!=null)throw new AssertionError(failure.get());
        check(complete.get(),"Expected dialog appeared");
    }
    static JButton button(Container container,String title) {
        return find(container,JButton.class).stream().filter(b->title.equals(b.getText())).findFirst().orElse(null);
    }
    static <T> List<T> find(Container root,Class<T> type) {
        List<T> result=new ArrayList<>();
        for(Component c:root.getComponents()){
            if(type.isInstance(c))result.add(type.cast(c));
            if(c instanceof Container child)result.addAll(find(child,type));
        }
        return result;
    }
    static Object get(Object target,String name)throws Exception {
        Field field=target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
