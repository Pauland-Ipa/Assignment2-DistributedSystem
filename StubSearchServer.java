import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TEMPORARY testing stub - NOT the real search server.
 *
 * This exists only so the coordinator can be built and tested
 * before Charleston's real SearchService implementation is ready.
 * It implements the same interface, so the coordinator cannot tell
 * the difference - replace this with the real server once it exists.
 *
 * It does not actually search anything. It just waits for a bit
 * (pretending to work) and then returns either FOUND or NOT_FOUND,
 * depending on how it was started, so you can test both outcomes
 * and the cancellation path.
 */
public class StubSearchServer implements SearchService {

    private final String serverId;
    private final boolean simulateFound;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public StubSearchServer(String serverId, boolean simulateFound) {
        this.serverId = serverId;
        this.simulateFound = simulateFound;
    }

    @Override
    public SearchResult search(String taskId, String targetHash, int passwordLength,
                                long startIndex, long endIndex, int numThreads) throws RemoteException {

        System.out.println("[" + serverId + "] Received task " + taskId
                + " for range [" + startIndex + ", " + endIndex + ") - " + numThreads + " threads (stub, not a real search).");

        long start = System.currentTimeMillis();
        cancelled.set(false);

        try {
            // Pretend to work for up to 5 seconds, checking every 100ms for cancellation
            for (int i = 0; i < 50; i++) {
                if (cancelled.get()) {
                    long elapsed = System.currentTimeMillis() - start;
                    System.out.println("[" + serverId + "] Task " + taskId + " cancelled.");
                    return new SearchResult(taskId, SearchResult.Status.CANCELLED, null, serverId, -1, 0, elapsed);
                }
                Thread.sleep(100);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        long elapsed = System.currentTimeMillis() - start;

        if (simulateFound) {
            System.out.println("[" + serverId + "] Task " + taskId + " - simulating FOUND.");
            return new SearchResult(taskId, SearchResult.Status.FOUND, "TEST", serverId, 1,
                    endIndex - startIndex, elapsed);
        } else {
            System.out.println("[" + serverId + "] Task " + taskId + " - simulating NOT_FOUND.");
            return new SearchResult(taskId, SearchResult.Status.NOT_FOUND, null, serverId, -1,
                    endIndex - startIndex, elapsed);
        }
    }

    @Override
    public void cancel(String taskId) throws RemoteException {
        System.out.println("[" + serverId + "] Cancel requested for task " + taskId);
        cancelled.set(true);
    }

    @Override
    public boolean ping() throws RemoteException {
        return true;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Usage: java StubSearchServer <port> <serverId> [found]");
            System.out.println("  Add 'found' as a third argument to make this stub report FOUND instead of NOT_FOUND.");
            return;
        }

        int port = Integer.parseInt(args[0]);
        String serverId = args[1];
        boolean simulateFound = args.length > 2 && args[2].equalsIgnoreCase("found");

        StubSearchServer server = new StubSearchServer(serverId, simulateFound);
        SearchService stub = (SearchService) UnicastRemoteObject.exportObject(server, 0);

        Registry registry = LocateRegistry.createRegistry(port);
        registry.rebind("SearchService", stub);

        System.out.println(serverId + " (stub) ready on port " + port
                + (simulateFound ? " - will report FOUND" : " - will report NOT_FOUND"));
    }
}