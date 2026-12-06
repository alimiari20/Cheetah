package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BilingualBankIntegrationTest {
    @TempDir Path directory;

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
}
