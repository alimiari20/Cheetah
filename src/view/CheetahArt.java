package view;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Map;
import javax.swing.Icon;

/** The drawings of the team mode in the pixel style of the heroes: the cheetah. */
final class CheetahArt {
    private static final int COLUMNS=36, ROWS=27;
    private static final BufferedImage CHEETAH=new Sketch().image(0,false), ASLEEP=new Sketch().image(0,true);
    /** One stride, picture by picture: its legs swing apart, pass under the body and swing the other way. */
    private static final BufferedImage[] STRIDE={new Sketch().image(1,false),CHEETAH,new Sketch().image(-1,false),CHEETAH};
    static final Color FORECAST=new Color(214,69,20);

    private CheetahArt() {}

    /** Paints the cheetah standing around (cx, cy), {@code width} pixels wide, with a soft shadow under its feet. */
    static void paint(Graphics2D graphics,double cx,double cy,double width) { paint(graphics,cx,cy,width,CHEETAH); }
    /** The same cheetah while it walks; {@code step} counts the pictures of its stride. */
    static void paintWalking(Graphics2D graphics,double cx,double cy,double width,int step) {
        paint(graphics,cx,cy,width,STRIDE[Math.floorMod(step,STRIDE.length)]);
    }
    /** The same cheetah with closed eyes. */
    static void paintAsleep(Graphics2D graphics,double cx,double cy,double width) { paint(graphics,cx,cy,width,ASLEEP); }
    private static void paint(Graphics2D graphics,double cx,double cy,double width,BufferedImage picture) {
        double height=width*ROWS/COLUMNS;
        Graphics2D d=(Graphics2D)graphics.create();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        d.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        d.setColor(new Color(10,15,40,70));
        d.fill(new Ellipse2D.Double(cx-width*.36,cy+height*.34,width*.72,height*.16));
        d.translate(cx-width/2,cy-height*.55);
        d.scale(width/COLUMNS,width/COLUMNS);
        d.drawImage(picture,0,0,null);
        d.dispose();
    }

    /** Where the head is in the picture of the whole cheetah, with its outline. */
    private static final Rectangle HEAD=new Rectangle(17,0,17,16);
    private static final class Peek {
        static final BufferedImage AWAKE=new Sketch().headOnly(false), BLINK=new Sketch().headOnly(true), PAW=new Sketch().paw();
        static final BufferedImage[] TAIL=java.util.stream.IntStream.rangeClosed(-3,3)
                .mapToObj(bend->new Sketch().tail(bend)).toArray(BufferedImage[]::new);
    }
    /** Its head from the front: (x, y) is the upper left corner and every dot is {@code dot} pixels large. */
    static void paintHead(Graphics2D g,double x,double y,double dot,boolean blink) { dots(g,x,y,dot,blink?Peek.BLINK:Peek.AWAKE); }
    static void paintPaw(Graphics2D g,double x,double y,double dot) { dots(g,x,y,dot,Peek.PAW); }
    /** @param swing from -1 to 1 */
    static void paintTail(Graphics2D g,double x,double y,double dot,double swing) {
        dots(g,x,y,dot,Peek.TAIL[(int)Math.round((swing+1)/2*(Peek.TAIL.length-1))]);
    }
    private static void dots(Graphics2D graphics,double x,double y,double dot,BufferedImage picture) {
        Graphics2D g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.translate(x,y);
        g.scale(dot,dot);
        g.drawImage(picture,0,0,null);
        g.dispose();
    }

    static Icon icon(int width) {
        return new Icon() {
            @Override public int getIconWidth() { return width; }
            @Override public int getIconHeight() { return width*ROWS/COLUMNS; }
            @Override public void paintIcon(Component c,Graphics g,int x,int y) {
                paint((Graphics2D)g,x+width/2.0,y+getIconHeight()*.55,width);
            }
        };
    }

    /** Draws the cheetah once, box by box, and puts a dark outline around it. */
    private static final class Sketch {
        private static final Map<Character,Integer> COLORS=Map.of('Y',0xF2A93B,'D',0xCF8526,'S',0x2A1B12,'W',0xFFF1D6,'L',0xFFFFFF);
        private final char[][] grid=new char[ROWS][COLUMNS];
        private void dot(int x,int y,char color) {
            if(y+2>=0 && y+2<ROWS && x+1>=0 && x+1<COLUMNS) grid[y+2][x+1]=color;
        }
        private void dots(char color,int... xy) { for(int i=0;i<xy.length;i+=2) dot(xy[i],xy[i+1],color); }
        /** A filled box; {@code cut} rounds its corners. */
        private void box(int x,int y,int width,int height,char color,int cut) {
            for(int j=0;j<height;j++) for(int i=0;i<width;i++)
                if(Math.min(i,width-1-i)+Math.min(j,height-1-j)>=cut) dot(x+i,y+j,color);
        }
        /** @param swing how far the legs are swung: 0 stands, 1 and -1 are the two halves of a stride */
        BufferedImage image(int swing,boolean asleep) {
            for(char[] row:grid) Arrays.fill(row,'.');
            int[][] tail={{6,12},{5,12},{4,11},{3,10},{2,9},{2,8},{2,7},{2,6},{3,5}};
            for(int i=0;i<tail.length;i++) box(tail[i][0],tail[i][1],2,1,i>6||i==4?'S':'Y',0);
            int[] legs={8,12,18,22};
            for(int i=0;i<legs.length;i++) {
                int way=i%2==0?swing:-swing, lift=way>0?1:0;              // a leg that swings forward is off the ground
                box(legs[i]+way,17,2,5-lift,i%2==1?'D':'Y',0);
                dot(legs[i]+way+2,21-lift,'W');
            }
            box(6,10,18,8,'Y',2); box(9,16,12,2,'W',1);                                    // body
            for(int[] spot:new int[][]{{8,12},{11,11},{14,13},{10,14},{13,15},{17,14},{16,11},{7,15}})
                box(spot[0],spot[1],2,1,'S',0);
            head(asleep);
            return picture();
        }
        private void head(boolean asleep) {
            box(17,1,14,12,'Y',2); box(17,-1,4,3,'Y',1); box(26,-1,4,3,'Y',1);              // head and ears
            dots('S',18,0,19,0,27,0,28,0);
            box(23,8,9,5,'W',1);
            dots('S',20,3,23,2,26,3,18,6,19,9);
            for(int eye:new int[]{22,28}) if(asleep) box(eye,6,2,1,'S',0); else { box(eye,4,2,3,'S',0); dot(eye,4,'L'); }
            box(22,7,1,4,'S',0); box(30,7,1,4,'S',0);                                       // the tear lines
            box(26,8,3,2,'S',0);
            dots('S',25,11,26,11,28,11,29,11);
        }
        /** Only its head, looking at the player. */
        BufferedImage headOnly(boolean asleep) {
            for(char[] row:grid) Arrays.fill(row,'.');
            head(asleep);
            return picture().getSubimage(HEAD.x,HEAD.y,HEAD.width,HEAD.height);
        }
        /** One paw, seen from the front as it holds on to an edge. */
        BufferedImage paw() {
            for(char[] row:grid) Arrays.fill(row,'.');
            box(0,0,6,7,'Y',1); box(0,4,6,3,'W',1);
            dots('S',2,5,2,6,4,5,4,6,2,1);
            return picture().getSubimage(0,1,8,9);
        }
        /** The tail from its root at the foot; {@code bend} swings the tip to one side or the other. */
        BufferedImage tail(int bend) {
            for(char[] row:grid) Arrays.fill(row,'.');
            for(int i=0;i<16;i++) box(8+(int)Math.round(bend*(i/15.0)*(i/15.0)*1.6),16-i,3,1,i>12||i==4||i==8?'S':'Y',0);
            return picture().getSubimage(0,0,21,20);
        }
        private BufferedImage picture() {
            var image=new BufferedImage(COLUMNS,ROWS,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<ROWS;y++) for(int x=0;x<COLUMNS;x++) {
                Integer color=grid[y][x]=='.' ? touches(x,y) ? 0x0E1228 : null : COLORS.get(grid[y][x]);
                if(color!=null) image.setRGB(x,y,0xFF000000|color);
            }
            return image;
        }
        private boolean touches(int x,int y) {
            return filled(x+1,y)||filled(x-1,y)||filled(x,y+1)||filled(x,y-1);
        }
        private boolean filled(int x,int y) { return y>=0 && y<ROWS && x>=0 && x<COLUMNS && grid[y][x]!='.'; }
    }
}
