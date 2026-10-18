package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.d64.DiskImage.GeosParts;
import droid64.gui.StringOutputStream;

/**
 * GEOS files as CVT files: the directory entry, info block, record table and data, and back to a GEOS file with
 * new blocks on another image.
 */
public class CvtTest {

	private static final DiskImageType[] TYPES = { DiskImageType.D64, DiskImageType.D67, DiskImageType.D71,
			DiskImageType.D80, DiskImageType.D81, DiskImageType.D82, DiskImageType.D88, DiskImageType.D90_9060 };
	private static final int BLOCK = 254;
	private static final int GEOS_APPLICATION = 6;
	/** Year, month, day, hour and minute */
	private static final int[] DATE = { 88, 8, 19, 13, 35 };

	/** A sequential GEOS file is its entry, its info block and its data. */
	@Test
	public void testSequentialFile() throws Exception {
		var image = newImage(DiskImageType.D64);
		var data = randomBytes(600, 1);
		var info = infoBlock(2);
		Assert.assertTrue("saved", image.saveGeosFile(geosEntry("SEQFILE", 0, 1 + 3), data, new GeosParts(info, null, null)));
		image.readDirectory();
		var cvt = image.getCvtData(0).orElse(null);
		Assert.assertNotNull("a GEOS file", cvt);
		Assert.assertEquals("entry, info block and data", 2 * BLOCK + data.length, cvt.length);
		assertHeader(cvt, "SEQFILE", 0, 4);
		Assert.assertArrayEquals("info block", info, Arrays.copyOfRange(cvt, BLOCK, 2 * BLOCK));
		Assert.assertArrayEquals("data", data, Arrays.copyOfRange(cvt, 2 * BLOCK, cvt.length));
		assertCopies(cvt, "SEQFILE");
	}

	/**
	 * A VLIR file has a record table with the blocks and the last byte of each record, and the records each from a
	 * new block. A record which doesn't exist, the end of the records, and a record which fills its last block keep
	 * their meaning.
	 */
	@Test
	public void testVlirFile() throws Exception {
		var image = newImage(DiskImageType.D64);
		var index = new byte[BLOCK];
		var records = new byte[BLOCK / 2][];
		records[0] = randomBytes(300, 2);
		// Record 1 doesn't exist
		index[3] = (byte) 0xff;
		records[2] = randomBytes(BLOCK, 3);
		records[3] = randomBytes(10, 4);
		var info = infoBlock(3);
		// Info, index, and 2 + 1 + 1 record blocks
		Assert.assertTrue("saved", image.saveGeosFile(geosEntry("VLIRFILE", 1, 6), new byte[0], new GeosParts(info, index, records)));
		image.readDirectory();
		var cvt = image.getCvtData(0).orElse(null);
		Assert.assertNotNull("a GEOS file", cvt);
		assertHeader(cvt, "VLIRFILE", 1, 6);
		Assert.assertArrayEquals("info block", info, Arrays.copyOfRange(cvt, BLOCK, 2 * BLOCK));
		var table = Arrays.copyOfRange(cvt, 2 * BLOCK, 3 * BLOCK);
		var expected = new byte[BLOCK];
		setPair(expected, 0, 2, 300 - BLOCK + 1);
		setPair(expected, 1, 0, 0xff);
		setPair(expected, 2, 1, 0xff);
		setPair(expected, 3, 1, 11);
		Assert.assertArrayEquals("record table", expected, table);
		// Each record from a new block, and the last one without the rest of its block
		int start = 3 * BLOCK;
		Assert.assertArrayEquals("record 0", records[0], Arrays.copyOfRange(cvt, start, start + 300));
		Assert.assertArrayEquals("record 2", records[2], Arrays.copyOfRange(cvt, start + 2 * BLOCK, start + 3 * BLOCK));
		Assert.assertArrayEquals("record 3", records[3], Arrays.copyOfRange(cvt, start + 3 * BLOCK, cvt.length));
		Assert.assertEquals("length", start + 3 * BLOCK + 10, cvt.length);
		assertCopies(cvt, "VLIRFILE");
	}

	/** Other files are not GEOS files. */
	@Test
	public void testNotGeosFile() throws Exception {
		var image = newImage(DiskImageType.D64);
		var file = new CbmFile();
		file.setName("PLAIN");
		file.setNameAsBytes("PLAIN".getBytes());
		file.setFileType(FileType.PRG);
		Assert.assertTrue("saved", image.saveFile(file, false, randomBytes(100, 5)));
		image.readDirectory();
		Assert.assertTrue("not a GEOS file", image.getCvtData(0).isEmpty());
	}

	/** Data which only starts like a CVT file, like one cut short, is saved as it is. */
	@Test
	public void testDamagedCvtIsSavedAsItIs() throws Exception {
		var image = newImage(DiskImageType.D64);
		var index = new byte[BLOCK];
		var records = new byte[BLOCK / 2][];
		records[0] = randomBytes(1000, 6);
		Assert.assertTrue("saved", image.saveGeosFile(geosEntry("VLIRFILE", 1, 7), new byte[0], new GeosParts(infoBlock(4), index, records)));
		image.readDirectory();
		var cvt = image.getCvtData(0).orElseThrow();
		var shortCvt = Arrays.copyOf(cvt, cvt.length - 1);
		Assert.assertThrows(CbmException.class, () -> Cvt.parse(shortCvt));
		var copy = newImage(DiskImageType.D64);
		var file = new CbmFile();
		file.setName("SHORT");
		file.setNameAsBytes("SHORT".getBytes());
		file.setFileType(FileType.SEQ);
		Assert.assertTrue("saved", copy.saveFile(file, false, shortCvt));
		copy.readDirectory();
		Assert.assertEquals("its own name", "SHORT", copy.getCbmFile(0).getName());
		Assert.assertArrayEquals("the data as it is", shortCvt, copy.getFileData(0));
	}

	/**
	 * Save the CVT file on a new image of each type, like a file from a folder, and check that it is the same GEOS
	 * file, which makes the same CVT file.
	 */
	private static void assertCopies(byte[] cvt, String name) throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var file = new CbmFile();
			file.setName("OTHER NAME");
			file.setNameAsBytes("OTHER NAME".getBytes());
			file.setFileType(FileType.PRG);
			int free = image.getBlocksFree();
			Assert.assertTrue(type + " saved", image.saveFile(file, false, cvt));
			image.readBAM();
			image.readDirectory();
			var cf = image.getCbmFile(0);
			Assert.assertEquals(type + ": the name in the CVT file", name, cf.getName());
			Assert.assertTrue(type + ": a GEOS file", image.isGeosFile(cf));
			Assert.assertEquals(type + ": blocks in the entry", free - image.getBlocksFree(), cf.getSizeInBlocks());
			Assert.assertEquals(type + ": no errors " + image.getValidationErrorList(), 0, image.validate(new ArrayList<>()).intValue());
			Assert.assertArrayEquals(type + ": the same CVT file", cvt, image.getCvtData(0).orElse(null));
		}
	}

	/** Check the directory entry and the signature in the first block. */
	private static void assertHeader(byte[] cvt, String name, int structure, int blocks) {
		Assert.assertEquals("closed USR file", 0x83, cvt[0] & 0xff);
		Assert.assertEquals("no data track", 0, cvt[1]);
		Assert.assertEquals("no data sector", 0, cvt[2]);
		var nameBytes = Arrays.copyOfRange(cvt, 3, 3 + name.length());
		Assert.assertEquals("name", name, new String(nameBytes, StandardCharsets.US_ASCII));
		Assert.assertEquals("no info track", 0, cvt[0x13]);
		Assert.assertEquals("no info sector", 0, cvt[0x14]);
		Assert.assertEquals("structure", structure, cvt[0x15]);
		Assert.assertEquals("GEOS type", GEOS_APPLICATION, cvt[0x16]);
		for (int i = 0; i < DATE.length; i++) {
			Assert.assertEquals("date and time " + i, DATE[i], cvt[0x17 + i]);
		}
		Assert.assertEquals("blocks", blocks, cvt[0x1c] & 0xff | (cvt[0x1d] & 0xff) << 8);
		var signature = ((structure == 1 ? "PRG" : "SEQ") + " formatted GEOS file V1.0\0").getBytes(StandardCharsets.US_ASCII);
		Assert.assertArrayEquals("signature", signature, Arrays.copyOfRange(cvt, 0x1e, 0x1e + signature.length));
		for (int i = 0x1e + signature.length; i < BLOCK; i++) {
			Assert.assertEquals("after the signature " + i, 0, cvt[i]);
		}
	}

	private static void setPair(byte[] table, int recordNumber, int blocks, int last) {
		table[recordNumber * 2] = (byte) blocks;
		table[recordNumber * 2 + 1] = (byte) last;
	}

	/** @return an entry of a closed USR file with the GEOS bytes of an application, with a date */
	static CbmFile geosEntry(String name, int structure, int blocks) {
		var cf = new CbmFile();
		cf.setName(name);
		cf.setNameAsBytes(name.getBytes());
		cf.setFileType(FileType.USR);
		cf.setFileScratched(false);
		cf.setFileClosed(true);
		cf.setGeos(0, structure);
		cf.setGeos(1, GEOS_APPLICATION);
		for (int i = 0; i < DATE.length; i++) {
			cf.setGeos(2 + i, DATE[i]);
		}
		cf.setSizeInBlocks(blocks);
		return cf;
	}

	/** @return an info block with an icon, and other random bytes */
	static byte[] infoBlock(int seed) {
		var info = randomBytes(BLOCK, seed);
		info[0] = 0x03;
		info[1] = 0x15;
		info[2] = (byte) 0xbf;
		return info;
	}

	private static byte[] randomBytes(int length, int seed) {
		var data = new byte[length];
		new Random(seed).nextBytes(data);
		return data;
	}

	private static DiskImage newImage(DiskImageType type) throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("cvt", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue(type + " new image", type.getInstance(console).saveNewImage(file, "CVT", "01"));
		var image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
		return image;
	}

	/** A sequential GEOS file without data is only its entry and info block, and is still a CVT file. */
	@Test
	public void testEmptySequentialFileIsCvt() {
		var cvt = new byte[2 * BLOCK];
		System.arraycopy("PRG formatted GEOS file V1.0".getBytes(StandardCharsets.ISO_8859_1), 0, cvt, 0x1e, 28);
		Assert.assertTrue("exactly two blocks", Cvt.isCvt(cvt));
		Assert.assertFalse("less than two blocks", Cvt.isCvt(Arrays.copyOf(cvt, cvt.length - 1)));
	}
}
