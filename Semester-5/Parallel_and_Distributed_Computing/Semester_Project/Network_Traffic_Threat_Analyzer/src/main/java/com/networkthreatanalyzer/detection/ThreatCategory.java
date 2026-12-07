package com.networkthreatanalyzer.detection;

/**
 * Categorizes analyzed network packets into high-level threat classes
 * for reporting and security triage.
 */
public enum ThreatCategory {
    NORMAL("Normal Traffic"),
    INSECURE_CLEARTEXT("Insecure Cleartext Service (Telnet/23)"),
    EXPOSED_REMOTE_ADMIN("Exposed Remote Admin / SMB (445/3389)"),
    POTENTIAL_C2_BACKDOOR("Flagged Destination (Port 4444 or Demo IP)"),
    OVERSIZED_ANOMALY("Packet Length Above 1500 Bytes"),
    MALFORMED_OR_SCAN("Malformed Packet or TCP SYN+FIN"),
    MULTI_VECTOR_THREAT("Multiple Rules Triggered");

    private final String label;

    ThreatCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static ThreatCategory categorize(int reasonMask, int destPort) {
        if (reasonMask == 0) {
            return NORMAL;
        }
        if (Integer.bitCount(reasonMask) > 1) {
            return MULTI_VECTOR_THREAT;
        }
        if ((reasonMask & PacketCodec.FLAG_ANOMALOUS_OR_MALFORM) != 0) {
            return MALFORMED_OR_SCAN;
        }
        if ((reasonMask & PacketCodec.FLAG_OVERSIZED) != 0) {
            return OVERSIZED_ANOMALY;
        }
        if ((reasonMask & PacketCodec.FLAG_SUSPICIOUS_IP) != 0 || destPort == 4444) {
            return POTENTIAL_C2_BACKDOOR;
        }
        if (destPort == 23) {
            return INSECURE_CLEARTEXT;
        }
        if (destPort == 445 || destPort == 3389) {
            return EXPOSED_REMOTE_ADMIN;
        }
        return MULTI_VECTOR_THREAT;
    }
}