package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import droid64.gui.StringOutputStream;

/**
 * Reading CP/M disks. A new CP/M image gets a unique pattern in every block outside the directory, and directory
 * entries which point at allocation units. Which blocks a file reads tells where each allocation unit is.
 */
@RunWith(Parameterized.class)
public class CpmImageTest {

	private static final int BLOCK_SIZE = 256;
	private static final int ENTRY_SIZE = 32;
	private static final int RECORD_SIZE = 128;
	private static final int USER_LABEL = 0x20;
	private static final int USER_PASSWORD = 0x10;
	private static final byte UNUSED = (byte) 0xe5;

	private final DiskImageType type;
	/** Where the directory is, as on real CP/M disks, not from the constants of the image classes */
	private final int dirTrack;
	private final int[] dirSectors;
	/** Blocks in an allocation unit: 1 KB on single sided 5.25" disks, otherwise 2 KB */
	private final int auBlocks;
	/** The number of allocation units which a file can use */
	private final int auCount;
	/** True when allocation unit numbers in directory entries have 16 bits */
	private final boolean au16;
	/** The blocks Commodore DOS uses, which no allocation unit can be on */
	private final int[][] reserved;

	private DiskImage image;
	private int nextEntry;
	/** Block contents to the offset of the block */
	private final Map<String, Integer> blockOffsets = new HashMap<>();

	public CpmImageTest(DiskImageType type) {
		this.type = type;
		switch (type) {
		case D64_CPM_C64:
			dirTrack = 3;
			dirSectors = new int[] { 0, 1, 2, 3, 4, 5, 6, 7 };
			auBlocks = 4;
			auCount = 544 / 4;
			au16 = false;
			reserved = new int[][] { { 18, 0 } };
			break;
		case D64_CPM_C128:
			dirTrack = 1;
			dirSectors = new int[] { 10, 15, 20, 4, 9, 14, 19, 3 };
			auBlocks = 4;
			auCount = 680 / 4;
			au16 = false;
			reserved = new int[][] { { 1, 0 }, { 18, 0 } };
			break;
		case D71_CPM:
			dirTrack = 1;
			dirSectors = new int[] { 10, 15, 20, 4, 9, 14, 19, 3, 8, 13, 18, 2, 7, 12, 17, 1 };
			auBlocks = 8;
			auCount = 2 * 680 / 8;
			au16 = false;
			reserved = new int[][] { { 1, 0 }, { 18, 0 }, { 53, 0 } };
			break;
		default:
			dirTrack = 1;
			dirSectors = new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15 };
			auBlocks = 8;
			// All of the disk but 20 blocks on track 40
			auCount = (3200 - 20) / 8;
			au16 = true;
			reserved = new int[][] { { 40, 0 }, { 40, 1 }, { 40, 2 } };
			break;
		}
	}

	@Parameters(name = "{0}")
	public static Collection<DiskImageType> types() {
		return Arrays.asList(DiskImageType.D64_CPM_C64, DiskImageType.D64_CPM_C128, DiskImageType.D71_CPM,
				DiskImageType.D81_CPM);
	}

	@Before
	public void setUp() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("cpm", "." + type.clazz.getSimpleName().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "IGNORED", "00"));
		image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		Assert.assertEquals("detected", type, image.getDiskImageType());
		Assert.assertTrue(image.isCpmImage());
		image.readDirectory();
		Assert.assertEquals("an empty directory", 0, image.getFilesUsedCount());
		stampBlocks();
	}

	@Test
	public void testLoadAsType() throws Exception {
		var loaded = DiskImage.getDiskImage(type, image.getFile(), new StringOutputStream());
		loaded.readBAM();
		loaded.readDirectory();
		Assert.assertEquals(type, loaded.getDiskImageType());
		Assert.assertEquals(0, loaded.getFilesUsedCount());
	}

	/**
	 * Every allocation unit after the directory is on blocks of its own, inside the CP/M area: no two allocation
	 * units share a block, and none is on a block that Commodore DOS uses.
	 */
	@Test
	public void testAllocationUnitsAreOnSeparateBlocks() throws Exception {
		int perEntry = au16 ? 8 : 16;
		int firstAu = dirSectors.length / auBlocks + (dirSectors.length % auBlocks == 0 ? 0 : 1);
		var probes = new ArrayList<int[]>();
		for (int au = firstAu; au < auCount; au += perEntry) {
			var units = new int[Math.min(perEntry, auCount - au)];
			for (int i = 0; i < units.length; i++) {
				units[i] = au + i;
			}
			probes.add(units);
			addFile(String.format("PROBE%03d", probes.size()), "BIN", 0, units);
		}
		image.readDirectory();
		Assert.assertEquals("a file for each entry", probes.size(), image.getFilesUsedCount());
		var reservedOffsets = new HashSet<Integer>();
		for (var ts : reserved) {
			reservedOffsets.add(image.getSectorOffset(ts[0], ts[1]));
		}
		var seen = new HashSet<Integer>();
		for (int f = 0; f < probes.size(); f++) {
			var data = image.getFileData(f);
			Assert.assertEquals("size of file " + f, probes.get(f).length * auBlocks * BLOCK_SIZE, data.length);
			for (int b = 0; b < data.length / BLOCK_SIZE; b++) {
				var offset = blockOffsets.get(key(data, b * BLOCK_SIZE));
				var where = "file " + f + " block " + b;
				Assert.assertNotNull(where + " is a block outside the directory", offset);
				Assert.assertTrue(where + " is not used twice", seen.add(offset));
				Assert.assertFalse(where + " is not a Commodore DOS block", reservedOffsets.contains(offset));
			}
		}
	}

	/** The directory is in the first allocation units. */
	@Test
	public void testDirectoryIsInFirstAllocationUnits() throws Exception {
		// Unit 0 can't be in an entry, as 0 means no unit
		int units = dirSectors.length / auBlocks - 1;
		var list = new int[units];
		for (int i = 0; i < units; i++) {
			list[i] = i + 1;
		}
		addFile("DIR", "BIN", 0, list);
		image.readDirectory();
		var data = image.getFileData(0);
		for (int b = 0; b < data.length / BLOCK_SIZE; b++) {
			int offset = image.getSectorOffset(dirTrack, dirSectors[auBlocks + b]);
			Assert.assertArrayEquals("directory block " + (auBlocks + b), Arrays.copyOfRange(image.cbmDisk, offset, offset + BLOCK_SIZE),
					Arrays.copyOfRange(data, b * BLOCK_SIZE, (b + 1) * BLOCK_SIZE));
		}
	}

	@Test
	public void testAllocationUnitOutsideDisk() {
		addFile("OUTSIDE", "BIN", 0, new int[] { auCount });
		image.readDirectory();
		Assert.assertEquals(1, image.getFilesUsedCount());
		Assert.assertThrows(CbmException.class, () -> image.getFileData(0));
	}

	/** A file of more than one extent, a label, a password, a deleted file and flags in the name. */
	@Test
	public void testDirectoryEntries() throws Exception {
		int perEntry = au16 ? 8 : 16;
		var first = new int[perEntry];
		for (int i = 0; i < perEntry; i++) {
			first[i] = 10 + i;
		}
		addEntry(USER_LABEL, "MYDISK", "LBL", 0, 0, new int[0]);
		int firstRecords = addFile("BIG", "COM", 0, first);
		// The second entry has the next extent, with one unit
		int lastRecords = recordsPerUnit();
		addEntry(0, "BIG", "COM", firstRecords / 128, lastRecords, new int[] { 10 + perEntry });
		addEntry(0xe5, "GONE", "TXT", 0, 0x10, new int[] { 40 });
		addEntry(USER_PASSWORD, "SECRET", "PWD", 0, 0, new int[0]);
		addEntry(3, "FLAGS", "TXT", 0, 3, new int[] { 50 });
		// Read only, hidden and archived are the top bits of the three characters of the extension
		int flags = nextEntry - 1;
		for (int i = 0; i < 3; i++) {
			image.cbmDisk[entryOffset(flags) + 9 + i] |= (byte) 0x80;
		}
		image.readDirectory();

		Assert.assertEquals("BIG and FLAGS", 2, image.getFilesUsedCount());
		Assert.assertTrue("label", image.getBam().getDiskName().startsWith("MYDISK"));
		var big = (CpmFile) image.getCbmFile(0);
		Assert.assertEquals("BIG", big.getCpmName().trim());
		Assert.assertEquals("COM", big.getCpmNameExt().trim());
		Assert.assertEquals("records of both entries", firstRecords + lastRecords, big.getRecordCount());
		Assert.assertEquals(perEntry + 1, big.getAllocList().size());
		var data = image.getFileData(0);
		Assert.assertEquals((firstRecords + lastRecords) * RECORD_SIZE, data.length);
		// The second entry continues with its unit right after the units of the first entry
		int secondExtent = firstRecords * RECORD_SIZE;
		Assert.assertEquals(blockOffsets.get(key(data, 0)), blockAt(10, 0));
		Assert.assertEquals(blockOffsets.get(key(data, secondExtent)), blockAt(10 + perEntry, 0));

		var flagged = (CpmFile) image.getCbmFile(1);
		Assert.assertEquals("TXT", flagged.getCpmNameExt().trim());
		Assert.assertTrue("read only", flagged.isReadOnly());
		Assert.assertTrue("hidden", flagged.isHidden());
		Assert.assertTrue("archived", flagged.isArchived());
		Assert.assertEquals(3 * RECORD_SIZE, image.getFileData(1).length);
		Assert.assertFalse(flagged.asDirString().isEmpty());
		Assert.assertEquals(flagged, new CpmFile(flagged));
	}

	/**
	 * Files on every allocation unit after the directory are valid. The BAM isn't compared with them, as CP/M marks
	 * all blocks used.
	 */
	@Test
	public void testValidateFullDisk() {
		Assert.assertEquals("empty", 0, image.validate(new ArrayList<>()).intValue());
		int perEntry = au16 ? 8 : 16;
		int firstAu = dirSectors.length / auBlocks;
		for (int au = firstAu, n = 0; au < auCount; au += perEntry, n++) {
			var units = new int[Math.min(perEntry, auCount - au)];
			for (int i = 0; i < units.length; i++) {
				units[i] = au + i;
			}
			addFile(String.format("FILE%03d", n), "BIN", 0, units);
		}
		image.readDirectory();
		Assert.assertEquals("full", 0, image.validate(new ArrayList<>()).intValue());
		Assert.assertTrue(image.getValidationErrorList().isEmpty());
	}

	/** An allocation unit used by two files, or by a file and the directory, is an error. */
	@Test
	public void testValidateSharedAllocationUnit() {
		addFile("ONE", "BIN", 0, new int[] { 20, 21 });
		addFile("TWO", "BIN", 0, new int[] { 22, 21 });
		addFile("DIR", "BIN", 0, new int[] { 1 });
		image.readDirectory();
		Assert.assertEquals(2, image.validate(new ArrayList<>()).intValue());
		var errors = image.getValidationErrorList();
		Assert.assertTrue(errors.stream().allMatch(e -> e.getError() == ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED));
		Assert.assertEquals("TWO.BIN", errors.get(0).getFileName().replace(" ", ""));
		Assert.assertEquals("DIR.BIN", errors.get(1).getFileName().replace(" ", ""));
	}

	@Test
	public void testValidateAllocationUnitOutsideDisk() {
		addFile("LAST", "BIN", 0, new int[] { auCount - 1 });
		addFile("OUTSIDE", "BIN", 0, new int[] { auCount });
		image.readDirectory();
		Assert.assertEquals(1, image.validate(new ArrayList<>()).intValue());
		var error = image.getValidationErrorList().get(0);
		Assert.assertEquals(ValidationError.Error.ERROR_CPM_ALLOCATION_UNIT_OUTSIDE_IMAGE, error.getError());
		Assert.assertEquals("OUTSIDE.BIN", error.getFileName().replace(" ", ""));
		Assert.assertEquals("the unit, as it has no track and sector", auCount, error.getAllocationUnit());
		Assert.assertEquals("unit " + auCount, error.getLocation());
	}

	/**
	 * A file is saved in user area 0 with a CP/M name, in as many entries as it needs, and read back with its data,
	 * filled up to whole records with $1A. It can be renamed, and deleted, which frees its allocation units. The
	 * disk validates after each change.
	 */
	@Test
	public void testSaveRenameDelete() throws Exception {
		long free = image.getCpmFreeBytes();
		Assert.assertEquals("all but the directory is free", (long) (Math.min(auCount, maxAllocUnits()) - firstAllocUnit()) * auBlocks * BLOCK_SIZE, free);
		// More than one entry: 16 kB in an entry with 16 units of 1 kB or 8 of 2 kB, and 32 kB with 16 of 2 kB
		int perEntry = (au16 ? 8 : 16) * auBlocks * BLOCK_SIZE;
		var data = new byte[perEntry + 1000];
		for (int i = 0; i < data.length; i++) {
			data[i] = (byte) (i * 7);
		}
		var cbmFile = new CbmFile();
		cbmFile.setName("big file.data");
		Assert.assertEquals("the CP/M name", "BIGFILE.DAT", image.getNameInImage(cbmFile, false, data));
		Assert.assertTrue("save", image.saveFile(cbmFile, false, data));
		var text = new CbmFile();
		text.setName("NOTE.TXT");
		Assert.assertTrue("save", image.saveFile(text, false, "hello".getBytes()));
		image.readDirectory();
		Assert.assertEquals("two files", 2, image.getFilesUsedCount());
		Assert.assertEquals("BIGFILE.DAT", image.getCbmFile(0).getName());
		var read = image.getFileData(0);
		Assert.assertEquals("whole records", (data.length + RECORD_SIZE - 1) / RECORD_SIZE * RECORD_SIZE, read.length);
		Assert.assertArrayEquals("the data", data, Arrays.copyOf(read, data.length));
		Assert.assertEquals("filled with the end of file", 0x1a, read[read.length - 1]);
		Assert.assertEquals("entries", 2, ((CpmFile) image.getCbmFile(0)).getDirEntryPositions().size());
		Assert.assertEquals("valid", Integer.valueOf(0), image.validate(new ArrayList<>()));

		image.renameFile(1, "readme.doc", FileType.PRG);
		image.readDirectory();
		Assert.assertEquals("renamed", "README.DOC", image.getCbmFile(1).getName());
		image.renameFile(1, "BIGFILE.DAT", FileType.PRG);
		image.readDirectory();
		Assert.assertEquals("not to the name of another file", "README.DOC", image.getCbmFile(1).getName());

		image.deleteFile(image.getCbmFile(0));
		image.deleteFile(image.getCbmFile(1));
		image.readDirectory();
		Assert.assertEquals("deleted", 0, image.getFilesUsedCount());
		Assert.assertEquals("free again", free, image.getCpmFreeBytes());
		Assert.assertEquals("valid", Integer.valueOf(0), image.validate(new ArrayList<>()));
	}

	/** A file which doesn't fit leaves the disk as it was. */
	@Test
	public void testSaveWhenFull() {
		var before = image.cbmDisk.clone();
		var cbmFile = new CbmFile();
		cbmFile.setName("HUGE.BIN");
		Assert.assertFalse("too large", image.saveFile(cbmFile, false, new byte[(int) image.getCpmFreeBytes() + 1]));
		Assert.assertArrayEquals("unchanged", before, image.cbmDisk);
	}

	/** @return the units which CP/M uses: the D81 disk parameter block has fewer than the disk has room for */
	private int maxAllocUnits() {
		return type == DiskImageType.D81_CPM ? 395 : auCount;
	}

	private int firstAllocUnit() {
		return dirSectors.length / auBlocks + (dirSectors.length % auBlocks == 0 ? 0 : 1);
	}

	/** @return the offset of the block of an allocation unit, as the image reads it */
	private Integer blockAt(int au, int block) throws CbmException {
		var probe = Arrays.copyOf(image.cbmDisk, image.cbmDisk.length);
		int saved = nextEntry;
		addFile("ZZPROBE", "TMP", 0, new int[] { au });
		image.readDirectory();
		var data = image.getFileData(image.getFilesUsedCount() - 1);
		System.arraycopy(probe, 0, image.cbmDisk, 0, probe.length);
		nextEntry = saved;
		image.readDirectory();
		return blockOffsets.get(key(data, block * BLOCK_SIZE));
	}

	private int recordsPerUnit() {
		return auBlocks * BLOCK_SIZE / RECORD_SIZE;
	}

	/**
	 * Add an entry for a file which fills its units. An entry has 16 KB extents, and the record count of the last.
	 * @return the number of records
	 */
	private int addFile(String name, String ext, int firstExtent, int[] units) {
		int records = units.length * recordsPerUnit();
		int extents = (records - 1) / 128;
		addEntry(0, name, ext, firstExtent + extents, records - extents * 128, units);
		return records;
	}

	private void addEntry(int user, String name, String ext, int extent, int records, int[] units) {
		int pos = entryOffset(nextEntry++);
		var disk = image.cbmDisk;
		Arrays.fill(disk, pos, pos + ENTRY_SIZE, (byte) 0);
		disk[pos] = (byte) user;
		writePadded(disk, pos + 1, name, 8);
		writePadded(disk, pos + 9, ext, 3);
		disk[pos + 0x0c] = (byte) (extent & 0x1f);
		disk[pos + 0x0e] = (byte) (extent >> 5);
		disk[pos + 0x0f] = (byte) records;
		for (int i = 0; i < units.length; i++) {
			if (au16) {
				disk[pos + 0x10 + i * 2] = (byte) units[i];
				disk[pos + 0x11 + i * 2] = (byte) (units[i] >> 8);
			} else {
				disk[pos + 0x10 + i] = (byte) units[i];
			}
		}
	}

	private int entryOffset(int entry) {
		int perSector = BLOCK_SIZE / ENTRY_SIZE;
		return image.getSectorOffset(dirTrack, dirSectors[entry / perSector]) + (entry % perSector) * ENTRY_SIZE;
	}

	private static void writePadded(byte[] disk, int pos, String s, int len) {
		for (int i = 0; i < len; i++) {
			disk[pos + i] = (byte) (i < s.length() ? s.charAt(i) : ' ');
		}
	}

	/** Fill every block outside the directory with a pattern of its own, and remember where each pattern is. */
	private void stampBlocks() {
		var dirOffsets = new HashSet<Integer>();
		for (int s : dirSectors) {
			dirOffsets.add(image.getSectorOffset(dirTrack, s));
		}
		List<Integer> offsets = new ArrayList<>();
		for (int t = 1; t <= image.getTrackCount(); t++) {
			for (int s = 0; s < image.getMaxSectors(t); s++) {
				offsets.add(image.getSectorOffset(t, s));
			}
		}
		for (int offset : offsets) {
			if (dirOffsets.contains(offset)) {
				Assert.assertEquals("an empty directory", UNUSED, image.cbmDisk[offset]);
				continue;
			}
			var block = new byte[BLOCK_SIZE];
			new Random(offset).nextBytes(block);
			System.arraycopy(block, 0, image.cbmDisk, offset, BLOCK_SIZE);
			Assert.assertNull("unique", blockOffsets.put(key(block, 0), offset));
		}
	}

	private static String key(byte[] data, int pos) {
		return Arrays.toString(Arrays.copyOfRange(data, pos, pos + BLOCK_SIZE));
	}
}
