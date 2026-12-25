package view;

import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class PrivacyModeTest {
    @Test void computerUsesItsOwnDisplayedChoice() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(()->{
            var owner=new JFrame();
            boolean old=FamilySettings.privateAnswers;
            try {
                FamilySettings.privateAnswers=true;
                owner.setSize(900,700);
                owner.setVisible(true);
                var question=new Question("ai",Difficulty.EASY,"Test","Choose one",
                        List.of("B","C","D","A"),3,"A");
                assertEquals(new QuestionDialog.Result(1,false),QuestionDialog.askRecorded(owner,question,1));
                assertEquals(new QuestionDialog.Result(3,true),QuestionDialog.askRecorded(owner,question,3));
            } finally {owner.dispose();FamilySettings.privateAnswers=old;}
        });
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void teamFeedbackWaitsForSaveAndFailedSaveReturnsNoAnswer(boolean saved) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(()->{
            var owner=new JFrame();
            boolean old=FamilySettings.privateAnswers;
            var timer=new Timer(100,null);
            var error=new AtomicReference<Throwable>();
            int[] writes={0};
            try {
                FamilySettings.privateAnswers=true;
                owner.setSize(900,700);
                owner.setVisible(true);
                var question=new Question("team",Difficulty.EASY,"Test","Pick two",
                        List.of("1","2","3","4"),1,"Two");
                timer.addActionListener(e->{
                    var modal=GameDialog.top(owner);
                    if(modal==null)return;
                    try {
                        var buttons=find(modal,JButton.class);
                        var options=find(modal,JRadioButton.class);
                        if(writes[0]==0){
                            options.get(1).doClick(0);
                            var submit=buttons.stream().filter(b->Messages.get("CHECK ANSWER").equals(b.getText()))
                                    .findFirst().orElseThrow();
                            submit.doClick(0);
                            assertFalse(submit.isEnabled());
                            assertNotNull(options.get(1).getSelectedIcon());
                            submit.doClick(0);
                        } else {
                            assertNull(options.get(1).getSelectedIcon());
                            buttons.stream().filter(b->Messages.get("OK").equals(b.getText()))
                                    .findFirst().orElseThrow().doClick(0);
                        }
                    } catch(Throwable t){error.set(t);modal.dispose();}
                });
                timer.start();
                var answer=QuestionDialog.askTeam(owner,question,(index,success,failed)->{
                    writes[0]++;
                    assertEquals(1,index);
                    SwingUtilities.invokeLater(saved?success:failed);
                });
                if(error.get()!=null)throw new AssertionError(error.get());
                assertEquals(1,writes[0]);
                assertEquals(new QuestionDialog.Result(saved?1:-1,saved),answer);
            } finally {
                timer.stop();
                owner.dispose();
                FamilySettings.privateAnswers=old;
            }
        });
    }

    @Test void isolatedSettingsRoundTrip() throws Exception {
        var prefs=java.util.prefs.Preferences.userRoot().node("/com/cheetahludo/tests/"+java.util.UUID.randomUUID());
        boolean old=FamilySettings.privateAnswers;
        try {
            FamilySettings.store(prefs);
            prefs.remove("privateAnswers");
            FamilySettings.load(prefs);
            assertFalse(FamilySettings.privateAnswers);
            FamilySettings.privateAnswers=true;
            FamilySettings.store(prefs);
            prefs.flush();
            FamilySettings.privateAnswers=false;
            FamilySettings.load(prefs);
            assertTrue(FamilySettings.privateAnswers);
        } finally {
            FamilySettings.privateAnswers=old;
            prefs.removeNode();
        }
    }
    @Test void keyboardSelectionRemainsAccessibleAndVisuallyNeutral() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var group = new ButtonGroup();
            var options = new JRadioButton[]{new JRadioButton("A"),new JRadioButton("B")};
            for(var button:options)group.add(button);
            var feedback = new JLabel();
            QuestionDialog.conceal(options,feedback);
            assertNull(group.getSelection());
            for(var button:options){
                button.getActionMap().get("pressed").actionPerformed(new java.awt.event.ActionEvent(button,0,"SPACE"));
                button.getActionMap().get("released").actionPerformed(new java.awt.event.ActionEvent(button,0,"SPACE"));
                assertTrue(button.isSelected());
                assertNotNull(button.getIcon());
                assertSame(button.getIcon(),button.getSelectedIcon());
                assertTrue(button.getAccessibleContext().getAccessibleStateSet()
                        .contains(javax.accessibility.AccessibleState.CHECKED));
            }
            assertFalse(options[0].isSelected());
        });
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void changeThenConfirmDisplayedIndex(boolean hebrew) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            var owner = new JFrame();
            boolean language = Messages.isHebrew(), privacy = FamilySettings.privateAnswers;
            var failure = new AtomicReference<Throwable>();
            var timer = new Timer(80,null);
            try {
                Messages.apply(hebrew);
                FamilySettings.privateAnswers = true;
                var question = new Question("q",Difficulty.EASY,"Test","Choose three",
                        List.of("4","1","3","2"),2,"Three",
                        new QuestionTranslation("בחרו שלוש",List.of("ארבע","אחת","שלוש","שתיים"),"שלוש"));
                owner.setSize(900,700);
                owner.setVisible(true);
                long end = System.nanoTime()+6_000_000_000L;
                timer.addActionListener(e -> {
                    for(var window:owner.getOwnedWindows()){
                        if(!(window instanceof JDialog dialog)||!dialog.isShowing())continue;
                        try {
                            assertTrue(System.nanoTime()<end);
                            var radios = find(dialog,JRadioButton.class);
                            assertEquals(4,radios.size());
                            var check = find(dialog,JButton.class).stream().filter(b->Messages.get("CHECK ANSWER")
                                    .equals(b.getText())).findFirst().orElseThrow();
                            check.doClick(0);
                            assertTrue(radios.get(1).isEnabled());
                            radios.get(1).doClick(0);
                            radios.get(2).doClick(0);
                            assertNotNull(radios.get(2).getIcon());
                            assertSame(radios.get(2).getSelectedIcon(),radios.get(2).getIcon());
                            check.doClick(0);
                            assertNull(radios.get(2).getIcon());
                            assertFalse(radios.get(2).isEnabled());
                            check.doClick(0);
                        } catch(Throwable t) {
                            failure.set(t);
                            dialog.dispose();
                        }
                    }
                });
                timer.start();
                var result = QuestionDialog.askRecorded(owner,question,-1);
                if(failure.get()!=null)throw new AssertionError(failure.get());
                assertEquals(2,result.selected());
                assertTrue(result.correct());
            } finally {
                timer.stop();
                owner.dispose();
                FamilySettings.privateAnswers = privacy;
                Messages.apply(language);
            }
        });
    }

    private static <T> List<T> find(Container root,Class<T> type){
        var result = new ArrayList<T>();
        for(Component c:root.getComponents()){
            if(type.isInstance(c)) result.add(type.cast(c));
            if(c instanceof Container nested) result.addAll(find(nested,type));
        }
        return result;
    }
}
