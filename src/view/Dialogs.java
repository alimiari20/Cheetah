package view;

import javax.swing.*;
import java.awt.Component;

/** Standard Swing option panes with a live global header. */
public final class Dialogs {
    private Dialogs() {}

    public static JFileChooser fileChooser() {
        return new JFileChooser() {
            // The look and feel reads its labels from UIManager, which holds the current language's
            // FileChooser.* keys. Re-installing the UI on a language change keeps the Save/Open
            // texts in step with the dialog type, which copying the texts at construction did not.
            { Messages.bind(this, this::relabel); }

            private void relabel() {
                updateUI();
                // A fresh UI starts on "Look In:"; Metal switches to "Save In:" only on a type change.
                int type = getDialogType();
                if (type != OPEN_DIALOG) firePropertyChange(DIALOG_TYPE_CHANGED_PROPERTY, OPEN_DIALOG, type);
            }

            @Override protected JDialog createDialog(Component parent) {
                JDialog dialog = super.createDialog(parent);
                GlobalHeader.install(dialog, dialog.getContentPane());
                dialog.pack();
                dialog.setLocationRelativeTo(parent);
                return dialog;
            }
        };
    }


    public static void showMessageDialog(Component parent, Object message) {
        showMessageDialog(parent, message, "Message", JOptionPane.INFORMATION_MESSAGE);
    }

    public static void showMessageDialog(Component parent, Object message, String title, int type) {
        show(parent, message, title, type, JOptionPane.DEFAULT_OPTION);
    }

    public static int showConfirmDialog(Component parent, Object message, String title, int options) {
        return showConfirmDialog(parent, message, title, options, JOptionPane.QUESTION_MESSAGE);
    }

    public static int showConfirmDialog(Component parent, Object message, String title, int options, int type) {
        return show(parent, message, title, type, options);
    }

    private static int show(Component parent, Object message, String title, int type, int options) {
        Object[] keys = switch (options) {
            case JOptionPane.YES_NO_OPTION -> new Object[]{"Yes", "No"};
            case JOptionPane.YES_NO_CANCEL_OPTION -> new Object[]{"Yes", "No", "Cancel"};
            case JOptionPane.OK_CANCEL_OPTION -> new Object[]{"OK", "Cancel"};
            default -> new Object[]{"OK"};
        };
        return show(parent, message, title, type, options, keys, 0);
    }

    static int questionExit(Component parent, boolean busy) {
        return show(parent, busy ? "Discard the draft and cancel the current operation?"
                        : "Save changes in both languages before leaving?", "Question bank",
                JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION,
                busy ? new String[]{"Discard", "Cancel"} : new String[]{"Discard", "Cancel", "Save"}, 1);
    }

    private static int show(Component parent, Object message, String title, int type, int options,
                            Object[] keys, int defaultIndex) {
        JButton[] buttons = new JButton[keys.length];
        Object body = message;
        if (message instanceof String source) {
            JTextArea text = UiKit.area("", Math.max(2, Math.min(10, 2 + source.length() / 62)));
            text.setColumns(42);
            text.setEditable(false);
            Messages.set(text, source);
            body = text;
        }
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = Theme.button(keys[i].toString(), i == 0);
        }
        JOptionPane pane = new JOptionPane(body, type, options, null, buttons);
        for (int i = 0; i < buttons.length; i++) {
            final int choice = i;
            buttons[i].addActionListener(event -> pane.setValue(choice));
        }
        JDialog dialog = pane.createDialog(parent, title);
        try {
            dialog.getRootPane().setDefaultButton(buttons[defaultIndex]);
            GlobalHeader.install(dialog, dialog.getContentPane());
            dialog.pack();
            dialog.setLocationRelativeTo(parent);
            dialog.setVisible(true);
            return pane.getValue() instanceof Integer value ? value : JOptionPane.CLOSED_OPTION;
        } finally {
            dialog.dispose();
        }
    }
}
