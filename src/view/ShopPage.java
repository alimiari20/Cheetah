package view;

import model.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.List;

/** The shop: whose paws are spent, the player's room and the six looks. {@link ShopMotion} only moves the pictures. */
final class ShopPage extends JPanel {
    private static final Color DARK_TEXT=new Color(0x0b2450);
    private final ProfileRepository shop;
    private final ShopMotion motion=new ShopMotion();
    private final Picker profiles = new Picker();
    private final JPanel summary=new Panel();
    private final JScrollPane room=FitWidthPanel.scroll(summary);
    private boolean spoken;
    private final GridLayout layout = new GridLayout(0,3);
    private final JPanel cards = UiKit.transparent(layout);
    private final JLabel paws = caption("",30);
    private final Timer frames = new Timer(40,e -> advance());
    // Only one outstanding mutation per profile. A different profile remains usable.
    private final java.util.Set<java.util.UUID> pending = new java.util.HashSet<>();
    private java.util.UUID greeted;
    private int panelWidth=412, tick;
    private JComponent scene;
    private final ShopArt.Backdrop backdrop=new ShopArt.Backdrop();
    private boolean loaded, failed;

    ShopPage(ProfileRepository shop) {
        super(new BorderLayout());
        this.shop=shop;
        // GameDialog packs before the asynchronous profile list has populated the grid.
        setPreferredSize(new Dimension(1500,894));
        setOpaque(true);                                           // so the menu behind the page is not painted for every movement
        profiles.setEnabled(false);
        profiles.addActionListener(e -> {
            var player=current();
            var id=player==null ? null : player.id();
            if (!java.util.Objects.equals(greeted,id)) {
                motion.stop();
                if (greeted!=null && id!=null) {
                    motion.greet(String.format(Messages.get("Hi %s!"),player.name()));
                    remember(id);
                }
                greeted=id;
            }
            refresh();
        });
        add(new Front(),BorderLayout.NORTH);
        for (var item : ShopItem.values()) cards.add(new Card(item));
        var content=UiKit.transparent(new BorderLayout(19,0));
        content.setBorder(BorderFactory.createEmptyBorder(0,24,8,19));
        content.add(room,BorderLayout.LINE_START);
        content.add(FitWidthPanel.scroll(cards),BorderLayout.CENTER);
        add(content,BorderLayout.CENTER);
        profiles.addPropertyChangeListener("font",e -> SwingUtilities.invokeLater(this::refresh));
        Messages.bind(this,() -> {
            content.applyComponentOrientation(Messages.orientation());
            profiles.applyComponentOrientation(Messages.orientation());
            profiles.getAccessibleContext().setAccessibleName(Messages.get("Select profile"));
            refresh();
        });
        Theme.onAppearance(this,this::refresh);
        addMouseMotionListener(new MouseMotionAdapter() {          // beside the cards
            @Override public void mouseMoved(MouseEvent e) { motion.hover(null); }
        });
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED)==0) return;
            if (isShowing()) frames.start();
            else {
                frames.stop();
                motion.stop();
            }
        });
        ProfileSelector.work(this,shop::profiles,all -> {
            loaded=true;
            profiles.setModel(new DefaultComboBoxModel<>(all.toArray(PlayerProfile[]::new)));
            profiles.setEnabled(!all.isEmpty());
            greeted=all.isEmpty() ? null : all.get(0).id();
            refresh();
        },() -> {
            failed=true;
            refresh();
        },"Unable to load the players. Close this page and try again.");
    }

    ShopMotion motion() { return motion; }

    /** The next visit opens on the player chosen last. A failure only means another order, so nobody is disturbed. */
    private void remember(java.util.UUID id) {
        new SwingWorker<Void,Void>() {
            @Override protected Void doInBackground() throws Exception {
                shop.used(List.of(id));
                return null;
            }
        }.execute();
    }

    private void advance() {
        if (motion.paid()) receive();
        if (SoftUi.away()) return;
        boolean speaking=motion.words()!=null;
        if (motion.still() && !speaking && !spoken) return;
        spoken=speaking;                                           // one more picture after the last word
        showWallet();
        // What is slow is painted less often: the sign and the clouds, then the rays of the cards, then the room.
        if (motion.quick() || ++tick%4==0) repaint();
        else if (tick%2==0) for (var card : cards.getComponents()) ((Card)card).preview.repaint();
        else if (scene!=null) scene.repaint();
    }

    @Override public void doLayout() {
        int width=Math.max(TextScale.textFactor()>1.1?360:310,(int)(getWidth()*.2747));
        if (room.getPreferredSize().width!=width) room.setPreferredSize(new Dimension(width,1));
        if (panelWidth!=width) {
            panelWidth=width;
            SwingUtilities.invokeLater(this::refresh);
        }
        int columns=Math.max(1,Math.min(3,(getWidth()-width-62)/(int)(250*TextScale.textFactor())));
        if (layout.getColumns()!=columns) {
            layout.setColumns(columns);
            cards.invalidate();
        }
        super.doLayout();
    }

    /** A part that changes is painted from the page down, so nothing that flies over it is cut. */
    @Override protected boolean isPaintingOrigin() { return true; }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g=MenuStyle.smooth(graphics);
        backdrop.paint(g,getWidth(),getHeight(),motion.now());
        g.dispose();
    }

    @Override public void paint(Graphics graphics) {
        super.paint(graphics);
        Graphics2D g=MenuStyle.smooth(graphics);
        motion.paint(g);
        g.dispose();
    }

    private PlayerProfile current() { return (PlayerProfile)profiles.getSelectedItem(); }

    private void change(ShopItem item, JButton button) {
        if (motion.buying()!=null) receive();
        var player=current();
        if (player==null || !pending.add(player.id())) return;
        if (player.canWear(item)) {
            save(player,item,button,null);
            return;
        }
        if (!player.canBuy(item)) { release(player); return; }
        refresh();
        ProfileSelector.work(this,() -> shop.hasPin(player.id()),enrolled -> {
            if (!isShowing() || !player.equals(current())) { release(player); return; }
            var purchase=ShopPurchase.ask(this,player,item,enrolled);
            if (purchase==null || !isShowing() || !player.equals(current())) {
                if (purchase!=null) purchase.close();
                release(player);
                return;
            }
            save(player,item,button,purchase);
        },() -> release(player),"Unable to save the change. Please try again.");
    }

    private void release(PlayerProfile player) {
        pending.remove(player.id());
        refresh();
    }

    private void save(PlayerProfile player,ShopItem item,JButton button,ShopPurchase purchase) {
        refresh();
        ProfileSelector.work(this,() -> {
            if (purchase==null) return new ProfileRepository.PurchaseResult(shop.wear(player.id(),item),false);
            try (purchase) {
                return shop.buy(player.id(),item,purchase.pin,purchase.confirmation);
            } catch (ProfileRepository.PinRejected rejected) {
                SwingUtilities.invokeLater(() -> {
                    if (isShowing() && player.equals(current())) Dialogs.showMessageDialog(this,
                            rejected.locked ? "Too many attempts. Try again in one minute." : "Incorrect PIN. No PAWS spent.");
                });
                return null;
            }
        },
                result -> {
                    if (result==null) { release(player); return; }
                    var updated=result.player();
                    pending.remove(player.id());
                    var active=current();
                    for (int i=0;i<profiles.getItemCount();i++) {
                        if (!profiles.getItemAt(i).id().equals(updated.id())) continue;
                        profiles.insertItemAt(updated,i);
                        profiles.removeItemAt(i+1);
                        if (active!=null && active.id().equals(updated.id())) profiles.setSelectedItem(updated);
                        break;
                    }
                    if (active==null || !active.id().equals(updated.id())) {
                        refresh();
                        return;
                    }
                    if (result.charged()) {
                        motion.pay(item,place(paws,.25,.5),place(card(item),.5,.38));
                        if (motion.paid() || !isShowing()) receive();
                        else refresh();
                        return;
                    }
                    if (updated.equipped()!=player.equipped())
                        motion.dress(player.equipped(),updated.equipped(),Messages.get("Looks great!"));
                    refresh();
                    focus(button.getName());
                },() -> {
                    pending.remove(player.id());
                    refresh();
                },"Unable to save the change. Please try again.");
    }

    /** The paws have arrived: the new look is ready to wear. The purchase itself was saved before they left. */
    private void receive() {
        var item=motion.buying();
        motion.receive(Messages.get("All yours!"));
        refresh();
        focus(item.name());
    }

    private void focus(String name) {
        var next=findButton(name);
        if (next!=null && next.isEnabled()) next.requestFocusInWindow();
        else profiles.requestFocusInWindow();
    }

    private Point place(JComponent part,double x,double y) {
        return SwingUtilities.convertPoint(part,(int)(part.getWidth()*x),(int)(part.getHeight()*y),this);
    }

    private Card card(ShopItem item) { return (Card)cards.getComponent(item.ordinal()); }

    private JButton findButton(String name) {
        if (name==null) return null;
        for (var card : cards.getComponents())
            if (card instanceof JPanel panel && panel.getClientProperty(name) instanceof JButton button) return button;
        return null;
    }

    private void refresh() {
        var player = current();
        updateSummary(player);
        for (var item : ShopItem.values()) card(item).show(player);
        cards.applyComponentOrientation(Messages.orientation());
        revalidate();
        repaint();
        if (isShowing()) validate();
    }

    private void showWallet() {
        var player=current();
        String shown=player==null ? "–" : Long.toString(motion.wallet(player.paws()));
        if (!shown.equals(paws.getText())) paws.setText(shown);
    }

    private void updateSummary(PlayerProfile player) {
        summary.removeAll();
        int inside=panelWidth-40;
        var identity=UiKit.transparent(new BorderLayout(4,6));
        if (player!=null) {
            identity.add(fit(plain(player.name(),28),inside),BorderLayout.CENTER);
        } else if (failed) {
            identity.add(fit(caption("Players are unavailable",20),inside),BorderLayout.CENTER);
        } else if (loaded) {
            identity.add(fit(caption("No players yet",24),inside),BorderLayout.NORTH);
            identity.add(fit(caption("Enter a name in Game Setup",15),inside),BorderLayout.CENTER);
        }
        var look=player==null ? null : player.equipped();
        if (player!=null) {
            identity.add(portrait(look),BorderLayout.NORTH);
        }
        summary.add(identity,BorderLayout.NORTH);
        scene=new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                ShopArt.room((Graphics2D)g,getWidth(),getHeight(),look,motion,Theme.font(17,Font.BOLD));
            }
        };
        scene.setPreferredSize(new Dimension(220,132));
        summary.add(scene,BorderLayout.CENTER);

        var footer=UiKit.transparent(new BorderLayout(0,12));
        var stats=UiKit.transparent(new GridLayout(3,1,0,6));
        int tile=inside/2;
        showWallet();
        paws.setFont(Theme.font(30,Font.BOLD));
        paws.setIcon(ShopArt.pawIcon(29));
        stats.add(stat("Paws",fit(paws,tile),true,panelWidth));
        stats.add(stat("Wins",fit(plain(player==null?"–":Long.toString(player.wins()),30),tile),false,panelWidth));
        int owned=player==null ? 0 : player.owned().size()-(motion.buying()==null ? 0 : 1);
        stats.add(stat("Owned Looks",fit(plain(player==null?"–":owned+" / 6",30),tile),false,panelWidth));
        identity.add(stats,BorderLayout.SOUTH);
        var appearance=fit(caption(look==null?"Original Look":look.label,18),inside-16);
        appearance.setForeground(ShopArt.GOLD);
        footer.add(appearance,BorderLayout.NORTH);
        var original=Theme.button("Original Look (Free)",true);
        original.setName("ORIGINAL");
        original.setFont(Theme.font(15,Font.BOLD));
        original.setEnabled(player!=null && look!=null && !pending.contains(player.id()));
        scrollOnFocus(original);
        original.addActionListener(e -> {
            if (player!=null && player.equals(current())) change(null,original);
        });
        footer.add(original,BorderLayout.SOUTH);
        var rules=UiKit.transparent(new GridBagLayout());
        rule(rules,"Correct answer","+5",inside);
        rule(rules,"Win: Easy / Medium / Hard","10 / 20 / 40",inside);
        footer.add(rules,BorderLayout.CENTER);
        summary.add(footer,BorderLayout.SOUTH);
        summary.applyComponentOrientation(Messages.orientation());
        summary.revalidate();
    }

    private static void rule(JPanel rules,String text,String amount,int width) {
        var line=UiKit.transparent(new BorderLayout(8,0));
        var value=plain(amount,16);
        value.setIcon(ShopArt.pawIcon(20));
        line.add(value,BorderLayout.LINE_END);
        width-=value.getPreferredSize().width+8+6;                 // the gap and the sides of the line
        var label=caption(text,15);
        label.setFont(Theme.font(15,Font.PLAIN));
        fit(label,(int)(width/1.12));                              // one line whenever it stays readable
        label.setForeground(ShopArt.soft());
        label.setHorizontalAlignment(SwingConstants.LEADING);
        var metrics=label.getFontMetrics(label.getFont());
        int lines=(int)Math.ceil(metrics.stringWidth(label.getText())*1.12/width);
        if (lines>1) label.setText("<html>"+label.getText()+"</html>");
        label.setPreferredSize(new Dimension(width,lines*metrics.getHeight()+3));
        line.add(label,BorderLayout.CENTER);
        var place=new GridBagConstraints();
        place.gridx=0;
        place.weightx=1;
        place.insets=new Insets(4,3,5,3);
        place.fill=GridBagConstraints.HORIZONTAL;
        rules.add(line,place);
    }

    private static JComponent portrait(ShopItem look) {
        var portrait=new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                ShopArt.portrait((Graphics2D)graphics,getWidth(),getHeight(),look);
            }
        };
        portrait.setPreferredSize(new Dimension(100,106));
        return portrait;
    }

    private static void scrollOnFocus(JButton button) {
        button.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                button.scrollRectToVisible(new Rectangle(button.getSize()));
            }
        });
    }

    private static JPanel stat(String key,JLabel amount,boolean gold,int panelWidth) {
        var panel=new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                var g=MenuStyle.smooth(graphics);
                ShopArt.round(g,1.5,1.5,getWidth()-3,getHeight()-3,28,ShopArt.tile(),
                        gold?ShopArt.GOLD:ShopArt.panelEdge(),gold?3:2);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(9,4,9,4));
        amount.setToolTipText(amount.getText());
        amount.getAccessibleContext().setAccessibleName(Messages.get(key)+" "+amount.getText());
        var place=new GridBagConstraints();
        place.gridx=0;
        panel.add(amount,place);
        place.gridx=1;
        place.insets=new Insets(0,10,0,0);
        var name=fit(caption(key,14),panelWidth-80-amount.getPreferredSize().width);
        name.setForeground(ShopArt.soft());
        panel.add(name,place);
        return panel;
    }

    /** One look: its picture, its price and the one thing the player can do with it now. */
    private final class Card extends JPanel {
        private final ShopItem item;
        private final JPanel bottom=UiKit.transparent(new BorderLayout(0,5));
        private final JComponent preview;
        private boolean worn;
        private final MouseAdapter mouse=new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { motion.hover(item); }
            @Override public void mouseMoved(MouseEvent e) { motion.hover(item); }
            @Override public void mouseExited(MouseEvent e) {
                if (!contains(SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),Card.this))) motion.leave(item);
            }
        };
        private final FocusAdapter focus=new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                motion.hover(item);
                scrollRectToVisible(new Rectangle(getSize()));
            }
            @Override public void focusLost(FocusEvent e) { motion.leave(item); }
        };

        Card(ShopItem item) {
            super(new BorderLayout(0,4));
            this.item=item;
            setOpaque(false);
            // 7 beside, 8 above and 6 below the frame are free: there the card can rise and shake
            setBorder(BorderFactory.createEmptyBorder(20,19,16,19));
            preview=new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    ShopArt.stage((Graphics2D)g,getWidth(),getHeight(),item,motion);
                }
            };
            preview.setPreferredSize(new Dimension(130,150));
            add(preview,BorderLayout.CENTER);
            add(bottom,BorderLayout.SOUTH);
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        @Override public void paint(Graphics graphics) {
            var g=(Graphics2D)graphics.create();
            double size=motion.size(item);
            g.translate(getWidth()/2.0+motion.shaking(item),getHeight()/2.0-motion.lift(item));
            g.scale(size,size);
            g.translate(-getWidth()/2.0,-getHeight()/2.0);
            super.paint(g);
            g.dispose();
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g=MenuStyle.smooth(graphics);
            int w=getWidth()-14, h=getHeight()-14;
            ShopArt.round(g,7,14,w,h,44,ShopArt.shade(.38),null,0);
            ShopArt.frame(g,9,10,w-4,h-4,worn);
            g.dispose();
        }

        private void show(PlayerProfile player) {
            boolean paying=motion.buying()==item;
            worn=player!=null && player.equipped()==item;
            boolean owned=player!=null && player.canWear(item) && !paying;
            var info=UiKit.transparent(new GridLayout(2,1,0,2));
            var title=caption(item.label,17);
            title.setFont(new Font(Font.SERIF,Font.BOLD,title.getFont().getSize()));
            title.setForeground(DARK_TEXT);
            title.setOpaque(true);
            title.setBackground(ShopArt.CREAM);
            title.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(ShopArt.GOLD,2),
                    BorderFactory.createEmptyBorder(1,3,1,3)));
            info.add(title);
            JLabel price=plain(item.price+" "+Messages.get("PAWS"),17);
            price.setForeground(owned ? ShopArt.soft() : ShopArt.GOLD);
            price.setIcon(ShopArt.pawIcon(21));
            info.add(price);
            bottom.removeAll();
            bottom.add(info,BorderLayout.NORTH);
            String description=Messages.get(item.label)+" "+item.price+" "+Messages.get("PAWS");
            boolean shortfall=player!=null && !owned && !paying && player.missing(item)>0;
            JComponent action=shortfall ? progress(player,description) : button(player,description,owned,paying);
            action.addMouseListener(mouse);
            action.addFocusListener(focus);
            putClientProperty(item.name(),action);
            var inset=UiKit.transparent(new BorderLayout());
            int side=shortfall || TextScale.textFactor()>1.1 ? 0 : 22;
            inset.setBorder(BorderFactory.createEmptyBorder(0,side,0,side));
            inset.add(action);
            bottom.add(inset,BorderLayout.CENTER);
        }

        private JButton button(PlayerProfile player,String description,boolean owned,boolean paying) {
            boolean wearing=worn;
            String action = wearing ? "WEARING" : owned ? "WEAR" : "BUY";
            var button = new JButton() {
                @Override protected void paintComponent(Graphics graphics) {
                    var g=MenuStyle.smooth(graphics);
                    boolean usable=isEnabled() || paying;
                    double w=getWidth()-3, h=getHeight()-8;
                    Color text;
                    if (wearing || !usable) {
                        text=wearing ? new Color(0xd9ffe9) : ShopArt.soft();
                        ShopArt.round(g,1.5,3,w,h,24,wearing?new Color(0x0f5a3e):ShopArt.tile(),
                                wearing?new Color(0x83e8b6):ShopArt.panelEdge(),2.5);
                    } else {
                        int down=paying || getModel().isPressed() && getModel().isArmed() ? 4 : 0;
                        text=owned ? DARK_TEXT : Color.WHITE;
                        ShopArt.round(g,1.5,6,w,h,24,owned?new Color(0x3f86c4):new Color(0x67132a),null,0);
                        ShopArt.round(g,1.5,1+down,w,h,24,owned?new Color(0x8fd4ff):new Color(0xb21c2c),
                                owned?new Color(0xe2f5ff):new Color(0xfff0b8),2);
                        g.setColor(new Color(255,255,255,115));
                        g.fillRect(12,5+down,getWidth()-24,3);
                        g.translate(0,down);
                    }
                    if (hasFocus()) ShopArt.round(g,5,7,w-7,h-8,16,null,text,1.5);
                    paintText(g,getText(),wearing,text,getWidth(),getHeight()-3);
                    g.dispose();
                }
            };
            clear(button);
            button.setFont(Theme.font(16,Font.BOLD));
            button.setBorder(BorderFactory.createEmptyBorder(12,10,14,10));
            Messages.set(button,action);
            button.setEnabled(player!=null && !paying && !pending.contains(player.id()) && (owned || player.canBuy(item)));
            button.setName(item.name());
            button.addActionListener(e -> {
                if (player!=null && player.equals(current()) && button==findButton(item.name())) change(wearing?null:item,button);
            });
            button.getAccessibleContext().setAccessibleName(Messages.get(action)+" "+description);
            if (wearing) button.setToolTipText(Messages.get("Click to take it off"));
            return button;
        }

        /** The paws that are still missing. Choosing it anyway only shakes the card. */
        private JProgressBar progress(PlayerProfile player,String description) {
            var bar=new JProgressBar(0,item.price) {
                @Override protected void paintComponent(Graphics graphics) {
                    var g=MenuStyle.smooth(graphics);
                    double w=getWidth()-3, h=getHeight()-8;
                    var track=new java.awt.geom.RoundRectangle2D.Double(1.5,3,w,h,24,24);
                    g.setColor(ShopArt.tile());
                    g.fill(track);
                    var clip=g.getClip();
                    g.clip(track);
                    int filled=(int)Math.round(w*getPercentComplete());
                    g.setColor(new Color(0x2f74c4));
                    g.fillRect(getComponentOrientation().isLeftToRight()?2:getWidth()-2-filled,3,filled,(int)h);
                    g.setClip(clip);
                    ShopArt.round(g,1.5,3,w,h,24,null,hasFocus()?Color.WHITE:ShopArt.panelEdge(),hasFocus()?3:2);
                    paintText(g,getString(),false,Color.WHITE,getWidth(),getHeight()-2);
                    g.dispose();
                }
            };
            bar.setOpaque(false);
            bar.setBorderPainted(false);
            bar.setName(item.name());
            bar.setFont(Theme.font(15,Font.BOLD));
            bar.setStringPainted(true);
            bar.setString(String.format(Messages.get("%d MORE PAWS"),player.missing(item)));
            bar.setValue(Math.toIntExact(player.paws()));
            bar.setPreferredSize(new Dimension(120,bar.getFontMetrics(bar.getFont()).getHeight()+27));
            bar.getAccessibleContext().setAccessibleName(description+" "+bar.getString());
            Runnable refuse=() -> {
                motion.shake(item);
                motion.say(String.format(Messages.get("%d more paws!"),player.missing(item)),0);
            };
            bar.setFocusable(true);
            for (String key : new String[]{"SPACE","ENTER"}) bar.getInputMap().put(KeyStroke.getKeyStroke(key),"refuse");
            bar.getActionMap().put("refuse",new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) { refuse.run(); }
            });
            bar.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { refuse.run(); }
            });
            return bar;
        }
    }

    private static void clear(JButton button) {
        button.setOpaque(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** A label in the middle of a button; the mark stands where reading starts. */
    private static void paintText(Graphics2D g,String text,boolean mark,Color color,int width,int height) {
        var metrics=g.getFontMetrics();
        int space=mark ? 26 : 0, x=(width-metrics.stringWidth(text)-space)/2, y=height/2;
        boolean rtl=Messages.isHebrew();
        g.setColor(color);
        g.drawString(text,rtl?x:x+space,(height-metrics.getHeight())/2+metrics.getAscent());
        if (!mark) return;
        int left=rtl ? x+metrics.stringWidth(text)+9 : x;
        g.setStroke(new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{left,left+6,left+17},new int[]{y,y+6,y-7},3);
    }

    /** The large panel on the left. */
    private static final class Panel extends JPanel {
        Panel() {
            super(new BorderLayout(0,9));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(20,20,18,20));
        }
        @Override protected void paintComponent(Graphics graphics) {
            var g=MenuStyle.smooth(graphics);
            int w=getWidth(), h=getHeight()-12;
            ShopArt.round(g,0,12,w,h,48,ShopArt.shade(.35),null,0);
            ShopArt.frame(g,4,10,w-8,h-5,false);
            g.dispose();
        }
    }

    /** The awning and the sign, and under them the player whose paws are spent. */
    private final class Front extends JPanel {
        Front() {
            super(null);
            setOpaque(false);
            add(profiles);
            Messages.bind(this,() -> getAccessibleContext().setAccessibleName(Messages.get("CHEETAH SHOP")));
        }
        @Override public Dimension getPreferredSize() {
            return new Dimension(420,ShopArt.SIGN_BOTTOM+profiles.getPreferredSize().height);
        }
        @Override public void doLayout() {
            var size=profiles.getPreferredSize();
            int width=Math.min(size.width,getWidth()-24);
            profiles.setBounds((getWidth()-width)/2,ShopArt.SIGN_BOTTOM,width,size.height);
        }
        @Override protected void paintComponent(Graphics g) {
            ShopArt.front((Graphics2D)g,getWidth(),motion.now(),Messages.get("CHEETAH SHOP"));
        }
    }

    /** The drop-down list of the players, drawn as one round shape together with its label. */
    private static final class Picker extends JComboBox<PlayerProfile> {
        Picker() {
            putClientProperty(SoftUi.ROUND,true);
            updateUI();
            setFont(Theme.font(20,Font.BOLD));
            setRenderer(new Row());
        }

        @Override protected void paintChildren(Graphics graphics) { /* The selector paints its own arrow. */ }
        private Font small() { return getFont().deriveFont(getFont().getSize2D()*.7f); }
        /** The free room for the arrow of the list, which grows with the text. */
        private int arrow() { return Math.max(50,getFontMetrics(getFont()).getHeight()*2); }
        private String shown() { return getSelectedItem() instanceof PlayerProfile player ? player.name() : Messages.get("choose player"); }

        @Override public Dimension getPreferredSize() {
            if (getFont()==null) return super.getPreferredSize();
            var name=getFontMetrics(getFont());
            int text=getFontMetrics(small()).stringWidth(Messages.get("SHOP FOR"))+name.stringWidth(shown());
            return new Dimension(Math.max(264,text+38+arrow()),Math.max(44,name.getHeight()+18));
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g=MenuStyle.smooth(graphics);
            double w=getWidth()-3, h=getHeight()-5;
            ShopArt.round(g,1.5,4,w,h,h,ShopArt.shade(.45),null,0);
            ShopArt.round(g,1.5,1.5,w,h,h,ShopArt.tile(),hasFocus()||isPopupVisible()?Color.WHITE:ShopArt.GOLD,2.5);
            boolean rtl=!getComponentOrientation().isLeftToRight();
            String label=Messages.get("SHOP FOR");
            var large=g.getFontMetrics(getFont());
            var little=g.getFontMetrics(small());
            int start=24+little.stringWidth(label)+14, room=getWidth()-start-arrow();
            String name=SwingUtilities.layoutCompoundLabel(large,shown(),null,0,0,0,0,
                    new Rectangle(0,0,room,getHeight()),new Rectangle(),new Rectangle(),0);
            int base=(int)((h-large.getHeight())/2)+large.getAscent()+1;
            g.setFont(small());
            g.setColor(new Color(0xbfe6ff));
            g.drawString(label,rtl?getWidth()-24-little.stringWidth(label):24,base-1);
            g.setFont(getFont());
            g.setColor(isEnabled()?Color.WHITE:ShopArt.soft());
            g.drawString(name,rtl?getWidth()-start-large.stringWidth(name):start,base);
            int x=rtl?arrow()/2:getWidth()-arrow()/2,y=getHeight()/2;
            g.setColor(ShopArt.GOLD);
            g.fillPolygon(new int[]{x-8,x+8,x},new int[]{y-4,y-4,y+5},3);
            g.dispose();
        }
    }

    /** One player in the open list: the name and its paws. */
    private static final class Row extends JPanel implements ListCellRenderer<PlayerProfile> {
        private final JLabel name=plain("",16), amount=plain("",16);
        Row() {
            super(new BorderLayout(16,0));
            setBorder(BorderFactory.createEmptyBorder(6,16,6,16));
            amount.setIcon(ShopArt.pawIcon(19));
            add(name,BorderLayout.LINE_START);
            add(amount,BorderLayout.LINE_END);
        }
        @Override public Component getListCellRendererComponent(JList<? extends PlayerProfile> list,PlayerProfile player,
                                                                int index,boolean selected,boolean focus) {
            name.setText(player==null?"":player.name());
            amount.setText(player==null?"":Long.toString(player.paws()));
            for (var label:List.of(name,amount)) {
                label.setFont(Theme.font(16,Font.BOLD));
                label.setForeground(selected?list.getSelectionForeground():list.getForeground());
            }
            setBackground(selected?list.getSelectionBackground():list.getBackground());
            applyComponentOrientation(Messages.orientation());
            getAccessibleContext().setAccessibleName(name.getText()+" "+amount.getText()+" "+Messages.get("PAWS"));
            return this;
        }
    }

    /** Makes a line smaller until it fits, for example a long name; the whole text stays in its tooltip. */
    private static JLabel fit(JLabel label,int width) {
        label.setToolTipText(label.getText());
        while (label.getFont().getSize()>13 && label.getPreferredSize().width>width)
            label.setFont(label.getFont().deriveFont(label.getFont().getSize2D()-1));
        return label;
    }

    private static JLabel caption(String source,int size) {
        var label=plain("",size);
        Messages.set(label,source);
        return label;
    }

    /** A text of the player or a number: it is shown as it is and never translated. */
    private static JLabel plain(String text,int size) {
        var label=new JLabel();
        label.setText(text);
        label.setForeground(Color.WHITE);
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setBorder(BorderFactory.createEmptyBorder(0,2,0,2));      // some digits are wider than their metrics
        label.setFont(Theme.font(size,Font.BOLD));
        return label;
    }
}
