import java.util.Scanner;

/**
 * Command-line entry point for the coordinator side of Assignment 2.
 *
 * For now this class only collects and validates user input.
 * It does not yet talk to any RMI server - that comes once this
 * part is confirmed working. Where RMI calls will eventually go,
 * a placeholder comment marks the spot.
 */
public class Client {

    public static void main(String[] args) {

        Scanner scanner = new Scanner(System.in);

        while (true) {

            String md5HashValue;
            int passwordLength;
            int numServers;
            String[] serverHosts;
            int[] serverPorts;
            int threadsPerServer;

            // 1. MD5 hash value (same validation as Assignment 1)
            while (true) {
                System.out.print("Please enter the MD5 hash value (no symbols or spaces): ");
                md5HashValue = scanner.nextLine().trim();
                if (md5HashValue.matches("[a-fA-F0-9]{32}")) {
                    break;
                } else {
                    System.out.println("INVALID INPUT. The MD5 hash value must be a 32-character hexadecimal string.");
                }
            }

            // 2. Password length
            while (true) {
                try {
                    System.out.print("Please enter the password length (2-6): ");
                    passwordLength = Integer.parseInt(scanner.nextLine().trim());
                    if (passwordLength >= 2 && passwordLength <= 6) {
                        break;
                    } else {
                        System.out.println("INVALID INPUT. The password length must be within 2-6.");
                    }
                } catch (NumberFormatException e) {
                    System.out.println("INVALID INPUT. The password length must be a number.");
                }
            }

            // 3. Number of servers (1-2, per assignment spec)
            while (true) {
                try {
                    System.out.print("Please enter the number of search servers (1-2): ");
                    numServers = Integer.parseInt(scanner.nextLine().trim());
                    if (numServers >= 1 && numServers <= 2) {
                        break;
                    } else {
                        System.out.println("INVALID INPUT. The number of servers must be 1 or 2.");
                    }
                } catch (NumberFormatException e) {
                    System.out.println("INVALID INPUT. The number of servers must be a number.");
                }
            }

            // 4. Host and port for each server
            serverHosts = new String[numServers];
            serverPorts = new int[numServers];
            for (int i = 0; i < numServers; i++) {
                System.out.println("-- Server " + (i + 1) + " details --");

                while (true) {
                    System.out.print("  Host/IP (e.g. localhost or 192.168.1.5): ");
                    String host = scanner.nextLine().trim();
                    if (!host.isEmpty()) {
                        serverHosts[i] = host;
                        break;
                    } else {
                        System.out.println("  INVALID INPUT. Host cannot be empty.");
                    }
                }

                while (true) {
                    try {
                        System.out.print("  Port (e.g. 1099): ");
                        int port = Integer.parseInt(scanner.nextLine().trim());
                        if (port > 0 && port <= 65535) {
                            serverPorts[i] = port;
                            break;
                        } else {
                            System.out.println("  INVALID INPUT. Port must be between 1 and 65535.");
                        }
                    } catch (NumberFormatException e) {
                        System.out.println("  INVALID INPUT. Port must be a number.");
                    }
                }
            }

            // 5. Threads per server
            while (true) {
                try {
                    System.out.print("Please enter the number of threads per server (1-10): ");
                    threadsPerServer = Integer.parseInt(scanner.nextLine().trim());
                    if (threadsPerServer >= 1 && threadsPerServer <= 10) {
                        break;
                    } else {
                        System.out.println("INVALID INPUT. Threads per server must be within 1-10.");
                    }
                } catch (NumberFormatException e) {
                    System.out.println("INVALID INPUT. Threads per server must be a number.");
                }
            }

            // Summary of what was collected, so you can confirm the CLI works end-to-end
            System.out.println();
            System.out.println("Search request summary:");
            System.out.println("  Hash:              " + md5HashValue);
            System.out.println("  Password length:   " + passwordLength);
            System.out.println("  Number of servers: " + numServers);
            for (int i = 0; i < numServers; i++) {
                System.out.println("    Server " + (i + 1) + ": " + serverHosts[i] + ":" + serverPorts[i]);
            }
            System.out.println("  Threads per server: " + threadsPerServer);
            System.out.println();

            // ---- Placeholder ----
            // This is where the coordinator will take over next:
            //   1. Look up each server via RMI using serverHosts/serverPorts
            //   2. ping() each one
            //   3. Split the search space across servers
            //   4. Call search() on each server in parallel
            //   5. Cancel the others once one reports FOUND
            //   6. Print the final result and total time
            System.out.println("(Coordinator logic not yet implemented - this is just the CLI for now.)");
            System.out.println();

            // Ask if the user wants to run another search
            String choice;
            while (true) {
                System.out.print("Do you want to perform another search? (Y/N): ");
                choice = scanner.nextLine().trim();
                if (choice.equalsIgnoreCase("Y") || choice.equalsIgnoreCase("N")) {
                    break;
                } else {
                    System.out.println("INVALID CHOICE. Please enter Y or N.");
                }
            }

            if (choice.equalsIgnoreCase("N")) {
                System.out.println("Program terminated.");
                break;
            }

            System.out.println();
        }

        scanner.close();
    }
}