import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

public class PacketClient {

    private static final String DEFAULT_HOST = "localhost";
    private static final int PORT = 5050;
    private static final int MAX_FRAME_BYTES = 65536;

    public static void main(String[] args) {
        String serverHost = (args.length > 0) ? args[0] : DEFAULT_HOST;
        System.out.println("Connecting to PacketServer at " + serverHost + ":" + PORT + "...");

        try (Socket socket = new Socket(serverHost, PORT);
             DataOutputStream out = new DataOutputStream(socket.getOutputStream());
             DataInputStream in = new DataInputStream(socket.getInputStream())) {

            System.out.println("Connected to PacketServer!\n");

            // 1. Exchange multiple TEXT messages
            sendTextFrame(out, "Client session started: Member 2 Packet Sender");
            System.out.println("Server -> " + readResponseFrame(in));

            sendTextFrame(out, "Preparing to transmit 5 sample packet records");
            System.out.println("Server -> " + readResponseFrame(in));
            System.out.println();

            // 2. Send 4 valid PacketRecords + 1 invalid PacketRecord (port 70000)
            List<PacketRecord> packets = new ArrayList<>();
            packets.add(new PacketRecord(1, "192.168.1.10", "93.184.216.34", 51234, 443,   "TCP",    512));
            packets.add(new PacketRecord(2, "192.168.1.15", "10.0.0.5",      49812, 23,    "TELNET", 128));
            packets.add(new PacketRecord(3, "192.168.1.30", "198.51.100.12", 35112, 8080,  "TCP",    2400));
            packets.add(new PacketRecord(4, "192.168.1.40", "203.0.113.66",  49152, 80,    "TCP",    512));
            packets.add(new PacketRecord(5, "192.168.1.99", "172.16.0.1",    50000, 70000, "TCP",    64));

            for (PacketRecord packet : packets) {
                System.out.println("Sending " + packet);
                sendPacketFrame(out, packet);
                System.out.println("Server -> " + readResponseFrame(in));
            }

            // 3. Send EXIT termination command
            System.out.println("\nSending EXIT command...");
            sendExitFrame(out);
            System.out.println("Server -> " + readResponseFrame(in));

        } catch (IOException e) {
            System.err.println("PacketClient error: " + e.getMessage());
        }
    }

    private static void sendTextFrame(DataOutputStream out, String text) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream frameOut = new DataOutputStream(baos)) {
            frameOut.writeUTF("TEXT");
            frameOut.writeUTF(text);
        }
        writeFrame(out, baos.toByteArray());
    }

    private static void sendPacketFrame(DataOutputStream out, PacketRecord packet) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream frameOut = new DataOutputStream(baos)) {
            frameOut.writeUTF("PACKET");
            packet.writeTo(frameOut);
        }
        writeFrame(out, baos.toByteArray());
    }

    private static void sendExitFrame(DataOutputStream out) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream frameOut = new DataOutputStream(baos)) {
            frameOut.writeUTF("EXIT");
        }
        writeFrame(out, baos.toByteArray());
    }

    private static void writeFrame(DataOutputStream out, byte[] payload) throws IOException {
        out.writeInt(payload.length);
        out.write(payload);
        out.flush();
    }

    private static String readResponseFrame(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length <= 0 || length > MAX_FRAME_BYTES) {
            throw new IOException("Invalid response frame length: " + length);
        }
        byte[] payload = new byte[length];
        in.readFully(payload);
        try (DataInputStream frameIn = new DataInputStream(new ByteArrayInputStream(payload))) {
            return frameIn.readUTF();
        }
    }
}