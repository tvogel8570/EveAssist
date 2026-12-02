package com.eveassist.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class LogContextTest {

    private static String current() {
        return MDC.get("task") + " " + MDC.get("runId");
    }

    @AfterEach
    void leaveNothingBehind() {
        MDC.clear();
    }

    @Test
    void aRunSetsItsTaskAndIdAndClearsThemWhenItEnds() {
        try (var ignored = LogContext.startRun(LogContext.Task.ORDER_BOOK)) {
            assertThat(current()).matches("order-book [0-9a-f]{8}");
        }

        assertThat(current()).isEqualTo("null null");
    }

    @Test
    void aRunThatFailsClearsTheContextToo() {
        assertThatThrownBy(() -> {
            try (var ignored = LogContext.startRun(LogContext.Task.ORDER_BOOK)) {
                throw new IllegalStateException("broken");
            }
        }).hasMessage("broken");

        assertThat(current()).isEqualTo("null null");
    }

    @Test
    void aRunInsideAnotherGivesTheOuterOneBack() {
        try (var outer = LogContext.startRun(LogContext.Task.BLUEPRINT_FETCH)) {
            var before = current();
            try (var inner = LogContext.startRun(LogContext.Task.ASSET_FETCH)) {
                assertThat(current()).startsWith("asset-fetch ");
            }
            assertThat(current()).isEqualTo(before);
        }
    }

    @Test
    void wrappedWorkCarriesTheCallersContextAndLeavesAReusedThreadClean() throws Exception {
        try (var threads = Executors.newSingleThreadExecutor()) {
            String caller;
            Callable<String> wrapped;
            Runnable failing;
            try (var ignored = LogContext.startRun(LogContext.Task.MARKET_HISTORY)) {
                caller = current();
                wrapped = LogContext.wrap(LogContextTest::current);
                failing = LogContext.wrap((Runnable) () -> {
                    throw new IllegalStateException("broken");
                });
            }

            assertThat(threads.submit(wrapped).get()).isEqualTo(caller);
            assertThat(threads.submit(failing)).failsWithin(java.time.Duration.ofSeconds(5));
            assertThat(threads.submit(LogContextTest::current).get()).isEqualTo("null null");
        }
    }

    @Test
    void workWrappedOutsideARunDoesNotKeepTheThreadsContext() throws Exception {
        var wrapped = LogContext.wrap(LogContextTest::current);

        try (var ignored = LogContext.startRun(LogContext.Task.ORDER_BOOK)) {
            var own = current();

            assertThat(wrapped.call()).isEqualTo("null null");
            assertThat(current()).isEqualTo(own);
        }
    }
}
