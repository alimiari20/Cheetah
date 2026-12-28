package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import model.*;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/** Editable question administration screen; validation and persistence stay in service/controller. */
public final class QuestionAdminPage extends MenuStyle.Page {
    private final DefaultListModel<Question> entries=new DefaultListModel<>();
    private final QuestionList list=new QuestionList(entries,this::editQuestion,this::deleteQuestion);
    private final JTextField search=UiKit.field("");
    private final JTextField category=UiKit.field("Software Engineering");
    private final JTextArea prompt=UiKit.area("",3),explanation=UiKit.area("",2);
    private final JTextField[] options=new JTextField[4];
    private final JTextArea hebrewPrompt=UiKit.area("",3), hebrewExplanation=UiKit.area("",2);
    private final JTextField[] hebrewOptions=new JTextField[4];
    private final JComboBox<Difficulty> difficulty=new JComboBox<>(Difficulty.questionLevels().toArray(Difficulty[]::new));
    private final JComboBox<String> correct=new JComboBox<>(new String[]{"Option A","Option B","Option C","Option D"});
    private final JLabel total=MenuStyle.label("QUESTION BANK",12,Font.BOLD,ACCENT);
    private final JLabel note=MenuStyle.label("Minimum: 30 questions enforced",11,Font.BOLD,MUTED);
    private final Consumer<Question> saveAction;
    private final Consumer<String> deleteAction;
    @FunctionalInterface
    interface SuggestAction { void analyze(String editingId,String prompt,List<String> choices,int correctIndex); }
    private final SuggestAction suggestAction;
    private JButton add,delete,save,suggest;
    private final JButton returnButton;
    private List<Question> all=List.of();
    private String editId, draftId;                                    // a draft has its id before it is in the bank
    private long formVersion;
    private List<?> cleanForm;
    private boolean restoringSelection;
    private boolean deciding;

    private boolean busy, writing, discarded;
    private Runnable deferredCompletion, afterSave;

    boolean canComplete() { return !deciding && !discarded; }
    void beginWrite() { writing = true; }

    boolean deferCompletion(Runnable completion) {
        if (!deciding) return false;
        deferredCompletion = completion;
        return true;
    }

    void saved() {
        Runnable next = afterSave;
        afterSave = null;
        long version = formVersion;
        if (next != null) SwingUtilities.invokeLater(() -> {
            if (version == formVersion && !busy && isShowing() && formValues().equals(cleanForm)) next.run();
        });
    }

    // Capture raw input, including incomplete translations that cannot yet form a Question.
    private List<?> formValues() {
        return Arrays.asList(difficulty.getSelectedItem(), correct.getSelectedIndex(), category.getText(),
                prompt.getText(), explanation.getText(), hebrewPrompt.getText(), hebrewExplanation.getText(),
                Arrays.stream(options).map(JTextField::getText).toList(),
                Arrays.stream(hebrewOptions).map(JTextField::getText).toList());
    }

    boolean confirmDiscard(Runnable proceed) {
        if (deciding || writing) return false;
        if (formValues().equals(cleanForm) && !busy) return true;
        long version = formVersion;
        deciding = true;
        int choice;
        try {
            choice = Dialogs.questionExit(this, busy);
        } finally {
            deciding = false;
            // Modal Swing dialogs dispatch SwingWorker.done() on their nested event loop.
            if (deferredCompletion != null) {
                SwingUtilities.invokeLater(deferredCompletion);
                deferredCompletion = null;
            }
        }
        if (version != formVersion) return false;
        if (choice == 0) {
            discarded = busy;
            return true;
        }
        if (choice == 2 && !busy) {
            afterSave = proceed;
            try { save(); }
            finally { if (!busy) afterSave = null; }
        }
        return false;
    }

    private void selectQuestion() {
        var selected = list.getSelectedValue();
        if (selected == null || restoringSelection) return;
        if (formValues().equals(cleanForm) || confirmDiscard(() -> all.stream().filter(q -> q.id().equals(selected.id())).findFirst()
                .ifPresent(q -> list.setSelectedValue(q, true)))) {
            fill(selected);
            return;
        }
        restoringSelection = true;
        try {
            list.clearSelection();
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).id().equals(editId)) { list.setSelectedIndex(i); break; }
            }
        } finally {
            restoringSelection = false;
        }
    }

    QuestionAdminPage(Runnable back,Consumer<Question> saveAction,Consumer<String> deleteAction,SuggestAction suggestAction) {
        super(new BorderLayout(12,15));this.saveAction=saveAction;this.deleteAction=deleteAction;
        this.suggestAction=suggestAction;
        setBorder(new EmptyBorder(17,28,19,28));
        JPanel header=UiKit.transparent(new BorderLayout(12,0));
        returnButton=MenuStyle.button("← DASHBOARD",false,back);
        header.add(returnButton,BorderLayout.LINE_START);
        JPanel heading=UiKit.transparent(new GridLayout(2,1,0,4));
        heading.add(MenuStyle.label("Question Management",26,Font.BOLD,TEXT));
        heading.add(MenuStyle.label("Search, add, and edit the question bank",13,Font.PLAIN,MUTED));
        header.add(heading,BorderLayout.CENTER);
        add(header,BorderLayout.NORTH);
        JPanel content=UiKit.transparent(new GridBagLayout());
        GridBagConstraints c=new GridBagConstraints();c.gridy=0;c.fill=GridBagConstraints.BOTH;c.weighty=1;c.insets=new Insets(3,7,3,7);
        c.gridx=0;c.weightx=.46;content.add(buildListPane(),c);
        c.gridx=1;c.weightx=.54;content.add(buildEditor(),c);
        add(content,BorderLayout.CENTER);
        list.addListSelectionListener(e->{if(!e.getValueIsAdjusting())selectQuestion();});
        search.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){filter();}public void removeUpdate(DocumentEvent e){filter();}
            public void changedUpdate(DocumentEvent e){filter();}
        });
        Messages.renderCombo(difficulty);
        Messages.renderCombo(correct);
        beginNew();
    }
    private JPanel buildListPane(){
        JPanel outer=MenuStyle.card(new BorderLayout(0,11),15);
        JPanel header=UiKit.transparent(new BorderLayout(0,7));header.add(total,BorderLayout.NORTH);
        Messages.bind(search, () -> {
            search.setToolTipText(Messages.get("Filter by category, difficulty or question text"));
            search.getAccessibleContext().setAccessibleName(Messages.get("Search questions"));
        });
        MenuStyle.field(search);
        header.add(search,BorderLayout.CENTER);header.add(note,BorderLayout.SOUTH);
        outer.add(header,BorderLayout.NORTH);
        JScrollPane scroll=new JScrollPane(list);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        outer.add(scroll,BorderLayout.CENTER);
        return outer;
    }
    private JPanel buildEditor(){
        JPanel outer=MenuStyle.card(new BorderLayout(0,12),16);
        JPanel upper=UiKit.transparent(new BorderLayout(8,0));upper.add(label("ADD / EDIT QUESTION"),BorderLayout.LINE_START);
        add=MenuStyle.button("+ NEW QUESTION",false,()->{if(confirmDiscard(this::beginNew))beginNew();});
        upper.add(add,BorderLayout.LINE_END);
        outer.add(upper,BorderLayout.NORTH);
        JPanel form=UiKit.transparent();form.setLayout(new BoxLayout(form,BoxLayout.PAGE_AXIS));
        form.add(label("DIFFICULTY"));
        form.add(difficulty);
        suggest=MenuStyle.button("AI Suggest Difficulty",false,()->suggestAction.analyze(
                editId,prompt.getText().strip(),answerValues(),correct.getSelectedIndex()));
        suggest.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(suggest);
        form.add(Box.createVerticalStrut(6));
        form.add(label("CATEGORY"));form.add(category);form.add(Box.createVerticalStrut(6));
        form.add(label("QUESTION PROMPT"));form.add(scroll(prompt,75));form.add(Box.createVerticalStrut(6));
        for(int i=0;i<4;i++){
            form.add(label("OPTION "+(char)('A'+i)));options[i]=UiKit.field("");form.add(options[i]);form.add(Box.createVerticalStrut(5));
        }
        form.add(label("CORRECT ANSWER"));form.add(correct);form.add(Box.createVerticalStrut(6));
        form.add(label("EXPLANATION"));form.add(scroll(explanation,62));
        form.add(Box.createVerticalStrut(10));
        form.add(label("HEBREW TRANSLATION (OPTIONAL)"));
        form.add(label("HEBREW QUESTION"));
        form.add(scroll(hebrewPrompt,75));
        Messages.bind(hebrewPrompt, () -> hebrewPrompt.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT));
        for (int i = 0; i < hebrewOptions.length; i++) {
            form.add(label("HEBREW OPTION " + (char)('A' + i)));
            var field = UiKit.field("");
            hebrewOptions[i] = field;
            Messages.bind(field, () -> field.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT));
            form.add(field);
        }
        form.add(label("HEBREW EXPLANATION"));
        form.add(scroll(hebrewExplanation,62));
        Messages.bind(hebrewExplanation, () -> hebrewExplanation.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT));
        // One alignment for every part, otherwise BoxLayout moves the titles away from their fields.
        for(Component part:form.getComponents())((JComponent)part).setAlignmentX(Component.LEFT_ALIGNMENT);
        JScrollPane formScroll=new JScrollPane(form);formScroll.setOpaque(false);formScroll.getViewport().setOpaque(false);
        formScroll.setBorder(BorderFactory.createEmptyBorder());formScroll.getVerticalScrollBar().setUnitIncrement(16);
        outer.add(formScroll,BorderLayout.CENTER);
        JPanel buttons=UiKit.transparent(new GridLayout(1,2,10,0));
        delete=MenuStyle.button("DELETE",false);
        save=MenuStyle.button("SAVE QUESTION",true,this::save);
        delete.setIcon(ActionIcon.TRASH);
        delete.addActionListener(e->deleteOpenQuestion());
        buttons.add(delete);buttons.add(save);outer.add(buttons,BorderLayout.SOUTH);
        return outer;
    }
    /** Opens this question in the form, after the usual question about unsaved changes to another one. */
    private void open(Question question, Runnable then) {
        if (!question.id().equals(editId)) {
            // After a save the list holds new entries, so the question is looked up again.
            if (!confirmDiscard(() -> all.stream().filter(q -> q.id().equals(question.id())).findFirst()
                    .ifPresent(q -> open(q, then)))) return;
            restoringSelection = true;
            try {
                list.setSelectedValue(question, true);
            } finally {
                restoringSelection = false;
            }
            fill(question);
        }
        then.run();
    }

    private void editQuestion(Question question) {
        open(question, () -> {
            prompt.requestFocusInWindow();
            prompt.setCaretPosition(prompt.getDocument().getLength());
        });
    }

    private void deleteQuestion(Question question) {
        if (canDelete()) open(question, this::deleteOpenQuestion);
    }

    private boolean canDelete() {
        if (all.size() > 30) return true;
        Dialogs.showMessageDialog(this,"Cannot delete: the bank must contain at least 30 questions.");
        return false;
    }

    private void deleteOpenQuestion() {
        if(editId==null){Dialogs.showMessageDialog(this,"Select an existing question to delete.");return;}
        if(!canDelete())return;
        String deleting = editId;
        long version = formVersion;
        String warning = formValues().equals(cleanForm) ? "Delete this question? This cannot be undone."
                : "Delete this question and discard unsaved changes in both languages? This cannot be undone.";
        int answer=Dialogs.showConfirmDialog(this,warning,"Confirm deletion",JOptionPane.YES_NO_OPTION);
        if(answer==JOptionPane.YES_OPTION && isShowing() && version == formVersion) deleteAction.accept(deleting);
    }

    private JLabel label(String t){JLabel l=MenuStyle.label(t,12,Font.BOLD,ACCENT);l.setAlignmentX(Component.LEFT_ALIGNMENT);return l;}
    private JScrollPane scroll(JTextArea area,int height){JScrollPane sc=new JScrollPane(area);sc.setPreferredSize(new Dimension(150,height));
       sc.setMaximumSize(new Dimension(Integer.MAX_VALUE,height));Theme.lineBorder(sc,null);return sc;}
    public void showQuestions(List<Question> questions){
        formVersion++;
        this.all=List.copyOf(questions);Messages.set(total,"QUESTION BANK  •  "+all.size()+" QUESTIONS");
        Messages.set(note,all.size()==30?"Minimum 30: deletion disabled":"Minimum 30 • "+(all.size()-30)+" above minimum");
        list.setDeletable(all.size()>30);
        filter();
    }

    void openQuestions(List<Question> questions) {
        search.setText("");
        showQuestions(questions);
        beginNew();
    }
    /** A new question whose topic and level are already chosen; leaving it untouched loses nothing. */
    void startQuestion(String topic, Difficulty level) {
        beginNew();
        category.setText(topic);
        difficulty.setSelectedItem(level);
        cleanForm = formValues();
        prompt.requestFocusInWindow();
    }

    /** A whole new question to change before it is saved; leaving it asks first, because it is not in the bank yet. */
    void startDraft(Question draft) {
        beginNew();
        var empty = cleanForm;
        fill(draft);
        editId = null;
        draftId = draft.id();
        cleanForm = empty;
    }

    boolean select(String id) {
        var found = all.stream().filter(q -> q.id().equals(id)).findFirst();
        found.ifPresent(q -> list.setSelectedValue(q, true));
        return found.isPresent();
    }

    void backLabel(String text) { Messages.set(returnButton, text); }

    void reloadForReview(List<Question> questions, String id) {
        openQuestions(questions);
        // If another editor removed this question, leave no stale edit selected.
        questions.stream().filter(q -> q.id().equals(id)).findFirst()
                .ifPresent(q -> list.setSelectedValue(q, true));
    }

    void showSaved(List<Question> questions, Question saved) {
        if (editId == null) {
            reloadForReview(questions, saved.id());
            return;
        }
        showQuestions(questions);
        fill(saved);
        list.setSelectedValue(saved, true);
    }

    private void filter(){
        String needle=search.getText().trim().toLowerCase(Locale.ROOT);
        entries.clear();for(Question q:all){
            String haystack=(q.text()+" "+q.prompt(true)+" "+q.category()+" "+q.difficulty().name()).toLowerCase(Locale.ROOT);
            if(haystack.contains(needle))entries.addElement(q);
        }
    }
    private void beginNew(){
        formVersion++;
        editId=null;draftId=null;list.clearSelection();difficulty.setSelectedItem(Difficulty.EASY);
        category.setText("Software Engineering");prompt.setText("");explanation.setText("");
        for(JTextField f:options)if(f!=null)f.setText("");correct.setSelectedIndex(0);
        fillHebrew(null);
        cleanForm = formValues();
    }
    private void fill(Question q){
        formVersion++;
        editId=q.id();draftId=null;difficulty.setSelectedItem(q.difficulty());category.setText(q.category());
        prompt.setText(q.text());explanation.setText(q.explanation());correct.setSelectedIndex(q.correctIndex());
        for(int i=0;i<4;i++)options[i].setText(q.choices().get(i));
        fillHebrew(q.hebrew());
        cleanForm = formValues();
    }

    private void fillHebrew(QuestionTranslation translation) {
        hebrewPrompt.setText(translation == null ? "" : translation.prompt());
        hebrewExplanation.setText(translation == null ? "" : translation.explanation());
        for (int i = 0; i < hebrewOptions.length; i++) {
            hebrewOptions[i].setText(translation == null ? "" : translation.choices().get(i));
        }
    }

    private void save(){
        String translatedPrompt = hebrewPrompt.getText().strip();
        String translatedExplanation = hebrewExplanation.getText().strip();
        List<String> translatedAnswers = Arrays.stream(hebrewOptions).map(field -> field.getText().strip()).toList();
        QuestionTranslation translation = null;
        if (!translatedPrompt.isEmpty() || !translatedExplanation.isEmpty()
                || translatedAnswers.stream().anyMatch(answer -> !answer.isEmpty())) {
            try {
                translation = new QuestionTranslation(translatedPrompt, translatedAnswers, translatedExplanation);
            } catch (IllegalArgumentException invalid) {
                Dialogs.showMessageDialog(this, invalid.getMessage());
                return;
            }
        }
        Question q=new Question(editId!=null?editId:draftId!=null?draftId:"q-local-"+UUID.randomUUID(),(Difficulty)difficulty.getSelectedItem(),
             category.getText().trim(),prompt.getText().trim(),answerValues(),correct.getSelectedIndex(),
             explanation.getText().trim(),translation);
        saveAction.accept(q);
    }

    private List<String> answerValues() {
        return Arrays.stream(options).map(field->field.getText().strip()).toList();
    }

    void applySuggestedDifficulty(Difficulty recommendation) { difficulty.setSelectedItem(recommendation); }

    void analysisBusy(boolean busy) {
        this.busy = busy;
        discarded = writing = false;
        if (!busy) afterSave = null;
        for(JComponent component:List.of(add,delete,save,suggest,list,search,category,prompt,explanation,difficulty,correct))
            component.setEnabled(!busy);
        for(JTextField option:options) option.setEnabled(!busy);
        hebrewPrompt.setEnabled(!busy);
        hebrewExplanation.setEnabled(!busy);
        for (JTextField option : hebrewOptions) option.setEnabled(!busy);
        if(busy) Messages.set(note,"Analyzing question offline…");
        else Messages.set(note,all.size()==30?"Minimum 30: deletion disabled":"Minimum 30 • "+(all.size()-30)+" above minimum");
    }
}
