package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import droid64.gui.StringOutputStream;

/**
 * Damage an image in one way at a time, and check that validation finds it and that a repair fixes what can be
 * repaired.
 */
@RunWith(Parameterized.class)
public class ValidateDamageTest {

	private static final int ENTRY_TYPE = 2;
	private static final int ENTRY_TRACK = 3;
	private static final int ENTRY_SECTOR = 4;
	private static final int ENTRY_NAME = 5;
	private static final int CBM_TYPE = 0x85;
	private static final int USR_TYPE = 0x83;
	private static final int ENTRY_INFO_TRACK = 0x15;
	private static final int ENTRY_BLOCKS = 0x1e;
	private static final int GEOS_APPLICATION = 6;

	private final DiskImageType type;
	private DiskImage image;
	private byte[] dataA;

	public ValidateDamageTest(DiskImageType type) {
		this.type = type;
	}

	@Parameters(name = "{0}")
	public static Collection<DiskImageType> types() {
		return Arrays.asList(DiskImageType.D64, DiskImageType.D67, DiskImageType.D71, DiskImageType.D80,
				DiskImageType.D81, DiskImageType.D82, DiskImageType.D88, DiskImageType.D90_9060);
	}

	@Before
	public void setUp() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("damage", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "DAMAGE", "01"));
		image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
		dataA = new byte[1000];
		new Random(64).nextBytes(dataA);
		Assert.assertTrue("save A", image.saveFile(newFile("FILEA"), false, dataA));
		var dataB = new byte[1000];
		new Random(65).nextBytes(dataB);
		Assert.assertTrue("save B", image.saveFile(newFile("FILEB"), false, dataB));
		Assert.assertEquals("no errors before the damage", 0, validate());
	}

	@Test(timeout = 10000)
	public void testFileChainLoop() {
		int a = firstBlockOffset("FILEA");
		setLink(a, value(entry("FILEA") + ENTRY_TRACK), value(entry("FILEA") + ENTRY_SECTOR));
		assertFound(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_SEEN);
	}

	@Test(timeout = 10000)
	public void testFileChainOutsideImage() {
		setLink(firstBlockOffset("FILEA"), 255, 255);
		assertFound(ValidationError.Error.ERROR_FILE_SECTOR_OUTSIDE_IMAGE);
	}

	@Test(timeout = 10000)
	public void testFilesShareBlocks() {
		int a = entry("FILEA");
		int b = entry("FILEB");
		image.setCbmDiskValue(b + ENTRY_TRACK, value(a + ENTRY_TRACK));
		image.setCbmDiskValue(b + ENTRY_SECTOR, value(a + ENTRY_SECTOR));
		// As when the damaged image is loaded
		image.readDirectory();
		assertFound(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED);
		// The blocks that B had are used in the BAM, but by no file
		assertFound(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED);
	}

	@Test(timeout = 10000)
	public void testUsedSectorMarkedFree() throws Exception {
		int a = entry("FILEA");
		int track = value(a + ENTRY_TRACK);
		int sector = value(a + ENTRY_SECTOR);
		image.markSectorFree(track, sector);
		assertFound(ValidationError.Error.ERROR_USED_SECTOR_IS_FREE);

		image.validate(new ArrayList<>(List.of(ValidationError.Error.ERROR_USED_SECTOR_IS_FREE)));
		Assert.assertFalse("repaired", image.isSectorFree(track, sector));
		Assert.assertEquals("no errors after the repair", 0, validate());
		Assert.assertArrayEquals("A is intact", dataA, image.getFileData(0));
	}

	@Test(timeout = 10000)
	public void testUnusedSectorMarkedUsed() {
		image.readBAM();
		int blocksFree = image.getBlocksFree();
		var free = findFreeSector();
		image.markSectorUsed(free.getTrack(), free.getSector());
		image.readBAM();
		Assert.assertEquals("one less free block", blocksFree - 1, image.getBlocksFree());
		assertFound(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED);

		image.validate(new ArrayList<>(List.of(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED)));
		Assert.assertTrue("repaired", image.isSectorFree(free.getTrack(), free.getSector()));
		Assert.assertEquals("no errors after the repair", 0, validate());
		image.readBAM();
		Assert.assertEquals("the block is free again", blocksFree, image.getBlocksFree());
	}

	@Test(timeout = 10000)
	public void testDirectoryChainLoop() {
		int dirSector = sectorStart(entry("FILEA"));
		var ts = image.getSector(dirSector);
		setLink(dirSector, ts.getTrack(), ts.getSector());
		assertFound(ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_SEEN);
	}

	@Test(timeout = 10000)
	public void testDirectoryChainOutsideImage() {
		setLink(sectorStart(entry("FILEA")), 255, 255);
		assertFound(ValidationError.Error.ERROR_DIR_SECTOR_OUTSIDE_IMAGE);
	}

	@Test(timeout = 10000)
	public void testPartitionOnlyOnD81() {
		image.setCbmDiskValue(entry("FILEB") + ENTRY_TYPE, CBM_TYPE);
		image.readDirectory();
		if (type == DiskImageType.D81) {
			// A partition on a D81 is valid, when its blocks are. These are the blocks of FILEB.
			Assert.assertFalse("no partition error", errors().contains(ValidationError.Error.ERROR_PARTITIONS_UNSUPPORTED));
		} else {
			assertFound(ValidationError.Error.ERROR_PARTITIONS_UNSUPPORTED);
		}
	}

	@Test(timeout = 10000)
	public void testDeleteLeavesValidImage() throws Exception {
		image.readBAM();
		int blocksFree = image.getBlocksFree();
		image.deleteFile(image.getCbmFile(1));
		image.readBAM();
		image.readDirectory();
		Assert.assertTrue("blocks were freed", image.getBlocksFree() > blocksFree);
		Assert.assertEquals("no errors after delete", 0, validate());
		Assert.assertArrayEquals("A is intact", dataA, image.getFileData(0));
	}

	/** A line of directory art points at a block of the directory, and is not followed as a file. */
	@Test(timeout = 10000)
	public void testDirectoryArtIsNotAFile() {
		int b = entry("FILEB");
		freeChain(value(b + ENTRY_TRACK), value(b + ENTRY_SECTOR));
		var dirBlock = image.getSector(sectorStart(b));
		image.setCbmDiskValue(b + ENTRY_TYPE, USR_TYPE);
		image.setCbmDiskValue(b + ENTRY_TRACK, dirBlock.getTrack());
		image.setCbmDiskValue(b + ENTRY_SECTOR, dirBlock.getSector());
		image.setCbmDiskValue(b + ENTRY_BLOCKS, 0);
		image.readDirectory();
		Assert.assertEquals("valid: " + errors(), 0, validate());
	}

	/** A GEOS file has an info block besides its chain. */
	@Test(timeout = 10000)
	public void testGeosSequentialFile() {
		int b = entry("FILEB");
		var info = writeInfoBlock();
		setGeos(b, info, 0);
		image.readDirectory();
		Assert.assertEquals("valid: " + errors(), 0, validate());
	}

	/** The entry of a GEOS VLIR file points at an index block, with a chain for each record. */
	@Test(timeout = 10000)
	public void testGeosVlirFile() {
		makeGeosVlirFile();
		Assert.assertEquals("valid: " + errors(), 0, validate());
	}

	/** Deleting a GEOS file frees its info block too. */
	@Test(timeout = 10000)
	public void testDeleteGeosSequentialFile() throws Exception {
		image.readBAM();
		int blocksFree = image.getBlocksFree();
		var info = writeInfoBlock();
		setGeos(entry("FILEB"), info, 0);
		image.readDirectory();
		assertDeleteFileB(blocksFree, info);
	}

	/** Deleting a GEOS VLIR file frees its info block, index block and records. */
	@Test(timeout = 10000)
	public void testDeleteGeosVlirFile() throws Exception {
		image.readBAM();
		int blocksFree = image.getBlocksFree();
		var blocks = makeGeosVlirFile();
		assertDeleteFileB(blocksFree, blocks);
	}

	/** A copy of a GEOS file to another image has its info block. */
	@Test(timeout = 10000)
	public void testCopyGeosSequentialFile() throws Exception {
		var info = writeInfoBlock();
		setGeos(entry("FILEB"), info, 0);
		image.readDirectory();
		var copy = assertCopyFileB();
		Assert.assertArrayEquals("data", image.getFileData(1), copy.getFileData(0));
	}

	/** A copy of a GEOS VLIR file to another image has its info block, and its records with a new index block. */
	@Test(timeout = 10000)
	public void testCopyGeosVlirFile() throws Exception {
		var blocks = makeGeosVlirFile();
		var copy = assertCopyFileB();
		var cf = copy.getCbmFile(0);
		int index = copy.getSectorOffset(cf.getTrack(), cf.getSector());
		var recordBlock = new TrackSector(copy.getCbmDiskValue(index + 2), copy.getCbmDiskValue(index + 3));
		Assert.assertNotEquals("a block of the copy", 0, recordBlock.getTrack());
		Assert.assertArrayEquals("record 0", image.getData(blocks[2].getTrack(), blocks[2].getSector()),
				copy.getData(recordBlock.getTrack(), recordBlock.getSector()));
		Assert.assertEquals("no record 1", 0, copy.getCbmDiskValue(index + 4));
		Assert.assertEquals("no record 1", 0xff, copy.getCbmDiskValue(index + 5));
	}

	/**
	 * Copy FILEB, a GEOS file, to a new image of the type, as the copy button does.
	 * @return the new image, which is valid and has the same info block
	 */
	private DiskImage assertCopyFileB() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("geoscopy", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "COPY", "02"));
		var copy = DiskImage.getDiskImage(type, file, console);
		copy.readBAM();
		copy.readDirectory();
		var source = image.getCbmFile(1);
		var parts = image.getGeosParts(source);
		Assert.assertNotNull("a GEOS file", parts);
		Assert.assertTrue("copied", copy.saveGeosFile(new CbmFile(source), image.getFileData(1), parts));
		Assert.assertTrue(copy.save());
		copy = DiskImage.getDiskImage(type, file, console);
		copy.readBAM();
		copy.readDirectory();
		Assert.assertEquals("valid copy", 0, copy.validate(new ArrayList<>()).intValue());
		var cf = copy.getCbmFile(0);
		Assert.assertTrue("still a GEOS file", copy.isGeosFile(cf));
		Assert.assertArrayEquals("info block", image.getData(source.getRelTrack(), source.getRelSector()),
				copy.getData(cf.getRelTrack(), cf.getRelSector()));
		return copy;
	}

	/** A REL file copied to another image gets side sectors with its data blocks there. */
	@Test(timeout = 10000)
	public void testCopyRelFile() throws Exception {
		// More data blocks than one side sector has
		var data = new byte[130 * 254 + 100];
		new Random(66).nextBytes(data);
		var rel = newRelEntry("RELFILE", 64);
		Assert.assertTrue("saved", image.saveRelFile(rel, data));
		Assert.assertEquals("valid: " + errors(), 0, validate());
		var copy = newImage();
		var source = image.getCbmFile(2);
		Assert.assertEquals(FileType.REL, source.getFileType());
		Assert.assertTrue("copied", copy.saveRelFile(new CbmFile(source), image.getFileData(2)));
		Assert.assertTrue(copy.save());
		copy = DiskImage.getDiskImage(type, copy.getFile(), new StringOutputStream());
		copy.readBAM();
		copy.readDirectory();
		Assert.assertEquals("valid copy", 0, copy.validate(new ArrayList<>()).intValue());
		var cf = copy.getCbmFile(0);
		Assert.assertArrayEquals("data", data, copy.getFileData(0));
		Assert.assertEquals("record length", 64, cf.getRecordLength());
		var sideSectors = assertSideSectors(copy, cf, 64);
		Assert.assertEquals("two side sectors", 2, sideSectors);
		Assert.assertEquals("blocks", 131 + 2 + (copy.hasSuperSideSectors() ? 1 : 0), cf.getSizeInBlocks());
	}

	/** Data which fills its last block exactly has no empty block after it. */
	@Test(timeout = 10000)
	public void testRelFileFillingItsLastBlock() throws Exception {
		var rel = newRelEntry("RELFILE", 127);
		var data = new byte[3 * 254];
		new Random(67).nextBytes(data);
		Assert.assertTrue("saved", image.saveRelFile(rel, data));
		Assert.assertEquals("valid: " + errors(), 0, validate());
		Assert.assertArrayEquals("data", data, image.getFileData(2));
		Assert.assertEquals("3 data blocks and the side sectors", 3 + 1 + (image.hasSuperSideSectors() ? 1 : 0), rel.getSizeInBlocks());
		Assert.assertEquals("3 data blocks", 3, assertSideSectorBlocks(image, rel));
	}

	/**
	 * More than 6 side sectors need a super side sector, with the first side sector of each group of 6. An image
	 * without them can't save the file, and is as it was.
	 */
	@Test(timeout = 20000)
	public void testLargeRelFile() throws Exception {
		image.readBAM();
		int blocksFree = image.getBlocksFree();
		var rel = newRelEntry("BIGREL", 100);
		var data = new byte[800 * 254];
		new Random(68).nextBytes(data);
		boolean saved = image.saveRelFile(rel, data);
		if (!image.hasSuperSideSectors() || blocksFree < 810) {
			Assert.assertFalse("too large", saved);
			image.readBAM();
			Assert.assertEquals("as it was", blocksFree, image.getBlocksFree());
			Assert.assertEquals("valid: " + errors(), 0, validate());
			return;
		}
		Assert.assertTrue("saved", saved);
		Assert.assertEquals("valid: " + errors(), 0, validate());
		Assert.assertEquals("7 side sectors", 7, assertSideSectors(image, rel, 100));
		int pos = image.getSectorOffset(rel.getRelTrack(), rel.getRelSector());
		Assert.assertEquals("super side sector", 0xfe, value(pos + 2));
		var second = new TrackSector(value(pos + 5), value(pos + 6));
		Assert.assertNotEquals("a second group", 0, second.getTrack());
		Assert.assertEquals("first of its group", 0, value(image.getSectorOffset(second.getTrack(), second.getSector()) + 2));
		Assert.assertArrayEquals("data", data, image.getFileData(2));
	}

	/** @return a directory entry of a REL file, as when it is copied from another image: not deleted, and closed */
	private static CbmFile newRelEntry(String name, int recordLength) {
		var rel = newFile(name);
		rel.setFileType(FileType.REL);
		rel.setFileScratched(false);
		rel.setFileClosed(true);
		// The record length is in the byte after the side sector, where GEOS files have their structure
		rel.setGeos(0, recordLength);
		rel.setRecordLength(recordLength);
		return rel;
	}

	private DiskImage newImage() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("copy", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "COPY", "02"));
		var copy = DiskImage.getDiskImage(type, file, console);
		copy.readBAM();
		copy.readDirectory();
		return copy;
	}

	/**
	 * Check the side sectors: each has its number in its group, the record length, and the data blocks in the order
	 * of the chain.
	 * @return the number of side sectors
	 */
	private static int assertSideSectors(DiskImage img, CbmFile cf, int recordLength) {
		int pos = img.getSectorOffset(cf.getRelTrack(), cf.getRelSector());
		var side = new TrackSector(cf.getRelTrack(), cf.getRelSector());
		if (img.hasSuperSideSectors()) {
			Assert.assertEquals("super side sector", 0xfe, img.getCbmDiskValue(pos + 2));
			side = new TrackSector(img.getCbmDiskValue(pos), img.getCbmDiskValue(pos + 1));
		}
		int count = 0;
		while (side.getTrack() != 0) {
			pos = img.getSectorOffset(side.getTrack(), side.getSector());
			Assert.assertEquals("number in group", count % 6, img.getCbmDiskValue(pos + 2));
			Assert.assertEquals("record length", recordLength, img.getCbmDiskValue(pos + 3));
			count++;
			side = new TrackSector(img.getCbmDiskValue(pos), img.getCbmDiskValue(pos + 1));
		}
		assertSideSectorBlocks(img, cf);
		return count;
	}

	/** @return the number of data blocks, which the side sectors list in the order of the chain */
	private static int assertSideSectorBlocks(DiskImage img, CbmFile cf) {
		var chain = new ArrayList<TrackSector>();
		var block = new TrackSector(cf.getTrack(), cf.getSector());
		while (block.getTrack() != 0) {
			chain.add(block);
			int pos = img.getSectorOffset(block.getTrack(), block.getSector());
			block = new TrackSector(img.getCbmDiskValue(pos), img.getCbmDiskValue(pos + 1));
		}
		var listed = new ArrayList<TrackSector>();
		var side = new TrackSector(cf.getRelTrack(), cf.getRelSector());
		int pos = img.getSectorOffset(side.getTrack(), side.getSector());
		if (img.getCbmDiskValue(pos + 2) == 0xfe) {
			side = new TrackSector(img.getCbmDiskValue(pos), img.getCbmDiskValue(pos + 1));
		}
		while (side.getTrack() != 0) {
			pos = img.getSectorOffset(side.getTrack(), side.getSector());
			int end = img.getCbmDiskValue(pos) == 0 ? img.getCbmDiskValue(pos + 1) : 255;
			for (int i = 16; i < end; i += 2) {
				listed.add(new TrackSector(img.getCbmDiskValue(pos + i), img.getCbmDiskValue(pos + i + 1)));
			}
			side = new TrackSector(img.getCbmDiskValue(pos), img.getCbmDiskValue(pos + 1));
		}
		Assert.assertEquals("the data blocks in order", chain, listed);
		return chain.size();
	}

	/** Delete FILEB, and check that all its blocks are free, and that the rest of the image is as it was */
	private void assertDeleteFileB(int blocksFreeBefore, TrackSector... blocks) throws Exception {
		image.deleteFile(image.getCbmFile(1));
		image.readBAM();
		image.readDirectory();
		for (var block : blocks) {
			Assert.assertTrue(block + " is free", image.isSectorFree(block.getTrack(), block.getSector()));
		}
		Assert.assertEquals("no errors after delete: " + errors(), 0, validate());
		Assert.assertTrue("FILEB's blocks are free", image.getBlocksFree() > blocksFreeBefore);
		Assert.assertArrayEquals("A is intact", dataA, image.getFileData(0));
	}

	/**
	 * Make FILEB a GEOS VLIR file: an index block with its old chain as record 0, and an info block.
	 * @return the info block, the index block and the first block of record 0
	 */
	private TrackSector[] makeGeosVlirFile() {
		int b = entry("FILEB");
		var recordBlock = new TrackSector(value(b + ENTRY_TRACK), value(b + ENTRY_SECTOR));
		var info = writeInfoBlock();
		var index = findFreeSector();
		image.markSectorUsed(index.getTrack(), index.getSector());
		int pos = image.getSectorOffset(index.getTrack(), index.getSector());
		setLink(pos, 0, 0xff);
		// Record 0 is the chain which FILEB had, record 1 is empty
		image.setCbmDiskValue(pos + 2, recordBlock.getTrack());
		image.setCbmDiskValue(pos + 3, recordBlock.getSector());
		image.setCbmDiskValue(pos + 4, 0);
		image.setCbmDiskValue(pos + 5, 0xff);
		image.setCbmDiskValue(b + ENTRY_TRACK, index.getTrack());
		image.setCbmDiskValue(b + ENTRY_SECTOR, index.getSector());
		setGeos(b, info, 1);
		image.readDirectory();
		return new TrackSector[] { info, index, recordBlock };
	}

	/** A copy by a tool which doesn't know GEOS keeps the GEOS bytes without the info block. It is only its chain. */
	@Test(timeout = 10000)
	public void testGeosBytesWithoutInfoBlock() {
		var free = findFreeSector();
		setGeos(entry("FILEB"), free, 1);
		image.readDirectory();
		Assert.assertEquals("valid: " + errors(), 0, validate());
		Assert.assertTrue("still free", image.isSectorFree(free.getTrack(), free.getSector()));
	}

	private TrackSector writeInfoBlock() {
		var info = findFreeSector();
		image.markSectorUsed(info.getTrack(), info.getSector());
		int pos = image.getSectorOffset(info.getTrack(), info.getSector());
		var contents = new byte[256];
		new Random(info.getTrack() * 256 + info.getSector()).nextBytes(contents);
		for (int i = 0; i < contents.length; i++) {
			image.setCbmDiskValue(pos + i, contents[i] & 0xff);
		}
		int[] start = { 0x00, 0xff, 0x03, 0x15, 0xbf };
		for (int i = 0; i < start.length; i++) {
			image.setCbmDiskValue(pos + i, start[i]);
		}
		return info;
	}

	/** Set the info block, the structure (1 for VLIR) and a GEOS file type of the entry */
	private void setGeos(int entry, TrackSector info, int structure) {
		image.setCbmDiskValue(entry + ENTRY_INFO_TRACK, info.getTrack());
		image.setCbmDiskValue(entry + ENTRY_INFO_TRACK + 1, info.getSector());
		image.setCbmDiskValue(entry + ENTRY_INFO_TRACK + 2, structure);
		image.setCbmDiskValue(entry + ENTRY_INFO_TRACK + 3, GEOS_APPLICATION);
	}

	/** Mark the blocks of a chain as free, so they are not reported as used by no file. */
	private void freeChain(int track, int sector) {
		while (track != 0) {
			image.markSectorFree(track, sector);
			int pos = image.getSectorOffset(track, sector);
			track = value(pos);
			sector = value(pos + 1);
		}
	}

	private void assertFound(ValidationError.Error expected) {
		var found = errors();
		Assert.assertTrue("expected " + expected + " in " + found, found.contains(expected));
	}

	private List<ValidationError.Error> errors() {
		image.validate(new ArrayList<>());
		return image.getValidationErrorList().stream().map(ValidationError::getError).collect(Collectors.toList());
	}

	private int validate() {
		return image.validate(new ArrayList<>()).intValue();
	}

	/** @return the offset of the directory entry with the name, by searching for the name in the image. */
	private int entry(String name) {
		var padded = new byte[16];
		Arrays.fill(padded, (byte) 0xa0);
		var bytes = name.getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(bytes, 0, padded, 0, bytes.length);
		var disk = image.cbmDisk;
		for (int i = ENTRY_NAME; i + padded.length <= disk.length; i++) {
			if (Arrays.equals(disk, i, i + padded.length, padded, 0, padded.length)) {
				return i - ENTRY_NAME;
			}
		}
		throw new AssertionError(name + " not found");
	}

	private int firstBlockOffset(String name) {
		int e = entry(name);
		return image.getSectorOffset(value(e + ENTRY_TRACK), value(e + ENTRY_SECTOR));
	}

	private TrackSector findFreeSector() {
		for (int t = 1; t <= image.getTrackCount(); t++) {
			for (int s = image.getFirstSector(); s < image.getMaxSectors(t); s++) {
				if (image.isSectorFree(t, s)) {
					return new TrackSector(t, s);
				}
			}
		}
		throw new AssertionError("no free sector");
	}

	private static int sectorStart(int offset) {
		return offset & ~0xff;
	}

	private int value(int offset) {
		return image.getCbmDiskValue(offset);
	}

	private void setLink(int sectorOffset, int track, int sector) {
		image.setCbmDiskValue(sectorOffset, track);
		image.setCbmDiskValue(sectorOffset + 1, sector);
	}

	private static CbmFile newFile(String name) {
		var cbmFile = new CbmFile();
		cbmFile.setName(name);
		cbmFile.setNameAsBytes(name.getBytes());
		cbmFile.setFileType(FileType.PRG);
		return cbmFile;
	}
}
