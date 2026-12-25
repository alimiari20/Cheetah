package view;

import model.AiLevel;
import model.PlayerQueue;
import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Supplier;

/** Edits the next setup only. The queue retains assigned names until startup succeeds. */
final class PlayerQueuePanel extends JPanel {
    private final PlayerQueue queue;
    private final JList<String> waiting = new JList<>();
    private final JTextField input = UiKit.field("");
    private final JLabel status = UiKit.sub(" ");
    private final JButton up = Theme.button("Move up",false);
    private final JButton down = Theme.button("Move down",false);
    private final JButton remove = Theme.button("Remove",false);
    private final JButton assign = Theme.button("Use seat",true);

    static JButton button(PlayerQueue queue, Supplier<List<String>> names, JTextField[] fields,
                          List<JComboBox<AiLevel>> controls) {
        JButton button = Theme.button("Waiting players",false);
        button.addActionListener(e -> {
            var panel = new PlayerQueuePanel(queue,names,fields,controls);
            Dialogs.showPage(SwingUtilities.getWindowAncestor(button),FitWidthPanel.scroll(panel),"Waiting players");
        });
        return button;
    }

    static void manage(Window owner, PlayerQueue queue, List<String> players) {
        var panel = new PlayerQueuePanel(queue,()->players,null,List.of());
        Dialogs.showPage(owner,FitWidthPanel.scroll(panel),"Waiting players");
    }

    static boolean confirm(Component parent, PlayerQueue queue, List<String> players) {
        List<String> joining = queue.joining(players);
        if (joining.isEmpty()) return true;
        var label = UiKit.area("",3);
        label.setEditable(false);
        label.setColumns(32);
        label.setText(Messages.get("Start with these waiting players?")+"\n"+String.join(", ",joining));
        return Dialogs.showConfirmDialog(parent,label,"Waiting players",JOptionPane.YES_NO_OPTION)
                == JOptionPane.YES_OPTION;
    }

    PlayerQueuePanel(PlayerQueue queue, Supplier<List<String>> names, JTextField[] fields,
                     List<JComboBox<AiLevel>> controls) {
        super(new BorderLayout(10,10));
        this.queue = queue;
        setOpaque(false);
        JPanel entry = UiKit.transparent(new BorderLayout(8,8));
        JLabel prompt = UiKit.sub("Player name");
        prompt.setLabelFor(input);
        entry.add(prompt,BorderLayout.LINE_START);
        entry.add(input,BorderLayout.CENTER);
        JButton add = Theme.button("Add player",true);
        entry.add(add,BorderLayout.LINE_END);
        entry.add(status,BorderLayout.SOUTH);
        add(entry,BorderLayout.NORTH);
        waiting.setVisibleRowCount(7);
        waiting.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        waiting.setFont(Theme.font(16,Font.PLAIN));
        waiting.getAccessibleContext().setAccessibleName(Messages.get("Waiting players"));
        waiting.setCellRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int i,
                                                                   boolean selected,boolean focus) {
                return super.getListCellRendererComponent(list,(i+1)+". "+value,i,selected,focus);
            }
        });
        add(new JScrollPane(waiting),BorderLayout.CENTER);
        JPanel actions = UiKit.transparent(new GridLayout(0,1,8,8));
        JPanel order = UiKit.transparent(new GridLayout(1,3,8,8));
        order.add(up); order.add(down); order.add(remove);
        actions.add(order);
        add(actions,BorderLayout.SOUTH);
        var seats = new JComboBox<>(names.get().toArray(String[]::new));
        seats.getAccessibleContext().setAccessibleName(Messages.get("Use seat"));
        JPanel row = UiKit.transparent(new BorderLayout(8,8));
        row.add(seats,BorderLayout.CENTER);
        row.add(assign,BorderLayout.LINE_END);
        if(fields!=null) actions.add(row);
        if(fields!=null) {
            var hint=UiKit.area("",2);
            hint.setEditable(false);
            hint.setFocusable(false);
            Messages.set(hint,"Changes apply to setup only. Start the match to leave the queue.");
            actions.add(hint);
        }
        waiting.addListSelectionListener(e -> updateButtons());
        add.addActionListener(e -> {
            switch(queue.add(input.getText(),names.get())){
                case INVALID -> Messages.set(status,"Enter a name of 1 to 24 characters.");
                case DUPLICATE -> Messages.set(status,"This player is already seated or waiting.");
                case ADDED -> {
                    input.setText("");
                    reload(queue.snapshot().size()-1);
                    input.requestFocusInWindow();
                }
            }
        });
        input.addActionListener(e -> add.doClick());
        up.addActionListener(e -> move(-1));
        down.addActionListener(e -> move(1));
        remove.addActionListener(e -> {
            if(queue.remove(waiting.getSelectedValue())) reload(waiting.getSelectedIndex());
        });
        if(fields!=null) assign.addActionListener(e -> {
            int i = seats.getSelectedIndex();
            String player = waiting.getSelectedValue();
            if(i<0 || player==null)return;
            if(names.get().stream().anyMatch(player::equalsIgnoreCase)){
                Messages.set(status,"This player is already seated or waiting.");
                return;
            }
            if(Dialogs.showConfirmDialog(this,"Replace the selected setup seat with this human player?",
                    "Waiting players",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            fields[i].setText(player);
            controls.get(i).setSelectedItem(AiLevel.HUMAN);
            seats.setModel(new DefaultComboBoxModel<>(names.get().toArray(String[]::new)));
            seats.setSelectedIndex(i);
            Messages.set(status,"Seat updated in setup.");
        });
        reload(0);
    }

    private void move(int offset) {
        if(queue.move(waiting.getSelectedValue(),offset))reload(waiting.getSelectedIndex()+offset);
    }

    private void reload(int index) {
        Messages.set(status," ");
        var names = queue.snapshot();
        waiting.setListData(names.toArray(String[]::new));
        if(!names.isEmpty()){
            waiting.setSelectedIndex(Math.min(index,names.size()-1));
            waiting.ensureIndexIsVisible(waiting.getSelectedIndex());
        }
        updateButtons();
    }

    private void updateButtons() {
        int i=waiting.getSelectedIndex();
        up.setEnabled(i>0);
        down.setEnabled(i>=0 && i+1<waiting.getModel().getSize());
        remove.setEnabled(i>=0);
        assign.setEnabled(i>=0);
    }
}
