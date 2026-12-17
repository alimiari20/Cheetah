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
    private final Path legacy;
    private final QuestionWorkbookStore store;

    public QuestionRepository() {
        this(Path.of(System.getProperty("user.home"), ".cheetah-ludo", "questions.xlsx"));
    }

    /** A .tsv path identifies migration input. The sibling .xlsx is always authoritative. */
    public QuestionRepository(Path file) {
        Path absolute = Objects.requireNonNull(file).toAbsolutePath().normalize();
        String name = absolute.getFileName().toString();
        boolean legacyPath = name.toLowerCase(Locale.ROOT).endsWith(".tsv");
        if (!legacyPath && !name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new IllegalArgumentException("A question bank path must end in .xlsx or legacy .tsv.");
        }
        Path primary = legacyPath
                ? absolute.resolveSibling(name.substring(0, name.length() - 4) + ".xlsx") : absolute;
        legacy = legacyPath ? absolute : absolute.resolveSibling(name.substring(0, name.length() - 5) + ".tsv");
        store = new QuestionWorkbookStore(primary, this::initialQuestions);
    }

    public static void verifyBackup(Path directory, byte[] sealed, List<Question> rows, boolean restoring)
            throws IOException {
        Path bank = directory.resolve("questions.xlsx");
        QuestionWorkbook.verify(bank, sealed);
        if (!readWorkbook(new ByteArrayInputStream(sealed), false).equals(rows))
            throw new IOException("Backup questions differ from the authenticated workbook");
        if (restoring) {
            for (String name : List.of("questions.xlsx", "questions.backup.xlsx", "questions.pending.xlsx")) {
                Path file = directory.resolve(name);
                if (!QuestionWorkbookStore.exists(file)) continue;
                byte[] local = QuestionWorkbookStore.readFile(file);
                if (Arrays.equals(sealed,local)) continue;
                try { QuestionWorkbook.verify(bank,local); }
                catch (IOException damaged) {
                    // The candidate has already authenticated with this profile's key.
                    // The workbook store quarantines damaged files before publication.
                    continue;
                }
                throw new IOException("Conflicting workbook preserved: " + name);
            }
        }
    }

    public Path workbookPath() { return store.primary; }
    public Path backupPath() { return store.backup; }

    public List<Question> list() throws IOException {
        return store.load().questions();
    }

    public record GameplayQuestions(List<Question> questions, boolean recovered) {}

    /** Loads the questions for a game. An unchanged bank of an older version is first replaced by the new one. */
    public GameplayQuestions loadForPlay() throws IOException {
        var loaded = store.load();
        if (!BundledQuestionVersions.isOlderVersion(loaded.questions())) return loaded;
        try {
            store.save(loaded.questions(), readBundledWorkbook(), () -> {});
        } catch (IOException failure) {
            // The old questions are still valid, so the game can be played with them.
            System.getLogger(QuestionRepository.class.getName()).log(System.Logger.Level.WARNING,
                    "The new questions could not be saved.", failure);
        }
        var current = store.load();
        return new GameplayQuestions(current.questions(), loaded.recovered());
    }

    private List<Question> initialQuestions() throws IOException {
        if (QuestionWorkbookStore.exists(legacy)) return readLegacy(legacy);
        if (QuestionFileProtection.hasKeyArtifacts(legacy)) {
            throw new IOException("The legacy question bank is missing. Restore the original TSV before migration.");
        }
        return readBundledWorkbook();
    }

    private static List<Question> readLegacy(Path file) throws IOException {
        String content = StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(QuestionWorkbookStore.readFile(file))).toString();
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
                QuestionFileProtection.verify(file, content.getBytes(StandardCharsets.UTF_8),
                        proof[1].substring("HMAC=".length()));
            }
        } else if (QuestionFileProtection.hasKey(file)) {
            throw new IOException("Question bank authentication failed.");
        }
        try (var reader = new BufferedReader(new StringReader(content))) {
            return withBundledTranslations(readTsv(reader));
        }
    }

    static List<Question> readBundledTsv() throws IOException {
        try (var input = openBundledResource(BUNDLED_TSV)) {
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
                return withBundledTranslations(readTsv(reader));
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
            if ((fields.length != 11 && fields.length != 17) || !fields[0].equals("QUESTION")) {
                throw new IOException("Malformed question record at row " + row);
            }
            try {
                var choices = List.of(dec(fields[7]), dec(fields[8]), dec(fields[9]), dec(fields[10]));
                QuestionTranslation hebrew = fields.length == 11 ? null : new QuestionTranslation(
                        dec(fields[11]), List.of(dec(fields[12]), dec(fields[13]), dec(fields[14]), dec(fields[15])),
                        dec(fields[16]));
                questions.add(new Question(fields[1], Difficulty.valueOf(fields[2].toUpperCase(Locale.ROOT)),
                        dec(fields[4]), dec(fields[5]), choices, Integer.parseInt(fields[3]), dec(fields[6]), hebrew));
            } catch (IllegalArgumentException | java.nio.charset.CharacterCodingException invalid) {
                throw new IOException("Invalid question record at row " + row, invalid);
            }
        }
        return validatedOnRead(questions);
    }

    private static List<Question> validatedOnRead(List<Question> questions) throws IOException {
        try {
            validateStoredQuestions(questions);
            return List.copyOf(questions);
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }

    private static List<Question> withBundledTranslations(List<Question> questions) {
        return questions.stream().map(question -> question.hebrew() != null ? question
                : BundledQuestionTranslations.find(question).map(question::withHebrew).orElse(question)).toList();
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
        try (InputStream input = openBundledResource(BUNDLED_WORKBOOK)) {
            return withBundledTranslations(readWorkbook(input, true));
        }
    }

    static List<Question> readWorkbook(InputStream input, boolean factory) throws IOException {
        List<Question> result = new ArrayList<>();
        try {
            SortedMap<Integer, Map<Integer, String>> rows = readSheet(input, "Questions");
            if (!factory && !QuestionWorkbook.COLUMNS.equals(
                    new ArrayList<>(new TreeMap<>(rows.getOrDefault(1, Map.of())).values()))) {
                throw new IOException("Question workbook columns are invalid.");
            }

            for (Map.Entry<Integer, Map<Integer, String>> entry : rows.entrySet()) {
                int rowNumber = entry.getKey();
                if (rowNumber < 2) continue;                 // row 1 is the header
                Map<Integer, String> row = entry.getValue();

                String id = cell(row, 0, factory);
                if (row.values().stream().allMatch(String::isBlank)) continue;
                if (!factory && (row.keySet().stream().anyMatch(column -> column < 0 || column >= 16)
                        || row.size() != 10 && row.size() != 16)) {
                    throw new IOException("Invalid question workbook row " + rowNumber);
                }

                Difficulty difficulty = Difficulty.valueOf(
                        cell(row, 1, factory).toUpperCase(Locale.ROOT));

                List<String> choices = new ArrayList<>();
                for (int c = 4; c <= 7; c++)
                    choices.add(cell(row, c, factory));

                String answer = cell(row, 8, factory).toUpperCase(Locale.ROOT);
                if (!answer.matches("[A-D]"))
                    throw new IOException("Invalid answer at row " + rowNumber);

                QuestionTranslation hebrew = !factory && row.size() == 16 ? new QuestionTranslation(
                        cell(row, 10, false), List.of(cell(row, 11, false), cell(row, 12, false),
                        cell(row, 13, false), cell(row, 14, false)), cell(row, 15, false)) : null;
                result.add(new Question(
                        id,
                        difficulty,
                        cell(row, 2, factory),
                        cell(row, 3, factory),
                        choices,
                        answer.charAt(0) - 'A',
                        cell(row, 9, factory), hebrew));
            }
        } catch (RuntimeException ex) {
            throw new IOException("Could not read Excel questions", ex);
        }

        return validatedOnRead(result);
    }

    private static String cell(Map<Integer, String> row, int column, boolean factory) {
        String value = row.getOrDefault(column, "");
        return factory ? value.trim() : QuestionWorkbook.decode(value);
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
            int remaining = QuestionWorkbook.MAX_EXPANDED_BYTES;
            int entries = 0;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > 128) throw new IOException("Question workbook has too many archive entries.");
                String name = entry.getName();
                if (name.startsWith("/")) name = name.substring(1);
                byte[] bytes = zip.readNBytes(remaining + 1);
                if (bytes.length > remaining) throw new IOException("Expanded question workbook is too large.");
                remaining -= bytes.length;
                if (!entry.isDirectory() && parts.putIfAbsent(name, bytes) != null) {
                    throw new IOException("Duplicate question workbook archive entry.");
                }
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
                if (cells.putIfAbsent(column, value) != null) throw new IOException("Duplicate workbook cell.");
            }
            if (rows.putIfAbsent(rowNumber, cells) != null) throw new IOException("Duplicate workbook row.");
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
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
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
        store.save(null, List.copyOf(questions), () -> {});
    }

    public boolean saveIfUnchanged(List<Question> expected, List<Question> questions) throws IOException {
        return saveIfUnchanged(expected, questions, () -> {});
    }

    public boolean saveIfUnchanged(List<Question> expected, List<Question> questions, Runnable authorize)
            throws IOException {
        validate(questions);
        return store.save(List.copyOf(expected), List.copyOf(questions), authorize);
    }
    public static void validate(List<Question> questions) {
        validateStoredQuestions(questions);
        for (Question q : questions) {
            if (hasInvisibleText(q.choices(), q.category(), q.text(), q.explanation())
                    || (q.hebrew() != null && hasInvisibleText(q.hebrew().choices(),
                            q.hebrew().prompt(), q.hebrew().explanation()))) {
                throw new IllegalArgumentException("Every question needs a category, prompt, explanation and four answers.");
            }
            if (looksRepeated(q.choices())) {
                throw new IllegalArgumentException("Question " + q.id()
                        + " must have four distinct answers (ignoring case and surrounding whitespace).");
            }
            if (q.hebrew() != null && looksRepeated(q.hebrew().choices())) {
                throw new IllegalArgumentException("A translation requires four distinct answers.");
            }
        }
    }

    private static boolean hasInvisibleText(List<String> choices, String... fields) {
        return choices.stream().anyMatch(QuestionRepository::invisible)
                || Arrays.stream(fields).anyMatch(QuestionRepository::invisible);
    }

    /** True when two answers look the same on the screen, because they differ only in hidden characters. */
    private static boolean looksRepeated(List<String> choices) {
        return choices.stream().map(QuestionRepository::visibleForm).distinct().count() != choices.size();
    }

    private static String visibleForm(String answer) {
        return answer.replaceAll("\\p{Cf}", "").replaceAll("\\p{Zs}", " ").strip().toLowerCase(Locale.ROOT);
    }

    // Check for a visible base character without changing the stored text or its directionality.
    private static boolean invisible(String text) {
        return text.codePoints().allMatch(cp -> switch (Character.getType(cp)) {
            case Character.CONTROL, Character.FORMAT, Character.SPACE_SEPARATOR,
                 Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.NON_SPACING_MARK,
                 Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true;
            // Hangul fillers and the blank braille pattern are classified as letters or symbols.
            default -> cp == 0x115F || cp == 0x1160 || cp == 0x2800 || cp == 0x3164 || cp == 0xFFA0;
        });
    }

    // Previously signed banks must remain readable so an administrator can correct old answers.
    private static void validateStoredQuestions(List<Question> questions) {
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
