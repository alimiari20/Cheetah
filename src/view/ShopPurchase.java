package view;

import java.awt.*;
import java.util.Arrays;
import javax.swing.*;
import model.PlayerProfile;
import model.ShopItem;

/** One modal step for both first purchase and returning players. No PIN enters a String. */
final class ShopPurchase implements AutoCloseable {
    final char[] pin;
    final char[] confirmation;

    private ShopPurchase(JPasswordField first,JPasswordField second) {
        pin=first.getPassword();
        confirmation=second==null ? null : second.getPassword();
    }

    @Override public void close() {
        Arrays.fill(pin,'\0');
        if (confirmation!=null) Arrays.fill(confirmation,'\0');
    }

    private static void row(JPanel panel,JComponent component) {
        var c=new GridBagConstraints();
        c.gridwidth=GridBagConstraints.REMAINDER;
        c.fill=GridBagConstraints.HORIZONTAL;
        c.weightx=1;
        c.insets=new Insets(3,8,3,8);
        panel.add(component,c);
    }

    private static JPasswordField field(JPanel panel,String label,String name) {
        var field=new JPasswordField(8);
        field.setName(name);
        UiKit.styleField(field);
        field.setHorizontalAlignment(SwingConstants.CENTER);
        var title=Theme.label(label,13,Font.BOLD,Theme.Tone.TEXT);
        title.setLabelFor(field);
        var line=UiKit.transparent(new BorderLayout(12,0));
        line.add(title,BorderLayout.LINE_START);
        line.add(field,BorderLayout.CENTER);
        row(panel,line);
        return field;
    }

    private boolean valid() {
        if (pin.length!=4) return false;
        for (char digit:pin) if (digit<'0' || digit>'9') return false;
        return confirmation==null || Arrays.equals(pin,confirmation);
    }

    static ShopPurchase ask(Component owner, PlayerProfile player, ShopItem item, boolean enrolled) {
        var panel=new JPanel(new GridBagLayout());
        Theme.background(panel,Theme.Tone.BACKGROUND);
        panel.setBorder(BorderFactory.createEmptyBorder(8,4,8,4));
        var name=new JLabel("",SwingConstants.CENTER);
        Theme.foreground(name,Theme.Tone.TEXT);
        name.setFont(Theme.font(14,Font.BOLD));
        name.putClientProperty("html.disable",true);
        name.setText(player.name());
        row(panel,name);
        var product=new JLabel("",SwingConstants.CENTER);
        product.setFont(Theme.font(14,Font.BOLD));
        Theme.foreground(product,Theme.Tone.TEXT);
        Messages.bind(product,() -> product.setText(Messages.get(item.label)+"   ·   "+item.price+" "+Messages.get("PAWS")));
        row(panel,product);
        if (!enrolled) {
            row(panel,UiKit.sub("First purchase sets this local PIN."));
            row(panel,UiKit.sub("A name alone cannot verify ownership."));
        }
        var first=field(panel,enrolled?"Enter your 4-digit PIN":"Choose a 4-digit PIN","shopPin");
        var second=enrolled ? null : field(panel,"Confirm PIN","confirmPin");
        Messages.bind(panel,() -> panel.applyComponentOrientation(Messages.orientation()));
        var dialog=new GameDialog(owner instanceof Window window ? window : SwingUtilities.getWindowAncestor(owner),
                "Confirm purchase");
        var actions=UiKit.transparent(new GridLayout(1,2,10,0));
        var buy=Theme.button(enrolled?"BUY":"SAVE & BUY",true);
        var cancel=Theme.button("Cancel",false);
        actions.add(buy);
        actions.add(cancel);
        var body=new JPanel(new BorderLayout(0,8));
        Theme.background(body,Theme.Tone.BACKGROUND);
        body.setBorder(BorderFactory.createEmptyBorder(8,12,12,12));
        body.add(FitWidthPanel.scroll(panel),BorderLayout.CENTER);
        body.add(actions,BorderLayout.SOUTH);
        GlobalHeader.install(dialog,body,true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var root=dialog.getRootPane();
        root.setDefaultButton(buy);
        root.registerKeyboardAction(e -> dialog.dispose(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        cancel.addActionListener(e -> dialog.dispose());
        buy.addActionListener(e -> {
            root.putClientProperty("shopConfirmed",Boolean.TRUE);
            dialog.dispose();
        });
        TextScale.apply(dialog);
        dialog.pack();
        SwingUtilities.invokeLater(first::requestFocusInWindow);
        try {
            dialog.setVisible(true);
            if (!Boolean.TRUE.equals(root.getClientProperty("shopConfirmed"))) return null;
            var entered=new ShopPurchase(first,second);
            if (entered.valid()) return entered;
            entered.close();
            Dialogs.showMessageDialog(owner,"Use four digits and matching PINs.");
            return null;
        } finally {
            first.setText("");
            if (second!=null) second.setText("");
            dialog.dispose();
        }
    }
}
