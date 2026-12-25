package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.*;

import model.PlayerColor;
import model.AiLevel;
import model.FirstPlayerSelection;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;

/**
 * First-player selection: every player rolls one die (with a short rolling animation), highest roll starts,
 * ties are re-rolled by the tied players only. Each player is shown as a card with their knight and a big die.
 * The rules are in model.FirstPlayerSelection (MVC); this dialog only shows them and animates the dice.
 */
public final class FirstPlayerDialog extends GameDialog.Page {
    public record StarterRoll(String player, int die) {}
    public record Selection(int starter, List<StarterRoll> rolls) {}
    private final List<StarterRoll> recordedRolls = new ArrayList<>();
    private final List<String> names;
    private final List<PlayerColor> colors;
    private final List<AiLevel> controls;
    private final Random random;
    private final Random animation=new Random();          // only for the flicker while rolling, never for the result
    private final FirstPlayerSelection selection;
    private final int[] shown;                               // face currently shown on each card (0 = "?")
    private final RollCard[] cards;
    private final JButton continueButton=Theme.button("START GAME  →",true);
    private final JLabel title=UiKit.title("WHO STARTS?",28);
    private final JLabel subtitle=UiKit.sub("Each player rolls one die. The highest roll takes the first turn.");
    private final JLabel notice=Theme.label("",15,Font.BOLD,ACCENT);
    private int rollingCard=-1;
    private boolean cancelled;
    private final javax.swing.Timer aiRoll = new javax.swing.Timer(550, event -> roll());
    private javax.swing.Timer rolling;

    private FirstPlayerDialog(JFrame owner,List<String> names,List<PlayerColor> colors,Random random){
        this(owner,names,colors,Collections.nCopies(names.size(),AiLevel.HUMAN),random);
    }

    private FirstPlayerDialog(JFrame owner,List<String> names,List<PlayerColor> colors,List<AiLevel> controls,Random random){
        super(owner,"CHEETAH LUDO  •  First Player Selection");
        this.names=List.copyOf(names);this.colors=List.copyOf(colors);this.controls=List.copyOf(controls);this.random=random;
        aiRoll.setRepeats(false);
        this.selection=new FirstPlayerSelection(names.size());this.shown=new int[names.size()];this.cards=new RollCard[names.size()];
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);setResizable(true);
        GlobalHeader.install(this,build());
        continueButton.addActionListener(e->dispose());
        continueButton.setEnabled(false);
        // No separate roll button: clicking your own die rolls it. Enter or Space roll too (or start the game at the end).
        Action rollKey=new AbstractAction(){public void actionPerformed(ActionEvent e){
            if(selection.finished()){if(continueButton.isEnabled())continueButton.doClick();}
            else if(!controls.get(selection.currentRoller()).automated())roll();
        }};
        for(String key:new String[]{"ENTER","SPACE"})
            getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key),"rollDie");
        getRootPane().getActionMap().put("rollDie",rollKey);
        setSize(Math.max(720,names.size()*200+120),620);setLocationRelativeTo(owner);update();
    }
    @Override public void dispose() {
        aiRoll.stop();
        if (rolling != null) rolling.stop();
        super.dispose();
    }
    /** The back arrow leaves without a game, also when the starter is already known. */
    @Override protected void processWindowEvent(WindowEvent event) {
        if (event.getID() == WindowEvent.WINDOW_CLOSING) cancelled = true;
        super.processWindowEvent(event);
    }
    private JPanel build(){
        UiKit.GradientPage root=new UiKit.GradientPage(new BorderLayout(0,18));root.setBorder(new EmptyBorder(26,35,26,35));
        JPanel heading=UiKit.transparent(new GridLayout(3,1,0,8));
        notice.setHorizontalAlignment(SwingConstants.CENTER);
        heading.add(title);heading.add(subtitle);heading.add(notice);
        root.add(heading,BorderLayout.NORTH);
        JPanel line=UiKit.transparent(new GridLayout(1,names.size(),16,0));
        for(int i=0;i<names.size();i++){
            final int index=i;
            RollCard card=new RollCard(i);cards[i]=card;
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            card.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){
                if(selection.currentRoller()==index && !controls.get(index).automated())roll();   // the AI rolls by itself
            }});
            line.add(card);
        }
        root.add(line,BorderLayout.CENTER);
        JPanel actions=UiKit.transparent(new GridLayout(1,2,12,0));
        JButton cancel=Theme.button("CANCEL",false);cancel.addActionListener(e->{cancelled=true;dispose();});
        actions.add(cancel);actions.add(continueButton);
        root.add(actions,BorderLayout.SOUTH);return root;
    }
    /** Rolls for the current player: the die flickers for a moment, then shows the real result. */
    private void roll(){
        if(selection.finished() || rollingCard>=0)return;
        int current=selection.currentRoller();int value=random.nextInt(6)+1;
        rollingCard=current;
        final int[] frames={0};
        rolling=new javax.swing.Timer(70,null);
        rolling.addActionListener(e->{
            frames[0]++;
            if(frames[0]<10){shown[current]=animation.nextInt(6)+1;cards[current].repaint();return;}
            rolling.stop();rollingCard=-1;shown[current]=value;
            recordedRolls.add(new StarterRoll(names.get(current),value));
            afterRoll(selection.roll(value));
        });
        rolling.start();
    }
    private void afterRoll(FirstPlayerSelection.Result result){
        if(result==FirstPlayerSelection.Result.NEXT_PLAYER){update();return;}
        if(result==FirstPlayerSelection.Result.WINNER){
            int winner=selection.winner();
            Messages.set(title,"★  "+names.get(winner).toUpperCase(Locale.ROOT)+" STARTS!  ★");
            Theme.foreground(title,Theme.playerText(colors.get(winner)));
            Messages.set(subtitle,"Highest roll: "+selection.highestRoll()+". Turns go clockwise from here.");
            Messages.set(notice,"PRESS START GAME TO GO TO THE BOARD");Theme.foreground(notice,ACCENT);
            continueButton.setEnabled(true);
            getRootPane().setDefaultButton(continueButton);
            for(RollCard c:cards)c.repaint();
        }else{
            Messages.set(title,"IT'S A TIE!");
            Messages.set(subtitle,"Round "+selection.round()+": only the tied players roll again.");
            for(int i:selection.contenders())shown[i]=0;
            update();
        }
    }
    private void update(){
        if(selection.finished())return;
        int index=selection.currentRoller();
        Messages.set(notice,names.get(index).toUpperCase(Locale.ROOT)+", CLICK YOUR DIE TO ROLL!");
        Theme.foreground(notice,Theme.playerText(colors.get(index)));
        boolean automated=controls.get(index).automated();
        if (automated) aiRoll.restart();
        for(RollCard c:cards)c.repaint();
    }
    private int currentRoller(){return selection.currentRoller();}
    private int result(){return cancelled?-1:selection.winner();}

    /** One player's card: name ribbon, their knight and a big die. Highlights who rolls now, ties and the winner. */
    private final class RollCard extends JComponent {
        private final int index;
        RollCard(int index){this.index=index;setPreferredSize(new Dimension(180,280));}
        @Override protected void paintComponent(Graphics g){
            Graphics2D d=(Graphics2D)g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w=getWidth(),h=getHeight(),top=18;
            Color team=Theme.player(colors.get(index));
            int winner=selection.winner();boolean tie=selection.tieRound();
            boolean current=currentRoller()==index, isWinner=winner==index;
            boolean out=(winner>=0&&!isWinner)||(tie&&!selection.isContender(index));   // lost, or not part of the tie-break
            // card body
            d.setColor(SHADOW.color());d.fill(new RoundRectangle2D.Double(3,top+5,w-6,h-top-6,22,22));
            d.setColor(SURFACE.color());d.fill(new RoundRectangle2D.Double(2,top,w-6,h-top-6,22,22));
            Color edge=isWinner?ACCENT.color():current?team:BORDER.color();
            d.setColor(edge);d.setStroke(new BasicStroke(isWinner||current?4f:1.2f));
            d.draw(new RoundRectangle2D.Double(2,top,w-6,h-top-6,22,22));
            // name ribbon in the team colour
            d.setColor(team);d.fill(new RoundRectangle2D.Double(14,top+14,w-34,34,12,12));
            d.setColor(Theme.teamInk(team));d.setFont(Theme.font(15,Font.BOLD));
            String name=names.get(index);
            FontMetrics fm=d.getFontMetrics();
            while(fm.stringWidth(name)>w-50 && name.length()>3) name=name.substring(0,name.length()-2)+"…";
            d.drawString(name,(w-6)/2-fm.stringWidth(name)/2,top+37);
            // the player's knight
            // three whole pixels per art pixel, more on a tall card; the feet stay above the die
            int pixel=h>=520?5:h>=420?4:3;
            double hero=pixel*88/3.0;
            BoardPanel.paintHero(d,0,team,(w-6)/2.0,top+48+hero*.68+(pixel-3)*7,hero,false);
            // the die
            int s=pixel*64/3, dx=(w-6)/2-s/2, dy=h-s-30;
            drawDie(d,dx,dy,s,shown[index],rollingCard==index);
            if(out){                                                                     // dim players who are out
                d.setColor(SCRIM.color());d.fill(new RoundRectangle2D.Double(2,top,w-6,h-top-6,22,22));
            }
            // tag above the card
            String tag=isWinner?"★ STARTS FIRST ★":current?(rollingCard==index?"ROLLING...":
                    controls.get(index).automated()?"AI is thinking…":"CLICK THE DIE"):
                    (tie&&selection.isContender(index)&&selection.rollOf(index)==0?"TIE - ROLL AGAIN":null);
            if(tag!=null){
                d.setFont(Theme.font(12,Font.BOLD));
                int tw=d.getFontMetrics().stringWidth(Messages.get(tag))+22, tx=(w-6)/2-tw/2;
                d.setColor(isWinner?PRIMARY.color():team);d.fill(new RoundRectangle2D.Double(tx,2,tw,28,14,14));
                d.setColor(isWinner?ON_PRIMARY.color():Theme.teamInk(team));d.drawString(Messages.get(tag),tx+11,21);
            }
            d.dispose();
        }
        private void drawDie(Graphics2D d,int x,int y,int s,int value,boolean rolling){
            Color ink=Theme.INK;
            d.setColor(SHADOW.color());d.fill(new RoundRectangle2D.Double(x+4,y+5,s,s,14,14));
            d.setColor(rolling?Theme.DIE:Color.WHITE);d.fill(new RoundRectangle2D.Double(x,y,s,s,14,14));
            d.setColor(ink);d.setStroke(new BasicStroke(2.5f));d.draw(new RoundRectangle2D.Double(x,y,s,s,14,14));
            if(value<=0){
                d.setFont(Theme.font(s/2,Font.BOLD));
                FontMetrics fm=d.getFontMetrics();d.drawString("?",x+s/2-fm.stringWidth("?")/2,y+s/2+s*3/16);return;
            }
            int[][] pts={{1,1},{2,1},{3,1},{1,2},{2,2},{3,2},{1,3},{2,3},{3,3}};
            int[][] index={{4},{0,8},{0,4,8},{0,2,6,8},{0,2,4,6,8},{0,2,3,5,6,8}};
            double step=s/4.0, r=s*.085;
            for(int i:index[Math.min(6,value)-1]) d.fill(new Ellipse2D.Double(x+pts[i][0]*step-r,y+pts[i][1]*step-r,2*r,2*r));
        }
    }

    public static int chooseStarter(JFrame owner,List<String> names,Random random){
        return chooseStarter(owner,names,Arrays.asList(PlayerColor.values()).subList(0,names.size()),random);
    }
    public static int chooseStarter(JFrame owner,List<String> names,List<PlayerColor> colors,Random random){
        FirstPlayerDialog dlg=new FirstPlayerDialog(owner,names,colors,random);dlg.setVisible(true);return dlg.result();
    }
    public static int chooseStarter(JFrame owner,List<String> names,List<PlayerColor> colors,
                                    List<AiLevel> controls,Random random){
        return chooseRecordedStarter(owner,names,colors,controls,random).starter();
    }
    public static Selection chooseRecordedStarter(JFrame owner,List<String> names,List<PlayerColor> colors,
                                                   List<AiLevel> controls,Random random){
        FirstPlayerDialog dlg=new FirstPlayerDialog(owner,names,colors,controls,random);
        dlg.setVisible(true);
        return new Selection(dlg.result(),List.copyOf(dlg.recordedRolls));
    }
}
