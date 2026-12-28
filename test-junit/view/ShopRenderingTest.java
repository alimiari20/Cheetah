package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import javax.swing.SwingUtilities;
import model.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShopRenderingTest {
    private GameSession game(ShopItem item) {
        var game=new GameEngine(new BoardRepository()).start(Difficulty.EASY,
                List.of("A","B","C","D"),0,List.of(PlayerColor.values()));
        if (item!=null) {
            var seats=new EnumMap<PlayerColor,PlayerProfile>(PlayerColor.class);
            for (Player player:game.players())
                seats.put(player.color(),new PlayerProfile(UUID.randomUUID(),player.name(),0,Set.of(item),item));
            game.attachProfiles(seats);
        }
        return game;
    }

    @Test void sixSeparateTransparentCharactersKeepTheirCatalogKeys() throws Exception {
        assertEquals("EARS HAT STARS CAPE ARMOUR CROWN",String.join(" ",
                Arrays.stream(ShopItem.values()).map(Enum::name).toList()));
        assertArrayEquals(new int[]{25,40,60,80,110,150},Arrays.stream(ShopItem.values()).mapToInt(i->i.price).toArray());
        assertEquals(List.of("Cheetah Adventurer","Cheetah Scout","Star Guardian","Night Knight",
                "Crimson Shadow","Royal Star Knight"),Arrays.stream(ShopItem.values()).map(i->i.label).toList());
        var pictures=new java.util.HashSet<Integer>();
        for (var look:ShopItem.values()) {
            var file=ShopSprites.class.getResource("characters/"+look.name()+".png");
            assertNotNull(file);
            var image=javax.imageio.ImageIO.read(file);
            assertTrue(image.getColorModel().hasAlpha());
            assertEquals(0,image.getRGB(0,0)>>>24);
            var small=ShopSprites.hero(ShopSprites.KNIGHT,look,false);
            assertTrue(pictures.add(Arrays.hashCode(small.getRGB(0,0,56,60,null,0,56))));
        }
    }

    @Test void badgePixelsAndTeamColorsSurviveEveryLook() throws Exception {
        var draw=BoardPanel.class.getDeclaredMethod("paintPiece",Graphics2D.class,Piece.class,
                double.class,double.class,double.class,boolean.class,boolean.class);
        draw.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> {
            boolean symbols=Accessibility.symbols();
            var panel=new BoardPanel();
            try {
                Accessibility.setSymbols(true);
                var plain=game(null);
                for (ShopItem item:ShopItem.values()) {
                    var dressed=game(item);
                    for (var player:dressed.players()) for (var piece:player.pieces()) {
                        var image=new BufferedImage(200,200,BufferedImage.TYPE_INT_RGB);
                        var g=image.createGraphics();
                        var team=player.color();
                        try {
                            panel.setSession(plain);
                            draw.invoke(panel,g,plain.findPiece(piece.id()),100.,100.,80.,false,false);
                            int[] badge=image.getRGB(122,117,24,24,null,0,24);
                            g.clearRect(0,0,200,200);
                            panel.setSession(dressed);
                            draw.invoke(panel,g,piece,100.,100.,80.,false,false);
                            assertArrayEquals(badge,image.getRGB(122,117,24,24,null,0,24));
                            int rgb=Theme.player(team).getRGB();
                            assertTrue(Arrays.stream(image.getRGB(0,0,200,200,null,0,200)).anyMatch(v->v==rgb),
                                    item+" "+piece.id());
                        } finally { g.dispose(); }
                    }
                }
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
            finally { Accessibility.setSymbols(symbols); }
        });
    }

    private int[] capture(GameSession game,int hero) {
        var move=new CaptureMove(game.players().get(0).pieces().get(hero),
                List.of(new Board.Position(5,5),new Board.Position(5,6)),
                List.of(game.players().get(1).pieces().get(hero)));
        var image=new BufferedImage(450,450,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();
        try { new CaptureAnimation(move,game.board(),game::appearance).paint(g,0,0,30,.38); }
        finally { g.dispose(); }
        return image.getRGB(0,0,450,450,null,0,450);
    }

    @Test void captureSpritesKeepLookSeparateFromPlainCache() {
        var plain=game(null);
        for (int hero=0;hero<4;hero++) {
            var original=capture(plain,hero);
            for (var look:ShopItem.values()) {
                assertFalse(Arrays.equals(original,capture(game(look),hero)),look+" "+hero);
                assertArrayEquals(original,capture(plain,hero));
            }
        }
    }
}
