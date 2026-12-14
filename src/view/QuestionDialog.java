package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;

import model.GameEvent;
import model.GameSession;
import model.Question;

import java.awt.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Neon question modal: choose, submit, see outcome, then apply movement. */
public final class QuestionDialog {
    public record Result(int selected, boolean correct) {}
    private QuestionDialog(){}
    public static boolean ask(JFrame owner,Question question){
        return ask(owner,question,-1);
    }
    public static boolean ask(JFrame owner,Question question,int automaticAnswer){
        return askRecorded(owner,question,automaticAnswer).correct();
    }
    public static Result askRecorded(JFrame owner,Question question,int automaticAnswer){
        return askRecorded(owner, question, automaticAnswer, null, null);
    }
    public static Result askRecorded(GameFrame owner, GameSession session,
                                     GameSession.PendingQuestion pending, int automaticAnswer) {
        return askRecorded(owner, pending.question(), automaticAnswer, session, pending);
    }
    private static Result askRecorded(JFrame owner, Question question, int automaticAnswer,
                                      GameSession session, GameSession.PendingQuestion pending) {
        JDialog dialog=new JDialog(owner,"QUESTION SQUARE",true);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(0,8));
        root.setBorder(new EmptyBorder(12,24,14,24));
        JPanel heading=UiKit.transparent(new GridLayout(3,1,0,2));
        heading.add(UiKit.title("?  QUESTION CHALLENGE",24));
        heading.add(UiKit.sub(question.category()+"  •  "+question.difficulty().name()+" QUESTION"));
        heading.add(UiKit.sub("Correct: +"+question.movementReward()+" squares     Incorrect: -"+question.movementReward()+" squares"));
        root.add(heading,BorderLayout.NORTH);
        JPanel center=new UiKit.GlassCard(new BorderLayout(0,9));center.setBorder(new EmptyBorder(12,16,14,16));
        JTextArea prompt=UiKit.area(question.text(),2);prompt.setEditable(false);prompt.setFocusable(false);   // at least two lines; a longer question grows the box
        Messages.bind(prompt, () -> prompt.setText(question.prompt(Messages.isHebrew())));
        prompt.setFont(Theme.font(17,Font.BOLD));
        center.add(prompt,BorderLayout.NORTH);
        JPanel answers=UiKit.transparent(new GridLayout(4,1,0,6));
        JRadioButton[] radio=new JRadioButton[4];ButtonGroup group=new ButtonGroup();
        for(int i=0;i<4;i++){
            int index=i;
            JRadioButton option=new JRadioButton();
            radio[i]=option;
            Messages.bind(option, () -> {
                boolean hebrew = Messages.isHebrew();
                String label = (char)((hebrew ? 'א' : 'A') + index) + "    " + question.answers(hebrew).get(index);
                option.setText(answerLabel(label, hebrew));
                option.getAccessibleContext().setAccessibleName(label);
            });
            Theme.background(radio[i],SECONDARY);Theme.foreground(radio[i],TEXT);
            radio[i].setFont(Theme.font(13,Font.PLAIN));radio[i].setFocusPainted(false);
            radio[i].setOpaque(true);radio[i].setBorder(new EmptyBorder(9,10,9,10));
            group.add(radio[i]);answers.add(radio[i]);
        }
        var answerScroll = new JScrollPane(answers);
        answerScroll.setBorder(BorderFactory.createEmptyBorder());
        answerScroll.setOpaque(false);
        answerScroll.getViewport().setOpaque(false);
        answerScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        answerScroll.getVerticalScrollBar().setUnitIncrement(16);
        center.add(answerScroll,BorderLayout.CENTER);
        JLabel feedback=Theme.label("Select one answer to continue.",12,Font.BOLD,MUTED);
        JTextArea explanation=UiKit.area("",2);explanation.setEditable(false);explanation.setFocusable(false);
        Messages.bind(explanation, () -> explanation.setText(question.rationale(Messages.isHebrew())));
        explanation.setVisible(false);
        JPanel bottom=UiKit.transparent(new BorderLayout(0,8));
        bottom.add(feedback,BorderLayout.NORTH);bottom.add(explanation,BorderLayout.CENTER);
        JButton apply=Theme.button("CHECK ANSWER",true);
        bottom.add(apply,BorderLayout.SOUTH);center.add(bottom,BorderLayout.SOUTH);
        root.add(center,BorderLayout.CENTER);
        AtomicBoolean correct=new AtomicBoolean(false),answered=new AtomicBoolean(false),submitting=new AtomicBoolean(false);
        int[] choice = {-1};
        Consumer<GameEvent.QuestionAnswered> showFeedback=result->{
            int selected=result.selected();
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
                    session.submitAnswer(pending, selected);
                } finally {
                    submitting.set(false);
                }
                if (!answered.get()) {
                    var recorded = session.submittedAnswer(pending);
                    choice[0] = recorded.selected();
                    correct.set(recorded.correct());
                    for (JRadioButton option : radio) option.setEnabled(false);
                    Messages.set(feedback, recorded.correct() ? "Correct answer recorded." : "Incorrect answer recorded.");
                    Messages.set(apply, "APPLY MOVEMENT & CONTINUE  →");
                    answered.set(true);
                }
            } else showFeedback.accept(new GameEvent.QuestionAnswered(question,selected,selected==question.correctIndex()));
        };
        apply.addActionListener(e->submit.run());
        GlobalHeader.install(dialog,root);dialog.setSize(670,600);dialog.setMinimumSize(new Dimension(580,420));
        fitToContent(dialog,owner);
        Timer finish=new Timer(1450,event -> dialog.dispose());
        finish.setRepeats(false);
        Timer think=new Timer(850,event -> {
            radio[automaticAnswer].setSelected(true);
            submit.run();
            if (answered.get()) finish.start();
        });
        think.setRepeats(false);
        if (automaticAnswer>=0) {
            for (JRadioButton option:radio) option.setEnabled(false);
            apply.setEnabled(false);
            Messages.set(feedback,"AI is thinking…");
            think.start();
        }
        dialog.setLocationRelativeTo(owner);
        GameFrame observer=session==null?null:(GameFrame)owner;
        if(observer!=null) observer.setQuestionFeedback(showFeedback);
        try { dialog.setVisible(true); } finally {
            think.stop();
            finish.stop();
            if(observer!=null) observer.clearQuestionFeedback(showFeedback);
        }
        return new Result(choice[0],correct.get());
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

    private static String answerLabel(String text, boolean hebrew) {
        if (text.length() <= 64 && text.indexOf('\n') < 0 && text.indexOf('\r') < 0) return "  " + text;
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "<br>");
        return "<html><div style='width: 420px' align='" + (hebrew ? "right" : "left") + "'>"
                + escaped + "</div></html>";
    }
}
