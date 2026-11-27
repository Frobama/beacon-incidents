-- ReportAlert busca por alert_id antes de crear nada; sin este índice la
-- comprobación de idempotencia recorre toda la tabla.
CREATE INDEX idx_incident_alerts_alert_id ON incident_alerts (alert_id);
