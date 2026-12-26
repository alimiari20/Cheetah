package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import storage.HeldFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The saved files belong to the player and to nobody else, also when the game runs as administrator.
 * Windows then gives new files to the Administrators group. The Windows computer of GitHub works like that.
 */
class FileOwnerTest {
    @TempDir Path folder;

    @Test
    void aNewDatabaseBelongsToThePlayer() throws Exception {
        Path file = Files.createFile(folder.resolve("cheetah.db"));
        QuestionFileProtection.protectDatabase(file);
        assertBelongsToThePlayer(file);
        QuestionFileProtection.protectDatabase(file);
        assertBelongsToThePlayer(file);
    }

    @Test
    void theSavedQuestionsAndTheirKeyBelongToThePlayer() throws Exception {
        var bank = new QuestionRepository(folder.resolve("questions.xlsx"));
        bank.saveAll(bank.list());
        assertBelongsToThePlayer(bank.workbookPath());
        assertBelongsToThePlayer(bank.backupPath());
        assertBelongsToThePlayer(folder.resolve("questions.xlsx.auth-key"));
    }

    @Test
    void aKeyThatOnlyItsOwnerMayReadIsGivenBackToThePlayer() throws Exception {
        var bank = new QuestionRepository(folder.resolve("questions.xlsx"));
        var questions = bank.list();
        bank.saveAll(questions);
        Path key = folder.resolve("questions.xlsx.auth-key");
        byte[] secret = Files.readAllBytes(key);
        Files.delete(key);
        Files.write(key, secret);
        onlyForItsOwner(key);
        assertEquals(questions, bank.list());
        assertBelongsToThePlayer(key);
    }

    @Test
    void aDatabaseOfAnotherUserIsRefused() throws Exception {
        Path file = Files.createFile(folder.resolve("cheetah.db"));
        assumeTrue(HeldFile.giveToAnotherUser(file), "Only an administrator can give a file away");
        assertEquals("Unsafe database owner or file type",
                assertThrows(IOException.class, () -> QuestionFileProtection.protectDatabase(file)).getMessage());
    }

    @Test
    void aKeyOfAnotherUserIsRefused() throws Exception {
        var bank = new QuestionRepository(folder.resolve("questions.xlsx"));
        bank.saveAll(bank.list());
        assumeTrue(HeldFile.giveToAnotherUser(folder.resolve("questions.xlsx.auth-key")),
                "Only an administrator can give a file away");
        assertThrows(IOException.class, bank::list);
    }

    private static void onlyForItsOwner(Path file) throws IOException {
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl == null) Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        else acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
    }

    private static void assertBelongsToThePlayer(Path file) throws IOException {
        var player = file.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        assertEquals(player, Files.getOwner(file), file.getFileName().toString());
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl == null) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
            return;
        }
        for (var entry : acl.getAcl())
            if (entry.type() == AclEntryType.ALLOW) assertEquals(player, entry.principal(), file.getFileName().toString());
    }
}
