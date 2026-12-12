import java.rmi.Remote;
import java.rmi.RemoteException;

public interface SearchService extends Remote {

    // Starts a multithreaded search on this server for indices [startIndex, endIndex)
    SearchResult search(String taskId,
                        String targetHash,
                        int passwordLength,
                        long startIndex,
                        long endIndex,
                        int numThreads) throws RemoteException;

    // Tells this server to immediately stop all local worker threads for this task
    void cancel(String taskId) throws RemoteException;

    // Quick health check to verify the server is reachable before starting
    boolean ping() throws RemoteException;
}