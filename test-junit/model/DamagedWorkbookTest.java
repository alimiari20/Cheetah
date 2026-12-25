package model;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A question workbook that is not what the game wrote is refused with the reason, never half read. */
class DamagedWorkbookTest {
    private static final String HEADER = row(1, QuestionWorkbook.COLUMNS);
    private final List<String> question = new ArrayList<>(
            List.of("q-1", "EASY", "Testing", "What is 6 x 7?", "40", "41", "42", "43", "C", "Six sevens"));
    private final Map<String, String> parts = new LinkedHashMap<>();

    @BeforeEach
    void aCorrectWorkbook() {
        parts.put("xl/workbook.xml", "<workbook xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'>"
                + "<sheets><sheet name='Questions' r:id='rId1'/></sheets></workbook>");
        parts.put("xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id='rId1' Target='sheet.xml'/></Relationships>");
        rows(HEADER, row(2, question));
    }

    @Test
    void aCorrectWorkbookIsRead() throws IOException {
        Question read = read().get(0);
        assertEquals("What is 6 x 7?", read.text());
        assertEquals("42", read.choices().get(read.correctIndex()));
        assertEquals(Difficulty.EASY, read.difficulty());
    }

    @Test
    void textsAndNumbersSavedByExcelItselfAreRead() throws IOException {
        parts.put("xl/sharedStrings.xml", "<sst><si><t>How much </t><t>is it?</t></si></sst>");
        String cells = row(2, question)
                .replace("<c t='inlineStr'><is><t>What is 6 x 7?</t></is></c>", "<c t='s'><v>0</v></c>")
                .replace("<c t='inlineStr'><is><t>42</t></is></c>", "<c><v>42.0</v></c>");
        rows(HEADER, cells);
        assertEquals("How much is it?", read().get(0).text());
        assertEquals("42", read().get(0).choices().get(2), "a whole number has no .0");
    }

    @Test
    void changedColumnTitlesAreRefused() {
        rows(HEADER.replace(QuestionWorkbook.COLUMNS.get(3), "Something else"), row(2, question));
        assertRefused("Question workbook columns are invalid.");
    }

    @Test
    void aRowWithAMissingCellIsRefused() {
        rows(HEADER, row(2, question.subList(0, 9)));
        assertRefused("Invalid question workbook row 2");
    }

    @Test
    void anAnswerThatIsNotAToDIsRefused() {
        question.set(8, "E");
        rows(HEADER, row(2, question));
        assertRefused("Invalid answer at row 2");
    }

    @Test
    void anUnknownDifficultyIsRefused() {
        question.set(1, "IMPOSSIBLE");
        rows(HEADER, row(2, question));
        assertRefused("Could not read Excel questions");
    }

    @Test
    void theSameRowTwiceIsRefused() {
        rows(HEADER, row(2, question), row(2, question));
        assertRefused("Duplicate workbook row.");
    }

    @Test
    void aWorkbookWithoutTheQuestionsSheetIsRefused() {
        parts.replaceAll((name, xml) -> xml.replace("name='Questions'", "name='Notes'"));
        assertRefused("Questions sheet not found");
    }

    @Test
    void aSheetThatPointsNowhereIsRefused() {
        parts.put("xl/_rels/workbook.xml.rels", "<Relationships/>");
        assertRefused("Questions sheet not found");
    }

    @Test
    void aBrokenPartIsRefused() {
        parts.put("xl/sheet.xml", "<worksheet><row>");
        assertRefused("Invalid Excel part: xl/sheet.xml");
    }

    /** Two files under one name: Excel and the game could each show a different one. */
    @Test
    void theSamePartTwiceIsRefused() {
        parts.put("/xl/sheet.xml", parts.get("xl/sheet.xml"));
        assertRefused("Duplicate question workbook archive entry.");
    }

    private void assertRefused(String reason) {
        assertEquals(reason, assertThrows(IOException.class, this::read).getMessage());
    }

    private List<Question> read() throws IOException {
        var file = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(file)) {
            for (var part : parts.entrySet()) {
                zip.putNextEntry(new ZipEntry(part.getKey()));
                zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return QuestionRepository.readWorkbook(new ByteArrayInputStream(file.toByteArray()), false);
    }

    private void rows(String... rows) {
        parts.put("xl/sheet.xml", "<worksheet><sheetData>" + String.join("", rows) + others() + "</sheetData></worksheet>");
    }

    /** Correct questions of every difficulty, because a bank with too few questions is refused as well. */
    private static String others() {
        var rows = new StringBuilder();
        for (int i = 0; i < 45; i++)
            rows.append(row(100 + i, List.of("other-" + i, Difficulty.values()[i % 3].name(), "Testing",
                    "What is " + i + " + 1?", "" + (i + 1), "" + (i + 2), "" + (i + 3), "" + (i + 4), "A", "One more")));
        return rows.toString();
    }

    private static String row(int number, List<String> cells) {
        var xml = new StringBuilder("<row r='" + number + "'>");
        for (String cell : cells) xml.append("<c t='inlineStr'><is><t>").append(cell).append("</t></is></c>");
        return xml.append("</row>").toString();
    }
}
