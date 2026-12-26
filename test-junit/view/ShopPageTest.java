package view;

import database.*;
import model.*;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class ShopPageTest {
    @TempDir Path dir;

    private static <T> T edt(Callable<T> action) throws Exception {
        var task=new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static <T> T find(Container parent, Class<T> type, String name) {
        for (var c : parent.getComponents()) {
            if (type.isInstance(c) && (name==null || name.equals(c.getName()))) return type.cast(c);
            if (c instanceof Container nested) {
                T child = find(nested,type,name);
                if (child!=null) return child;
            }
        }
        return null;
    }

    private static void await(Callable<Boolean> condition) throws Exception {
        for (int i=0;i<150;i++) {
            if (edt(condition)) return;
            Thread.sleep(40);
        }
        fail("Timed out waiting for shop state");
    }

    private static void answerPurchase(JFrame frame,String answer) throws Exception {
        await(() -> GameDialog.top(frame)!=null && !GameDialog.top(frame).isPage());
        edt(() -> {
            button(GameDialog.top(frame),answer).doClick(0);
            return null;
        });
        await(() -> GameDialog.top(frame)==null);
    }

    @Test void swingPurchaseKeyboardThemesAndLanguage() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var db = new DatabaseManager(dir);
        var store = new ProfileStore(db);
        var player = store.create("Ana");
        store.create("Ben");
        var rewards = new RewardStore(db);
        rewards.prepare(UUID.randomUUID(),"line",Map.of(player.id(),50L));
        rewards.recover(java.util.List.of("line"));
        boolean he=Messages.isHebrew(), dark=Theme.isDarkMode();
        var window = edt(() -> {
            Messages.apply(false);
            var frame=new JFrame();
            frame.setContentPane(new ShopPage(store));
            frame.setSize(1200,800);
            frame.setVisible(true);
            return frame;
        });
        try {
            await(() -> find(window,JButton.class,"EARS")!=null && find(window,JButton.class,"EARS").isEnabled());
            SwingUtilities.invokeLater(() -> find(window,JButton.class,"EARS").doClick(0));
            answerPurchase(window,"Cancel");
            assertEquals(50,store.profiles().get(0).paws());
            assertTrue(store.profiles().get(0).owned().isEmpty());
            edt(() -> {
                for (ShopItem item:ShopItem.values()) {
                    var card=find(window,JButton.class,item.name());
                    var bar=find(window,JProgressBar.class,item.name());
                    if (item.price>50) {
                        assertNull(card);
                        assertNotNull(bar);
                        assertEquals(50,bar.getValue());
                        assertEquals(item.price,bar.getMaximum());
                        assertEquals((item.price-50)+" MORE PAWS",bar.getString());
                    } else {
                        assertNull(bar);
                        assertTrue(card.isEnabled());
                    }
                    String description=(bar==null?card:bar).getAccessibleContext().getAccessibleName();
                    assertTrue(description.contains(item.label));
                    assertTrue(description.contains(item.price+" PAWS"));
                }
                var button=find(window,JButton.class,"EARS");
                assertEquals("BUY",button.getText());
                assertNull(find(window,JButton.class,"CROWN"));
                assertTrue(button.isFocusable());
                var key=KeyStroke.getKeyStroke("SPACE");
                Object press=button.getInputMap().get(key);
                assertNotNull(press);
                button.getActionMap().get(press).actionPerformed(new java.awt.event.ActionEvent(button,0,""));
                Object release=button.getInputMap().get(KeyStroke.getKeyStroke("released SPACE"));
                SwingUtilities.invokeLater(() -> button.getActionMap().get(release)
                        .actionPerformed(new java.awt.event.ActionEvent(button,0,"")));
                return null;
            });
            answerPurchase(window,"BUY");
            await(() -> "WEAR".equals(find(window,JButton.class,"EARS").getText()));
            edt(() -> { find(window,JButton.class,"EARS").doClick(); return null; });
            await(() -> "WEARING".equals(find(window,JButton.class,"EARS").getText()));
            assertEquals(25,store.profiles().get(0).paws());
            assertEquals(ShopItem.EARS,store.profiles().get(0).equipped());
            for (boolean rtl : new boolean[]{true,false}) for (boolean night : new boolean[]{true,false}) {
                edt(() -> {
                    Theme.applyAppearance(night);
                    Messages.apply(rtl);
                    window.setSize(night?900:1280,night?650:850);
                    window.validate();
                    var item=find(window,JButton.class,"EARS");
                    assertTrue(item.getWidth()>0);
                    assertEquals(!rtl,item.getComponentOrientation().isLeftToRight());
                    assertEquals(rtl?"בשימוש":"WEARING",item.getText());
                    return null;
                });
            }
            edt(() -> {
                button(window,"Original Look").doClick(0);
                return null;
            });
            await(() -> "WEAR".equals(find(window,JButton.class,"EARS").getText()));
            assertNull(store.profiles().get(0).equipped());
            assertEquals(25,store.profiles().get(0).paws());
            edt(() -> {
                find(window,JComboBox.class,null).setSelectedIndex(1);
                assertNull(find(window,JButton.class,"EARS"));
                assertEquals("25 MORE PAWS",find(window,JProgressBar.class,"EARS").getString());
                return null;
            });
        } finally {
            edt(() -> { window.dispose(); Messages.apply(he); Theme.applyAppearance(dark); return null; });
        }
    }

    @Test void queueAndComputerClearIdentity() throws Exception {
        var store = new ProfileStore(new DatabaseManager(dir));
        var profile=store.create("Ben");
        edt(() -> {
            var name = new JTextField();
            var control = new JComboBox<>(AiLevel.values());
            var selector = new ProfileSelector(name,control);
            selector.setShop(store);
            selector.regular(true);
            selector.select(profile);
            assertEquals(profile,selector.selected());
            name.setText("Waiting player");
            assertNull(selector.selected());
            selector.select(profile);
            control.setSelectedItem(AiLevel.EASY);
            assertNull(selector.selected());
            return null;
        });
    }

    @Test void manualNameMatchesOnlyAvailableExactProfilesWithoutWriting() throws Exception {
        var store=new ProfileStore(new DatabaseManager(dir));
        var first=store.create("Robin");
        var ids=new ArrayList<UUID>();
        for (int i=0;i<7;i++) ids.add(store.create("Name "+i).id());
        store.used(ids);
        var values=store.profiles();
        edt(() -> {
            var name=new JTextField();
            var selector=new ProfileSelector(name,new JComboBox<>(AiLevel.values()));
            selector.setShop(store);
            selector.regular(true);
            selector.bind(p -> !p.id().equals(ids.get(5)),s -> {});
            selector.saved(values);
            assertNull(selector.selected());
            name.setText("NAME");
            assertNull(selector.selected());
            name.setText("Name 5");
            assertNull(selector.selected());
            name.setText("Name 6");
            assertEquals(ids.get(6),selector.selected().id());
            name.setText("");
            assertNull(selector.selected());
            name.setText(" robin ");
            assertEquals(first.id(),selector.selected().id());
            selector.guest();
            assertNull(selector.selected());
            name.setText("New user");
            assertNull(selector.selected());
            return null;
        });
        assertEquals(values,store.profiles());
    }

    @Test void menuAndManualProfileStayInGameWindow() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        DatabaseManager.start(dir);
        var history = new HistoryRepository(dir.resolve("history.csv"));
        var player=history.shop().create("Ana");
        var frame=edt(() -> {
            var game=new GameFrame();
            new controller.GameController(game,new GameEngine(new BoardRepository()),history,new Random(1));
            game.setSize(900,680);
            game.showMainMenu();
            game.setVisible(true);
            return game;
        });
        try {
            SwingUtilities.invokeLater(() -> button(frame,"CHEETAH SHOP").doClick());
            await(() -> GameDialog.top(frame)!=null && find(frame,JProgressBar.class,"EARS")!=null);
            edt(() -> {
                assertTrue(GameDialog.top(frame).isPage());
                assertSame(frame,SwingUtilities.getWindowAncestor(find(frame,ShopPage.class,null)));
                var firstCard=find(frame,JProgressBar.class,"EARS");
                assertEquals(firstCard.getHeight(),firstCard.getVisibleRect().height);
                assertTrue(firstCard.getHeight()>0);
                GameDialog.top(frame).goBack();
                return null;
            });
            await(() -> GameDialog.top(frame)==null);
            SwingUtilities.invokeLater(() -> button(frame,"CHEETAH SHOP").doClick(0));
            await(() -> GameDialog.top(frame)!=null && find(frame,JProgressBar.class,"EARS")!=null);
            edt(() -> {
                assertNull(button(frame,"Create Profile"));
                var page=find(frame,ShopPage.class,null);
                assertEquals(player,find(page,JComboBox.class,null).getSelectedItem());
                GameDialog.top(frame).goBack();
                return null;
            });
            await(() -> GameDialog.top(frame)==null);
            edt(() -> { frame.showSetup(); return null; });
            var selector=edt(() -> find(frame,ProfileSelector.class,null));
            assertTrue(edt(selector::isShowing));
            edt(() -> {
                var name=find(selector.getParent(),JTextField.class,null);
                assertTrue(name.isShowing());
                name.setText(" ana ");
                return null;
            });
            await(() -> player.equals(selector.selected()));
            edt(() -> { selector.doClick(0); assertNull(GameDialog.top(frame)); return null; });
            await(() -> selector.explicitGuest() && selector.selected()==null);
            edt(() -> { selector.doClick(0); return null; });
            await(() -> player.equals(selector.selected()));
            edt(() -> { frame.showMainMenu(); return null; });
            assertEquals(0,history.shop().profiles().get(0).paws());
        } finally {
            edt(() -> {
                if (GameDialog.top(frame)!=null) GameDialog.top(frame).dispose();
                frame.dispose();
                return null;
            });
        }
    }

    @Test void emptyShopCannotCreateOrBuy() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var store=new ProfileStore(new DatabaseManager(dir));
        var loaded=new CountDownLatch(1);
        var frame=edt(() -> {
            var f=new JFrame();
            var page=new ShopPage(store);
            find(page,JComboBox.class,null).addPropertyChangeListener("model",e -> loaded.countDown());
            f.setContentPane(page);
            f.setSize(900,680);
            f.setVisible(true);
            return f;
        });
        try {
            assertTrue(loaded.await(6,TimeUnit.SECONDS));
            edt(() -> {
                assertNull(button(frame,"Create Profile"));
                var selector=find(frame,JComboBox.class,null);
                assertEquals(0,selector.getItemCount());
                assertFalse(selector.isEnabled());
                for (var item:ShopItem.values()) {
                    var buy=find(frame,JButton.class,item.name());
                    assertFalse(buy.isEnabled());
                    buy.doClick(0);
                }
                assertNull(GameDialog.top(frame));
                return null;
            });
            assertTrue(store.profiles().isEmpty());
        } finally { edt(() -> { frame.dispose(); return null; }); }
    }

    @Test void freshSetupCreatesOnlyAfterConfirmationAndReopensEmptyWallet() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var root=dir.resolve(".cheetah-ludo");
        assertFalse(java.nio.file.Files.exists(root));
        DatabaseManager.start(root);
        var history=new HistoryRepository(root.resolve("history.csv"));
        history.reconcile();
        assertTrue(history.readEntries().isEmpty());
        assertTrue(history.shop().profiles().isEmpty());
        var starts=new ArrayList<SetupDialog.Config>();
        var frame=edt(() -> {
            var page=new SetupPage(() -> {},starts::add);
            page.setShop(history.shop());
            var f=new JFrame();
            f.setContentPane(page);
            f.setSize(1200,800);
            f.setVisible(true);
            find(page,JTextField.class,null).setText("Alex");
            return f;
        });
        try {
            assertTrue(history.shop().profiles().isEmpty());
            var second=edt(() -> {
                var first=find(frame,ProfileSelector.class,null);
                var rows=first.getParent().getParent().getParent();
                return find((Container)rows.getComponent(1),JTextField.class,null);
            });
            edt(() -> { second.setText("Ａlex"); return null; });
            SwingUtilities.invokeLater(() -> button(frame,"PROCEED TO FIRST PLAYER ROLL   →").doClick(0));
            await(() -> GameDialog.top(frame)!=null);
            edt(() -> {
                var dialog=GameDialog.top(frame);
                assertNull(button(dialog,"Create Profile"));
                button(dialog,"OK").doClick(0);
                second.setText("Player 2");
                return null;
            });
            await(() -> GameDialog.top(frame)==null);
            assertTrue(edt(starts::isEmpty));
            assertTrue(history.shop().profiles().isEmpty());
            SwingUtilities.invokeLater(() -> button(frame,"PROCEED TO FIRST PLAYER ROLL   →").doClick(0));
            await(() -> starts.size()==1 || GameDialog.top(frame)!=null);
            assertNull(edt(() -> GameDialog.top(frame)));
            assertEquals(1,edt(starts::size));
            var config=edt(() -> starts.get(0));
            assertEquals(1,config.profiles().size());
            var profile=config.profiles().values().iterator().next();
            assertEquals("Alex",profile.name());
            assertEquals(0,profile.paws());
            assertEquals(0,profile.wins());
            assertTrue(profile.owned().isEmpty());
            assertNull(profile.equipped());
            DatabaseManager.start(root);
            assertEquals(java.util.List.of(profile),history.shop().profiles());
            assertTrue(history.readEntries().isEmpty());
        } finally {
            edt(() -> {
                if (GameDialog.top(frame)!=null) GameDialog.top(frame).dispose();
                frame.dispose();
                return null;
            });
        }
    }

    @Test void setupChangesOwnedLooksWithoutPayment() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        DatabaseManager.start(dir);
        var history=new HistoryRepository(dir.resolve("history.csv"));
        var shop=history.shop();
        var profile=shop.create("Robin");
        var rewards=new RewardStore(DatabaseManager.forFile(dir.resolve("history.csv")));
        rewards.prepare(UUID.randomUUID(),"fund",Map.of(profile.id(),65L));
        rewards.recover(java.util.List.of("fund"));
        shop.buy(profile.id(),ShopItem.EARS);
        var ready=shop.buy(profile.id(),ShopItem.HAT);
        var frame=edt(() -> {
            var game=new GameFrame();
            new controller.GameController(game,new GameEngine(new BoardRepository()),history,new Random(1));
            game.setSize(900,680);
            game.showSetup();
            game.setVisible(true);
            return game;
        });
        try {
            var selector=edt(() -> find(frame,ProfileSelector.class,null));
            edt(() -> {
                var name=find(selector.getParent(),JTextField.class,null);
                assertTrue(name.isShowing());
                name.setText(" robin ");
                return null;
            });
            await(() -> ready.equals(selector.selected()));
            edt(() -> {
                var details=find(frame,ProfileDetails.class,null);
                assertTrue(details.isShowing());
                assertTrue(find(details,JTextArea.class,null).getText().contains("Robin"));
                var combo=find(details,JComboBox.class,null);
                assertEquals(3,combo.getItemCount());
                combo.setSelectedIndex(2);
                return null;
            });
            await(() -> selector.selected()!=null && selector.selected().equipped()==ShopItem.HAT);
            assertEquals(ShopItem.HAT,shop.profiles().get(0).equipped());
            edt(() -> {
                find(find(frame,ProfileDetails.class,null),JComboBox.class,null).setSelectedIndex(0);
                return null;
            });
            await(() -> selector.selected()!=null && selector.selected().equipped()==null);
            assertEquals(ready,shop.profiles().get(0));
        } finally { edt(() -> { frame.dispose(); return null; }); }
    }

    private static JButton button(Container parent,String text) {
        for (var child : parent.getComponents()) {
            if (child instanceof JButton b && b.isShowing() && Messages.get(text).equals(b.getText())) return b;
            if (child instanceof Container nested) {
                var found=button(nested,text);
                if (found!=null) return found;
            }
        }
        return null;
    }

    private int[] render(int hero, int size, ShopItem item) {
        var image = new BufferedImage(200,200,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try { BoardPanel.paintDressed(g,hero,Color.BLUE,100,100,size,false,1,item); }
        finally { g.dispose(); }
        return image.getRGB(0,0,200,200,null,0,200);
    }

    @Test void switchingDuringPendingPurchaseCannotSendASecondRequest() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var db=new DatabaseManager(dir);
        var store=new ProfileStore(db);
        var first=store.create("Ana");
        var second=store.create("Ben");
        var rewards=new RewardStore(db);
        rewards.prepare(UUID.randomUUID(),"fund",Map.of(first.id(),100L,second.id(),50L));
        rewards.recover(java.util.List.of("fund"));
        var started=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var delayed=new ProfileRepository() {
            public java.util.List<PlayerProfile> profiles() throws java.io.IOException { return store.profiles(); }
            public PlayerProfile create(String name) { throw new AssertionError(); }
            public java.util.List<PlayerProfile> resolveNames(java.util.List<String> names) { throw new AssertionError(); }
            public PlayerProfile wear(UUID id,ShopItem item) { throw new AssertionError(); }
            public PlayerProfile buy(UUID id,ShopItem item) throws java.io.IOException {
                started.countDown();
                try { if (!release.await(10,TimeUnit.SECONDS)) throw new java.io.IOException(); }
                catch (InterruptedException e) { throw new java.io.IOException(e); }
                return store.buy(id,item);
            }
        };
        var frame=edt(() -> {
            var f=new JFrame();
            f.setContentPane(new ShopPage(delayed));
            f.setSize(960,700);
            f.setVisible(true);
            return f;
        });
        try {
            await(() -> find(frame,JButton.class,"EARS")!=null && find(frame,JButton.class,"EARS").isEnabled());
            var old=edt(() -> find(frame,JButton.class,"EARS"));
            SwingUtilities.invokeLater(() -> old.doClick(0));
            answerPurchase(frame,"BUY");
            edt(() -> {
                old.doClick(0);
                assertFalse(find(frame,JButton.class,"HAT").isEnabled());
                find(frame,JComboBox.class,null).setSelectedIndex(1);
                old.doClick(0);
                assertTrue(find(frame,JButton.class,"HAT").isEnabled());
                return null;
            });
            assertTrue(started.await(4,TimeUnit.SECONDS));
            release.countDown();
            await(() -> {
                var combo=find(frame,JComboBox.class,null);
                return ((PlayerProfile)combo.getItemAt(0)).owned().contains(ShopItem.EARS);
            });
            assertEquals(second.id(),edt(() -> ((PlayerProfile)find(frame,JComboBox.class,null).getSelectedItem()).id()));
            assertEquals(75,store.profiles().get(0).paws());
            assertEquals(50,store.profiles().get(1).paws());
        } finally {
            release.countDown();
            edt(() -> { frame.dispose(); return null; });
        }
    }

    @Test void largestFontKeepsControlsVisibleAtMinimumWindowSize() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var db=new DatabaseManager(dir);
        var store=new ProfileStore(db);
        var id=store.create("Ana").id();
        var rewards=new RewardStore(db);
        rewards.prepare(UUID.randomUUID(),"fund",Map.of(id,25L));
        rewards.recover(java.util.List.of("fund"));
        store.buy(id,ShopItem.EARS);
        store.wear(id,ShopItem.EARS);
        var previous=Accessibility.size(Accessibility.Size.TEXT_SIZE);
        var frame=edt(() -> {
            Accessibility.set(Accessibility.Size.TEXT_SIZE,175);
            var f=new JFrame();
            f.setContentPane(new ShopPage(store));
            f.setSize(890,670);
            f.setVisible(true);
            return f;
        });
        try {
            await(() -> button(frame,"Original Look")!=null);
            edt(() -> {
                frame.validate();
                assertNull(button(frame,"Create Profile"));
                for (var label:java.util.List.of("Original Look")) {
                    var control=button(frame,label);
                    assertEquals(control.getHeight(),control.getVisibleRect().height);
                    assertTrue(control.getWidth()>=control.getFontMetrics(control.getFont()).stringWidth(control.getText()));
                }
                return null;
            });
        } finally {
            edt(() -> { frame.dispose(); Accessibility.set(Accessibility.Size.TEXT_SIZE,previous); return null; });
        }
    }

    @Test void sixLooksOnFourHeroesAtBothSizes() {
        for (int hero=0;hero<4;hero++) for (int size : new int[]{18,95}) {
            var plain=render(hero,size,null);
            for (var item : ShopItem.values()) {
                var dressed=render(hero,size,item);
                assertFalse(Arrays.equals(plain,dressed),item+" hero "+hero+" size "+size);
                assertArrayEquals(dressed,render(hero,size,item));
                assertArrayEquals(plain,render(hero,size,null));
            }
        }
    }
}
