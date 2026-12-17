package vn.gastroai.be.infrastructure.persistence.postgres;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.gastroai.be.domain.chat.ChatSession;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface ChatSessionRepository extends JpaRepository<ChatSession, Long> {

    @Modifying
    @Query(value = """
        INSERT INTO chat_sessions(patient_id, title, client_conversation_id)
        VALUES (:patientId, :title, :clientId)
        ON CONFLICT (patient_id, client_conversation_id) DO NOTHING
        """, nativeQuery = true)
    void createOnce(Long patientId, String title, String clientId);

    Optional<ChatSession> findByPatientIdAndClientConversationId(Long patientId, String clientId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ChatSession s WHERE s.id = :id")
    Optional<ChatSession> findForUpdate(Long id);

    /** Danh sách phiên chat của 1 bệnh nhân, phân trang, sắp xếp mới nhất trước. */
    Page<ChatSession> findByPatientId(Long patientId, Pageable pageable);

    @Query("""
            SELECT s FROM ChatSession s
            WHERE s.patient.id = :patientId
              AND (
                LOWER(s.title) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!'
                OR EXISTS (
                  SELECT 1 FROM ChatMessage m
                  WHERE m.session = s
                    AND LOWER(m.content) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!'
                )
              )
            """)
    Page<ChatSession> searchByPatientAndContent(
            @Param("patientId") Long patientId,
            @Param("q") String q,
            Pageable pageable);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(Instant startDate, Instant endDate);
}
