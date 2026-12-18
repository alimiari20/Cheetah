package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BilingualBankIntegrationTest {
    @TempDir Path directory;

    @Test
    void editedAnswersRetainMeaningInBothLanguagesDuringPlay() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var before = repo.list();
        var original = before.get(0);
        var reversed = new ArrayList<>(original.choices());
        java.util.Collections.reverse(reversed);
        var draft = new Question(original.id(), original.difficulty(), original.category(), original.text(),
                reversed, original.correctIndex(), original.explanation(), original.hebrew());
        var alignment = QuestionTranslation.alignEdit(original, draft);
        assertTrue(alignment.needsReview());
        var after = new ArrayList<>(before);
        after.set(0, alignment.proposed());
        assertTrue(repo.saveIfUnchanged(before, after));
        var saved = new QuestionRepository(repo.workbookPath()).list().get(0);
        assertEquals(3 - original.correctIndex(), saved.correctIndex());
        assertEquals(saved, QuestionTranslation.alignEdit(original, saved).proposed());
        var playable = new ArrayList<>(after);
        playable.removeIf(q -> q.difficulty() == saved.difficulty());
        playable.add(saved);
        for (int seed = 0; seed < 24; seed++) {
            var game = new QuestionBank(new Random(seed), playable, new Random(seed * 31L));
            var displayed = game.nextForPlay(saved.difficulty()).displayed();
            for (boolean he : List.of(true, false)) {
                assertEquals(original.answers(he).get(original.correctIndex()),
                        displayed.answers(he).get(displayed.correctIndex()));
            }
        }
        var mismatched = new Question(original.id(), original.difficulty(), original.category(), original.text(),
                original.choices(), original.correctIndex(), original.explanation(), saved.hebrew());
        assertThrows(IllegalArgumentException.class, () -> QuestionTranslation.alignEdit(original, mismatched));
    }

    @Test
    void bothBundledBanksCarryAlignedTranslationsThroughTheActualGameBank() throws Exception {
        for (var source : List.of(QuestionRepository.readBundledWorkbook(), QuestionRepository.readBundledTsv())) {
            for (int seed = 0; seed < 24; seed++) {
                var bank = new QuestionBank(new Random(seed), source, new Random(seed * 31L));
                for (var difficulty : Difficulty.questionLevels()) {
                    var pool = source.stream().filter(q -> q.difficulty() == difficulty).toList();
                    var played = new java.util.HashSet<String>();
                    for (int i = 0; i < pool.size(); i++) {
                        var presentation = bank.nextForPlay(difficulty);
                        var original = presentation.original();
                        var displayed = presentation.displayed();
                        assertNotNull(original.hebrew());
                        assertEquals(original.id(), displayed.id());
                        assertEquals(original.category(), displayed.category());
                        assertEquals(difficulty, displayed.difficulty());
                        assertTrue(played.add(original.id()));
                        for (int slot = 0; slot < 4; slot++) {
                            int sourceSlot = presentation.order().get(slot);
                            assertEquals(original.answers(false).get(sourceSlot), displayed.answers(false).get(slot));
                            assertEquals(original.answers(true).get(sourceSlot), displayed.answers(true).get(slot));
                        }
                        assertEquals(presentation.displayIndex(original.correctIndex()), displayed.correctIndex());
                        assertEquals(original.rationale(true), displayed.rationale(true));
                        assertNull(displayed.primaryOnly().hebrew(), "Replay keeps its existing primary-language format");
                    }
                }
            }
        }
    }

    @Test
    void mixedAuthenticatedBankRoundTripsWithoutInventingLegacyTranslations() throws Exception {
        Path file = directory.resolve("questions.tsv");
        var repo = new QuestionRepository(file);
        var entries = new ArrayList<>(repo.readExcel());
        var legacy = new Question("custom-old", Difficulty.EASY, "Original", "مرحبا",
                List.of("A", "B", "C", "D"), 2, "Original explanation");
        var translated = new Question("custom-new", Difficulty.HARD, "Original", "Choose",
                List.of("A", "B", "C", "D"), 3, "Original explanation",
                new QuestionTranslation("בחרו\nאפשרות", List.of("א", "ב\tב", "ג", "ד"), "הסבר"));
        entries.add(legacy);
        entries.add(translated);
        repo.saveAll(entries);
        assertEquals(entries, new QuestionRepository(file).list());
        assertEquals(legacy.text(), legacy.prompt(true));
        assertEquals("ד", translated.answers(true).get(translated.correctIndex()));
        byte[] before = Files.readAllBytes(repo.workbookPath());
        assertThrows(IllegalArgumentException.class, () -> repo.saveAll(entries.subList(0, 29)));
        assertArrayEquals(before, Files.readAllBytes(repo.workbookPath()));
    }

    @Test
    void oversizedBankIsPreservedAndGameplayRecovers() throws Exception {
        Path file = directory.resolve("questions.tsv");
        try (var channel = Files.newByteChannel(file, java.nio.file.StandardOpenOption.CREATE_NEW,
                java.nio.file.StandardOpenOption.WRITE)) {
            channel.position(16L * 1024 * 1024);
            channel.write(java.nio.ByteBuffer.wrap(new byte[]{7}));
        }
        var repo = new QuestionRepository(file);
        assertThrows(java.io.IOException.class, repo::list);
        assertThrows(java.io.IOException.class, repo::loadForPlay);
        assertThrows(java.io.IOException.class, () -> repo.saveAll(repo.readExcel()));
        assertEquals(16L * 1024 * 1024 + 1, Files.size(file));
    }

    @Test
    void longestPrimaryCellPersistsButOneMoreCharacterPreservesBothCopies() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var saved = new ArrayList<>(repo.list());
        var first = saved.get(0);
        String limit = "A".repeat(32_767);
        saved.set(0, new Question(first.id(), first.difficulty(), first.category(), first.text(),
                first.choices(), first.correctIndex(), limit, first.hebrew()));
        repo.saveAll(saved);
        assertEquals(saved, new QuestionRepository(repo.workbookPath()).list());

        byte[] committed = Files.readAllBytes(repo.workbookPath());
        var tooLong = new ArrayList<>(saved);
        tooLong.set(0, new Question(first.id(), first.difficulty(), first.category(), first.text(),
                first.choices(), first.correctIndex(), limit + "B", first.hebrew()));
        var error = assertThrows(java.io.IOException.class, () -> repo.saveIfUnchanged(saved, tooLong));

        assertTrue(error.getMessage().contains("Excel cell limit"));
        assertArrayEquals(committed, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(committed, Files.readAllBytes(repo.backupPath()));
        assertEquals(saved, new QuestionRepository(repo.workbookPath()).list());
    }

    @Test
    void translatedFieldsAtTheirLimitSurviveAnAuthenticatedEdit() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var before = repo.list();
        var first = before.get(0);
        String limit = "א".repeat(8_192);
        var translation = new QuestionTranslation(limit, List.of("ב", "ג", "ד", limit), limit);
        var expected = new ArrayList<>(before);
        expected.set(0, first.withHebrew(translation));

        assertTrue(repo.saveIfUnchanged(before, expected));

        var loaded = new QuestionRepository(repo.workbookPath()).list();
        assertEquals(expected, loaded);
        assertEquals(first.primaryOnly(), loaded.get(0).primaryOnly());
    }

    @Test
    void translatedAnswersAndExplanationsRejectOneCharacterOverTheLimit() {
        String over = "א".repeat(8_193);
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("שאלה", List.of("א", "ב", "ג", over), "הסבר"));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("שאלה", List.of("א", "ב", "ג", "ד"), over));
    }

    @Test
    void aClearedFactoryTranslationStaysAbsentBesideAnEditedTranslationAfterRecovery() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var original = repo.list();
        assertNotNull(original.get(0).hebrew());
        var edited = new ArrayList<>(original);
        edited.set(0, original.get(0).primaryOnly());
        var custom = new QuestionTranslation("איזו בדיקה?", List.of("א", "ב", "ג", "ד"), "הסבר אישי");
        edited.set(1, original.get(1).withHebrew(custom));
        assertTrue(repo.saveIfUnchanged(original, edited));
        Files.delete(repo.workbookPath());

        var restored = new QuestionRepository(repo.workbookPath()).loadForPlay();

        assertTrue(restored.recovered());
        assertEquals(edited, restored.questions());
        var plain = restored.questions().get(0);
        assertNull(plain.hebrew());
        assertEquals(plain.text(), plain.prompt(true));
        assertEquals(plain.choices(), plain.answers(true));
        assertEquals(plain.explanation(), plain.rationale(true));
        assertEquals(custom, restored.questions().get(1).hebrew());
        assertEquals(edited, new QuestionRepository(repo.workbookPath()).list());
    }

    @Test
    void savedCorrectAnswerFollowsSuccessiveBilingualOptionReorders() throws Exception {
        var file = directory.resolve("questions.xlsx");
        var repo = new QuestionRepository(file);
        var baseline = repo.list();
        var first = baseline.get(0);
        var english = new ArrayList<>(List.of("Unit", "System", "Integration", "Acceptance"));
        var hebrew = new ArrayList<>(List.of("יחידה", "מערכת", "שילוב", "קבלה"));

        for (int slot = 0; slot < 4; slot++) {
            var localized = new QuestionTranslation("איזו בדיקה מבודדת מתודה?", hebrew, "בדיקת יחידה");
            var revised = new Question(first.id(), first.difficulty(), "Testing",
                    "Which test isolates a method?", english, slot, "A unit test.", localized);
            var update = new ArrayList<>(baseline);
            update.set(0, revised);
            assertTrue(repo.saveIfUnchanged(baseline, update));

            baseline = new QuestionRepository(file).loadForPlay().questions();
            assertEquals(update, baseline);
            var bank = new QuestionBank(new Random(3), baseline, new Random(11));
            var displayed = java.util.stream.Stream.generate(() -> bank.nextForPlay(first.difficulty()))
                    .limit(baseline.size()).filter(play -> play.original().id().equals(first.id()))
                    .findFirst().orElseThrow().displayed();
            assertEquals("Unit", displayed.answers(false).get(displayed.correctIndex()));
            assertEquals("יחידה", displayed.answers(true).get(displayed.correctIndex()));
            java.util.Collections.rotate(english, 1);
            java.util.Collections.rotate(hebrew, 1);
        }
    }

    @Test
    void localizedWorkbookTextPreservesLiteralEscapesAndUnicodeAcrossRepeatedSaves() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var expected = new ArrayList<>(repo.list());
        var text = new QuestionTranslation("שְׁאֵלָה <A & B> \uD83D\uDD0D",
                List.of("_x0041__x0042_", "א\r\nב", "ג\tד", "ה > ו"), "כיוון \u200FABC\u200E & XML");
        expected.set(0, expected.get(0).withHebrew(text));

        repo.saveAll(expected);
        var reopened = new QuestionRepository(repo.workbookPath());
        var loaded = reopened.list();
        assertEquals(expected, loaded);
        reopened.saveAll(loaded);

        assertEquals(expected, new QuestionRepository(repo.workbookPath()).list());
    }

    @ParameterizedTest
    @ValueSource(strings = {"_x0041_x0042_", "_x005F_x0041_"})
    void overlappingExcelEscapesRemainLiteralInQuestionText(String literal) throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var original = repo.list();
        var edited = new ArrayList<>(original);
        var first = original.get(0);
        edited.set(0, new Question(first.id(), first.difficulty(), first.category(), "Read " + literal,
                first.choices(), first.correctIndex(), first.explanation(), first.hebrew()));

        repo.saveIfUnchanged(original, edited);

        assertEquals(edited, new QuestionRepository(repo.workbookPath()).list());
    }

    @Test
    void translatedEscapeChainSurvivesResaveAndAuthenticatedRecovery() throws Exception {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var original = repo.list();
        var edited = new ArrayList<>(original);
        var translation = new QuestionTranslation("מה כתוב? \uD83D\uDD0D",
                List.of("א", "ב", "ג", "ד"), "הסבר: _x005f_x0041_x05D0_ & <XML>");
        edited.set(0, original.get(0).withHebrew(translation));
        assertTrue(repo.saveIfUnchanged(original, edited));

        var reopened = new QuestionRepository(repo.workbookPath());
        var loaded = reopened.list();
        assertEquals(edited, loaded);
        reopened.saveAll(loaded);
        assertArrayEquals(Files.readAllBytes(repo.workbookPath()), Files.readAllBytes(repo.backupPath()));
        Files.delete(repo.workbookPath());

        var restored = new QuestionRepository(repo.workbookPath()).loadForPlay();
        assertTrue(restored.recovered());
        assertEquals(edited, restored.questions());
    }
}
