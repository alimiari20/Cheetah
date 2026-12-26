package model;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Access controls for local saves and keyed detection of changes to saved banks. */
public final class QuestionFileProtection {
    private static final int KEY_LENGTH = 32;
    private static final int TAG_HEX_LENGTH = 64;
    private static final Set<PosixFilePermission> OWNER_RW =
            Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    private QuestionFileProtection() {}

    public static void restrictToOwner(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            posix.setPermissions(OWNER_RW);
            return;
        }
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (acl == null) throw new IOException("Cannot protect the local question bank on this file system.");
        if (heldByAdministrators(file)) giveToCurrentUser(acl, file);
        acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
    }

    public static void protectDatabase(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !ownedByCurrentUser(file))
            throw new IOException("Unsafe database owner or file type");
        if (!ownerOnly(file) || heldByAdministrators(file)) restrictToOwner(file);
        if (!ownerOnly(file)) throw new IOException("Owner-only access required for database files");
    }

    static void protectExistingBank(Path file) throws IOException {
        var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) throw new IOException("The local question bank must be a regular file.");
        try {
            if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null
                    && Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null) {
                return;
            }
            if (ownedByCurrentUser(file) && (!ownerOnly(file) || heldByAdministrators(file))) restrictToOwner(file);
        } catch (AccessDeniedException | UserPrincipalNotFoundException | UnsupportedOperationException unsupported) {
            // Keep legacy banks readable when ownership or ACL changes cannot be established safely.
        }
    }

    static String authenticate(Path bank, String content) throws IOException {
        return authenticate(bank, content.getBytes(StandardCharsets.UTF_8));
    }

    static String authenticate(Path bank, byte[] content) throws IOException {
        return HexFormat.of().formatHex(tag(loadOrCreateKey(bank), content));
    }

    /** A completed save makes the owner-protected key the no-downgrade marker. */
    static void commitAuthentication(Path bank) throws IOException {
        Path key = keyPath(bank);
        if (hasKey(bank)) return;
        try {
            Files.move(pendingKeyPath(bank), key);
        } catch (FileAlreadyExistsException competingSave) {
            readKey(key);
        } catch (NoSuchFileException pendingMoved) {
            readKey(key);
        }
    }

    static void verify(Path bank, String content, String expectedTag) throws IOException {
        verify(bank, content.getBytes(StandardCharsets.UTF_8), expectedTag);
        commitAuthentication(bank);
    }

    static void verify(Path bank, byte[] content, String expectedTag) throws IOException {
        if (expectedTag == null || expectedTag.length() != TAG_HEX_LENGTH) {
            throw new IOException("Question bank authentication failed.");
        }
        byte[] expected;
        try {
            expected = HexFormat.of().parseHex(expectedTag);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Question bank authentication failed.", invalid);
        }
        byte[] key;
        try {
            key = readEffectiveKey(bank);
        } catch (IOException unavailable) {
            throw new IOException("Question bank authentication key is unavailable.", unavailable);
        }
        if (!MessageDigest.isEqual(expected, tag(key, content))) {
            throw new IOException("Question bank authentication failed.");
        }
    }

    static boolean hasKey(Path bank) {
        return !Files.notExists(keyPath(bank), LinkOption.NOFOLLOW_LINKS);
    }

    static boolean hasKeyArtifacts(Path bank) {
        return hasKey(bank) || !Files.notExists(pendingKeyPath(bank), LinkOption.NOFOLLOW_LINKS);
    }

    private static Path keyPath(Path bank) {
        return bank.toAbsolutePath().resolveSibling(bank.getFileName() + ".auth-key");
    }

    private static Path pendingKeyPath(Path bank) {
        Path key = keyPath(bank);
        return key.resolveSibling(key.getFileName() + ".pending");
    }

    private static boolean ownedByCurrentUser(Path path) throws IOException {
        return Files.getOwner(path, LinkOption.NOFOLLOW_LINKS).equals(currentUser(path)) || heldByAdministrators(path);
    }

    private static UserPrincipal currentUser(Path path) throws IOException {
        return path.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
    }

    /**
     * Windows gives the new files of a program that runs as administrator to the Administrators group, not to the user.
     * Only an administrator can give a file to that group, so such a file is trusted, but only while this program
     * itself runs as administrator. Its own new file shows that, in every language of Windows.
     */
    private static boolean heldByAdministrators(Path path) throws IOException {
        var owner = Files.getOwner(path, LinkOption.NOFOLLOW_LINKS);
        if (owner.equals(currentUser(path))) return false;
        Path own = Files.createTempFile(path.toAbsolutePath().getParent(), "cheetah-owner-", ".tmp");
        try {
            return owner.equals(Files.getOwner(own, LinkOption.NOFOLLOW_LINKS));
        } finally {
            Files.deleteIfExists(own);
        }
    }

    /** Otherwise the player could not open the file the next time, without running the game as administrator. */
    private static void giveToCurrentUser(AclFileAttributeView acl, Path file) throws IOException {
        try {
            acl.setOwner(currentUser(file));
        } catch (AccessDeniedException refused) {
            // The group stays the owner, and only it gets access.
        }
    }

    private static boolean ownerOnly(Path path) throws IOException {
        var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) return posix.readAttributes().permissions().equals(OWNER_RW);
        var acl = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (acl == null) return false;
        var owner = acl.getOwner();
        var allowed = acl.getAcl().stream().filter(e -> e.type() == AclEntryType.ALLOW).toList();
        return !allowed.isEmpty() && allowed.stream().allMatch(e -> e.principal().equals(owner));
    }

    private static byte[] readKey(Path path) throws IOException {
        var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.size() != KEY_LENGTH
                || !ownedByCurrentUser(path) || !ownerOnly(path)) {
            throw new IOException("Invalid question bank authentication key.");
        }
        if (heldByAdministrators(path)) restrictToOwner(path);
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] key = input.readNBytes(KEY_LENGTH + 1);
            if (key.length != KEY_LENGTH) {
                Arrays.fill(key, (byte) 0);
                throw new IOException("Invalid question bank authentication key.");
            }
            return key;
        }
    }

    private static byte[] readEffectiveKey(Path bank) throws IOException {
        try {
            return readKey(keyPath(bank));
        } catch (NoSuchFileException uncommitted) {
            try {
                return readKey(pendingKeyPath(bank));
            } catch (NoSuchFileException missing) {
                // A concurrent save may have just promoted the pending key.
                return readKey(keyPath(bank));
            }
        }
    }

    private static byte[] loadOrCreateKey(Path bank) throws IOException {
        try {
            return readEffectiveKey(bank);
        } catch (NoSuchFileException missing) {
            Path pending = pendingKeyPath(bank);
            Path temporary = Files.createTempFile(pending.getParent(), "cheetah-question-key-", ".tmp");
            byte[] key = new byte[KEY_LENGTH];
            try {
                restrictToOwner(temporary);
                new SecureRandom().nextBytes(key);
                try (var output = java.nio.channels.FileChannel.open(temporary,
                        java.nio.file.StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                    var buffer = java.nio.ByteBuffer.wrap(key);
                    while (buffer.hasRemaining()) output.write(buffer);
                    output.force(true);
                }
                try {
                    Files.move(temporary, pending);
                } catch (FileAlreadyExistsException otherWriter) {
                    return readEffectiveKey(bank);
                }
                return readEffectiveKey(bank);
            } finally {
                Arrays.fill(key, (byte) 0);
                Files.deleteIfExists(temporary);
            }
        }
    }

    private static byte[] tag(byte[] key, byte[] content) throws IOException {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(content);
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot authenticate the local question bank.", failure);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }
}
