package view;

import java.awt.*;
import model.ShopItem;

/** Original pixel masks, anchored to the eyes on both sets of hero sprites. */
final class HeroCosmetics {
    private HeroCosmetics() {}
    private static final String[] CROWN = {
        "G...G...G","YG.GYG.GY","YGYGRYGGY","OYYYYYYYO","OGGGGGGGO"};
    private static final String[] HAT = {
        "..OOOOO..",".OTTTTTO.",".OTTTTTO.",".OBBBBBO.","OTTTTTTTO","BBBBBBBBB"};
    private static final String[] EARS = {
        ".OO...OO.","OYGO.OGYO","OGBO.OBGO",".GO...OG."};
    private static final String[] ARMOUR = {
        ".SS.....SS.","SWWS...SWWS","SLLS...SLLS",".OO.....OO."};
    private static final String[] CAPE = {
        ".....PPPPPPP...","....PVVVVVVVP..","...PVPPPPPPVP..","...VPPPPPPPPV..",
        "..PVYPPPPPPPPV.",".PVPPPPPPPPPPV.","PVPPPVPPPPPPPPV","VPPYVPPPPPPPPPV",
        "VPPVPPPPPPPPPPV","VVVPPPPPPPPPVVV","...VVVVVVVVV..."};
    private static final String[] STARS = {
        ".Y...","YWY..",".Y...","....Y",".....","..Y..",".YWY.","..Y..","....W"};
    private static final Color INK = new Color(0x14152b);
    private static Color color(char code) {
        return switch (code) {
            case 'O' -> INK;
            case 'Y' -> new Color(0xffe669);
            case 'G' -> new Color(0xe99516);
            case 'R' -> new Color(0xee3150);
            case 'B' -> new Color(0x6c3918);
            case 'T' -> new Color(0xe9bd71);
            case 'S' -> new Color(0x94adcb);
            case 'L' -> new Color(0x59749c);
            case 'W' -> Color.WHITE;
            case 'P' -> new Color(0x392064);
            case 'V' -> new Color(0x9759ee);
            default -> null;
        };
    }

    static void paint(Graphics2D g, ShopItem item, String[] art, int body, int ox, int oy,
                      double pixel, boolean small) {
        int eye = 0;
        while (eye<art.length && art[eye].indexOf('E')<0) eye++;
        if (eye==art.length) return;
        int scale = small ? 1 : 2;
        int left = body-4*scale, top = Math.max(0,eye-7*scale);
        String[] mask;
        switch (item) {
            case CROWN -> mask=CROWN;
            case HAT -> mask=HAT;
            case EARS -> mask=EARS;
            case ARMOUR -> { mask=ARMOUR; left=body-5*scale; top=eye+4*scale; }
            case STARS -> { mask=STARS; left=0; top=art.length-10*scale; }
            case CAPE -> { mask=CAPE; left=body-10*scale; top=eye+3*scale; }
            default -> throw new AssertionError(item);
        }
        for (int y=0;y<mask.length;y++) for (int x=0;x<mask[y].length();x++) {
            var paint = color(mask[y].charAt(x));
            if (paint==null) continue;
            int col=left+x*scale, row=top+y*scale;
            if (row<0 || row+scale>art.length || col+scale>art[0].length()) continue;
            if (col<0 && item!=ShopItem.CAPE) continue;
            if ((item==ShopItem.CROWN || item==ShopItem.HAT || item==ShopItem.EARS) && row+scale>eye) continue;
            int px=(int)Math.round(col*pixel), py=(int)Math.round(row*pixel);
            g.setColor(paint);
            g.fillRect(ox+px,oy+py,(int)Math.round((col+scale)*pixel)-px,(int)Math.round((row+scale)*pixel)-py);
        }
    }
}
