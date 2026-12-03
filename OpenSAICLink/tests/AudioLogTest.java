package org.opensaiclink.trial;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Real filesystem/ZIP checks; no Android runtime and no recorded audio fixtures. */
public final class AudioLogTest {
    private static final int LIMIT = 1024;
    private static final String SNAPSHOT = "{\n  \"state\":\"未连接车机\",\"captured\":0,\"written\":0\n}\n";
    private static final Set<String> ENTRIES = Set.of(
            "audio-state.json", "audio-session.log", "audio-previous.log", "README.txt");
    private static int checks;

    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static String utf8(byte[] bytes) throws Exception {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }
    private static Map<String, byte[]> export(AudioLog log, String snapshot) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        log.export(output, snapshot);
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()),
                StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                String name = entry.getName();
                check(!entry.isDirectory() && ENTRIES.contains(name), "ZIP contains only documented sound diagnostics entries");
                check(!entries.containsKey(name), "ZIP does not contain duplicate entries");
                byte[] bytes = input.readAllBytes();
                input.closeEntry(); // Also verifies a streamed entry's CRC.
                entries.put(name, bytes);
                if (name.endsWith(".log")) {
                    check(bytes.length <= LIMIT, "each exported sound log respects the byte limit");
                    utf8(bytes);
                }
            }
        }
        check(entries.containsKey("audio-state.json"), "ZIP always includes sound state");
        check(entries.containsKey("README.txt"), "ZIP always includes diagnostic explanation");
        check(utf8(entries.get("audio-state.json")).equals(snapshot), "JSON is preserved exactly in UTF-8");
        check(!utf8(entries.get("README.txt")).isBlank(), "diagnostic README is nonempty");
        return entries;
    }
    private static String text(Map<String, byte[]> entries, String name) throws Exception {
        byte[] bytes = entries.get(name);
        return bytes == null ? "" : utf8(bytes);
    }
    private static Path directory(Path root, String name) throws Exception {
        return Files.createDirectory(root.resolve(name));
    }
    private static void limits(Path directory, Set<String> unrelatedNames) throws Exception {
        int files = 0;
        try (var paths = Files.list(directory)) {
            for (Path path : paths.toList()) {
                if (!Files.isRegularFile(path) || unrelatedNames.contains(path.getFileName().toString())) continue;
                files++;
                check(Files.size(path) <= LIMIT, "physical sound log file remains bounded after writing");
                utf8(Files.readAllBytes(path));
            }
        }
        check(files <= 2, "sound logger keeps no more than current and previous files");
    }
    private static void acceptedEvents() {
        for (String event : List.of("USB_AUDIO_START", "USB_AUDIO_STOP", "USB_AUDIO_STATS",
                "USB_AUDIO_ERROR", "USB_AUDIO_ACK", "USB_AUDIO_CAPTURE_SILENT"))
            check(AudioLog.accepts(event), "USB audio event accepted: " + event);
        for (String event : List.of("START", "CAPTURE_STARTED", "CAPTURE_STOPPED", "CAPTURE_ENDED",
                "USB_OPEN", "USB_DETACHED", "USB_CLOSED", "HU_SOURCE", "USB_TX_STALLED"))
            check(AudioLog.accepts(event), "required lifecycle event accepted: " + event);
        for (String event : List.of("", "RX_9", "RX_8", "RX_CONTROL", "STATS", "TX_VIDEO_PACKET",
                "FIRST_ENCODED_FRAME", "ENCODER_CONFIG", "TOUCH_UNSUPPORTED", "USB_AUDIO", "USB_AUDIObad",
                "usb_audio_start", "CAPTURE_STARTED_EXTRA", "START_EXTRA", "OTHER"))
            check(!AudioLog.accepts(event), "unrelated event excluded: " + event);
        check(!AudioLog.accepts(null), "null event excluded");
    }
    private static void invalidLimits(Path root) throws Exception {
        for (int limit : new int[]{-1, 0, 1023}) {
            boolean rejected = false;
            try { new AudioLog(directory(root, "invalid-" + limit).toFile(), limit); }
            catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected, "limit below 1024 rejected: " + limit);
        }
    }
    private static void emptyAndPrivateExport(Path root) throws Exception {
        Path dir = directory(root, "private-export");
        Map<String, String> foreign = Map.of(
                "main-session.log", "PRIVATE_MAIN_TRACE_SENTINEL",
                "capture.h264", "PRIVATE_VIDEO_SENTINEL",
                "capture.pcm", "PRIVATE_PCM_SENTINEL",
                "capture.wav", "PRIVATE_WAV_SENTINEL",
                "unrelated.txt", "PRIVATE_OTHER_SENTINEL");
        for (var item : foreign.entrySet()) Files.writeString(dir.resolve(item.getKey()), item.getValue());
        Path nested = Files.createDirectory(dir.resolve("nested"));
        Files.writeString(nested.resolve("audio-session.log"), "PRIVATE_NESTED_SENTINEL");
        AudioLog log = new AudioLog(dir.toFile(), LIMIT);
        Map<String, byte[]> entries = export(log, SNAPSHOT);
        check(text(entries, "audio-session.log").isEmpty(), "fresh log cannot import main or unrelated session text");
        check(!entries.containsKey("audio-previous.log"), "fresh directory has no previous audio session");
        for (String marker : foreign.values())
            for (byte[] bytes : entries.values())
                check(!utf8(bytes).contains(marker), "foreign file content never leaks into sound archive");
        for (byte[] bytes : entries.values())
            check(!utf8(bytes).contains("PRIVATE_NESTED_SENTINEL"), "nested files are not recursively exported");
        log.log("USB_AUDIO_TEST dedicated sound event");
        entries = export(log, SNAPSHOT);
        check(text(entries, "audio-session.log").contains("dedicated sound event"), "sound event is exportable");
        for (var item : foreign.entrySet())
            check(Files.readString(dir.resolve(item.getKey())).equals(item.getValue()), "unrelated input file remains unchanged");
        limits(dir, foreign.keySet());
    }
    private static void lineSanitizationAndUtf8(Path root) throws Exception {
        Path dir = directory(root, "sanitize");
        AudioLog log = new AudioLog(dir.toFile(), LIMIT);
        log.log("USB_AUDIO_TEST first\r\nSECOND\nTHIRD\rFOURTH");
        String single = text(export(log, SNAPSHOT), "audio-session.log");
        check(single.contains("first"), "single event remains present after newline filtering");
        check(single.lines().count() <= 1, "one event cannot inject multiple log records through CR/LF");
        log.log("USB_AUDIO_TEST long-utf8-marker " + "声🙂音".repeat(1200));
        Map<String, byte[]> entries = export(log, SNAPSHOT);
        check(entries.containsKey("audio-session.log"), "overlong line is truncated rather than removing current log");
        check(text(entries, "audio-session.log").contains("long-utf8-marker"),
                "overlong line is truncated while retaining its diagnostic prefix");
        limits(dir, Set.of());
    }
    private static void boundedRotation(Path root) throws Exception {
        Path dir = directory(root, "rotation");
        AudioLog log = new AudioLog(dir.toFile(), LIMIT);
        for (int index = 0; index < 150; index++) {
            log.log("USB_AUDIO_TEST event-" + String.format("%03d", index) + " " + "x".repeat(101));
            limits(dir, Set.of());
        }
        Map<String, byte[]> entries = export(log, SNAPSHOT);
        check(entries.containsKey("audio-previous.log"), "rotation retains the previous sound log");
        String current = text(entries, "audio-session.log"), previous = text(entries, "audio-previous.log");
        check(current.contains("event-149"), "latest event survives bounded rotation");
        check(!(previous + current).contains("event-000"), "oldest history is discarded at the bound");
        check(!previous.isBlank(), "previous generation contains retained recent history");
    }
    private static void concurrentLoggingAndExport(Path root) throws Exception {
        Path dir = directory(root, "concurrent");
        AudioLog log = new AudioLog(dir.toFile(), LIMIT);
        CountDownLatch start = new CountDownLatch(1), done = new CountDownLatch(5);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        for (int worker = 0; worker < 4; worker++) {
            int id = worker;
            threads.add(new Thread(() -> {
                try {
                    start.await();
                    for (int row = 0; row < 200; row++)
                        log.log("USB_AUDIO_TEST producer=" + id + " row=" + row + " " + "声音".repeat(35));
                } catch (Throwable error) { failure.compareAndSet(null, error); }
                finally { done.countDown(); }
            }, "audio-log-test-producer-" + worker));
        }
        threads.add(new Thread(() -> {
            try {
                start.await();
                for (int run = 0; run < 60; run++) export(log, SNAPSHOT);
            } catch (Throwable error) { failure.compareAndSet(null, error); }
            finally { done.countDown(); }
        }, "audio-log-test-exporter"));
        for (Thread thread : threads) { thread.setDaemon(true); thread.start(); }
        start.countDown();
        check(done.await(10, TimeUnit.SECONDS), "concurrent log and export workers complete without deadlock");
        for (Thread thread : threads) thread.join(1000);
        if (failure.get() != null) throw new AssertionError("concurrent log/export corrupted a ZIP or failed", failure.get());
        check(threads.stream().noneMatch(Thread::isAlive), "all log/export workers exited");
        log.log("USB_AUDIO_TEST final-concurrent-event");
        check(text(export(log, SNAPSHOT), "audio-session.log").contains("final-concurrent-event"),
                "logger remains usable after concurrent exports");
        limits(dir, Set.of());
    }
    private static void slowDestinationDoesNotBlockLogging(Path root) throws Exception {
        Path dir = directory(root, "slow-destination");
        AudioLog log = new AudioLog(dir.toFile(), LIMIT);
        log.log("USB_AUDIO_TEST before-export");
        CountDownLatch destinationEntered = new CountDownLatch(1), releaseDestination = new CountDownLatch(1);
        CountDownLatch logFinished = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        OutputStream slow = new OutputStream() {
            private boolean first = true;
            private void beforeWrite() throws IOException {
                if (!first) return;
                first = false;
                destinationEntered.countDown();
                try { releaseDestination.await(); }
                catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted artificial export destination", error);
                }
            }
            @Override public void write(int value) throws IOException {
                beforeWrite(); bytes.write(value);
            }
            @Override public void write(byte[] buffer, int offset, int count) throws IOException {
                beforeWrite(); bytes.write(buffer, offset, count);
            }
        };
        Thread exporter = new Thread(() -> {
            try { log.export(slow, SNAPSHOT); }
            catch (Throwable error) { failure.compareAndSet(null, error); }
        }, "audio-log-test-slow-export");
        Thread logger = new Thread(() -> {
            try { log.log("USB_AUDIO_TEST while-destination-is-blocked"); }
            catch (Throwable error) { failure.compareAndSet(null, error); }
            finally { logFinished.countDown(); }
        }, "audio-log-test-unblocked-producer");
        exporter.setDaemon(true); logger.setDaemon(true);
        exporter.start();
        try {
            check(destinationEntered.await(2, TimeUnit.SECONDS), "export reached the blocked output destination");
            logger.start();
            check(logFinished.await(2, TimeUnit.SECONDS),
                    "blocked SAF/cloud destination must not hold AudioLog monitor and block log()");
        } finally {
            releaseDestination.countDown();
            exporter.join(5000);
            if (logger.getState() != Thread.State.NEW) logger.join(5000);
        }
        check(!exporter.isAlive() && !logger.isAlive(), "slow-destination workers always exit after releasing the latch");
        if (failure.get() != null) throw new AssertionError("slow-destination test worker failed", failure.get());
        check(bytes.size() > 0, "export resumes successfully after destination unblocks");
        check(text(export(log, SNAPSHOT), "audio-session.log").contains("while-destination-is-blocked"),
                "sound logging succeeded while the export destination was blocked");
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("opensaiclink-audio-log-test-");
        try {
            if (args.length > 0) {
                if (!"slow-export".equals(args[0])) throw new IllegalArgumentException("Unknown focused test");
                slowDestinationDoesNotBlockLogging(root);
                System.out.println("PASS " + checks + " focused independent audio log assertions: " + args[0]);
                return;
            }
            acceptedEvents();
            invalidLimits(root);
            emptyAndPrivateExport(root);
            lineSanitizationAndUtf8(root);
            boundedRotation(root);
            concurrentLoggingAndExport(root);
            slowDestinationDoesNotBlockLogging(root);
            System.out.println("PASS " + checks + " independent audio log filtering/rotation/private ZIP assertions");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
