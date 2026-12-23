package view;

import static view.Theme.Tone.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;

import model.HistoryRepository;

import java.awt.*;
import java.util.*;
import java.util.List;

/** Full-page game history table, match details and CSV export. */
public final class HistoryPage extends UiKit.GradientPage {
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
    public HistoryPage(Runnable back,Runnable export,java.util.function.Consumer<HistoryRepository.Entry> replay){
        super(new BorderLayout(15,16));setBorder(new EmptyBorder(20,30,23,30));
        JPanel top=UiKit.transparent(new BorderLayout(10,0));
        JButton b=Theme.button("← BACK",false);b.addActionListener(e->back.run());top.add(b,BorderLayout.LINE_START);
        JPanel center=UiKit.transparent(new GridLayout(2,1));center.add(UiKit.title("GAME HISTORY",27));
        center.add(UiKit.sub("Regular Ludo  •  Ranking and match results"));top.add(center,BorderLayout.CENTER);
        JButton exp=Theme.button("EXPORT CSV ↗",true);exp.addActionListener(e->export.run());top.add(exp,BorderLayout.LINE_END);
        add(top,BorderLayout.NORTH);
        JPanel body=new UiKit.GlassCard(new BorderLayout(12,13));body.setBorder(new EmptyBorder(15,16,16,16));
        JPanel modes=UiKit.transparent(new BorderLayout());
        modes.add(count);
        JButton teams=Theme.button("LUDO 13 HISTORY",false);
        teams.setPreferredSize(new Dimension(195,42));
        teams.addActionListener(e->TeamHistory.open((GameFrame)SwingUtilities.getWindowAncestor(this),true));
        modes.add(teams,BorderLayout.LINE_END);
        body.add(modes,BorderLayout.NORTH);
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
        JPanel foot=UiKit.transparent(new BorderLayout(0,8));foot.add(UiKit.goldLabel("FINAL RANKINGS"),BorderLayout.NORTH);
        details.setEditable(false);details.setFocusable(false);Theme.background(details,BACKGROUND);
        foot.add(new JScrollPane(details),BorderLayout.CENTER);foot.setPreferredSize(new Dimension(350,130));
        JPanel replayControls=UiKit.transparent(new FlowLayout(FlowLayout.TRAILING,8,0));
        watch.addActionListener(event -> {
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
        this.records=List.copyOf(entries);Messages.set(count,"COMPLETED MATCHES  •  "+records.size());
        model.setRowCount(0);
        for(HistoryRepository.Entry e:records) {
            String date=e.date();
            String difficulty = e.difficulty().equalsIgnoreCase("thunder") ? Messages.get("Thunder") : e.difficulty();
            model.addRow(new Object[]{date,difficulty,e.players(),e.winner(),String.format("%02d:%02d:%02d",e.seconds()/3600,(e.seconds()/60)%60,e.seconds()%60)});
        }
        if(!records.isEmpty())table.setRowSelectionInterval(0,0);
        else {
            Messages.set(details,"No completed matches yet. Play a full game to create a history record.");
            updateReplayControl(null);
        }
    }
    HistoryRepository.Entry selectedEntry(){
        int row=table.getSelectedRow();
        return row<0||row>=records.size()?null:records.get(table.convertRowIndexToModel(row));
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
