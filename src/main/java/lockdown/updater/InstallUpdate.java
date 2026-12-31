package lockdown.updater;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Standalone JDK process. Never writes to a loaded mod JAR. */
public final class InstallUpdate {
    public static void main(String[] args) throws Exception {
        Path current = Path.of(args[0]).toRealPath();
        Path stage = Path.of(args[1]).toRealPath();
        Path directory = stage.getParent();
        Path signal = directory.resolve("started.txt");
        Path backup = directory.resolve("previous.jar");
        String version = args[2];
        var build = SignedRelease.verify(Files.readAllBytes(directory.resolve("channel.txt"))).stream()
                .filter(row -> row.version().equals(version)).findFirst().orElseThrow();
        SignedRelease.verifyJar(build, stage);
        if (!current.getParent().getFileName().toString().equals("mods")
                || !current.getFileName().toString().endsWith(".jar")) throw new IOException("Unexpected mod path");
        ProcessHandle.of(Long.parseLong(args[3])).ifPresent(process -> process.onExit().join());
        SignedRelease.verifyJar(build, stage);
        Files.deleteIfExists(signal);
        Files.copy(current, backup, StandardCopyOption.REPLACE_EXISTING);
        Path temp = Files.createTempFile(current.getParent(), "lockdown-", ".tmp");
        try {
            Files.copy(stage, temp, StandardCopyOption.REPLACE_EXISTING);
            SignedRelease.verifyJar(build, temp);
            replace(temp, current);
            try {
                if (args.length > 4) {
                    var launcher = new ProcessBuilder(java.util.Arrays.copyOfRange(args, 4, args.length));
                    launcher.directory(current.getParent().getParent().toFile());
                    launcher.start();
                }
                long timeout = System.nanoTime() + TimeUnit.MINUTES.toNanos(args.length > 4 ? 4 : 15);
                while (System.nanoTime() < timeout) {
                    if (Files.isRegularFile(signal) && Files.readString(signal).strip().equals(version)) {
                        Files.deleteIfExists(stage);
                        return;
                    }
                    Thread.sleep(1000);
                }
                throw new IOException("Startup was not confirmed");
            } catch (Exception failure) {
                Files.copy(backup, temp, StandardCopyOption.REPLACE_EXISTING);
                replace(temp, current);
                Files.writeString(directory.resolve("rollback.txt"), version);
                throw failure;
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void replace(Path from, Path to) throws IOException, InterruptedException {
        for (int attempt = 0; ; attempt++) {
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (AccessDeniedException locked) {
                if (attempt == 20) throw locked;
                Thread.sleep(500);
            }
        }
    }

    private InstallUpdate() {}
}
