package dev.nichar.it;

/**
 * How risk and confidence combine into a score, as in facepalm-maven-plugin.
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

    GATEKEEPER {

        @Override
        public double calculate(final int risk, final int confidence) {
            return risk >= 90 ? Math.max(risk, confidence) : (risk + confidence) / 2.0;
        }
    };

    public abstract double calculate(int risk, int confidence);
}
