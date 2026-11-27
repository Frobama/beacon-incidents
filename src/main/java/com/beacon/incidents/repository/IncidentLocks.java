package com.beacon.incidents.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

/**
 * Lock transaccional por servicio. Serializa la correlación de alertas para que
 * dos alertas simultáneas del mismo servicio no abran dos incidentes.
 * Se libera solo al terminar la transacción.
 */
@Repository
public class IncidentLocks {

    @PersistenceContext
    private EntityManager entityManager;

    public void lockService(String service) {
        // hashtext devuelve int4; pg_advisory_xact_lock exige bigint.
        // getSingleResult() descarta el valor void que devuelve la función.
        entityManager.createNativeQuery("select pg_advisory_xact_lock(hashtext(?1)::bigint)")
                .setParameter(1, service)
                .getSingleResult();
    }
}
