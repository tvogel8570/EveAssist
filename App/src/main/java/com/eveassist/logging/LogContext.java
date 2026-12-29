package com.eveassist.logging;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.slf4j.MDC;

/**
 * What every log line of a thread says about the work it belongs to, kept in the MDC. This is the only class that writes
 * it. The MDC belongs to one thread: work handed to another thread carries it only through {@code wrap}. See
 * documentation/architecture/logging.md, which also says what the privacy statement allows here.
 */
public final class LogContext {

    /** The key of the task's name, as the log pattern in application.yaml reads it. */
    public static final String TASK = "task";
    /** The key of the random id that the lines of one run share. */
    public static final String RUN_ID = "runId";

    /** The work that runs in the background. */
    public enum Task {
        CONTRACT_LOADER("contract-loader"),
        MARKET_HISTORY("market-history"),
        ORDER_BOOK("order-book"),
        ASSET_FETCH("asset-fetch"),
        BLUEPRINT_FETCH("blueprint-fetch"),
        MARKET_ORDER_FETCH("market-order-fetch"),
        CORPORATION_FETCH("corporation-fetch"),
        WATCH_POLL("watch-poll"),
        WATCH_SEND("watch-send"),
        COLONY_POLL("colony-poll");

        private final String label;

        Task(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** A context in force on this thread. Closing it brings back what the thread had before. */
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    private LogContext() {
    }

    /** Starts a run of a task on this thread, with a new run id, until the scope is closed. */
    public static Scope startRun(Task task) {
        var before = MDC.getCopyOfContextMap();
        MDC.put(TASK, task.label());
        MDC.put(RUN_ID, UUID.randomUUID().toString().substring(0, 8));
        return () -> restore(before);
    }

    /** The work with this thread's context, for another thread to run. */
    public static Runnable wrap(Runnable work) {
        var context = MDC.getCopyOfContextMap();
        return () -> {
            try (var ignored = use(context)) {
                work.run();
            }
        };
    }

    /** As {@link #wrap(Runnable)}, for work that returns something. */
    public static <T> Callable<T> wrap(Callable<T> work) {
        var context = MDC.getCopyOfContextMap();
        return () -> {
            try (var ignored = use(context)) {
                return work.call();
            }
        };
    }

    private static Scope use(Map<String, String> context) {
        var before = MDC.getCopyOfContextMap();
        restore(context);
        return () -> restore(before);
    }

    private static void restore(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
