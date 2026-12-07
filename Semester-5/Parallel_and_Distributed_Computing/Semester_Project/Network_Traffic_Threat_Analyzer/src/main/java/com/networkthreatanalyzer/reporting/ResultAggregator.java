package com.networkthreatanalyzer.reporting;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.detection.ThreatCategory;
import com.networkthreatanalyzer.model.PacketRecord;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Central Result Aggregator:
 * Merges processed packet results from distributed MPI workers, Multithreading,
 * Fork/Join, and CUDA GPU / Fallback engines; rejects duplicates; validates 1-to-1
 * completeness against input PacketRecords; and exports Console + CSV reports.
 */
public class ResultAggregator {

    public static final int RESULT_STRIDE = 4; // [seqNum, isSuspicious, reasonMask, subWorkerId]

    public static final class AggregatedResult {
        private final PacketRecord packet;
        private final int mpiRank;
        private final int subWorkerId;
        private final String engineName;
        private final boolean suspicious;
        private final int reasonMask;
        private final ThreatCategory category;
        private final String reasonDetails;

        public AggregatedResult(
                PacketRecord packet,
                int mpiRank,
                int subWorkerId,
                String engineName,
                boolean suspicious,
                int reasonMask,
                ThreatCategory category,
                String reasonDetails) {
            this.packet = packet;
            this.mpiRank = mpiRank;
            this.subWorkerId = subWorkerId;
            this.engineName = engineName;
            this.suspicious = suspicious;
            this.reasonMask = reasonMask;
            this.category = category;
            this.reasonDetails = reasonDetails;
        }

        public PacketRecord getPacket() { return packet; }
        public int getMpiRank() { return mpiRank; }
        public int getSubWorkerId() { return subWorkerId; }
        public String getEngineName() { return engineName; }
        public boolean isSuspicious() { return suspicious; }
        public int getReasonMask() { return reasonMask; }
        public ThreatCategory getCategory() { return category; }
        public String getReasonDetails() { return reasonDetails; }
    }

    public static final class WorkerStat {
        public final int rank;
        public final String engineName;
        public final int packetsProcessed;
        public final int normalCount;
        public final int suspiciousCount;
        public final double elapsedMs;

        public WorkerStat(
                int rank, String engineName, int packetsProcessed,
                int normalCount, int suspiciousCount, double elapsedMs) {
            this.rank = rank;
            this.engineName = engineName;
            this.packetsProcessed = packetsProcessed;
            this.normalCount = normalCount;
            this.suspiciousCount = suspiciousCount;
            this.elapsedMs = elapsedMs;
        }
    }

    private final Map<Long, PacketRecord> expectedBySeq = new LinkedHashMap<>();
    private final Map<Long, AggregatedResult> mergedBySeq = new TreeMap<>();
    private final Map<ThreatCategory, Integer> categoryCounts = new EnumMap<>(ThreatCategory.class);
    private final List<WorkerStat> workerStats = new ArrayList<>();

    private int duplicateResultsRejected = 0;
    private int unexpectedResultsIgnored = 0;
    private int totalNormal = 0;
    private int totalSuspicious = 0;

    public ResultAggregator(List<PacketRecord> inputRecords) {
        for (PacketRecord record : inputRecords) {
            expectedBySeq.put(record.sequenceNumber(), record);
        }
        for (ThreatCategory cat : ThreatCategory.values()) {
            categoryCounts.put(cat, 0);
        }
    }

    public void mergeWorkerBatch(
            int mpiRank,
            String engineName,
            int[] gatheredBuffer,
            int baseOffset,
            int packetCount,
            double elapsedMs) {

        int rankNormal = 0;
        int rankSuspicious = 0;

        for (int i = 0; i < packetCount; i++) {
            int idx = baseOffset + (i * RESULT_STRIDE);
            long seqNum    = gatheredBuffer[idx];
            boolean susp   = (gatheredBuffer[idx + 1] == 1);
            int mask       = gatheredBuffer[idx + 2];
            int subWorker  = gatheredBuffer[idx + 3];

            PacketRecord original = expectedBySeq.get(seqNum);
            if (original == null) {
                unexpectedResultsIgnored++;
                continue;
            }
            if (mergedBySeq.containsKey(seqNum)) {
                duplicateResultsRejected++;
                continue;
            }

            ThreatCategory category = ThreatCategory.categorize(mask, original.destinationPort());
            String reasonText = PacketCodec.describeReasonMask(mask);

            AggregatedResult item = new AggregatedResult(
                    original, mpiRank, subWorker, engineName,
                    susp, mask, category, reasonText);

            mergedBySeq.put(seqNum, item);
            categoryCounts.put(category, categoryCounts.get(category) + 1);

            if (susp) {
                totalSuspicious++;
                rankSuspicious++;
            } else {
                totalNormal++;
                rankNormal++;
            }
        }

        workerStats.add(new WorkerStat(
                mpiRank, engineName, packetCount, rankNormal, rankSuspicious, elapsedMs));
    }

    public int getExpectedCount() { return expectedBySeq.size(); }
    public int getTotalProcessed() { return mergedBySeq.size(); }
    public int getNormalCount() { return totalNormal; }
    public int getSuspiciousCount() { return totalSuspicious; }
    public int getDuplicateResultsRejected() { return duplicateResultsRejected; }
    public int getUnexpectedResultsIgnored() { return unexpectedResultsIgnored; }
    public Map<Long, AggregatedResult> getMergedResults() { return mergedBySeq; }

    public int getMissingCount() {
        int missing = 0;
        for (Long seq : expectedBySeq.keySet()) {
            if (!mergedBySeq.containsKey(seq)) {
                missing++;
            }
        }
        return missing;
    }

    public boolean isValidCompleteAggregation() {
        return mergedBySeq.size() == expectedBySeq.size()
                && getMissingCount() == 0
                && duplicateResultsRejected == 0
                && unexpectedResultsIgnored == 0;
    }

    public void printUnifiedReport(double totalPipelineMs) {
        System.out.println("====================================================================================");
        System.out.println("  UNIFIED NETWORK TRAFFIC THREAT-ANALYSIS REPORT");
        System.out.println("====================================================================================");

        System.out.println("1. WORKER & ENGINE CONTRIBUTION SUMMARY:");
        for (WorkerStat ws : workerStats) {
            System.out.printf("   Rank %d | %-24s | Packets=%6d | Normal=%6d | Suspicious=%6d | Time=%7.3f ms%n",
                    ws.rank, ws.engineName, ws.packetsProcessed,
                    ws.normalCount, ws.suspiciousCount, ws.elapsedMs);
        }

        System.out.println("\n2. THREAT CATEGORY BREAKDOWN:");
        if (mergedBySeq.isEmpty()) {
            System.out.println("   No packets in dataset (0 packets).");
        } else {
            int total = mergedBySeq.size();
            for (ThreatCategory cat : ThreatCategory.values()) {
                int count = categoryCounts.get(cat);
                if (count > 0) {
                    double pct = (count * 100.0) / total;
                    System.out.printf("   %-48s : %6d (%5.2f%%)%n", cat.getLabel(), count, pct);
                }
            }
        }

        System.out.println("\n3. COMPLETENESS & VALIDATION CHECK:");
        System.out.println("   Expected Input Packets     : " + getExpectedCount());
        System.out.println("   Merged Processed Packets   : " + getTotalProcessed());
        System.out.println("   Normal Traffic Count       : " + totalNormal);
        System.out.println("   Suspicious Traffic Count   : " + totalSuspicious);
        System.out.println("   Duplicates Rejected        : " + duplicateResultsRejected);
        System.out.println("   Unexpected IDs Ignored     : " + unexpectedResultsIgnored);
        System.out.println("   Missing Results            : " + getMissingCount());
        System.out.printf ("   End-to-End Pipeline Time   : %.3f ms%n", totalPipelineMs);
        System.out.println("   Validation Status          : "
                + (isValidCompleteAggregation()
                        ? "PASS (100% 1-to-1 correspondence, zero duplicates)"
                        : "FAIL (Incomplete or mismatched aggregation)"));
        System.out.println("====================================================================================");
    }

    public void exportCsvReport(Path csvPath) throws IOException {
        if (csvPath.getParent() != null) {
            Files.createDirectories(csvPath.getParent());
        }
        try (BufferedWriter writer = Files.newBufferedWriter(csvPath)) {
            writer.write("sequence_number,source_ip,destination_ip,source_port,destination_port,"
                    + "protocol,length_bytes,mpi_rank,sub_worker_id,engine,classification,"
                    + "threat_category,reason_details");
            writer.newLine();

            for (AggregatedResult r : mergedBySeq.values()) {
                PacketRecord p = r.getPacket();
                String srcIp = p.sourceAddress() != null ? p.sourceAddress().getHostAddress() : "";
                String dstIp = p.destinationAddress() != null ? p.destinationAddress().getHostAddress() : "";

                writer.write(String.format("%d,%s,%s,%d,%d,%s,%d,%d,%d,%s,%s,%s,\"%s\"",
                        p.sequenceNumber(),
                        srcIp,
                        dstIp,
                        p.sourcePort(),
                        p.destinationPort(),
                        p.transportProtocol(),
                        p.originalLength(),
                        r.getMpiRank(),
                        r.getSubWorkerId(),
                        r.getEngineName(),
                        r.isSuspicious() ? "SUSPICIOUS" : "NORMAL",
                        r.getCategory().name(),
                        r.getReasonDetails()));
                writer.newLine();
            }
        }
    }
}