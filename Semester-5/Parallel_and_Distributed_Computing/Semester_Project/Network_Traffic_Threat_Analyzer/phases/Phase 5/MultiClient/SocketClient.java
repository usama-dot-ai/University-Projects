import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Scanner;

/**
 * Stage 6 & 7: Interactive TCP Client supporting named sessions, connection timeouts,
 * empty-message/error tests, and clean EXIT handling.
 * Usage: java SocketClient [clientLabel] [host] [port]
 */
public class SocketClient {

    private static final String DEFAULT_LABEL = "Client";
    private static final String DEFAULT_HOST = "localhost";
    private static final int DEFAULT_PORT = 5050;
    private static final int CONNECT_TIMEOUT_MS = 5000;

    public static void main(String[] args) {
        String label = (args.length > 0) ? args[0] : DEFAULT_LABEL;
        String host = (args.length > 1) ? args[1] : DEFAULT_HOST;
        int port = DEFAULT_PORT;

        if (args.length > 2) {
            try {
                port = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                System.err.println("[" + label + "] Error: Port must be a number (got '" + args[2] + "').");
                return;
            }
        }

        if (port < 1 || port > 65535) {
            System.err.println("[" + label + "] Error: Invalid port " + port
                    + ". Valid TCP ports are 1 to 65535.");
            return;
        }

        System.out.println("[" + label + "] Connecting to " + host + ":" + port
                + " (timeout " + CONNECT_TIMEOUT_MS + " ms)...");

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);

            try (PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream()));
                 Scanner scanner = new Scanner(System.in)) {

                // Read initial welcome banner from server
                String welcome = in.readLine();
                if (welcome == null) {
                    System.out.println("[" + label + "] Server closed connection immediately.");
                    return;
                }
                System.out.println("Server -> " + welcome);
                System.out.println("Type messages to send (or type EXIT to disconnect):");

                while (true) {
                    System.out.print(label + "> ");
                    if (!scanner.hasNextLine()) {
                        break;
                    }
                    String input = scanner.nextLine();
                    out.println(input);

                    String reply = in.readLine();
                    if (reply == null) {
                        System.out.println("[" + label + "] Server disconnected unexpectedly.");
                        break;
                    }
                    System.out.println("Server -> " + reply);

                    if ("EXIT".equalsIgnoreCase(input.trim())) {
                        break;
                    }
                }
            }

        } catch (UnknownHostException e) {
            System.err.println("[" + label + "] Error: Invalid/unknown hostname '" + host + "'.");
        } catch (SocketTimeoutException e) {
            System.err.println("[" + label + "] Error: Connection timed out after "
                    + CONNECT_TIMEOUT_MS + " ms.");
        } catch (ConnectException e) {
            System.err.println("[" + label + "] Error: Connection refused (is the server running on "
                    + host + ":" + port + "?).");
        } catch (IOException e) {
            System.err.println("[" + label + "] Communication error: " + e.getMessage());
        }
    }
}