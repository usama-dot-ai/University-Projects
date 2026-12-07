import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;

/**
 * Main driver for Phase 3: demonstrates divide-and-conquer packet analysis
 * using ForkJoinPool and RecursiveTask, and benchmarks Sequential vs.
 * Multithreaded (Phase 2 style) vs. Fork/Join performance.
 */
public class ForkJoinPacketProcessor {

    private static final int PARALLELISM = 4;

    public static void main(String[] args) {
        // ------------------------------------------------------------
        // PART 1: 14-Packet Divide-and-Conquer Trace & Verification
        // ------------------------------------------------------------
        List<PacketRecord> smallDataset = createSmallDataset();
        int smallThreshold = 4;

        System.out.println("============================================================");
        System.out.println("  PHASE 3: FORK/JOIN PACKET PROCESSOR (Parallelism = " + PARALLELISM + ")");
        System.out.println("============================================================");
        System.out.println("Dataset size    : " + smallDataset.size() + " packets");
        System.out.println("Split threshold : " + smallThreshold + " packets per leaf subtask");
        System.out.println("------------------------------------------------------------");
        System.out.println("Tracing recursive divide-and-conquer execution...");
        System.out.println("------------------------------------------------------------");

        List<PacketWorker.AnalysisResult> fjSmallResults;
        try (ForkJoinPool pool = new ForkJoinPool(PARALLELISM)) {
            PacketForkJoinTask rootTask =
                    new PacketForkJoinTask(smallDataset, 0, smallDataset.size(), smallThreshold, true);
            fjSmallResults = pool.invoke(rootTask);
        }

        System.out.println("------------------------------------------------------------");
        System.out.println("UNIFIED FORK/JOIN ANALYSIS REPORT");
        System.out.println("------------------------------------------------------------");
        int normalCount = 0;
        int suspiciousCount = 0;
        Set<Integer> uniqueIds = new HashSet<>();

        for (PacketWorker.AnalysisResult result : fjSmallResults) {
            System.out.println(result);
            uniqueIds.add(result.getPacket().getPacketId());
            if (result.isSuspicious()) {
                suspiciousCount++;
            } else {
                normalCount++;
            }
        }

        System.out.println("------------------------------------------------------------");
        System.out.println("AGGREGATED SUMMARY (14-Packet Fork/Join Verification)");
        System.out.println("------------------------------------------------------------");
        System.out.println("Original dataset size   : " + smallDataset.size());
        System.out.println("Total processed packets : " + fjSmallResults.size());
        System.out.println("Unique packet IDs seen  : " + uniqueIds.size());
        System.out.println("Normal packets          : " + normalCount);
        System.out.println("Suspicious packets      : " + suspiciousCount);

        // ------------------------------------------------------------
        // PART 2: 3-Way Performance Comparison (Small & Large Datasets)
        // ------------------------------------------------------------
        System.out.println("------------------------------------------------------------");
        System.out.println("3-WAY PERFORMANCE COMPARISON (No Console I/O During Timing)");
        System.out.println("------------------------------------------------------------");

        runThreeWayBenchmark("Small Dataset (14 packets, threshold=4)", smallDataset, 4);

        List<PacketRecord> largeDataset = createLargeDataset(100_000);
        runThreeWayBenchmark("Large Dataset (100,000 packets, threshold=5,000)", largeDataset, 5_000);

        System.out.println("============================================================");
    }

    /**
     * Benchmarks Sequential, 4-Thread Multithreaded, and Fork/Join on the same dataset.
     */
    private static void runThreeWayBenchmark(
            String label, List<PacketRecord> dataset, int fjThreshold) {
        System.out.println("\nBenchmark: " + label);

        // 1. Sequential (1 thread)
        long seqStart = System.nanoTime();
        List<PacketWorker.AnalysisResult> seqResults = runSequential(dataset);
        long seqEnd = System.nanoTime();
        long seqNanos = seqEnd - seqStart;

        // 2. Multithreaded (4 manual Threads, Phase 2 approach)
        long mtStart = System.nanoTime();
        PacketWorker.SharedResultCollector mtCollector = runMultithreaded(dataset, PARALLELISM);
        long mtEnd = System.nanoTime();
        long mtNanos = mtEnd - mtStart;

        // 3. Fork/Join (ForkJoinPool with parallelism = 4)
        long fjStart = System.nanoTime();
        List<PacketWorker.AnalysisResult> fjResults;
        try (ForkJoinPool pool = new ForkJoinPool(PARALLELISM)) {
            PacketForkJoinTask task =
                    new PacketForkJoinTask(dataset, 0, dataset.size(), fjThreshold, false);
            fjResults = pool.invoke(task);
        }
        long fjEnd = System.nanoTime();
        long fjNanos = fjEnd - fjStart;

        // Verify all three approaches produced identical suspicious counts
        int seqSuspicious = countSuspicious(seqResults);
        int mtSuspicious = mtCollector.getSuspiciousCount();
        int fjSuspicious = countSuspicious(fjResults);

        System.out.printf("  Sequential (1 thread)      : %,12d ns (%8.4f ms) | Total=%d, Suspicious=%d%n",
                seqNanos, seqNanos / 1_000_000.0, seqResults.size(), seqSuspicious);
        System.out.printf("  Multithreaded (%d threads)  : %,12d ns (%8.4f ms) | Total=%d, Suspicious=%d%n",
                PARALLELISM, mtNanos, mtNanos / 1_000_000.0, mtCollector.getTotalCount(), mtSuspicious);
        System.out.printf("  Fork/Join (pool=%d)         : %,12d ns (%8.4f ms) | Total=%d, Suspicious=%d%n",
                PARALLELISM, fjNanos, fjNanos / 1_000_000.0, fjResults.size(), fjSuspicious);
    }

    private static List<PacketWorker.AnalysisResult> runSequential(List<PacketRecord> dataset) {
        List<PacketWorker.AnalysisResult> results = new ArrayList<>(dataset.size());
        for (PacketRecord packet : dataset) {
            results.add(PacketWorker.analyzePacket(packet, "Sequential-1"));
        }
        return results;
    }

    private static PacketWorker.SharedResultCollector runMultithreaded(
            List<PacketRecord> dataset, int numWorkers) {
        PacketWorker.SharedResultCollector collector = new PacketWorker.SharedResultCollector();
        List<Thread> threads = new ArrayList<>(numWorkers);

        int total = dataset.size();
        int baseSize = total / numWorkers;
        int remainder = total % numWorkers;
        int startIndex = 0;

        for (int i = 0; i < numWorkers; i++) {
            int chunkSize = baseSize + (i < remainder ? 1 : 0);
            int endIndex = startIndex + chunkSize;
            List<PacketRecord> slice = new ArrayList<>(dataset.subList(startIndex, endIndex));
            startIndex = endIndex;

            Thread t = new Thread(new PacketWorker(slice, collector, false), "Worker-" + (i + 1));
            threads.add(t);
        }

        for (Thread t : threads) {
            t.start();
        }

        for (Thread t : threads) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return collector;
    }

    private static int countSuspicious(List<PacketWorker.AnalysisResult> results) {
        int count = 0;
        for (PacketWorker.AnalysisResult r : results) {
            if (r.isSuspicious()) {
                count++;
            }
        }
        return count;
    }

    private static List<PacketRecord> createSmallDataset() {
        List<PacketRecord> packets = new ArrayList<>();
        packets.add(new PacketRecord(1,  "192.168.1.10", "93.184.216.34",  51234, 443,  "TCP",    512));
        packets.add(new PacketRecord(2,  "192.168.1.15", "10.0.0.5",       49812, 23,   "TELNET", 128));
        packets.add(new PacketRecord(3,  "192.168.1.20", "8.8.8.8",        54001, 53,   "UDP",    96));
        packets.add(new PacketRecord(4,  "192.168.1.25", "172.16.0.10",    60110, 445,  "TCP",    1024));
        packets.add(new PacketRecord(5,  "10.0.0.12",    "192.168.1.1",    44310, 80,   "TCP",    640));
        packets.add(new PacketRecord(6,  "192.168.1.30", "198.51.100.12",  35112, 8080, "TCP",    2400));
        packets.add(new PacketRecord(7,  "192.168.1.35", "1.1.1.1",        52300, 443,  "TCP",    380));
        packets.add(new PacketRecord(8,  "192.168.1.40", "203.0.113.66",   49152, 80,   "TCP",    512));
        packets.add(new PacketRecord(9,  "10.0.0.22",    "192.168.1.50",   55120, 22,   "TCP",    256));
        packets.add(new PacketRecord(10, "192.168.1.45", "172.16.0.20",    61200, 3389, "TCP",    900));
        packets.add(new PacketRecord(11, "192.168.1.50", "8.8.4.4",        53011, 53,   "UDP",    84));
        packets.add(new PacketRecord(12, "192.168.1.55", "198.51.100.45",  44123, 4444, "TCP",    1800));
        packets.add(new PacketRecord(13, "10.0.0.30",    "93.184.216.34",  48001, 80,   "TCP",    720));
        packets.add(new PacketRecord(14, "192.168.1.60", "172.16.0.1",     59012, 443,  "TCP",    450));
        return packets;
    }

    private static List<PacketRecord> createLargeDataset(int count) {
        List<PacketRecord> templates = createSmallDataset();
        List<PacketRecord> large = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            PacketRecord base = templates.get(i % templates.size());
            large.add(new PacketRecord(
                    i + 1,
                    base.getSourceIp(),
                    base.getDestinationIp(),
                    base.getSourcePort(),
                    base.getDestinationPort(),
                    base.getProtocol(),
                    base.getPacketSizeBytes()));
        }
        return large;
    }
}