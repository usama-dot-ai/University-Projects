package com.networkthreatanalyzer.processing;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.model.PacketRecord;
import com.networkthreatanalyzer.reporting.ResultAggregator;

import java.util.List;

/**
 * Benchmarks Sequential vs. Multithreaded (2, 4, 8 threads) vs. Fork/Join
 * across Small (100), Medium (10,000), and Large (100,000) Member 1 PacketRecord datasets.
 */
public class BenchmarkSuite {

    public static void main(String[] args) {
        int[] sizes = {100, 10_000, 100_000};

        System.out.println("==========================================================================================");
        System.out.println("  PHASE 9 PERFORMANCE BENCHMARK SUITE (Member 1 PacketRecord + ProcessingEngines)");
        System.out.println("==========================================================================================");

        for (int n : sizes) {
            List<PacketRecord> records = PacketCodec.generateSampleRecords(n);
            int[] packed = new int[n * PacketCodec.PACKET_FIELDS];
            for (int i = 0; i < n; i++) {
                PacketCodec.encodePacket(records.get(i), packed, i * PacketCodec.PACKET_FIELDS);
            }

            // Warm-up run for JIT stability
            ProcessingEngines.runForkJoin(packed, n, 256, ProcessingEngines.ENGINE_CPU_FORKJOIN);

            ProcessingEngines.WorkerOutcome seq = ProcessingEngines.runSequential(packed, n);
            ProcessingEngines.WorkerOutcome mt2 = ProcessingEngines.runMultithreaded(0, packed, n, 2);
            ProcessingEngines.WorkerOutcome mt4 = ProcessingEngines.runMultithreaded(0, packed, n, 4);
            ProcessingEngines.WorkerOutcome mt8 = ProcessingEngines.runMultithreaded(0, packed, n, 8);
            ProcessingEngines.WorkerOutcome fj  = ProcessingEngines.runForkJoin(
                    packed, n, Math.max(64, n / 16), ProcessingEngines.ENGINE_CPU_FORKJOIN);

            int seqSusp = countSuspicious(seq.results, n);
            int mt2Susp = countSuspicious(mt2.results, n);
            int mt4Susp = countSuspicious(mt4.results, n);
            int mt8Susp = countSuspicious(mt8.results, n);
            int fjSusp  = countSuspicious(fj.results, n);

            boolean allMatch = (seqSusp == mt2Susp && seqSusp == mt4Susp
                    && seqSusp == mt8Susp && seqSusp == fjSusp);

            System.out.printf("%nDataset Size: %,d packets (Suspicious=%d | Accuracy Match=%s)%n",
                    n, seqSusp, allMatch ? "PASS" : "FAIL");
            System.out.printf("  Sequential (1 thread)    : %8.3f ms  (1.00x)%n", seq.elapsedMs);
            System.out.printf("  Multithreaded (2 threads): %8.3f ms  (%.2fx)%n",
                    mt2.elapsedMs, seq.elapsedMs / Math.max(0.0001, mt2.elapsedMs));
            System.out.printf("  Multithreaded (4 threads): %8.3f ms  (%.2fx)%n",
                    mt4.elapsedMs, seq.elapsedMs / Math.max(0.0001, mt4.elapsedMs));
            System.out.printf("  Multithreaded (8 threads): %8.3f ms  (%.2fx)%n",
                    mt8.elapsedMs, seq.elapsedMs / Math.max(0.0001, mt8.elapsedMs));
            System.out.printf("  Fork/Join (pool=4)       : %8.3f ms  (%.2fx)%n",
                    fj.elapsedMs, seq.elapsedMs / Math.max(0.0001, fj.elapsedMs));
        }
        System.out.println("==========================================================================================");
    }

    private static int countSuspicious(int[] results4, int count) {
        int susp = 0;
        for (int i = 0; i < count; i++) {
            if (results4[i * ResultAggregator.RESULT_STRIDE + 1] == 1) {
                susp++;
            }
        }
        return susp;
    }
}