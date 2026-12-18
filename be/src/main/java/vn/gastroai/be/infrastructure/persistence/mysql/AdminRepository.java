package vn.gastroai.be.infrastructure.persistence.mysql;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import vn.gastroai.be.domain.admin.Admin;
import vn.gastroai.be.domain.admin.CmsRole;

import java.util.List;
import java.util.Optional;

/** Dùng bởi CmsAuthService để tra cứu Admin theo email khi đăng nhập CMS. */
public interface AdminRepository extends JpaRepository<Admin, Long> {

    Optional<Admin> findByEmail(String email);

    /**
     * Lock the shared set before locking a target account. A locking read sees the latest
     * committed roles/locks even under MySQL REPEATABLE READ; a separate COUNT snapshot
     * could let concurrent changes both remove the last remaining administrators.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Admin a where a.role = :role and a.adminLockedAt is null order by a.id")
    List<Admin> findActiveAdminsForUpdate(@Param("role") CmsRole role);

    /** Danh sach id moi Admin - dung de danh dau da doc thong bao broadcast cho tung nguoi. */
    @Query("select a.id from Admin a")
    List<Long> findAllIds();

    @Query("""
            select a from Admin a
            where lower(a.email) like lower(concat('%', :email, '%')) escape '!'
               or lower(coalesce(a.fullName, '')) like lower(concat('%', :fullName, '%')) escape '!'
            """)
    Page<Admin> findByEmailContainingIgnoreCaseOrFullNameContainingIgnoreCase(
            @Param("email") String email, @Param("fullName") String fullName, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Admin a where a.id = :id")
    Optional<Admin> findByIdForUpdate(@Param("id") Long id);

    /**
     * Giống findByEmail nhưng khoá row (SELECT ... FOR UPDATE) - dùng riêng cho
     * CmsAuthService.login() để 2 request đăng nhập sai cùng lúc của cùng 1 tài khoản
     * không bị race condition khi cùng đọc/tăng failedLoginAttempts, giống hệt cách
     * PatientRepository.findByEmailForUpdate() đã làm.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Admin a where a.email = :email")
    Optional<Admin> findByEmailForUpdate(@Param("email") String email);
}
