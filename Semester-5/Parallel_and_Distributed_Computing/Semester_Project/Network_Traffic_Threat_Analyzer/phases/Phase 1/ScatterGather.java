import mpi.*;
import java.util.Arrays;

public class ScatterGather {

    public static void main(String[] args) {
        // Initialize the MPJ Express environment
        MPI.Init(args);

        // Identify the current process ID (rank) and total number of processes (size)
        int rank = MPI.COMM_WORLD.Rank();
        int size = MPI.COMM_WORLD.Size();

        // Define Rank 0 as the root (coordinator) process
        int root = 0;

        // Basic validation: ensure the program is launched with exactly 4 processes
        if (size != 4) {
            if (rank == root) {
                System.err.println("Error: This program requires exactly 4 MPI processes. "
                        + "Please run with: mpjrun.bat -np 4 ScatterGather");
            }
            MPI.Finalize();
            return;
        }

        // Allocate send buffer on all processes for MPJ Express internal MST_Scatter routing,
        // but populate the input dataset ONLY on the root process (Rank 0)
        int[] inputDataset = new int[size];
        if (rank == root) {
            inputDataset[0] = 10;
            inputDataset[1] = 20;
            inputDataset[2] = 30;
            inputDataset[3] = 40;
            System.out.println("Root process (Rank 0) initialized dataset: "
                    + Arrays.toString(inputDataset));
        }

        // Receive buffer for Scatter: each process receives 1 integer
        int[] localInput = new int[1];

        // ---------------------------------------------------------
        // STEP 2: Distribute data from root to all 4 processes
        // ---------------------------------------------------------
        MPI.COMM_WORLD.Scatter(
                inputDataset, // send buffer (populated by root, sized for MST routing)
                0,            // send offset
                1,            // send count (1 element per process)
                MPI.INT,      // send data type
                localInput,   // receive buffer (used by each process)
                0,            // receive offset
                1,            // receive count (1 element received by each process)
                MPI.INT,      // receive data type
                root          // rank of the sending (root) process
        );

        System.out.println("Process Rank " + rank + " received value: " + localInput[0]);

        // ---------------------------------------------------------
        // STEP 3: Independent processing on each MPI process
        // ---------------------------------------------------------
        int squaredValue = localInput[0] * localInput[0];
        System.out.println("Process Rank " + rank + " computed square: " + squaredValue);

        // Store the result in a 1-element array to send back via Gather
        int[] localResult = new int[]{squaredValue};

        // Allocate receive buffer on all processes for MPJ Express internal MST_Gather routing
        int[] gatheredResults = new int[size];

        // ---------------------------------------------------------
        // STEP 4: Collect processed results from all processes at root
        // ---------------------------------------------------------
        MPI.COMM_WORLD.Gather(
                localResult,     // send buffer (each process sends its 1 result)
                0,               // send offset
                1,               // send count (1 element sent by each process)
                MPI.INT,         // send data type
                gatheredResults, // receive buffer (root collects all 4 results)
                0,               // receive offset
                1,               // receive count (1 element received from each process)
                MPI.INT,         // receive data type
                root             // rank of the receiving (root) process
        );

        // Display final aggregated output on the root process
        if (rank == root) {
            System.out.println("Root process (Rank 0) aggregated results: "
                    + Arrays.toString(gatheredResults));
        }

        // Finalize the MPJ Express environment
        MPI.Finalize();
    }
}