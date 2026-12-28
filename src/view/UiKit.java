package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.*;

/** Lightweight vector visual system; no CSS/webview or platform-specific dependencies. */
public final class UiKit {
    private UiKit(){}
    public enum Kind { GOLD, BLUE, DARK, GREEN, RED }

    public static class GradientPage extends JPanel {
        private final boolean scenic;
        public GradientPage(LayoutManager layout){this(layout,false);}
        /** @param scenic shows the savanna itself; other pages have text on it, so there it lies behind a light veil */
        GradientPage(LayoutManager layout,boolean scenic){super(layout);this.scenic=scenic;setOpaque(false);}
        @Override protected void paintComponent(Graphics g){
            if(getClientProperty(GameDialog.BARE)!=null)return;
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            if(Theme.isDeluxe())SunsetScene.paint(d,this,null);else if(scenic)Savanna.paint(d,getWidth(),getHeight(),0);else Savanna.paintVeiled(d,getWidth(),getHeight());
            d.dispose();
            super.paintComponent(g);
        }
    }
    public static class GlassCard extends JPanel {
        private final int arc;
        public GlassCard(LayoutManager layout){this(layout,20);}
        /** The softer card of the cheetah screens: rounder, with a thin edge and a little light at the top. */
        static GlassCard soft(LayoutManager layout){
            return new GlassCard(layout){
                @Override protected void paintComponent(Graphics g){softFrame(g,this,32,SURFACE.color());}
            };
        }
        public GlassCard(LayoutManager layout,int arc){super(layout);this.arc=arc;setOpaque(false);}
        @Override protected void paintComponent(Graphics g){
            if(Theme.isDeluxe()){SunsetScene.card(g,this,arc);return;}
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            frame(d,0,0,getWidth(),getHeight(),arc,3,BORDER.color(),SURFACE.color());
            d.dispose();super.paintComponent(g);
        }
    }
    /** The frame of every card and button: a dark outline, a coloured edge and the fill, as thick as pixel art. */
    static void frame(Graphics2D g,double x,double y,double w,double h,double arc,double edge,Color border,Color fill){
        Color outline=OUTLINE.color();
        var bounds=new RoundRectangle2D.Double(x,y,Math.max(0,w),Math.max(0,h),arc,arc).getBounds();
        KeptPicture.paint(g,bounds,java.util.List.of("frame",x-bounds.x,y-bounds.y,w,h,arc,edge,outline,border,fill),
                picture->drawFrame(picture,x,y,w,h,arc,edge,outline,border,fill));
        g.setColor(fill);                                                 // as after a direct drawing
    }
    private static void drawFrame(Graphics2D g,double x,double y,double w,double h,double arc,double edge,Color outline,Color border,Color fill){
        double[] inset={0,2,2+edge};
        Color[] color={outline,border,fill};
        for(int i=0;i<3;i++){
            double in=inset[i], corner=Math.max(2,arc-in);
            g.setColor(color[i]);g.fill(new RoundRectangle2D.Double(x+in,y+in,w-2*in,h-2*in,corner,corner));
        }
    }
    /** A round shape with a thin edge, for the cards of the cheetah screens. */
    static void softFrame(Graphics graphics,JComponent part,int arc,Color fill){
        Color top=Theme.blend(fill,Color.WHITE,Theme.isDarkMode()?.06f:Theme.isSunset()?.35f:.1f);
        Graphics2D g=MenuStyle.smooth(graphics);
        int w=part.getWidth(),h=part.getHeight()-3;                      // the last pixels are for the shadow
        g.setColor(CheetahMedal.faint(OUTLINE.color(),46));
        g.fill(new RoundRectangle2D.Double(0,2,w,h+1,arc,arc));
        g.setPaint(new GradientPaint(0,0,top,0,h,fill));
        g.fill(new RoundRectangle2D.Double(0,0,w,h,arc,arc));
        g.setColor(BORDER.color());g.setStroke(new BasicStroke(1.8f));
        g.draw(new RoundRectangle2D.Double(.9,.9,w-1.8,h-1.8,arc-1.8,arc-1.8));
        g.dispose();
    }
    public static class GlowButton extends JButton {
        private final Kind kind;
        private boolean active;
        public void setActive(boolean selected){
            active=selected;
            updateTextColor();
            repaint();
        }
        private boolean isPrimary(){return active || kind==Kind.GOLD || kind==Kind.GREEN;}
        private void updateTextColor(){Theme.foreground(this,isPrimary()?ON_PRIMARY:ON_BUTTON);}
        public GlowButton(String text,Kind kind){
            super();Messages.set(this,text);this.kind=kind;setFont(Theme.font(13,Font.BOLD));setOpaque(false);setBorderPainted(false);
            setContentAreaFilled(false);setFocusPainted(false);setRolloverEnabled(true);updateTextColor();
            setBorder(new EmptyBorder(11,16,11,16));setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(140,42));
        }
        /** The fixed size is a minimum: a longer label, for example in Hebrew, widens the button instead of being cut. */
        @Override public Dimension getPreferredSize(){
            Dimension size=super.getPreferredSize();
            String text=getText();
            if(!isPreferredSizeSet()||text==null||text.isEmpty()||text.startsWith("<html"))return size;
            Insets in=getInsets();
            int needed=getFontMetrics(getFont()).stringWidth(text)+in.left+in.right+4
                    +(getIcon()==null?0:getIcon().getIconWidth()+getIconTextGap());
            return needed>size.width?new Dimension(needed,size.height):size;
        }
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            paintButton(d, this, isPrimary(), kind == Kind.RED, getModel().isRollover() ? 1 : 0);
            d.dispose();
            super.paintComponent(g);
        }
    }
    static void paintButton(Graphics2D g, JButton button, boolean primary, boolean destructive, float hover) {
        int w = button.getWidth(), h = button.getHeight();
        Color base = (primary ? PRIMARY : BUTTON).color();
        Color highlight = primary ? Theme.blend(base, Color.WHITE, .14f) : Theme.blend(base, BUTTON_EDGE.color(), .45f);
        Color fill = button.isEnabled() ? Theme.blend(base, highlight, hover) : SURFACE.color();
        if (button.getModel().isPressed() && button.getModel().isArmed()) fill = fill.darker();
        Color border = destructive && button.isEnabled() ? DANGER.color()
                : !button.isEnabled() ? BORDER.color() : (primary ? PRIMARY_EDGE : BUTTON_EDGE).color();
        frame(g, 0, 0, w, h, 16, h < 38 ? 1.5 : 2.5, border, fill);
        if (button.hasFocus()) {
            g.setColor((primary ? ON_PRIMARY : ON_BUTTON).color());
            g.drawRoundRect(6, 6, w - 13, h - 13, 8, 8);
        }
    }

    public static JLabel title(String t,int size){JLabel l=Theme.label(t,size,Font.BOLD,TEXT);l.setHorizontalAlignment(SwingConstants.CENTER);return l;}
    public static JLabel sub(String s){JLabel l=Theme.label(s,12,Font.PLAIN,MUTED);l.setHorizontalAlignment(SwingConstants.CENTER);return l;}
    public static JLabel goldLabel(String s){return Theme.label(s,12,Font.BOLD,ACCENT);}
    public static JTextField field(String text){
        JTextField field=new JTextField(text);
        styleField(field);
        return field;
    }
    static void styleField(JTextField field){
        field.setFont(Theme.font(13,Font.PLAIN));Theme.foreground(field,TEXT);
        Theme.textSelection(field);Theme.background(field,BACKGROUND);
        Theme.lineBorder(field,new EmptyBorder(8,10,8,10));
    }
    public static JTextArea area(String text,int rows){
        JTextArea f=new JTextArea(text,rows,34);f.setLineWrap(true);f.setWrapStyleWord(true);
        f.setFont(Theme.font(13,Font.PLAIN));Theme.foreground(f,TEXT);Theme.textSelection(f);
        Theme.background(f,BACKGROUND);f.setBorder(new EmptyBorder(9,10,9,10));return f;
    }
    public static JPanel transparent(){return transparent(new FlowLayout());}
    public static JPanel transparent(LayoutManager layout){JPanel p=new JPanel(layout);p.setOpaque(false);return p;}
    /** Consistent dark modal used for confirmations and special effects. */
    public static void notice(JFrame owner,String title,String headline,String message,String closeLabel){
        notice(owner,title,headline,message,closeLabel,0);
    }
    static void notice(JFrame owner,String title,String headline,String message,String closeLabel,int dismissAfter){
        notice(owner,title,headline,message,closeLabel,dismissAfter,0);
    }
    /** @param dismissUnread closes after this long without a key, a click or a mouse movement; 0 waits for the button */
    static void notice(JFrame owner,String title,String headline,String message,String closeLabel,int dismissAfter,int dismissUnread){
        GameDialog dialog=new GameDialog(owner,title);
        GradientPage root=new GradientPage(new BorderLayout(0,18));
        root.setBorder(new EmptyBorder(22,25,22,25));
        root.add(UiKit.title(headline,22),BorderLayout.NORTH);
        GlassCard body=new GlassCard(new BorderLayout());body.setBorder(new EmptyBorder(18,20,18,20));
        JTextArea text=area("",6);Messages.set(text,message);text.setEditable(false);text.setFocusable(false);
        text.setFont(Theme.font(14,Font.PLAIN));body.add(text,BorderLayout.CENTER);root.add(body,BorderLayout.CENTER);
        JButton ok=Theme.button(closeLabel,true);ok.addActionListener(e->dialog.dispose());
        root.add(ok,BorderLayout.SOUTH);
        GlobalHeader.install(dialog,root);dialog.setSize(525,375);dialog.setMinimumSize(new Dimension(460,310));
        dialog.setLocationRelativeTo(owner);
        Timer timer=new Timer(dismissAfter,event -> dialog.dispose());
        timer.setRepeats(false);
        if (dismissAfter>0) timer.start();
        Timer unread=new Timer(dismissUnread,event -> dialog.dispose());
        unread.setRepeats(false);
        Runnable stopListening=() -> {};
        if (dismissUnread>0) { unread.start(); stopListening=Activity.listen(unread::restart); }
        try { dialog.setVisible(true); } finally { timer.stop(); unread.stop(); stopListening.run(); }
    }
    public static boolean confirm(JFrame owner,String title,String headline,String message,String positive){
        GameDialog dialog=new GameDialog(owner,title);final boolean[] confirmed={false};
        GradientPage root=new GradientPage(new BorderLayout(0,18));
        root.setBorder(new EmptyBorder(24,26,22,26));
        root.add(UiKit.title(headline,21),BorderLayout.NORTH);
        GlassCard pane=new GlassCard(new BorderLayout());pane.setBorder(new EmptyBorder(21,20,21,20));
        JTextArea body=area("",4);Messages.set(body,message);body.setEditable(false);body.setFocusable(false);
        pane.add(body,BorderLayout.CENTER);root.add(pane,BorderLayout.CENTER);
        JPanel buttons=transparent(new GridLayout(1,2,12,0));
        JButton cancel=new GlowButton("CANCEL",Kind.DARK);
        // A matching dark secondary action with explicit red confirmation.
        JButton yes=new GlowButton(positive,Kind.RED);
        cancel.addActionListener(e->dialog.dispose());
        yes.addActionListener(e->{confirmed[0]=true;dialog.dispose();});
        buttons.add(cancel);buttons.add(yes);root.add(buttons,BorderLayout.SOUTH);
        GlobalHeader.install(dialog,root);dialog.setSize(500,345);dialog.setMinimumSize(new Dimension(460,285));
        dialog.setLocationRelativeTo(owner);dialog.setVisible(true);return confirmed[0];
    }

    public static final class Brand extends JComponent {
        public Brand(){setPreferredSize(new Dimension(360,142));}
        @Override protected void paintComponent(Graphics g) {
            Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int w=getWidth(),cx=w/2,y=8;
            int pillw=Math.min(174,w-40);
            d.setPaint(new GradientPaint(cx-pillw/2,0,Theme.blend(PRIMARY.color(),Color.WHITE,.24f),cx+pillw/2,0,PRIMARY.color()));
            d.fillRoundRect(cx-pillw/2,y,pillw,35,22,22);
            d.setFont(Theme.font(17,Font.BOLD));d.setColor(ON_PRIMARY.color());center(d,"C H E E T A H",cx,y+24);
            String word="LUDO";Color[] colors={new Color(38,116,246),Theme.player(model.PlayerColor.RED),
                Theme.player(model.PlayerColor.GREEN),Theme.player(model.PlayerColor.YELLOW)};
            int radius=Math.min(44,(w-60)/5);int space=radius+8;int sx=cx-2*space+space/2;
            for(int i=0;i<4;i++) {
                int x=sx+i*space;
                d.setColor(new Color(0,0,0,60));d.fillOval(x-radius/2+2,y+44,radius+4,radius+4);
                d.setColor(Color.WHITE);d.fillOval(x-radius/2,y+41,radius,radius);
                d.setColor(colors[i]);d.setStroke(new BasicStroke(3f));d.drawOval(x-radius/2+2,y+43,radius-4,radius-4);
                d.setFont(Theme.font(27,Font.BOLD));center(d,word.substring(i,i+1),x,y+72);
            }
            d.setFont(Theme.font(10,Font.BOLD));d.setColor(ACCENT.color());center(d,Messages.get("★  CLASSIC DESKTOP EDITION  ★"),cx,y+112);d.dispose();
        }
        private static void center(Graphics2D g,String text,int x,int baseline){
            g.drawString(text,x-g.getFontMetrics().stringWidth(text)/2,baseline);
        }
    }
}
