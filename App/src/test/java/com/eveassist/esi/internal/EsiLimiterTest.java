package com.eveassist.esi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;

@ExtendWith(OutputCaptureExtension.class)
class EsiLimiterTest {

    private final TestClock clock = new TestClock(Instant.parse("2026-11-08T21:00:00Z"));
    private final List<Long> slept = new ArrayList<>();
    private final EsiLimiter limiter = new EsiLimiter(clock, slept::add);

    @Test
    void letsCallsThroughWhenNothingIsWrong() {
        assertThat(limiter.before("market-order")).isEmpty();
        assertThat(slept).isEmpty();
    }

    @Test
    void spreadsCallsOutWhenABucketIsNearlyEmpty() {
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 200, headers("X-Ratelimit-Limit", "12000/15m", "X-Ratelimit-Remaining", "900"));

        assertThat(limiter.before("market-order")).isEmpty();
        assertThat(slept).containsExactly(1000L);
        assertThat(limiter.before("char-wallet")).isEmpty();
        assertThat(slept).hasSize(1);
    }

    @Test
    void doesNotSlowDownWhileTheBucketIsHealthy() {
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 200, headers("X-Ratelimit-Limit", "12000/15m", "X-Ratelimit-Remaining", "11998"));

        assertThat(limiter.before("market-order")).isEmpty();
        assertThat(slept).isEmpty();
    }

    @Test
    void refusesACallInsteadOfWaitingLongAfterA429() {
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 429, headers("Retry-After", "30"));

        assertThat(limiter.before("market-order")).hasValueSatisfying(
                problem -> assertThat(problem).contains("throttling market-order"));
        assertThat(limiter.before("char-wallet")).isEmpty();
    }

    /** The headers are made up: the one 429 seen from the history route (2026-11-30) was not logged with its headers. */
    @Test
    void logsWhatCameWithA429AndHowManyCallsLedUpToIt(CapturedOutput output) {
        limiter.record("market-history", "/markets/10000002/history?type_id=31776", 200, new HttpHeaders());
        clock.advance(Duration.ofMinutes(11));
        limiter.record("market-history", "/markets/10000002/history?type_id=31776", 200, new HttpHeaders());
        clock.advance(Duration.ofMinutes(3));
        limiter.record("market-history", "/markets/10000002/history?type_id=31776", 200, new HttpHeaders());
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 200, new HttpHeaders());
        clock.advance(Duration.ofMinutes(2));

        limiter.record("market-history", "/markets/10000002/history?type_id=31776", 429, headers("Retry-After", "30", "X-ESI-Error-Limit-Remain", "97"));

        // the first answer is 16 minutes old by now, and the other group's is not counted
        assertThat(output).contains("ESI rate limited 429 for /markets/{id}/history: group market-history, Retry-After 30, "
                + "X-Ratelimit-Limit null, "
                + "X-Ratelimit-Remaining null, X-ESI-Error-Limit-Remain 97. "
                + "Answers in this group in the last 1, 5 and 15 minutes: 1, 3, 3");
    }

    @ParameterizedTest
    @CsvSource({"420, ESI rate limited", "429, ESI rate limited", "500, ESI server error", "502, ESI server error",
            "504, ESI server error"})
    void warnsOnceAboutAnAnswerTheAlarmsCount(int status, String words, CapturedOutput output) {
        limiter.record("market-order", "/markets/10000002/orders?order_type=all&page=48", status, new HttpHeaders());

        assertThat(output.getOut().lines().filter(line -> line.contains("WARN"))).singleElement().asString()
                .contains(words + " " + status + " for /markets/{id}/orders: group market-order")
                .doesNotContain("10000002", "failed");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 204, 304, 400, 401, 403, 404})
    void saysNothingAboutOtherAnswers(int status, CapturedOutput output) {
        limiter.record("market-order", "/markets/10000002/orders?order_type=all", status, new HttpHeaders());

        assertThat(output).doesNotContain("ESI rate limited", "ESI server error");
    }

    @ParameterizedTest
    @CsvSource({"/characters/95000001/assets?page=2, /characters/{id}/assets",
            "/corporations/98000001/assets/names, /corporations/{id}/assets/names",
            "/universe/structures/1026516483815, /universe/structures/{id}",
            "/contracts/public/items/123456789?page=1, /contracts/public/items/{id}",
            "/characters/95000001, /characters/{id}", "/markets/prices, /markets/prices"})
    void leavesEveryIdOutOfThePathItLogs(String uri, String logged, CapturedOutput output) {
        limiter.record("any", uri, 503, new HttpHeaders());

        assertThat(output).contains("ESI server error 503 for " + logged + ": group any");
    }

    @Test
    void saysHowManyCallsItRefusedOnceItLetsThemThroughAgain(CapturedOutput output) {
        limiter.record("market-history", "/markets/10000002/history?type_id=31776", 429, headers("Retry-After", "30"));
        limiter.before("market-history");
        limiter.before("market-history");
        assertThat(output).doesNotContain("without being sent");

        clock.advance(Duration.ofSeconds(31));
        limiter.before("market-history");
        limiter.before("market-history");

        assertThat(output.getOut().lines().filter(line -> line.contains("without being sent"))).singleElement()
                .asString().contains("group market-history are let through again: 2 were refused");
    }

    @Test
    void waitsForAShortRetryAfterAndThenCarriesOn() {
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 429, headers("Retry-After", "4"));

        assertThat(limiter.before("market-order")).isEmpty();
        assertThat(slept).containsExactly(4000L);

        clock.advance(Duration.ofSeconds(5));
        assertThat(limiter.before("market-order")).isEmpty();
        assertThat(slept).hasSize(1);
    }

    @Test
    void pausesEveryGroupWhenFewErrorsAreLeft() {
        limiter.record("market-order", "/markets/10000002/history?type_id=31776", 404, headers("X-ESI-Error-Limit-Remain", "5", "X-ESI-Error-Limit-Reset", "45"));

        assertThat(limiter.before("char-wallet")).isPresent();

        clock.advance(Duration.ofSeconds(46));
        assertThat(limiter.before("char-wallet")).isEmpty();
    }

    private static HttpHeaders headers(String... namesAndValues) {
        var headers = new HttpHeaders();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            headers.add(namesAndValues[i], namesAndValues[i + 1]);
        }
        return headers;
    }
}
