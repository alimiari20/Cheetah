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
        @Override public boolean hasPin(UUID id) { return true; }
        @Override public PurchaseResult buy(UUID id,ShopItem item,char[] pin,char[] confirmation) throws IOException {
            return new PurchaseResult(change(id,p -> {
                var owned=new HashSet<>(p.owned());
                owned.add(item);
                return new PlayerProfile(id,p.name(),p.paws()-item.price,owned,p.equipped());
            }),true);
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
        await("masked PIN",() -> GameDialog.top(frame)!=null &&
                !all(GameDialog.top(frame),JPasswordField.class,f -> f.isShowing()).isEmpty());
        edt(() -> {
            var fields=all(GameDialog.top(frame),JPasswordField.class,f -> f.isShowing());
            assertEquals(1,fields.size());
            assertTrue(fields.get(0).echoCharIsSet());
            fields.get(0).setText("0172");
            return null;
        });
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
        int[] first,later=edt(() -> picture(page));
        int tries=0;
        do {                                                      // a slow computer may still be opening the page
            first=later;
            Thread.sleep(300);
            later=edt(() -> picture(page));
        } while (!Arrays.equals(first,later) && ++tries<10);
        assertArrayEquals(first,later,"nothing moves");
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

    private static String line(ProfileSelector selector) {
        return selector.isVisible() ? selector.getText().substring(1) : "";     // after the mark of the direction
    }

    @Test void theLineUnderANameSaysWhoPlays() throws Exception {
        var robin=new Players().add("Robin",85);
        edt(() -> {
            var name=new JTextField("Player 1");
            var control=new JComboBox<>(AiLevel.values());
            var selector=new ProfileSelector(name,control);
            selector.setShop(robin);
            selector.regular(true);
            selector.saved(robin.all);
            assertEquals("",line(selector),"a default name is never saved");
            name.setText("Casey");
            assertEquals("New player, starts with 0 paws",line(selector));
            assertNull(selector.selected());
            name.setText(" robin ");
            assertEquals("Robin already plays here, 85 paws. Not you? Choose another name.",line(selector));
            assertEquals("Robin",selector.selected().name());
            Messages.apply(true);
            selector.refresh();
            assertTrue(line(selector).startsWith("Robin כבר משחק כאן, 85"),line(selector));
            Messages.apply(false);
            selector.refresh();
            name.setText("  ");
            assertEquals("",line(selector));
            name.setText("Robin");
            control.setSelectedItem(AiLevel.HARD);
            assertEquals("",line(selector));
            assertNull(selector.selected());
            control.setSelectedItem(AiLevel.HUMAN);
            selector.regular(false);
            assertEquals("",line(selector),"only the regular game has profiles");
            return null;
        });
    }

    @Test void theListFollowsTheTypedLetters() throws Exception {
        var players=new Players().add("Raghad",0).add("רון",0).add("رنا",0).add("Omar",0).add("Rami",0).add("Lana",0).add("Noa",0);
        edt(() -> {
            var name=new JTextField("Player 1");
            var selector=new ProfileSelector(name,new JComboBox<>(AiLevel.values()));
            selector.setShop(players);
            selector.regular(true);
            selector.saved(players.all);
            java.util.function.Function<String,List<String>> typed=text -> {
                name.setText(text);
                return selector.matches().stream().map(PlayerProfile::name).toList();
            };
            assertEquals(List.of("Raghad","רון","رنا","Omar","Rami"),typed.apply(""),"the five last players");
            assertEquals(typed.apply(""),typed.apply("Player 1"));
            assertEquals(List.of("Raghad","Rami"),typed.apply("rA"));
            assertEquals(List.of("Raghad"),typed.apply("rag"));
            assertEquals(List.of(),typed.apply("amar"),"only the beginning counts");
            assertEquals(List.of("רון"),typed.apply("ר"));
            assertEquals(List.of("رنا"),typed.apply("ر"));
            selector.bind(p -> !p.name().equals("Rami"),() -> {});
            assertEquals(List.of("Raghad"),typed.apply("ra"),"a name of another seat is not offered");
            return null;
        });
    }

    private static void press(JTextField field,int key) {
        field.dispatchEvent(new java.awt.event.KeyEvent(field,java.awt.event.KeyEvent.KEY_PRESSED,0,0,key,
                java.awt.event.KeyEvent.CHAR_UNDEFINED));
    }
    private boolean listOpen() { return !all(frame.getLayeredPane(),JList.class,Component::isShowing).isEmpty(); }

    @Test void aNameIsChosenWithTheArrowsAndBelongsToOneSeat() throws Exception {
        setup(new Players().add("Robin",85).add("Alex",10));
        var fields=edt(() -> all(frame,JTextField.class,JTextField::isShowing));
        var seats=edt(() -> all(frame,ProfileSelector.class,s -> true));
        edt(() -> {
            fields.get(0).setText("");
            all(frame,SetupPage.class,p -> true).get(0).setPreviewProvider((board,colors) -> null);   // the page is entered
            return null;
        });
        await("the saved names",() -> seats.get(0).matches().size()==2);
        edt(() -> {
            press(fields.get(0),java.awt.event.KeyEvent.VK_DOWN);
            assertTrue(listOpen());
            press(fields.get(0),java.awt.event.KeyEvent.VK_ESCAPE);
            assertFalse(listOpen());
            assertEquals("",fields.get(0).getText());
            press(fields.get(0),java.awt.event.KeyEvent.VK_DOWN);
            press(fields.get(0),java.awt.event.KeyEvent.VK_DOWN);
            press(fields.get(0),java.awt.event.KeyEvent.VK_ENTER);
            assertFalse(listOpen());
            assertEquals("Alex",fields.get(0).getText());
            assertEquals("Alex",seats.get(0).selected().name());

            assertEquals(List.of("Robin"),seats.get(1).matches().stream().map(PlayerProfile::name).toList());
            fields.get(1).setText("alex");
            assertNull(seats.get(1).selected());
            assertEquals("Alex is already chosen for another player.",line(seats.get(1)));
            fields.get(0).setText("Robin");
            assertEquals("Alex",seats.get(1).selected().name(),"the name is free again");
            return null;
        });
    }

    @Test void theLineDoesNotChangeTheColumnsOfTheSetup() throws Exception {
        setup(new Players().add("Robin",85));
        var fields=edt(() -> all(frame,JTextField.class,JTextField::isShowing));
        var seats=edt(() -> all(frame,ProfileSelector.class,s -> true));
        edt(() -> {
            // One size on every computer: high enough for the four lines, or a scroll bar would take some of the width.
            var page=frame.getContentPane();
            page.setSize(1300,1300);
            fields.get(0).setText("Player 1");
            page.validate();
            var before=fields.get(0).getSize();
            for (int i=0;i<4;i++) fields.get(i).setText("Robin the "+i);
            page.validate();
            for (int i=0;i<4;i++) {
                assertTrue(seats.get(i).isShowing());
                assertEquals(before,fields.get(i).getSize());
            }
            assertNull(button(frame,"Guest"));
            return null;
        });
    }

    private List<SetupDialog.Config> setup(ProfileRepository shop) throws Exception {
        var starts=new ArrayList<SetupDialog.Config>();
        edt(() -> {
            var page=new SetupPage(() -> {},starts::add);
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

    @Test void aDefaultNameOrAComputerSeatNeverGetsAProfile() throws Exception {
        var store=new ProfileStore(new DatabaseManager(dir));
        var starts=setup(store);
        edt(() -> { all(frame,JTextField.class,JTextField::isShowing).get(0).setText("Player 1"); return null; });
        proceed();
        await("the match",() -> starts.size()==1);
        assertTrue(starts.get(0).profiles().isEmpty());
        edt(() -> {
            var name=all(frame,JTextField.class,JTextField::isShowing).get(0);
            name.setText("Casey");
            // the second seat plays, the first one is a computer
            var control=all(name.getParent(),JComboBox.class,c -> c.getItemAt(0) instanceof AiLevel).get(0);
            control.setSelectedItem(AiLevel.EASY);
            return null;
        });
        proceed();
        await("the second match",() -> starts.size()==2);
        assertTrue(starts.get(1).profiles().isEmpty());
        assertTrue(store.profiles().isEmpty());
    }

    @Test void aTypedNameGetsAProfileWhenTheMatchStarts() throws Exception {
        var store=new ProfileStore(new DatabaseManager(dir));
        var starts=setup(store);
        assertTrue(store.profiles().isEmpty());
        proceed();
        await("the match",() -> starts.size()==1);
        assertEquals("Casey",store.profiles().get(0).name());
        assertEquals(0,store.profiles().get(0).paws());
    }
}
