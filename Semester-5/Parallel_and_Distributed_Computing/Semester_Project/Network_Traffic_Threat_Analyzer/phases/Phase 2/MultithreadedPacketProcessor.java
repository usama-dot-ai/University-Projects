import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Main coordinator for Phase 2: divides packet records across 4 Java worker threads,
 * waits for concurrent processing to complete, aggregates results, and compares
 * sequential vs. multithreaded execution time.
 */
public class MultithreadedPacketProcessor {

    private static final int NUM_WORKERS = 4;

    public static void main(String[] args) {
        // 1. Create a deterministic dataset of 14 simulated network packets
        List<PacketRecord> dataset = createSampleDataset();

        System.out.println("============================================================");
        System.out.println("  PHASE 2: MULTITHREADED PACKET PROCESSOR (4 WORKER THREADS)");
        System.out.println("============================================================");
        System.out.println("Total packets in dataset: " + dataset.size());
        System.out.println("Configured worker threads: " + NUM_WORKERS);

        // 2. Divide workload evenly (handling datasets not divisible by 4)
        List<List<PacketRecord>> workloads = divideWorkload(dataset, NUM_WORKERS);
        for (int i = 0; i < workloads.size(); i++) {
            System.out.println("  Assigned to Worker-" + (i + 1) + ": "
                    + workloads.get(i).size() + " packet(s)");
        }
        System.out.println("------------------------------------------------------------");
        System.out.println("Starting concurrent packet analysis...");
        System.out.println("------------------------------------------------------------");

        // 3. Run multithreaded packet processing with live console output
        PacketWorker.SharedResultCollector collector =
                runMultithreaded(workloads, true);

        // 4. Aggregate and verify collected results
        List<PacketWorker.AnalysisResult> allResults = collector.getResults();
        allResults.sort(Comparator.comparingInt(r -> r.getPacket().getPacketId()));

        System.out.println("------------------------------------------------------------");
        System.out.println("UNIFIED PACKET ANALYSIS REPORT (Sorted by Packet ID)");
        System.out.println("------------------------------------------------------------");
        for (PacketWorker.AnalysisResult result : allResults) {
            System.out.println(result);
        }

        // Verify no lost or duplicate packets
        Set<Integer> uniqueIds = new HashSet<>();
        for (PacketWorker.AnalysisResult result : allResults) {
            uniqueIds.add(result.getPacket().getPacketId());
        }

        System.out.println("------------------------------------------------------------");
        System.out.println("AGGREGATED SUMMARY");
        System.out.println("------------------------------------------------------------");
        System.out.println("Original dataset size   : " + dataset.size());
        System.out.println("Total processed packets : " + collector.getTotalCount());
        System.out.println("Unique packet IDs seen  : " + uniqueIds.size());
        System.out.println("Normal packets          : " + collector.getNormalCount());
        System.out.println("Suspicious packets      : " + collector.getSuspiciousCount());

        // 5. Performance comparison: 1-thread sequential vs. 4-thread multithreaded
        // Both use identical dataset and rules, with console logging disabled for fair timing.
        long seqStart = System.nanoTime();
        PacketWorker.SharedResultCollector seqCollector = runSequential(dataset);
        long seqEnd = System.nanoTime();
        long sequentialNanos = seqEnd - seqStart;

        long mtStart = System.nanoTime();
        PacketWorker.SharedResultCollector mtCollector = runMultithreaded(workloads, false);
        long mtEnd = System.nanoTime();
        long multithreadedNanos = mtEnd - mtStart;

        System.out.println("------------------------------------------------------------");
        System.out.println("PERFORMANCE COMPARISON (Same Dataset & Rules, No Console I/O)");
        System.out.println("------------------------------------------------------------");
        System.out.println("Records processed            : " + dataset.size());
        System.out.println("Worker threads used          : " + NUM_WORKERS);
        System.out.printf("Sequential (1 thread) time   : %,d ns (%.4f ms) [Processed: %d]%n",
                sequentialNanos, sequentialNanos / 1_000_000.0, seqCollector.getTotalCount());
        System.out.printf("Multithreaded (%d threads)    : %,d ns (%.4f ms) [Processed: %d]%n",
                NUM_WORKERS, multithreadedNanos, multithreadedNanos / 1_000_000.0,
                mtCollector.getTotalCount());
        System.out.println("Note: With small datasets (14 records), thread creation and");
        System.out.println("synchronization overhead can exceed computation time. Larger");
        System.out.println("datasets are needed to observe multithreaded speedup.");
        System.out.println("============================================================");
    }

    /**
     * Divides the packet dataset into balanced chunks across worker threads.
     * Ensures no packets are lost or duplicated even when size % numWorkers != 0.
     */
    public static List<List<PacketRecord>> divideWorkload(
            List<PacketRecord> dataset, int numWorkers) {
        List<List<PacketRecord>> chunks = new ArrayList<>();
        int total = dataset.size();
        int baseSize = total / numWorkers;
        int remainder = total % numWorkers;

        int startIndex = 0;
        for (int i = 0; i < numWorkers; i++) {
            int chunkSize = baseSize + (i < remainder ? 1 : 0);
            int endIndex = startIndex + chunkSize;
            chunks.add(new ArrayList<>(dataset.subList(startIndex, endIndex)));
            startIndex = endIndex;
        }
        return chunks;
    }

    /**
     * Launches NUM_WORKERS threads, waits for all to finish via join(), and returns results.
     */
    public static PacketWorker.SharedResultCollector runMultithreaded(
            List<List<PacketRecord>> workloads, boolean verboseLogging) {
        PacketWorker.SharedResultCollector collector = new PacketWorker.SharedResultCollector();
        List<Thread> threads = new ArrayList<>();

        // Create Thread objects wrapping Runnable PacketWorker instances
        for (int i = 0; i < workloads.size(); i++) {
            String workerName = "Worker-" + (i + 1);
            PacketWorker workerTask = new PacketWorker(workloads.get(i), collector, verboseLogging);
            Thread thread = new Thread(workerTask, workerName);
            threads.add(thread);
        }

        // Start all worker threads so they execute concurrently
        for (Thread thread : threads) {
            thread.start();
        }

        // Wait for every worker thread to terminate before reading results
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.err.println("Interrupted while waiting for " + thread.getName());
            }
        }

        return collector;
    }

    /**
     * Processes the entire dataset sequentially on the single calling thread.
     */
    public static PacketWorker.SharedResultCollector runSequential(List<PacketRecord> dataset) {
        PacketWorker.SharedResultCollector collector = new PacketWorker.SharedResultCollector();
        for (PacketRecord packet : dataset) {
            PacketWorker.AnalysisResult result =
                    PacketWorker.analyzePacket(packet, "Sequential-1");
            collector.recordResult(result);
        }
        return collector;
    }

    /**
     * Creates a deterministic set of 14 simulated network packet records for testing.
     */
    private static List<PacketRecord> createSampleDataset() {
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
}