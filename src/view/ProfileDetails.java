package view;

import model.*;
import javax.swing.*;
import java.awt.*;
import java.util.function.BiConsumer;

/** Summary for the focused setup seat. The shop owns the actual collection. */
final class ProfileDetails extends JPanel {
    private final JTextArea notice=UiKit.area("",2);
    private final JComboBox<String> looks=new JComboBox<>();
    private final JLabel count=UiKit.sub("");
    private final JComponent preview=new JComponent() {
        @Override protected void paintComponent(Graphics g) {
            if (player!=null) BoardPanel.paintDressed((Graphics2D)g,0,Theme.player(color),
                    getWidth()/2.0,getHeight()*.55,52,false,1,player.equipped());
        }
    };
    private PlayerProfile player;
    private PlayerColor color;
    private boolean updating;
    private boolean busy;

    void setBusy(boolean value) {
        busy=value;
        looks.setEnabled(!busy && !owned.isEmpty());
    }
    private final java.util.List<ShopItem> owned=new java.util.ArrayList<>();

    ProfileDetails(BiConsumer<PlayerProfile,ShopItem> change) {
        super(new BorderLayout(10,4));
        setOpaque(false);
        setVisible(false);
        notice.setEditable(false);
        notice.setFocusable(false);
        notice.setOpaque(false);
        notice.setLineWrap(true);
        notice.setWrapStyleWord(true);
        notice.setColumns(22);
        Theme.foreground(notice,Theme.Tone.TEXT);
        preview.setPreferredSize(new Dimension(76,90));
        add(preview,BorderLayout.LINE_START);
        var content=UiKit.transparent(new BorderLayout(4,4));
        content.add(notice,BorderLayout.CENTER);
        var row=UiKit.transparent(new BorderLayout(6,0));
        row.add(looks,BorderLayout.CENTER);
        row.add(count,BorderLayout.LINE_END);
        content.add(row,BorderLayout.SOUTH);
        add(content,BorderLayout.CENTER);
        looks.addActionListener(e -> {
            if (updating || player==null || looks.getSelectedIndex()<0) return;
            ShopItem next=looks.getSelectedIndex()==0 ? null : owned.get(looks.getSelectedIndex()-1);
            if (next!=player.equipped()) change.accept(player,next);
        });
        Messages.bind(this,this::refresh);
    }

    void showPlayer(PlayerProfile value,PlayerColor team) {
        player=value;
        color=team;
        setVisible(value!=null);
        refresh();
    }

    private void refresh() {
        if (player==null) return;
        updating=true;
        try {
            String text=String.format(Messages.get("%s already plays here, %d paws. Not you? Choose another name."),
                    player.name(),player.paws());
            notice.setText(text);
            notice.getAccessibleContext().setAccessibleName(text);
            looks.getAccessibleContext().setAccessibleName(Messages.get("Current look"));
            looks.removeAllItems();
            looks.addItem(Messages.get("Original Look"));
            owned.clear();
            for (var item:ShopItem.values()) if (player.owned().contains(item)) {
                owned.add(item);
                looks.addItem(Messages.get(item.label));
            }
            looks.setSelectedIndex(player.equipped()==null ? 0 : owned.indexOf(player.equipped())+1);
            count.setText(owned.size()+" / 6");
            looks.setEnabled(!busy && !owned.isEmpty());
            preview.repaint();
        } finally { updating=false; }
    }
}
