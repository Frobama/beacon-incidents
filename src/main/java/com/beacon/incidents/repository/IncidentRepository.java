package com.beacon.incidents.repository;

import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, UUID>, JpaSpecificationExecutor<Incident> {

    @Query("select distinct i from Incident i join i.alertIds alertId where alertId = :alertId")
    Optional<Incident> findByAlertId(@Param("alertId") String alertId);

    Optional<Incident> findFirstByServiceAndStatusInAndUpdatedAtGreaterThanEqualOrderByUpdatedAtDesc(
            String service, Collection<IncidentStatus> statuses, Instant activitySince);

    @Query(value = "SELECT pg_advisory_xact_lock(:lockNamespace, hashtext(:lockKey)) IS NULL", nativeQuery = true)
    boolean acquireTransactionLock(@Param("lockNamespace") int lockNamespace, @Param("lockKey") String lockKey);
}
