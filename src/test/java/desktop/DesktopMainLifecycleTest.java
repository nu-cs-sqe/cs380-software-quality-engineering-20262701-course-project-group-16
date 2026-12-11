package desktop;

import application.BotComputer;
import application.BotWorker;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Isolated("The launcher reads the process streams and profile-directory property.")
class DesktopMainLifecycleTest {
    private static final String PROFILE_DIRECTORY = "cs380.profileDirectory";
    private static final int TEST_WAIT_SECONDS = 5;

    @TempDir Path directory;
    private final List<DeadlinePool> pools = new ArrayList<>();

    @AfterEach
    void stopTestWorkers() throws InterruptedException {
        pools.forEach(ExecutorService::shutdownNow);
        for (DeadlinePool pool : pools) {
            assertTrue(pool.joinWorkers(), "A launcher worker failed to terminate");
        }
    }

    @Test
    void mainReportsTheInvalidConfiguredProfileDirectory() {
        Optional<String> previous = Optional.ofNullable(System.getProperty(PROFILE_DIRECTORY));
        String invalidPath = "room\0database";
        try {
            System.setProperty(PROFILE_DIRECTORY, invalidPath);
            InvalidPathException error = assertThrows(InvalidPathException.class,
                    () -> DesktopMain.main(new String[0]));
            assertEquals(invalidPath, error.getInput());
        } finally {
            restoreProfileDirectory(previous);
        }
    }

    @Test
    void launcherRepliesOnThePipeAndReleasesItsWorkersAtEof() throws IOException {
        InputStream originalInput = System.in;
        PrintStream originalOutput = System.out;
        Optional<String> previous = Optional.ofNullable(System.getProperty(PROFILE_DIRECTORY));
        byte[] commands = "{\"op\":\"profiles\"}\n".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(replies, true, StandardCharsets.UTF_8)) {
            System.setProperty(PROFILE_DIRECTORY, directory.toString());
            System.setIn(new ByteArrayInputStream(commands));
            System.setOut(output);

            DesktopMain.launch(this::newPool);
        } finally {
            System.setOut(originalOutput);
            System.setIn(originalInput);
            restoreProfileDirectory(previous);
        }

        String reply = replies.toString(StandardCharsets.UTF_8);
        JsonObject envelope = JsonParser.parseString(reply).getAsJsonObject();
        assertTrue(envelope.get("ok").getAsBoolean());
        assertEquals(0, envelope.getAsJsonArray("data").size());
        for (DeadlinePool pool : pools) {
            assertTrue(pool.isShutdown(), "EOF must release every launcher executor");
        }
    }

    private void restoreProfileDirectory(Optional<String> previous) {
        previous.ifPresentOrElse(value -> System.setProperty(PROFILE_DIRECTORY, value),
                () -> System.clearProperty(PROFILE_DIRECTORY));
    }

    @Test
    void shutdownDrainsAnAcceptedWriteBeforeReleasingTheOwner()
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        DeadlinePool owner = newPool();
        CountDownLatch diskReady = new CountDownLatch(1);
        DeadlinePool storage = new DeadlinePool() {
            @Override public boolean awaitTermination(long timeout, TimeUnit unit)
                    throws InterruptedException {
                diskReady.countDown();
                return isShutdown() && joinWorkers();
            }
        };
        pools.add(storage);
        Path receipt = directory.resolve("saved-hand");
        Future<String> publication = storage.submit(() -> {
            diskReady.await();
            Files.writeString(receipt, "paid");
            Future<String> onOwner = owner.submit(() -> Files.readString(receipt));
            return onOwner.get(TEST_WAIT_SECONDS, TimeUnit.SECONDS);
        });
        DesktopMain engine = engine(owner, storage);

        engine.finish(storage);

        assertTrue(publication.isDone());
        assertEquals("paid", publication.get(TEST_WAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(storage.isTerminated());
        assertTrue(owner.isShutdown());
    }

    @Test
    void unfinishedWriteAtTheDeadlineIsReportedAndInterrupted()
            throws InterruptedException, ExecutionException, TimeoutException {
        DeadlinePool owner = newPool();
        DeadlinePool storage = newPool();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<Boolean> interruptedWrite = storage.submit(() -> {
            writing.countDown();
            try {
                release.await();
                return false;
            } catch (InterruptedException stopped) {
                return true;
            }
        });
        DesktopMain engine = engine(owner, storage);
        try {
            assertTrue(writing.await(TEST_WAIT_SECONDS, TimeUnit.SECONDS));
            IOException failure = assertThrows(IOException.class, () -> engine.finish(storage));

            assertEquals("The game engine is still saving a hand.", failure.getMessage());
            assertTrue(interruptedWrite.get(TEST_WAIT_SECONDS, TimeUnit.SECONDS));
            assertTrue(owner.isShutdown());
        } finally {
            release.countDown();
        }
    }

    @Test
    void interruptedSaveDrainPreservesTheInterruptAndReleasesBothWorkers() {
        DeadlinePool owner = newPool();
        InterruptedException interrupt = new InterruptedException("Waiting for storage");
        DeadlinePool storage = new DeadlinePool() {
            @Override public boolean awaitTermination(long timeout, TimeUnit unit)
                    throws InterruptedException {
                throw interrupt;
            }
        };
        pools.add(storage);
        DesktopMain engine = engine(owner, storage);
        try {
            IOException failure = assertThrows(IOException.class, () -> engine.finish(storage));

            assertEquals("Waiting for the game's last save was interrupted.", failure.getMessage());
            assertSame(interrupt, failure.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(storage.isShutdown());
            assertTrue(owner.isShutdown());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void interruptedOwnerWaitPreservesTheInterruptAndReleasesBothWorkers()
            throws InterruptedException, ExecutionException, TimeoutException {
        DeadlinePool owner = newPool();
        DeadlinePool storage = newPool();
        CountDownLatch release = new CountDownLatch(1);
        Future<Boolean> acceptedWork = owner.submit(() -> {
            release.await();
            return true;
        });
        DesktopMain engine = engine(owner, storage);
        try {
            Thread.currentThread().interrupt();
            IOException failure = assertThrows(IOException.class, () -> engine.finish(storage));

            assertEquals("The desktop connection was interrupted.", failure.getMessage());
            assertInstanceOf(InterruptedException.class, failure.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(storage.isShutdown());
            assertTrue(owner.isShutdown());
        } finally {
            Thread.interrupted();
            release.countDown();
        }
        assertTrue(acceptedWork.get(TEST_WAIT_SECONDS, TimeUnit.SECONDS));
    }

    private DeadlinePool newPool() {
        DeadlinePool pool = new DeadlinePool();
        pools.add(pool);
        return pool;
    }

    private DesktopMain engine(ExecutorService owner, ExecutorService storage) {
        BotComputer computer = new BotComputer();
        BotWorker bots = BotWorker.interruptible(computer::decide, owner::execute);
        DesktopBridge bridge = DesktopBridge.open(directory, Instant::now, bots, storage, owner);
        return new DesktopMain(bridge, owner);
    }

    /** Observe the real pool at the drain deadline without waiting for wall-clock expiry. */
    private static class DeadlinePool extends ScheduledThreadPoolExecutor {
        DeadlinePool() { super(1); }

        @Override public boolean awaitTermination(long timeout, TimeUnit unit)
                throws InterruptedException {
            return super.awaitTermination(0, TimeUnit.NANOSECONDS);
        }

        boolean joinWorkers() throws InterruptedException {
            return super.awaitTermination(TEST_WAIT_SECONDS, TimeUnit.SECONDS);
        }
    }
}
