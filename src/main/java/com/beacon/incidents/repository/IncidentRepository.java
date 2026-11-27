package com.beacon.incidents.repository;

import com.beacon.incidents.domain.Incident;
import com.beacon.incidents.domain.IncidentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, UUID>, JpaSpecificationExecutor<Incident> {

    /** Idempotencia de ReportAlert: la alerta ya está asociada a un incidente. */
    @Query("select i from Incident i join i.alertIds a where a = :alertId")
    Optional<Incident> findByAlertId(@Param("alertId") String alertId);

    /** Candidato para correlacionar: incidente abierto del servicio con actividad reciente. */
    @Query("""
            select i from Incident i
            where i.service = :service
              and i.status in :statuses
              and i.updatedAt >= :since
            order by i.updatedAt desc
            """)
    List<Incident> findOpenByService(@Param("service") String service,
                                     @Param("statuses") Collection<IncidentStatus> statuses,
                                     @Param("since") Instant since,
                                     Pageable pageable);
}
