package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class QuestionFileHardeningTest {
    @TempDir Path directory;

    @Test
    void protectsExistingLegacyDataWithoutAuthenticatingOrRewritingIt() throws IOException {
        var source = new QuestionRepository(directory.resolve("fixture.xlsx"));
        var questions = source.readExcel();
        Path file = directory.resolve("questions.tsv");
        byte[] legacy = (String.join("\n", LegacyQuestionFixture.rows(questions)) + "\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(file, legacy);
        widenReadAccess(file);

        var repository = new QuestionRepository(file);
        assertEquals(questions, repository.list());
        assertTrue(isOwnerOnly(file));
        assertArrayEquals(legacy, Files.readAllBytes(file));
        assertFalse(Files.exists(key(file)));
        repository.saveAll(questions);
        assertEquals(questions, repository.list());
        assertFalse(Files.exists(key(file)));
        assertTrue(isOwnerOnly(key(repository.workbookPath())));
        assertArrayEquals(legacy, Files.readAllBytes(file));
    }

    @Test
    void removingTheWholeHeaderCannotDowngradeAnAuthenticatedBank() throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        LegacyQuestionFixture.signed(file, questions);
        String stripped = legacyFrom(file);
        Files.writeString(file, stripped);

        assertEquals("Question bank authentication failed.",
                assertThrows(IOException.class, repository::list).getMessage());
        assertThrows(IOException.class, repository::loadForPlay);
        assertThrows(IOException.class, () -> repository.saveAll(questions));
        assertEquals(stripped, Files.readString(file));
    }

    @Test
    void refusesToTrustAKeyWithBroadenedPermissions() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var repository = new QuestionRepository(file);
        repository.saveAll(repository.readExcel());
        widenReadAccess(key(file));
        assertFalse(isOwnerOnly(key(file)));
        var failure = assertThrows(IOException.class, repository::list);
        assertEquals("Question bank authentication key is unavailable.", failure.getCause().getMessage());
        assertThrows(IOException.class, repository::loadForPlay);
        assertFalse(isOwnerOnly(key(file)), "Reading must not silently re-trust an exposed key");
    }

    @Test
    void checksTheSignedBankBeforePromotingAnInterruptedSaveKey() throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        LegacyQuestionFixture.signed(file, questions);
        String authenticated = Files.readString(file);
        String legacy = legacyFrom(file);
        Path pending = directory.resolve("questions.tsv.auth-key.pending");
        Files.move(key(file), pending);

        Files.writeString(file, legacy);
        assertEquals(questions, new QuestionRepository(file).list());
        assertFalse(Files.exists(key(file)), "Reading the old legacy bank must not authenticate it");

        Path corruptedFolder = Files.createDirectory(directory.resolve("second"));
        file = corruptedFolder.resolve("questions.tsv");
        Files.copy(pending, corruptedFolder.resolve("questions.tsv.auth-key.pending"));
        QuestionFileProtection.restrictToOwner(corruptedFolder.resolve("questions.tsv.auth-key.pending"));
        var reopened = new QuestionRepository(file);

        Files.writeString(file, authenticated.replaceFirst("HMAC=[0-9a-f]", "HMAC=x"));
        assertThrows(IOException.class, reopened::list);
        assertFalse(Files.exists(key(file)));

        Files.writeString(file, authenticated);
        assertEquals(questions, reopened.list());
        assertTrue(isOwnerOnly(key(reopened.workbookPath())));
        assertFalse(Files.exists(key(file)), "Migration must not promote or change the old pending key");
        assertTrue(Files.exists(corruptedFolder.resolve("questions.tsv.auth-key.pending")));
    }

    private static Path key(Path bank) {
        return bank.resolveSibling(bank.getFileName() + ".auth-key");
    }

    private static String legacyFrom(Path file) throws IOException {
        return String.join("\n", Files.readAllLines(file).stream()
                .filter(row -> row.startsWith("QUESTION\t")).toList()) + "\n";
    }

    private static void widenReadAccess(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class);
        if (posix != null) {
            posix.setPermissions(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.GROUP_READ));
            return;
        }
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        assumeTrue(acl != null, "This filesystem has no supported access-control view");
        var everyone = file.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName("Everyone");
        var entries = new ArrayList<>(acl.getAcl());
        entries.add(AclEntry.newBuilder().setPrincipal(everyone).setType(AclEntryType.ALLOW)
                .setPermissions(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES).build());
        acl.setAcl(entries);
    }

    private static boolean isOwnerOnly(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class);
        if (posix != null) {
            return posix.readAttributes().permissions()
                    .equals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        }
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        var owner = acl.getOwner();
        List<AclEntry> allowed = acl.getAcl().stream().filter(entry -> entry.type() == AclEntryType.ALLOW).toList();
        return !allowed.isEmpty() && allowed.stream().allMatch(entry -> entry.principal().equals(owner));
    }
}
