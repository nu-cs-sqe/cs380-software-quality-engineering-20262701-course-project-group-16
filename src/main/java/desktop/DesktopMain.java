package desktop;

import application.BotComputer;
import application.BotWorker;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Local desktop child entry point. Each UTF-8 input line receives one flushed JSON reply. */
public final class DesktopMain {
    private static final long SAVE_SHUTDOWN_SECONDS = 15;

    private DesktopMain() { }

    public static void main(String[] args) throws IOException {
        Path directory = Path.of(System.getProperty("cs380.profileDirectory",
                Path.of(System.getProperty("user.home"), ".cs380-holdem").toString()));
        ExecutorService owner = Executors.newSingleThreadExecutor();
        ExecutorService storage = Executors.newSingleThreadExecutor();
        BotComputer computer = new BotComputer();
        BotWorker worker = BotWorker.interruptible(computer::decide, owner::execute);
        DesktopBridge bridge = new DesktopBridge(directory, Instant::now, worker, storage, owner);
        try (BufferedReader input = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8));
                BufferedWriter output = new BufferedWriter(
                        new OutputStreamWriter(System.out, StandardCharsets.UTF_8))) {
            serve(bridge, input, output, owner);
        } finally {
            finish(bridge, owner, storage);
        }
    }

    private static void finish(DesktopBridge bridge, ExecutorService owner, ExecutorService storage)
            throws IOException {
        try {
            awaitOwner(owner.submit(bridge::close));
            storage.shutdown();
            try {
                if (!storage.awaitTermination(SAVE_SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
                    throw new IOException("The game engine is still saving a hand.");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Waiting for the game's last save was interrupted.",
                        interrupted);
            }
        } finally {
            storage.shutdownNow();
            owner.shutdown();
        }
    }

    static void serve(DesktopBridge bridge, BufferedReader input, BufferedWriter output,
            ExecutorService owner) throws IOException {
        Optional<String> line = Optional.ofNullable(input.readLine());
        while (line.isPresent()) {
            String request = line.orElseThrow();
            String reply = respondOnOwner(bridge, owner, request);
            output.write(reply);
            output.newLine();
            output.flush();
            line = Optional.ofNullable(input.readLine());
        }
    }

    private static String respondOnOwner(DesktopBridge bridge, ExecutorService owner,
            String request) throws IOException {
        try {
            return awaitOwner(owner.submit(() -> bridge.respond(request)));
        } catch (RejectedExecutionException stopped) {
            throw new IOException("The desktop owner is closed.", stopped);
        }
    }

    private static <T> T awaitOwner(Future<T> command) throws IOException {
        try {
            return command.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("The desktop connection was interrupted.", interrupted);
        } catch (ExecutionException stopped) {
            throw new IOException("The desktop owner could not complete a request.", stopped);
        }
    }
}
