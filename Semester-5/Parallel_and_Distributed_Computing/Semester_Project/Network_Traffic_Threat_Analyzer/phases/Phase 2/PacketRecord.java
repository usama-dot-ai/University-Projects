/**
 * Represents a single simulated network packet record for analysis.
 */
public class PacketRecord {

    private final int packetId;
    private final String sourceIp;
    private final String destinationIp;
    private final int sourcePort;
    private final int destinationPort;
    private final String protocol;
    private final int packetSizeBytes;

    public PacketRecord(
            int packetId,
            String sourceIp,
            String destinationIp,
            int sourcePort,
            int destinationPort,
            String protocol,
            int packetSizeBytes) {
        this.packetId = packetId;
        this.sourceIp = sourceIp;
        this.destinationIp = destinationIp;
        this.sourcePort = sourcePort;
        this.destinationPort = destinationPort;
        this.protocol = protocol;
        this.packetSizeBytes = packetSizeBytes;
    }

    public int getPacketId() {
        return packetId;
    }

    public String getSourceIp() {
        return sourceIp;
    }

    public String getDestinationIp() {
        return destinationIp;
    }

    public int getSourcePort() {
        return sourcePort;
    }

    public int getDestinationPort() {
        return destinationPort;
    }

    public String getProtocol() {
        return protocol;
    }

    public int getPacketSizeBytes() {
        return packetSizeBytes;
    }

    @Override
    public String toString() {
        return String.format(
                "Packet #%d [%s:%d -> %s:%d | %s | %d bytes]",
                packetId, sourceIp, sourcePort, destinationIp, destinationPort,
                protocol, packetSizeBytes);
    }
}