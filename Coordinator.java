import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.UUID;

/**
 * Looks up every search server over RMI, splits the search space between
 * them, runs the search on all of them at the same time, and cancels the
 * others as soon as one reports a match.
 */
public class Coordinator {

    private static final String SERVICE_NAME = "SearchService";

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
                        + " (" + e.getMessage() + "). Aborting this search.");
                return;
            }
        }

        // 2. Health check every server before committing to a full search
        for (int i = 0; i < numServers; i++) {
            try {
                servers[i].ping();
            } catch (RemoteException e) {
                System.out.println("ERROR: Server " + (i + 1) + " at " + hosts[i] + ":" + ports[i]
                        + " did not respond to ping. Aborting this search.");
                return;
            }
        }

        // 3. Work out the total search space and split it across the servers
        //    (same chunkSize/remainder idea as Assignment 1, one level up)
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

        // 4. Call search() on every server at the same time.
        //    Each call blocks until that server finishes or is cancelled,
        //    so each server gets its own coordinator-side thread to wait in.
        SearchResult[] results = new SearchResult[numServers];
        Thread[] threads = new Thread[numServers];

        long overallStart = System.currentTimeMillis();

        for (int i = 0; i < numServers; i++) {
            final int index = i;
            threads[index] = new Thread(() -> {
                try {
                    SearchResult result = servers[index].search(
                            taskId, targetHash, passwordLength,
                            startIndices[index], endIndices[index], threadsPerServer);
                    results[index] = result;

                    // As soon as one server reports FOUND, tell every other server to stop
                    if (result.isFound()) {
                        for (int j = 0; j < numServers; j++) {
                            if (j != index) {
                                try {
                                    servers[j].cancel(taskId);
                                } catch (RemoteException e) {
                                    System.out.println("WARNING: Could not send cancel to server " + (j + 1)
                                            + " (" + e.getMessage() + ").");
                                }
                            }
                        }
                    }
                } catch (RemoteException e) {
                    System.out.println("ERROR: Server " + (index + 1) + " failed during search ("
                            + e.getMessage() + ").");
                    results[index] = new SearchResult(taskId, SearchResult.Status.FAILED, null,
                            "Server" + (index + 1), -1, 0, 0);
                }
            });
            threads[index].start();
        }

        // 5. Wait for every server to finish (found, not found, cancelled, or failed)
        for (Thread t : threads) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        long overallElapsed = System.currentTimeMillis() - overallStart;

        // 6. Work out and print the final outcome
        SearchResult foundResult = null;
        for (SearchResult r : results) {
            if (r != null && r.isFound()) {
                foundResult = r;
                break;
            }
        }

        System.out.println();
        System.out.println("=== Search complete ===");
        if (foundResult != null) {
            System.out.println("Password found:    " + foundResult.getPassword());
            System.out.println("Found by server:   " + foundResult.getServerId());
            System.out.println("Found by thread:   " + foundResult.getThreadId());
        } else {
            System.out.println("Password not found within the assigned search space.");
        }
        System.out.println("Total end-to-end time: " + overallElapsed + " ms");
        System.out.println();
    }
}