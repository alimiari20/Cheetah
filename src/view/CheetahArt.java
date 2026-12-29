package view;

import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import javax.swing.Icon;

/**
 * The cheetah of the game, drawn in smooth lines so that it is sharp at every size. Its places are counted in dots:
 * the whole cheetah is 36 dots wide and 27 high.
 */
final class CheetahArt {
    private static final int COLUMNS=36, ROWS=27;
    /** One stride, picture by picture: its legs swing apart, pass under the body and swing the other way. */
    private static final int[] STRIDE={1,0,-1,0};
    static final Color FORECAST=new Color(214,69,20);
    private static final Color FUR=new Color(0xF2A93B), LIT=new Color(0xFFC660), DEEP=new Color(0xCF8526),
            FAR=new Color(0xA8661A), SPOT=new Color(0x2A1B12), PALE=new Color(0xFFF1D6), DIM=new Color(0xE9D3AC),
            LINE=new Color(0x0E1228), CREASE=new Color(0x8A5216);
    private static final double[][] BODY_SPOTS={{9.4,14.2,.85},{12.2,13.4,.8},{15.2,14.9,.9},{11.2,16.6,.8},{14.4,17.4,.8},
            {17.4,16.7,.85},{17.2,13.2,.7},{8.7,17.4,.65},{20.2,17.8,.7},{9.9,19.6,.55},{19.9,20.4,.5}};
    private static final double[][] HEAD_SPOTS={{21.8,5.4,.6},{25,4.5,.65},{28.2,5.4,.6},{19.7,8.4,.6},{20.6,11.4,.6},
            {23.4,6.4,.4},{26.7,6.3,.4}};

    private CheetahArt() {}

    /** Paints the cheetah standing around (cx, cy), {@code width} pixels wide, with a soft shadow under its feet. */
    static void paint(Graphics2D graphics,double cx,double cy,double width) { paint(graphics,cx,cy,width,0,false); }
    /** The same cheetah while it walks; {@code step} counts the pictures of its stride. */
    static void paintWalking(Graphics2D graphics,double cx,double cy,double width,int step) {
        paint(graphics,cx,cy,width,STRIDE[Math.floorMod(step,STRIDE.length)],false);
    }
    /** The same cheetah with closed eyes. */
    static void paintAsleep(Graphics2D graphics,double cx,double cy,double width) { paint(graphics,cx,cy,width,0,true); }

    private static void paint(Graphics2D graphics,double cx,double cy,double width,int swing,boolean asleep) {
        double height=width*ROWS/COLUMNS;
        Graphics2D d=MenuStyle.smooth(graphics);
        d.setColor(new Color(10,15,40,70));
        d.fill(new Ellipse2D.Double(cx-width*.36,cy+height*.34,width*.72,height*.16));
        picture(d,cx-width/2,cy-height*.55,width/COLUMNS,COLUMNS,ROWS,List.of("cheetah",swing,asleep),g->{
            body(g,swing);
            head(g,asleep);
        });
        d.dispose();
    }

    private interface Drawing { void draw(Graphics2D g); }

    /** Draws in dots from (x, y); a picture that is asked for again is copied (see KeptPicture). */
    private static void picture(Graphics2D g,double x,double y,double dot,int columns,int rows,List<Object> look,Drawing drawing) {
        KeptPicture.paintMoving(g,x,y,columns*dot,rows*dot,List.of(look,dot),picture->{
            Graphics2D d=MenuStyle.smooth(picture);
            d.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            d.scale(dot,dot);
            drawing.draw(d);
            d.dispose();
        });
    }

    /** Its head from the front: (x, y) is the upper left corner and every dot is {@code dot} pixels large. */
    static void paintHead(Graphics2D g,double x,double y,double dot,boolean blink) {
        picture(g,x,y,dot,18,17,List.of("cheetah head",blink),d->{
            d.translate(-17,0);
            outline(d,headShape());
            head(d,blink);
        });
    }
    static void paintPaw(Graphics2D g,double x,double y,double dot) {
        picture(g,x,y,dot,8,9,List.of("cheetah paw"),d->{
            Area paw=round(1.1,1.1,5.8,6.8,4);
            outline(d,paw);
            d.setPaint(new GradientPaint(0,1,LIT,0,6,FUR));
            d.fill(paw);
            d.setColor(PALE);
            inside(d,paw,new Rectangle(0,5,8,4));
            d.setColor(SPOT);
            d.setStroke(pen(.55));
            for(double toe:new double[]{3.1,4.9}) d.draw(new java.awt.geom.Line2D.Double(toe,6,toe,7.6));
            d.fill(oval(3.6,2.7,.7,.5));
        });
    }
    /** @param swing from -1 to 1 */
    static void paintTail(Graphics2D g,double x,double y,double dot,double swing) {
        double bend=Math.round(swing*12)/12.0;
        picture(g,x,y,dot,21,20,List.of("cheetah tail",bend),d->{
            Path2D way=new Path2D.Double();
            way.moveTo(10.5,18.6);
            way.quadTo(10.5,10,10.5+bend*4.8,3);
            Area tail=new Area(pen(3).createStrokedShape(way));
            outline(d,tail);
            d.setPaint(new GradientPaint(0,2,FUR,0,18,DEEP));
            d.fill(tail);
            d.setColor(SPOT);
            inside(d,tail,oval(10.5+bend*4.8,2.4,3,2.6));
            inside(d,tail,oval(10.5+bend*2.1,8.2,3,.65));
            inside(d,tail,oval(10.5+bend*.7,12.6,3,.65));
        });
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

    private static Area round(double x,double y,double w,double h,double arc) { return new Area(new RoundRectangle2D.Double(x,y,w,h,arc,arc)); }
    private static Shape oval(double x,double y,double rx,double ry) { return new Ellipse2D.Double(x-rx,y-ry,2*rx,2*ry); }
    private static BasicStroke pen(double width) { return new BasicStroke((float)width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND); }
    /** Fills the part of {@code mark} that lies in {@code part}; a clip would leave hard steps at the edge. */
    private static void inside(Graphics2D d,Area part,Shape mark) {
        Area both=new Area(mark);
        both.intersect(part);
        d.fill(both);
    }
    private static void outline(Graphics2D d,Shape shape) {
        d.setColor(LINE);
        d.setStroke(pen(1.7));
        d.draw(shape);
        d.fill(shape);
    }
    private static void spots(Graphics2D d,double[][] places,double flat) {
        d.setColor(SPOT);
        for(double[] spot:places) d.fill(oval(spot[0],spot[1],spot[2],spot[2]*flat));
    }

    private static Area skull() { return round(18,2.9,14.2,12.3,8.4); }
    private static Area ears() {
        Area ears=new Area(oval(20.2,3.6,2.3,2.4));
        ears.add(new Area(oval(29.6,3.6,2.3,2.4)));
        return ears;
    }
    private static Area muzzle() { return new Area(oval(28.4,12.6,5,3.1)); }
    private static Area headShape() {
        Area all=skull();
        all.add(ears());
        all.add(muzzle());
        return all;
    }

    /** @param swing how far the legs are swung: 0 stands, 1 and -1 are the two halves of a stride */
    private static void body(Graphics2D d,int swing) {
        Path2D way=new Path2D.Double();
        way.moveTo(9,14.6);
        way.curveTo(5.4,14.4,2.9,11.6,3.4,8.4);
        way.curveTo(3.6,7.2,4.4,6.6,5.6,6.4);
        Area tail=new Area(pen(2.3).createStrokedShape(way)), far=new Area(), near=new Area();
        double[] legs={8.6,12.6,18.8,22.8}, shift=new double[4], lift=new double[4];
        for(int i=0;i<4;i++) {
            shift[i]=(i%2==0?swing:-swing)*1.5;
            lift[i]=shift[i]>0?1.1:0;                                      // a leg that swings forward is off the ground
            (i%2==0?near:far).add(leg(legs[i],shift[i],lift[i]));
        }
        Path2D trunk=new Path2D.Double();
        trunk.moveTo(7,16.4);
        trunk.curveTo(6.6,12.4,9.6,11.4,13,11.7);
        trunk.lineTo(22,11.4);
        trunk.curveTo(26.6,11.6,26.4,15,25.6,18);
        trunk.curveTo(24.6,20.8,21,20.2,18,20);
        trunk.lineTo(11.4,20.4);
        trunk.curveTo(8,20.4,7,18.8,7,16.4);
        trunk.closePath();
        Area body=new Area(trunk), all=headShape();
        for(Area part:List.of(tail,far,near,body)) all.add(part);
        outline(d,all);
        d.setPaint(new GradientPaint(0,6,FUR,0,16,DEEP));
        d.fill(tail);
        d.setColor(SPOT);
        inside(d,tail,oval(5.8,6.4,2,1.8));
        inside(d,tail,oval(5.8,14,.6,1.8));
        inside(d,tail,oval(3.2,11.2,1.8,.6));
        d.setPaint(new GradientPaint(0,17,FAR,0,24,DEEP));
        d.fill(far);
        d.setStroke(pen(.35));
        d.setColor(CREASE);
        d.draw(near);
        d.setPaint(new GradientPaint(8,11,LIT,14,21,FUR));
        d.fill(body);
        d.fill(near);
        d.setColor(PALE);
        inside(d,body,oval(15.8,20.6,6.6,1.9));
        for(int i=0;i<4;i++) {
            d.setColor(i%2==0?PALE:DIM);
            d.fill(round(legs[i]+shift[i]+1.4,22.7-lift[i],2.4,1.6,1.4));
        }
        spots(d,BODY_SPOTS,.72);
        d.setColor(new Color(90,45,8,70));                                 // the shadow of the head
        inside(d,body,oval(24.6,15.6,6.6,2));
    }
    private static Area leg(double x,double shift,double lift) {
        Path2D leg=new Path2D.Double();
        leg.moveTo(x,17);
        leg.lineTo(x+3.3,17);
        leg.lineTo(x+shift+3.3,20);
        leg.lineTo(x+shift,20);
        leg.closePath();
        Area area=new Area(leg);
        area.add(round(x+shift,18.6,3.3,5.7-lift,2));
        return area;
    }

    private static void head(Graphics2D d,boolean asleep) {
        Area skull=skull();
        d.setStroke(pen(.7));
        d.setColor(LINE);
        d.draw(skull);
        d.setColor(FUR);
        d.fill(ears());
        d.setColor(SPOT);
        d.fill(oval(20,2.7,1.5,1));
        d.fill(oval(29.8,2.7,1.5,1));
        d.setPaint(new RadialGradientPaint(23f,5.4f,13f,new float[]{0,1},new Color[]{LIT,FUR}));
        d.fill(skull);
        d.setColor(PALE);
        d.fill(muzzle());
        spots(d,HEAD_SPOTS,.85);
        d.setStroke(pen(.75));
        d.draw(new QuadCurve2D.Double(23.2,9.6,23,11.4,24.2,13));          // the tear lines
        d.draw(new QuadCurve2D.Double(31,9.6,32,10.8,31.8,12.2));
        for(double eye:new double[]{24,30}) {
            d.setColor(SPOT);
            if(asleep) {
                d.setStroke(pen(.6));
                d.draw(new QuadCurve2D.Double(eye-1.3,8.2,eye,9.5,eye+1.3,8.2));
                continue;
            }
            d.fill(oval(eye,8.1,1.25,1.65));
            d.setColor(Color.WHITE);
            d.fill(oval(eye-.4,7.4,.5,.55));
            d.fill(oval(eye+.45,8.9,.22,.25));
        }
        Path2D nose=new Path2D.Double();
        nose.moveTo(26.9,10.6);
        nose.quadTo(28.5,10,30.1,10.6);
        nose.quadTo(29.6,12.2,28.5,12.5);
        nose.quadTo(27.4,12.2,26.9,10.6);
        d.setColor(SPOT);
        d.fill(nose);
        d.setStroke(pen(.4));
        d.draw(new QuadCurve2D.Double(26,13.4,27.5,14.6,28.5,13));
        d.draw(new QuadCurve2D.Double(28.5,13,29.5,14.6,31,13.4));
        d.draw(new java.awt.geom.Line2D.Double(28.5,12.4,28.5,13));
    }
}
