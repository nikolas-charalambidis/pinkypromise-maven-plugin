package dev.nichar.it;

/**
 * How risk and confidence combine into a score, as in facepalm-maven-plugin. Since 1.1.0 without GATEKEEPER (major)
 * and with ROOT_MEAN_SQUARE and WEIGHTED_QUADRATIC (minor).
 */
public enum ScoringStrategy {

    AVERAGE {

        @Override
        public double calculate(final int risk, final int confidence) {
            return (risk + confidence) / 2.0;
        }
    },

    GEOMETRIC {

        @Override
        public double calculate(final int risk, final int confidence) {
            return Math.sqrt(risk * (double) confidence);
        }
    },

    ROOT_MEAN_SQUARE {

        @Override
        public double calculate(final int risk, final int confidence) {
            return Math.sqrt((risk * risk + confidence * confidence) / 2.0);
        }
    },

    WEIGHTED_QUADRATIC {

        @Override
        public double calculate(final int risk, final int confidence) {
            return risk * risk / 100.0 * 0.8 + confidence * 0.2;
        }
    };

    public abstract double calculate(int risk, int confidence);
}
