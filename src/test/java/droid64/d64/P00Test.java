package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/**
 * Files in PC64 containers (.P00, .R00 etc), which have the Commodore name, and the record length of a REL file,
 * which a file on the local file system doesn't have otherwise.
 */
public class P00Test {

	private static final DiskImageType[] TYPES = { DiskImageType.D64, DiskImageType.D67, DiskImageType.D71,
			DiskImageType.D80, DiskImageType.D81, DiskImageType.D82, DiskImageType.D88, DiskImageType.D90_9060 };
	private static final int HEADER = 0x1a;

	/** A REL file is written as a .R00 file, with its name and record length before its data. */
	@Test
	public void testExportRelFile() throws Exception {
		var image = newImage(DiskImageType.D64);
		var data = randomBytes(1000, 1);
		Assert.assertTrue("saved", image.saveRelFile(relEntry("RELFILE", 64), data));
		image.readDirectory();
		var export = image.getExportFile(0);
		Assert.assertEquals("extension", "r00", export.extension);
		var p00 = export.data;
		Assert.assertEquals("header and data", HEADER + data.length, p00.length);
		Assert.assertArrayEquals("signature", "C64File\0".getBytes(StandardCharsets.US_ASCII), Arrays.copyOfRange(p00, 0, 8));
		var name = new byte[16];
		System.arraycopy("RELFILE".getBytes(StandardCharsets.US_ASCII), 0, name, 0, 7);
		Assert.assertArrayEquals("name padded with zeroes", name, Arrays.copyOfRange(p00, 8, 0x18));
		Assert.assertEquals("after the name", 0, p00[0x18]);
		Assert.assertEquals("record length", 64, p00[0x19]);
		Assert.assertArrayEquals("data", data, Arrays.copyOfRange(p00, HEADER, p00.length));
		assertImportsRelFile(p00, "RELFILE", 64, data);
	}

	/** A record length up to 254 is kept, and a REL file of full blocks too. */
	@Test
	public void testLongRecords() throws Exception {
		var image = newImage(DiskImageType.D81);
		var data = randomBytes(3 * 254, 2);
		Assert.assertTrue("saved", image.saveRelFile(relEntry("LONG", 254), data));
		image.readDirectory();
		var export = image.getExportFile(0);
		Assert.assertEquals("record length", 254, export.data[0x19] & 0xff);
		assertImportsRelFile(export.data, "LONG", 254, data);
	}

	/** Other files are written as their data, with the extension of their type. */
	@Test
	public void testExportOtherFile() throws Exception {
		var image = newImage(DiskImageType.D64);
		var data = randomBytes(100, 3);
		Assert.assertTrue("saved", image.saveFile(newFile("PLAIN", FileType.SEQ), false, data));
		image.readDirectory();
		var export = image.getExportFile(0);
		Assert.assertNull("extension of the type", export.extension);
		Assert.assertArrayEquals("data", data, export.data);
	}

	/**
	 * A .P00 file is saved as a PRG file with the name in it, which can have characters a file name on the local
	 * file system can't, and the data after the header.
	 */
	@Test
	public void testImportPrgFile() throws Exception {
		var data = randomBytes(500, 4);
		var p00 = new byte[HEADER + data.length];
		System.arraycopy("C64File\0".getBytes(StandardCharsets.US_ASCII), 0, p00, 0, 8);
		var name = "GAME/2*".getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(name, 0, p00, 8, name.length);
		System.arraycopy(data, 0, p00, HEADER, data.length);
		var image = newImage(DiskImageType.D64);
		var file = newFile("game_2_.p00", CbmFile.getFileTypeFromFileExtension("game_2_.p00"));
		Assert.assertTrue("saved", image.saveFile(file, false, p00));
		image.readDirectory();
		var cf = image.getCbmFile(0);
		Assert.assertEquals("name in the header", "GAME/2*", cf.getName());
		Assert.assertEquals("type of the extension", FileType.PRG, cf.getFileType());
		Assert.assertArrayEquals("data", data, image.getFileData(0));
	}

	/** A header without a name is not a PC64 file, and is saved as it is. */
	@Test
	public void testHeaderWithoutName() throws Exception {
		var p00 = new byte[HEADER + 10];
		System.arraycopy("C64File\0".getBytes(StandardCharsets.US_ASCII), 0, p00, 0, 8);
		Assert.assertThrows(CbmException.class, () -> P00.parse(p00, FileType.PRG));
		var image = newImage(DiskImageType.D64);
		Assert.assertTrue("saved", image.saveFile(newFile("NONAME", FileType.PRG), false, p00));
		image.readDirectory();
		Assert.assertEquals("its own name", "NONAME", image.getCbmFile(0).getName());
		Assert.assertArrayEquals("the data as it is", p00, image.getFileData(0));
	}

	/** The type is the first letter of a PC64 extension, which is followed by a number. */
	@Test
	public void testFileTypeOfExtension() {
		Assert.assertEquals(FileType.REL, CbmFile.getFileTypeFromFileExtension("file.r00"));
		Assert.assertEquals(FileType.SEQ, CbmFile.getFileTypeFromFileExtension("FILE.S01"));
		Assert.assertEquals(FileType.USR, CbmFile.getFileTypeFromFileExtension("file.u12"));
		Assert.assertEquals(FileType.DEL, CbmFile.getFileTypeFromFileExtension("file.d00"));
		Assert.assertEquals(FileType.PRG, CbmFile.getFileTypeFromFileExtension("file.p00"));
		Assert.assertNull(P00.getFileType("file.x00"));
		Assert.assertNull(P00.getFileType("file.r0"));
		Assert.assertNull(P00.getFileType("file.rxx"));
		Assert.assertNull(P00.getFileType("r00"));
	}

	/**
	 * Save the .R00 file on a new image of each type, like a file from a folder, and check that it is a REL file with
	 * the name and record length, with side sectors, which makes the same .R00 file.
	 */
	private static void assertImportsRelFile(byte[] p00, String name, int recordLength, byte[] data) throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var file = newFile("other_name.r00", CbmFile.getFileTypeFromFileExtension("other_name.r00"));
			Assert.assertTrue(type + " saved", image.saveFile(file, false, p00));
			image.readBAM();
			image.readDirectory();
			var cf = image.getCbmFile(0);
			Assert.assertEquals(type + ": the name in the header", name, cf.getName());
			Assert.assertEquals(type + ": a REL file", FileType.REL, cf.getFileType());
			Assert.assertEquals(type + ": record length", recordLength, cf.getRecordLength());
			Assert.assertNotEquals(type + ": side sectors", 0, cf.getRelTrack());
			Assert.assertEquals(type + ": no errors " + image.getValidationErrorList(), 0, image.validate(new ArrayList<>()).intValue());
			Assert.assertArrayEquals(type + ": data", data, image.getFileData(0));
			Assert.assertArrayEquals(type + ": the same .R00 file", p00, image.getExportFile(0).data);
		}
	}

	private static CbmFile relEntry(String name, int recordLength) {
		var rel = newFile(name, FileType.REL);
		rel.setFileScratched(false);
		rel.setFileClosed(true);
		// The record length is in the byte after the side sector, where GEOS files have their structure
		rel.setGeos(0, recordLength);
		rel.setRecordLength(recordLength);
		return rel;
	}

	private static CbmFile newFile(String name, FileType type) {
		var cf = new CbmFile();
		cf.setName(name);
		cf.setNameAsBytes(name.getBytes());
		cf.setFileType(type);
		return cf;
	}

	private static byte[] randomBytes(int length, int seed) {
		var data = new byte[length];
		new Random(seed).nextBytes(data);
		return data;
	}

	private static DiskImage newImage(DiskImageType type) throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("p00", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue(type + " new image", type.getInstance(console).saveNewImage(file, "P00", "01"));
		var image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
		return image;
	}
}
