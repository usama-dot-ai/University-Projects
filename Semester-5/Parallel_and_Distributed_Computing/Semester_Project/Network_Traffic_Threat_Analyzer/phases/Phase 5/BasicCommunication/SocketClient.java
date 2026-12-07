import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

/**
 * Stage 3: Basic TCP Client using java.net.Socket.
 * Connects to SocketServer on port 5050, sends "Hello Server!",
 * reads the server's confirmation response, and closes cleanly.
 */
public class SocketClient {

    private static final String DEFAULT_HOST = "localhost";
    private static final int PORT = 5050;

    public static void main(String[] args) {
        // Default to localhost; allows passing a local network IP via args[0]
        String serverHost = (args.length > 0) ? args[0] : DEFAULT_HOST;

        System.out.println("Connecting to TCP Server at " + serverHost + ":" + PORT + "...");

        // try-with-resources ensures Socket and streams are closed automatically
        try (Socket socket = new Socket(serverHost, PORT);
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream()))) {

            System.out.println("Connected to server successfully!");

            // Send greeting message to the server
            String message = "Hello Server!";
            out.println(message);
            System.out.println("Sent message: " + message);

            // Wait for and display the server's response
            String response = in.readLine();
            if (response != null) {
                System.out.println("Server response: " + response);
            } else {
                System.out.println("Server closed the connection without responding.");
            }

        } catch (IOException e) {
            System.err.println("Client error connecting to " + serverHost + ":" + PORT
                    + " -> " + e.getMessage());
        }
    }
}