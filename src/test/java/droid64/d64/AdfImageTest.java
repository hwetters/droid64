package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import droid64.d64.ADF.EntryType;
import droid64.gui.BAMPanel.BamState;
import droid64.gui.StringOutputStream;

/**
 * Read ADF images, with the old (OFS) and the fast (FFS) file system.<br>
 * The files have the content that {@link #content(String, int)} makes. There are 80 files f00 to f79 in the root,
 * more than its 72 hash slots, so some are chained.
 */
@RunWith(Parameterized.class)
public class AdfImageTest {

	private static final int BLOCK_SIZE = 512;
	private static final int BLOCKS = 1760;

	private final String fileSystem;
	/** The free blocks */
	private final int freeBlocks;
	private DiskImage image;

	public AdfImageTest(String fileSystem, int freeBlocks) {
		this.fileSystem = fileSystem;
		this.freeBlocks = freeBlocks;
	}

	@Parameters(name = "{0}")
	public static Collection<Object[]> fileSystems() {
		return Arrays.asList(new Object[][] { { "ofs", 1492 }, { "ffs", 1497 } });
	}

	@Before
	public void setUp() throws Exception {
		var file = new File("src/test/resources/droid64/adf/test_" + fileSystem + ".adf.gz");
		image = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
	}

	/** The files of the root, with the content that was written to them. */
	@Test
	public void testRootFiles() throws Exception {
		Assert.assertEquals("TestDisk_" + fileSystem, image.getBam().getDiskName());
		Assert.assertEquals(fileSystem.equals("ofs") ? "DOS0" : "DOS1", image.getBam().getDiskId());
		var expected = new HashMap<String, Integer>(Map.of("empty.txt", 0, "one.txt", 1, "ofs488.bin", 488,
				"ofs489.bin", 489, "b512.bin", 512, "big.bin", 40000));
		for (int n = 0; n < 80; n++) {
			expected.put(String.format("f%02d", n), 20 + n);
		}
		// The two directories and the files
		Assert.assertEquals(expected.size() + 1, image.getFilesUsedCount());
		int files = 0;
		for (int i = 0; i < image.getFilesUsedCount(); i++) {
			var entry = (AdfFile) image.getCbmFile(i);
			if (entry.getEntryType() == EntryType.DIRECTORY) {
				Assert.assertEquals("Sub", entry.getName());
				continue;
			}
			var size = expected.remove(entry.getName());
			Assert.assertNotNull("unexpected " + entry.getName(), size);
			Assert.assertEquals(entry.getName(), size.intValue(), entry.getSizeInBytes());
			Assert.assertArrayEquals(entry.getName(), content(entry.getName(), size), image.getFileData(i));
			files++;
		}
		Assert.assertTrue("not found: " + expected.keySet(), expected.isEmpty());
		Assert.assertEquals(86, files);
	}

	/** Open the directory, and the one in it, and go back up. */
	@Test
	public void testSubDirectories() throws Exception {
		var sub = find("Sub");
		image.setCurrentPartition(sub);
		Assert.assertTrue(image.isPartitionOpen());
		Assert.assertEquals(sub, image.getCurrentPartition());
		Assert.assertEquals(2, image.getFilesUsedCount());
		Assert.assertArrayEquals(content("Sub/inner.txt", 700), image.getFileData(indexOf("inner.txt")));

		var deeper = find("Deeper");
		Assert.assertEquals(EntryType.DIRECTORY, deeper.getEntryType());
		image.setCurrentPartition(deeper);
		Assert.assertEquals(1, image.getFilesUsedCount());
		Assert.assertArrayEquals(content("Sub/Deeper/deep.txt", 1300), image.getFileData(0));

		image.setCurrentPartition(null);
		Assert.assertFalse(image.isPartitionOpen());
		Assert.assertEquals(87, image.getFilesUsedCount());
	}

	@Test
	public void testFreeBlocks() {
		Assert.assertEquals("as xdftool says", freeBlocks, image.getBlocksFree());
	}

	/** The BAM table shows the bitmap: the same free blocks, with the blocks numbered like getSectorOffset does. */
	@Test
	public void testBamTable() {
		var table = image.getBamTable();
		int free = 0;
		for (int row = 0; row < table.length; row++) {
			int track = row + image.getFirstTrack();
			Assert.assertEquals("track label", track, table[row].track);
			for (int column = 1; column < table[row].bam.length; column++) {
				int sector = image.getSectorForColumn(column);
				var state = table[row].bam[column];
				var expected = image.isSectorFree(track, sector) ? BamState.FREE : BamState.USED;
				Assert.assertEquals(track + "/" + sector, expected, state);
				if (state == BamState.FREE) {
					free++;
				}
			}
		}
		Assert.assertEquals(freeBlocks, free);
	}

	@Test
	public void testSectorOffsets() {
		Assert.assertEquals(BLOCKS / image.getMaxSectorCount(), image.getTrackCount());
		for (int t = image.getFirstTrack(); t < image.getFirstTrack() + image.getTrackCount(); t += 7) {
			for (int s : new int[] { 0, image.getMaxSectors(t) - 1 }) {
				int offset = image.getSectorOffset(t, s);
				Assert.assertTrue(offset >= 0 && offset < BLOCKS * BLOCK_SIZE);
				var ts = image.getSector(offset + 17);
				Assert.assertEquals("track of " + t + "/" + s, t, ts.getTrack());
				Assert.assertEquals("sector of " + t + "/" + s, s, ts.getSector());
			}
		}
	}

	@Test
	public void testBlockCounts() {
		// A data block of OFS has a header of 24 bytes
		int dataSize = fileSystem.equals("ofs") ? 488 : 512;
		var big = find("big.bin");
		Assert.assertEquals((40000 + dataSize - 1) / dataSize, big.getSizeInBlocks());
		Assert.assertEquals(fileSystem.equals("ofs") ? 2 : 1, find("ofs489.bin").getSizeInBlocks());
		Assert.assertEquals(0, find("empty.txt").getSizeInBlocks());
	}

	/**
	 * Files are saved, renamed and deleted like AmigaDOS does, also files which need an extension block and
	 * directories, and the free blocks are as they were after deleting them. The image is only changed in memory.
	 */
	@Test
	public void testWriteFiles() throws Exception {
		Assert.assertTrue("writable", image.isFileWritable());
		// 50000 bytes are 103 OFS or 98 FFS data blocks, more than the 72 of a file header
		var data = new byte[50000];
		for (int i = 0; i < data.length; i++) {
			data[i] = (byte) (i * 31);
		}
		var cbmFile = new CbmFile();
		cbmFile.setName("New File.txt");
		Assert.assertTrue("saved", image.saveFile(cbmFile, false, data));
		image.readDirectory();
		Assert.assertArrayEquals("read back", data, image.getFileData(indexOf("New File.txt")));
		int dataBlocks = fileSystem.equals("ofs") ? 103 : 98;
		Assert.assertEquals("header, data and extension block", freeBlocks - 1 - dataBlocks - 1, image.getBlocksFree());
		Assert.assertNotNull("names don't differ by case", image.findFile("NEW FILE.TXT"));
		// The other files, in the same hash chains, are still there
		for (int n = 0; n < 80; n++) {
			Assert.assertEquals(20 + n, image.getFileData(indexOf(String.format("f%02d", n))).length);
		}

		image.renameFile(indexOf("New File.txt"), "Renamed.txt", FileType.PRG);
		image.readDirectory();
		Assert.assertNull("renamed", image.findFile("New File.txt"));
		image.renameFile(indexOf("Renamed.txt"), "ONE.TXT", FileType.PRG);
		image.readDirectory();
		Assert.assertNotNull("not to the name of another file", image.findFile("Renamed.txt"));

		var dir = image.makedir("Made", 0, null);
		Assert.assertNotNull("made", dir);
		image.setCurrentPartition(dir);
		var inside = new CbmFile();
		inside.setName("inside");
		Assert.assertTrue("saved in it", image.saveFile(inside, false, "hello".getBytes()));
		image.readDirectory();
		Assert.assertEquals("in the directory", 1, image.getFilesUsedCount());
		image.deleteFile(image.getCbmFile(0));
		image.setCurrentPartition(null);
		image.deleteFile(find("Made"));
		image.deleteFile(find("Renamed.txt"));
		image.readDirectory();
		Assert.assertEquals("all free again", freeBlocks, image.getBlocksFree());
		Assert.assertThrows("not empty", CbmException.class, () -> image.deleteFile(find("Sub")));
	}

	/** A disk of a file system which isn't one of AmigaDOS, like DOS8, is not written. */
	@Test
	public void testUnknownFileSystemIsReadOnly() {
		var data = image.cbmDisk.clone();
		data[3] = 8;
		var cached = new ADF(DiskImageType.ADF, data, new StringOutputStream());
		Assert.assertFalse(cached.isFileWritable());
		Assert.assertTrue(cached.getNotWritableReason(), cached.getNotWritableReason().contains("not one of AmigaDOS"));
		var before = data.clone();
		var cbmFile = new CbmFile();
		cbmFile.setName("NEW");
		Assert.assertFalse(cached.saveFile(cbmFile, false, new byte[10]));
		Assert.assertArrayEquals("unchanged", before, cached.cbmDisk);
		Assert.assertEquals(0, image.validate(null).intValue());
	}

	/** A new image is an empty double density disk of the file system in the disk ID. */
	@Test
	public void testNewImage() throws Exception {
		var file = File.createTempFile("new", ".adf");
		file.deleteOnExit();
		var id = fileSystem.equals("ofs") ? "DOS0" : "FFS";
		Assert.assertTrue(DiskImageType.ADF.getInstance(new StringOutputStream()).saveNewImage(file, "Fresh Disk", id));
		var fresh = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		fresh.readBAM();
		fresh.readDirectory();
		Assert.assertEquals("Fresh Disk", fresh.getBam().getDiskName());
		Assert.assertEquals(fileSystem.equals("ofs") ? "DOS0" : "DOS1", fresh.getBam().getDiskId());
		Assert.assertEquals("all but the boot blocks, root and bitmap", 1756, fresh.getBlocksFree());
		Assert.assertEquals(0, fresh.getFilesUsedCount());
		var cbmFile = new CbmFile();
		cbmFile.setName("first");
		Assert.assertTrue(fresh.saveFile(cbmFile, false, new byte[] { 1, 2, 3 }));
		Assert.assertTrue(fresh.renameImage("Renamed Disk", id));
		fresh = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		fresh.readBAM();
		fresh.readDirectory();
		Assert.assertEquals("Renamed Disk", fresh.getBam().getDiskName());
		Assert.assertArrayEquals(new byte[] { 1, 2, 3 }, fresh.getFileData(0));
	}

	/**
	 * An image which is larger than its partition, like a hard file of FS-UAE which isn't a whole number of
	 * cylinders, has its root block in the middle of the partition, below the middle of the image. It is found, and
	 * nothing is written after the partition.
	 */
	@Test
	public void testRootBelowMiddle() throws Exception {
		var disk = Arrays.copyOf(AdfWriter.format(BLOCKS, fileSystem.equals("ofs") ? 0 : 1, "Larger"), (BLOCKS + 24) * BLOCK_SIZE);
		var larger = new ADF(DiskImageType.ADF, disk, new StringOutputStream());
		larger.readBAM();
		larger.readDirectory();
		Assert.assertEquals("the name in the root", "Larger", larger.getBam().getDiskName());
		Assert.assertEquals("the blocks of the partition", 1756, larger.getBlocksFree());
		var cbmFile = new CbmFile();
		cbmFile.setName("fill");
		Assert.assertTrue(larger.saveFile(cbmFile, false, new byte[1700 * 488]));
		larger.readDirectory();
		Assert.assertEquals(1, larger.getFilesUsedCount());
		for (int i = BLOCKS * BLOCK_SIZE; i < disk.length; i++) {
			Assert.assertEquals("nothing after the partition", 0, larger.cbmDisk[i]);
		}
	}

	private AdfFile find(String name) {
		return (AdfFile) image.getCbmFile(indexOf(name));
	}

	private int indexOf(String name) {
		for (int i = 0; i < image.getFilesUsedCount(); i++) {
			if (name.equals(image.getCbmFile(i).getName())) {
				return i;
			}
		}
		throw new AssertionError(name + " not found");
	}

	/** The content of a test file: lines with its name and a number, cut at the size. */
	private static byte[] content(String name, int size) {
		var out = new StringBuilder();
		for (int i = 0; out.length() < size; i++) {
			out.append(name).append(':').append(i).append('\n');
		}
		return Arrays.copyOf(out.toString().getBytes(StandardCharsets.US_ASCII), size);
	}
}
