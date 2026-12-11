package desktop;

import application.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Local desktop child entry point. Each UTF-8 input line receives one flushed JSON reply. */
public final class DesktopMain {
    private static final long SAVE_SHUTDOWN_SECONDS = 15;

    private final DesktopBridge bridge;
    private final ExecutorService owner;

    DesktopMain(DesktopBridge bridge, ExecutorService owner) {
        this.bridge = bridge;
        this.owner = owner;
    }

    public static void main(String[] args) throws IOException {
        launch(Executors::newSingleThreadExecutor);
    }

    static void launch(Supplier<ExecutorService> newSerialExecutor) throws IOException {
        Path directory = Path.of(System.getProperty("cs380.profileDirectory",
                Path.of(System.getProperty("user.home"), ".cs380-holdem").toString()));
        ExecutorService owner = newSerialExecutor.get();
        ExecutorService storage = newSerialExecutor.get();
        BotComputer computer = new BotComputer();
        BotWorker worker = BotWorker.interruptible(computer::decide, owner::execute);
        DesktopBridge bridge = DesktopBridge.open(directory, Instant::now, worker, storage, owner);
        DesktopMain engine = new DesktopMain(bridge, owner);
        try (BufferedReader input = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8));
                BufferedWriter output = new BufferedWriter(
                        new OutputStreamWriter(System.out, StandardCharsets.UTF_8))) {
            engine.serve(input, output);
        } finally {
            engine.finish(storage);
        }
    }

    void finish(ExecutorService storage) throws IOException {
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

    void serve(BufferedReader input, BufferedWriter output) throws IOException {
        Optional<String> line = Optional.ofNullable(input.readLine());
        while (line.isPresent()) {
            String request = line.orElseThrow();
            String reply = respondOnOwner(request);
            output.write(reply);
            output.newLine();
            output.flush();
            line = Optional.ofNullable(input.readLine());
        }
    }

    private String respondOnOwner(String request) throws IOException {
        try {
            return awaitOwner(owner.submit(() -> bridge.respond(request)));
        } catch (RejectedExecutionException stopped) {
            throw new IOException("The desktop owner is closed.", stopped);
        }
    }

    private <T> T awaitOwner(Future<T> command) throws IOException {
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
