import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Stage 5: TCP Server supporting length-prefixed multi-message loops,
 * PacketRecord reconstruction and validation, and EXIT termination.
 */
public class PacketServer {

    private static final int PORT = 5050;
    private static final int MAX_FRAME_BYTES = 65536;

    public static void main(String[] args) {
        System.out.println("Starting PacketServer on port " + PORT + "...");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("PacketServer listening on port " + PORT
                    + ". Waiting for client connection...");

            try (Socket clientSocket = serverSocket.accept();
                 DataInputStream in = new DataInputStream(clientSocket.getInputStream());
                 DataOutputStream out = new DataOutputStream(clientSocket.getOutputStream())) {

                System.out.println("Client connected: "
                        + clientSocket.getInetAddress().getHostAddress()
                        + ":" + clientSocket.getPort());

                int validPackets = 0;
                int invalidPackets = 0;
                boolean running = true;

                while (running) {
                    byte[] payload;
                    try {
                        // Read length prefix first
                        int frameLength = in.readInt();
                        if (frameLength <= 0 || frameLength > MAX_FRAME_BYTES) {
                            sendResponseFrame(out, "ERR: Invalid frame length (" + frameLength + ")");
                            break;
                        }
                        // Read exact number of bytes for this frame
                        payload = new byte[frameLength];
                        in.readFully(payload);
                    } catch (EOFException e) {
                        System.out.println("Client closed stream unexpectedly (EOF).");
                        break;
                    }

                    // Parse payload contents
                    try (DataInputStream frameIn = new DataInputStream(
                            new ByteArrayInputStream(payload))) {

                        String msgType = frameIn.readUTF();

                        if ("EXIT".equals(msgType)) {
                            System.out.println("Received EXIT command from client.");
                            sendResponseFrame(out, "ACK: EXIT received. Valid packets="
                                    + validPackets + ", Invalid packets=" + invalidPackets
                                    + ". Closing connection.");
                            running = false;

                        } else if ("TEXT".equals(msgType)) {
                            String text = frameIn.readUTF();
                            System.out.println("Received TEXT message: " + text);
                            sendResponseFrame(out, "ACK: Server received text -> \"" + text + "\"");

                        } else if ("PACKET".equals(msgType)) {
                            PacketRecord packet = PacketRecord.readFrom(frameIn);
                            String validationError = packet.validate();

                            if (validationError == null) {
                                validPackets++;
                                System.out.println("Received VALID " + packet);
                                sendResponseFrame(out, "ACK: Accepted " + packet);
                            } else {
                                invalidPackets++;
                                System.out.println("Rejected INVALID Packet #"
                                        + packet.getPacketId() + " -> " + validationError);
                                sendResponseFrame(out, "ERR: Rejected Packet #"
                                        + packet.getPacketId() + " (" + validationError + ")");
                            }

                        } else {
                            System.out.println("Received unknown message type: " + msgType);
                            sendResponseFrame(out, "ERR: Unknown message type (" + msgType + ")");
                        }
                    }
                }

                System.out.println("Session summary -> Valid packets: " + validPackets
                        + ", Invalid packets: " + invalidPackets);
            }

            System.out.println("Client disconnected. PacketServer shutting down.");

        } catch (IOException e) {
            System.err.println("PacketServer error: " + e.getMessage());
        }
    }

    /**
     * Sends a length-prefixed UTF response back to the client.
     */
    private static void sendResponseFrame(DataOutputStream out, String response) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream frameOut = new DataOutputStream(baos)) {
            frameOut.writeUTF(response);
        }
        byte[] bytes = baos.toByteArray();
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }
}