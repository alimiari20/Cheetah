package model;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a small, conventional OOXML workbook and seals its exact ZIP payload. */
final class QuestionWorkbook {
    static final int MAX_BYTES = 16 * 1024 * 1024;
    static final int MAX_EXPANDED_BYTES = 32 * 1024 * 1024;
    static final List<String> COLUMNS = List.of("ID", "Difficulty", "Category", "Primary question",
            "Primary A", "Primary B", "Primary C", "Primary D", "Correct answer", "Primary explanation",
            "Hebrew question", "Hebrew A", "Hebrew B", "Hebrew C", "Hebrew D", "Hebrew explanation");
    private static final String PACKAGE_REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String DOC_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String SHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String PROOF = "Cheetah-question-bank-v1:";
    private static final int COMMENT_LENGTH = PROOF.length() + 64;
    private static final int ZIP_END_LENGTH = 22;
    private static final Pattern EXCEL_ESCAPE = Pattern.compile("_x([0-9a-fA-F]{4})_");
    private static final Pattern EXCEL_ESCAPE_START = Pattern.compile("_(?=x[0-9a-fA-F]{4}_)");

    private QuestionWorkbook() {}

    static byte[] write(Path keyOwner, List<Question> questions) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            part(zip, "[Content_Types].xml", """
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                      <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    </Types>
                    """);
            part(zip, "_rels/.rels", relationships("officeDocument", "xl/workbook.xml"));
            part(zip, "xl/workbook.xml", "<workbook xmlns=\"" + SHEET + "\" xmlns:r=\"" + DOC_REL
                    + "\"><sheets><sheet name=\"Questions\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            part(zip, "xl/_rels/workbook.xml.rels", relationships("worksheet", "worksheets/sheet1.xml"));
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            int expanded = write(zip, "<worksheet xmlns=\"" + SHEET + "\"><sheetData>");
            expanded += writeRow(zip, 1, COLUMNS);
            int row = 2;
            for (Question question : questions) {
                expanded += writeRow(zip, row++, values(question));
                if (expanded > MAX_EXPANDED_BYTES - 4096) throw new IOException("Expanded question workbook is too large.");
            }
            write(zip, "</sheetData></worksheet>");
            zip.closeEntry();
        }
        byte[] payload = bytes.toByteArray();
        if (payload.length > MAX_BYTES - COMMENT_LENGTH) throw new IOException("Question workbook exceeds 16 MiB.");
        byte[] comment = (PROOF + QuestionFileProtection.authenticate(keyOwner, payload))
                .getBytes(StandardCharsets.US_ASCII);
        byte[] signed = Arrays.copyOf(payload, payload.length + comment.length);
        signed[payload.length - 2] = (byte) comment.length;
        System.arraycopy(comment, 0, signed, payload.length, comment.length);
        return signed;
    }

    static void verify(Path keyOwner, byte[] signed) throws IOException {
        int end = signed.length - COMMENT_LENGTH - ZIP_END_LENGTH;
        if (end < 0 || signed[end] != 0x50 || signed[end + 1] != 0x4b
                || signed[end + 2] != 5 || signed[end + 3] != 6
                || (signed[end + 20] & 0xff) != COMMENT_LENGTH || signed[end + 21] != 0) {
            throw new IOException("Question workbook authentication failed.");
        }
        int commentOffset = end + ZIP_END_LENGTH;
        String comment = new String(signed, commentOffset, COMMENT_LENGTH, StandardCharsets.US_ASCII);
        if (!comment.startsWith(PROOF)) throw new IOException("Question workbook authentication failed.");
        byte[] payload = Arrays.copyOf(signed, commentOffset);
        payload[payload.length - 2] = 0;
        QuestionFileProtection.verify(keyOwner, payload, comment.substring(PROOF.length()));
    }

    private static List<String> values(Question q) {
        var values = new ArrayList<>(List.of(q.id(), q.difficulty().name(), q.category(), q.text()));
        values.addAll(q.choices());
        values.add(Character.toString('A' + q.correctIndex()));
        values.add(q.explanation());
        if (q.hebrew() != null) {
            values.add(q.hebrew().prompt());
            values.addAll(q.hebrew().choices());
            values.add(q.hebrew().explanation());
        }
        return values;
    }

    private static String relationships(String type, String target) {
        return "<Relationships xmlns=\"" + PACKAGE_REL + "\"><Relationship Id=\"rId1\" Type=\"" + DOC_REL
                + "/" + type + "\" Target=\"" + target + "\"/></Relationships>";
    }

    private static void part(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        write(zip, value);
        zip.closeEntry();
    }

    private static int write(ZipOutputStream zip, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        zip.write(bytes);
        return bytes.length;
    }

    private static int writeRow(ZipOutputStream zip, int row, List<String> values) throws IOException {
        var xml = new StringBuilder("<row r=\"").append(row).append("\">");
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            if (value.length() > 32_767) throw new IOException("Question text exceeds the Excel cell limit.");
            xml.append("<c r=\"").append((char) ('A' + i)).append(row)
                    .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(encode(value)).append("</t></is></c>");
        }
        return write(zip, xml.append("</row>").toString());
    }

    private static String encode(String value) {
        // Consecutive literal escapes can share an underscore, as in _x0041_x0042_.
        String escaped = EXCEL_ESCAPE_START.matcher(value).replaceAll("_x005F_");
        var xml = new StringBuilder(escaped.length());
        escaped.codePoints().forEach(cp -> {
            switch (cp) {
                case '&' -> xml.append("&amp;");
                case '<' -> xml.append("&lt;");
                case '>' -> xml.append("&gt;");
                default -> {
                    if (cp == '\r' || cp < 32 && cp != '\t' && cp != '\n'
                            || cp >= 0xd800 && cp <= 0xdfff || cp == 0xfffe || cp == 0xffff) {
                        xml.append(String.format(Locale.ROOT, "_x%04X_", cp));
                    } else xml.appendCodePoint(cp);
                }
            }
        });
        return xml.toString();
    }

    static String decode(String value) {
        return EXCEL_ESCAPE.matcher(value).replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                Character.toString(Integer.parseInt(match.group(1), 16))));
    }
}
