package org.navneev;

import org.apache.lucene.store.IOContext;
import org.apache.lucene.store.IndexInput;
import org.apache.lucene.store.MMapDirectory;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Huge shoutout to https://github.com/0ctopus13prime for the initial code that inspired this example.
 */


/**
 * This class demonstrates the issue with Lucene's MMapDirectory and shared arenas.
 * It opens two files in a loop, which keeps the shared arena alive, preventing memory release.
 * <br><br>
 * 
 * To run this code do:
 * <code>./gradlew run  --args="3000"</code>
 * This will run the main method with 3000 iterations.
 * You can adjust the number of iterations as needed.
 * <br><br>
 * If you want to change the lucene version use or max permits per shared arena use the following command:
 * <br><br>
  * <code>./gradlew run  -Dlucene.version=<version> -Dorg.apache.lucene.store.MMapDirectory.sharedArenaMaxPermits=<max_permits> --args="3000" </code>
 * where <version> is the Lucene version you want to use (e.g., 9.12.0, 10.2.0, etc.).
 * <br><br>
 * The <max_permits> is the maximum number of shared arenas that can be created.
 * The default value is 1, which means only one shared arena can be created.
 * If you want to allow more shared arenas, you can increase this value. or not set it to ensure that it picks default value.
 * 
 * <b>Note: Ensure that you are using JDK21 or later, as this code uses features that are not available in earlier versions.</b
 * <br><br>
 * Note: This code is intended to demonstrate a memory leak issue with Lucene's MMapDirectory. <br><br>
 * It is not a production-ready code and should be used for testing purposes only. <br><br>
 * The memory leak occurs because the shared arena is not released until the last reference to it is closed. <br><br>
 * In this case, the last reference is held by the first IndexInput opened for fileName1. <br><br>
 * The second IndexInput opened for fileName2 does not release the shared arena until the first one is closed.<br><br>
 *
 * To observe the memory leak, you can run the following command in a separate terminal: <br><br>
 * <code> while true; do echo '###############'; cat /proc/<pid>/maps | grep '2GB'; sleep 2; done </code>
 * Replace <pid> with the process ID of the running Java application. <br><br>
 * This will print the memory mappings of the process every 2 seconds, 
 * allowing you to see the memory usage and the shared arena entries. <br><br>
 */
public class Main {
    public static void main(final String... args) throws Exception {

        if(args.length < 1) {
            System.out.println("Usage: ./gradlew run --args=\"<number_of_iterations>\"");
            System.exit(1);
        }

        int numberOfIterations = Integer.parseInt(args[0]);
        // Print PID
        long pid = ProcessHandle.current().pid();
        System.out.println("PID: " + pid);
        System.out.println("while true; do echo '###############'; cat /proc/" + pid + "/maps | grep '2GB'; sleep 2; done");
        System.out.println("********* Lucene Version: " + org.apache.lucene.util.Version.LATEST.toString() + " *********");

        // Define Lucene directory
        String dirPath = "test-directory";
        String fileName1 = "_9z_2GB_0.fdt";
        String fileName2 = "_9z_2GB_1.fdt";
        MMapDirectory dir = new MMapDirectory(Path.of(dirPath));
        // This allows files to FD to be closed since there is no grouping function.
        //dir.setGroupingFunction(MMapDirectory.NO_GROUPING);

        // Load one file. This will create a shared arena inside.
        IndexInput in = dir.openInput(fileName1, IOContext.DEFAULT);
        touchAll(in);

        // Now, try to open another file, load all then close index input.
        // Just one glance, this code looks like mapping one file at the beginning
        // and when `close` is called, it unmap the file.
        // BUT IT IS NOT!! Because, a shared arena is being used inside,
        // unless `in` is closed, the shared arena being used is still alive!
        // Therefore, even `fileName2` is closed, this process will maintain a list of mapped entries.
        for (int i = 0 ; i < numberOfIterations ; ++i) {
            try (IndexInput in2 = dir.openInput(fileName2, IOContext.DEFAULT)) {
                touchAll(in2);
            }
            System.out.println("Iteration: " + (i + 1) + " completed. Sleeping for 5 seconds...");
            // Doing any sleep or gc doesn't help in this case.
            // The shared arena is still alive and the memory is not released.
            // Uncomment the following lines to see the effect of sleep and gc.
            // Thread.sleep(5000); // Sleep for 5 second to simulate some processing
            // System.gc();
        }
        System.out.println("All iterations completed.");
        Thread.sleep(50000); // Sleep for 50 seconds to allow time for GC to run
        System.out.println("Closing index input for file: " + fileName1);
        // Close the index input for the first file.
        // This will release the memory because this was the last reference to the shared arena.
        // If you comment this line, the memory will not be released until the process exits.
        in.close();
        System.out.println("Index input for file: " + fileName1 + " closed.");
        Thread.sleep(50000); // Sleep for 50 seconds to allow time for GC to run
        dir.close();
    }

    /**
     * This method touches all bytes in the IndexInput to ensure that the file is fully mapped.
     * It does not read the content, just seeks to the end and iterates through all bytes.
     *
     * @param in The IndexInput to touch.
     * @throws IOException If an I/O error occurs.
     */
    private static void touchAll(IndexInput in) throws IOException {
        in.seek(0);
        long len = in.length();
        while (len > 0) {
            in.readByte();
            --len;
        }
    }
}
