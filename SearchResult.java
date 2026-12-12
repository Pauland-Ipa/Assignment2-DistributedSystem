import java.io.Serializable;

/**
 * Holds the outcome of a search task carried out by one server,
 * returned to the coordinator over RMI.
 *
 * Must implement Serializable because RMI needs to convert this
 * object into bytes to send it back across the network.
 */
public class SearchResult implements Serializable {

    // Keeps serialization compatible if the class changes later.
    private static final long serialVersionUID = 1L;

    public enum Status {
        FOUND,        // password was found by this server
        NOT_FOUND,    // this server finished its whole range without finding it
        CANCELLED,    // this server was told to stop early (another server found it)
        FAILED        // this server could not complete the task (error/timeout)
    }

    private final String taskId;
    private final Status status;
    private final String password;       // null unless status == FOUND
    private final String serverId;       // which server produced this result
    private final int threadId;          // which local thread found it (-1 if not applicable)
    private final long candidatesChecked; // how many guesses this server actually tried
    private final long processingTimeMillis; // this server's own local elapsed time

    public SearchResult(String taskId,
                         Status status,
                         String password,
                         String serverId,
                         int threadId,
                         long candidatesChecked,
                         long processingTimeMillis) {
        this.taskId = taskId;
        this.status = status;
        this.password = password;
        this.serverId = serverId;
        this.threadId = threadId;
        this.candidatesChecked = candidatesChecked;
        this.processingTimeMillis = processingTimeMillis;
    }

    public String getTaskId() {
        return taskId;
    }

    public Status getStatus() {
        return status;
    }

    public String getPassword() {
        return password;
    }

    public String getServerId() {
        return serverId;
    }

    public int getThreadId() {
        return threadId;
    }

    public long getCandidatesChecked() {
        return candidatesChecked;
    }

    public long getProcessingTimeMillis() {
        return processingTimeMillis;
    }

    public boolean isFound() {
        return status == Status.FOUND;
    }

    @Override
    public String toString() {
        return "SearchResult{" +
                "taskId='" + taskId + '\'' +
                ", status=" + status +
                ", password='" + password + '\'' +
                ", serverId='" + serverId + '\'' +
                ", threadId=" + threadId +
                ", candidatesChecked=" + candidatesChecked +
                ", processingTimeMillis=" + processingTimeMillis +
                '}';
    }
}