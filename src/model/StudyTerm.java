package model;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** One line of study material: a term, its meaning and its topic, and the same in Hebrew when it was given. */
public record StudyTerm(String name, String meaning, String topic, String hebrewName, String hebrewMeaning) {
    public static final int LONGEST_TEXT = 60_000, MOST_TERMS = 100;
    private static final int LONGEST_NAME = 60, LONGEST_MEANING = 160;

    private static final String TOO_LONG = "The material is too long. Use a shorter text.";

    /** What was read, and the lines that cannot be used with the reason for each. */
    public record Material(List<StudyTerm> terms, List<Rejected> rejected) {}
    public record Rejected(int line, String reason) {}

    public boolean translated() { return !hebrewName.isEmpty(); }

    /** The line as the administrator wrote it, shown next to every question made from it. */
    public String source() { return name + " | " + meaning; }

    /** The terms that come with the game, taken from the lectures and written in our own words. */
    public static String bundled() throws IOException {
        try (InputStream input = StudyTerm.class.getResourceAsStream("/data/study_material.txt")) {
            if (input == null) throw new IOException("The study material of the game is missing.");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The text of a file. It is only read as plain text, so nothing inside the file can run. */
    public static String open(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException("Choose a text file.");
        byte[] bytes;
        try (InputStream input = Files.newInputStream(file)) {
            bytes = input.readNBytes(LONGEST_TEXT * 4 + 1);
        }
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.indexOf('\0') >= 0) throw new CharacterCodingException();
            if (text.length() > LONGEST_TEXT) throw new IOException(TOO_LONG);
            return text;
        } catch (CharacterCodingException notText) {
            throw new IOException(bytes.length > LONGEST_TEXT * 4 ? TOO_LONG : "This is not a text file (UTF-8).", notText);
        }
    }

    /** Reads "term | meaning | topic", optionally followed by "| Hebrew term | Hebrew meaning"; # starts a remark. */
    public static Material read(String text) {
        if (text.length() > LONGEST_TEXT) throw new IllegalArgumentException(TOO_LONG);
        var terms = new ArrayList<StudyTerm>();
        var rejected = new ArrayList<Rejected>();
        var names = new HashSet<String>();
        String[] lines = text.replace("\uFEFF", "").split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            var parts = Arrays.stream(line.split("\\|", -1)).map(part -> part.strip().replaceAll("\\s+", " ")).toList();
            String problem = problem(parts);
            if (problem == null && !names.add(parts.get(0).toLowerCase(Locale.ROOT))) problem = "This term appears twice";
            if (problem == null && terms.size() == MOST_TERMS) problem = "Too many terms";
            if (problem != null) rejected.add(new Rejected(i + 1, problem));
            else terms.add(new StudyTerm(parts.get(0), sentence(parts.get(1)), parts.get(2),
                    parts.size() == 5 ? parts.get(3) : "", parts.size() == 5 ? sentence(parts.get(4)) : ""));
        }
        return new Material(List.copyOf(terms), List.copyOf(rejected));
    }

    private static String problem(List<String> parts) {
        if (parts.size() != 3 && parts.size() != 5) return "Write: term | meaning | topic";
        if (parts.stream().anyMatch(part -> part.codePoints().noneMatch(Character::isLetterOrDigit))) return "A part of the line is empty";
        if (parts.stream().anyMatch(part -> part.codePoints().anyMatch(c -> Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT))) return "The line has hidden characters";
        if (parts.get(0).length() > LONGEST_NAME || parts.get(1).length() > LONGEST_MEANING
                || parts.size() == 5 && (parts.get(3).length() > LONGEST_NAME || parts.get(4).length() > LONGEST_MEANING))
            return "The term or its meaning is too long";
        if (QuestionHealth.Topic.of(parts.get(2)).isEmpty()) return "Not a course topic";
        return null;
    }

    private static String sentence(String meaning) { return meaning.replaceFirst("[.\\s]+$", ""); }
}
