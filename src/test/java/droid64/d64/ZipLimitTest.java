package droid64.d64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Assert;
import org.junit.Test;

/** Zip entries are read up to a limit, so a zip bomb can't fill the memory. */
public class ZipLimitTest {

	@Test
	public void testLimit() throws Exception {
		var data = new byte[1000];
		Assert.assertArrayEquals(data, Utility.readLimited(new ByteArrayInputStream(data), "fits", 1000));
		var e = Assert.assertThrows(CbmException.class, () -> Utility.readLimited(new ByteArrayInputStream(data), "big", 999));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("big is larger than"));
	}

	/** Entries of zip data in memory get their sizes, whether the size is in the header (stored) or not (streamed). */
	@Test
	public void testSizesOfZipData() throws Exception {
		var bytes = new ByteArrayOutputStream();
		var stored = new byte[300];
		try (var zip = new ZipOutputStream(bytes)) {
			var entry = new ZipEntry("stored.bin");
			entry.setMethod(ZipEntry.STORED);
			entry.setSize(stored.length);
			var crc = new CRC32();
			crc.update(stored);
			entry.setCrc(crc.getValue());
			zip.putNextEntry(entry);
			zip.write(stored);
			zip.putNextEntry(new ZipEntry("deflated.bin"));
			zip.write(new byte[5000]);
		}
		var archive = new DirEntry("test.zip", 1, DirEntry.DirEntryType.ZIP, null);
		archive.setArchiveData(bytes.toByteArray());
		var entries = Utility.getZipFileEntries(archive);
		Assert.assertEquals(2, entries.size());
		Assert.assertEquals(300, entries.get(0).getBlocks());
		Assert.assertEquals(5000, entries.get(1).getBlocks());
		Assert.assertArrayEquals(new byte[5000], Utility.getDataFromZipFileEntry(archive, "deflated.bin"));
	}

	/** A read of no bytes, which some decompressors return, is not the end of the data. */
	@Test
	public void testReadOfNoBytes() throws Exception {
		var data = new byte[] { 1, 2, 3 };
		var in = new java.io.InputStream() {
			private int calls;
			private final ByteArrayInputStream rest = new ByteArrayInputStream(data);

			@Override
			public int read() {
				return rest.read();
			}

			@Override
			public int read(byte[] b, int off, int len) {
				return calls++ == 0 ? 0 : rest.read(b, off, len);
			}
		};
		Assert.assertArrayEquals(data, Utility.readLimited(in, "zero", 100));
	}
}
