package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D81Test extends DiskImageBaseTest {

	/**
	 * A partition is validated against its own BAM, in sectors 1 and 2 of its first track, for tracks 1 to 40 and 41
	 * to 80. Damage in it is found and repaired, and the files stay.
	 */
	@Test
	public void testValidateAndRepairPartitions() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("partitions", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "PARTITIONS", "01"));
		var parts = new ArrayList<CbmFile>();
		for (var name : new String[] { "LOW", "HIGH" }) {
			var d81 = reload(file, console);
			// 30 tracks below the BAM track fill tracks 1 to 30, so the next one is above it
			var part = d81.makedir(name, 40 * (parts.isEmpty() ? 30 : 10), "01");
			Assert.assertNotNull(name, part);
			Assert.assertTrue(d81.save());
			parts.add(part);
		}
		Assert.assertTrue("above the BAM track", parts.get(1).getTrack() > 40);
		for (var part : parts) {
			var d81 = openPartition(file, console, part);
			var data = new byte[5000];
			new java.util.Random(part.getTrack()).nextBytes(data);
			var cbmFile = new CbmFile();
			cbmFile.setName("Q");
			cbmFile.setNameAsBytes("Q".getBytes());
			cbmFile.setFileType(FileType.PRG);
			Assert.assertTrue(d81.saveFile(cbmFile, false, data));
			Assert.assertTrue(d81.save());

			d81 = openPartition(file, console, part);
			Assert.assertEquals(part.getName() + " valid", 0, d81.validate(new ArrayList<>()).intValue());
			// A block of the file marked free, and an unused block on the last track marked used
			d81.markSectorFree(d81.getCbmFile(0).getTrack(), d81.getCbmFile(0).getSector());
			d81.markSectorUsed(part.getTrack() + part.getSizeInBlocks() / 40 - 1, 39);
			Assert.assertTrue(d81.save());

			d81 = openPartition(file, console, part);
			Assert.assertEquals(part.getName() + " found", 2, d81.validate(new ArrayList<>()).intValue());
			Assert.assertEquals(part.getName() + " repaired", 0, d81.validate(new ArrayList<>(List.of(ValidationError.Error.values()))).intValue());
			Assert.assertTrue(d81.save());
			d81 = openPartition(file, console, part);
			Assert.assertEquals(part.getName() + " valid after repair", 0, d81.validate(new ArrayList<>()).intValue());
			Assert.assertArrayEquals(part.getName() + " file", data, d81.getFileData(0));
		}
		Assert.assertEquals("the disk", 0, reload(file, console).validate(new ArrayList<>()).intValue());
	}

	private static D81 reload(File file, StringOutputStream console) throws Exception {
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		return d81;
	}

	private static D81 openPartition(File file, StringOutputStream console, CbmFile part) throws Exception {
		var d81 = reload(file, console);
		d81.readPartition(part.getTrack(), 0, part.getSizeInBlocks());
		d81.readBAM();
		d81.setParent(d81.getPartitionFile(part.getTrack()));
		d81.readDirectory();
		return d81;
	}

	@Test
	public void testRepairUsedSectorMarkedFree() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("repair", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "REPAIR", "01"));
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		var data = new byte[5000];
		new java.util.Random(81).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("KEEP");
		cbmFile.setNameAsBytes("KEEP".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue(d81.saveFile(cbmFile, false, data));
		Assert.assertTrue(d81.save());

		// The BAM says the first block of the file is free
		d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		d81.markSectorFree(d81.getCbmFile(0).getTrack(), d81.getCbmFile(0).getSector());
		Assert.assertTrue(d81.save());

		d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		Assert.assertEquals("found", 1, d81.validate(new ArrayList<>()).intValue());
		Assert.assertEquals("repaired", 0, d81.validate(new ArrayList<>(List.of(ValidationError.Error.ERROR_USED_SECTOR_IS_FREE))).intValue());
		Assert.assertEquals("valid after the repair", 0, d81.validate(new ArrayList<>()).intValue());

		// A new file doesn't overwrite the block
		var other = new CbmFile();
		other.setName("NEW");
		other.setNameAsBytes("NEW".getBytes());
		other.setFileType(FileType.PRG);
		Assert.assertTrue(d81.saveFile(other, false, new byte[5000]));
		Assert.assertArrayEquals("the file is intact", data, d81.getFileData(0));
	}

	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("wrongbam", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		// Track 39, next to the directory, is where the first block goes. All its sectors are used, but its
		// free counter in the BAM still says they are free.
		int counter = d81.getSectorOffset(40, 1) + 6 * (39 - 1) + 0x10;
		int free = d81.getCbmDiskValue(counter);
		for (int s = 0; s < d81.getMaxSectors(39); s++) {
			d81.markSectorUsed(39, s);
		}
		d81.setCbmDiskValue(counter, free);
		d81.readBAM();

		var data = new byte[1000];
		new java.util.Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d81.saveFile(cbmFile, false, data));
		Assert.assertTrue(d81.save());

		var reread = DiskImage.getDiskImage(file, console);
		reread.readBAM();
		reread.readDirectory();
		Assert.assertEquals("the header is intact", "WRONG BAM", reread.getBam().getDiskName().replace('\u00a0', ' ').trim());
		Assert.assertEquals("the directory is intact", 1, reread.getFilesUsedCount());
		Assert.assertEquals("SAVED", reread.getCbmFile(0).getName());
		Assert.assertNotEquals("not on the full track", 39, reread.getCbmFile(0).getTrack());
		Assert.assertArrayEquals("data", data, reread.getFileData(0));
	}

	/** It is 3160 free blocks on a blank formatted D81 image */
	private static final int BLOCKS_FREE = 3160;

	@Override
	@Test
	public void testToString() {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D81(DiskImageType.D81, consoleStream).toString().isEmpty());
	}

	@Override
	@Test
	public void testBlankNewImage() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		new D81(DiskImageType.D81, d81.cbmDisk, consoleStream);
		// The same object, through another variable
		var same = d81;
		Assert.assertEquals(same, d81);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 BLANK", "00D81"));
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free block count ", BLOCKS_FREE, d81.getBlocksFree());
		Assert.assertEquals("File number max ", 0, d81.getFilesUsedCount());
		Assert.assertEquals("D64 image type ", DiskImageType.D81, d81.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), d81.validate(new ArrayList<ValidationError.Error>()));
		DiskImage img = d81.readImage(imgFile);
		Assert.assertNotNull("Read image ", img);
		Assert.assertEquals("Image type ", DiskImageType.D81, img.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img.cbmDisk.length], consoleStream);
		img.renameImage("NEW NAME", "ID");
	}

	@Override
	@Test
	public void testImportExportSizes() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var img = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", img.saveNewImage(imgFile, "D81 SIZES", "00D81"));
		for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
			importExportFile(img, 1, i, true);
		}
	}

	@Override
	@Test
	public void testImportExportNumFiles() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var img = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", img.saveNewImage(imgFile, "D81 NUM FILES", "00D81"));
		importExportNumfiles(img, imgFile, D81.FILE_NUMBER_LIMIT, BLOCKS_FREE);
	}

	@Test
	public void testMkdir() throws Exception {
		// prepare image file
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 MKDIR TEST", "00D81"));
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks initially", BLOCKS_FREE, d81.getBlocksFree());

		// P1: tracks 1-3 (request 0 blocks which should return 3*40 blocks)
		mkPart("P1", 0, 1, 0*40, BLOCKS_FREE - 3*40, d81, imgFile);
		// P2: tracks 4-7 (should be created just above the previous)
		mkPart("P2", 1, 4, 4*40, BLOCKS_FREE - 3*40 - 4*40, d81, imgFile);
		// P3: tracks 8-37 (take all but 2 tracks below BAM track)
		mkPart("P3", 2, 8, 30*40, BLOCKS_FREE - 3*40 - 4*40 - 30*40, d81, imgFile);
		// P4: tracks 41-43 (should be created just above BAM track)
		mkPart("P4", 3, 41, 3*40, BLOCKS_FREE - 3*40 - 4*40 - 30*40 - 3*40, d81, imgFile);

		// P5 (expects failure due to not enough space)
		try {
			d81.makedir("P5", 38*40, "05");
			Assert.fail("Shouldn't be possible to create larger partition than available space");
		} catch (CbmException e) {
			// ignored
		}
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks after P5", BLOCKS_FREE - 3*40 - 4*40 - 30*40 - 3*40, d81.getBlocksFree());

		// P6: tracks 44-80 (all remaining free tracks)
		mkPart("P6", 4, 44, 37*40, BLOCKS_FREE - 3*40 - 4*40 - 30*40 - 3*40 - 37*40, d81, imgFile);

		// Now only track 38 and 39 are free. Need at least 2 tracks for a partition.
	}

	@Test
	public void testCopyToPartition() throws Exception {

		// prepare image file
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 COPY PART", "00D81"));
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks initially", BLOCKS_FREE, d81.getBlocksFree());
		Assert.assertEquals("Expect no files before", 0, d81.filesUsedCount);

		// P1: tracks 1-3 (request 0 blocks which should return 3*40 blocks)
		CbmFile p1 = mkPart("P1", 0, 1, 0*40, BLOCKS_FREE - 3*40, d81, imgFile);
		d81.setParent(null);
		Assert.assertNotNull(p1);
		Assert.assertEquals("Track of P1 partition", 1, p1.getTrack());

		d81.readDirectory();
		assertFileNames("Expect 1 file (P1 partition)", d81, "P1");
		Assert.assertEquals("Track of P1 partition", 1, d81.getCbmFile(0).getTrack());
		Assert.assertEquals("Block count of P1 partition", 3*40, d81.getCbmFile(0).getSizeInBlocks());

		// PARTFILE_1.1

		var cf = d81.getPartitionFile(2);
		d81.setParent(cf);
		
		Assert.assertNotNull("Failed to set partition: ", cf);
		Assert.assertNotNull(d81.getPartitionFile(1));
		d81.setParent(d81.getPartitionFile(1));

		byte[] data11 = generateRandom(400);
		CbmFile pf1 = addFileToImage(d81, "PARTFILE 1.1", data11);
		Assert.assertNotNull("Write file 1.1: ",pf1);
		Assert.assertTrue("Write D81 image", d81.saveAs(imgFile));
		Assert.assertEquals("Partfile 1.1", 1, d81.filesUsedCount);

		d81.setParent(null);
		d81.readDirectory();
		assertFileNames("Expect 1 file (P1 partition)", d81, "P1");

		d81.setParent(d81.getPartitionFile(1));
		d81.readDirectory();
		assertFileNames("Expect 1 file (PARTFILE 1.1) in P1", d81, "PARTFILE 1.1");

		Assert.assertTrue("Read file data ", compareData(data11, d81.getFileData(0)));

		// P2: track 4-8
		d81.setParent(null);
		d81.readBAM();
		CbmFile p2 = mkPart("P2", 1, 4, 5*40, BLOCKS_FREE - 3*40 - 5*40, d81, imgFile);
		Assert.assertNotNull(p2);
		Assert.assertEquals("Track of P2 partition", 4, p2.getTrack());

		d81.setParent(null);
		d81.readDirectory();
		assertFileNames("Expect 2 files (P1 & P2 partitions)", d81, "P1", "P2");
		Assert.assertEquals("Block count of P2 partition", 5*40, d81.getCbmFile(1).getSizeInBlocks());
		Assert.assertEquals("Track of P2 partition", 4, d81.getCbmFile(1).getTrack());

		d81.setParent(d81.getPartitionFile(4));
	}

	/** Check the names of the files in the root or the open partition, in order. */
	private static void assertFileNames(String message, D81 d81, String... names) {
		var actual = new ArrayList<String>();
		for (int i = 0; i < d81.filesUsedCount; i++) {
			actual.add(d81.getCbmFile(i).getName());
		}
		Assert.assertEquals(message, List.of(names), actual);
	}

	@Test
	public void testFillPartitionWithFiles() throws Exception {
		// prepare image file
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 PARTFILES", "00D81"));
		d81.markSectorUsed(1, 1); // mark a block on track as used
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks initially", BLOCKS_FREE - 1, d81.getBlocksFree());
		Assert.assertEquals("Expect no files before", 0, d81.filesUsedCount);
		// create partition
		mkPart("P1", 0, 2, 10*40, BLOCKS_FREE - 1 - 10*40, d81, imgFile);
		d81.setParent(d81.getPartitionFile(2));
		// add max number of files to partition
		for (int i=0; i < D81.FILE_NUMBER_LIMIT; i++) {
			CbmFile cf = addFileToImage(d81, String.format("PARTFILE_%03d",i), generateRandom(200));
			Assert.assertNotNull("Write file "+i, cf);
			Assert.assertTrue("Write D81 image", d81.saveAs(imgFile));
		}
		// try to add one file more than max number of files
		CbmFile cbmFile = new CbmFile();
		cbmFile.setName("PARTFILE_FAIL");
		cbmFile.setFileType(FileType.PRG);
		cbmFile.setLoadAddr(0);
		Assert.assertFalse("Could add too many files", d81.saveFile(cbmFile, false, generateRandom(200)));
	}

	@Test
	public void testIsTrackInCurrentPartition() throws Exception {
		// prepare image file
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 TRK PART", "00D81"));
		d81.markSectorUsed(1, 1); // mark a block on track as used
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks initially", BLOCKS_FREE - 1, d81.getBlocksFree());
		Assert.assertEquals("Expect no files before", 0, d81.filesUsedCount);

		// P1: tracks 2-6 (request 200 blocks)
		mkPart("P1", 0, 2, 200, BLOCKS_FREE - 1 - 5*40, d81, imgFile);

		d81.setParent(null);
		IntStream.range(1, 80).forEach(trk -> Assert.assertTrue("No partition set - " + trk, d81.isTrackInCurrentPartition(trk)));
		
		d81.setParent(d81.getPartitionFile(2));

		Assert.assertFalse("Before partition", d81.isTrackInCurrentPartition(1));
		IntStream.range(2, 6).forEach(trk -> Assert.assertTrue("Partition set - " + trk, d81.isTrackInCurrentPartition(trk)));
		IntStream.range(7, 80).forEach(trk -> Assert.assertFalse("After partition - " + trk, d81.isTrackInCurrentPartition(trk)));
	}

	@Test
	public void testCreateAndDeletePartition() throws Exception {

		// prepare image file
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d81", true);
		var d81 = new D81(DiskImageType.D81, consoleStream);
		Assert.assertTrue("Create D81 image ", d81.saveNewImage(imgFile, "D81 DEL PART", "00D81"));
		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks initially", BLOCKS_FREE, d81.getBlocksFree());
		Assert.assertEquals("Expect no files before", 0, d81.filesUsedCount);

		// P1: tracks 1-5 (request 200 blocks)1
		mkPart("P1", 0, 1, 200, BLOCKS_FREE - 5*40, d81, imgFile);
		d81.readDirectory();
		Assert.assertEquals("Expect one CBM file", 1, d81.filesUsedCount);


		// read file
		CbmFile partFile = d81.findFile("P1", FileType.CBM);
		Assert.assertNotNull("P1 CBM file ", partFile);
		Assert.assertEquals("Partition size", 200, partFile.getSizeInBlocks());

		d81.deleteFile(partFile);
		Assert.assertTrue("write image ", d81.saveAs(imgFile));

		d81.readDirectory();
		d81.readBAM();
		Assert.assertEquals("Free blocks after delete", BLOCKS_FREE, d81.getBlocksFree());
		Assert.assertEquals("Expect no files after", 0, d81.filesUsedCount);
	}

	private CbmFile mkPart(final String pName, final int fileNum, final int track, final int size, final int free, D81 d81, File imgFile) throws CbmException {
		int partSize = Math.max(3*40, size);

		Assert.assertEquals(pName+": Free blocks before ", free + partSize, d81.getBlocksFree());
		CbmFile pf = d81.makedir(pName, size, String.format("%02d", fileNum));
		Assert.assertNotNull("makedir failed: ", pf);
		Assert.assertTrue(pName+": write image ", d81.saveAs(imgFile));
		d81.readDirectory();
		d81.readBAM();

		CbmFile cf = d81.getCbmFile(fileNum);
		Assert.assertNotNull(pName+":entry", cf);
		Assert.assertEquals(pName+":name", pName, cf.getName());
		Assert.assertEquals(pName+":type", FileType.CBM, cf.getFileType());
		Assert.assertEquals(pName+":size", partSize, cf.getSizeInBlocks());
		Assert.assertEquals(pName+":sector", 0, cf.getSector());
		Assert.assertEquals(pName+":track", track, cf.getTrack());
		Assert.assertEquals(pName+": Free blocks after", free, d81.getBlocksFree());

		d81.readPartition(track, 0, partSize);
		d81.readBAM();
		d81.setParent(null);
		return pf;
	}

	/** A partition can end on the last track before the BAM track, and is still a partition after a reload. */
	@Test
	public void testPartitionEndingBeforeBamTrack() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("track39", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "TRACK39", "01"));
		var d81 = reload(file, console);
		Assert.assertNotNull(d81.makedir("FIRST", 40 * 36, "01"));
		var last = d81.makedir("LAST", 40 * 3, "01");
		Assert.assertEquals("tracks 37 to 39", 37, last.getTrack());
		Assert.assertTrue(d81.save());
		d81 = reload(file, console);
		Assert.assertNotNull(d81.getPartitionFile(39));
		Assert.assertEquals("LAST", d81.getPartitionFile(39).getName());
	}

	/** A partition is on tracks all below the BAM track or all above it, within the image. */
	@Test
	public void testPartitionBounds() {
		var d81 = new D81(DiskImageType.D81, new StringOutputStream());
		Assert.assertTrue("37 to 39", d81.isPartition(cbmEntry(37, 120)));
		Assert.assertFalse("over the BAM track", d81.isPartition(cbmEntry(38, 120)));
		Assert.assertTrue("78 to 80", d81.isPartition(cbmEntry(78, 120)));
		Assert.assertFalse("past track 80", d81.isPartition(cbmEntry(79, 120)));
	}

	private static CbmFile cbmEntry(int track, int blocks) {
		var cf = new CbmFile();
		cf.setFileType(FileType.CBM);
		cf.setTrack(track);
		cf.setSector(0);
		cf.setSizeInBlocks(blocks);
		return cf;
	}
}
