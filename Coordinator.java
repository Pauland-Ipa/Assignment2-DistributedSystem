import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Looks up every search server over RMI, splits the search space between
 * them, runs the search on all of them in parallel, cancels remaining servers
 * on match or failure, enforces a bounded timeout, and prints full evaluation metrics.
 */
public class Coordinator {

    private static final String SERVICE_NAME = "SearchService";

    // Documented bounded timeout for a single search request (10 minutes)
    private static final long SEARCH_TIMEOUT_MS = 10 * 60 * 1000L;

    public static void runSearch(String targetHash, int passwordLength,
                                 String[] hosts, int[] ports, int threadsPerServer) {

        int numServers = hosts.length;
        String taskId = UUID.randomUUID().toString();

        // 1. Look up every server via the RMI registry
        SearchService[] servers = new SearchService[numServers];
        for (int i = 0; i < numServers; i++) {
            try {
                Registry registry = LocateRegistry.getRegistry(hosts[i], ports[i]);
                servers[i] = (SearchService) registry.lookup(SERVICE_NAME);
            } catch (RemoteException | NotBoundException e) {
                System.out.println("ERROR: Could not reach server at " + hosts[i] + ":" + ports[i]
                        + " (" + e.getMessage() + ").");
                System.out.println("Status: INCOMPLETE (server unavailable at startup).");
                return;
            }
        }

        // 2. Health check every server before committing to a full search
        for (int i = 0; i < numServers; i++) {
            try {
                if (!servers[i].ping()) {
                    System.out.println("ERROR: Server " + (i + 1) + " returned unhealthy ping.");
                    System.out.println("Status: INCOMPLETE (server unavailable at startup).");
                    return;
                }
            } catch (RemoteException e) {
                System.out.println("ERROR: Server " + (i + 1) + " at " + hosts[i] + ":" + ports[i]
                        + " did not respond to ping.");
                System.out.println("Status: INCOMPLETE (server unavailable at startup).");
                return;
            }
        }

        // 3. Static Level-1 partitioning across servers using exclusive ranges [start, end)
        long searchSpace = 1;
        for (int i = 0; i < passwordLength; i++) {
            searchSpace *= 95;
        }
        long chunkSize = searchSpace / numServers;
        long remainder = searchSpace % numServers;

        long[] startIndices = new long[numServers];
        long[] endIndices = new long[numServers];
        long cursor = 0;
        for (int i = 0; i < numServers; i++) {
            long size = chunkSize + (i < remainder ? 1 : 0);
            startIndices[i] = cursor;
            endIndices[i] = cursor + size;
            cursor += size;
        }

        // 4. Dispatch search() to all servers in parallel
        SearchResult[] results = new SearchResult[numServers];
        Thread[] threads = new Thread[numServers];
        AtomicBoolean anyFailed = new AtomicBoolean(false);
        AtomicLong matchNotifiedNano = new AtomicLong(-1L);

        long overallStartNano = System.nanoTime();

        for (int i = 0; i < numServers; i++) {
            final int index = i;
            threads[index] = new Thread(() -> {
                try {
                    SearchResult result = servers[index].search(
                            taskId, targetHash, passwordLength,
                            startIndices[index], endIndices[index], threadsPerServer);
                    results[index] = result;

                    if (result != null && result.isFound()) {
                        matchNotifiedNano.compareAndSet(-1L, System.nanoTime());
                        cancelOtherServers(servers, index, taskId);
                    } else if (result == null || result.getStatus() == SearchResult.Status.FAILED) {
                        anyFailed.set(true);
                        cancelOtherServers(servers, index, taskId);
                    }
                } catch (RemoteException e) {
                    System.out.println("ERROR: Server " + (index + 1) + " failed during search ("
                            + e.getMessage() + ").");
                    anyFailed.set(true);
                    results[index] = new SearchResult(
                            taskId, SearchResult.Status.FAILED, null,
                            "Server-" + (index + 1), -1, 0, 0);
                    // Clean up surviving servers so they do not keep running unnecessarily
                    cancelOtherServers(servers, index, taskId);
                }
            });
            threads[index].start();
        }

        // 5. Bounded wait for all servers to finish or acknowledge cancellation
        long deadline = System.currentTimeMillis() + SEARCH_TIMEOUT_MS;
        boolean timedOut = false;

        for (Thread t : threads) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining > 0) {
                try {
                    t.join(remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        // Check if any server thread exceeded the bounded timeout
        for (int i = 0; i < numServers; i++) {
            if (threads[i].isAlive()) {
                timedOut = true;
                System.out.println("ERROR: Server " + (i + 1) + " timed out after "
                        + (SEARCH_TIMEOUT_MS / 1000.0) + " s.");
                try {
                    servers[i].cancel(taskId);
                } catch (RemoteException ignored) {
                    // Server may already be unreachable
                }
                threads[i].interrupt();
                if (results[i] == null) {
                    results[i] = new SearchResult(
                            taskId, SearchResult.Status.FAILED, null,
                            "Server-" + (i + 1), -1, 0, SEARCH_TIMEOUT_MS);
                }
            }
        }

        if (timedOut) {
            // Brief grace wait for cancelled threads to exit cleanly
            for (Thread t : threads) {
                try {
                    t.join(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        long overallEndNano = System.nanoTime();
        double endToEndSec = (overallEndNano - overallStartNano) / 1_000_000_000.0;

        // 6. Determine final status (FOUND vs. NOT_FOUND/EXHAUSTED vs. INCOMPLETE)
        SearchResult foundResult = null;
        long totalCandidatesChecked = 0;

        for (SearchResult r : results) {
            if (r == null || r.getStatus() == SearchResult.Status.FAILED) {
                anyFailed.set(true);
            } else {
                totalCandidatesChecked += r.getCandidatesChecked();
                if (r.isFound() && foundResult == null) {
                    foundResult = r;
                }
            }
        }

        System.out.println();
        System.out.println("=== Search Complete ===");
        if (foundResult != null) {
            System.out.println("Result status:         FOUND");
            System.out.println("Password found:        " + foundResult.getPassword());
            System.out.println("Found by server:       " + foundResult.getServerId());
            System.out.println("Found by thread:       " + foundResult.getThreadId());
        } else if (anyFailed.get() || timedOut) {
            System.out.println("Result status:         INCOMPLETE (server failure or timeout; search space not fully verified)");
        } else {
            System.out.println("Result status:         NOT_FOUND (search space exhausted)");
        }

        System.out.printf("End-to-end time:       %.4f s%n", endToEndSec);
        if (foundResult != null && numServers > 1 && matchNotifiedNano.get() > 0) {
            double terminationDelaySec = (overallEndNano - matchNotifiedNano.get()) / 1_000_000_000.0;
            System.out.printf("Termination delay:     %.4f s%n", terminationDelaySec);
        }
        System.out.println("Total candidates:      " + totalCandidatesChecked);
        if (endToEndSec > 0) {
            System.out.printf("Search throughput:     %.2f candidates/s%n", totalCandidatesChecked / endToEndSec);
        }

        System.out.println("--- Per-Server Breakdown ---");
        for (int i = 0; i < numServers; i++) {
            long assigned = endIndices[i] - startIndices[i];
            SearchResult r = results[i];
            if (r != null) {
                System.out.printf("  %s (%s:%d) | Status: %-9s | Assigned: %d | Checked: %d | Local time: %.4f s%n",
                        r.getServerId(), hosts[i], ports[i], r.getStatus(),
                        assigned, r.getCandidatesChecked(), r.getProcessingTimeMillis() / 1000.0);
            } else {
                System.out.printf("  Server-%d (%s:%d) | Status: FAILED    | Assigned: %d | Checked: 0 | Local time: N/A%n",
                        (i + 1), hosts[i], ports[i], assigned);
            }
        }
        System.out.println();
    }

    private static void cancelOtherServers(SearchService[] servers, int skipIndex, String taskId) {
        for (int j = 0; j < servers.length; j++) {
            if (j != skipIndex) {
                try {
                    servers[j].cancel(taskId);
                } catch (RemoteException e) {
                    System.out.println("WARNING: Could not send cancel to Server " + (j + 1)
                            + " (" + e.getMessage() + ").");
                }
            }
        }
    }
}