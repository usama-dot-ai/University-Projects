import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RecursiveTask;

/**
 * Divide-and-conquer Fork/Join task that recursively splits a packet dataset
 * until each subtask is at or below the threshold, analyzes packets directly,
 * and combines partial AnalysisResult lists back up the recursion tree.
 */
public class PacketForkJoinTask extends RecursiveTask<List<PacketWorker.AnalysisResult>> {

    private final List<PacketRecord> dataset;
    private final int start;     // inclusive index
    private final int end;       // exclusive index
    private final int threshold;
    private final boolean verboseLogging;

    public PacketForkJoinTask(
            List<PacketRecord> dataset,
            int start,
            int end,
            int threshold,
            boolean verboseLogging) {
        this.dataset = dataset;
        this.start = start;
        this.end = end;
        this.threshold = threshold;
        this.verboseLogging = verboseLogging;
    }

    @Override
    protected List<PacketWorker.AnalysisResult> compute() {
        int length = end - start;

        // Base case: workload is small enough to process directly without further splitting
        if (length <= threshold) {
            String workerName = Thread.currentThread().getName();

            if (verboseLogging) {
                System.out.println("[" + workerName + "] Leaf subtask analyzing indices ["
                        + start + ".." + end + ") -> " + length + " packet(s)");
            }

            List<PacketWorker.AnalysisResult> localResults = new ArrayList<>(length);
            for (int i = start; i < end; i++) {
                PacketRecord packet = dataset.get(i);
                PacketWorker.AnalysisResult result =
                        PacketWorker.analyzePacket(packet, workerName);
                localResults.add(result);
            }
            return localResults;
        }

        // Recursive case: split the range in half
        int mid = start + (length / 2);

        if (verboseLogging) {
            System.out.println("[" + Thread.currentThread().getName()
                    + "] Splitting [" + start + ".." + end + ") into ["
                    + start + ".." + mid + ") and [" + mid + ".." + end + ")");
        }

        PacketForkJoinTask leftTask =
                new PacketForkJoinTask(dataset, start, mid, threshold, verboseLogging);
        PacketForkJoinTask rightTask =
                new PacketForkJoinTask(dataset, mid, end, threshold, verboseLogging);

        // Queue left subtask asynchronously for work-stealing / parallel execution
        leftTask.fork();

        // Execute right subtask directly on the current thread (avoids wasting a thread)
        List<PacketWorker.AnalysisResult> rightResults = rightTask.compute();

        // Wait for left subtask to complete and retrieve its partial results
        List<PacketWorker.AnalysisResult> leftResults = leftTask.join();

        // Combine left and right partial results into one unified list
        List<PacketWorker.AnalysisResult> combined =
                new ArrayList<>(leftResults.size() + rightResults.size());
        combined.addAll(leftResults);
        combined.addAll(rightResults);
        return combined;
    }
}