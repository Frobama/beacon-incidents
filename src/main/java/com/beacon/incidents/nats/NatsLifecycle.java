package com.beacon.incidents.nats;

import io.nats.client.Connection;
import io.nats.client.Nats;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Conexión NATS compartida. Arranca antes que el consumidor (fase 0) y no
 * impide arrancar la aplicación si NATS está caído: los incidentes manuales
 * deben seguir funcionando.
 */
@Component
public class NatsLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(NatsLifecycle.class);

    private final String url;
    private volatile Connection connection;
    private volatile boolean running;

    public NatsLifecycle(@Value("${beacon.nats.url:nats://localhost:4222}") String url) {
        this.url = url;
    }

    @Override
    public void start() {
        try {
            connection = Nats.connect(url);
            running = true;
            log.info("conectado a NATS en {}", url);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("no se pudo conectar a NATS en {}: {}", url, e.toString());
        }
    }

    @Override
    public void stop() {
        Connection current = connection;
        connection = null;
        running = false;
        if (current != null) {
            try {
                current.close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return 0;
    }

    public Connection connection() {
        return connection;
    }
}
