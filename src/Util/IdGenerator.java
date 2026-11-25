package Util;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe ID generator: INC-0001, INC-0002, ...
 *
 * AtomicInteger.incrementAndGet() is a single atomic step, so two threads can never
 * receive the same number, even without synchronized.
 */
public final class IdGenerator {
    private final String prefix;
    private final AtomicInteger counter = new AtomicInteger(0);

    public IdGenerator(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("ID prefix cannot be blank");
        }
        this.prefix = prefix.trim().toUpperCase();
    }

    public String nextId() {
        return String.format("%s-%04d", prefix, counter.incrementAndGet());
    }

    /**
     * Called for every ID loaded from CSV, so new IDs continue after the highest existing one.
     * IDs in a different format are ignored.
     */
    public void registerExisting(String id) {
        if (id == null || !id.trim().toUpperCase().startsWith(prefix + "-")) {
            return;
        }
        try {
            int number = Integer.parseInt(id.trim().substring(prefix.length() + 1));
            counter.accumulateAndGet(number, Math::max); // atomic "set to max(current, number)"
        }
        catch (NumberFormatException e) {
            // Not a number after the prefix, so it can't clash with generated IDs.
        }
    }
}