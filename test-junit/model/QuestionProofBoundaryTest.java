package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class QuestionProofBoundaryTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 63, 65, 100_000})
    void incorrectProofLengthsFailBeforeAccessingTheKey(int length) {
        var bank = home.resolve("questions.tsv");
        var failure = assertThrows(IOException.class,
                () -> QuestionFileProtection.verify(bank, "fixture", "a".repeat(length)));
        assertEquals("Question bank authentication failed.", failure.getMessage());
        assertFalse(Files.exists(home.resolve("questions.tsv.auth-key")));
    }

    @Test
    void acceptsACommittedProofAcrossReadsAndRejectsADifferentPayload() throws IOException {
        var bank = home.resolve("questions.tsv");
        String proof = QuestionFileProtection.authenticate(bank, "fixture");
        assertEquals(64, proof.length());
        QuestionFileProtection.commitAuthentication(bank);
        QuestionFileProtection.verify(bank, "fixture", proof);
        QuestionFileProtection.verify(bank, "fixture", proof);
        assertThrows(IOException.class, () -> QuestionFileProtection.verify(bank, "changed", proof));
    }

    @Test
    void rejectsANonRegularBankAndPreservesItsContents() throws IOException {
        var bank = Files.createDirectory(home.resolve("questions.tsv"));
        var marker = Files.writeString(bank.resolve("fixture.txt"), "preserve this");
        var repo = new QuestionRepository(bank);
        assertThrows(IOException.class, repo::list);
        assertThrows(IOException.class, repo::loadForPlay);
        assertThrows(IOException.class, () -> repo.saveAll(repo.readExcel()));
        assertEquals("preserve this", Files.readString(marker));
    }

    @Test
    void rejectsNonHexProofBeforeCreatingOrReadingAKey() {
        Path bank = home.resolve("questions.xlsx");
        String malformed = "0".repeat(63) + "g";

        var failure = assertThrows(IOException.class,
                () -> QuestionFileProtection.verify(bank, "fixture", malformed));

        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertFalse(QuestionFileProtection.hasKeyArtifacts(bank));
    }
}
