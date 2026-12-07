import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Stage 5: Represents a simulated network packet record with binary serialization
 * and field validation for reliable TCP socket exchange.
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

    public int getPacketId() { return packetId; }
    public String getSourceIp() { return sourceIp; }
    public String getDestinationIp() { return destinationIp; }
    public int getSourcePort() { return sourcePort; }
    public int getDestinationPort() { return destinationPort; }
    public String getProtocol() { return protocol; }
    public int getPacketSizeBytes() { return packetSizeBytes; }

    /**
     * Validates packet attributes on the receiving server.
     * Returns null if valid, or an error description if invalid.
     */
    public String validate() {
        if (packetId <= 0) {
            return "Invalid packetId (" + packetId + ")";
        }
        if (sourceIp == null || sourceIp.isBlank()) {
            return "Source IP cannot be empty";
        }
        if (destinationIp == null || destinationIp.isBlank()) {
            return "Destination IP cannot be empty";
        }
        if (sourcePort < 0 || sourcePort > 65535) {
            return "Source port out of range (0-65535): " + sourcePort;
        }
        if (destinationPort < 0 || destinationPort > 65535) {
            return "Destination port out of range (0-65535): " + destinationPort;
        }
        if (protocol == null || protocol.isBlank()) {
            return "Protocol cannot be empty";
        }
        if (packetSizeBytes <= 0) {
            return "Packet size must be > 0 bytes (got " + packetSizeBytes + ")";
        }
        return null; // Valid
    }

    /**
     * Writes all packet fields into a DataOutputStream in fixed order.
     */
    public void writeTo(DataOutputStream dos) throws IOException {
        dos.writeInt(packetId);
        dos.writeUTF(sourceIp != null ? sourceIp : "");
        dos.writeUTF(destinationIp != null ? destinationIp : "");
        dos.writeInt(sourcePort);
        dos.writeInt(destinationPort);
        dos.writeUTF(protocol != null ? protocol : "");
        dos.writeInt(packetSizeBytes);
    }

    /**
     * Reconstructs a PacketRecord from a DataInputStream in the exact same field order.
     */
    public static PacketRecord readFrom(DataInputStream dis) throws IOException {
        int id = dis.readInt();
        String srcIp = dis.readUTF();
        String destIp = dis.readUTF();
        int srcPort = dis.readInt();
        int destPort = dis.readInt();
        String proto = dis.readUTF();
        int size = dis.readInt();
        return new PacketRecord(id, srcIp, destIp, srcPort, destPort, proto, size);
    }

    @Override
    public String toString() {
        return String.format(
                "Packet #%d [%s:%d -> %s:%d | %s | %d bytes]",
                packetId, sourceIp, sourcePort, destinationIp, destinationPort,
                protocol, packetSizeBytes);
    }
}