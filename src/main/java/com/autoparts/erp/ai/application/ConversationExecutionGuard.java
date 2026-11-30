package com.autoparts.erp.ai.application;

import com.autoparts.erp.ai.exception.AiExecutionInProgressException;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Process-local concurrency guard using fixed lock striping.
 *
 * This prevents concurrent execution for the same conversation inside one JVM.
 * It is deliberately bounded, but hash collisions can also serialize unrelated
 * conversations. In a multi-instance deployment, use a database lease/advisory
 * lock or a distributed lock with ownership and expiry semantics.
 */
@Component
public class ConversationExecutionGuard {

    private static final int STRIPE_COUNT = 256;

    private final ReentrantLock[] stripes = new ReentrantLock[STRIPE_COUNT];

    public ConversationExecutionGuard() {
        for (int index = 0; index < stripes.length; index++) {
            stripes[index] = new ReentrantLock(true);
        }
    }

    public Lease acquire(UUID conversationId) {
        Objects.requireNonNull(conversationId, "conversationId");

        ReentrantLock lock = stripes[Math.floorMod(
                conversationId.hashCode(),
                stripes.length
        )];

        if (!lock.tryLock()) {
            throw new AiExecutionInProgressException(
                    "A request is already running for this conversation."
            );
        }

        return new Lease(lock, Thread.currentThread());
    }

    public static final class Lease implements AutoCloseable {

        private final ReentrantLock lock;
        private final Thread owner;
        private boolean closed;

        private Lease(ReentrantLock lock, Thread owner) {
            this.lock = lock;
            this.owner = owner;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException(
                        "Conversation execution lease must be closed by its acquiring thread"
                );
            }
            closed = true;
            lock.unlock();
        }
    }
}
