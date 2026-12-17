package view;

import org.junit.jupiter.api.Test;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Raghad Tarabeh / Iteration 3: the titles of the question form start where their fields start. */
class QuestionFormLayoutTest {

    // UT-RT-158
    @Test
    void everyTitleStartsAtTheLeftEdgeOfItsField() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JComponent form = form(ComponentOrientation.LEFT_TO_RIGHT);
            for (JLabel title : titles(form)) assertEquals(0, title.getX(), title.getText());
        });
    }

    // UT-RT-159
    @Test
    void inHebrewEveryTitleStartsAtTheRightEdge() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JComponent form = form(ComponentOrientation.RIGHT_TO_LEFT);
            for (JLabel title : titles(form))
                assertEquals(form.getWidth(), title.getX() + title.getWidth(), title.getText());
        });
    }

    // UT-RT-160
    @Test
    void theFieldsStillUseTheWholeWidth() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JComponent form = form(ComponentOrientation.LEFT_TO_RIGHT);
            for (Component part : form.getComponents())
                if (part instanceof JComboBox<?>) assertEquals(form.getWidth(), part.getWidth());
        });
    }

    /** The real form of the question page, laid out at a normal window width. */
    private static JComponent form(ComponentOrientation direction) {
        var page = new QuestionAdminPage(() -> {}, question -> {}, id -> {}, (id, prompt, choices, index) -> {});
        JComponent form = (JComponent) parentOfTheDifficultyBox(page);
        form.setComponentOrientation(direction);
        form.setSize(600, form.getPreferredSize().height);
        form.doLayout();
        return form;
    }

    private static Container parentOfTheDifficultyBox(Container root) {
        for (Component part : root.getComponents()) {
            if (part instanceof JComboBox<?>) return root;
            if (part instanceof Container inner) {
                Container found = parentOfTheDifficultyBox(inner);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static List<JLabel> titles(Container form) {
        var titles = new ArrayList<JLabel>();
        for (Component part : form.getComponents()) if (part instanceof JLabel title) titles.add(title);
        assertEquals(16, titles.size(), "titles in the form");
        return titles;
    }
}
