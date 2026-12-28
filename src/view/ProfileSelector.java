package view;

import static view.Theme.Tone.*;

import model.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.List;
import java.awt.*;
import java.awt.event.*;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.text.AttributedString;

/**
 * Who plays on one seat of the setup: the small line under the name, and the list of saved names that opens at the
 * field. The name itself decides. A saved name brings its paws, a new name is saved when the match is confirmed, and
 * a default name such as "Player 1" is never saved.
 */
final class ProfileSelector extends JLabel {
    /** How many names an empty field offers. */
    static final int RECENT=5;
    /** The line starts under the field and not under the colour before it. */
    private static final int INDENT=28;
    private final JTextField name;
    private final JComboBox<AiLevel> control;
    private final NameList names=new NameList();
    private ProfileRepository shop;
    private PlayerProfile profile;
    private List<PlayerProfile> saved=List.of();
    private Predicate<PlayerProfile> available=p -> true;
    private Runnable changed=() -> {};
    private boolean regular;
    private boolean choosing;

    ProfileSelector(JTextField name, JComboBox<AiLevel> control) {
        this.name = name;
        this.control = control;
        setFont(Theme.font(12,Font.PLAIN));
        Theme.foreground(this,MUTED);
        setVisible(false);
        name.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { typed(); }
            public void removeUpdate(DocumentEvent e) { typed(); }
            public void changedUpdate(DocumentEvent e) { typed(); }
        });
        control.addActionListener(e -> update());
        name.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (blank()) name.selectAll();                      // the first letter replaces "Player 1"
                offer();
            }
        });
        name.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { names.setVisible(false); }
        });
        name.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> { if (names.isVisible()) names.move(1); else offer(); }
                    case KeyEvent.VK_UP -> { if (names.isVisible()) names.move(-1); }
                    case KeyEvent.VK_ENTER -> {
                        if (!names.isVisible()) return;
                        names.choose();
                    }
                    case KeyEvent.VK_ESCAPE -> {
                        if (!names.isVisible()) return;
                        names.setVisible(false);
                    }
                    default -> { return; }
                }
                e.consume();
            }
        });
        Messages.bind(this,this::describe);
    }

    void bind(Predicate<PlayerProfile> allowed,Runnable onChange) {
        available=allowed;
        changed=onChange;
    }

    // Use the same line breaks for measurement and drawing. BorderLayout supplies the width.
    private int messageHeight(Graphics2D graphics) {
        Insets padding=getInsets();
        if (getText().isEmpty()) return 0;
        int width=getWidth();
        if (width==0 && getParent()!=null) width=getParent().getWidth();
        int available=Math.max(1,width-padding.left-padding.right);
        var text=new AttributedString(getText());
        text.addAttribute(TextAttribute.FONT,getFont());
        var lines=new LineBreakMeasurer(text.getIterator(),getFontMetrics(getFont()).getFontRenderContext());
        float y=padding.top;
        while (lines.getPosition()<getText().length()) {
            var line=lines.nextLayout(available);
            y+=line.getAscent();
            if (graphics!=null) line.draw(graphics,padding.left+(line.isLeftToRight()?0:available-line.getAdvance()),y);
            y+=line.getDescent()+line.getLeading();
        }
        return (int)Math.ceil(y)+padding.bottom;
    }

    @Override public Dimension getPreferredSize() { return new Dimension(0,messageHeight(null)); }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics g) {
        g.setColor(getForeground());
        messageHeight((Graphics2D)g);
    }

    @Override public void setBounds(int x,int y,int width,int height) {
        boolean resized=width!=getWidth();
        super.setBounds(x,y,width,height);
        if (resized) revalidate();
    }

    void setShop(ProfileRepository value) { shop=value; }

    void saved(List<PlayerProfile> values) {
        saved=List.copyOf(values);
        refresh();
    }

    /** Only the regular game knows players by name. */
    void regular(boolean value) {
        regular=value && shop!=null;
        refresh();
    }

    /** A human seat of the regular game. */
    private boolean active() { return regular && name.isEnabled() && control.getSelectedItem()==AiLevel.HUMAN; }

    private void typed() {
        update();
        if (!choosing && name.isFocusOwner()) offer();
    }

    private void update() {
        refresh();
        changed.run();
    }

    /** Reads the seat again, for example after another seat took or released a name. */
    void refresh() {
        profile=active() ? known().filter(available).orElse(null) : null;
        if (!active()) names.setVisible(false);
        name.putClientProperty(NameList.class,active() && !saved.isEmpty());
        name.repaint();
        describe();
    }

    private java.util.Optional<PlayerProfile> known() {
        try {
            String key=PlayerProfile.key(name.getText());
            return saved.stream().filter(p -> PlayerProfile.key(p.name()).equals(key)).findFirst();
        } catch (IllegalArgumentException invalid) { return java.util.Optional.empty(); }
    }

    /** Nothing was typed yet: the field is empty or still holds its default name. */
    private boolean blank() {
        return name.getText().isBlank() || valid() && PlayerProfile.placeholder(name.getText());
    }
    private boolean valid() {
        try { return !PlayerProfile.key(name.getText()).isEmpty(); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    private void describe() {
        String text="";
        if (active() && valid() && !blank()) {
            if (profile!=null) text=String.format(Messages.get("%s already plays here, %d paws. Not you? Choose another name."),
                    profile.name(),profile.paws());
            else if (known().isPresent()) text=String.format(Messages.get("%s is already chosen for another player."),known().get().name());
            else text=Messages.get("New player, starts with 0 paws");
        }
        // a name in other letters does not turn the sentence around
        setText(text.isEmpty() ? text : (Messages.isHebrew() ? "\u200f" : "\u200e")+text);
        setBorder(Messages.isHebrew() ? new EmptyBorder(3,0,0,INDENT) : new EmptyBorder(3,INDENT,0,0));
        setToolTipText(text.isEmpty() ? null : text);
        setVisible(!text.isEmpty());
        name.getAccessibleContext().setAccessibleDescription(text);
    }

    /** The saved names that start with the typed letters; an empty field offers the players of the last matches. */
    List<PlayerProfile> matches() {
        if (!active()) return List.of();
        var free=saved.stream().filter(available);
        if (blank()) return free.limit(RECENT).toList();
        if (!valid()) return List.of();
        String typed=PlayerProfile.key(name.getText());
        return free.filter(p -> PlayerProfile.key(p.name()).startsWith(typed)).toList();
    }

    private void offer() {
        var found=matches();
        boolean finished=found.size()==1 && found.get(0).equals(profile);
        if (found.isEmpty() || finished || !name.isShowing()) names.setVisible(false);
        else names.open(found);
    }

    void select(PlayerProfile value) {
        if (!active() || !available.test(value)) return;
        choosing=true;
        try { name.setText(value.name()); }
        finally { choosing=false; }
        names.setVisible(false);
    }

    PlayerProfile selected() { return active() ? profile : null; }

    /** The field of a name: an arrow at its end shows that saved names can be chosen. */
    static JTextField field(String text) {
        var field=new JTextField(text,8) {
            // GridBagLayout uses minimum sizes in narrow windows. Keep the eight-column
            // measurement there too, independent of the name being edited.
            @Override public Dimension getMinimumSize() { return getPreferredSize(); }
            @Override public Dimension getPreferredSize() {
                Dimension size=super.getPreferredSize();
                return new Dimension(size.width,size.height+6);
            }
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (!Boolean.TRUE.equals(getClientProperty(NameList.class))) return;
                Graphics2D g=MenuStyle.smooth(graphics);
                int x=getComponentOrientation().isLeftToRight() ? getWidth()-24 : 14, y=getHeight()/2;
                g.setColor(TEXT.color());
                g.setStroke(new BasicStroke(2.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[]{x,x+5,x+10},new int[]{y-2,y+3,y-2},3);
                g.dispose();
            }
        };
        UiKit.styleField(field);
        return field;
    }

    /** The open list. The field keeps the keyboard, so typing goes on while it is open. */
    private final class NameList extends JPopupMenu {
        private final DefaultListModel<PlayerProfile> model=new DefaultListModel<>();
        private final JList<PlayerProfile> list=new JList<>(model);
        private final JLabel hint=new JLabel();
        private final JScrollPane scroll=MenuStyle.scroll(list);

        NameList() {
            setFocusable(false);
            setOpaque(false);
            setBorder(new EmptyBorder(8,8,8,8));
            setLayout(new BorderLayout(0,4));
            list.setFocusable(false);
            list.setOpaque(false);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            list.setCellRenderer(new Name());
            var mouse=new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent e) { point(e); }
                @Override public void mousePressed(MouseEvent e) {
                    point(e);
                    choose();
                }
                private void point(MouseEvent e) {
                    int row=list.locationToIndex(e.getPoint());
                    if (row>=0) list.setSelectedIndex(row);
                }
            };
            list.addMouseListener(mouse);
            list.addMouseMotionListener(mouse);
            hint.setBorder(new EmptyBorder(4,8,2,8));
            add(scroll,BorderLayout.CENTER);
            add(hint,BorderLayout.SOUTH);
        }

        void open(List<PlayerProfile> found) {
            model.clear();
            found.forEach(model::addElement);
            list.setSelectedIndex(0);
            list.setFont(Theme.font(14,Font.BOLD));
            list.setFixedCellHeight(list.getFontMetrics(list.getFont()).getHeight()+14);
            list.setVisibleRowCount(Math.min(RECENT,found.size()));
            hint.setFont(Theme.font(11,Font.PLAIN));
            hint.setForeground(MUTED.color());
            hint.setText(Messages.get("or type a new name"));
            applyComponentOrientation(Messages.orientation());
            setPreferredSize(null);
            setPreferredSize(new Dimension(name.getWidth(),super.getPreferredSize().height));
            if (isVisible()) pack();
            else show(name,0,name.getHeight()+3);
        }

        void move(int step) {
            int row=Math.floorMod(list.getSelectedIndex()+step,model.size());
            list.setSelectedIndex(row);
            list.ensureIndexIsVisible(row);
        }

        void choose() {
            var chosen=list.getSelectedValue();
            if (chosen!=null) select(chosen);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g=MenuStyle.smooth(graphics);
            SoftUi.fill(g,1,1,getWidth()-2,getHeight()-2,16,BACKGROUND.color());
            SoftUi.edge(g,1,1,getWidth()-2,getHeight()-2,16,2,BUTTON_EDGE.color());
            g.setColor(BORDER.color());
            g.fillRect(12,hint.getY()-1,getWidth()-24,1);
            g.dispose();
        }

        /** One name; the chosen line is a round field like the buttons of the page. */
        private static final class Name extends JLabel implements ListCellRenderer<PlayerProfile> {
            private boolean chosen;
            Name() { setBorder(new EmptyBorder(0,8,0,8)); }
            @Override public Component getListCellRendererComponent(JList<? extends PlayerProfile> list,PlayerProfile player,
                                                                    int index,boolean selected,boolean focus) {
                chosen=selected;
                setText(player.name());
                setFont(list.getFont());
                setForeground(TEXT.color());
                setComponentOrientation(list.getComponentOrientation());
                return this;
            }
            @Override protected void paintComponent(Graphics graphics) {
                if (chosen) {
                    Graphics2D g=MenuStyle.smooth(graphics);
                    SoftUi.fill(g,0,1,getWidth(),getHeight()-2,12,SURFACE.color());
                    g.dispose();
                }
                super.paintComponent(graphics);
            }
        }
    }

    static <T> void work(JComponent parent, Callable<T> operation, Consumer<T> success,Runnable failed) {
        work(parent,operation,success,failed,"Unable to save. Check the name and try again.");
    }
    static <T> void work(JComponent parent, Callable<T> operation, Consumer<T> success,Runnable failed,String problem) {
        new SwingWorker<T,Void>() {
            protected T doInBackground() throws Exception { return operation.call(); }
            protected void done() {
                try { success.accept(get()); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                catch (java.util.concurrent.ExecutionException ex) {
                    failed.run();
                    if (parent.isShowing()) Dialogs.showMessageDialog(parent,problem);
                }
            }
        }.execute();
    }
}
