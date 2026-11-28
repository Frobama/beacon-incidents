# beacon-incidents

Servicio de **incidentes** de Beacon. Es la fuente de verdad del ciclo de vida: `triggered → acknowledged → mitigating → resolved → postmortem`.

| | |
|---|---|
| Lenguaje | Java 21 (Spring Boot) |
| Base de datos | PostgreSQL |
| Expone | gRPC (`IncidentService`) |
| Publica (NATS) | `incident.opened`, `incident.acknowledged`, `incident.resolved`, `incident.severity_changed`, `incident.alert_attached` |
| Escucha (NATS) | `escalation.triggered`, `notification.sent` |

## Contratos

```bash
make proto
```

Genera en `gen/java` (no versionado). Detalle de subjects en [`beacon-contracts/docs/nats-subjects.md`](https://github.com/Frobama/beacon-contracts/blob/main/docs/nats-subjects.md).

## Entorno local

Base de datos y NATS corren desde [`beacon-infra`](https://github.com/Frobama/beacon-infra) (`make up`):

```text
postgres://beacon:beacon@localhost:5434/incidents
nats://localhost:4222
```

## Cómo ejecutar

```bash
make proto    # genera los stubs en gen/java
make test     # tests unitarios
make run      # requiere PostgreSQL: en beacon-infra, make up
```

Puertos: HTTP `8080` (Actuator) y gRPC `9090`.
Probes: `/actuator/health/liveness` y `/actuator/health/readiness`.

Probar con grpcurl (el servidor expone reflection):

```bash
grpcurl -plaintext localhost:9090 list
grpcurl -plaintext -d '{"title":"DB caída","service":"checkout","severity":"SEVERITY_HIGH"}' \
  localhost:9090 beacon.incidents.v1.IncidentService/CreateIncident
```

## Variables de entorno

| Variable | Por defecto |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5434/incidents` |
| `DB_USER` / `DB_PASSWORD` | `beacon` / `beacon` |
| `GRPC_PORT` | `9090` |
| `GRPC_SHUTDOWN_TIMEOUT` | `30s` |
| `NATS_URL` | `nats://localhost:4222` |
| `CORRELATION_WINDOW` | `PT30M` |

## Reporte de alertas

`ReportAlert` asocia cada `alert_id` de forma idempotente. El servicio reutiliza un
incidente activo del mismo servicio con actividad dentro de la ventana de correlación;
si no existe, abre uno nuevo. La ventana predeterminada es de 30 minutos.

```bash
grpcurl -plaintext -d '{"alertId":"alert-123","title":"DB caída","service":"checkout","severity":"SEVERITY_HIGH"}' \
  localhost:9090 beacon.incidents.v1.IncidentService/ReportAlert
```

## Salud y cierre ordenado

Liveness solo indica que el proceso está activo. Readiness también comprueba PostgreSQL,
por lo que el pod no recibe tráfico antes de que la base esté disponible. HTTP se cierra
de forma gradual; gRPC espera hasta `GRPC_SHUTDOWN_TIMEOUT` (30 segundos por defecto)
para terminar las llamadas en curso y cancela las restantes al vencer el plazo.

La conexión a NATS se establece en segundo plano y se reintenta cada 5 segundos si el
servidor no está disponible al arrancar. Esto no bloquea el inicio ni la readiness, que
depende de PostgreSQL. Los eventos se publican después del commit; si falla una
publicación, el incidente no se revierte.

## Cobertura e imagen

`mvn verify` genera el reporte JaCoCo en `target/site/jacoco/` y falla si la cobertura
de líneas baja del 60% (se excluyen los contratos Protobuf generados). CI publica el
reporte como artefacto. La imagen final usa Java 21, corre como usuario no root y ajusta
el heap al límite de memoria del contenedor.
