package view;

import controller.GameController;
import model.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class BonusWorkflowTest {
    @org.junit.jupiter.api.Test
    void teamStartConsumesOnlyConfirmedNamesAndRematchResetsRotation(@TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        String prior=System.getProperty("user.home");
        try {
            Theme.preferences(); // Java keeps the folder of the first use, which must not be the temporary home
            System.setProperty("user.home",home.toString());
            database.DatabaseManager.start(home.resolve(".cheetah-ludo"));
            SwingUtilities.invokeAndWait(()->{
                Theme.install();
                var frame=new GameFrame();
                var setup=new D13MatchSetup(frame.waitingPlayers);
                setup.fields[0].setText("Ada");
                setup.teamFields[0].setText("Blue sky");
                frame.waitingPlayers.add("Ada",List.of());
                frame.waitingPlayers.add("Noa",List.of());
                var first=new TeamMatch(setup.names(),setup.colors(),setup.membership(),setup.controls(),setup.teamNames());
                var bank=new QuestionBank(new Random(42));
                bank.next(Difficulty.EASY);
                var mode=new D13Mode(frame,first,bank);
                try {
                    frame.setVisible(true);
                    mode.start(false);
                    awaitSave(mode);
                    assertEquals(List.of("Noa"),frame.waitingPlayers.snapshot());
                    var restart=D13Mode.class.getDeclaredMethod("newMatch");
                    restart.setAccessible(true);
                    restart.invoke(mode);
                    awaitSave(mode);
                    var saved=new HistoryRepository().teamEntries(false);
                    assertEquals(2,saved.size());
                    assertNotEquals(saved.get(0).getProperty("id"),saved.get(1).getProperty("id"));
                    long complete=bank.all().stream().filter(q->q.difficulty()==Difficulty.EASY).count();
                    assertEquals(List.of(complete-1,complete),saved.stream()
                            .map(p->Long.parseLong(p.getProperty("remaining.EASY.count"))).sorted().toList());
                    for(var state:saved){
                        var restored=TeamMatch.restore(state);
                        assertEquals(first.names,restored.names);
                        assertEquals(first.teamNames,restored.teamNames);
                        assertEquals(first.colors,restored.colors);
                        assertEquals(first.membership,restored.membership);
                        assertEquals(first.controls,restored.controls);
                    }
                    assertEquals(List.of("Noa"),frame.waitingPlayers.snapshot());
                } catch(Exception failure){throw new AssertionError(failure);}
                finally {mode.close();frame.dispose();}
            });
        } finally {System.setProperty("user.home",prior);}
    }

    private static void awaitSave(D13Mode mode){
        var loop=Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long deadline=System.nanoTime()+10_000_000_000L;
        var timer=new Timer(30,e->{
            if(!mode.isBusy()||System.nanoTime()>deadline)loop.exit();
        });
        timer.start();
        try{loop.enter();}finally{timer.stop();}
        assertFalse(mode.isBusy(),"Opening save did not complete");
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void queueConfirmationCancellationAndStart(boolean hebrew,@TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(()->{
            Theme.install();
            boolean oldLanguage=Messages.isHebrew(), oldTheme=Theme.isDarkMode();
            boolean oldPrivacy=FamilySettings.privateAnswers;
            Messages.apply(hebrew);
            Theme.applyAppearance(hebrew);
            FamilySettings.privateAnswers=true;
            var frame=new GameFrame();
            var driver=new Timer(60,null);
            var problem=new AtomicReference<Throwable>();
            try {
                var controller=new GameController(frame,new GameEngine(new BoardRepository()),
                        new HistoryRepository(home.resolve("history.csv")),new Random(173));
                frame.setSize(hebrew?1280:1100,hebrew?850:740);
                frame.setVisible(true);
                controller.newGame();
                var setup=find(frame,SetupPage.class).get(0);
                var privacy=find(setup,JCheckBox.class).stream().filter(b->Messages.get(
                        "Privacy mode: hide my answer until confirmation").equals(
                                b.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                assertTrue(privacy.isSelected());
                assertNotNull(privacy.getAccessibleContext().getAccessibleDescription());
                var queue=frame.waitingPlayers;
                String name=hebrew?"נועה":"Ada";
                int[] step={0};
                long deadline=System.nanoTime()+15_000_000_000L;
                driver.setCoalesce(false);
                driver.addActionListener(e->{
                    var dialog=GameDialog.top(frame);
                    if(dialog==null)return;
                    try {
                        if(problem.get()!=null || System.nanoTime()>deadline)fail("Unexpected modal at "+step[0]);
                        switch(step[0]){
                            case 0 -> {
                                var panel=find(dialog,PlayerQueuePanel.class).get(0);
                                var input=find(panel,JTextField.class).get(0);
                                input.setText(name);
                                button(panel,"Add player").doClick(0);
                                assertEquals(List.of(name),queue.snapshot());
                                step[0]++;
                                button(panel,"Use seat").doClick(0);
                            }
                            case 1,3 -> {
                                step[0]++;
                                button(dialog,"Yes").doClick(0);
                            }
                            case 2 -> {
                                step[0]++;
                                dialog.goBack();
                            }
                            case 4 -> {
                                step[0]++;
                                dialog.goBack();
                            }
                            case 5 -> {
                                step[0]++;
                                button(dialog,"Yes").doClick(0);
                            }
                            case 6 -> {
                                var roll=dialog.getRootPane().getActionMap().get("rollDie");
                                assertNotNull(roll);
                                roll.actionPerformed(new java.awt.event.ActionEvent(dialog,0,"ENTER"));
                            }
                            default -> fail();
                        }
                    } catch(Throwable t) {
                        problem.compareAndSet(null,t);
                        dialog.dispose();
                    }
                });
                driver.start();
                button(setup,"Waiting players").doClick(0);
                if(problem.get()!=null)throw new AssertionError(problem.get());
                assertEquals(3,step[0]);
                assertEquals(name,find(setup,JTextField.class).get(0).getText());
                var proceed=button(setup,"PROCEED TO FIRST PLAYER ROLL   →");
                proceed.doClick(0);
                if(problem.get()!=null)throw new AssertionError(problem.get());
                assertEquals(5,step[0]);
                assertFalse(frame.isGameVisible());
                assertEquals(List.of(name),queue.snapshot());
                proceed.doClick(0);
                if(problem.get()!=null)throw new AssertionError(problem.get());
                assertEquals(6,step[0]);
                assertTrue(frame.isGameVisible());
                assertTrue(queue.snapshot().isEmpty());
                assertTrue(FamilySettings.privateAnswers);
            } finally {
                driver.stop();
                frame.dispose();
                Messages.apply(oldLanguage);
                Theme.applyAppearance(oldTheme);
                FamilySettings.privateAnswers=oldPrivacy;
            }
        });
    }

    private static JButton button(Container root,String text) {
        return find(root,JButton.class).stream().filter(b->Messages.get(text).equals(b.getText()))
                .findFirst().orElseThrow(()->new AssertionError(text));
    }

    private static <T> List<T> find(Container root,Class<T> type) {
        var result=new ArrayList<T>();
        for(Component c:root.getComponents()){
            if(type.isInstance(c))result.add(type.cast(c));
            if(c instanceof Container child)result.addAll(find(child,type));
        }
        return result;
    }
}
