package com.eveassist.esi.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongConsumer;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;

/**
 * Keeps EveAssist inside ESI's limits (see ESI's rate-limiting and best-practices pages): a bucket per rate-limit
 * group that is slowed down well before it is empty and blocked after a 429, and the error limit that pauses every call
 * when few errors are left.
 */
class EsiLimiter {

    private static final Logger log = LoggerFactory.getLogger(EsiLimiter.class);
    /** A call that would have to wait longer than this fails instead, so a page never hangs on a throttled ESI. */
    static final Duration LONGEST_WAIT = Duration.ofSeconds(10);
    /** Below this share of a bucket, calls are spread out. A first guess, to be tuned against real responses. */
    private static final double SLOW_DOWN_BELOW = 0.10;
    private static final Duration SLOW_DOWN_PAUSE = Duration.ofSeconds(1);
    private static final int ERROR_LIMIT_FLOOR = 20;
    private static final Pattern ID_SEGMENT = Pattern.compile("/\\d+(?=/|$)");

    private final Clock clock;
    private final LongConsumer sleeper;
    private final Map<String, Instant> blockedUntil = new ConcurrentHashMap<>();
    private final Map<String, Boolean> nearlyEmpty = new ConcurrentHashMap<>();
    /** When each answer of the last 15 minutes came, by group, to say after a 429 how many calls led up to it. */
    private final Map<String, ArrayDeque<Instant>> answered = new ConcurrentHashMap<>();
    /** Calls refused, by group, since the last one that was let through. */
    private final Map<String, Integer> refused = new ConcurrentHashMap<>();
    private volatile Instant errorLimitPausedUntil = Instant.MIN;

    EsiLimiter(Clock clock, LongConsumer sleeper) {
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /** Waits when the group or the error limit asks for it. Returns why the call must not be made, if it must not. */
    Optional<String> before(String group) {
        var now = clock.instant();
        var until = blockedUntil.getOrDefault(group, Instant.MIN);
        if (errorLimitPausedUntil.isAfter(until)) {
            until = errorLimitPausedUntil;
        }
        var wait = until.isAfter(now) ? Duration.between(now, until) : Duration.ZERO;
        if (wait.compareTo(LONGEST_WAIT) > 0) {
            refused.merge(group, 1, Integer::sum);
            return Optional.of("ESI is throttling " + group + " for another " + wait.toSeconds() + " s");
        }
        var unsent = refused.remove(group);
        if (unsent != null) {
            log.info("ESI calls in group {} are let through again: {} were refused here without being sent", group, unsent);
        }
        if (wait.isZero() && nearlyEmpty.getOrDefault(group, false)) {
            wait = SLOW_DOWN_PAUSE;
        }
        if (!wait.isZero()) {
            sleeper.accept(wait.toMillis());
        }
        return Optional.empty();
    }

    /**
     * Takes note of an answer. A 420, a 429 or a server error is logged as a warning, which the prod alarms count by the
     * words "ESI rate limited" and "ESI server error" (see {@code Infrastructure/prod/alarms.sh}).
     *
     * @param uri what was asked for; only its path is logged, with every id left out
     */
    void record(String group, String uri, int status, HttpHeaders headers) {
        var now = clock.instant();
        var answers = answered.computeIfAbsent(group, name -> new ArrayDeque<>());
        synchronized (answers) {
            answers.addLast(now);
            while (answers.getFirst().isBefore(now.minus(Duration.ofMinutes(15)))) {
                answers.removeFirst();
            }
        }
        var limit = headers.getFirst("X-Ratelimit-Limit");
        var remaining = headers.getFirst("X-Ratelimit-Remaining");
        if (limit != null && remaining != null) {
            nearlyEmpty.put(group, remainingShare(limit, remaining) < SLOW_DOWN_BELOW);
        }
        if (status == 429) {
            var retryAfter = number(headers.getFirst("Retry-After"), 60);
            blockedUntil.put(group, now.plusSeconds(retryAfter));
        }
        if (status == 420 || status == 429) {
            logRateLimited(status, template(uri), group, headers, answers, now);
        } else if (status >= 500) {
            log.warn("ESI server error {} for {}: group {}", status, template(uri), group);
        }
        var errorsLeft = headers.getFirst("X-ESI-Error-Limit-Remain");
        if (errorsLeft != null && number(errorsLeft, Long.MAX_VALUE) < ERROR_LIMIT_FLOOR) {
            errorLimitPausedUntil = now.plusSeconds(number(headers.getFirst("X-ESI-Error-Limit-Reset"), 60));
        }
    }

    /** The path without its query, with {@code {id}} for each number, such as {@code /characters/{id}/assets}. */
    private static String template(String uri) {
        var query = uri.indexOf('?');
        return ID_SEGMENT.matcher(query < 0 ? uri : uri.substring(0, query)).replaceAll("/{id}");
    }

    /** What ESI sent with a 420 or 429 and how busy the group was before it. Group names are fixed ones, with no ids. */
    private static void logRateLimited(int status, String path, String group, HttpHeaders headers,
                                       ArrayDeque<Instant> answers, Instant now) {
        long one;
        long five;
        long fifteen;
        synchronized (answers) {
            one = since(answers, now.minus(Duration.ofMinutes(1)));
            five = since(answers, now.minus(Duration.ofMinutes(5)));
            fifteen = answers.size();
        }
        log.warn("ESI rate limited {} for {}: group {}, Retry-After {}, X-Ratelimit-Limit {}, X-Ratelimit-Remaining {}, "
                        + "X-ESI-Error-Limit-Remain {}. Answers in this group in the last 1, 5 and 15 minutes: {}, {}, {}",
                status, path, group, headers.getFirst("Retry-After"), headers.getFirst("X-Ratelimit-Limit"),
                headers.getFirst("X-Ratelimit-Remaining"), headers.getFirst("X-ESI-Error-Limit-Remain"),
                one, five, fifteen);
    }

    private static long since(ArrayDeque<Instant> answers, Instant from) {
        return answers.stream().filter(at -> !at.isBefore(from)).count();
    }

    private static double remainingShare(String limit, String remaining) {
        var total = number(limit.split("/")[0], 0);
        return total == 0 ? 1.0 : (double) number(remaining, total) / total;
    }

    private static long number(String text, long fallback) {
        try {
            return Long.parseLong(text.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
