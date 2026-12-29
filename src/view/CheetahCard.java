package view;

import java.awt.*;
import java.awt.event.KeyEvent;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

import model.CheetahHunt;
import model.Difficulty;

import static view.Theme.Tone.*;

/** The two cards of the team mode: its switch in the setup page, and the hearts of the team during the match. */
final class CheetahCard {
    static final String NAME="EVERYONE VS THE CHEETAH";
    private CheetahCard() {}

    /** The switch that turns an ordinary match into "everyone against the cheetah". Off until a player turns it on. */
    static final class Choice extends UiKit.GlassCard {
        final JToggleButton toggle=new Switch();
        private final JLabel explanation=leading("",12,Font.PLAIN,MUTED);
        private final JLabel state=leading("",13,Font.BOLD,TEXT);
        private final JLabel hearts=chip("");
        private final JPanel rules=UiKit.transparent(new GridBagLayout());
        private final CheetahMedal medal=new CheetahMedal(SMALL);
        private static final int SMALL=66, LARGE=90;
        private int lives=1;
        /** Appears with the mode and explains it. */
        final RulesHint hint=new RulesHint(true,()->RulesMapPage.open(SwingUtilities.getWindowAncestor(this),true));

        Choice(Runnable changed) {
            super(new BorderLayout(14,0));
            setBorder(new EmptyBorder(6,12,9,14));
            add(medal,BorderLayout.LINE_START);
            JPanel words=UiKit.transparent(new GridLayout(2,1));
            words.add(leading(NAME,17,Font.BOLD,TEXT));words.add(explanation);
            JPanel control=UiKit.transparent(new BorderLayout(8,0));
            control.add(state,BorderLayout.LINE_START);control.add(toggle,BorderLayout.CENTER);
            control.add(hint,BorderLayout.LINE_END);
            JPanel top=UiKit.transparent(new BorderLayout(8,0));
            top.add(words,BorderLayout.CENTER);
            JPanel side=UiKit.transparent(new GridBagLayout());side.add(control);
            top.add(side,BorderLayout.LINE_END);
            hearts.setIcon(CheetahMedal.heart(2,true));
            GridBagConstraints share=new GridBagConstraints();            // the longest rule gets the most room
            share.weightx=1;share.fill=GridBagConstraints.HORIZONTAL;
            for(JLabel rule:new JLabel[]{chip("No captures between players"),chip("Win or lose together"),hearts}) {
                rules.add(framed(rule),share);share.insets=new Insets(0,6,0,0);
            }
            JPanel content=UiKit.transparent(new GridBagLayout());
            GridBagConstraints line=new GridBagConstraints();
            line.gridx=0;line.weightx=1;line.fill=GridBagConstraints.HORIZONTAL;
            content.add(top,line);
            line.insets=new Insets(6,0,0,0);
            content.add(rules,line);
            add(content,BorderLayout.CENTER);
            toggle.addActionListener(e->{update();if(chosen())medal.fill();changed.run();});
            update();
        }
        @Override protected void paintComponent(Graphics g) { UiKit.softFrame(g,this,32,SURFACE.color()); }
        boolean chosen() { return toggle.isSelected(); }
        void show(Difficulty difficulty) {
            lives=CheetahHunt.lives(difficulty);
            Messages.set(hearts,lives+" hearts for the whole team");
            if(chosen()) medal.set(lives,lives); else medal.set(0,lives);
        }
        private void update() {
            boolean on=chosen();
            Messages.set(explanation,on?"You are one team, and the computer plays the cheetah":"Off: the usual game, everyone for themselves");
            Messages.set(state,on?"ON":"OFF");
            Theme.foreground(state,on?ACCENT:TEXT);
            rules.setVisible(on);
            hint.setVisible(on);
            medal.setPreferredSize(on?new Dimension(LARGE,LARGE):new Dimension(SMALL,SMALL));
            medal.set(on?lives:0,lives);
            revalidate();repaint();
        }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE,getPreferredSize().height); }

        private static JLabel chip(String text) {
            JLabel label=Theme.label(text,11,Font.BOLD,TEXT);
            label.setHorizontalAlignment(SwingConstants.CENTER);
            return label;
        }
        private static JPanel framed(JLabel label) {
            JPanel chip=new JPanel(new BorderLayout()) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D d=(Graphics2D)g.create();
                    d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    int h=getHeight()-1;
                    d.setColor(SECONDARY.color());d.fillRoundRect(0,0,getWidth()-1,h,h,h);
                    d.setColor(CheetahMedal.faint(BORDER.color(),115));d.drawRoundRect(0,0,getWidth()-1,h,h,h);d.dispose();
                }
            };
            chip.setOpaque(false);chip.setBorder(new EmptyBorder(5,8,5,8));chip.add(label);
            return chip;
        }
    }

    /** During the match: how many hearts are left and what the cheetah does next. Hidden in an ordinary match. */
    static final class Status extends UiKit.GlassCard {
        private final CheetahMedal hearts=new CheetahMedal(64);
        private final JLabel left=leading("",13,Font.BOLD,ACCENT);
        private final JLabel next=new JLabel();

        Status() {
            super(new BorderLayout(8,3));
            setBorder(new EmptyBorder(6,10,10,12));
            JPanel head=UiKit.transparent(new BorderLayout(8,0));
            head.add(hearts,BorderLayout.LINE_START);
            JPanel words=UiKit.transparent(new GridLayout(2,1,0,2));
            left.setIcon(CheetahMedal.heart(2,true));
            words.add(leading("The cheetah",15,Font.BOLD,TEXT));words.add(left);
            JPanel middle=UiKit.transparent(new GridBagLayout());
            GridBagConstraints wide=new GridBagConstraints();wide.weightx=1;wide.fill=GridBagConstraints.HORIZONTAL;
            middle.add(words,wide);
            head.add(middle,BorderLayout.CENTER);
            add(head,BorderLayout.NORTH);
            next.setFont(Theme.font(12,Font.PLAIN));Theme.foreground(next,TEXT);
            add(next,BorderLayout.SOUTH);
            Messages.bind(this,()->setToolTipText("<html><div style='width:240px'>"+Messages.get(
                    "Everyone is one team. After every round the cheetah runs to the orange square, and a hero alone there goes back to its castle. Protected squares and two heroes together are safe.")+"</div></html>"));
            setVisible(false);
        }
        @Override protected void paintComponent(Graphics g) { UiKit.softFrame(g,this,32,SURFACE.color()); }
        /** During the opening the cheetah is not here yet: its place stays empty until it lands. */
        void away(boolean on) { hearts.away(on); }
        /** Where the opening puts the cheetah down, or null when the card is not on the screen. */
        Rectangle medalIn(Component other) {
            return hearts.isShowing()?SwingUtilities.convertRectangle(hearts.getParent(),hearts.getBounds(),other):null;
        }
        /** What it does next, or a warning when heroes of the player whose turn it is are in danger. */
        void show(CheetahHunt cheetah,java.util.List<CheetahHunt.Danger> dangers) {
            setVisible(cheetah!=null);
            if(cheetah==null) return;
            hearts.set(cheetah.livesLeft(),cheetah.lives());
            Messages.set(left,"Hearts left: "+cheetah.livesLeft());
            int steps=cheetah.plan().size();
            CheetahHunt.Danger worst=dangers.stream().filter(CheetahHunt.Danger::target).findFirst()
                    .orElse(dangers.isEmpty()?null:dangers.get(0));
            Theme.foreground(next,worst==null?TEXT:ACCENT);
            String piece=worst==null?"":""+(Integer.parseInt(worst.pieceId().substring(worst.pieceId().indexOf('-')+1))+1);
            String text=cheetah.hasWon()?"The cheetah won"
                    :worst!=null && worst.target()?"Careful! Piece "+piece+" will be caught if it stays there alone"
                    :dangers.size()>1?"Careful! The cheetah is close to "+dangers.size()+" of your heroes"
                    :worst!=null?"Careful! The cheetah is close to piece "+piece
                    :steps==0?"It stays where it is this round"
                    :steps==1?"After this round it runs one square"
                    :"After this round it runs "+steps+" squares";
            Messages.bind(next,()->next.setText("<html><div style='width:150px;text-align:"
                    +(Messages.isHebrew()?"right":"left")+"'>"+Messages.get(text)+"</div></html>"));
        }
    }

    private static JLabel leading(String text,int size,int weight,Theme.Tone tone) {
        JLabel label=Theme.label(text,size,weight,tone);
        label.setHorizontalAlignment(SwingConstants.LEADING);
        return label;
    }

    /** An on/off switch in the look of the day and night switch; Space and Enter work too. */
    private static final class Switch extends JToggleButton {
        Switch() {
            setPreferredSize(new Dimension(74,36));
            setOpaque(false);setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,0),"pressed");
            getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,0,true),"released");
            Messages.bind(this,()->getAccessibleContext().setAccessibleName(Messages.get(NAME)));
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D d=(Graphics2D)g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int y=(getHeight()-32)/2;
            boolean on=isSelected(), end=on==getComponentOrientation().isLeftToRight();
            d.setColor((on?PRIMARY:BUTTON).color());d.fillRoundRect(3,y,66,30,30,30);
            d.setColor((isFocusOwner()?ACCENT:BORDER).color());
            d.setStroke(new BasicStroke(isFocusOwner()?2.5f:1f));d.drawRoundRect(3,y,66,30,30,30);
            d.setColor((on?ON_PRIMARY:ON_BUTTON).color());d.fillOval(end?41:7,y+3,24,24);
            d.dispose();
        }
    }
}
