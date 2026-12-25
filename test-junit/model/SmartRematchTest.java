package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.GameFrame;
import view.SetupDialog;
import view.Theme;
import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class SmartRematchTest {
    @Test void resultButtonStartsOnceAndKeepsReplayAndWaitingList(@TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            var driver = new Timer(60,null);
            try {
                var history = new HistoryRepository(home.resolve("history.csv"));
                class Draws extends Random {
                    int draw;
                    @Override public int nextInt(int limit) { return draw++ % limit; }
                }
                var draws = new Draws();
                var controller = new GameController(frame,new GameEngine(new BoardRepository()),history,draws);
                frame.setVisible(true);
                var config = new SetupDialog.Config(Difficulty.EASY,List.of("Ada","Ben"),
                        List.of(PlayerColor.RED,PlayerColor.BLUE),List.of(AiLevel.HUMAN,AiLevel.HARD));
                var start = GameController.class.getDeclaredMethod("startSession", SetupDialog.Config.class,
                        int.class,List.class);
                start.setAccessible(true);
                start.invoke(controller,config,0,List.of());
                frame.showGame();
                var sessions = GameController.class.getDeclaredField("session");
                sessions.setAccessible(true);
                var old = (GameSession)sessions.get(controller);
                var waiting = GameFrame.class.getDeclaredField("waitingPlayers");
                waiting.setAccessible(true);
                var queue = (PlayerQueue)waiting.get(frame);
                assertEquals(PlayerQueue.Result.ADDED,queue.add("Lana",config.players()));
                var bank = GameController.class.getDeclaredField("questions");
                bank.setAccessible(true);
                var previous = (QuestionBank)bank.get(controller);
                previous.next(Difficulty.EASY);
                int finish = old.board().path(PlayerColor.RED).size()-1;
                var pieces = old.current().pieces();
                pieces.subList(0,3).forEach(piece->piece.place(old.board(),finish));
                pieces.get(3).place(old.board(),finish-1);
                draws.draw=0;
                frame.render(old);
                controller.roll();
                assertTrue(old.legalPieceIds().contains(pieces.get(3).id()));
                long until = System.nanoTime()+12_000_000_000L;
                int[] clicked={0};
                driver.setCoalesce(false);
                driver.addActionListener(e->{
                    for(var window:frame.getOwnedWindows()){
                        if(!(window instanceof JDialog dialog)||!dialog.isShowing())continue;
                        if(System.nanoTime()>until){dialog.dispose();continue;}
                        var roll=dialog.getRootPane().getActionMap().get("rollDie");
                        if(roll!=null)roll.actionPerformed(new java.awt.event.ActionEvent(dialog,0,"ENTER"));
                        else if(clicked[0]==0){
                            JButton button=rematchButton(dialog);
                            if(button!=null){
                                clicked[0]++;
                                button.doClick(0);
                                button.doClick(0);
                            }
                        }
                    }
                });
                driver.start();
                controller.selectPiece(pieces.get(3).id());
                assertEquals(1,clicked[0]);
                assertEquals(GameSession.Phase.FINISHED,old.phase());
                assertNotSame(old,sessions.get(controller));
                assertFalse(controller.rematch(old));
                assertEquals(List.of("Lana"),queue.snapshot());
                assertNotSame(previous,bank.get(controller));
                var remaining=new java.util.Properties();
                ((QuestionBank)bank.get(controller)).checkpoint(remaining);
                assertEquals(previous.all().stream().filter(q->q.difficulty()==Difficulty.EASY).count(),
                        Long.parseLong(remaining.getProperty("remaining.EASY.count")));
                var controls=GameController.class.getDeclaredField("playerControls");
                controls.setAccessible(true);
                assertEquals(java.util.Map.of(PlayerColor.RED,AiLevel.HUMAN,PlayerColor.BLUE,AiLevel.HARD),
                        controls.get(controller));
                var entries=history.readEntries();
                assertEquals(1,entries.size());
                assertTrue(new ReplayRepository(history).load(entries.get(0)).isPresent());
            } catch(Exception ex){throw new AssertionError(ex);}
            finally {driver.stop();frame.dispose();}
        });
    }

    private static JButton rematchButton(java.awt.Container parent){
        for(var child:parent.getComponents()){
            if(child instanceof JButton button && view.Messages.get("Rematch").equals(button.getText()))return button;
            if(child instanceof java.awt.Container nested){
                JButton found=rematchButton(nested);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void staleAndCancelledStartsCannotReplaceTheSession(boolean cooperative,@TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            var driver = new Timer(60, e -> {});
            try {
                var history = new HistoryRepository(home.resolve("history.csv"));
                var controller = new GameController(frame, new GameEngine(new BoardRepository()), history,
                        new Random() {
                            int n;
                            @Override public int nextInt(int limit) { return n++ % limit; }
                        });
                var seats = new SetupDialog.Config(Difficulty.EASY, List.of("Ada", "Ben"),
                        List.of(PlayerColor.RED, PlayerColor.BLUE), List.of(AiLevel.HUMAN, AiLevel.HUMAN),cooperative);
                frame.setVisible(true);
                var start = GameController.class.getDeclaredMethod("startSession", SetupDialog.Config.class,
                        int.class, List.class);
                start.setAccessible(true);
                start.invoke(controller, seats, 0, List.of());
                frame.showGame();
                var field = GameController.class.getDeclaredField("session");
                field.setAccessible(true);
                var old = (GameSession) field.get(controller);
                assertFalse(controller.rematch(old));
                old.phase(GameSession.Phase.FINISHED);
                old.scheduleUltraBoost();
                old.pendingExtraRolls(2);
                var finished = GameController.class.getDeclaredField("handledCompletion");
                finished.setAccessible(true);
                finished.set(controller, old);
                boolean[] cancel = {true};
                long until = System.nanoTime() + 12_000_000_000L;
                driver.addActionListener(e -> {
                    for (var window : frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                        if (cancel[0] || System.nanoTime() > until) {
                            dialog.dispatchEvent(new java.awt.event.WindowEvent(dialog,
                                    java.awt.event.WindowEvent.WINDOW_CLOSING));
                            continue;
                        }
                        var action = dialog.getRootPane().getActionMap().get("rollDie");
                        if (action != null) action.actionPerformed(new java.awt.event.ActionEvent(dialog, 0, "ENTER"));
                    }
                });
                driver.start();
                assertFalse(controller.rematch(old));
                assertSame(old, field.get(controller));
                cancel[0] = false;
                assertTrue(controller.rematch(old));
                assertFalse(controller.rematch(old));
                var fresh = (GameSession) field.get(controller);
                assertNotSame(old, fresh);
                assertEquals(cooperative,fresh.cheetah()!=null);
                if(cooperative){
                    assertNotSame(old.cheetah(),fresh.cheetah());
                    assertEquals(CheetahHunt.lives(seats.difficulty()),fresh.cheetah().livesLeft());
                }
                // The winning opening roll rotates turn order, including both names and colors.
                var retained = GameController.class.getDeclaredField("startingSeats");
                retained.setAccessible(true);
                assertEquals(seats, retained.get(controller));
                assertEquals(2, fresh.players().size());
                assertEquals("Ada", fresh.findPlayer(PlayerColor.RED).name());
                assertEquals("Ben", fresh.findPlayer(PlayerColor.BLUE).name());
                assertEquals(List.of("Ben","Ada"), fresh.players().stream().map(Player::name).toList());
                assertEquals(List.of(PlayerColor.BLUE,PlayerColor.RED), fresh.players().stream().map(Player::color).toList());
                assertEquals(1, fresh.turn());
                assertEquals(GameSession.Phase.ROLL, fresh.phase());
                assertNull(fresh.dice());
                assertFalse(fresh.isUltraNextRoll());
                assertEquals(0, fresh.pendingExtraRolls());
                assertTrue(fresh.ranking().isEmpty());
                assertTrue(history.readEntries().isEmpty());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            } finally {
                driver.stop();
                frame.dispose();
            }
        });
    }
}
