package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

import model.GameEvent;
import model.GameSession;
import model.IdleWatch;
import model.Question;

import java.awt.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Neon question modal: choose, submit, see outcome, then apply movement. */
public final class QuestionDialog {
    public record Result(int selected, boolean correct) {}
    /**
     * For a human's question: how to notice that they left, and how the computer answers instead.
     * {@code takeOver} hands their pieces to a computer of this level and returns the answer it chooses.
     * {@code watched} tells that other people play at the same screen: the question then waits behind the cheetah.
     */
    public record Absence(String player, IdleWatch watch, java.util.function.BooleanSupplier canLeave,
                          java.util.function.ToIntFunction<model.AiLevel> takeOver, boolean watched) {
        private String coveredFor() { return watched ? player : null; }
    }
    private QuestionDialog(){}
    public static boolean ask(JFrame owner,Question question){
        return ask(owner,question,-1);
    }
    public static boolean ask(JFrame owner,Question question,int automaticAnswer){
        return askRecorded(owner,question,automaticAnswer).correct();
    }
    public static Result askRecorded(JFrame owner,Question question,int automaticAnswer){
        return askRecorded(owner, question, automaticAnswer, null, null, null);
    }
    public static Result askRecorded(GameFrame owner, GameSession session,
                                     GameSession.PendingQuestion pending, int automaticAnswer) {
        return askRecorded(owner, pending.question(), automaticAnswer, session, pending, null);
    }
    /** A human's question that the computer can take over while it is open. */
    public static Result askRecorded(GameFrame owner, GameSession session,
                                     GameSession.PendingQuestion pending, Absence absence, PaidAnswer help) {
        return askRecorded(owner, pending.question(), -1, session, pending, absence, absence.coveredFor(), null, help);
    }
    static Result askRecorded(JFrame owner, Question question, int givenAnswer,
                              GameSession session, GameSession.PendingQuestion pending, Absence absence) {
        return askRecorded(owner,question,givenAnswer,session,pending,absence,absence==null?null:absence.coveredFor(),null,null);
    }
    @FunctionalInterface
    interface AnswerCommit {
        void submit(int selected, Runnable saved, Runnable failed);
    }
    /** The same question outside a match. */
    static Result askPaid(JFrame owner, Question question, Absence absence, PaidAnswer help) {
        return askRecorded(owner,question,-1,null,null,absence,absence.coveredFor(),null,help);
    }
    static Result askTeam(JFrame owner, Question question, AnswerCommit commit) {
        return askTeam(owner,question,null,commit);
    }
    /** @param player who is asked first whether they are ready, or null when nobody else is at the screen */
    static Result askTeam(JFrame owner, Question question, String player, AnswerCommit commit) {
        return askRecorded(owner,question,-1,null,null,null,player,commit,null);
    }
    private static Result askRecorded(JFrame owner, Question question, int givenAnswer,
                                      GameSession session, GameSession.PendingQuestion pending, Absence absence,
                                      String player, AnswerCommit commit, PaidAnswer help) {
        JDialog dialog=new GameDialog(owner,"QUESTION SQUARE");
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(0,8));
        root.setBorder(new EmptyBorder(12,24,14,24));
        JLabel title=UiKit.title("?  QUESTION CHALLENGE",24);
        JPanel heading=UiKit.transparent(new GridLayout(0,1,0,2));
        JPanel badgeRow=UiKit.transparent(new FlowLayout(FlowLayout.CENTER,0,0));
        badgeRow.add(DifficultyLook.badge(question.category()+"  •  "+question.difficulty().name()+" QUESTION",question.difficulty()));
        heading.add(badgeRow);
        heading.add(UiKit.sub("Correct: +"+question.movementReward()+" squares     Incorrect: -"+question.movementReward()+" squares"));
        JLabel untranslated=UiKit.sub("");
        Messages.bind(untranslated, () -> {
            boolean missing = !translated(question);
            untranslated.setText(missing ? Messages.get(NO_TRANSLATION) : "");
            untranslated.setVisible(missing);
        });
        // BorderLayout gives a hidden notice no space; a GridLayout row would still take height from the answers.
        JPanel top=UiKit.transparent(new BorderLayout(0,2));
        top.add(title,BorderLayout.NORTH);
        top.add(heading,BorderLayout.CENTER);
        root.add(top,BorderLayout.NORTH);
        DifficultyLook.Card center=new DifficultyLook.Card(new BorderLayout(0,9),question.difficulty());center.setBorder(new EmptyBorder(12,16,14,16));
        JTextArea prompt=UiKit.area(question.text(),2);prompt.setEditable(false);prompt.setFocusable(false);   // at least two lines; a longer question grows the box
        Messages.bind(prompt, () -> {
            prompt.setText(question.prompt(Messages.isHebrew()));
            prompt.setComponentOrientation(contentOrientation(question));
        });
        prompt.setFont(Theme.font(17,Font.BOLD));
        center.add(prompt,BorderLayout.NORTH);
        JPanel answers=UiKit.transparent(new GridLayout(4,1,0,6));
        JRadioButton[] radio=new JRadioButton[4];ButtonGroup group=new ButtonGroup();
        QuestionVoice voice=new QuestionVoice(question,radio,()->fitToContent(dialog,owner));
        top.add(voice.button(),BorderLayout.LINE_END);
        top.add(voice.balance(),BorderLayout.LINE_START);
        JPanel notices=UiKit.transparent(new BorderLayout(0,2));
        notices.add(untranslated,BorderLayout.NORTH);
        notices.add(voice.note(),BorderLayout.SOUTH);
        top.add(notices,BorderLayout.SOUTH);
        for(int i=0;i<4;i++){
            int index=i;
            JRadioButton option=new JRadioButton();
            radio[i]=option;
            Messages.bind(option, () -> {
                boolean hebrew = Messages.isHebrew(), rtl = hebrew && question.hebrew() != null;
                String label = (char)((rtl ? 'א' : 'A') + index) + "    " + question.answers(hebrew).get(index);
                option.setText(answerLabel(label, rtl));
                option.setComponentOrientation(contentOrientation(question));
                option.getAccessibleContext().setAccessibleName(label);
            });
            Theme.background(radio[i],SECONDARY);Theme.foreground(radio[i],TEXT);
            radio[i].setFont(Theme.font(13,Font.PLAIN));radio[i].setFocusPainted(false);
            radio[i].setOpaque(true);radio[i].setBorder(new EmptyBorder(9,10,9,10));
            group.add(radio[i]);answers.add(radio[i]);
        }
        var answerScroll = new JScrollPane(new FitWidthPanel(answers));
        answerScroll.setBorder(BorderFactory.createEmptyBorder());
        answerScroll.setOpaque(false);
        answerScroll.getViewport().setOpaque(false);
        answerScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        answerScroll.getVerticalScrollBar().setUnitIncrement(16);
        center.add(answerScroll,BorderLayout.CENTER);
        JLabel feedback=Theme.label("Select one answer to continue.",12,Font.BOLD,MUTED);
        JTextArea explanation=UiKit.area("",2);explanation.setEditable(false);explanation.setFocusable(false);
        Messages.bind(explanation, () -> {
            explanation.setText(question.rationale(Messages.isHebrew()));
            explanation.setComponentOrientation(contentOrientation(question));
        });
        explanation.setVisible(false);
        JPanel bottom=UiKit.transparent(new BorderLayout(0,8));
        bottom.add(feedback,BorderLayout.NORTH);bottom.add(explanation,BorderLayout.CENTER);
        JButton apply=Theme.button("CHECK ANSWER",true);
        if(absence!=null) feedback.putClientProperty("html.disable",true);   // it can start with a player's name
        JButton buy=Theme.button("",false);
        JLabel wallet=UiKit.sub("");
        JPanel buttons=UiKit.transparent(new BorderLayout(10,6));
        if(help!=null) {
            buy.setIcon(ShopArt.pawIcon(18));
            buy.setHorizontalTextPosition(SwingConstants.LEADING);
            // With big text the two buttons would cut each other's words: then one stands above the other.
            buttons.add(buy,Accessibility.size(Accessibility.Size.TEXT_SIZE)>125?BorderLayout.NORTH:BorderLayout.LINE_END);
            buttons.add(wallet,BorderLayout.SOUTH);
            showWallet(help,buy,wallet);
        }
        buttons.add(apply,BorderLayout.CENTER);          // the main button stays the last one of the window
        bottom.add(buttons,BorderLayout.SOUTH);center.add(bottom,BorderLayout.SOUTH);
        root.add(center,BorderLayout.CENTER);
        AtomicBoolean correct=new AtomicBoolean(false),answered=new AtomicBoolean(false),submitting=new AtomicBoolean(false),bought=new AtomicBoolean(false);
        int[] choice = {-1}, automaticAnswer = {givenAnswer};
        Consumer<GameEvent.QuestionAnswered> showFeedback=result->{
            int selected=result.selected();
            center.neutral();
            choice[0]=selected;
            boolean success=result.correct();correct.set(success);
            for(int i=0;i<4;i++){
                radio[i].setEnabled(false);
                if(i==question.correctIndex()){Theme.foreground(radio[i],SUCCESS);radio[i].setFont(Theme.font(13,Font.BOLD));}
                else if(i==selected)Theme.foreground(radio[i],DANGER);
            }
            Theme.foreground(feedback,success?SUCCESS:DANGER);
            Messages.set(feedback,success?"✓  CORRECT!  MOVE "+question.movementReward()+" SQUARES FORWARD":
                 "✕  INCORRECT. MOVE "+question.movementReward()+" SQUARES BACK.");
            buy.setVisible(false);
            if(!bought.get()) wallet.setVisible(false);
            if(automaticAnswer[0]<0) voice.answered(success);
            explanation.setVisible(true);
            Messages.set(apply,"APPLY MOVEMENT & CONTINUE  →");
            fitToContent(dialog,owner);   // the explanation is now shown: grow to fit it, within the screen
            dialog.setLocationRelativeTo(owner);
            answered.set(true);
        };
        Runnable submit=()->{
            if(answered.get()){dialog.dispose();return;}
            if (submitting.get()) return;
            int selected=-1;for(int i=0;i<4;i++)if(radio[i].isSelected()){selected=i;break;}
            if(selected<0){Messages.set(feedback,"Please select A, B, C or D.");return;}
            if (session != null) {
                submitting.set(true);
                try {
                    session.submitAnswer(pending, selected, bought.get());
                } finally {
                    submitting.set(false);
                }
                if (!answered.get()) {
                    center.neutral();
                    var recorded = session.submittedAnswer(pending);
                    choice[0] = recorded.selected();
                    correct.set(recorded.correct());
                    for (JRadioButton option : radio) option.setEnabled(false);
                    Messages.set(feedback, recorded.correct() ? "Correct answer recorded." : "Incorrect answer recorded.");
                    Messages.set(apply, "APPLY MOVEMENT & CONTINUE  →");
                    answered.set(true);
                }
            } else if(commit!=null) {
                submitting.set(true);
                apply.setEnabled(false);
                for(var option:radio)option.setEnabled(false);
                var answer=new GameEvent.QuestionAnswered(question,selected,selected==question.correctIndex());
                commit.submit(selected,()->{
                    showFeedback.accept(answer);
                    Messages.set(apply,"OK");
                    apply.setEnabled(true);
                },dialog::dispose);
            } else showFeedback.accept(new GameEvent.QuestionAnswered(question,selected,selected==question.correctIndex()));
        };
        apply.addActionListener(e->submit.run());
        QuestionCurtain[] curtain={null};
        Runnable uncover=()->{
            if(curtain[0]==null || !curtain[0].closed()) return;
            curtain[0].open();
            fitToContent(dialog,owner);
            fitToContent(dialog,owner);                              // the texts know their height once they had their width
            dialog.setLocationRelativeTo(owner);
            dialog.getContentPane().requestFocusInWindow();          // the button that had it is gone
        };
        if(givenAnswer<0 && player!=null) curtain[0]=new QuestionCurtain(root,player,question.difficulty(),()->{
            uncover.run();
            voice.open(root);
        });
        GlobalHeader.install(dialog,root);dialog.setSize(670,600);dialog.setMinimumSize(new Dimension(580,420));
        if(curtain[0]!=null) TextScale.apply(dialog);                // larger buttons count for the height
        fitToContent(dialog,owner);
        Timer finish=new Timer(1450,event -> dialog.dispose());
        finish.setRepeats(false);
        Timer think=new Timer(850,event -> {
            radio[automaticAnswer[0]].setSelected(true);
            submit.run();
            if (answered.get()) finish.start();
        });
        think.setRepeats(false);
        Runnable answerByComputer=()->{
            uncover.run();
            for (JRadioButton option:radio) option.setEnabled(false);
            apply.setEnabled(false);
            buy.setVisible(false);
            wallet.setVisible(false);
            voice.computerAnswers();
            Theme.foreground(feedback,MUTED);
            Messages.set(feedback,"AI is thinking…");
            think.start();
        };
        if (givenAnswer>=0) answerByComputer.run();
        Consumer<model.AiLevel> takeOver=level->{
            if (automaticAnswer[0]>=0 || answered.get() || submitting.get() || !absence.canLeave().getAsBoolean()) return;
            automaticAnswer[0]=absence.takeOver().applyAsInt(level);
            answerByComputer.run();
        };
        // The computer answers this one question and the player goes on playing. The paws go only with the answer itself.
        Timer advise=new Timer(850,event->{
            boolean paid=false;
            try {
                paid=help.pay();
                if(paid) bought.set(true);
                else showWallet(help,buy,wallet);
            } catch(java.io.IOException failure) {
                Messages.set(wallet,"The payment did not work. No paws were taken.");
                buy.setEnabled(true);
            }
            submitting.set(false);
            if(paid) {
                Messages.set(wallet,"The AI answered. You paid "+help.price()+" paws.");
                radio[help.choose()].setSelected(true);
                submit.run();
            } else {
                for(var option:radio) option.setEnabled(true);
                Messages.set(feedback,"Select one answer to continue.");
            }
            apply.setEnabled(true);
        });
        advise.setRepeats(false);
        buy.addActionListener(e->{
            if(automaticAnswer[0]>=0 || answered.get() || submitting.get()) return;
            submitting.set(true);
            for(var option:radio) option.setEnabled(false);
            apply.setEnabled(false);
            buy.setEnabled(false);
            Theme.foreground(feedback,MUTED);
            Messages.set(feedback,"AI is thinking…");
            advise.start();
        });
        AbsenceWatch watch=absence==null?null:new AbsenceWatch(dialog,absence,feedback,curtain[0],takeOver,
                ()->automaticAnswer[0]>=0,answered::get,voice::speaking);
        dialog.setLocationRelativeTo(owner);
        GameFrame observer=session==null?null:(GameFrame)owner;
        if(observer!=null) observer.setQuestionFeedback(showFeedback);
        if(givenAnswer<0 && curtain[0]==null) voice.open(root);   // a covered question must not be heard either
        try { dialog.setVisible(true); } finally {
            voice.close();
            think.stop();
            advise.stop();
            finish.stop();
            if(watch!=null) watch.stop();
            if(observer!=null) observer.clearQuestionFeedback(showFeedback);
        }
        return new Result(choice[0],correct.get());
    }

    private static void showWallet(PaidAnswer help, JButton buy, JLabel line) {
        long paws=help.paws(),missing=help.price()-paws;
        buy.setEnabled(paws!=PaidAnswer.NO_WALLET && missing<=0);
        Messages.set(line,paws==PaidAnswer.NO_WALLET?"To use paws, choose a player name in Game Setup."
                :missing<=0?"You have "+paws+" paws. The AI knows the answer."
                :missing==1?"You need 1 more paw.":"You need "+missing+" more paws.");
        Messages.bind(buy,()->{
            buy.setText(Messages.get("LET AI ANSWER")+" · "+help.price());
            buy.getAccessibleContext().setAccessibleName(Messages.get("LET AI ANSWER")+", "+help.price()+" "+Messages.get("Paws"));
            buy.getAccessibleContext().setAccessibleDescription(line.getText());
        });
    }

    /** Asks a silent player whether they are still here, in the line above the buttons. A question has no time limit. */
    private static final class AbsenceWatch {
        private final IdleWatch watch;
        private final Timer timer;
        private final Runnable stopListening;
        private long last=Activity.now();

        AbsenceWatch(JDialog dialog,Absence absence,JLabel feedback,QuestionCurtain curtain,Consumer<model.AiLevel> takeOver,
                     java.util.function.BooleanSupplier computer,java.util.function.BooleanSupplier answered,
                     java.util.function.BooleanSupplier reading){
            watch=absence.watch();
            boolean[] wasAnswered={false};
            timer=new Timer(250,null);
            timer.addActionListener(e->{
                long now=Activity.now(),passed=now-last;last=now;
                if(computer.getAsBoolean()){timer.stop();return;}
                if(answered.getAsBoolean()!=wasAnswered[0]){wasAnswered[0]=true;watch.reset();}   // time to read the explanation
                if(reading.getAsBoolean()){watch.reset();return;}                // listening is not being away
                if(!dialog.isActive())return;
                var signal=watch.tick(passed);
                if(wasAnswered[0]){
                    // already answered: nobody has to decide anything, so the match simply goes on
                    if(signal!=IdleWatch.Signal.NONE)dialog.dispose();
                    return;
                }
                if(signal==IdleWatch.Signal.TAKE_OVER)takeOver.accept(model.AiLevel.SUBSTITUTE);
                else if(watch.asking()){
                    JLabel line=covered(curtain)?curtain.notice():feedback;
                    Theme.foreground(line,ACCENT);
                    Messages.set(line,absence.player()+", are you still here?"
                            +(absence.canLeave().getAsBoolean()?" The AI answers in "+watch.secondsLeft()+" seconds.":""));
                }
            });
            stopListening=Activity.listen(()->{
                // unlike the board, any sign of life here is an answer
                if(watch.asking() && !answered.getAsBoolean() && !computer.getAsBoolean()){
                    if(covered(curtain))Messages.set(curtain.notice(),"");
                    else{
                        Theme.foreground(feedback,MUTED);
                        Messages.set(feedback,"Select one answer to continue.");
                    }
                }
                watch.reset();
            });
            timer.start();
        }
        private static boolean covered(QuestionCurtain curtain){return curtain!=null && curtain.closed();}
        void stop(){timer.stop();stopListening.run();}
    }

    /**
     * Gives the dialog the height its content needs at its current width, so the question and all four
     * answers show without scrolling; on a small or scaled screen it stays inside the usable screen area
     * and only then the answers scroll.
     */
    private static void fitToContent(JDialog dialog, Window owner) {
        int width = Math.max(dialog.getWidth(), 640), height = dialog.getHeight();
        dialog.pack();                                  // makes the window real, so its title bar is measured too
        dialog.setSize(width, height);
        dialog.validate();                              // the text areas wrap at this width before they are measured
        GraphicsConfiguration screen = (owner != null ? owner : dialog).getGraphicsConfiguration();
        Rectangle bounds = screen.getBounds();
        Insets taskbar = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        int usable = bounds.height - taskbar.top - taskbar.bottom - 16;
        dialog.setSize(width, Math.min(dialog.getPreferredSize().height, usable));
        dialog.validate();
    }

    /** Shown in Hebrew mode when an imported or newly added question has no Hebrew version yet. */
    static final String NO_TRANSLATION = "This question has no Hebrew translation yet, so it is shown in English.";

    /** False only in Hebrew mode for a question with no Hebrew version. */
    static boolean translated(Question question) {
        return !Messages.isHebrew() || question.hebrew() != null;
    }

    /** English question text keeps its own direction inside a Hebrew window. */
    static ComponentOrientation contentOrientation(Question question) {
        return Messages.isHebrew() && question.hebrew() != null
                ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT;
    }

    private static String answerLabel(String text, boolean hebrew) {
        if (text.length() <= 64 && text.indexOf('\n') < 0 && text.indexOf('\r') < 0) return "  " + text;
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "<br>");
        return "<html><div style='width: 420px' align='" + (hebrew ? "right" : "left") + "'>"
                + escaped + "</div></html>";
    }
}
