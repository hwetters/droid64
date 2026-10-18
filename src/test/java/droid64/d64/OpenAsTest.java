package droid64.d64;

import java.io.File;
import java.nio.file.Files;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.gui.StringOutputStream;

/**
 * Files are opened as a type which the user picks, whatever their names, like the Disk.1 and Disk.2.
 * A file of another type fails with a message which says why.
 */
public class OpenAsTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private final StringOutputStream console = new StringOutputStream();

	/** @return a new, empty image of the type, in a file whose name is not that of an image */
	private File newImage(DiskImageType type, String name) throws Exception {
		var image = tmp.newFile(name + ".tmp");
		Assert.assertTrue(type.getInstance(console).saveNewImage(image, "OPEN AS", "01"));
		var file = new File(tmp.getRoot(), name);
		Assert.assertTrue(image.renameTo(file));
		return file;
	}

	private String failure(DiskImageType type, File file) {
		return Assert.assertThrows(CbmException.class, () -> DiskImage.getDiskImageAs(type, file, console)).getMessage();
	}

	@Test
	public void testAdf() throws Exception {
		var file = newImage(DiskImageType.ADF, "Disk.1");
		var image = DiskImage.getDiskImageAs(DiskImageType.ADF, file, console);
		Assert.assertEquals(DiskImageType.ADF, image.getImageFormat());
		Assert.assertEquals("OPEN AS", image.getBam().getDiskName());
		Assert.assertEquals(file, image.getFile());
		var message = failure(DiskImageType.D64, file);
		Assert.assertEquals("Disk.1 can't be opened as D64: it has 901120 bytes, but D64 images have 174848, 175531,"
				+ " 196608 or 197376 bytes.", message);
		Assert.assertTrue(failure(DiskImageType.D81, file), failure(DiskImageType.D81, file).contains("819200 or 822400"));
		Assert.assertTrue(failure(DiskImageType.T64, file).contains("can't be opened as T64"));
		Assert.assertTrue(failure(DiskImageType.LNX, file).contains("no Lynx header"));
		Assert.assertTrue(failure(DiskImageType.FAT12_720K, file).contains("can't be opened as FAT12"));
	}

	/** Most WHDLoad game disks have no file system, only their own loaders and data */
	@Test
	public void testNdosAdf() throws Exception {
		var file = tmp.newFile("Disk.2");
		var data = new byte[ADF.ADF_SIZE];
		for (int i = 0; i < data.length; i++) {
			data[i] = (byte) (i * 7);
		}
		Files.write(file.toPath(), data);
		var image = DiskImage.getDiskImageAs(DiskImageType.ADF, file, console);
		Assert.assertEquals("NDOS", image.getBam().getDiskName());
		Assert.assertEquals(0, image.getFilesUsedCount());
		// Another size without a boot block or rigid disk block is not an Amiga disk
		var other = tmp.newFile("Disk.3");
		Files.write(other.toPath(), new byte[100000]);
		Assert.assertTrue(failure(DiskImageType.ADF, other), failure(DiskImageType.ADF, other).contains("no AmigaDOS boot block"));
	}

	@Test
	public void testD64() throws Exception {
		var file = newImage(DiskImageType.D64, "game.1");
		var image = DiskImage.getDiskImageAs(DiskImageType.D64, file, console);
		Assert.assertEquals(DiskImageType.D64, image.getImageFormat());
		Assert.assertTrue(failure(DiskImageType.ADF, file).contains("can't be opened as ADF"));
		Assert.assertTrue(failure(DiskImageType.D71, file).contains("D71 images have 349696 or 351062 bytes"));
		Assert.assertTrue(failure(DiskImageType.D90_9060, file).contains("D90 images have"));
	}

	/** An image in an archive, compressed with gzip, is read from its bytes */
	@Test
	public void testCompressedData() throws Exception {
		var file = newImage(DiskImageType.D81, "disk.a");
		var bytes = new java.io.ByteArrayOutputStream();
		try (var gzip = new java.util.zip.GZIPOutputStream(bytes)) {
			gzip.write(Files.readAllBytes(file.toPath()));
		}
		var name = new File("disk.a");
		var image = DiskImage.getDiskImageAs(DiskImageType.D81, name, bytes.toByteArray(), console);
		Assert.assertEquals(DiskImageType.D81, image.getImageFormat());
		Assert.assertTrue(image.isCompressed());
		Assert.assertTrue(image.getBam().getDiskName().startsWith("OPEN AS"));
		var e = Assert.assertThrows(CbmException.class, () -> DiskImage.getDiskImageAs(DiskImageType.D64, name, bytes.toByteArray(), console));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("disk.a can't be opened as D64: it has 819200 bytes"));
	}

	@Test
	public void testTapeHeader() throws Exception {
		var file = tmp.newFile("tape.1");
		Files.write(file.toPath(), "C64S tape file\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
		var other = tmp.newFile("tape.2");
		Files.write(other.toPath(), new byte[64]);
		Assert.assertTrue(failure(DiskImageType.T64, other), failure(DiskImageType.T64, other).contains("doesn't start with"));
	}

	@Test
	public void testOpenAsTypes() {
		var types = DiskImageType.getOpenAsTypes();
		Assert.assertTrue(types.contains(DiskImageType.ADF));
		Assert.assertFalse(types.contains(DiskImageType.UNDEFINED));
		Assert.assertFalse(types.contains(DiskImageType.RDSK));
		Assert.assertEquals("ADF (Amiga floppy or hard disk)", DiskImageType.ADF.getOpenAsName());
	}
}
