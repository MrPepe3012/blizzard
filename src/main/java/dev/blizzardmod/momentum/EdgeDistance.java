package dev.blizzardmod.momentum;

import java.util.function.DoublePredicate;

final class EdgeDistance {
    static final double MAX = 2;

    private static final double STEP = 0.05;
    private static final int REFINEMENTS = 10;

    private EdgeDistance() {
    }

    /** How far one can advance before losing support, or NaN if support lasts beyond MAX blocks. */
    static double measure(DoublePredicate supportedAt) {
        if (!supportedAt.test(0)) {
            return 0;
        }
        for (int i = 1; i * STEP <= MAX + 1e-9; i++) {
            if (supportedAt.test(i * STEP)) {
                continue;
            }
            double supported = (i - 1) * STEP;
            double unsupported = i * STEP;
            for (int j = 0; j < REFINEMENTS; j++) {
                double middle = (supported + unsupported) / 2;
                if (supportedAt.test(middle)) {
                    supported = middle;
                } else {
                    unsupported = middle;
                }
            }
            return supported;
        }
        return Double.NaN;
    }
}
