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
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Access controls for local saves and keyed detection of changes to saved banks. */
final class QuestionFileProtection {
    private static final int KEY_LENGTH = 32;
    private static final Set<PosixFilePermission> OWNER_RW =
            Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    private QuestionFileProtection() {}

    static void restrictToOwner(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            posix.setPermissions(OWNER_RW);
            return;
        }
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (acl == null) throw new IOException("Cannot protect the local question bank on this file system.");
        acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
    }

    static void protectExistingBank(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null
                    && Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) == null) {
                return;
            }
            if (ownedByCurrentUser(file) && !ownerOnly(file)) restrictToOwner(file);
        } catch (AccessDeniedException | UserPrincipalNotFoundException | UnsupportedOperationException unsupported) {
            // Keep legacy banks readable when ownership or ACL changes cannot be established safely.
        }
    }

    static String authenticate(Path bank, String content) throws IOException {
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
        commitAuthentication(bank);
    }

    static boolean hasKey(Path bank) {
        return !Files.notExists(keyPath(bank), LinkOption.NOFOLLOW_LINKS);
    }

    private static Path keyPath(Path bank) {
        return bank.toAbsolutePath().resolveSibling(bank.getFileName() + ".auth-key");
    }

    private static Path pendingKeyPath(Path bank) {
        Path key = keyPath(bank);
        return key.resolveSibling(key.getFileName() + ".pending");
    }

    private static boolean ownedByCurrentUser(Path path) throws IOException {
        var lookup = path.getFileSystem().getUserPrincipalLookupService();
        var current = lookup.lookupPrincipalByName(System.getProperty("user.name"));
        return Files.getOwner(path, LinkOption.NOFOLLOW_LINKS).equals(current);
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
        var attributes = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.size() != KEY_LENGTH
                || !ownedByCurrentUser(path) || !ownerOnly(path)) {
            throw new IOException("Invalid question bank authentication key.");
        }
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] key = input.readNBytes(KEY_LENGTH + 1);
            if (key.length != KEY_LENGTH) throw new IOException("Invalid question bank authentication key.");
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
            byte[] key = new byte[KEY_LENGTH];
            new SecureRandom().nextBytes(key);
            Path pending = pendingKeyPath(bank);
            Path temporary = Files.createTempFile(pending.getParent(), "cheetah-question-key-", ".tmp");
            try {
                restrictToOwner(temporary);
                Files.write(temporary, key);
                try {
                    Files.move(temporary, pending);
                } catch (FileAlreadyExistsException otherWriter) {
                    return readEffectiveKey(bank);
                }
                return readEffectiveKey(bank);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    private static byte[] tag(byte[] key, String content) throws IOException {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException failure) {
            throw new IOException("Cannot authenticate the local question bank.", failure);
        }
    }
}
