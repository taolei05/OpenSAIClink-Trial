package org.opensaiclink.trial;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Pure host regression checks; passing does not prove audio output on an A7. */
public final class UsbAudioTest {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void rejects(Runnable operation, String label) {
        boolean rejected = false;
        try { operation.run(); } catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, label);
    }
    private static byte[] hex(String value) { return HexFormat.of().parseHex(value); }
    private static byte[] chunk(int id) {
        byte[] bytes = new byte[PcmPacket.CHUNK_BYTES];
        bytes[0] = (byte) id;
        bytes[1] = (byte) (id >>> 8);
        return bytes;
    }
    private static int chunkId(WlFrame frame) {
        check(frame.type == 17 && frame.payload.length == PcmPacket.CHUNK_BYTES + 24,
                "audio data has its own WL channel and full PCM chunk");
        check(frame.payload[17] == PcmPacket.DATA, "queued PCM is data phase");
        return (frame.payload[24] & 255) | ((frame.payload[25] & 255) << 8);
    }
    private static WlFrame media(String value) {
        return new WlFrame(9, value.getBytes(StandardCharsets.UTF_8));
    }
    private static void sameFrame(WlFrame actual, WlFrame expected, String label) {
        check(actual != null && actual.type == expected.type
                && Arrays.equals(actual.payload, expected.payload), label);
    }
    private static void phase(WlFrame frame, int expected, String label) {
        check(frame != null && frame.type == 17 && frame.payload.length == 24
                && frame.payload[17] == expected, label);
    }
    private static long begin(VideoQueue queue, WlFrame start) throws Exception {
        long token = queue.beginAudio(start);
        check(token > 0, "audio begin produces a nonzero stream token");
        sameFrame(queue.take(), start, "media-start precedes PCM start");
        phase(queue.take(), PcmPacket.START, "PCM start precedes any data");
        return token;
    }
    private static void end(VideoQueue queue, long token, WlFrame stop) throws Exception {
        queue.endAudio(token, stop);
        phase(queue.take(), PcmPacket.END, "PCM end precedes media-stop");
        sameFrame(queue.take(), stop, "media-stop is sent after PCM end");
    }
    private static void packets() {
        check(PcmPacket.RATE == 44100, "AP31 test profile is 44.1kHz");
        check(PcmPacket.CHUNK_BYTES == 1764, "20ms mono PCM16 chunk is 1764 bytes");
        byte[] samples = hex("0080ff7f");
        byte[] encoded = PcmPacket.encode(samples, PcmPacket.DATA);
        check(Arrays.equals(encoded,
                hex("aa550a0001000000000000000c0000000000011044ac00000080ff7f")),
                "golden DATA packet: little-endian header, descriptor and signed PCM samples");
        check(Arrays.equals(PcmPacket.encode(new byte[0], PcmPacket.START),
                hex("aa550a000100000000000000080000000001011044ac0000")),
                "golden START packet");
        check(Arrays.equals(PcmPacket.encode(new byte[0], PcmPacket.END),
                hex("aa550a000100000000000000080000000002011044ac0000")),
                "golden END packet");
        samples[0] = 99;
        check(encoded[24] == 0, "encoded packet owns a copy of PCM bytes");
        check(PcmPacket.encode(new byte[8192], PcmPacket.DATA).length == 8216,
                "maximum permitted packet payload remains supported");
        rejects(() -> PcmPacket.encode(null, PcmPacket.DATA), "null PCM rejected");
        rejects(() -> PcmPacket.encode(new byte[0], PcmPacket.DATA), "empty DATA rejected");
        rejects(() -> PcmPacket.encode(new byte[1], PcmPacket.DATA), "half PCM16 sample rejected");
        rejects(() -> PcmPacket.encode(new byte[8194], PcmPacket.DATA), "oversized PCM rejected");
        rejects(() -> PcmPacket.encode(new byte[2], PcmPacket.START), "START cannot conceal PCM data");
        rejects(() -> PcmPacket.encode(new byte[2], PcmPacket.END), "END cannot conceal PCM data");
        rejects(() -> PcmPacket.encode(new byte[0], -1), "negative phase rejected");
        rejects(() -> PcmPacket.encode(new byte[0], 3), "unknown phase rejected");
        byte[] wire = new WlFrame(17, encoded).encode();
        check(Arrays.equals(Arrays.copyOf(wire, 8), hex("574c11000000001c")),
                "WL type 17 uses the existing big-endian outer length");
        AtomicReference<WlFrame> result = new AtomicReference<>();
        WlFrame.Parser parser = new WlFrame.Parser();
        for (byte next : wire) parser.feed(new byte[]{next}, 1, result::set);
        sameFrame(result.get(), new WlFrame(17, encoded), "audio survives bytewise USB fragmentation");
    }
    private static void replies() {
        byte[] start = hex("aa554a9c0100000000000000");
        byte[] stop = hex("aa55549c0100000000000000");
        check(PcmPacket.reply(start) == 40010, "12-byte start acknowledgement recognized");
        check(PcmPacket.reply(stop) == 40020, "12-byte end acknowledgement recognized");
        check(PcmPacket.reply(null) == -1, "null reply ignored");
        for (int length = 0; length < 12; length++)
            check(PcmPacket.reply(Arrays.copyOf(start, length)) == -1,
                    "truncated reply rejected at length " + length);
        check(PcmPacket.reply(Arrays.copyOf(start, 13)) == -1, "oversized reply not mistaken for valid ack");
        byte[] wrongMagic = start.clone(); wrongMagic[0] = 0x55;
        check(PcmPacket.reply(wrongMagic) == -1, "wrong magic ignored");
        byte[] wrongEndian = start.clone(); wrongEndian[2] = (byte) 0x9c; wrongEndian[3] = 0x4a;
        check(PcmPacket.reply(wrongEndian) == -1, "wrong-endian command ignored");
        byte[] navigation = start.clone(); navigation[4] = 0;
        check(PcmPacket.reply(navigation) == -1, "navigation ack not mistaken for music ack");
        byte[] unknown = start.clone(); unknown[2]++;
        check(PcmPacket.reply(unknown) == -1, "unknown command ignored");
    }
    private static void actualAudioWriter() throws Exception {
        // PCM deliberately contains H.264-like start codes; the audio writer must preserve them.
        byte[] pcm = hex("000000016511223300000167");
        WlFrame frame = new WlFrame(17, PcmPacket.encode(pcm, PcmPacket.DATA));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int[] callbacks = new int[2];
        WlPacketWriter.write(output, frame, new WlPacketWriter.Observer() {
            @Override public void starting(int type, int payloadBytes, int firstNalType) {
                callbacks[0]++;
                check(type == 17 && payloadBytes == 36 && firstNalType == -1,
                        "audio write observer does not report video NAL routing");
            }
            @Override public void headerWritten() {}
            @Override public void completed(int type, int wireBytes, int firstNalType) {
                callbacks[1]++;
                check(type == 17 && wireBytes == 44 && firstNalType == -1,
                        "completed audio write reports one complete WL packet");
            }
        });
        check(Arrays.equals(output.toByteArray(), hex(
                "574c110000000024aa550a000100000000000000140000000000011044ac0000"
                + "000000016511223300000167")),
                "actual packet writer matches golden type-17 wire without splitting PCM at NAL-like bytes");
        check(callbacks[0] == 1 && callbacks[1] == 1, "PCM uses one outer packet, not type-6 NAL splitting");
        AtomicReference<WlFrame> parsed = new AtomicReference<>();
        int[] frames = {0};
        byte[] wire = output.toByteArray();
        new WlFrame.Parser().feed(wire, wire.length, value -> { parsed.set(value); frames[0]++; });
        check(frames[0] == 1, "actual wire parses as exactly one audio frame");
        sameFrame(parsed.get(), frame, "actual audio writer preserves header and all PCM bytes");
    }
    private static void tone() {
        int peak = 0, crossings = 0, previous = 0;
        long startEnergy = 0, endEnergy = 0, middleEnergy = 0;
        int sampleIndex = 0;
        for (int chunk = 0; chunk < 150; chunk++) {
            byte[] pcm = PcmPacket.tone(chunk);
            check(pcm.length == 1764, "test tone chunk is exactly 20ms");
            for (int at = 0; at < pcm.length; at += 2, sampleIndex++) {
                int value = (short) ((pcm[at] & 255) | ((pcm[at + 1] & 255) << 8));
                peak = Math.max(peak, Math.abs(value));
                if (previous <= 0 && value > 0) crossings++;
                previous = value;
                if (sampleIndex < 100) startEnergy += Math.abs(value);
                if (sampleIndex >= 132200) endEnergy += Math.abs(value);
                if (sampleIndex >= 44100 && sampleIndex < 44200) middleEnergy += Math.abs(value);
            }
        }
        check(sampleIndex == 132300, "tone lasts three seconds without chunk rounding drift");
        check(peak > 300 && peak <= 1100, "tone has a conservative nonzero PCM amplitude");
        check(crossings >= 1310 && crossings <= 1330, "tone frequency is approximately 440Hz");
        check(startEnergy < middleEnergy / 3 && endEnergy < middleEnergy / 3,
                "tone fades both ends rather than clicking at a full-amplitude boundary");
        rejects(() -> PcmPacket.tone(-1), "negative tone chunk rejected");
        rejects(() -> PcmPacket.tone(150), "tone cannot run beyond three seconds");
    }
    private static void lifecycle() throws Exception {
        AtomicLong time = new AtomicLong(1000);
        VideoQueue queue = new VideoQueue(3, 180, time::get);
        WlFrame start = media("media-start"), stop = media("media-stop");
        long token = queue.beginAudio(start);
        check(token > 0, "first begin succeeds");
        check(queue.beginAudio(start) == 0, "overlapping audio begin rejected");
        check(queue.audio(token, chunk(7)), "PCM can arrive while start markers are queued");
        check(!queue.audio(token + 1, chunk(8)), "unknown stream cannot enqueue PCM");
        sameFrame(queue.take(), start, "queued start media is retained");
        phase(queue.take(), PcmPacket.START, "queued PCM start is retained");
        check(chunkId(queue.take()) == 7, "data follows lifecycle markers");
        check(queue.audio(token, chunk(9)), "data pending at stop can be cleared");
        queue.endAudio(token, stop);
        check(!queue.audio(token, chunk(10)), "stopped producer cannot append late PCM");
        check(queue.beginAudio(start) == 0, "new start waits for old cleanup to drain");
        phase(queue.take(), PcmPacket.END, "stop discards pending data before END");
        check(queue.beginAudio(start) == 0, "new start still waits for media-stop");
        sameFrame(queue.take(), stop, "stop source state follows END");
        long next = begin(queue, start);
        check(next != token, "new session gets a distinct stream token");
        queue.endAudio(token, media("stale-stop"));
        check(!queue.audio(token, chunk(11)), "old producer cannot write into new session");
        check(queue.audio(next, chunk(12)), "stale stop cannot stop the new stream");
        check(chunkId(queue.take()) == 12, "new data survives stale stop");
        end(queue, next, stop);
        queue.close();
        check(queue.take() == null, "close returns writer sentinel");
        check(queue.beginAudio(start) == 0, "closed queue cannot reopen audio");
        check(!queue.audio(next, chunk(13)), "closed queue rejects old producer");

        VideoQueue immediate = new VideoQueue(3);
        long pending = immediate.beginAudio(start);
        immediate.endAudio(pending, stop);
        sameFrame(immediate.take(), start, "immediate stop retains unconsumed media-start");
        phase(immediate.take(), PcmPacket.START, "immediate stop retains PCM start");
        phase(immediate.take(), PcmPacket.END, "immediate stop still sends matching PCM end");
        sameFrame(immediate.take(), stop, "immediate stop restores media state");
        immediate.close();
    }
    private static void boundsAndCopies() throws Exception {
        AtomicLong time = new AtomicLong(1000);
        VideoQueue queue = new VideoQueue(3, 180, time::get);
        WlFrame start = media("start"), stop = media("stop");
        long token = begin(queue, start);
        for (int index = 0; index < 80; index++)
            check(queue.audio(token, chunk(index)), "producer can replace stale backlog with recent chunk");
        for (int index = 74; index < 80; index++)
            check(chunkId(queue.take()) == index, "queue retains only the six newest PCM chunks");
        byte[] reused = chunk(500);
        check(queue.audio(token, reused), "capture buffer accepted");
        Arrays.fill(reused, (byte) 0);
        check(chunkId(queue.take()) == 500, "queue owns the capture buffer before producer reuses it");
        check(queue.audio(token, chunk(600)), "boundary-age chunk accepted");
        time.set(1120);
        check(chunkId(queue.take()) == 600, "exactly 120ms old PCM remains within age bound");
        check(queue.audio(token, chunk(700)), "old chunk accepted before time advances");
        time.set(1241);
        check(queue.audio(token, chunk(701)), "fresh chunk accepted after old audio expires");
        check(chunkId(queue.take()) == 701, "PCM older than 120ms is discarded");
        end(queue, token, stop);
        queue.close();

        VideoQueue markers = new VideoQueue(3, 180, time::get);
        long queued = markers.beginAudio(start);
        markers.audio(queued, chunk(900));
        time.addAndGet(121);
        markers.endAudio(queued, stop);
        sameFrame(markers.take(), start, "audio expiry cannot drop media-start boundary");
        phase(markers.take(), PcmPacket.START, "audio expiry cannot drop PCM start boundary");
        phase(markers.take(), PcmPacket.END, "audio expiry cannot drop PCM end boundary");
        sameFrame(markers.take(), stop, "audio expiry cannot drop media-stop boundary");
        markers.close();
    }
    private static void scheduling() throws Exception {
        AtomicLong time = new AtomicLong();
        VideoQueue queue = new VideoQueue(3, 180, time::get);
        WlFrame start = media("start"), stop = media("stop");
        long token = begin(queue, start);
        for (int index = 0; index < 50; index++) queue.audio(token, chunk(index));
        check(queue.video(new byte[]{0x65}, true), "video accepted beside audio backlog");
        WlFrame heartbeat = new WlFrame(103, new byte[0]);
        queue.control(heartbeat);
        sameFrame(queue.take(), heartbeat, "real control is not trapped behind media PCM");
        WlFrame first = queue.take();
        check(first.type == 6 || first.type == 17, "writer serves one media lane");
        WlFrame second = queue.take();
        check(first.type == 6 || second.type == 6,
                "queued video receives a turn within at most one audio packet");
        queue.endAudio(token, stop);
        phase(queue.take(), PcmPacket.END, "ending stream clears the backlog after fair scheduling");
        sameFrame(queue.take(), stop, "cleanup is ordered after fair scheduling");
        queue.close();

        VideoQueue sustained = new VideoQueue(3, 180, time::get);
        long active = begin(sustained, start);
        int consecutiveAudio = 0, videos = 0;
        for (int iteration = 0; iteration < 100; iteration++) {
            check(sustained.video(new byte[]{0x65, (byte) iteration}, true), "fresh video remains accepted");
            sustained.audio(active, chunk(iteration));
            for (;;) {
                WlFrame next = sustained.take();
                if (next.type == 6) { videos++; consecutiveAudio = 0; break; }
                check(next.type == 17, "no unexpected frame during sustained scheduling");
                check(++consecutiveAudio <= 1, "continuous audio cannot starve a waiting video");
            }
        }
        check(videos == 100, "all queued video turns survive continuous PCM production");
        end(sustained, active, stop);
        sustained.close();
    }
    private static void closeWakesWriter() throws Exception {
        VideoQueue queue = new VideoQueue(3);
        CountDownLatch entered = new CountDownLatch(1);
        AtomicReference<WlFrame> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread writer = new Thread(() -> {
            entered.countDown();
            try { result.set(queue.take()); } catch (Throwable error) { failure.set(error); }
        }, "usb-audio-test-writer");
        writer.setDaemon(true);
        writer.start();
        check(entered.await(1, TimeUnit.SECONDS), "writer entered queue take");
        queue.close();
        writer.join(1000);
        check(!writer.isAlive() && failure.get() == null && result.get() == null,
                "close wakes a writer waiting on an empty audio/video queue");
    }
    private static final class DrainProbe {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch finished = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread thread;
        DrainProbe(VideoQueue queue) {
            thread = new Thread(() -> {
                synchronized (queue) {
                    entered.countDown();
                    try { queue.drainAudio(10000); } catch (Throwable error) { failure.set(error); }
                    finally { finished.countDown(); }
                }
            }, "usb-audio-test-drain");
            thread.setDaemon(true);
            thread.start();
        }
        void blocked(VideoQueue queue, String label) throws Exception {
            check(entered.await(1, TimeUnit.SECONDS), "drain caller entered queue monitor");
            // Acquisition happens after drain has released the monitor in wait(), or has returned.
            // The finished latch is updated inside that same monitor, avoiding a timing assertion.
            synchronized (queue) { check(finished.getCount() == 1, label); }
        }
        void returned(String label) throws Exception {
            check(finished.await(1, TimeUnit.SECONDS), label);
            thread.join(1000);
            check(!thread.isAlive() && failure.get() == null, "drain waiter exited without failure");
        }
    }
    private static WlFrame takeWritten(VideoQueue queue) throws Exception {
        WlFrame frame = queue.take();
        queue.written(frame);
        return frame;
    }
    private static WlFrame lastStopInFlight(VideoQueue queue) throws Exception {
        WlFrame start = media("start"), stop = media("stop");
        long token = queue.beginAudio(start);
        check(token > 0, "stream starts for physical write completion test");
        sameFrame(takeWritten(queue), start, "media-start written");
        phase(takeWritten(queue), PcmPacket.START, "PCM start written");
        queue.endAudio(token, stop);
        phase(takeWritten(queue), PcmPacket.END, "PCM end written before final source boundary");
        WlFrame inFlight = queue.take();
        sameFrame(inFlight, stop, "final media-stop taken but deliberately not written");
        return inFlight;
    }
    private static void drainWaitsForWrittenBoundary() throws Exception {
        VideoQueue queue = new VideoQueue(3);
        DrainProbe drain = null;
        try {
            WlFrame finalStop = lastStopInFlight(queue);
            drain = new DrainProbe(queue);
            drain.blocked(queue, "empty audio queue still waits for the taken final stop to be written");
            queue.written(finalStop);
            drain.returned("writing final stop releases audio drain");
        } finally { queue.close(); }

        VideoQueue disconnected = new VideoQueue(3);
        DrainProbe closing = null;
        try {
            WlFrame finalStop = lastStopInFlight(disconnected);
            closing = new DrainProbe(disconnected);
            closing.blocked(disconnected, "disconnection scenario starts with drain waiting on in-flight stop");
            disconnected.close();
            closing.returned("close wakes drain without a successful physical write");
            disconnected.written(finalStop);
            check(disconnected.take() == null, "late completion after close cannot revive queue");
        } finally { disconnected.close(); }
    }
    private static void invalidBeginDoesNotPoisonQueue() throws Exception {
        VideoQueue queue = new VideoQueue(3);
        try {
            rejects(() -> queue.beginAudio(null), "null media-start boundary rejected");
            rejects(() -> queue.beginAudio(new WlFrame(6, new byte[]{0x65})),
                    "video frame cannot be used as an audio media-start boundary");
            long token = begin(queue, media("valid-start-after-invalid"));
            check(queue.audio(token, chunk(321)), "valid producer remains usable after invalid begin");
            check(chunkId(queue.take()) == 321, "invalid begin did not enqueue hidden lifecycle state");
            end(queue, token, media("stop"));
        } finally { queue.close(); }
    }
    private static void invalidEndDoesNotPoisonQueue() throws Exception {
        VideoQueue queue = new VideoQueue(3);
        try {
            long token = begin(queue, media("start"));
            check(queue.audio(token, chunk(401)), "data queued before malformed stop");
            rejects(() -> queue.endAudio(token, null), "null media-stop boundary rejected");
            rejects(() -> queue.endAudio(token, new WlFrame(6, new byte[]{0x65})),
                    "video frame cannot be used as an audio media-stop boundary");
            check(queue.audio(token, chunk(402)), "invalid end must not deactivate the active producer");
            check(chunkId(queue.take()) == 401, "invalid end must not discard queued data");
            check(chunkId(queue.take()) == 402, "invalid end must not append a hidden END marker");
            end(queue, token, media("valid-stop-after-invalid"));
        } finally { queue.close(); }
    }
    private static void staleTokensCannotReviveClosedQueue() throws Exception {
        VideoQueue queue = new VideoQueue(3);
        WlFrame start = media("start"), stop = media("stop");
        long token = begin(queue, start);
        queue.endAudio(token + 1, stop);
        check(queue.audio(token, chunk(501)), "wrong-token stop does not deactivate valid producer");
        check(!queue.audio(token + 1, chunk(502)), "wrong-token producer cannot add data");
        check(chunkId(queue.take()) == 501, "wrong token did not inject lifecycle frames");
        queue.close();
        queue.endAudio(token, stop);
        queue.endAudio(token + 1, stop);
        check(queue.beginAudio(start) == 0, "close refuses new audio stream after late stops");
        check(!queue.audio(token, chunk(503)) && !queue.audio(token + 1, chunk(504)),
                "neither stale nor fabricated token can revive audio after close");
        check(queue.take() == null, "late lifecycle calls cannot recreate pending audio after close");
        queue.drainAudio(1000);
    }
    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            switch (args[0]) {
                case "drain": drainWaitsForWrittenBoundary(); break;
                case "invalid-begin": invalidBeginDoesNotPoisonQueue(); break;
                case "invalid-end": invalidEndDoesNotPoisonQueue(); break;
                default: throw new IllegalArgumentException("Unknown focused test: " + args[0]);
            }
            System.out.println("PASS " + checks + " focused USB audio assertions: " + args[0]);
            return;
        }
        packets();
        actualAudioWriter();
        replies();
        tone();
        lifecycle();
        boundsAndCopies();
        scheduling();
        closeWakesWriter();
        drainWaitsForWrittenBoundary();
        invalidBeginDoesNotPoisonQueue();
        invalidEndDoesNotPoisonQueue();
        staleTokensCannotReviveClosedQueue();
        System.out.println("PASS " + checks + " USB audio protocol/queue/tone assertions; head-unit output untested");
    }
}
