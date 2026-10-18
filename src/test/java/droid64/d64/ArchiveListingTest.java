package droid64.d64;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ArchiveListingTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	/**
	 * An entry of an archive is only read when the heap has room for it and a copy, from the size in the archive, and
	 * the message says how to start with a larger heap, or that it is too large for an array.
	 */
	@Test
	public void testHeapCheckedBeforeReading() throws Exception {
		var zipFile = new File(tmp.getRoot(), "test.zip");
		try (var zip = new ZipOutputStream(new FileOutputStream(zipFile))) {
			zip.putNextEntry(new ZipEntry("small.prg"));
			zip.write(new byte[] { 1, 8, 0x60 });
			zip.closeEntry();
		}
		var archive = new DirEntry(zipFile, 1, null);
		var listing = ArchiveListing.open(null, archive, Archive.Type.ZIP, null);

		var small = new ZipEntry("small.prg");
		small.setSize(3);
		Assert.assertArrayEquals("read", new byte[] { 1, 8, 0x60 }, listing.getData(new DirEntry(zipFile, small, 2, archive)));

		// More than the heap can have, like a large disk image in a RAR, LHA or LZX archive
		var large = new ZipEntry("small.prg");
		large.setSize(Runtime.getRuntime().maxMemory());
		var entry = new DirEntry(zipFile, large, 2, archive);
		Assert.assertEquals("the size in bytes", Runtime.getRuntime().maxMemory(), entry.getSize());
		var e = Assert.assertThrows(CbmException.class, () -> listing.getData(entry));
		// Or larger than an array, with a heap of 4 GB or more
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("larger heap") || e.getMessage().contains("too large to read"));

		Assert.assertEquals("not known", -1, new DirEntry("name", 1, DirEntry.DirEntryType.ZIP, null).getSize());
	}

	/** An empty folder of a zip archive is shown, from a zip file and from zip data in memory, like in another archive. */
	@Test
	public void testEmptyZipFolder() throws Exception {
		var zipFile = new File(tmp.getRoot(), "folders.zip");
		try (var zip = new ZipOutputStream(new FileOutputStream(zipFile))) {
			zip.putNextEntry(new ZipEntry("empty/"));
			zip.closeEntry();
			zip.putNextEntry(new ZipEntry("full/a.prg"));
			zip.write(new byte[] { 1, 8 });
			zip.closeEntry();
		}
		var archive = new DirEntry(zipFile, 1, null);
		Utility.getZipFileEntries(archive);
		var listing = ArchiveListing.open(null, archive, Archive.Type.ZIP, null);
		Assert.assertEquals("from the file", "empty,full", names(listing));
		Assert.assertEquals("nothing in it", "", names(listing.openFolder(listing.getEntries().get(0))));
		Assert.assertEquals("the file in the other", "a.prg", names(listing.openFolder(listing.getEntries().get(1))));

		var inMemory = new DirEntry("folders.zip", 1, DirEntry.DirEntryType.ZIP, null);
		inMemory.setArchiveData(Files.readAllBytes(zipFile.toPath()));
		Utility.getZipFileEntries(inMemory);
		Assert.assertEquals("from data", "empty,full", names(ArchiveListing.open(null, inMemory, Archive.Type.ZIP, null)));
	}

	private static String names(ArchiveListing listing) {
		return listing.getEntries().stream().map(DirEntry::getName).collect(Collectors.joining(","));
	}
}
