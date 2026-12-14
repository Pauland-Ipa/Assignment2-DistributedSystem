import java.math.BigInteger;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class SearchServer implements SearchService {

    private static final String SERVICE_NAME = "SearchService";
    private final String serverId;

    // Tracks cancellation per taskId so a late cancel never affects the next search run
    private final ConcurrentHashMap<String, AtomicBoolean> taskCancelFlags = new ConcurrentHashMap<>();

    public SearchServer(String serverId) {
        this.serverId = serverId;
    }

    @Override
    public SearchResult search(String taskId,
                               String targetHash,
                               int passwordLength,
                               long startIndex,
                               long endIndex,
                               int numThreads) throws RemoteException {

        // Validate remote inputs safely so invalid requests never crash the server
        if (taskId == null || taskId.isEmpty()
                || targetHash == null || !targetHash.matches("[a-fA-F0-9]{32}")
                || passwordLength < 2 || passwordLength > 6
                || numThreads < 1 || numThreads > 10
                || startIndex < 0 || endIndex < startIndex) {
            System.out.println("[" + serverId + "] Rejected invalid search request for task " + taskId);
            return new SearchResult(taskId, SearchResult.Status.FAILED, null, serverId, -1, 0, 0);
        }

        long totalRange = endIndex - startIndex;
        if (totalRange == 0) {
            return new SearchResult(taskId, SearchResult.Status.NOT_FOUND, null, serverId, -1, 0, 0);
        }

        System.out.printf("[%s] Task %s started | Range: [%d, %d) (%d candidates) | Threads: %d%n",
                serverId, taskId, startIndex, endIndex, totalRange, numThreads);

        // Fresh per-search state (guarantees clean reset between repeated experiment runs)
        AtomicBoolean cancelled = taskCancelFlags.computeIfAbsent(taskId, k -> new AtomicBoolean(false));
        AtomicBoolean found = new AtomicBoolean(false);
        AtomicReference<String> foundPassword = new AtomicReference<>(null);
        AtomicInteger foundThreadId = new AtomicInteger(-1);
        AtomicLong candidatesChecked = new AtomicLong(0);

        long startNano = System.nanoTime();

        try {
            // Level-2 partitioning: split [startIndex, endIndex) across numThreads
            // Handles uneven divisions identically to Assignment 1
            long chunkSize = totalRange / numThreads;
            long remainder = totalRange % numThreads;

            Thread[] workers = new Thread[numThreads];
            long cursor = startIndex;

            for (int t = 0; t < numThreads; t++) {
                long size = chunkSize + (t < remainder ? 1 : 0);
                long threadStart = cursor;
                long threadEnd = cursor + size; // exclusive: [threadStart, threadEnd)
                cursor += size;

                final int threadId = t + 1;
                workers[t] = new Thread(() -> searchRange(
                        threadStart, threadEnd, passwordLength, targetHash, threadId,
                        found, cancelled, foundPassword, foundThreadId, candidatesChecked
                ));
                workers[t].start();
            }

            // Wait for all local worker threads to stop before reporting final time and count
            for (Thread worker : workers) {
                try {
                    worker.join();
                } catch (InterruptedException e) {
                    cancelled.set(true);
                    Thread.currentThread().interrupt();
                }
            }
        } finally {
            taskCancelFlags.remove(taskId);
        }

        long elapsedMillis = (System.nanoTime() - startNano) / 1_000_000L;
        long totalAttempts = candidatesChecked.get();

        if (found.get()) {
            System.out.printf("[%s] Task %s FOUND '%s' by Thread %d | Checked: %d | Time: %d ms%n",
                    serverId, taskId, foundPassword.get(), foundThreadId.get(), totalAttempts, elapsedMillis);
            return new SearchResult(
                    taskId, SearchResult.Status.FOUND, foundPassword.get(),
                    serverId, foundThreadId.get(), totalAttempts, elapsedMillis);
        } else if (cancelled.get()) {
            System.out.printf("[%s] Task %s CANCELLED | Checked: %d | Time: %d ms%n",
                    serverId, taskId, totalAttempts, elapsedMillis);
            return new SearchResult(
                    taskId, SearchResult.Status.CANCELLED, null,
                    serverId, -1, totalAttempts, elapsedMillis);
        } else {
            System.out.printf("[%s] Task %s NOT_FOUND (exhausted) | Checked: %d | Time: %d ms%n",
                    serverId, taskId, totalAttempts, elapsedMillis);
            return new SearchResult(
                    taskId, SearchResult.Status.NOT_FOUND, null,
                    serverId, -1, totalAttempts, elapsedMillis);
        }
    }

    /**
     * Assignment 1 brute-force logic (ASCII 32-126, deterministic base-95 order),
     * adapted for an exclusive [start, end) range and remote cancellation.
     */
    private void searchRange(long start, long end, int pwLength, String targetHash, int threadId,
                             AtomicBoolean found, AtomicBoolean cancelled,
                             AtomicReference<String> foundPassword, AtomicInteger foundThreadId,
                             AtomicLong candidatesChecked) {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }

        char[] guess = new char[pwLength];
        long localAttempts = 0;

        for (long i = start; i < end && !found.get() && !cancelled.get(); i++) {
            long temp = i;
            for (int j = pwLength - 1; j >= 0; j--) {
                guess[j] = (char) (32 + (temp % 95));
                temp /= 95;
            }

            String guessStr = new String(guess);
            String guessHash = computeMd5(md, guessStr);
            localAttempts++;

            if (guessHash.equalsIgnoreCase(targetHash)) {
                if (found.compareAndSet(false, true)) {
                    foundPassword.set(guessStr);
                    foundThreadId.set(threadId);
                }
                break;
            }
        }

        // Record all candidates checked by this thread (including work done before stopping)
        candidatesChecked.addAndGet(localAttempts);
    }

    private String computeMd5(MessageDigest md, String input) {
        md.reset();
        byte[] digest = md.digest(input.getBytes());
        BigInteger no = new BigInteger(1, digest);
        String hashtext = no.toString(16);
        while (hashtext.length() < 32) {
            hashtext = "0" + hashtext;
        }
        return hashtext;
    }

    @Override
    public void cancel(String taskId) throws RemoteException {
        System.out.println("[" + serverId + "] Cancel received for task " + taskId);
        AtomicBoolean flag = taskCancelFlags.get(taskId);
        if (flag != null) {
            flag.set(true);
        }
    }

    @Override
    public boolean ping() throws RemoteException {
        return true;
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.out.println("Usage: java SearchServer <port> <serverId> [hostnameOrIP]");
            System.out.println("  Example (local):   java SearchServer 1099 Server-1");
            System.out.println("  Example (network): java SearchServer 1099 Server-1 192.168.1.5");
            return;
        }

        try {
            int port = Integer.parseInt(args[0]);
            if (port <= 0 || port > 65535) {
                System.out.println("ERROR: Port must be between 1 and 65535.");
                return;
            }
            String serverId = args[1];

            // Optional 3rd argument for Config C (two networked physical machines)
            if (args.length >= 3 && !args[2].trim().isEmpty()) {
                String hostIp = args[2].trim();
                System.setProperty("java.rmi.server.hostname", hostIp);
                System.out.println("[" + serverId + "] Bound RMI hostname to " + hostIp);
            }

            SearchServer server = new SearchServer(serverId);
            SearchService stub = (SearchService) UnicastRemoteObject.exportObject(server, 0);

            Registry registry = LocateRegistry.createRegistry(port);
            registry.rebind(SERVICE_NAME, stub);

            System.out.println("[" + serverId + "] Ready and listening on port " + port + "...");
        } catch (NumberFormatException e) {
            System.out.println("ERROR: Port must be a valid integer.");
        } catch (Exception e) {
            System.out.println("ERROR: Failed to start SearchServer: " + e.getMessage());
            e.printStackTrace();
        }
    }
}