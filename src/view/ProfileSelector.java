package view;

import model.*;
import javax.swing.*;
import javax.swing.event.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.List;
import java.awt.event.*;

/** A queue edit or an automated seat always drops the previous identity. */
final class ProfileSelector extends JButton {
    private final JTextField name;
    private final JComboBox<AiLevel> control;
    private ProfileRepository shop;
    private PlayerProfile profile;
    private List<PlayerProfile> saved=List.of();
    private Predicate<PlayerProfile> available=p -> true;
    private Consumer<ProfileSelector> focus=s -> {};
    private boolean guest;
    private boolean changing;

    ProfileSelector(JTextField name, JComboBox<AiLevel> control) {
        this.name = name;
        this.control = control;
        setVisible(false);
        Messages.set(this,"Guest");
        name.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { typed(); }
            public void removeUpdate(DocumentEvent e) { typed(); }
            public void changedUpdate(DocumentEvent e) { typed(); }
        });
        control.addActionListener(e -> {
            setEnabled(control.getSelectedItem()==AiLevel.HUMAN);
            if (!isEnabled()) clear();
            else if (isVisible()) identify();
        });
        addActionListener(e -> {
            if (guest) {
                guest=false;
                identify();
            } else {
                guest();
            }
        });
        name.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                if (!isVisible() || !isEnabled()) return;
                if (!guest) identify();
                focus.accept(ProfileSelector.this);
            }
        });
    }

    void bind(Predicate<PlayerProfile> allowed,Consumer<ProfileSelector> onFocus) {
        available=allowed;
        focus=onFocus;
    }

    void saved(List<PlayerProfile> values) {
        saved=List.copyOf(values);
        if (!guest && isVisible() && isEnabled()) identify();
    }

    private void typed() {
        if (changing) return;
        clear();
        if (isVisible() && isEnabled()) identify();
    }

    private void identify() {
        try {
            String key=PlayerProfile.key(name.getText());
            profile=saved.stream().filter(available).filter(p -> PlayerProfile.key(p.name()).equals(key))
                    .findFirst().orElse(null);
        } catch (IllegalArgumentException invalid) { profile=null; }
        Messages.set(this,profile!=null?"Profile":fresh()?"New player":"Guest");
        if (name.isFocusOwner() || profile!=null) focus.accept(this);
    }

    /** A name that gets its own profile when the match is confirmed. */
    private boolean fresh() {
        try { return !PlayerProfile.placeholder(name.getText()); }
        catch (IllegalArgumentException invalid) { return false; }
    }

    boolean explicitGuest() { return guest; }
    void guest() {
        clear();
        guest=true;
        Messages.set(this,"Guest ✓");
        focus.accept(this);
    }

    void setShop(ProfileRepository value) { shop=value; }
    void regular(boolean regular) {
        boolean wasVisible=isVisible();
        setVisible(regular && shop!=null);
        if (!wasVisible && isVisible() && !guest && isEnabled()) identify();
        if (!regular) clear();
    }
    void clear() {
        guest=false;
        Messages.set(this,"Guest");
        if (profile==null) return;
        profile=null;
        focus.accept(this);
    }
    void select(PlayerProfile value) {
        if (!isVisible() || control.getSelectedItem()!=AiLevel.HUMAN) return;
        if (!available.test(value)) return;
        changing=true;
        try { name.setText(value.name()); } finally { changing=false; }
        guest=false;
        profile=value;
        Messages.set(this,"Profile");
        focus.accept(this);
    }
    PlayerProfile selected() {
        return isVisible() && profile!=null && PlayerProfile.key(profile.name()).equals(PlayerProfile.key(name.getText()))
                && control.getSelectedItem()==AiLevel.HUMAN ? profile : null;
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
