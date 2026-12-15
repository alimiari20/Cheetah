package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QuestionFileSecurityTest {
    @TempDir Path directory;

    @Test
    void localBankAndKeyHaveOwnerOnlyAccessAndSurviveLegitimateEdits() throws Exception {
        Path file = directory.resolve("questions.xlsx");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        repository.saveAll(questions);
        Path key = directory.resolve("questions.xlsx.auth-key");
        byte[] originalKey = Files.readAllBytes(key);
        assertOwnerOnly(file);
        assertOwnerOnly(repository.backupPath());
        assertOwnerOnly(key);
        repository.saveAll(questions);
        assertArrayEquals(originalKey, Files.readAllBytes(key));
        assertEquals(questions, new QuestionRepository(file).list());
        assertOwnerOnly(file);
    }

    @Test
    void editingAnAnswerAndRecomputingThePlainChecksumFailsAuthentication() throws Exception {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        LegacyQuestionFixture.signed(file, questions);
        var original = Files.readAllLines(file);
        var row = original.get(2).split("\t", -1);
        row[3] = Integer.toString((Integer.parseInt(row[3]) + 1) % 4);
        original.set(2, String.join("\t", row));
        String body = String.join("\n", original.subList(1, original.size())) + "\n";
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(body.getBytes(StandardCharsets.UTF_8)));
        String tag = original.get(0).substring(original.get(0).indexOf(" HMAC="));
        String altered = "# SHA-256: " + hash + tag + "\n" + body;
        Files.writeString(file, altered);

        assertEquals("Question bank authentication failed.",
                assertThrows(IOException.class, () -> new QuestionRepository(file).list()).getMessage());
        assertThrows(IOException.class, repository::loadForPlay);
        assertThrows(IOException.class, () -> repository.saveAll(questions));
        assertEquals(altered, Files.readString(file));
    }

    @Test
    void strippingOnlyTheAuthenticationTagDoesNotDowngradeAnAuthenticatedBank() throws Exception {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        LegacyQuestionFixture.signed(file, repository.readExcel());
        String original = Files.readString(file);
        Files.writeString(file, original.replaceFirst(" HMAC=[0-9a-f]{64}", ""));
        assertEquals("Question bank authentication failed.",
                assertThrows(IOException.class, repository::list).getMessage());
    }

    @Test
    void anAuthenticatedBankCannotSilentlyRegenerateAMissingKey() throws Exception {
        Path file = directory.resolve("questions.xlsx");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        repository.saveAll(questions);
        byte[] original = Files.readAllBytes(file);
        Path key = directory.resolve("questions.xlsx.auth-key");
        Files.delete(key);
        assertThrows(IOException.class, repository::list);
        assertThrows(IOException.class, () -> repository.saveAll(questions));
        assertFalse(Files.exists(key));
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    private static void assertOwnerOnly(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class);
        if (posix != null) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    posix.readAttributes().permissions());
        } else {
            var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
            assertNotNull(acl);
            var allowed = acl.getAcl().stream().filter(entry -> entry.type() == AclEntryType.ALLOW).toList();
            assertFalse(allowed.isEmpty());
            var owner = acl.getOwner();
            assertTrue(allowed.stream().allMatch(entry -> entry.principal().equals(owner)),
                    "Only the bank owner should have an allow entry");
        }
    }

    @Test
    void binaryProofMatchesHmacSha256ForTheCommittedBankKey() throws Exception {
        Path bank = directory.resolve("questions.xlsx");
        byte[] payload = {0, 1, -1, 0, 127, -128};
        String proof = QuestionFileProtection.authenticate(bank, payload);
        QuestionFileProtection.commitAuthentication(bank);

        byte[] key = Files.readAllBytes(directory.resolve("questions.xlsx.auth-key"));
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"));
        byte[] expected = mac.doFinal(payload);

        assertArrayEquals(expected, HexFormat.of().parseHex(proof));
    }
}
