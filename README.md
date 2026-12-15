# Distributed Multithreaded MD5 Search (Java RMI)
**Course:** TMN4013 / TMT4703 — Distributed Systems (Assignment 2)

A distributed multithreaded Java RMI application that partitions a brute-force MD5 password search (95 printable ASCII characters, codes 32–126) across 1 or 2 search servers, each running 1 to 10 local worker threads.

---

## Project Files

| File | Role |
| :--- | :--- |
| `Client.java` | Command-line interface (CLI) for input validation, server configuration, and repeated search runs. |
| `Coordinator.java` | Performs RMI lookup and health checks (`ping`), static Level-1 range partitioning, parallel task dispatch, distributed cancellation, bounded timeout handling (10 minutes), and evaluation metric reporting. |
| `SearchServer.java` | RMI search server that partitions its assigned range across local worker threads (Level-2 partitioning), executes MD5 checks, counts evaluated candidates, and responds to remote cancellation. |
| `SearchService.java` | Shared Java RMI remote interface (`search`, `cancel`, `ping`). |
| `SearchResult.java` | Serializable result object carrying status (`FOUND`, `NOT_FOUND`, `CANCELLED`, `FAILED`), password, server ID, thread ID, candidate count, and local processing time. |

---

## Prerequisites

* **Java Development Kit (JDK):** JDK 11 or later (`javac` and `java` available in system `PATH`).
* **Dependencies:** None (uses standard Java libraries only).
* **Network (Configuration C only):** Both physical machines must be on the same local network (LAN/Wi-Fi) and allow inbound TCP connections on the RMI server port (e.g., `1099`) and Java RMI ephemeral ports through the OS firewall.

---

## Compilation

Open a terminal inside the source directory containing all `.java` files and compile everything with:

```bash
javac *.java
```

*(For Configuration C, copy and compile the same `.java` files on both physical machines.)*

---

## Deployment & Execution Instructions

### Server Startup Syntax
```bash
java SearchServer <port> <serverId> [hostIP]
```
* `<port>`: TCP port for the RMI registry (`1`–`65535`, e.g., `1099` or `1100`).
* `<serverId>`: Unique label for the server (e.g., `Server-1`, `Server-2`).
* `[hostIP]` *(optional, required for Configuration C)*: The machine's LAN IPv4 address. Sets `java.rmi.server.hostname` so remote clients can connect back reliably.

---

### Configuration A: 1 Machine, 1 RMI Server
Use **2 terminals** on the same machine:

* **Terminal 1 (Server-1):**
  ```bash
  java SearchServer 1099 Server-1
  ```
* **Terminal 2 (Client):**
  ```bash
  java Client
  ```
* **CLI Server Input:** `1` server → Host: `localhost`, Port: `1099`

---

### Configuration B: 1 Machine, 2 RMI Servers
Use **3 terminals** on the same machine:

* **Terminal 1 (Server-1):**
  ```bash
  java SearchServer 1099 Server-1
  ```
* **Terminal 2 (Server-2):**
  ```bash
  java SearchServer 1100 Server-2
  ```
* **Terminal 3 (Client):**
  ```bash
  java Client
  ```
* **CLI Server Input:** `2` servers → Server 1: `localhost:1099`, Server 2: `localhost:1100`

---

### Configuration C: 2 Networked Physical Machines, 1 Server per Machine

In this setup, each server runs on a **different physical computer**. One computer
also runs the client. The computers talk to each other over the network, so instead
of using `localhost`, you use each computer's **IP address**.

**Step 1 — Put both computers on the same network.**
Connect both laptops to the **same Wi-Fi** (or the same router). This is required —
if they are on different networks, they cannot find each other.

**Step 2 — Find each computer's IP address.**
On **each** computer, open a terminal and run the command for your operating system:

* **Windows:** type `ipconfig` and press Enter. Look for the line that says
  **IPv4 Address** — it looks like `192.168.1.10`.
* **macOS:** type `ipconfig getifaddr en0` and press Enter (use `en1` if nothing shows).
* **Linux:** type `hostname -I` and press Enter, and use the first address shown.

Write down both addresses. In the examples below:
* Computer 1 = `192.168.1.10`
* Computer 2 = `192.168.1.11`
(Your real numbers will be different — use your own.)

**Step 3 — Copy the code to both computers and compile on each.**
On both computers, get the project folder (e.g. `git clone` the repository) and run:
```bash
javac *.java
```

**Step 4 — Start one server on each computer, using that computer's own IP address
as the third input.**

* On **Computer 1** (`192.168.1.10`):
  ```bash
  java SearchServer 1099 Server-1 192.168.1.10
  ```
* On **Computer 2** (`192.168.1.11`):
  ```bash
  java SearchServer 1099 Server-2 192.168.1.11
  ```
Both can use port `1099` because they are on different computers. The IP address at
the end is important — it tells the other computer how to connect back.

**Step 5 — Start the client on Computer 1.**
```bash
java Client
```

**Step 6 — When the client asks for server details, enter the IP addresses (not
`localhost`):**
* Number of servers: `2`
* Server 1 → Host: `192.168.1.10`, Port: `1099`
* Server 2 → Host: `192.168.1.11`, Port: `1099`

---

> **If the client cannot connect across the two computers, check these two things first:**
>
> 1. **Firewall:** Windows often blocks the connection. On each computer, allow
>    Java through Windows Defender Firewall on the **Private** network profile.
> 2. **Network blocking:** Some Wi-Fi networks (especially campus or public Wi-Fi)
>    block computers from talking directly to each other. If the firewall is open
>    and it still won't connect, use a **phone hotspot** or a **home router** instead.
>
> **Tip:** Before running the real timed experiments, do one quick 2-character search
> first to confirm the two computers connect. Fix any network issue now, not later.

---

## CLI Inputs & Reported Metrics

When running `java Client`, enter:
1. **MD5 hash:** 32-character hexadecimal string (no spaces or symbols).
2. **Password length:** Integer from `2` to `6`.
3. **Number of search servers:** `1` or `2`.
4. **Server host/IP and port** for each server.
5. **Threads per server:** Integer from `1` to `10`.

After each search completes, the Coordinator displays:
* **Result status:** `FOUND`, `NOT_FOUND (search space exhausted)`, or `INCOMPLETE (server failure or timeout)`.
* **Match details (if found):** Matching password, winning `Server ID`, and `Thread ID`.
* **Timing & throughput:** End-to-end time (seconds), termination delay (seconds, for multi-server matches), total candidates checked, and search throughput (candidates/s).
* **Per-Server Breakdown:** Each server's status, assigned workload, actual candidates evaluated (including cancellation work), and local processing time (seconds).

---

## Verification & Failure Testing

* **Complete coverage & uneven splits:** Search a non-existent hash (e.g., `00000000000000000000000000000000`), length `2`, `2` servers, `3` threads. Total checked candidates should equal `9025` (`4513 + 4512`) with status `NOT_FOUND`.
* **Server unavailable at startup:** Enter a port with no running server (e.g., `1101`). The client reports an unreachable server and `Status: INCOMPLETE` without crashing.
* **Mid-search server failure:** Start a 5-character search across 2 servers and press `Ctrl + C` in one server's terminal during execution. The Coordinator cancels the surviving server and reports `Result status: INCOMPLETE`.

---

## Stopping the Application

* Enter `N` at the Client's `Do you want to perform another search? (Y/N):` prompt to exit cleanly.
* Press `Ctrl + C` in each `SearchServer` terminal to shut down the servers.