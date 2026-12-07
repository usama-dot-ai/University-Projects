import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

/**
 * Stage 6: Runnable worker that manages communication with one connected TCP client
 * independently so multiple clients can interact concurrently.
 */
public class ClientHandler implements Runnable {

    private final Socket clientSocket;
    private final int clientId;

    public ClientHandler(Socket clientSocket, int clientId) {
        this.clientSocket = clientSocket;
        this.clientId = clientId;
    }

    @Override
    public void run() {
        String clientAddress = clientSocket.getInetAddress().getHostAddress()
                + ":" + clientSocket.getPort();
        String threadName = Thread.currentThread().getName();

        System.out.println("[Server | " + threadName + "] Client #" + clientId
                + " connected from " + clientAddress);

        try (Socket socket = this.clientSocket;
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()));
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {

            // Greet the newly connected client with its unique ID
            out.println("WELCOME Client #" + clientId
                    + "! Connected to MultiClientServer (handled by " + threadName + ").");

            String message;
            while ((message = in.readLine()) != null) {
                if (message.trim().isEmpty()) {
                    System.out.println("[Server | Client #" + clientId + "] Received empty message.");
                    out.println("ERR [Client #" + clientId + "]: Empty message ignored.");
                    continue;
                }

                if ("EXIT".equalsIgnoreCase(message.trim())) {
                    System.out.println("[Server | Client #" + clientId + "] Requested EXIT.");
                    out.println("ACK [Client #" + clientId + "]: Goodbye! Closing your connection.");
                    break;
                }

                System.out.println("[Server | Client #" + clientId + "] Received: " + message);
                out.println("ACK [Client #" + clientId + " | " + threadName
                        + "]: Echo -> \"" + message + "\"");
            }

            if (message == null) {
                System.out.println("[Server | Client #" + clientId
                        + "] Disconnected unexpectedly (stream ended).");
            }

        } catch (IOException e) {
            System.out.println("[Server | Client #" + clientId
                    + "] Connection error/reset: " + e.getMessage());
        } finally {
            System.out.println("[Server] Client #" + clientId + " handler terminated.");
        }
    }
}