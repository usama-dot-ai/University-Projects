package com.networkthreatanalyzer.processing;

import com.networkthreatanalyzer.capture.PcapReadException;
import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.model.PacketRecord;
import com.networkthreatanalyzer.reporting.ResultAggregator;
import mpi.MPI;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Integrated MPI + Multithreading + Fork/Join + CUDA/Fallback Analyzer inside
 * Member 1's Maven project. Supports variable MPI process counts (-np 1, 2, 4, 8),
 * variable thread counts, CPU-only mode, empty datasets, edge cases, and failure recovery.
 */
public class DistributedThreatAnalyzer {

    private static final int DEFAULT_PACKETS = 10_000;
    private static final int DEFAULT_THREADS = 4;
    private static final int DEFAULT_CUDA_PORT = 6060;

    public static void main(String[] args) {
        String[] userArgs = MPI.Init(args);

        int rank = MPI.COMM_WORLD.Rank();
        int size = MPI.COMM_WORLD.Size();
        int root = 0;

        int requestedPackets = DEFAULT_PACKETS;
        int threadCount = DEFAULT_THREADS;
        boolean cpuOnly = false;
        boolean edgeCases = false;
        boolean simulateGpuFail = false;
        String pcapPath = null;
        String cudaHost = null;
        int cudaPort = DEFAULT_CUDA_PORT;
        String csvPath = "reports\\final_threat_report.csv";

        if (userArgs != null) {
            for (String arg : userArgs) {
                if (arg.startsWith("--packets=")) {
                    requestedPackets = Integer.parseInt(arg.substring("--packets=".length()));
                } else if (arg.startsWith("--threads=")) {
                    threadCount = Integer.parseInt(arg.substring("--threads=".length()));
                } else if ("--cpu-only".equals(arg)) {
                    cpuOnly = true;
                } else if ("--edge-cases".equals(arg)) {
                    edgeCases = true;
                } else if ("--simulate-gpu-fail".equals(arg)) {
                    simulateGpuFail = true;
                } else if (arg.startsWith("--pcap=")) {
                    pcapPath = arg.substring("--pcap=".length());
                } else if (arg.startsWith("--cuda-host=")) {
                    cudaHost = arg.substring("--cuda-host=".length());
                } else if (arg.startsWith("--cuda-port=")) {
                    cudaPort = Integer.parseInt(arg.substring("--cuda-port=".length()));
                } else if (arg.startsWith("--csv=")) {
                    csvPath = arg.substring("--csv=".length());
                }
            }
        }

        List<PacketRecord> allRecords = new ArrayList<>();
        int[] chunkCounts = new int[size];
        int[] startIndices = new int[size];
        int[] maxChunkBuf = new int[1];

        long pipelineStartNs = System.nanoTime();

        if (rank == root) {
            if (edgeCases) {
                allRecords = PacketCodec.generateEdgeCaseRecords();
            } else if (pcapPath != null) {
                try {
                    allRecords = PacketCodec.loadFromPcap(Path.of(pcapPath));
                } catch (PcapReadException e) {
                    System.err.println("[Dispatcher] PCAP read failed (" + e.getMessage()
                            + "); falling back to sample dataset.");
                    allRecords = PacketCodec.generateSampleRecords(requestedPackets);
                }
            } else {
                allRecords = PacketCodec.generateSampleRecords(requestedPackets);
            }

            int totalPackets = allRecords.size();
            System.out.println("====================================================================================");
            System.out.printf("  NETWORK TRAFFIC THREAT ANALYZER | MPI Ranks=%d | Threads/Worker=%d | Mode=%s%n",
                    size, threadCount, cpuOnly ? "CPU-ONLY" : "CPU+GPU");
            System.out.println("  Input Packets=" + totalPackets
                    + (edgeCases ? " (Edge-Case/Malformed Fixture)" : ""));
            System.out.println("====================================================================================");

            if (totalPackets > 0) {
                if (size == 1) {
                    chunkCounts[0] = totalPackets;
                } else if (cpuOnly || totalPackets < size) {
                    int base = totalPackets / size;
                    int rem = totalPackets % size;
                    for (int r = 0; r < size; r++) {
                        chunkCounts[r] = base + (r < rem ? 1 : 0);
                    }
                } else {
                    int gpuShare = Math.max(1, (totalPackets * 40) / 100);
                    int cpuTotal = totalPackets - gpuShare;
                    int cpuRanks = size - 1;
                    int cpuBase = cpuTotal / cpuRanks;
                    int cpuRem = cpuTotal % cpuRanks;
                    for (int r = 0; r < cpuRanks; r++) {
                        chunkCounts[r] = cpuBase + (r < cpuRem ? 1 : 0);
                    }
                    chunkCounts[size - 1] = gpuShare;
                }
            }

            int offset = 0;
            int maxChunk = 0;
            for (int r = 0; r < size; r++) {
                startIndices[r] = offset;
                offset += chunkCounts[r];
                if (chunkCounts[r] > maxChunk) {
                    maxChunk = chunkCounts[r];
                }
            }
            maxChunkBuf[0] = maxChunk;
        }

        MPI.COMM_WORLD.Bcast(maxChunkBuf, 0, 1, MPI.INT, root);
        int maxChunkSize = maxChunkBuf[0];

        if (maxChunkSize == 0) {
            if (rank == root) {
                ResultAggregator emptyAgg = new ResultAggregator(allRecords);
                emptyAgg.printUnifiedReport((System.nanoTime() - pipelineStartNs) / 1_000_000.0);
                try {
                    emptyAgg.exportCsvReport(Path.of(csvPath));
                } catch (IOException ignored) {
                }
            }
            MPI.Finalize();
            return;
        }

        int[] myCountBuf = new int[1];
        MPI.COMM_WORLD.Scatter(chunkCounts, 0, 1, MPI.INT, myCountBuf, 0, 1, MPI.INT, root);
        int myCount = myCountBuf[0];

        int sendStride = maxChunkSize * PacketCodec.PACKET_FIELDS;
        int[] sendPacketBuffer = new int[size * sendStride];
        int[] myPacketBuffer = new int[sendStride];

        if (rank == root) {
            for (int r = 0; r < size; r++) {
                int rankBase = r * sendStride;
                int start = startIndices[r];
                for (int i = 0; i < chunkCounts[r]; i++) {
                    PacketCodec.encodePacket(
                            allRecords.get(start + i),
                            sendPacketBuffer,
                            rankBase + (i * PacketCodec.PACKET_FIELDS));
                }
            }
        }

        MPI.COMM_WORLD.Scatter(
                sendPacketBuffer, 0, sendStride, MPI.INT,
                myPacketBuffer,   0, sendStride, MPI.INT, root);

        ProcessingEngines.WorkerOutcome outcome;
        if (size > 1 && rank == size - 1 && !cpuOnly) {
            outcome = ProcessingEngines.runGpuWithRecovery(
                    myPacketBuffer, myCount, false, cudaHost, cudaPort, simulateGpuFail);
        } else if (rank % 2 == 1) {
            outcome = ProcessingEngines.runMultithreaded(
                    rank, myPacketBuffer, myCount, threadCount);
        } else {
            outcome = ProcessingEngines.runForkJoin(
                    myPacketBuffer, myCount, 128, ProcessingEngines.ENGINE_CPU_FORKJOIN);
        }

        if (!outcome.note.isBlank() && (simulateGpuFail || (rank == size - 1 && !cpuOnly))) {
            System.out.println("[Rank " + rank + "] " + outcome.note);
        }

        int resultStride = maxChunkSize * ResultAggregator.RESULT_STRIDE;
        int[] myPaddedResults = new int[resultStride];
        System.arraycopy(outcome.results, 0, myPaddedResults, 0, myCount * ResultAggregator.RESULT_STRIDE);
        int[] gatheredResults = new int[size * resultStride];

        MPI.COMM_WORLD.Gather(
                myPaddedResults, 0, resultStride, MPI.INT,
                gatheredResults, 0, resultStride, MPI.INT, root);

        int[] myEngineBuf = new int[]{outcome.engineCode};
        int[] allEngines = new int[size];
        MPI.COMM_WORLD.Gather(myEngineBuf, 0, 1, MPI.INT, allEngines, 0, 1, MPI.INT, root);

        double[] myTimeBuf = new double[]{outcome.elapsedMs};
        double[] allTimesMs = new double[size];
        MPI.COMM_WORLD.Gather(myTimeBuf, 0, 1, MPI.DOUBLE, allTimesMs, 0, 1, MPI.DOUBLE, root);

        if (rank == root) {
            ResultAggregator aggregator = new ResultAggregator(allRecords);
            for (int r = 0; r < size; r++) {
                aggregator.mergeWorkerBatch(
                        r,
                        ProcessingEngines.engineName(allEngines[r]),
                        gatheredResults,
                        r * resultStride,
                        chunkCounts[r],
                        allTimesMs[r]);
            }

            double totalPipelineMs = (System.nanoTime() - pipelineStartNs) / 1_000_000.0;
            aggregator.printUnifiedReport(totalPipelineMs);

            try {
                Path outPath = Path.of(csvPath);
                aggregator.exportCsvReport(outPath);
                System.out.println("CSV Report exported to: " + outPath.toAbsolutePath());
            } catch (IOException e) {
                System.err.println("CSV export error: " + e.getMessage());
            }
        }

        MPI.Finalize();
    }
}