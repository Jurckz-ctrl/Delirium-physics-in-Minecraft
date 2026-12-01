package dev.ragdoll.physics;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.Set;

/** Runs JUnit in an ordinary Java process when Gradle's test worker cannot handle the game folder's path. */
public class Run {
    public static void main(String[] args) {
        if (args.length == 0 || args.length > 2 || args[0].equals("--classpath") && args.length != 2) {
            System.err.println("Usage: Run --classpath <test classes directory> | <class> [method]");
            System.exit(1);
        }

        var request = LauncherDiscoveryRequestBuilder.request();
        if (args[0].equals("--classpath")) {
            request.selectors(DiscoverySelectors.selectClasspathRoots(Set.of(Path.of(args[1]).toAbsolutePath())));
        } else if (args.length == 2) {
            request.selectors(DiscoverySelectors.selectMethod(args[0], args[1]));
        } else {
            request.selectors(DiscoverySelectors.selectClass(args[0]));
        }

        var summary = new SummaryGeneratingListener();
        var launcher = LauncherFactory.create();
        launcher.registerTestExecutionListeners(summary, new TestExecutionListener() {
            @Override
            public void executionFinished(TestIdentifier test, TestExecutionResult result) {
                if (test.isTest() && result.getStatus() == TestExecutionResult.Status.SUCCESSFUL) {
                    System.out.println("PASS " + test.getDisplayName());
                }
            }
        });
        launcher.execute(request.build());
        var counts = summary.getSummary();
        counts.printTo(new PrintWriter(System.out, true));
        counts.printFailuresTo(new PrintWriter(System.err, true));
        if (counts.getTestsFoundCount() == 0) {
            System.err.println("No matching tests");
            System.exit(1);
        }
        System.exit(counts.getTotalFailureCount() == 0 ? 0 : 1);
    }
}
