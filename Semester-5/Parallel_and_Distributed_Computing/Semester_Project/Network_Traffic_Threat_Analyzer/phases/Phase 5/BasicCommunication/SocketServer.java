import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Stage 2: Basic single-client TCP Server using java.net.ServerSocket.
 * Listens on port 5050, accepts one client connection, reads one message,
 * sends a confirmation response, and closes all resources safely.
 */
public class SocketServer {

    private static final int PORT = 5050;

    public static void main(String[] args) {
        System.out.println("Starting TCP Server on port " + PORT + "...");

        // Outer try-with-resources ensures ServerSocket closes automatically on exit
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("Server is listening on port " + PORT
                    + ". Waiting for a client connection...");

            // accept() blocks (pauses) until a client completes the TCP handshake
            try (Socket clientSocket = serverSocket.accept();
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(clientSocket.getInputStream()));
                 PrintWriter out = new PrintWriter(clientSocket.getOutputStream(), true)) {

                System.out.println("Connection established with client: "
                        + clientSocket.getInetAddress().getHostAddress()
                        + ":" + clientSocket.getPort());

                // Read one line of text from the client
                String clientMessage = in.readLine();
                if (clientMessage != null) {
                    System.out.println("Received message: " + clientMessage);

                    // Send a response back to the client (autoFlush = true sends immediately)
                    String response = "Hello Client! Connection successful.";
                    out.println(response);
                    System.out.println("Sent response: " + response);
                } else {
                    System.out.println("Client disconnected before sending a message.");
                }
            }

            System.out.println("Client connection closed. Server shutting down.");

        } catch (IOException e) {
            System.err.println("Server error on port " + PORT + ": " + e.getMessage());
        }
    }
}