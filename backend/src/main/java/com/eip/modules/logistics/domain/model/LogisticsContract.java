package com.eip.modules.logistics.domain.model;

/**
 * Constants of the logistics DTO contract (risk threshold, route sample size,
 * congestion bands).
 */
public final class LogisticsContract {

    /** A delayRiskScore at or above this value yields trackingStatus "Risk". */
    public static final int LIMITE_RISCO = 60;

    /** Minimum delivered shipments on a route for predictions/savings/best carrier. */
    public static final int MIN_AMOSTRA_ROTA = 5;

    /** Congestion: LOW below 0.5. */
    public static final double CONGESTIONAMENTO_MEDIUM_MIN = 0.5;
    /** Congestion: HIGH from 0.75 (MEDIUM is [0.5, 0.75)). */
    public static final double CONGESTIONAMENTO_HIGH_MIN = 0.75;
    /** Congestion: CRITICAL from 0.9 (HIGH is [0.75, 0.9)). */
    public static final double CONGESTIONAMENTO_CRITICAL_MIN = 0.9;

    private LogisticsContract() {
    }

    /** Congestion level derived from an occupancy/ratio value. */
    public enum CongestionLevel {
        LOW, MEDIUM, HIGH, CRITICAL;

        public static CongestionLevel fromRatio(double ratio) {
            if (ratio >= CONGESTIONAMENTO_CRITICAL_MIN) {
                return CRITICAL;
            }
            if (ratio >= CONGESTIONAMENTO_HIGH_MIN) {
                return HIGH;
            }
            if (ratio >= CONGESTIONAMENTO_MEDIUM_MIN) {
                return MEDIUM;
            }
            return LOW;
        }
    }
}
