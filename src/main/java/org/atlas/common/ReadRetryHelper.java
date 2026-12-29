package org.atlas.common;

import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;

/**
 * Bounded retry helper strictly for safe, read-only database operations.
 * Never use for writes (signup, profile save, assessment save, tracker updates).
 */
@Component
public class ReadRetryHelper {

    private static final Logger log = LoggerFactory.getLogger(ReadRetryHelper.class);

    public static final int MAX_RETRIES = 2;
    private static final long INITIAL_BACKOFF_MS = 50L;

    public <T> T execute(String operationName, Supplier<T> readOperation) {
        return execute(operationName, MAX_RETRIES, INITIAL_BACKOFF_MS, readOperation);
    }

    <T> T execute(String operationName, int maxRetries, long initialBackoffMs, Supplier<T> readOperation) {
        int attempt = 0;
        while (true) {
            try {
                return readOperation.get();
            } catch (TransientDataAccessException ex) {
                if (attempt >= maxRetries) {
                    log.warn("Read operation '{}' failed after {} attempt(s) ({})",
                            operationName, attempt + 1, ex.getClass().getSimpleName());
                    throw ex;
                }
                attempt++;
                log.warn("Transient failure on read '{}' (attempt {}/{}, {}), retrying",
                        operationName, attempt, maxRetries + 1, ex.getClass().getSimpleName());
                sleepQuietly(initialBackoffMs * attempt);
            }
        }
    }

    private void sleepQuietly(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Read retry interrupted.", ie);
        }
    }
}
