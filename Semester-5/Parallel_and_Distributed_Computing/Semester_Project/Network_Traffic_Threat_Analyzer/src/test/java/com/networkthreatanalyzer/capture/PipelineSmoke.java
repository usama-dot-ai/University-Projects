package com.networkthreatanalyzer.capture;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.processing.CudaPacketBridge;
import com.networkthreatanalyzer.ui.Analysis;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

public final class PipelineSmoke {
    public static void main(String[] args) throws Exception {
        var input = PacketCodec.generateSampleRecords(1000);
        var sequential = Analysis.run(input, Analysis.Mode.SEQUENTIAL);
        require(sequential.report().getSuspiciousCount() == 600, "Expected 600 demo alerts");
        for (var mode : Analysis.Mode.values()) {
            var run = Analysis.run(input, mode);
            require(run.report().getTotalProcessed() == 1000, "Missing packets in " + mode);
            for (var entry : sequential.report().getMergedResults().entrySet()) {
                var actual = run.report().getMergedResults().get(entry.getKey());
                require(actual.getReasonMask() == entry.getValue().getReasonMask()
                        && actual.isSuspicious() == entry.getValue().isSuspicious(),
                        "Classification mismatch in " + mode + " for " + entry.getKey());
            }
            if (mode == Analysis.Mode.CUDA && args.length != 0) {
                require(run.engine().equals("GPU-CUDA-JNI"),
                        "CUDA requested but unavailable: " + run.note() + " " + CudaPacketBridge.getLoadError());
            }
            System.out.println(mode + ": " + run.engine() + " | " + run.note());
        }

        Path fixture = Path.of("build", "smoke.pcap");
        byte[] frame = PcapTestFixtures.buildEthernetIpv4TcpSynPacket();
        PcapTestFixtures.writeClassicPcap(fixture, ByteOrder.LITTLE_ENDIAN, false,
                List.of(new PcapTestFixtures.RawPcapRecord(Instant.EPOCH, frame, frame.length)));
        var parsed = PacketCodec.loadFromPcap(fixture);
        require(parsed.size() == 1, "Unexpected PCAP packet count");
        var result = Analysis.run(parsed, Analysis.Mode.FORK_JOIN);
        Path csv = Path.of("build", "smoke.csv");
        result.report().exportCsvReport(csv);
        require(Files.readAllLines(csv).size() == 2, "Invalid CSV row count");
        require(Analysis.run(List.of(), Analysis.Mode.FORK_JOIN).report().getTotalProcessed() == 0,
                "Empty input yielded results");
        System.out.println("PCAP import, aggregation, empty capture and CSV checks passed.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
