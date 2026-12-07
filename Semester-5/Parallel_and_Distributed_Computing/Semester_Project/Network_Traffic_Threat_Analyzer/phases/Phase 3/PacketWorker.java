import java.util.ArrayList;
import java.util.List;

/**
 * Worker task that processes a slice of PacketRecord objects concurrently.
 * Implements Runnable so packet-analysis logic stays separate from Thread management.
 */
public class PacketWorker implements Runnable {

    private final List<PacketRecord> assignedPackets;
    private final SharedResultCollector resultCollector;
    private final boolean verboseLogging;

    public PacketWorker(
            List<PacketRecord> assignedPackets,
            SharedResultCollector resultCollector,
            boolean verboseLogging) {
        this.assignedPackets = assignedPackets;
        this.resultCollector = resultCollector;
        this.verboseLogging = verboseLogging;
    }

    @Override
    public void run() {
        // Identify the active thread name (e.g., Worker-1, Worker-2, etc.)
        String workerName = Thread.currentThread().getName();

        if (verboseLogging) {
            System.out.println("[" + workerName + "] Started processing "
                    + assignedPackets.size() + " packet(s).");
        }

        // Analyze each assigned packet independently (no locks held during analysis)
        for (PacketRecord packet : assignedPackets) {
            AnalysisResult result = analyzePacket(packet, workerName);

            if (verboseLogging) {
                System.out.println("[" + workerName + "] Processed Packet #"
                        + packet.getPacketId() + " -> "
                        + (result.isSuspicious()
                                ? "SUSPICIOUS (" + result.getReason() + ")"
                                : "NORMAL"));
            }

            // Safely store the result in the shared synchronized collector
            resultCollector.recordResult(result);
        }

        if (verboseLogging) {
            System.out.println("[" + workerName + "] Finished processing.");
        }
    }

    /**
     * Applies simple educational threat-detection rules to one packet record.
     * Note: These are demonstration rules for academic purposes, not a production IDS.
     */
    public static AnalysisResult analyzePacket(PacketRecord packet, String workerName) {
        List<String> reasons = new ArrayList<>();

        int destPort = packet.getDestinationPort();
        if (destPort == 23 || destPort == 445 || destPort == 3389 || destPort == 4444) {
            reasons.add("Abused destination port (" + destPort + ")");
        }

        if (packet.getPacketSizeBytes() > 1500) {
            reasons.add("Unusually large packet size (" + packet.getPacketSizeBytes() + " bytes)");
        }

        if ("203.0.113.66".equals(packet.getDestinationIp())) {
            reasons.add("Flagged suspicious destination IP (" + packet.getDestinationIp() + ")");
        }

        if ("TELNET".equalsIgnoreCase(packet.getProtocol())) {
            reasons.add("Insecure protocol (TELNET)");
        }

        boolean isSuspicious = !reasons.isEmpty();
        String summaryReason = isSuspicious ? String.join("; ", reasons) : "Normal traffic";

        return new AnalysisResult(packet, workerName, isSuspicious, summaryReason);
    }

    /**
     * Holds the analysis outcome for a single packet record.
     */
    public static class AnalysisResult {
        private final PacketRecord packet;
        private final String workerName;
        private final boolean suspicious;
        private final String reason;

        public AnalysisResult(
                PacketRecord packet,
                String workerName,
                boolean suspicious,
                String reason) {
            this.packet = packet;
            this.workerName = workerName;
            this.suspicious = suspicious;
            this.reason = reason;
        }

        public PacketRecord getPacket() {
            return packet;
        }

        public String getWorkerName() {
            return workerName;
        }

        public boolean isSuspicious() {
            return suspicious;
        }

        public String getReason() {
            return reason;
        }

        @Override
        public String toString() {
            return String.format(
                    "%-10s | %s | %-10s | %s",
                    workerName,
                    packet.toString(),
                    suspicious ? "SUSPICIOUS" : "NORMAL",
                    reason);
        }
    }

    /**
     * Thread-safe collector shared across all worker threads.
     * Synchronized methods prevent race conditions when multiple threads record results.
     */
    public static class SharedResultCollector {
        private final List<AnalysisResult> results = new ArrayList<>();
        private int normalCount = 0;
        private int suspiciousCount = 0;

        public synchronized void recordResult(AnalysisResult result) {
            results.add(result);
            if (result.isSuspicious()) {
                suspiciousCount++;
            } else {
                normalCount++;
            }
        }

        public synchronized List<AnalysisResult> getResults() {
            return new ArrayList<>(results);
        }

        public synchronized int getNormalCount() {
            return normalCount;
        }

        public synchronized int getSuspiciousCount() {
            return suspiciousCount;
        }

        public synchronized int getTotalCount() {
            return results.size();
        }
    }
}