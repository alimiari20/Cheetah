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
    private final JTable table=new JTable(model);
    private final JTextArea details=UiKit.area("",4);
    private final JLabel count=UiKit.goldLabel("COMPLETED MATCHES  •  0");
    private final JLabel replayStatus=UiKit.sub("");
    private final JButton watch=Theme.button("WATCH REPLAY",true);
    private Set<Integer> available=Set.of();
    private List<HistoryRepository.Entry> records=List.of();
    private final JComboBox<String> mode=new JComboBox<>(new String[]{"Regular Ludo","All games","Ludo 13"});
    private List<Properties> teams=List.of();
    private int regularCount;
    private boolean refreshing;
    private final JLabel heading=UiKit.goldLabel("FINAL RANKINGS");
    private GameFrame owner(){return (GameFrame)SwingUtilities.getWindowAncestor(this);}
    public HistoryPage(Runnable back,Runnable export,java.util.function.Consumer<HistoryRepository.Entry> replay){
        super(new BorderLayout(15,16));setBorder(new EmptyBorder(20,30,23,30));
        JPanel top=UiKit.transparent(new BorderLayout(10,0));
        JButton b=Theme.button("← BACK",false);b.addActionListener(e->back.run());top.add(b,BorderLayout.LINE_START);
        JPanel center=UiKit.transparent(new GridLayout(2,1));center.add(UiKit.title("GAME HISTORY",27));
        center.add(UiKit.sub("Match results"));top.add(center,BorderLayout.CENTER);
        JButton exp=Theme.button("EXPORT CSV ↗",true);exp.addActionListener(e->{
            int selected=mode.getSelectedIndex();
            if(selected==1){
                int choice=JOptionPane.showOptionDialog(this,Messages.get("Choose export"),Messages.get("EXPORT CSV ↗"),JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,new String[]{Messages.get("Regular CSV"),Messages.get("Team CSV")},null);
                if(choice<0)return;
                selected=choice*2;
            }
            if(selected==2)TeamHistory.export(owner(),teams);else export.run();
        });top.add(exp,BorderLayout.LINE_END);
        add(top,BorderLayout.NORTH);
        JPanel body=new UiKit.GlassCard(new BorderLayout(12,13));body.setBorder(new EmptyBorder(15,16,16,16));
        JPanel modes=UiKit.transparent(new BorderLayout());
        modes.add(count);
        var filters=UiKit.transparent(new FlowLayout(FlowLayout.TRAILING,6,0));
        Messages.renderCombo(mode);mode.setPreferredSize(new Dimension(155,40));
        mode.addActionListener(e->{
            if(refreshing)return;
            if(mode.getSelectedIndex()==0){teams=List.of();populate();return;}
            TeamHistory.work(owner(),()->new HistoryRepository().teamEntries(true),this::setTeamEntries,()->mode.setSelectedIndex(0));
        });
        filters.add(mode);
        var stats=Theme.button("Statistics",false);
        stats.addActionListener(e->{int selected=mode.getSelectedIndex();TeamHistory.work(owner(),()->modelStats(selected),result->StatisticsDialog.show(owner(),result));});
        filters.add(stats);modes.add(filters,BorderLayout.LINE_END);
        body.add(modes,BorderLayout.NORTH);
        var order=new TableRowSorter<>(model);
        order.setComparator(0,Comparator.comparing(HistoryPage::completed));
        for(int i=0;i<model.getColumnCount();i++)order.setSortable(i,false);
        table.setRowSorter(order);
        order.setSortKeys(List.of(new RowSorter.SortKey(0,SortOrder.DESCENDING)));
        table.setFont(Theme.font(13,Font.PLAIN));table.setRowHeight(38);table.setShowGrid(false);
        Theme.background(table,BACKGROUND);Theme.foreground(table,TEXT);
        Theme.tableSelection(table);
        table.getTableHeader().setFont(Theme.font(12,Font.BOLD));Theme.foreground(table.getTableHeader(),ACCENT);
        Theme.background(table.getTableHeader(),SECONDARY);
        TableCellRenderer headerRenderer=table.getTableHeader().getDefaultRenderer();
        table.getTableHeader().setDefaultRenderer((t,value,selected,focus,row,column) ->
                headerRenderer.getTableCellRendererComponent(t,Messages.get(value.toString()),selected,focus,row,column));
        table.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value == null ? null : Messages.get(value.toString()));
            }
        });
        Messages.set(details,"Choose a match to view final rankings.");
        table.setFillsViewportHeight(true);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(e->showSelected());
        JScrollPane scroll=new JScrollPane(table);Theme.background(scroll.getViewport(),BACKGROUND);
        Theme.lineBorder(scroll,null);
        body.add(scroll,BorderLayout.CENTER);
        JPanel foot=UiKit.transparent(new BorderLayout(0,8));foot.add(heading,BorderLayout.NORTH);
        details.setEditable(false);details.setFocusable(false);Theme.background(details,BACKGROUND);
        foot.add(new JScrollPane(details),BorderLayout.CENTER);foot.setPreferredSize(new Dimension(350,176));
        JPanel replayControls=UiKit.transparent(new FlowLayout(FlowLayout.TRAILING,8,0));
        watch.addActionListener(event -> {
            var team=selectedTeam();
            if(team!=null){TeamHistory.play(owner(),team);return;}
            var entry=selectedEntry();
            if(entry!=null && available.contains(entry.gameId())) replay.accept(entry);
        });
        watch.setVisible(false);
        replayControls.add(replayStatus);replayControls.add(watch);
        foot.add(replayControls,BorderLayout.SOUTH);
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
            model.addRow(new Object[]{date,difficulty,e.players(),e.winner(),String.format("%02d:%02d:%02d",e.seconds()/3600,(e.seconds()/60)%60,e.seconds()%60)});
        }
        for(var t:teams){
            var date=Instant.parse(t.getProperty("captured")).atZone(ZoneId.systemDefault()).format(DATE);
            long seconds=Long.parseLong(t.getProperty("elapsed"))/1000;
            model.addRow(new Object[]{date,Messages.get("Ludo 13"),4,TeamHistory.winners(t),String.format("%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)});
        }
        if(model.getRowCount()>0)table.setRowSelectionInterval(0,0);
        else {
            Messages.set(details,"No completed matches yet. Play a full game to create a history record.");
            updateReplayControl(null);
        }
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
    }
}
