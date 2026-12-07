import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stage 6 & 7: Multithreaded TCP Server that continuously accepts multiple clients,
 * delegates each to a ClientHandler via an ExecutorService thread pool, and supports
 * graceful shutdown when the operator types SHUTDOWN.
 */
public class MultiClientServer {

    private static final int PORT = 5050;
    private static final int MAX_POOL_THREADS = 10;

    public static void main(String[] args) {
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicInteger clientCounter = new AtomicInteger(0);
        ExecutorService clientPool = Executors.newFixedThreadPool(MAX_POOL_THREADS);

        System.out.println("Starting MultiClientServer on port " + PORT + "...");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("MultiClientServer is listening on port " + PORT + ".");
            System.out.println("Type SHUTDOWN and press Enter at any time to stop the server.\n");

            // Background daemon thread to listen for operator SHUTDOWN command
            Thread shutdownWatcher = new Thread(() -> {
                try (Scanner console = new Scanner(System.in)) {
                    while (running.get() && console.hasNextLine()) {
                        String cmd = console.nextLine().trim();
                        if ("SHUTDOWN".equalsIgnoreCase(cmd)) {
                            System.out.println("[Server] SHUTDOWN requested. Stopping listener...");
                            running.set(false);
                            try {
                                serverSocket.close(); // Unblocks accept()
                            } catch (IOException ignored) {
                            }
                            break;
                        }
                    }
                }
            }, "Server-Shutdown-Watcher");
            shutdownWatcher.setDaemon(true);
            shutdownWatcher.start();

            // Accept incoming clients concurrently until SHUTDOWN
            while (running.get()) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    int clientId = clientCounter.incrementAndGet();
                    clientPool.execute(new ClientHandler(clientSocket, clientId));
                } catch (SocketException e) {
                    if (!running.get()) {
                        // Expected when serverSocket.close() is called during SHUTDOWN
                        break;
                    }
                    System.err.println("[Server] Socket error accepting client: " + e.getMessage());
                }
            }

        } catch (IOException e) {
            System.err.println("[Server] Failed to start on port " + PORT + ": " + e.getMessage());
        } finally {
            // Gracefully shut down worker thread pool
            clientPool.shutdown();
            try {
                if (!clientPool.awaitTermination(5, TimeUnit.SECONDS)) {
                    System.out.println("[Server] Forcing remaining active handlers to close...");
                    clientPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                clientPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
            System.out.println("[Server] MultiClientServer shut down cleanly.");
        }
    }
}