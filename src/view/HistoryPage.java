package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;

import model.HistoryRepository;
import model.MatchStatistics;

import java.awt.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.List;

/** Full-page game history table, match details and CSV export. */
public final class HistoryPage extends UiKit.GradientPage {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM/uuuu; HH:mm:ss",Locale.ROOT);
    private static LocalDateTime completed(String value){
        try{return LocalDateTime.parse(value,DATE);}
        catch(DateTimeParseException invalid){return LocalDateTime.MIN;}
    }
    private final DefaultTableModel model=new DefaultTableModel(new Object[]{"DATE", "DIFFICULTY", "PLAYERS", "WINNER", "DURATION"},0){
        @Override public boolean isCellEditable(int row,int column){return false;}
    };
    private final HistoryTable table=new HistoryTable(model);
    private final JTextArea details=UiKit.area("",4);
    private final JLabel count=UiKit.goldLabel("COMPLETED MATCHES  •  0");
    private final JLabel replayStatus=UiKit.sub("");
    private final JButton watch=new SoftUi.Pill("WATCH REPLAY",true);
    private final HistoryCounters counters=new HistoryCounters();
    private final RankingCards ranking=new RankingCards();
    private final CardLayout resultViews=new CardLayout();
    private final JPanel results=UiKit.transparent(resultViews);
    private final JPanel foot=UiKit.transparent(new BorderLayout(0,6));
    private long openedAt=System.nanoTime();
    private double drift;
    private final javax.swing.Timer motion=new javax.swing.Timer(33,event->move());
    private Set<Integer> available=Set.of();
    private List<HistoryRepository.Entry> records=List.of();
    private final JComboBox<String> mode=new JComboBox<>(new String[]{"Regular Ludo","All games","Ludo 13"});
    private List<Properties> teams=List.of();
    private int regularCount;
    private boolean refreshing;
    private final JLabel heading=UiKit.goldLabel("FINAL RANKINGS");
    private GameFrame owner(){return (GameFrame)SwingUtilities.getWindowAncestor(this);}
    public HistoryPage(Runnable back,Runnable export,java.util.function.Consumer<HistoryRepository.Entry> replay){
        super(new BorderLayout(15,8));setBorder(new EmptyBorder(10,26,8,26));
        addHierarchyListener(event->{
            if((event.getChangeFlags()&java.awt.event.HierarchyEvent.SHOWING_CHANGED)==0)return;
            if(isShowing())play();else motion.stop();
        });
        JPanel top=UiKit.transparent(new BorderLayout(10,0));
        JButton b=new SoftUi.Pill("← BACK",false);b.addActionListener(e->back.run());
        JPanel center=MenuStyle.column();
        for(JLabel line:new JLabel[]{UiKit.title("GAME HISTORY",27),UiKit.sub("Match results")}){
            line.setAlignmentX(CENTER_ALIGNMENT);center.add(line);
        }
        top.add(center,BorderLayout.CENTER);
        JButton exp=new SoftUi.Pill("EXPORT CSV ↗",true);exp.addActionListener(e->{
            int selected=mode.getSelectedIndex();
            if(selected==1){
                int choice=Dialogs.choose(this,"Choose export","EXPORT CSV ↗","Regular CSV","Team CSV");
                if(choice<0)return;
                selected=choice*2;
            }
            if(selected==2)TeamHistory.export(owner(),teams);else export.run();
        });top.add(centered(b,exp),BorderLayout.LINE_START);top.add(centered(exp,b),BorderLayout.LINE_END);
        JPanel head=UiKit.transparent(new BorderLayout(0,6));
        head.add(top,BorderLayout.NORTH);head.add(counters);add(head,BorderLayout.NORTH);
        JPanel body=new SoftUi.Card(new BorderLayout(12,6));body.setBorder(new EmptyBorder(12,20,14,20));
        JPanel modes=UiKit.transparent(new BorderLayout());
        count.setBorder(new EmptyBorder(0,4,0,4));modes.add(count);
        var filters=UiKit.transparent(new FlowLayout(FlowLayout.TRAILING,4,0));
        Messages.renderCombo(mode);mode.putClientProperty(SoftUi.ROUND,true);mode.updateUI();
        mode.setPreferredSize(new Dimension(172,46));
        mode.addActionListener(e->{
            if(refreshing)return;
            if(mode.getSelectedIndex()==0){teams=List.of();populate();return;}
            TeamHistory.work(owner(),()->new HistoryRepository().teamEntries(true),this::setTeamEntries,()->mode.setSelectedIndex(0));
        });
        filters.add(mode);
        var stats=new SoftUi.Pill("Statistics",false);
        stats.addActionListener(e->{int selected=mode.getSelectedIndex();TeamHistory.work(owner(),()->modelStats(selected),result->StatisticsDialog.show(owner(),result));});
        filters.add(stats);modes.add(filters,BorderLayout.LINE_END);
        body.add(modes,BorderLayout.NORTH);
        var order=new TableRowSorter<>(model);
        order.setComparator(0,Comparator.comparing(HistoryPage::completed));
        for(int i=0;i<model.getColumnCount();i++)order.setSortable(i,false);
        table.setRowSorter(order);
        order.setSortKeys(List.of(new RowSorter.SortKey(0,SortOrder.DESCENDING)));
        Messages.set(details,"Choose a match to view final rankings.");
        table.setFillsViewportHeight(true);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e->showSelected());
        JScrollPane scroll=MenuStyle.scroll(table);
        scroll.setColumnHeaderView(table.getTableHeader());scroll.getColumnHeader().setOpaque(false);
        scroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);   // the strips have the card behind them
        body.add(scroll,BorderLayout.CENTER);
        heading.setBorder(new EmptyBorder(0,4,0,4));
        details.setEditable(false);details.setFocusable(false);Theme.background(details,BACKGROUND);
        var text=new SoftUi.TextPanel(details);
        foot.add(heading,BorderLayout.NORTH);
        results.addComponentListener(new java.awt.event.ComponentAdapter(){
            @Override public void componentResized(java.awt.event.ComponentEvent event){chooseResultView();}
        });
        results.add(ranking,"cards");results.add(text,"text");foot.add(results,BorderLayout.CENTER);
        JPanel replayControls=UiKit.transparent(new FlowLayout(FlowLayout.TRAILING,8,0));
        watch.addActionListener(event -> {
            var team=selectedTeam();
            if(team!=null){TeamHistory.play(owner(),team);return;}
            var entry=selectedEntry();
            if(entry!=null && available.contains(entry.gameId())) replay.accept(entry);
        });
        watch.setVisible(false);
        replayControls.add(replayStatus);replayControls.add(watch);
        foot.add(replayControls,BorderLayout.LINE_END);
        body.add(foot,BorderLayout.SOUTH);add(body,BorderLayout.CENTER);
    }
    public void setEntries(List<HistoryRepository.Entry> entries,Set<Integer> replayIds){
        available=new HashSet<>(replayIds);
        records=List.copyOf(entries);teams=List.of();
        refreshing=true;try{mode.setSelectedIndex(0);}finally{refreshing=false;}
        populate();
    }
    private static MatchStatistics modelStats(int mode)throws java.io.IOException{
        return MatchStatistics.load(new HistoryRepository(),mode!=2,mode!=0);
    }
    void setTeamEntries(List<Properties> rows){
        teams=List.copyOf(rows);
        populate();
    }
    private void populate(){
        table.clearSelection();model.setRowCount(0);
        regularCount=mode.getSelectedIndex()==2?0:records.size();
        Messages.set(count,"COMPLETED MATCHES  •  "+(regularCount+teams.size()));
        for(int i=0;i<regularCount;i++){
            var e=records.get(i);
            String date=e.date();
            String difficulty = e.difficulty().equalsIgnoreCase("thunder") ? Messages.get("Thunder") : e.difficulty();
            model.addRow(new Object[]{date,difficulty,e.players(),e.winner(),String.format(Locale.ROOT,"%02d:%02d:%02d",e.seconds()/3600,(e.seconds()/60)%60,e.seconds()%60)});
        }
        for(var t:teams){
            var date=Instant.parse(t.getProperty("captured")).atZone(ZoneId.systemDefault()).format(DATE);
            long seconds=Long.parseLong(t.getProperty("elapsed"))/1000;
            model.addRow(new Object[]{date,Messages.get("Ludo 13"),4,TeamHistory.winners(t),String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)});
        }
        counters.show(records.subList(0,regularCount),teams.size(),mode.getSelectedIndex()!=2);
        play();
        if(model.getRowCount()>0)table.setRowSelectionInterval(0,0);
        else {
            chooseResultView();
            Messages.set(details,"No completed matches yet. Play a full game to create a history record.");
            updateReplayControl(null);
        }
    }
    /** A part at its own size, on a place as wide as the wider of the two: so the title stays in the middle. */
    private static JPanel centered(JComponent part,JComponent opposite){
        JPanel holder=new JPanel(new BorderLayout()){
            @Override public Dimension getPreferredSize(){
                Dimension own=part.getPreferredSize();
                return new Dimension(Math.max(own.width,opposite.getPreferredSize().width),own.height);
            }
            @Override public void doLayout(){
                Dimension own=part.getPreferredSize();
                boolean left=getX()<getParent().getWidth()/2;
                part.setBounds(left?0:getWidth()-own.width,(getHeight()-own.height)/2,own.width,own.height);
            }
        };
        holder.setOpaque(false);holder.add(part);return holder;
    }
    /** Starts the short entrance: the rings fill, the numbers count up and the matches slide in. */
    private void play(){
        openedAt=System.nanoTime();
        motion.setDelay(33);
        move();
        if(isShowing())motion.start();
    }
    private void move(){
        double seconds=(System.nanoTime()-openedAt)/1e9;
        if(seconds>3 && motion.getDelay()<66)motion.setDelay(66);   // afterwards only small slow movements are left
        counters.advance(seconds);table.advance(seconds);
        if(SoftUi.still()||!isShowing()||SoftUi.resting(this))return;
        drift=seconds*1.6;
        repaint(Savanna.cloudArea(getWidth(),getHeight()));
    }
    @Override protected void paintComponent(Graphics graphics){
        Graphics2D g=MenuStyle.smooth(graphics);
        Savanna.paintVeiled(g,getWidth(),getHeight(),drift);
        g.dispose();
    }
    /** Cards for the ranking of a regular match; text for Ludo 13, for an empty list and for names that are too long. */
    private void chooseResultView(){
        boolean cards=selectedEntry()!=null && ranking.fit(results.getWidth());
        resultViews.show(results,cards?"cards":"text");
        int height=cards?ranking.getPreferredSize().height
                :details.getFontMetrics(details.getFont()).getHeight()*(mode.getSelectedIndex()==0?4:7)+32;
        if(results.getPreferredSize().height==height)return;
        results.setPreferredSize(new Dimension(300,height));
        revalidate();
    }
    HistoryRepository.Entry selectedEntry(){
        int row=selectedModelRow();
        return row<0||row>=regularCount?null:records.get(row);
    }
    private int selectedModelRow(){
        int row=table.getSelectedRow();
        return row<0?-1:table.convertRowIndexToModel(row);
    }
    Properties selectedTeam(){
        int i=selectedModelRow()-regularCount;
        return i<0||i>=teams.size()?null:teams.get(i);
    }
    public void markReplayUnavailable(int id) {
        if (available.contains(id)) available.remove(id);
        updateReplayControl(selectedEntry());
    }
    private void updateReplayControl(HistoryRepository.Entry entry) {
        boolean playable=entry!=null && available.contains(entry.gameId());
        watch.setVisible(playable);
        Messages.set(replayStatus,entry!=null && !playable?"Replay unavailable":"");
    }
    private void showSelected(){
        var team=selectedTeam();
        Messages.set(heading,team==null?"FINAL RANKINGS":"Team results");
        if(team!=null){
            watch.setVisible(true);Messages.set(replayStatus,"");
            Messages.bind(details,()->{details.setText(TeamHistory.summary(team));details.setCaretPosition(0);});
            chooseResultView();
            return;
        }
        HistoryRepository.Entry e=selectedEntry();
        updateReplayControl(e);
        if(e==null)return;
        List<String> names=e.placements();
        Messages.bind(details, () -> {
            StringBuilder text=new StringBuilder();
            for(int i=0;i<names.size();i++) {
                text.append(i==0?"🏆  ":"#"+(i+1)+"  ").append(names.get(i));
                if(i==0) text.append("  •  ").append(Messages.get("WINNER"));
                text.append("\n");
            }
            details.setText(text.toString());
            details.setCaretPosition(0);
        });
        ranking.show(names);
        chooseResultView();
    }
}
