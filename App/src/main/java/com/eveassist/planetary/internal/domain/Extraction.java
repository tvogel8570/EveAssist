package com.eveassist.planetary.internal.domain;

/**
 * What an extractor program gives, by the formula in ESI's developer documentation ({@code pi-extraction}). Every cycle
 * is rounded down before the cycles are added up: that is what matches the client's own figure.
 */
public final class Extraction {

    private static final double DECAY = 0.012;
    private static final double NOISE = 0.8;

    private Extraction() {
    }

    public static long total(int quantityPerCycle, int cycleSeconds, long cycles) {
        double barWidth = cycleSeconds / 900.0;
        double phase = Math.pow(quantityPerCycle, 0.7);
        long total = 0;
        for (long cycle = 0; cycle < cycles; cycle++) {
            double t = (cycle + 0.5) * barWidth;
            double decayed = quantityPerCycle / (1 + t * DECAY);
            double wave = Math.max(
                    (Math.cos(phase + t / 12) + Math.cos(phase / 2 + t * 0.2) + Math.cos(t * 0.5)) / 3, 0);
            total += (long) Math.floor(barWidth * decayed * (1 + NOISE * wave));
        }
        return total;
    }
}
