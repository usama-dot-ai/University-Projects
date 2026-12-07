package com.networkthreatanalyzer.ui;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.model.PacketRecord;
import com.networkthreatanalyzer.processing.ProcessingEngines;
import com.networkthreatanalyzer.reporting.ResultAggregator;
import java.util.List;

import static com.networkthreatanalyzer.processing.ProcessingEngines.*;

public record Analysis(ResultAggregator report, String engine, String note,
                       double processingMs, double totalMs) {
    public enum Mode {
        SEQUENTIAL("Sequential CPU"), THREADS("Multithreaded CPU"),
        FORK_JOIN("Fork/Join CPU"), CUDA("CUDA with CPU fallback");

        private final String label;
        Mode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static Analysis run(List<PacketRecord> records, Mode mode) {
        long start = System.nanoTime();
        int count = records.size();
        int[] input = new int[Math.multiplyExact(count, PacketCodec.PACKET_FIELDS)];
        for (int i = 0; i < count; i++) {
            PacketCodec.encodePacket(records.get(i), input, i * PacketCodec.PACKET_FIELDS);
        }
        WorkerOutcome outcome = switch (mode) {
            case SEQUENTIAL -> runSequential(input, count);
            case THREADS -> runMultithreaded(0, input, count, 4);
            case FORK_JOIN -> runForkJoin(input, count, 128, ENGINE_CPU_FORKJOIN);
            case CUDA -> runGpuWithRecovery(input, count, false, null, 0, false);
        };
        String engine = ProcessingEngines.engineName(outcome.engineCode);
        ResultAggregator report = new ResultAggregator(records);
        report.mergeWorkerBatch(0, engine, outcome.results, 0, count, outcome.elapsedMs);
        if (!report.isValidCompleteAggregation() || report.getTotalProcessed() != count) {
            throw new IllegalStateException("Packet results failed the completeness check.");
        }
        return new Analysis(report, engine, outcome.note, outcome.elapsedMs,
                (System.nanoTime() - start) / 1_000_000.0);
    }
}
