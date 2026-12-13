// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.util.Enumeration;
import java.util.function.LongSupplier;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Reads the Payload from a whole, seekable IPA or a single-use provider stream. */
final class IpaArchive {
    private IpaArchive() { }

    interface Source { InputStream open() throws IOException; }

    /** 0: done; -1: not a ZIP archive; 1: no Payload/ in it. */
    static int extract(File to, File whole, Source source, InstallJobs store, InstallJobs.Job job,
                       IpaSpace space, LongSupplier clock) throws IOException {
        // A streaming ZIP writer may put the size of an uncompressed entry after its
        // data. ZipInputStream can't find that boundary; ZipFile has the directory.
        ZipFile opened = null;
        if (whole != null) {
            try {
                opened = new ZipFile(whole);
            } catch (FileNotFoundException | AccessDeniedException | NoSuchFileException
                    | SecurityException unavailable) {
                // Some providers allow reading the original descriptor but not reopening it.
            } catch (ZipException malformed) {
                return -1;
            }
        }

        try (ZipFile index = opened;
             ZipInputStream stream = index == null
                     ? new ZipInputStream(new BufferedInputStream(source.open(), 1 << 16)) : null) {
            space.check(index == null ? 0 : IpaSpace.payloadBytes(index));
            Enumeration<? extends ZipEntry> entries = index == null ? null : index.entries();
            boolean any = false, payload = false;
            long last = clock.getAsLong();
            byte[] buf = new byte[1 << 16];
            CRC32 crc = new CRC32();
            while (true) {
                ZipEntry e;
                if (entries != null) {
                    if (!entries.hasMoreElements()) break;
                    e = entries.nextElement();
                } else {
                    e = stream.getNextEntry();
                    if (e == null) break;
                }
                any = true;
                File f = InstallJobs.payloadFile(to, e.getName());
                if (f == null) continue;
                payload = true;
                space.entry();
                if (e.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                f.getParentFile().mkdirs();
                // Only the indexed reader owns a separate stream for each member.
                try (InputStream member = index == null ? null : index.getInputStream(e);
                     OutputStream out = new FileOutputStream(f)) {
                    InputStream in = index == null ? stream : member;
                    if (in == null) throw new ZipException("Missing IPA entry");
                    long start = job.bytes;
                    crc.reset();
                    for (int n; (n = in.read(buf)) > 0; ) {
                        space.beforeWrite(n);
                        out.write(buf, 0, n);
                        if (index != null) crc.update(buf, 0, n);
                        job.bytes += n;
                        long now = clock.getAsLong();
                        if (now - last >= 350) {
                            store.save(job, "unpacking", "");
                            last = now;
                        }
                    }
                    // ZipInputStream verifies both on EOF. ZipFile need not do so.
                    if (index != null && (job.bytes - start != e.getSize() || crc.getValue() != e.getCrc()))
                        throw new ZipException("Invalid IPA entry size or CRC");
                }
            }
            space.check(0);
            return !any ? -1 : payload ? 0 : 1;
        }
    }
}
