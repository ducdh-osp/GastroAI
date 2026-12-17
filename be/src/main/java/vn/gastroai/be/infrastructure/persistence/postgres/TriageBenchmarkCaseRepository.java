package vn.gastroai.be.infrastructure.persistence.postgres;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.gastroai.be.domain.triage.TriageBenchmarkCase;

import java.util.List;
import java.util.Optional;

public interface TriageBenchmarkCaseRepository extends JpaRepository<TriageBenchmarkCase, Long> {
    List<TriageBenchmarkCase> findAllByOrderByIdAsc();

    Optional<TriageBenchmarkCase> findByCaseCodeIgnoreCase(String caseCode);

    boolean existsByCaseCodeIgnoreCase(String caseCode);
}

