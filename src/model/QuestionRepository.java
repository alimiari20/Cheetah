package model;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.GZIPInputStream;


/** Local question editing and validation for production question banks. */
public final class QuestionRepository {
    public static final int MINIMUM_QUESTIONS=30;
    private static final String CHECKSUM_HEADER = "# SHA-256: ";
    private static final String BUNDLED_TSV = "/com/cheetahludo/model/data/questions.tsv";
    private static final String BUNDLED_WORKBOOK = "/data/questions_Cheetah.xlsx";
    private final Path file;
    public QuestionRepository(){this(Path.of(System.getProperty("user.home"),".cheetah-ludo","questions.tsv"));}
    public QuestionRepository(Path file){this.file=Objects.requireNonNull(file);}
    public List<Question> list() throws IOException {
        try {
            return readLocal();
        } catch (NoSuchFileException missing) {
            return readExcel();
        }
    }

    public record GameplayQuestions(List<Question> questions, boolean recovered) {}

    /** Recovery is for gameplay only. Loading never rewrites the question data. */
    public GameplayQuestions loadForPlay() throws IOException {
        IOException localFailure = null;
        try {
            return new GameplayQuestions(readLocal(), false);
        } catch (NoSuchFileException missing) {
            if (QuestionFileProtection.hasKey(file)) localFailure = missing;
        } catch (IOException invalid) {
            localFailure = invalid;
        }
        try {
            return new GameplayQuestions(readExcel(), localFailure != null);
        } catch (IOException workbook) {
            try {
                return new GameplayQuestions(readBundledTsv(), true);
            } catch (IOException bundledTsv) {
                IOException failure = new IOException("No valid question bank is available.",
                        localFailure == null ? workbook : localFailure);
                if (localFailure != null) failure.addSuppressed(workbook);
                failure.addSuppressed(bundledTsv);
                throw failure;
            }
        }
    }

    private List<Question> readLocal() throws IOException {
        QuestionFileProtection.protectExistingBank(file);
        String content = Files.readString(file, StandardCharsets.UTF_8);
        if (content.startsWith(CHECKSUM_HEADER)) {
            int end = content.indexOf('\n');
            if (end < 0) throw new IOException("Question bank checksum does not match.");
            String[] proof = content.substring(CHECKSUM_HEADER.length(), end).stripTrailing().split(" ", -1);
            content = content.substring(end + 1);
            if (!proof[0].equals(checksum(content))) {
                throw new IOException("Question bank checksum does not match.");
            }
            if (proof.length > 1 || QuestionFileProtection.hasKey(file)) {
                if (proof.length != 2 || !proof[1].startsWith("HMAC=")) {
                    throw new IOException("Question bank authentication failed.");
                }
                QuestionFileProtection.verify(file, content, proof[1].substring("HMAC=".length()));
            }
        } else if (QuestionFileProtection.hasKey(file)) {
            throw new IOException("Question bank authentication failed.");
        }
        try (var reader = new BufferedReader(new StringReader(content))) {
            return readTsv(reader);
        }
    }

    static List<Question> readBundledTsv() throws IOException {
        try (var input = openBundledResource(BUNDLED_TSV)) {
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
                return readTsv(reader);
            }
        }
    }

    private static InputStream openBundledResource(String path) throws IOException {
        InputStream packed = QuestionRepository.class.getResourceAsStream(path + ".gz");
        if (packed != null) {
            try {
                return new GZIPInputStream(packed);
            } catch (IOException invalid) {
                try {
                    packed.close();
                } catch (IOException closeFailure) {
                    invalid.addSuppressed(closeFailure);
                }
                throw invalid;
            }
        }
        InputStream source = QuestionRepository.class.getResourceAsStream(path);
        if (source == null) throw new IOException("Missing question resource " + path);
        return source;
    }

    static List<Question> readTsv(BufferedReader reader) throws IOException {
        List<Question> questions = new ArrayList<>();
        String line;
        int row = 0;
        while ((line = reader.readLine()) != null) {
            row++;
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] fields = line.split("\t", -1);
            if (fields.length != 11 || !fields[0].equals("QUESTION")) {
                throw new IOException("Malformed question record at row " + row);
            }
            try {
                var choices = List.of(dec(fields[7]), dec(fields[8]), dec(fields[9]), dec(fields[10]));
                questions.add(new Question(fields[1], Difficulty.valueOf(fields[2].toUpperCase(Locale.ROOT)),
                        dec(fields[4]), dec(fields[5]), choices, Integer.parseInt(fields[3]), dec(fields[6])));
            } catch (IllegalArgumentException | java.nio.charset.CharacterCodingException invalid) {
                throw new IOException("Invalid question record at row " + row, invalid);
            }
        }
        return validatedOnRead(questions);
    }

    private static List<Question> validatedOnRead(List<Question> questions) throws IOException {
        try {
            validate(questions);
            return List.copyOf(questions);
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }
    /**
     * Reads the bundled Excel question bank (/data/questions_Cheetah.xlsx, sheet "Questions").
     * An .xlsx file is a ZIP archive of XML files, so it is read with the JDK only
     * (java.util.zip + javax.xml) - no external library such as Apache POI is needed.
     * Columns: A=ID, B=Difficulty, C=Category, D=Question, E-H=Options A-D,
     *          I=Correct answer (A-D), J=Explanation. Row 1 is the header.
     */
    public List<Question> readExcel() throws IOException {
        return readBundledWorkbook();
    }

    static List<Question> readBundledWorkbook() throws IOException {
        List<Question> result = new ArrayList<>();
        try (InputStream input = openBundledResource(BUNDLED_WORKBOOK)) {
            SortedMap<Integer, Map<Integer, String>> rows = readSheet(input, "Questions");

            for (Map.Entry<Integer, Map<Integer, String>> entry : rows.entrySet()) {
                int rowNumber = entry.getKey();
                if (rowNumber < 2) continue;                 // row 1 is the header
                Map<Integer, String> row = entry.getValue();

                String id = cell(row, 0);
                if (row.values().stream().allMatch(String::isBlank)) continue;

                Difficulty difficulty = Difficulty.valueOf(
                        cell(row, 1).toUpperCase(Locale.ROOT));

                List<String> choices = new ArrayList<>();
                for (int c = 4; c <= 7; c++)
                    choices.add(cell(row, c));

                String answer = cell(row, 8).toUpperCase(Locale.ROOT);
                if (!answer.matches("[A-D]"))
                    throw new IOException("Invalid answer at row " + rowNumber);

                result.add(new Question(
                        id,
                        difficulty,
                        cell(row, 2),
                        cell(row, 3),
                        choices,
                        answer.charAt(0) - 'A',
                        cell(row, 9)));
            }
        } catch (RuntimeException ex) {
            throw new IOException("Could not read Excel questions", ex);
        }

        return validatedOnRead(result);
    }

    private static String cell(Map<Integer, String> row, int column) {
        String value = row.get(column);
        return value == null ? "" : value.trim();
    }

    // ---------- minimal .xlsx reader (JDK only) ----------

    private static final String REL_NS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    /** Returns row number (1-based) -> (column index (0-based) -> cell text) for the named sheet. */
    private static SortedMap<Integer, Map<Integer, String>> readSheet(InputStream xlsx, String sheetName)
            throws IOException {
        Map<String, byte[]> parts = new HashMap<>();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(xlsx)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("/")) name = name.substring(1);
                if (!entry.isDirectory()) parts.put(name, zip.readAllBytes());
            }
        }

        // 1. workbook.xml: sheet name -> relationship id
        org.w3c.dom.Document workbook = xml(parts, "xl/workbook.xml");
        String relId = null;
        for (org.w3c.dom.Element sheet : elements(workbook.getDocumentElement(), "sheet"))
            if (sheetName.equals(sheet.getAttribute("name"))) relId = sheet.getAttributeNS(REL_NS, "id");
        if (relId == null || relId.isEmpty())
            throw new IOException(sheetName + " sheet not found");

        // 2. workbook.xml.rels: relationship id -> worksheet file
        String target = null;
        for (org.w3c.dom.Element rel : elements(xml(parts, "xl/_rels/workbook.xml.rels").getDocumentElement(), "Relationship"))
            if (relId.equals(rel.getAttribute("Id"))) target = rel.getAttribute("Target");
        if (target == null)
            throw new IOException(sheetName + " sheet not found");
        String sheetPath = target.startsWith("/") ? target.substring(1) : "xl/" + target;

        // 3. shared strings (used when the file is saved by Excel)
        List<String> shared = new ArrayList<>();
        if (parts.containsKey("xl/sharedStrings.xml"))
            for (org.w3c.dom.Element si : elements(xml(parts, "xl/sharedStrings.xml").getDocumentElement(), "si"))
                shared.add(text(si));

        // 4. cells of the worksheet
        SortedMap<Integer, Map<Integer, String>> rows = new TreeMap<>();
        int nextRow = 1;
        for (org.w3c.dom.Element row : elements(xml(parts, sheetPath).getDocumentElement(), "row")) {
            int rowNumber = row.hasAttribute("r") ? Integer.parseInt(row.getAttribute("r")) : nextRow;
            nextRow = rowNumber + 1;
            Map<Integer, String> cells = new HashMap<>();
            int nextColumn = 0;
            for (org.w3c.dom.Element c : elements(row, "c")) {
                int column = c.hasAttribute("r") ? columnIndex(c.getAttribute("r")) : nextColumn;
                nextColumn = column + 1;
                String type = c.getAttribute("t");
                String value;
                if ("inlineStr".equals(type)) {
                    List<org.w3c.dom.Element> is = elements(c, "is");
                    value = is.isEmpty() ? "" : text(is.get(0));
                } else {
                    List<org.w3c.dom.Element> v = elements(c, "v");
                    value = v.isEmpty() ? "" : v.get(0).getTextContent();
                    if ("s".equals(type) && !value.isEmpty()) value = shared.get(Integer.parseInt(value.trim()));
                    else if (type.isEmpty() || "n".equals(type)) value = number(value);
                }
                cells.put(column, value);
            }
            rows.put(rowNumber, cells);
        }
        return rows;
    }

    private static org.w3c.dom.Document xml(Map<String, byte[]> parts, String name) throws IOException {
        byte[] bytes = parts.get(name);
        if (bytes == null) throw new IOException("Excel part missing: " + name);
        try {
            javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setExpandEntityReferences(false);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException ex) {
            throw new IOException("Invalid Excel part: " + name, ex);
        }
    }

    /** Child elements with the given local name, whatever namespace prefix the file uses. */
    private static List<org.w3c.dom.Element> elements(org.w3c.dom.Element parent, String localName) {
        org.w3c.dom.NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        List<org.w3c.dom.Element> list = new ArrayList<>(nodes.getLength());
        for (int i = 0; i < nodes.getLength(); i++) list.add((org.w3c.dom.Element) nodes.item(i));
        return list;
    }

    /** Text of a string item: joins all <t> runs (rich text), ignoring phonetic hints. */
    private static String text(org.w3c.dom.Element item) {
        StringBuilder sb = new StringBuilder();
        for (org.w3c.dom.Element t : elements(item, "t")) {
            org.w3c.dom.Node parent = t.getParentNode();
            if (parent != null && "rPh".equals(parent.getLocalName())) continue;
            sb.append(t.getTextContent());
        }
        return sb.toString();
    }

    /** "B12" -> 1 (zero-based column). */
    private static int columnIndex(String reference) {
        int column = 0;
        for (char ch : reference.toCharArray()) {
            if (!Character.isLetter(ch)) break;
            column = column * 26 + (Character.toUpperCase(ch) - 'A' + 1);
        }
        return column - 1;
    }

    /** Shows whole numbers without ".0", like Excel does (e.g. an ID typed as 1). */
    private static String number(String raw) {
        try {
            java.math.BigDecimal d = new java.math.BigDecimal(raw.trim());
            return d.stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ex) {
            return raw;
        }
    }

    public void saveAll(List<Question> questions) throws IOException {
        validate(questions);
        Path parent=file.toAbsolutePath().getParent();if(parent!=null)Files.createDirectories(parent);
        Path temp=Files.createTempFile(parent,"cheetah-questions-",".tmp");
        try{
            QuestionFileProtection.restrictToOwner(temp);
            StringBuilder lines=new StringBuilder("# Cheetah Ludo locally edited questions\n");
            for(Question q:questions){
                lines.append("QUESTION\t").append(q.id()).append('\t')
                    .append(q.difficulty().name().toLowerCase(Locale.ROOT)).append('\t')
                    .append(q.correctIndex()).append('\t').append(enc(q.category())).append('\t')
                    .append(enc(q.text())).append('\t').append(enc(q.explanation()));
                for(String answer:q.choices())lines.append('\t').append(enc(answer));
                lines.append('\n');
            }
            String content = lines.toString();
            try {
                readLocal();
            } catch (NoSuchFileException missing) {
                // First save creates the local bank.
            }
            String tag = QuestionFileProtection.authenticate(file, content);
            Files.writeString(temp, CHECKSUM_HEADER + checksum(content) + " HMAC=" + tag + "\n" + content,
                    StandardCharsets.UTF_8);
            try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            QuestionFileProtection.commitAuthentication(file);
        }finally{Files.deleteIfExists(temp);}
    }
    public static void validate(List<Question> questions){
        if(questions.size()<MINIMUM_QUESTIONS)throw new IllegalArgumentException("Question bank must contain at least 30 questions.");
        EnumMap<Difficulty,Integer> counts=new EnumMap<>(Difficulty.class);
        Set<String> ids=new HashSet<>();
        for(Question q:questions){
            if (q == null || q.difficulty() == null || !Difficulty.questionLevels().contains(q.difficulty())) {
                throw new IllegalArgumentException("Invalid question difficulty.");
            }
            if (blank(q.id()) || q.id().indexOf('\t') >= 0 || q.id().indexOf('\r') >= 0
                    || q.id().indexOf('\n') >= 0 || !ids.add(q.id())) {
                throw new IllegalArgumentException("Question ID is missing, invalid, or duplicated.");
            }
            if(blank(q.category())||blank(q.text())||blank(q.explanation())||q.choices().size()!=4 ||
                  q.choices().stream().anyMatch(String::isBlank))
                throw new IllegalArgumentException("Every question needs a category, prompt, explanation and four answers.");
            if (q.choices().stream().map(String::strip).map(answer -> answer.toLowerCase(Locale.ROOT))
                    .distinct().count() != 4) {
                throw new IllegalArgumentException("Question " + q.id()
                        + " must have four distinct answers (ignoring case and surrounding whitespace).");
            }
            counts.merge(q.difficulty(),1,Integer::sum);
        }
        for(Difficulty diff:Difficulty.questionLevels()) if(counts.getOrDefault(diff,0)==0)
            throw new IllegalArgumentException("At least one question is required for "+diff.name()+".");
    }
    private static String enc(String v){return Base64.getEncoder().encodeToString(v.getBytes(StandardCharsets.UTF_8));}
    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String dec(String value) throws java.nio.charset.CharacterCodingException {
        var bytes = java.nio.ByteBuffer.wrap(Base64.getDecoder().decode(value));
        return StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
    }

    private static String checksum(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
