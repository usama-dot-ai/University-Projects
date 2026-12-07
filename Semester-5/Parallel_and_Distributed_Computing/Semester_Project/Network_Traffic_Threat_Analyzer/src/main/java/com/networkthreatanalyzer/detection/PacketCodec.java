package com.networkthreatanalyzer.detection;

import com.networkthreatanalyzer.capture.PcapReadException;
import com.networkthreatanalyzer.model.NetworkProtocol;
import com.networkthreatanalyzer.model.PacketRecord;
import com.networkthreatanalyzer.model.ParseStatus;
import com.networkthreatanalyzer.model.TransportProtocol;
import com.networkthreatanalyzer.pipeline.PcapPacketSource;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Bridges Member 1's PacketRecord model with compact fixed-width integer arrays
 * for MPI Scatter/Gather, multithreaded/ForkJoin workers, and CUDA GPU offloading.
 */
public final class PacketCodec {

    public static final int PACKET_FIELDS = 7;
    public static final int RESULT_FIELDS = 3; // [sequenceNumber, isSuspicious, reasonMask]

    public static final int FLAG_NONE                 = 0;
    public static final int FLAG_ABUSED_PORT          = 1 << 0; // 1
    public static final int FLAG_OVERSIZED            = 1 << 1; // 2
    public static final int FLAG_SUSPICIOUS_IP        = 1 << 2; // 4
    public static final int FLAG_ANOMALOUS_OR_MALFORM = 1 << 3; // 8

    public static final int SUSPICIOUS_IP_PACKED = packIpv4Bytes(new byte[]{
            (byte) 203, 0, 113, 66
    });

    private PacketCodec() {
    }

    public static List<PacketRecord> loadFromPcap(Path pcapPath) throws PcapReadException {
        List<PacketRecord> records = new ArrayList<>();
        try (PcapPacketSource source = new PcapPacketSource(pcapPath)) {
            source.open();
            Optional<PacketRecord> next;
            while ((next = source.readNext()).isPresent()) {
                records.add(next.get());
            }
        }
        return records;
    }

    public static List<PacketRecord> generateSampleRecords(int count) {
        if (count <= 0) {
            return new ArrayList<>();
        }
        List<PacketRecord> records = new ArrayList<>(count);
        Instant baseTime = Instant.parse("2026-11-24T12:00:00Z");

        String[] srcIps = {
            "192.168.1.10", "192.168.1.15", "192.168.1.20", "192.168.1.25",
            "10.0.0.12",    "192.168.1.30", "192.168.1.35", "192.168.1.40",
            "10.0.0.22",    "192.168.1.45"
        };
        String[] dstIps = {
            "93.184.216.34", "10.0.0.5",      "8.8.8.8",      "172.16.0.10",
            "192.168.1.1",   "198.51.100.12", "1.1.1.1",      "203.0.113.66",
            "192.168.1.50",  "172.16.0.20"
        };
        int[] srcPorts  = {51234, 49812, 54001, 60110, 44310, 35112, 52300, 49152, 55120, 61200};
        int[] dstPorts  = {443,   23,    53,    445,   80,    8080,  443,   80,    3389,  4444};
        TransportProtocol[] protos = {
            TransportProtocol.TCP, TransportProtocol.TCP, TransportProtocol.UDP,
            TransportProtocol.TCP, TransportProtocol.TCP, TransportProtocol.TCP,
            TransportProtocol.TCP, TransportProtocol.TCP, TransportProtocol.TCP,
            TransportProtocol.TCP
        };
        int[] lengths   = {512, 128, 96, 1024, 640, 2400, 380, 512, 900, 1800};
        int[] tcpFlags  = {
            PacketRecord.TCP_ACK,
            PacketRecord.TCP_SYN,
            PacketRecord.UNAVAILABLE,
            PacketRecord.TCP_SYN | PacketRecord.TCP_ACK,
            PacketRecord.TCP_ACK | PacketRecord.TCP_PSH,
            PacketRecord.TCP_ACK,
            PacketRecord.TCP_ACK,
            PacketRecord.TCP_SYN | PacketRecord.TCP_FIN,
            PacketRecord.TCP_SYN,
            PacketRecord.TCP_ACK
        };
        ParseStatus[] statuses = {
            ParseStatus.SUCCESS, ParseStatus.SUCCESS, ParseStatus.SUCCESS,
            ParseStatus.SUCCESS, ParseStatus.SUCCESS, ParseStatus.SUCCESS,
            ParseStatus.SUCCESS, ParseStatus.SUCCESS, ParseStatus.SUCCESS,
            ParseStatus.MALFORMED
        };

        for (int i = 0; i < count; i++) {
            int t = i % 10;
            try {
                InetAddress srcAddr = InetAddress.getByName(srcIps[t]);
                InetAddress dstAddr = InetAddress.getByName(dstIps[t]);
                int len = lengths[t];
                int payloadLen = Math.max(0, len - 40);

                PacketRecord rec = PacketRecord.builder()
                        .sequenceNumber(i + 1L)
                        .timestamp(baseTime.plusMillis(i * 10L))
                        .capturedLength(len)
                        .originalLength(len)
                        .networkProtocol(NetworkProtocol.IPV4)
                        .sourceAddress(srcAddr)
                        .destinationAddress(dstAddr)
                        .hopLimit(64)
                        .fragmented(false)
                        .transportProtocol(protos[t])
                        .sourcePort(srcPorts[t])
                        .destinationPort(dstPorts[t])
                        .tcpFlags(tcpFlags[t])
                        .payloadLength(payloadLen)
                        .parseStatus(statuses[t])
                        .build();
                records.add(rec);
            } catch (UnknownHostException e) {
                throw new IllegalStateException("Invalid static IP literal", e);
            }
        }
        return records;
    }

    public static List<PacketRecord> generateEdgeCaseRecords() {
        List<PacketRecord> edge = new ArrayList<>();
        Instant ts = Instant.parse("2026-11-24T12:30:00Z");

        edge.add(PacketRecord.builder()
                .sequenceNumber(1L)
                .timestamp(ts)
                .capturedLength(42)
                .originalLength(42)
                .networkProtocol(NetworkProtocol.ARP)
                .transportProtocol(TransportProtocol.NONE)
                .parseStatus(ParseStatus.SUCCESS)
                .build());

        edge.add(PacketRecord.builder()
                .sequenceNumber(2L)
                .timestamp(ts.plusMillis(5))
                .capturedLength(20)
                .originalLength(64)
                .networkProtocol(NetworkProtocol.UNKNOWN)
                .transportProtocol(TransportProtocol.NONE)
                .parseStatus(ParseStatus.MALFORMED)
                .build());

        try {
            edge.add(PacketRecord.builder()
                    .sequenceNumber(3L)
                    .timestamp(ts.plusMillis(10))
                    .capturedLength(256)
                    .originalLength(256)
                    .networkProtocol(NetworkProtocol.IPV4)
                    .sourceAddress(InetAddress.getByName("192.168.1.10"))
                    .destinationAddress(InetAddress.getByName("93.184.216.34"))
                    .hopLimit(64)
                    .transportProtocol(TransportProtocol.TCP)
                    .sourcePort(51000)
                    .destinationPort(443)
                    .tcpFlags(PacketRecord.TCP_ACK)
                    .payloadLength(216)
                    .parseStatus(ParseStatus.SUCCESS)
                    .build());
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }

        return edge;
    }

    public static void encodePacket(PacketRecord record, int[] targetBuffer, int offset) {
        targetBuffer[offset]     = (int) record.sequenceNumber();
        targetBuffer[offset + 1] = packIpv4Address(record.destinationAddress());
        targetBuffer[offset + 2] = record.destinationPort();
        targetBuffer[offset + 3] = record.transportProtocol().ordinal();
        targetBuffer[offset + 4] = record.originalLength();
        targetBuffer[offset + 5] = record.tcpFlags();
        targetBuffer[offset + 6] = record.parseStatus().ordinal();
    }

    public static void evaluateEncodedPacket(
            int[] packetBuffer, int packetOffset,
            int[] resultBuffer, int resultOffset) {

        int seqNum         = packetBuffer[packetOffset];
        int destIpPacked   = packetBuffer[packetOffset + 1];
        int destPort       = packetBuffer[packetOffset + 2];
        int originalLength = packetBuffer[packetOffset + 4];
        int tcpFlags       = packetBuffer[packetOffset + 5];
        int parseOrd       = packetBuffer[packetOffset + 6];

        int mask = FLAG_NONE;

        if (destPort == 23 || destPort == 445 || destPort == 3389 || destPort == 4444) {
            mask |= FLAG_ABUSED_PORT;
        }
        if (originalLength > 1500) {
            mask |= FLAG_OVERSIZED;
        }
        if (destIpPacked == SUSPICIOUS_IP_PACKED) {
            mask |= FLAG_SUSPICIOUS_IP;
        }
        boolean synFinAnomaly = (tcpFlags != PacketRecord.UNAVAILABLE)
                && ((tcpFlags & (PacketRecord.TCP_SYN | PacketRecord.TCP_FIN))
                    == (PacketRecord.TCP_SYN | PacketRecord.TCP_FIN));
        boolean malformed = (parseOrd == ParseStatus.MALFORMED.ordinal());
        if (synFinAnomaly || malformed) {
            mask |= FLAG_ANOMALOUS_OR_MALFORM;
        }

        resultBuffer[resultOffset]     = seqNum;
        resultBuffer[resultOffset + 1] = (mask != FLAG_NONE) ? 1 : 0;
        resultBuffer[resultOffset + 2] = mask;
    }

    public static String describeReasonMask(int mask) {
        if (mask == FLAG_NONE) {
            return "Normal";
        }
        List<String> parts = new ArrayList<>();
        if ((mask & FLAG_ABUSED_PORT) != 0) parts.add("AbusedPort");
        if ((mask & FLAG_OVERSIZED) != 0) parts.add("Oversized(>1500B)");
        if ((mask & FLAG_SUSPICIOUS_IP) != 0) parts.add("FlaggedIP");
        if ((mask & FLAG_ANOMALOUS_OR_MALFORM) != 0) parts.add("SynFin/Malformed");
        return String.join("+", parts);
    }

    private static int packIpv4Address(InetAddress addr) {
        if (addr == null) {
            return 0;
        }
        byte[] raw = addr.getAddress();
        if (raw.length != 4) {
            return 0;
        }
        return packIpv4Bytes(raw);
    }

    private static int packIpv4Bytes(byte[] b) {
        return ((b[0] & 0xFF) << 24)
             | ((b[1] & 0xFF) << 16)
             | ((b[2] & 0xFF) << 8)
             | (b[3] & 0xFF);
    }
}