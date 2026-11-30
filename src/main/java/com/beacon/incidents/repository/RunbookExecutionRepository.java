package com.beacon.incidents.repository;

import com.beacon.incidents.domain.RunbookExecution;
import com.beacon.incidents.domain.RunbookExecutionStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RunbookExecutionRepository extends JpaRepository<RunbookExecution, UUID> {

    boolean existsByWorkloadKeyAndStatusIn(String workloadKey, Collection<RunbookExecutionStatus> statuses);

    List<RunbookExecution> findByStatusAndRequestedAtBefore(RunbookExecutionStatus status, Instant cutoff);

    Page<RunbookExecution> findByIncidentId(UUID incidentId, Pageable pageable);

    Page<RunbookExecution> findByStatus(RunbookExecutionStatus status, Pageable pageable);

    Page<RunbookExecution> findByIncidentIdAndStatus(UUID incidentId, RunbookExecutionStatus status,
                                                     Pageable pageable);

    @Query(value = "SELECT pg_advisory_xact_lock(:lockNamespace, hashtext(:lockKey)) IS NULL", nativeQuery = true)
    boolean acquireTransactionLock(@Param("lockNamespace") int lockNamespace, @Param("lockKey") String lockKey);
}
