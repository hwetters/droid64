package droid64.d64;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Zips made on Amiga or old Unix systems have Latin-1 names without the UTF-8 flag, which Java's zip classes
 * reject when they read the names as UTF-8 ("invalid CEN header (bad entry name or comment)").
 */
public class ZipLatin1NamesTest {

	private static final String FOLDER = "AutoÖffnen/";
	private static final String NAME = FOLDER + "Auto_WasWäreWenn.TCD";
	private static final byte[] DATA = { 1, 2, 3, 4 };

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private static byte[] latin1Zip() throws Exception {
		var bytes = new ByteArrayOutputStream();
		// A charset other than UTF-8 writes the names as its bytes, without the UTF-8 flag
		try (var zip = new ZipOutputStream(bytes, StandardCharsets.ISO_8859_1)) {
			zip.putNextEntry(new ZipEntry("plain.txt"));
			zip.write(DATA);
			zip.putNextEntry(new ZipEntry(FOLDER));
			zip.putNextEntry(new ZipEntry(NAME));
			zip.write(DATA);
		}
		return bytes.toByteArray();
	}

	@Test
	public void testZipFile() throws Exception {
		var file = tmp.newFile("latin1.zip");
		Files.write(file.toPath(), latin1Zip());
		var archive = new DirEntry(file, 1, null);
		var entries = Utility.getZipFileEntries(archive);
		Assert.assertEquals(3, entries.size());
		Assert.assertEquals(NAME, entries.get(2).getLongName());
		Assert.assertEquals("Auto_WasWäreWenn.TCD", entries.get(2).getName());
		Assert.assertArrayEquals(DATA, Utility.getDataFromZipFileEntry(archive, NAME));
		Assert.assertArrayEquals(DATA, Utility.getDataFromZipFileEntry(archive, "plain.txt"));
	}

	@Test
	public void testZipData() throws Exception {
		var archive = new DirEntry("latin1.zip", 1, DirEntry.DirEntryType.ZIP, null);
		archive.setArchiveData(latin1Zip());
		var entries = Utility.getZipFileEntries(archive);
		Assert.assertEquals(3, entries.size());
		Assert.assertEquals(NAME, entries.get(2).getLongName());
		Assert.assertArrayEquals(DATA, Utility.getDataFromZipFileEntry(archive, NAME));
		Assert.assertArrayEquals(DATA, Utility.getDataFromZipFileEntry(archive, "plain.txt"));
	}
}
