package security;

import database.*;
import model.QuestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class SecurityProjectionTest {
    @TempDir Path dir;

    private String value(String query) throws Exception {
        var db=DatabaseManager.forFile(dir.resolve("admin.credentials"));
        return db.transaction(c -> {
            try (var s=c.createStatement();var rows=s.executeQuery(query)) {
                assertTrue(rows.next());
                return rows.getString(1);
            }
        });
    }

    private void drain() throws Exception {
        var done=new CountDownLatch(1);
        ProfileSync.submit(done::countDown);
        assertTrue(done.await(15,TimeUnit.SECONDS));
    }

    @Test void staleSnapshotCannotRollbackCodeLockoutEmailOrAudit() throws Exception {
        var auth=new AdminAuthService(new AdminCredentialRepository(dir));
        auth.provision("long test password".toCharArray(),"first test code 111".toCharArray());
        var email=new AdminEmailRepository(dir);
        email.saveFirstEmail("first@example.com");
        var log=new SecurityEventRepository(dir.resolve("admin-audit.tsv"));
        var event=new AdminAudit.Event(Instant.now(),AdminAudit.Type.LOGIN_CHECK,AdminAudit.Method.CODE,false);
        log.append(event);
        DatabaseManager.start(dir);
        var bank=new QuestionRepository(dir.resolve("questions.xlsx"));
        bank.list();
        var db=DatabaseManager.forFile(bank.workbookPath());
        assertEquals("2",value("SELECT count(*) FROM authentication_verifiers WHERE length(protected_record)=48"));
        String query="SELECT hex(protected_record) FROM authentication_verifiers WHERE purpose='CODE'";
        String prior=value(query);
        DatabaseBackup.rotate(db);
        auth.replaceCode(auth.codeVersion(),"second test code 222".toCharArray());
        email.updateEmail("latest@example.com");
        var lock=new AdminLockoutRepository(dir.resolve("admin.lockout"));
        long deadline=System.currentTimeMillis()+120000;
        lock.save(0,deadline);
        new AdminLockoutRepository(dir.resolve("admin.code.lockout")).save(3,0);
        log.append(event);
        drain();
        var latest=value(query);
        assertNotEquals(prior,latest);
        Files.delete(dir.resolve("cheetah.db"));
        DatabaseManager.start(dir);
        assertEquals(latest,value(query));
        assertEquals("latest@example.com",value("SELECT email FROM administrators"));
        assertEquals("2",value("SELECT count(*) FROM security_events"));
        assertEquals("3",value("SELECT code_failures FROM administrator_lockouts"));
        assertEquals(Long.toString(deadline),value("SELECT until_time FROM administrator_lockouts"));
        assertThrows(java.io.IOException.class,()->auth.verify(AdminAuthService.Factor.PASSWORD,"long test password".toCharArray()));
        assertFalse(auth.verify(AdminAuthService.Factor.CODE,"first test code 111".toCharArray()));
        assertTrue(auth.verify(AdminAuthService.Factor.CODE,"second test code 222".toCharArray()));
        drain();
        assertEquals("0",value("SELECT code_failures FROM administrator_lockouts"));
        assertEquals(deadline,lock.load().lockedUntil());
    }
}
