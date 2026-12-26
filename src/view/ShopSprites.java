package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import model.PlayerColor;
import model.ShopItem;

/**
 * The dressed heroes of the shop. The hero is the drawing of the board; a look is a mask of art pixels over it.
 * Only the shop uses these masks: the looks on the board belong to {@link HeroCosmetics}.
 */
final class ShopSprites {
    /** One picture in art pixels, the column of the body's middle and the row under the feet. */
    static final int WIDTH = 56, HEIGHT = 60, BODY = 26, FOOT = 56;
    static final int KNIGHT = 0, WIZARD = 1, ARCHER = 2, LANCER = 3;
    /** Puts the feet of every board hero on the same row when the hero is painted: its middle lies this far below row 30. */
    private static final int[] LIFT = {8, 9, 10, 8};

    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+-*/=<>!?@#$%&^_|~;:,'()";
    private static final int[] COLORS = {
        0x0e1228, 0x484d60, 0xdee5f2, 0xffc428, 0xfffae1, 0xe61832, 0xea3c4f, 0x343a52,
        0x433422, 0xb17917, 0xe2b870, 0x9e7644, 0x251e4e, 0x3d3331, 0xf4a83a, 0xbec5d3,
        0xfff0d4, 0x818da9, 0xffcc47, 0x644da7, 0xd19137, 0xf5b556, 0x623eb2, 0x856cc1,
        0x7b5cbb, 0xe6c283, 0x4e3b2d, 0x422884, 0x7457be, 0xe7ebef, 0xdab042, 0xffd462,
        0x8f98ae, 0x96a3c0, 0x55379d, 0xd29c4f, 0x4a132a, 0xa3a9b9, 0x5438a5, 0x9a7ddc,
        0xc51730, 0xf7c06f, 0x613fbb, 0x8664d9, 0xa7855a, 0xc39a63, 0xc93549, 0x1c1841,
        0x514328, 0x6f7a95, 0x9176c3, 0xeacb94, 0xed5b69, 0x241e27, 0x4a318b, 0x482a18,
        0x51525b, 0x795840, 0x986919, 0xb78833, 0xdad7c6, 0x49403c, 0x4d3044, 0x534083,
        0x5c4791, 0x654b39, 0x6c5a97, 0x886640, 0xa6b0c6, 0xafb6cd, 0xb37e34, 0xb8884a,
        0xc4a4ff, 0x292158, 0x33216a, 0x351229, 0x3a2476, 0x533421, 0x603a20, 0x695a8f,
        0x7d67ab, 0x7e6857, 0x85142d, 0x923346, 0xb16071, 0xd07e8a
    };

    /** A look of one hero: where the mask starts and its rows. A dot leaves the hero as it is. */
    private record Mask(int hero, ShopItem item, int x, int y, String art) {}
    private static final Mask[] MASKS = {
        new Mask(LANCER, ShopItem.EARS, 19, 15, """
            ..AAA.......AAA
            .ApVjA.....ApVjA
            ApOOOjA...ApOOOjA
            AVQQQUA...AVQQQUA
            AVQQQUA...AVQQQUA
            AVOQOUa...aVOQOUA
            AjUUOU.:Vj.VUUU?A
            ...a5|.OO3._a
            """),
        new Mask(LANCER, ShopItem.HAT, 15, 16, """
            .......AAAAAAAAAA
            ......AzZZZZZZZtsA
            .....AzKKKKKKKKK@sA
            .....AGFFFFFFFFFFoA
            ..AAA9GFFFFFFFFFFoNAAA
            AAzZZZKKKKKKKKKKKKtttsAA
            .AsLLLLLLLLLLLLLLLLLL<A
            ..AAANNNNNNNNNNNNNNAAA
            .......0GGGGGGGGu
            """),
        new Mask(LANCER, ShopItem.STARS, 6, 15, """
            .......X
            ......XET
            .......T
            .
            .
            ....X
            ...nEc
            ..XEEET
            ...cEm
            ....T
            .
            .
            .
            .
            .
            .
            ....X
            ...XET
            ....T
            .
            .
            .
            .
            ....X
            ...nEc
            ..XEEET$
            ...cEm
            ....T
            .
            .
            .
            ....X
            ...nEc
            ...rEq
            .nrEEErc
            XEEE#EEET........................X
            .cqEEEqm........................nEc
            ...rEq.........................18EET
            ...cEm..........................4Em
            ....T............................T
            """),
        new Mask(LANCER, ShopItem.CAPE, 11, 32, """
            ............MM....M
            .....AAAAyYYYYYSSYYYYYTAAAA
            .....A=Mv-bbbbbDDbbbbb%vM=A
            ......M..vG...........v..M
            .
            .
            .
            .
            .
            .
            .
            ..A....M................M
            ..Av..yTM..............My8..MA
            ..A~MMYiM..............MYiMv;A
            ..A*YYWiM..............MYWY*iA
            .AybWWWiM..............MYWWbWTA
            .AYbWWW84..............MTWWbWiA
            .AYbWWWiM.......MM......MYWbWiA
            AyWbWiW2M......MyTM.....MTibWE*A
            ATi^2A*M.......MT2M......MM-i2AA
            .AAAA.A1........AA........1vAA.A
            """),
        new Mask(LANCER, ShopItem.ARMOUR, 14, 21, """
            .........BBBBBBBB
            ........BdCCCCCCPB
            .......BdCCCCCCCCPB
            .
            .
            .
            .
            .
            .
            .
            .
            .
            ..AAAAA............AAAAA
            .AdCCCg..........uAdCCCgA
            .ACCCCRHG........okCCCCRA
            .ACChhRHG........okCChhRA
            .HgRRRxkG........,&gRRRxH
            .BHHHHH0..........'HHHHHB
            BdCCPB..............BdCCPB
            H>CClB..............BPCCRH
            H>hlB................BPhRH
            .
            .
            .
            .
            .
            .
            ......BCCCP....PCCPB
            ......BCCCPB...BCCPH
            ......BCCCRH....PCCgH
            .....BBCChRH....BCChgB
            .....dCCCClB....BPCCCCP
            ....BPPPPlB......BPPPPlB
            .....BBBBB........BBBBB
            """),
        new Mask(LANCER, ShopItem.CROWN, 19, 16, """
            .AA....AA....AA
            AfeA..AfeA..AfeA
            ASDeAAfDDeAAfDJA
            ASDDSSDDDDSSDDJA
            ASDDDDFFFFDDDDJA
            ASDDDDFFFFDDDDJA
            A7JJJJJJJJJJJJ6A
            AIIIIIIIIIIIIIIA
            ...0GGGGGGGGu
            """),
        new Mask(KNIGHT, ShopItem.HAT, 14, 18, """
            .......AAAAAAAAAA
            ......AzZZZZZZZtsA
            .....AzKKKKKKKKK@sA
            ......GFFFFFFFFFFo
            ..AAA9GFFFFFFFFFFoNAAA
            AAzZZZKKKKKKKKKKKKtttsAA
            .AsLLLLLLLLLLLLLLLLLL<A
            ...NNNNNNNNNNNNNNNNNN
            ....0GGGGGGGGGGGGGGu
            """),
        new Mask(KNIGHT, ShopItem.ARMOUR, 13, 21, """
            ........BBBBBBBBBB
            .......BdCCCCCCCCPB
            ......dCCCCCCCCCCCCP
            .....BCCCCCCCCCCCCCPB
            ....BdCCCCCCCCCCCCCCPB
            .
            .
            ....BCC............CPB
            ....BCC............CPB
            ....BPC............ClB
            .....BP............lB
            ......B............B
            ..AAABHA..........ABBAAA
            .AdCCCgH0........ukdCCCgA
            .ACCCCRHG........okCCCCRH
            .ACChhRHG........okCChhRH
            .HgRRRxH.........okgRRRxH
            .BHHHHH...........uHHHHH
            BdC!!CPB............BdPB
            BCC..CPB
            BCC..CPB
            BCC..CPB
            BCC..CPB
            HgCCCCxH
            .HgPPxH
            ..HBBH
            ........B
            .......BdCP....PCCPB
            ......BdCCPB...BCCPH
            ......BCCCRH....PCCgH
            .....BBCChRH....BCChgB
            .....dCCCClB....BPCCCCP
            ....BPPPPlB......BPPPPlB
            .....BBBBB........BBBBB
            """),
        new Mask(ARCHER, ShopItem.STARS, 5, 19, """
            .......X
            ......XET
            .......T
            .
            .
            ....X
            ...nEc
            ..XEEET
            ...cEm
            ....T
            .
            .
            ....X
            ...XET
            ....T
            .
            .
            .
            .
            ....X
            ...nEc
            ..XEEET
            ...cEm
            ....T
            .
            .
            .
            ....X
            ...nEc
            ...rEq
            .nrEEErc
            XEEE#EEET........................X
            .cqEEEqm.........................Ec
            ...rEq..........................18ET
            ...cEm...........................4T
            ....T
            """),
        new Mask(WIZARD, ShopItem.CROWN, 18, 23, """
            .AA....wwu...wA
            AfeA..wfek)(wfeA
            ASDe.wfDDe++fDJA
            ASDDSSDDDDSSDDJA
            ASDDDD....DDDDJI
            ASDDDDFF..DDDDJI
            I7JJJJJJJJJJJJ6IA
            .IIIIIIIIIIIIIIA
            """),
        new Mask(KNIGHT, ShopItem.EARS, 15, 17, """
            ..AAA.............AAA
            .ApVjA...........ApVjA
            ApOOOjA.........ApOOOjA
            AVQQQUa.........aVQQQUA
            AVQQQUaAAAAAAAAAaVQQQUA
            AVOQOUaa1aaa1aaaaVOQOUA
            AjUUOU1p/VVV/VVj1VUUU?A
            ...a..5OOO3OOO3O5.a
            """),
        new Mask(KNIGHT, ShopItem.CROWN, 17, 18, """
            ..AA....AA....AA
            .AfeA..AfeA..AfeA
            .ASDe..fDDe..fDJA
            .ASDDSSDDDDSSDDJA
            .ASDDDDFFFFDDDDJA
            .wSDDDDFFFFDDDDJI
            .I7JJJJJJJJJJJJ6I
            AkIIIIIIIIIIIIIIkA
            .0GGGGGGGGGGGGGGu
            """)
    };

    private static final Map<List<Object>, BufferedImage> READY = new HashMap<>();

    private ShopSprites() {}

    /** The hero in the shop's red outfit, one image pixel for one art pixel. A null look is the original hero. */
    static BufferedImage hero(int hero, ShopItem look, boolean blink) {
        Color outfit = Theme.player(PlayerColor.RED);                   // follows the chosen colour profile
        return READY.computeIfAbsent(Arrays.asList(hero, look, blink, outfit), key -> draw(hero, look, blink, outfit));
    }

    private static BufferedImage draw(int hero, ShopItem look, boolean blink, Color outfit) {
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        BoardPanel.paintHero(g, hero, outfit, BODY, 30 + LIFT[hero], 30, blink);   // 30: the size without scaling
        g.dispose();
        if (look == null) return image;
        Mask mask = Arrays.stream(MASKS).filter(m -> m.hero == hero && m.item == look).findFirst().orElseThrow();
        List<String> rows = mask.art.lines().toList();
        for (int y = 0; y < rows.size(); y++) for (int x = 0; x < rows.get(y).length(); x++) {
            int color = LETTERS.indexOf(rows.get(y).charAt(x));
            if (color >= 0) image.setRGB(mask.x + x, mask.y + y, 0xff000000 | COLORS[color]);
        }
        return image;
    }
}