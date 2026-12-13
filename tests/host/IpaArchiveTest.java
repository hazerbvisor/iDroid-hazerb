// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipOutputStream;

/** Compile with IpaArchive, IpaSpace and InstallJobs. No Android runtime or guest firmware. */
public final class IpaArchiveTest {
    // Python zipfile.ZipFile over a non-seekable output, with:
    // z.writestr(zipfile.ZipInfo("Payload/Reader.app/scene.dat"), b"test sample")
    // java.util.zip.ZipOutputStream can't emit a STORED entry with a data descriptor.
    private static final byte[] DESCRIPTOR = Base64.getDecoder().decode(
            "UEsDBBQACAAAAAAAIQAAAAAAAAAAAAAAAAAcAAAAUGF5bG9hZC9SZWFkZXIuYXBwL3NjZW5lLmRhdHRl" +
            "c3Qgc2FtcGxlUEsHCC/R8nwLAAAACwAAAFBLAQIUAxQACAAAAAAAIQAv0fJ8CwAAAAsAAAAcAAAAAAAA" +
            "AAAAAACAAQAAAABQYXlsb2FkL1JlYWRlci5hcHAvc2NlbmUuZGF0UEsFBgAAAAABAAEASgAAAFUAAAAAAA==");
    private static final String RESOURCE = "Payload/Reader.app/scene.dat";
    private static final IpaArchive.Source NEVER = () -> { throw new AssertionError("reopened provider"); };

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static byte[] deflated(byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("Metadata/ignored"));
            zip.write(1);
            zip.putNextEntry(new ZipEntry("Payload/Reader.app/"));
            zip.putNextEntry(new ZipEntry(RESOURCE));
            zip.write(data);
        }
        return bytes.toByteArray();
    }

    private static void run(File home, File whole, IpaArchive.Source source, long capacity,
                            byte[] expected) throws IOException {
        InstallJobs store = new InstallJobs(home);
        InstallJobs.Job job = new InstallJobs.Job(InstallJobs.newId(), "Reader.ipa");
        File stage = new File(store.inbox, job.id + ".part");
        check(stage.mkdirs());
        long[] ms = {0};
        int status = IpaArchive.extract(stage, whole, source, store, job, new IpaSpace(() -> capacity),
                () -> ms[0] += 400);
        check(status == 0 && job.bytes == expected.length);
        check(Arrays.equals(Files.readAllBytes(new File(stage, RESOURCE).toPath()), expected));
        check(!new File(stage, "Metadata").exists());
        check(store.list().get(0).bytes == expected.length);
    }

    public static void main(String[] args) throws IOException {
        File home = Files.createTempDirectory("ipa-archive").toFile();
        try {
            File ipa = new File(home, "Reader.ipa");
            Files.write(ipa.toPath(), DESCRIPTOR);
            byte[] sample = "test sample".getBytes(StandardCharsets.UTF_8);
            long exact = IpaSpace.RESERVE + sample.length;
            run(home, ipa, NEVER, exact, sample);
            try {
                run(home, ipa, NEVER, exact - 1, sample);
                throw new AssertionError("skipped storage check");
            } catch (IpaSpace.Full full) {
                check(full.needed == exact && full.free == exact - 1);
            }

            // Simulate a damaged download; ZipFile streams don't always check the CRC.
            byte[] broken = DESCRIPTOR.clone();
            broken[30 + RESOURCE.length()] ^= 1;
            Files.write(ipa.toPath(), broken);
            try {
                run(home, ipa, NEVER, exact, sample);
                throw new AssertionError("accepted damaged bytes");
            } catch (ZipException expected) { }

            // An incomplete local download must not silently retry as a stream.
            Files.write(ipa.toPath(), Arrays.copyOf(DESCRIPTOR, DESCRIPTOR.length - 5));
            InstallJobs store = new InstallJobs(home);
            InstallJobs.Job incomplete = new InstallJobs.Job(InstallJobs.newId(), "Reader.ipa");
            check(IpaArchive.extract(new File(home, "incomplete"), ipa, NEVER, store, incomplete,
                    new IpaSpace(() -> exact), () -> 0) == -1);
            check(incomplete.bytes == 0);

            byte[] data = new byte[160003];
            Arrays.fill(data, (byte) 5);
            byte[] zip = deflated(data);
            Files.write(ipa.toPath(), zip);
            long capacity = IpaSpace.RESERVE + data.length;
            run(home, ipa, NEVER, capacity, data);
            // A pipe or subrange must be opened exactly once. A descriptor that
            // can't be reopened must still support its original stream.
            for (File path : new File[]{null, new File(home, "unavailable")}) {
                int[] opens = {0};
                run(home, path, () -> {
                    check(++opens[0] == 1);
                    return new ByteArrayInputStream(zip);
                }, capacity, data);
                check(opens[0] == 1);
            }
            System.out.println("IpaArchiveTest passed");
        } finally {
            InstallJobs.deletePart(home);
        }
    }
}
