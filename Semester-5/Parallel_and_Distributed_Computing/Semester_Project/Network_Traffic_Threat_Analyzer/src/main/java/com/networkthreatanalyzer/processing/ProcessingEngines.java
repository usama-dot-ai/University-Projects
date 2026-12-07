package com.networkthreatanalyzer.processing;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.reporting.ResultAggregator;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveTask;

/**
 * Provides Sequential, Java Multithreaded, Fork/Join, and fault-tolerant CUDA GPU
 * execution engines for both standalone benchmarks and distributed MPI workers.
 */
public final class ProcessingEngines {

    public static final int ENGINE_SEQUENTIAL        = 0;
    public static final int ENGINE_CPU_FORKJOIN      = 1;
    public static final int ENGINE_CPU_MULTITHREADED = 2;
    public static final int ENGINE_GPU_CUDA_JNI      = 3;
    public static final int ENGINE_GPU_CUDA_SOCKET   = 4;
    public static final int ENGINE_CPU_FALLBACK      = 5;
    public static final int ENGINE_CPU_SMALL_BATCH   = 6;

    public static final int GPU_SUITABILITY_THRESHOLD = 100;
    private static final int SOCKET_CONNECT_TIMEOUT_MS = 1000;
    private static final int SOCKET_READ_TIMEOUT_MS    = 5000;

    private ProcessingEngines() {
    }

    public static final class WorkerOutcome {
        public final int[] results;
        public final int engineCode;
        public final double elapsedMs;
        public final String note;

        public WorkerOutcome(int[] results, int engineCode, double elapsedMs, String note) {
            this.results = results;
            this.engineCode = engineCode;
            this.elapsedMs = elapsedMs;
            this.note = note;
        }
    }

    public static String engineName(int code) {
        return switch (code) {
            case ENGINE_SEQUENTIAL        -> "CPU-Sequential";
            case ENGINE_CPU_FORKJOIN      -> "CPU-ForkJoinPool";
            case ENGINE_CPU_MULTITHREADED -> "CPU-Multithreaded";
            case ENGINE_GPU_CUDA_JNI      -> "GPU-CUDA-JNI";
            case ENGINE_GPU_CUDA_SOCKET   -> "GPU-CUDA-Socket";
            case ENGINE_CPU_FALLBACK      -> "CPU-Fallback(ForkJoin)";
            case ENGINE_CPU_SMALL_BATCH   -> "CPU-SmallBatch(ForkJoin)";
            default                       -> "UNKNOWN";
        };
    }

    public static WorkerOutcome runSequential(int[] packetData, int packetCount) {
        long t0 = System.nanoTime();
        int[] results = new int[packetCount * ResultAggregator.RESULT_STRIDE];
        int[] temp3 = new int[PacketCodec.RESULT_FIELDS];

        for (int i = 0; i < packetCount; i++) {
            PacketCodec.evaluateEncodedPacket(packetData, i * PacketCodec.PACKET_FIELDS, temp3, 0);
            int rBase = i * ResultAggregator.RESULT_STRIDE;
            results[rBase]     = temp3[0];
            results[rBase + 1] = temp3[1];
            results[rBase + 2] = temp3[2];
            results[rBase + 3] = 1;
        }

        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        return new WorkerOutcome(results, ENGINE_SEQUENTIAL, ms, "Sequential 1 thread");
    }

    public static WorkerOutcome runMultithreaded(
            int rank, int[] packetData, int packetCount, int numThreads) {

        int safeThreads = Math.max(1, numThreads);
        long t0 = System.nanoTime();
        int[] results = new int[packetCount * ResultAggregator.RESULT_STRIDE];
        if (packetCount == 0) {
            return new WorkerOutcome(results, ENGINE_CPU_MULTITHREADED, 0.0, "Empty chunk");
        }

        List<Thread> threads = new ArrayList<>(safeThreads);
        int base = packetCount / safeThreads;
        int rem = packetCount % safeThreads;
        int start = 0;

        for (int t = 0; t < safeThreads; t++) {
            int len = base + (t < rem ? 1 : 0);
            final int from = start;
            final int to = start + len;
            final int subWorkerId = t + 1;
            start = to;

            Thread thread = new Thread(() -> {
                int[] temp3 = new int[PacketCodec.RESULT_FIELDS];
                for (int i = from; i < to; i++) {
                    PacketCodec.evaluateEncodedPacket(
                            packetData, i * PacketCodec.PACKET_FIELDS, temp3, 0);
                    int rBase = i * ResultAggregator.RESULT_STRIDE;
                    results[rBase]     = temp3[0];
                    results[rBase + 1] = temp3[1];
                    results[rBase + 2] = temp3[2];
                    results[rBase + 3] = subWorkerId;
                }
            }, "Rank" + rank + "-Thread-" + subWorkerId);
            threads.add(thread);
        }

        for (Thread thread : threads) thread.start();
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        return new WorkerOutcome(results, ENGINE_CPU_MULTITHREADED, ms,
                safeThreads + " Java threads");
    }

    public static WorkerOutcome runForkJoin(
            int[] packetData, int packetCount, int threshold, int engineCode) {

        long t0 = System.nanoTime();
        int[] results = new int[packetCount * ResultAggregator.RESULT_STRIDE];
        if (packetCount == 0) {
            return new WorkerOutcome(results, engineCode, 0.0, "Empty chunk");
        }

        int safeThreshold = Math.max(1, threshold);
        try (ForkJoinPool pool = new ForkJoinPool(4)) {
            pool.invoke(new PacketRangeTask(packetData, results, 0, packetCount, safeThreshold));
        }

        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        return new WorkerOutcome(results, engineCode, ms,
                "ForkJoinPool (threshold=" + safeThreshold + ")");
    }

    public static WorkerOutcome runGpuWithRecovery(
            int[] packetData, int packetCount, boolean cpuOnly,
            String cudaHost, int cudaPort, boolean simulateGpuFail) {

        if (packetCount == 0) {
            return new WorkerOutcome(new int[0], ENGINE_CPU_SMALL_BATCH, 0.0, "Empty chunk");
        }
        if (cpuOnly) {
            return runForkJoin(packetData, packetCount, 128, ENGINE_CPU_FORKJOIN);
        }
        if (packetCount < GPU_SUITABILITY_THRESHOLD) {
            WorkerOutcome out = runForkJoin(packetData, packetCount, 32, ENGINE_CPU_SMALL_BATCH);
            return new WorkerOutcome(out.results, ENGINE_CPU_SMALL_BATCH, out.elapsedMs,
                    "Batch (" + packetCount + ") < GPU threshold (" + GPU_SUITABILITY_THRESHOLD + ")");
        }

        StringBuilder notes = new StringBuilder();
        if (simulateGpuFail) {
            notes.append("Simulated GPU failure; ");
        } else {
            if (CudaPacketBridge.isGpuLibraryLoaded()) {
                try {
                    long t0 = System.nanoTime();
                    int[] raw3 = CudaPacketBridge.analyzePacketsOnGpu(packetData, packetCount);
                    if (raw3 != null && raw3.length == packetCount * PacketCodec.RESULT_FIELDS) {
                        int[] expanded4 = expand3To4(raw3, packetCount, 99);
                        double ms = (System.nanoTime() - t0) / 1_000_000.0;
                        return new WorkerOutcome(expanded4, ENGINE_GPU_CUDA_JNI, ms,
                                "Local CUDA JNI (" + CudaPacketBridge.getGpuDeviceName() + ")");
                    }
                } catch (Throwable t) {
                    notes.append("JNI error (").append(t.getMessage()).append("); ");
                }
            } else {
                notes.append("No local CUDA GPU/JNI; ");
            }

            if (cudaHost != null && !cudaHost.isBlank()) {
                try (Socket socket = new Socket()) {
                    long t0 = System.nanoTime();
                    socket.connect(new InetSocketAddress(cudaHost, cudaPort), SOCKET_CONNECT_TIMEOUT_MS);
                    socket.setSoTimeout(SOCKET_READ_TIMEOUT_MS);

                    try (DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                         DataInputStream in = new DataInputStream(socket.getInputStream())) {

                        out.writeInt(packetCount);
                        for (int i = 0; i < packetCount * PacketCodec.PACKET_FIELDS; i++) {
                            out.writeInt(packetData[i]);
                        }
                        out.flush();

                        int returnedCount = in.readInt();
                        if (returnedCount != packetCount) {
                            throw new IOException("Mismatched GPU count: " + returnedCount);
                        }
                        int[] raw3 = new int[packetCount * PacketCodec.RESULT_FIELDS];
                        for (int i = 0; i < raw3.length; i++) {
                            raw3[i] = in.readInt();
                        }
                        int[] expanded4 = expand3To4(raw3, packetCount, 99);
                        double ms = (System.nanoTime() - t0) / 1_000_000.0;
                        return new WorkerOutcome(expanded4, ENGINE_GPU_CUDA_SOCKET, ms,
                                "Remote CUDA Socket (" + cudaHost + ":" + cudaPort + ")");
                    }
                } catch (IOException e) {
                    notes.append("Socket offload failed (").append(e.getMessage()).append("); ");
                }
            }
        }

        WorkerOutcome fallback = runForkJoin(packetData, packetCount, 64, ENGINE_CPU_FALLBACK);
        return new WorkerOutcome(fallback.results, ENGINE_CPU_FALLBACK, fallback.elapsedMs,
                notes + "Recovered via CPU ForkJoinPool");
    }

    private static int[] expand3To4(int[] raw3, int packetCount, int subWorkerId) {
        int[] out4 = new int[packetCount * ResultAggregator.RESULT_STRIDE];
        for (int i = 0; i < packetCount; i++) {
            int s = i * PacketCodec.RESULT_FIELDS;
            int d = i * ResultAggregator.RESULT_STRIDE;
            out4[d]     = raw3[s];
            out4[d + 1] = raw3[s + 1];
            out4[d + 2] = raw3[s + 2];
            out4[d + 3] = subWorkerId;
        }
        return out4;
    }

    private static int parseForkJoinWorkerId() {
        String name = Thread.currentThread().getName();
        int dash = name.lastIndexOf('-');
        if (dash >= 0 && dash + 1 < name.length()) {
            try {
                return Integer.parseInt(name.substring(dash + 1));
            } catch (NumberFormatException ignored) {
            }
        }
        return 1;
    }

    private static class PacketRangeTask extends RecursiveTask<Integer> {
        private final int[] packetData;
        private final int[] results;
        private final int start;
        private final int end;
        private final int threshold;

        PacketRangeTask(int[] packetData, int[] results, int start, int end, int threshold) {
            this.packetData = packetData;
            this.results = results;
            this.start = start;
            this.end = end;
            this.threshold = threshold;
        }

        @Override
        protected Integer compute() {
            int length = end - start;
            if (length <= threshold) {
                int subWorkerId = parseForkJoinWorkerId();
                int[] temp3 = new int[PacketCodec.RESULT_FIELDS];
                for (int i = start; i < end; i++) {
                    PacketCodec.evaluateEncodedPacket(
                            packetData, i * PacketCodec.PACKET_FIELDS, temp3, 0);
                    int rBase = i * ResultAggregator.RESULT_STRIDE;
                    results[rBase]     = temp3[0];
                    results[rBase + 1] = temp3[1];
                    results[rBase + 2] = temp3[2];
                    results[rBase + 3] = subWorkerId;
                }
                return length;
            }
            int mid = start + (length / 2);
            PacketRangeTask left = new PacketRangeTask(packetData, results, start, mid, threshold);
            PacketRangeTask right = new PacketRangeTask(packetData, results, mid, end, threshold);
            left.fork();
            int rightCount = right.compute();
            int leftCount = left.join();
            return leftCount + rightCount;
        }
    }
}