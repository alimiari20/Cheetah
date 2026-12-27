package view;

import javax.swing.*;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.prefs.BackingStoreException;

/** Presentation-only localization. English source strings remain available for live retranslation. */
public final class Messages {
    private static final String UPDATE = Messages.class.getName();
    private static final Locale HEBREW = Locale.forLanguageTag("he");
    private static final ResourceBundle HEBREW_MESSAGES = ResourceBundle.getBundle("view.HebrewMessages", HEBREW);
    private static final Pattern PARAMETER = Pattern.compile("\\{(\\d+)(t?)}");
    private static final java.util.List<Template> TEMPLATES = HEBREW_MESSAGES.keySet().stream()
            .filter(key -> PARAMETER.matcher(key).find())
            .sorted(java.util.Comparator.comparingInt(String::length).reversed())
            .map(Template::new).toList();
    private static boolean hebrew;

    private Messages() {}

    static void install() {
        try {
            hebrew = Theme.preferences().get("language", "en").equals("he");
        } catch (SecurityException | IllegalStateException ignored) {
            hebrew = false;
        }
        installSwingLabels();
    }

    static boolean isHebrew() { return hebrew; }

    static void select(boolean selected) throws BackingStoreException {
        apply(selected);
        var preferences = Theme.preferences();
        preferences.put("language", hebrew ? "he" : "en");
        preferences.flush();
    }

    static void apply(boolean selected) {
        if (hebrew == selected) return;
        hebrew = selected;
        installSwingLabels();
        for (Window window : Window.getWindows()) {
            if (!window.isDisplayable()) continue;
            refresh(window);
            window.validate();
            window.repaint();
        }
    }

    /** Swing's file chooser texts (Metal and Basic keys) and their English sources. Swing ships no Hebrew. */
    private static final String[][] FILE_CHOOSER = {
        {"FileChooser.acceptAllFileFilterText", "All Files"},
        {"FileChooser.upFolderToolTipText", "Up One Level"}, {"FileChooser.upFolderAccessibleName", "Up"},
        {"FileChooser.homeFolderToolTipText", "Home"}, {"FileChooser.homeFolderAccessibleName", "Home"},
        {"FileChooser.newFolderToolTipText", "Create New Folder"}, {"FileChooser.newFolderAccessibleName", "New Folder"},
        {"FileChooser.newFolderActionLabelText", "New Folder"},
        {"FileChooser.listViewButtonToolTipText", "List"}, {"FileChooser.listViewButtonAccessibleName", "List"},
        {"FileChooser.listViewActionLabelText", "List"},
        {"FileChooser.detailsViewButtonToolTipText", "Details"}, {"FileChooser.detailsViewButtonAccessibleName", "Details"},
        {"FileChooser.detailsViewActionLabelText", "Details"},
        {"FileChooser.viewMenuLabelText", "View"}, {"FileChooser.refreshActionLabelText", "Refresh"},
        {"FileChooser.filesListAccessibleName", "Files List"}, {"FileChooser.filesDetailsAccessibleName", "Files Details"},
        {"FileChooser.cancelButtonToolTipText", "Abort file chooser dialog"},
        {"FileChooser.openButtonToolTipText", "Open selected file"},
        {"FileChooser.saveButtonToolTipText", "Save selected file"},
        {"FileChooser.directoryOpenButtonToolTipText", "Open selected directory"},
        {"FileChooser.updateButtonToolTipText", "Update directory listing"},
        {"FileChooser.helpButtonToolTipText", "FileChooser help"},
        {"FileChooser.openButtonText", "Open"}, {"FileChooser.saveButtonText", "Save"},
        {"FileChooser.cancelButtonText", "Cancel"}, {"FileChooser.directoryOpenButtonText", "Open"},
        {"FileChooser.updateButtonText", "Update"}, {"FileChooser.helpButtonText", "Help"},
        {"FileChooser.openDialogTitleText", "Open"}, {"FileChooser.saveDialogTitleText", "Save"},
        {"FileChooser.lookInLabelText", "Look In:"}, {"FileChooser.saveInLabelText", "Save In:"},
        {"FileChooser.fileNameLabelText", "File Name:"}, {"FileChooser.folderNameLabelText", "Folder name:"},
        {"FileChooser.filesOfTypeLabelText", "Files of Type:"},
        {"FileChooser.fileNameHeaderText", "Name"}, {"FileChooser.fileSizeHeaderText", "Size"},
        {"FileChooser.fileTypeHeaderText", "Type"}, {"FileChooser.fileDateHeaderText", "Modified"},
        {"FileChooser.fileAttrHeaderText", "Attributes"},
        {"FileChooser.newFolderErrorText", "Error creating new folder"},
        {"FileChooser.fileDescriptionText", "Generic File"},
        {"FileChooser.directoryDescriptionText", "Directory"},
    };

    static void installSwingLabels() {
        UIManager.put("OptionPane.okButtonText", get("OK"));
        UIManager.put("OptionPane.cancelButtonText", get("Cancel"));
        UIManager.put("OptionPane.yesButtonText", get("Yes"));
        UIManager.put("OptionPane.noButtonText", get("No"));
        // In English the keys are removed, so the look and feel's own defaults apply unchanged.
        for (String[] entry : FILE_CHOOSER) UIManager.put(entry[0], hebrew ? get(entry[1]) : null);
    }

    public static String get(String source) {
        if (!hebrew || source == null || source.isEmpty()) return source;
        if (HEBREW_MESSAGES.containsKey(source)) return HEBREW_MESSAGES.getString(source);
        for (Template template : TEMPLATES) {
            String translated = template.translate(source);
            if (translated != null) return translated;
        }
        return source;
    }

    private record Template(Pattern pattern, int[] slots, String translation) {
        Template(String key) {
            this(compile(key), PARAMETER.matcher(key).results().mapToInt(m -> Integer.parseInt(m.group(1))).toArray(),
                    HEBREW_MESSAGES.getString(key));
        }

        private static Pattern compile(String key) {
            Matcher parameters = PARAMETER.matcher(key);
            StringBuilder regex = new StringBuilder();
            int start = 0;
            while (parameters.find()) {
                regex.append(Pattern.quote(key.substring(start, parameters.start()))).append("(.*?)");
                start = parameters.end();
            }
            return Pattern.compile(regex.append(Pattern.quote(key.substring(start))).toString(), Pattern.DOTALL);
        }

        String translate(String value) {
            Matcher match = pattern.matcher(value);
            if (!match.matches()) return null;
            Matcher placeholders = PARAMETER.matcher(translation);
            return placeholders.replaceAll(token -> {
                int slot = Integer.parseInt(token.group(1));
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == slot) {
                        String argument = match.group(i + 1);
                        return Matcher.quoteReplacement(token.group(2).isEmpty() ? argument : get(argument));
                    }
                }
                return token.group();
            });
        }
    }

    static ComponentOrientation orientation() {
        return hebrew ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT;
    }

    static void bind(JComponent component, Runnable update) {
        component.putClientProperty(UPDATE, update);
        update.run();
    }

    static void set(JLabel label, String source) { bind(label, translated(source, label::getText, label::setText)); }
    static void set(AbstractButton button, String source) { bind(button, translated(source, button::getText, button::setText)); }
    static void set(JTextArea area, String source) { bind(area, translated(source, area::getText, area::setText)); }

    /**
     * Writes the text in the current language. A text that the screen has replaced since then, such as
     * the result of a roll, is left alone: switching the language must not bring the first text back.
     */
    private static Runnable translated(String source, Supplier<String> shown, Consumer<String> show) {
        return new Runnable() {
            private String written;
            private boolean first = true;

            @Override public void run() {
                if (!first && !Objects.equals(written, shown.get())) return;
                first = false;
                show.accept(get(source));
                written = shown.get();
            }
        };
    }

    static void refresh(Component component) {
        if (component instanceof BoardPanel) {
            component.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
            return;
        }
        component.setComponentOrientation(component instanceof GlobalHeader
                || SwingUtilities.getAncestorOfClass(GlobalHeader.class, component) != null
                ? ComponentOrientation.LEFT_TO_RIGHT : orientation());
        if (component instanceof LoginSecretField field) field.setLocale(hebrew ? HEBREW : Locale.ENGLISH);
        if (component instanceof JComponent swing && swing.getClientProperty(UPDATE) instanceof Runnable update) {
            update.run();
        }
        if (component instanceof JComponent swing && Boolean.TRUE.equals(swing.getClientProperty("cheetah.leadingAlignment"))) {
            swing.setAlignmentX(hebrew ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        }
        if (component instanceof JMenu menu) refresh(menu.getPopupMenu());
        if (component instanceof JTable table) {
            orientRenderers(table);
            JTableHeader header = table.getTableHeader();
            if (header != null) header.repaint();
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) refresh(child);
        }
    }

    /** Cell renderers are not children of their table, so they do not inherit its direction. */
    static void orientRenderers(JTable table) {
        ComponentOrientation direction = orientation();
        for (Class<?> type : new Class<?>[] {Object.class, String.class, Number.class, Integer.class, Long.class})
            if (table.getDefaultRenderer(type) instanceof Component renderer) renderer.applyComponentOrientation(direction);
        for (int i = 0; i < table.getColumnCount(); i++)
            if (table.getColumnModel().getColumn(i).getCellRenderer() instanceof Component renderer)
                renderer.applyComponentOrientation(direction);
        table.repaint();
    }

    static <T> void renderCombo(JComboBox<T> box) { renderCombo(box, Object::toString); }

    /** The same list, with a text that may change while the screen is open. */
    static <T> void renderCombo(JComboBox<T> box, java.util.function.Function<? super T, String> text) {
        box.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                     boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                @SuppressWarnings("unchecked") T item = (T) value;                                     // the list of this very box
                setText(item == null ? "" : get(text.apply(item)));
                setComponentOrientation(orientation());
                if (index >= 0) setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));   // a row of the open list
                return this;
            }
        });
    }
}
