package vn.gastroai.be.domain.triage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * UC0038 - Lưu các câu kiểm thử bổ sung do Admin thêm vào bộ kiểm chuẩn Triage trên CMS.
 */
@Entity
@Table(name = "triage_benchmark_cases")
@Getter
@Setter
@NoArgsConstructor
public class TriageBenchmarkCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "case_code", nullable = false, unique = true, length = 40)
    private String caseCode;

    @Column(name = "query_text", nullable = false, length = 1000)
    private String queryText;

    @Column(name = "expected_emergency", nullable = false)
    private boolean expectedEmergency;

    @Column(nullable = false, length = 120)
    private String category;

    @Column(nullable = false, length = 500)
    private String notes = "";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public TriageBenchmarkCase(
            String caseCode,
            String queryText,
            boolean expectedEmergency,
            String category,
            String notes) {
        this.caseCode = caseCode;
        this.queryText = queryText;
        this.expectedEmergency = expectedEmergency;
        this.category = category;
        this.notes = notes == null ? "" : notes;
        this.createdAt = Instant.now();
    }
}

