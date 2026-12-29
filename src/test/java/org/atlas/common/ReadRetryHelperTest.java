package org.atlas.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessResourceException;

class ReadRetryHelperTest {

    private final ReadRetryHelper helper = new ReadRetryHelper();

    @Test
    void succeedsOnFirstAttemptWithoutRetry() {
        AtomicInteger calls = new AtomicInteger();
        String result = helper.execute("op.ok", 2, 0, () -> {
            calls.incrementAndGet();
            return "data";
        });
        assertEquals("data", result);
        assertEquals(1, calls.get());
    }

    @Test
    void retriesTransientErrorUpToLimitAndSucceeds() {
        AtomicInteger calls = new AtomicInteger();
        String result = helper.execute("op.transient", 2, 0, () -> {
            if (calls.incrementAndGet() < 3) {
                throw new QueryTimeoutException("timeout");
            }
            return "recovered";
        });
        assertEquals("recovered", result);
        assertEquals(3, calls.get());
    }

    @Test
    void stopsRetryingAfterMaxRetriesAndRethrows() {
        AtomicInteger calls = new AtomicInteger();
        assertThrows(TransientDataAccessResourceException.class, () ->
                helper.execute("op.alwaysDown", 2, 0, () -> {
                    calls.incrementAndGet();
                    throw new TransientDataAccessResourceException("db unreachable");
                }));
        assertEquals(3, calls.get());
    }

    @Test
    void doesNotRetryNonTransientDataOrDomainExceptions() {
        AtomicInteger calls1 = new AtomicInteger();
        assertThrows(DataIntegrityViolationException.class, () ->
                helper.execute("op.integrity", 2, 0, () -> {
                    calls1.incrementAndGet();
                    throw new DataIntegrityViolationException("duplicate");
                }));
        assertEquals(1, calls1.get());

        AtomicInteger calls2 = new AtomicInteger();
        assertThrows(IllegalArgumentException.class, () ->
                helper.execute("op.badArg", 2, 0, () -> {
                    calls2.incrementAndGet();
                    throw new IllegalArgumentException("bad input");
                }));
        assertEquals(1, calls2.get());
    }

    @Test
    void preservesInterruptFlagWhenBackoffIsInterrupted() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(IllegalStateException.class, () ->
                    helper.execute("op.interrupted", 2, 50, () -> {
                        throw new QueryTimeoutException("timeout");
                    }));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // clear interrupt flag for test runner
        }
    }
}
