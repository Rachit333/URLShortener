package com.spidlily.urlshortener.circuitbreaker;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class RedisCircuitBreaker {

    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    private static final int FAILURE_THRESHOLD = 5;
    private static final int SUCCESS_THRESHOLD = 2;
    private static final long OPEN_DURATION_SECONDS = 30;

    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger failureCount = new AtomicInteger(0);
    private final AtomicInteger successCount = new AtomicInteger(0);
    private volatile Instant openedAt = null;

    public boolean isCallPermitted() {
        State current = state.get();

        if (current == State.CLOSED) {
            return true;
        }

        if (current == State.OPEN) {
            if (Instant.now().isAfter(openedAt.plusSeconds(OPEN_DURATION_SECONDS))) {
                state.compareAndSet(State.OPEN, State.HALF_OPEN);
                successCount.set(0);
                return true;
            }
            return false;
        }
        return true;
    }

    public void recordSuccess() {
        State current = state.get();

        if (current == State.HALF_OPEN) {
            int successes = successCount.incrementAndGet();
            if (successes >= SUCCESS_THRESHOLD) {
                state.set(State.CLOSED);
                failureCount.set(0);
                successCount.set(0);
            }
        } else {
            failureCount.set(0);
        }
    }

    public void recordFailure() {
        State current = state.get();

        if (current == State.HALF_OPEN) {
            openedAt = Instant.now();
            state.set(State.OPEN);
            successCount.set(0);
            return;
        }

        int failures = failureCount.incrementAndGet();
        if (failures >= FAILURE_THRESHOLD) {
            openedAt = Instant.now();
            state.set(State.OPEN);
            failureCount.set(0);
        }
    }

    public State getState() {
        return state.get();
    }
}