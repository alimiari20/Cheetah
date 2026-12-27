package view;

import database.*;
import model.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Predicate;
import javax.swing.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

/** The shop page while it loads, fails, moves and changes its size, and who gets a profile in the setup. */
class ShopBehaviourTest {
    @TempDir Path dir;
    private boolean hebrew, dark, reduced;
    private JFrame frame;

    /** Profiles in memory; a purchase or the whole list can fail. */
    private static final class Players implements ProfileRepository {
        private final List<PlayerProfile> all=new ArrayList<>();
        private volatile boolean unreadable, readOnly;
        private Players add(String name,long paws,ShopItem... owned) {
            all.add(new PlayerProfile(UUID.randomUUID(),name,paws,Set.of(owned),null));
            return this;
        }
        @Override public synchronized List<PlayerProfile> profiles() throws IOException {
            if (unreadable) throw new IOException("unreadable");
            return List.copyOf(all);
        }
        @Override public PlayerProfile create(String name) { throw new AssertionError(); }
        @Override public List<PlayerProfile> resolveNames(List<String> names) { throw new AssertionError(); }
        @Override public PlayerProfile buy(UUID id,ShopItem item) throws IOException {
            return change(id,p -> {
                var owned=new HashSet<>(p.owned());
                owned.add(item);
                return new PlayerProfile(id,p.name(),p.paws()-item.price,owned,p.equipped());
            });
        }
        @Override public PlayerProfile wear(UUID id,ShopItem item) throws IOException {
            return change(id,p -> new PlayerProfile(id,p.name(),p.paws(),p.owned(),item));
        }
        private synchronized PlayerProfile change(UUID id,java.util.function.UnaryOperator<PlayerProfile> how) throws IOException {
            if (readOnly) throw new IOException("read only");
            for (int i=0;i<all.size();i++) if (all.get(i).id().equals(id)) {
                all.set(i,how.apply(all.get(i)));
                return all.get(i);
            }
            throw new AssertionError();
        }
    }

    @BeforeEach void remember() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        edt(() -> {
            hebrew=Messages.isHebrew();
            dark=Theme.isDarkMode();
            reduced=FamilySettings.reduced;
            FamilySettings.reduced=false;
            Messages.apply(false);
            return null;
        });
    }

    @AfterEach void restore() throws Exception {
        edt(() -> {
            if (frame!=null) {
                if (GameDialog.top(frame)!=null) GameDialog.top(frame).dispose();
                frame.dispose();
            }
            FamilySettings.reduced=reduced;
            Messages.apply(hebrew);
            Theme.applyAppearance(dark);
            return null;
        });
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        var task=new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        try { return task.get(); }
        catch (ExecutionException e) {
            if (e.getCause() instanceof Error error) throw error;
            throw e;
        }
    }

    private static void await(String what,Callable<Boolean> condition) throws Exception {
        for (int i=0;i<150;i++) {
            if (edt(condition)) return;
            Thread.sleep(40);
        }
        fail("Timed out waiting for "+what);
    }

    private static <T extends Component> List<T> all(Container parent,Class<T> type,Predicate<T> wanted) {
        var found=new ArrayList<T>();
        for (var child : parent.getComponents()) {
            if (type.isInstance(child) && wanted.test(type.cast(child))) found.add(type.cast(child));
            if (child instanceof Container nested) found.addAll(all(nested,type,wanted));
        }
        return found;
    }

    private JButton look(ShopItem item) {
        var found=all(frame,JButton.class,b -> item.name().equals(b.getName()));
        return found.isEmpty() ? null : found.get(0);
    }
    private JButton button(Container parent,String text) {
        var found=all(parent,JButton.class,b -> b.isShowing() && Messages.get(text).equalsIgnoreCase(b.getText()));
        return found.isEmpty() ? null : found.get(0);
    }
    private boolean shows(String text) { return !all(frame,JLabel.class,l -> l.isShowing() && text.equals(l.getText())).isEmpty(); }

    private ShopPage open(ProfileRepository shop,int width,int height) throws Exception {
        return edt(() -> {
            frame=new JFrame();
            var page=new ShopPage(shop);
            frame.setContentPane(page);
            frame.setSize(width,height);
            frame.setVisible(true);
            return page;
        });
    }

    private void answer(String text) throws Exception {
        await("a question",() -> GameDialog.top(frame)!=null && button(GameDialog.top(frame),text)!=null);
        edt(() -> { button(GameDialog.top(frame),text).doClick(0); return null; });
        await("the end of the question",() -> GameDialog.top(frame)==null);
    }

    private void buy(ShopItem item) throws Exception {
        SwingUtilities.invokeLater(() -> look(item).doClick(0));
        answer("BUY");
    }

    @Test void aNameThatIsAlsoAWordOfTheGameIsNotTranslated() throws Exception {
        edt(() -> { Messages.apply(true); return null; });
        assertNotEquals("Wins",edt(() -> Messages.get("Wins")));
        open(new Players().add("Wins",0),1300,850);
        await("the name",() -> shows("Wins"));
        assertTrue(edt(() -> shows(Messages.get("Wins"))),"the title of the number is still translated");
    }

    @Test void aListThatCannotBeReadIsNotAnEmptyShop() throws Exception {
        var players=new Players();
        players.unreadable=true;
        open(players,1300,850);
        await("the message",() -> GameDialog.top(frame)!=null);
        edt(() -> {
            assertFalse(all(GameDialog.top(frame),Component.class,c -> text(c)
                    .contains("Unable to load the players")).isEmpty());
            assertTrue(shows("Players are unavailable"));
            assertFalse(shows("No players yet"));
            for (var item : ShopItem.values()) assertFalse(look(item).isEnabled());
            return null;
        });
    }

    private static String text(Component c) {
        if (c instanceof javax.swing.text.JTextComponent area) return area.getText();
        return c instanceof JLabel label && label.getText()!=null ? label.getText() : "";
    }

    @Test void aFailedPurchaseSaysSoAndKeepsThePaws() throws Exception {
        var players=new Players().add("Robin",30);
        players.readOnly=true;
        var page=open(players,1300,850);
        await("the player",() -> look(ShopItem.EARS)!=null && look(ShopItem.EARS).isEnabled());
        buy(ShopItem.EARS);
        await("the message",() -> GameDialog.top(frame)!=null);
        edt(() -> {
            assertFalse(all(GameDialog.top(frame),Component.class,c -> text(c)
                    .contains("Unable to save the change")).isEmpty());
            assertNull(page.motion().buying());
            assertTrue(shows("30"));
            return null;
        });
        answer("OK");
        players.readOnly=false;
        assertTrue(edt(() -> look(ShopItem.EARS).isEnabled()),"the purchase can be tried again");
        buy(ShopItem.EARS);
        await("the purchase",() -> "WEAR".equals(look(ShopItem.EARS).getText()));
        assertEquals(5,players.profiles().get(0).paws());
    }

    @Test void pawsFlyOnlyAfterThePurchaseIsSaved() throws Exception {
        var players=new Players().add("Robin",60);
        var page=open(players,1300,850);
        await("the player",() -> look(ShopItem.EARS)!=null && look(ShopItem.EARS).isEnabled());
        buy(ShopItem.EARS);
        await("the flying paws",() -> page.motion().buying()==ShopItem.EARS);
        assertEquals(35,players.profiles().get(0).paws());
        assertFalse(edt(() -> look(ShopItem.EARS).isEnabled()),"no second purchase while the paws fly");
        await("the arrival",() -> page.motion().buying()==null);
        edt(() -> {
            assertEquals("WEAR",look(ShopItem.EARS).getText());
            assertTrue(shows("35"));
            return null;
        });
        assertEquals(Set.of(ShopItem.EARS),players.profiles().get(0).owned());
    }

    @Test void anotherPlayerOrAClosedPageEndsTheAnimation() throws Exception {
        var players=new Players().add("Robin",200).add("Casey",10);
        var page=open(players,1300,850);
        await("the player",() -> look(ShopItem.EARS)!=null && look(ShopItem.EARS).isEnabled());
        buy(ShopItem.EARS);
        await("the flying paws",() -> page.motion().buying()!=null);
        edt(() -> {
            all(frame,JComboBox.class,c -> true).get(0).setSelectedIndex(1);
            assertNull(page.motion().buying());
            assertEquals("Hi Casey!",page.motion().words());
            assertTrue(shows("Casey"));
            assertTrue(shows("10"),"the wallet belongs to the chosen player");
            all(frame,JComboBox.class,c -> true).get(0).setSelectedIndex(0);
            assertEquals("WEAR",look(ShopItem.EARS).getText());
            return null;
        });
        buy(ShopItem.HAT);
        await("the flying paws",() -> page.motion().buying()!=null);
        edt(() -> { frame.setVisible(false); return null; });
        assertNull(edt(() -> page.motion().buying()));
        edt(() -> { frame.setVisible(true); return null; });
        assertEquals(135,players.profiles().get(0).paws());
        assertEquals(Set.of(ShopItem.EARS,ShopItem.HAT),players.profiles().get(0).owned());
    }

    @Test void reducedMotionShowsEveryChangeAtOnce() throws Exception {
        FamilySettings.reduced=true;
        var page=open(new Players().add("Robin",25),1300,850);
        await("the player",() -> look(ShopItem.EARS)!=null && look(ShopItem.EARS).isEnabled());
        var first=edt(() -> picture(page));
        Thread.sleep(300);
        assertArrayEquals(first,edt(() -> picture(page)),"nothing moves");
        buy(ShopItem.EARS);
        await("the purchase",() -> "WEAR".equals(look(ShopItem.EARS).getText()));
        assertNull(edt(() -> page.motion().buying()));
    }

    private static int[] picture(JComponent page) {
        var image=new BufferedImage(page.getWidth(),page.getHeight(),BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        page.paint(g);
        g.dispose();
        return image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth());
    }

    @Test void theClockDrivesEveryMovement() {
        var motion=new ShopMotion();
        motion.freeze(10);
        assertEquals(0,motion.hovered(ShopItem.HAT));
        motion.hover(ShopItem.HAT);
        motion.shake(ShopItem.CROWN);
        motion.dress(null,ShopItem.EARS,"Looks great!");
        assertNull(motion.words(),"the words wait for the hero");
        motion.freeze(10.2);
        assertTrue(motion.hovered(ShopItem.HAT)>0 && motion.hovered(ShopItem.HAT)<1);
        assertEquals(8,motion.lift(ShopItem.HAT),.01);
        assertNotEquals(0,motion.shaking(ShopItem.CROWN));
        assertTrue(motion.size(ShopItem.EARS)>1);
        assertTrue(motion.dressing()<.5);
        motion.freeze(10.5);
        assertEquals("Looks great!",motion.words());
        assertEquals(0,motion.shaking(ShopItem.CROWN));
        motion.freeze(13);
        assertNull(motion.words());
        assertEquals(1,motion.dressing());
        assertEquals(0,motion.jump());

        motion.pay(ShopItem.HAT,new Point(),new Point(100,100));
        assertEquals(20+36,motion.wallet(20),"the first of ten paws leaves at once");
        assertFalse(motion.paid());
        motion.freeze(13.8);
        assertEquals(20,motion.wallet(20));
        motion.freeze(13+ShopMotion.PAYING+.01);
        assertTrue(motion.paid());
        motion.receive("All yours!");
        assertNull(motion.buying());
        assertEquals("All yours!",motion.words());
        motion.leave(ShopItem.HAT);
        assertEquals(0,motion.lift(ShopItem.HAT));
    }

    @Test void missingPawsShakeTheCardWithoutAQuestion() throws Exception {
        var players=new Players().add("Robin",10);
        var page=open(players,1300,850);
        await("the player",() -> !all(frame,JProgressBar.class,b -> "CROWN".equals(b.getName())).isEmpty());
        edt(() -> {
            var bar=all(frame,JProgressBar.class,b -> "CROWN".equals(b.getName())).get(0);
            assertTrue(bar.isFocusable());
            Object key=bar.getInputMap().get(KeyStroke.getKeyStroke("SPACE"));
            bar.getActionMap().get(key).actionPerformed(new java.awt.event.ActionEvent(bar,0,""));
            assertEquals("140 more paws!",page.motion().words());
            assertNull(GameDialog.top(frame));
            return null;
        });
        assertEquals(10,players.profiles().get(0).paws());
    }

    @Test void theSmallestWindowShowsTwoLooksBesideEachOtherInBothDirections() throws Exception {
        open(new Players().add("Robin",500),890,670);
        await("the player",() -> look(ShopItem.EARS)!=null && look(ShopItem.EARS).isEnabled());
        for (boolean rtl : new boolean[]{false,true}) for (boolean night : new boolean[]{false,true}) edt(() -> {
            Messages.apply(rtl);
            Theme.applyAppearance(night);
            frame.validate();
            frame.validate();
            Point first=SwingUtilities.convertPoint(look(ShopItem.EARS),0,0,frame);
            Point second=SwingUtilities.convertPoint(look(ShopItem.HAT),0,0,frame);
            assertEquals(first.y,second.y);
            assertEquals(rtl,first.x>second.x);
            for (var item : List.of(ShopItem.EARS,ShopItem.HAT)) {
                var button=look(item);
                assertEquals(button.getSize(),button.getVisibleRect().getSize());
                assertTrue(button.getFontMetrics(button.getFont()).stringWidth(button.getText())<button.getWidth());
            }
            return null;
        });
    }

    @Test void everyCardHeroIsDrawnWithItsLook() {
        Object[][] cards={{ShopSprites.LANCER,ShopItem.EARS},{ShopSprites.KNIGHT,ShopItem.HAT},{ShopSprites.ARCHER,ShopItem.STARS},
                {ShopSprites.LANCER,ShopItem.CAPE},{ShopSprites.KNIGHT,ShopItem.ARMOUR},{ShopSprites.WIZARD,ShopItem.CROWN}};
        for (var card : cards) {
            var plain=ShopSprites.hero((int)card[0],null,false);
            var dressed=ShopSprites.hero((int)card[0],(ShopItem)card[1],false);
            int changed=0;
            for (int y=0;y<ShopSprites.HEIGHT;y++) for (int x=0;x<ShopSprites.WIDTH;x++)
                if (plain.getRGB(x,y)!=dressed.getRGB(x,y)) changed++;
            assertTrue(changed>40,card[1]+" changed "+changed);
        }
        for (var item : ShopItem.values()) assertNotNull(ShopSprites.hero(ShopSprites.LANCER,item,true),"the room shows every look");
    }

    // ---- the setup

    @Test void theSeatSaysWhatAnUnknownNameBecomes() throws Exception {
        var robin=new Players().add("Robin",0);
        edt(() -> {
            var name=new JTextField("Player 1");
            var control=new JComboBox<>(AiLevel.values());
            var selector=new ProfileSelector(name,control);
            selector.setShop(robin);
            selector.regular(true);
            selector.saved(robin.all);
            assertEquals("Guest",selector.getText());
            name.setText("Casey");
            assertEquals("New player",selector.getText());
            name.setText("robin");
            assertEquals("Profile",selector.getText());
            name.setText("  ");
            assertEquals("Guest",selector.getText());
            name.setText("Casey");
            selector.doClick(0);
            assertEquals("Guest ✓",selector.getText());
            selector.doClick(0);
            assertEquals("New player",selector.getText());
            control.setSelectedItem(AiLevel.HARD);
            assertEquals("Guest",selector.getText());
            assertFalse(selector.isEnabled());
            return null;
        });
    }

    private List<SetupDialog.Config> setup(ProfileRepository shop,PlayerQueue queue) throws Exception {
        var starts=new ArrayList<SetupDialog.Config>();
        edt(() -> {
            var page=new SetupPage(() -> {},starts::add,queue);
            page.setShop(shop);
            frame=new JFrame();
            frame.setContentPane(page);
            frame.setSize(1300,850);
            frame.setVisible(true);
            all(page,JTextField.class,f -> f.isShowing()).get(0).setText("Casey");
            return null;
        });
        return starts;
    }
    private void proceed() { SwingUtilities.invokeLater(() -> button(frame,"PROCEED TO FIRST PLAYER ROLL   →").doClick(0)); }

    @Test void aGuestOrAComputerSeatNeverGetsAProfile() throws Exception {
        var store=new ProfileStore(new DatabaseManager(dir));
        var starts=setup(store,new PlayerQueue());
        edt(() -> { all(frame,ProfileSelector.class,s -> s.isShowing()).get(0).doClick(0); return null; });
        proceed();
        await("the match",() -> starts.size()==1);
        assertTrue(starts.get(0).profiles().isEmpty());
        edt(() -> {
            var selector=all(frame,ProfileSelector.class,s -> s.isShowing()).get(0);
            selector.doClick(0);
            assertEquals("New player",selector.getText());
            // the second seat plays, the first one is a computer
            var control=all(selector.getParent().getParent(),JComboBox.class,c -> c.getItemAt(0) instanceof AiLevel).get(0);
            control.setSelectedItem(AiLevel.EASY);
            return null;
        });
        proceed();
        await("the second match",() -> starts.size()==2);
        assertTrue(starts.get(1).profiles().isEmpty());
        assertTrue(store.profiles().isEmpty());
    }

    @Test void decliningTheWaitingPlayersCreatesNoProfile() throws Exception {
        var store=new ProfileStore(new DatabaseManager(dir));
        var queue=new PlayerQueue();
        assertEquals(PlayerQueue.Result.ADDED,queue.add("Casey",List.of()));
        var starts=setup(store,queue);
        proceed();
        answer("No");
        assertTrue(edt(starts::isEmpty));
        assertTrue(store.profiles().isEmpty());
        proceed();
        answer("Yes");
        await("the match",() -> starts.size()==1);
        assertEquals("Casey",store.profiles().get(0).name());
        assertEquals(0,store.profiles().get(0).paws());
    }
}
