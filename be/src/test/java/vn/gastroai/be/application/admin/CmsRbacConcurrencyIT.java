package vn.gastroai.be.application.admin;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.gastroai.be.domain.admin.Admin;
import vn.gastroai.be.domain.admin.CmsRole;
import vn.gastroai.be.infrastructure.persistence.mysql.AdminRepository;

import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Opt-in: RUN_RBAC_CONCURRENCY_IT=true with a disposable MySQL database named qa_*.
 * Temporarily locks its existing admins to exercise the last-two-admin boundary,
 * restores them after each case, and never touches patient data.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_RBAC_CONCURRENCY_IT", matches = "true")
class CmsRbacConcurrencyIT {
    @Autowired private CmsRbacService service;
    @Autowired private AdminRepository admins;
    @Autowired @Qualifier("mysqlDataSource") private DataSource dataSource;

    private JdbcTemplate jdbc;
    private List<Long> originalActiveIds = List.of();
    private Long firstId;
    private Long secondId;

    enum Change { LOCK, DEMOTE, MIXED }

    @BeforeEach
    void prepareIsolatedAccounts() {
        jdbc = new JdbcTemplate(dataSource);
        String database = jdbc.queryForObject("SELECT DATABASE()", String.class);
        assertNotNull(database);
        assertTrue(database.startsWith("qa_"), "Use a disposable qa_* MySQL database for this opt-in test");
        originalActiveIds = jdbc.queryForList(
                "SELECT id FROM admins WHERE role='ADMIN' AND admin_locked_at IS NULL", Long.class);
        firstId = createAdmin();
        secondId = createAdmin();
        for (Long id : originalActiveIds) {
            jdbc.update("UPDATE admins SET admin_locked_at=CURRENT_TIMESTAMP WHERE id=?", id);
        }
    }

    @AfterEach
    void restoreAccounts() {
        if (jdbc == null) return;
        for (Long id : originalActiveIds) {
            jdbc.update("UPDATE admins SET admin_locked_at=NULL WHERE id=?", id);
        }
        if (firstId != null) admins.deleteById(firstId);
        if (secondId != null) admins.deleteById(secondId);
    }

    @ParameterizedTest
    @EnumSource(Change.class)
    void concurrentChangesCannotRemoveBothAdmins(Change change) throws Exception {
        for (int attempt = 0; attempt < 5; attempt++) {
            jdbc.update("UPDATE admins SET role='ADMIN', admin_locked_at=NULL WHERE id IN (?,?)", firstId, secondId);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var first = workers.submit(changeAfterBarrier(ready, start, firstId, secondId, change != Change.DEMOTE));
                var second = workers.submit(changeAfterBarrier(ready, start, secondId, firstId, change == Change.LOCK));
                try {
                    assertTrue(ready.await(5, TimeUnit.SECONDS));
                } finally {
                    start.countDown();
                }
                List<Boolean> successes = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
                assertEquals(1, successes.stream().filter(Boolean::booleanValue).count(), successes.toString());
            }
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM admins WHERE role='ADMIN' AND admin_locked_at IS NULL", Integer.class));
        }
    }

    private Callable<Boolean> changeAfterBarrier(CountDownLatch ready, CountDownLatch start,
                                                 Long actorId, Long targetId, boolean lock) {
        return () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start barrier timed out");
            try {
                if (lock) service.lock(targetId, actorId);
                else service.assignRole(targetId, CmsRole.OPERATIONS, actorId);
                return true;
            } catch (IllegalArgumentException rejectedLastAdminChange) {
                return false;
            }
        };
    }

    private Long createAdmin() {
        Admin admin = new Admin();
        admin.setEmail("qa-rbac-race-" + UUID.randomUUID() + "@example.test");
        admin.setFullName("QA concurrency fixture");
        admin.setPasswordHash("unused-no-login");
        admin.setRole(CmsRole.ADMIN);
        return admins.saveAndFlush(admin).getId();
    }
}
