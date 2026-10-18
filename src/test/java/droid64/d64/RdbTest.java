package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.gui.StringOutputStream;

/** Amiga hard disk images with a rigid disk block (RDB), which have partitions. */
public class RdbTest {

	private static final int BSIZE = 512;
	private static final int BLOCKS_PER_CYL = 32;
	/** Two floppy sized partitions, from cylinder 2 */
	private static final int PART_CYLS = 55;
	private static final int FIRST_CYL = 2;

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	/** An RDB in block 0, with PART blocks for DH0 (OFS) and DH1 (FFS), and their file systems. */
	public static byte[] createRdbImage() throws CbmException {
		int cyls = FIRST_CYL + 2 * PART_CYLS;
		var image = new byte[cyls * BLOCKS_PER_CYL * BSIZE];
		putLong(image, 0, 0, 0x5244534b);
		putLong(image, 0, 1, 64);
		putLong(image, 0, 4, BSIZE);
		putLong(image, 0, 6, -1);
		putLong(image, 0, 7, 1);
		putLong(image, 0, 8, -1);
		checksum(image, 0, 64);
		for (int p = 0; p < 2; p++) {
			int block = 1 + p;
			putLong(image, block, 0, 0x50415254);
			putLong(image, block, 1, 64);
			putLong(image, block, 4, p == 0 ? 2 : -1);
			var name = "DH" + p;
			image[block * BSIZE + 36] = (byte) name.length();
			System.arraycopy(name.getBytes(StandardCharsets.US_ASCII), 0, image, block * BSIZE + 37, name.length());
			putLong(image, block, 32, 16);
			putLong(image, block, 33, 128);
			putLong(image, block, 35, 1);
			putLong(image, block, 36, 1);
			putLong(image, block, 37, BLOCKS_PER_CYL);
			putLong(image, block, 38, 2);
			int low = FIRST_CYL + p * PART_CYLS;
			putLong(image, block, 41, low);
			putLong(image, block, 42, low + PART_CYLS - 1);
			putLong(image, block, 48, 0x444f5300 | p);
			checksum(image, block, 64);
			var fs = AdfWriter.format(PART_CYLS * BLOCKS_PER_CYL, p, p == 0 ? "System" : "Work");
			System.arraycopy(fs, 0, image, low * BLOCKS_PER_CYL * BSIZE, fs.length);
		}
		return image;
	}

	private static void putLong(byte[] data, int block, int index, int value) {
		int pos = block * BSIZE + index * 4;
		data[pos] = (byte) (value >>> 24);
		data[pos + 1] = (byte) (value >>> 16);
		data[pos + 2] = (byte) (value >>> 8);
		data[pos + 3] = (byte) value;
	}

	private static void checksum(byte[] data, int block, int longs) {
		int sum = 0;
		for (int i = 0; i < longs; i++) {
			if (i != 2) {
				int pos = block * BSIZE + i * 4;
				sum += ((data[pos] & 0xff) << 24) | ((data[pos + 1] & 0xff) << 16) | ((data[pos + 2] & 0xff) << 8) | (data[pos + 3] & 0xff);
			}
		}
		putLong(data, block, 2, -sum);
	}

	@Test
	public void testPartitions() throws Exception {
		var partitions = Rdb.read(createRdbImage());
		Assert.assertEquals(2, partitions.size());
		Assert.assertEquals("DH0", partitions.get(0).name);
		Assert.assertEquals(FIRST_CYL * BLOCKS_PER_CYL, partitions.get(0).startBlock);
		Assert.assertEquals(PART_CYLS * BLOCKS_PER_CYL, partitions.get(1).blocks);
		Assert.assertEquals("DOS1", partitions.get(1).getDosTypeName());
		Assert.assertTrue("no RDB", Rdb.read(new byte[64 * BSIZE]).isEmpty());
	}

	/**
	 * The top level lists the partitions. A partition opens like a disk of its own, files are written in it, and
	 * saving writes the whole hard disk, without changing the other partition or the RDB.
	 */
	@Test
	public void testOpenAndWritePartitions() throws Exception {
		var original = createRdbImage();
		var file = new File(tmp.getRoot(), "disk.hdf");
		Files.write(file.toPath(), original);
		var image = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("RDSK", image.getBam().getDiskId());
		Assert.assertEquals("the partitions", 2, image.getFilesUsedCount());
		Assert.assertFalse("files are only written in a partition", image.isFileWritable());
		var export = image.getExportFile(0);
		Assert.assertEquals("a partition is an image of its own", "adf", export.extension);
		Assert.assertEquals((long) PART_CYLS * BLOCKS_PER_CYL * BSIZE, export.data.length);
		Assert.assertEquals("DH0.adf", Utility.pcFilename(image.getCbmFile(0), export.extension));
		var own = new ADF(DiskImageType.ADF, export.data, new StringOutputStream());
		own.readBAM();
		Assert.assertEquals("its volume", "System", own.getBam().getDiskName());
		var dh1 = image.getCbmFile(1);
		Assert.assertEquals("DH1", dh1.getName());

		image.setCurrentPartition(dh1);
		image.readBAM();
		Assert.assertTrue(image.isPartitionOpen());
		Assert.assertEquals("Work", image.getBam().getDiskName());
		Assert.assertEquals("DOS1", image.getBam().getDiskId());
		Assert.assertEquals(PART_CYLS * BLOCKS_PER_CYL - 4, image.getBlocksFree());
		var cbmFile = new CbmFile();
		cbmFile.setName("hello.txt");
		Assert.assertTrue(image.saveFile(cbmFile, false, "Hello".getBytes()));
		var dir = image.makedir("Projects", 0, null);
		image.setCurrentPartition(dir);
		Assert.assertEquals("in the directory of the partition", "/DH1", ((AdfFile) image.getCurrentPartition()).getPath());
		// Back up: the root of the partition, and then the list of partitions
		image.setCurrentPartition(((AdfFile) dir).getParent());
		Assert.assertEquals("the partition", dh1.getName(), image.getCurrentPartition().getName());
		image.setCurrentPartition(null);
		Assert.assertEquals("the partitions again", 2, image.getFilesUsedCount());
		Assert.assertTrue(image.save());

		var saved = Files.readAllBytes(file.toPath());
		int dh1Start = (FIRST_CYL + PART_CYLS) * BLOCKS_PER_CYL * BSIZE;
		Assert.assertArrayEquals("the RDB and DH0 unchanged", Arrays.copyOf(original, dh1Start), Arrays.copyOf(saved, dh1Start));
		var again = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		again.readBAM();
		again.readDirectory();
		again.setCurrentPartition(again.getCbmFile(1));
		var names = new ArrayList<String>();
		for (int i = 0; i < again.getFilesUsedCount(); i++) {
			names.add(again.getCbmFile(i).getName());
		}
		Assert.assertEquals("the files of DH1", Arrays.asList("Projects", "hello.txt"), names);
		Assert.assertArrayEquals("Hello".getBytes(), again.getFileData(1));
		again.setCurrentPartition(again.getCbmFile(0).getParent());
		again.setCurrentPartition(null);
		again.setCurrentPartition(again.getCbmFile(0));
		Assert.assertEquals("DH0 is empty", 0, again.getFilesUsedCount());
	}

	/** A partition can be written as an image of its own, like a hard file for an emulator. */
	@Test
	public void testPartitionAsImage() throws Exception {
		var image = new ADF(DiskImageType.ADF, createRdbImage(), new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		image.setCurrentPartition(image.getCbmFile(0));
		var file = new File(tmp.getRoot(), "dh0.hdf");
		var own = image.savePartitionAsImage(file);
		own.readBAM();
		Assert.assertEquals("System", own.getBam().getDiskName());
		Assert.assertEquals((long) PART_CYLS * BLOCKS_PER_CYL * BSIZE, file.length());
	}

	/**
	 * Hard disks have file name extensions of their own, .rdsk and .hdf. The content decides the format: an image
	 * which starts with an RDSK block is a hard disk also when it is named .adf, and a .hdf without one, like a hard
	 * file of FS-UAE without partitions, is an ADF image.
	 */
	@Test
	public void testFormatFromContent() throws Exception {
		var rdb = createRdbImage();
		for (var name : new String[] { "disk.rdsk", "disk.hdf", "disk.adf" }) {
			var file = new File(tmp.getRoot(), name);
			Files.write(file.toPath(), rdb);
			var image = DiskImage.getDiskImage(file, new StringOutputStream());
			image.readBAM();
			image.readDirectory();
			Assert.assertEquals(name, DiskImageType.RDSK, image.getImageFormat());
			Assert.assertEquals(name + ": the partitions", 2, image.getFilesUsedCount());
		}
		Assert.assertEquals(DiskImageType.RDSK, droid64.gui.Setting.getDiskImageType(new File("x.rdsk")));
		Assert.assertEquals(DiskImageType.RDSK, droid64.gui.Setting.getDiskImageType(new File("x.hdf.gz")));

		var plain = new File(tmp.getRoot(), "plain.hdf");
		Files.write(plain.toPath(), AdfWriter.format(1760, 1, "Plain"));
		var image = DiskImage.getDiskImage(plain, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("no RDB", DiskImageType.ADF, image.getImageFormat());
		Assert.assertEquals("Plain", image.getBam().getDiskName());
		Assert.assertTrue(image.isFileWritable());

		// In a partition, the image is still a hard disk
		var hdf = DiskImage.getDiskImage(new File(tmp.getRoot(), "disk.hdf"), new StringOutputStream());
		hdf.readBAM();
		hdf.readDirectory();
		hdf.setCurrentPartition(hdf.getCbmFile(0));
		hdf.readBAM();
		Assert.assertEquals(DiskImageType.RDSK, hdf.getImageFormat());
		Assert.assertTrue(hdf.isAdfImage());
	}

	/**
	 * A new hard disk has the partitions, each formatted with its file system and volume name, in cylinders of 256
	 * kB after the first one, with the RDB. Partitions of over 50 MB have bitmap extension blocks.
	 */
	@Test
	public void testNewHardDisk() throws Exception {
		var file = new File(tmp.getRoot(), "new.hdf");
		var image = (ADF) DiskImageType.RDSK.getInstance(new StringOutputStream());
		image.setNewPartitions("DH0:10:OFS:Boot, DH1:200, Work:1:DOS3");
		Assert.assertTrue(image.saveNewImage(file, "System", "FFS"));
		Assert.assertEquals((1 + 4 * 211) * 512L * 512, file.length());
		var partitions = Rdb.read(Files.readAllBytes(file.toPath()));
		Assert.assertEquals(3, partitions.size());
		Assert.assertEquals("DOS0", partitions.get(0).getDosTypeName());
		Assert.assertEquals("DOS1", partitions.get(1).getDosTypeName());
		Assert.assertEquals("DOS3", partitions.get(2).getDosTypeName());
		Assert.assertEquals(512, partitions.get(0).startBlock);
		Assert.assertEquals(200 * 2048, partitions.get(1).blocks);

		var again = DiskImage.getDiskImage(file, new StringOutputStream());
		again.readBAM();
		again.readDirectory();
		Assert.assertEquals(DiskImageType.RDSK, again.getImageFormat());
		var volumes = new ArrayList<String>();
		for (int i = 0; i < again.getFilesUsedCount(); i++) {
			again.setCurrentPartition(again.getCbmFile(i));
			again.readBAM();
			volumes.add(again.getBam().getDiskName());
			Assert.assertTrue(again.isFileWritable());
			again.setCurrentPartition(null);
		}
		Assert.assertEquals("the volumes, with the drive names when none is given", Arrays.asList("Boot", "DH1", "Work"), volumes);

		// A file in the large partition, whose bitmap has extension blocks
		again.setCurrentPartition(again.getCbmFile(1));
		again.readBAM();
		int free = again.getBlocksFree();
		Assert.assertEquals("all but the boot blocks, the root, 101 bitmap blocks and 1 extension block", 200 * 2048 - 2 - 1 - 101 - 1, free);
		var cbmFile = new CbmFile();
		cbmFile.setName("big");
		Assert.assertTrue(again.saveFile(cbmFile, false, new byte[300_000]));
		Assert.assertTrue(again.save());
		var reread = DiskImage.getDiskImage(file, new StringOutputStream());
		reread.readBAM();
		reread.readDirectory();
		reread.setCurrentPartition(reread.getCbmFile(1));
		reread.readBAM();
		Assert.assertEquals(300_000, reread.getFileData(0).length);
		Assert.assertTrue(reread.getBlocksFree() < free - 586);
	}

	@Test
	public void testNewPartitionSpec() throws Exception {
		var parts = HardDiskPartition.parse(null, 1, "Disk");
		Assert.assertEquals(1, parts.size());
		Assert.assertEquals("DH0", parts.get(0).getName());
		Assert.assertEquals(100, parts.get(0).getMegabytes());
		Assert.assertEquals("Disk", parts.get(0).getVolume());
		Assert.assertEquals(1024, HardDiskPartition.parse("DH0:1G", 1, "").get(0).getMegabytes());
		Assert.assertEquals("DH0", HardDiskPartition.parse("DH0:5M", 1, "").get(0).getVolume());
		for (var bad : new String[] { "DH0", "DH0:x", "DH0:0", "DH0:10,dh0:10", "DH0:2048", "DH0:1500,DH1:1000", ":10", "DH0:10:PFS3", "A/B:10", "DH0:1:FFS:x:y", "DH0:1:FFS:Work, DH1:1:OFS:WORK" }) {
			try {
				HardDiskPartition.parse(bad, 1, "");
				Assert.fail(bad);
			} catch (CbmException e) {
				Assert.assertNotNull(e.getMessage());
			}
		}
		var image = DiskImageType.RDSK.getInstance(new StringOutputStream());
		((ADF) image).setNewPartitions("DH0:x");
		Assert.assertFalse(image.saveNewImage(new File(tmp.getRoot(), "bad.hdf"), "x", "FFS"));
	}

	/**
	 * Amiga images are of any size: a hard file smaller than a floppy opens, without a warning about its size, and
	 * so does a hard disk. An image too small for a file system doesn't.
	 */
	@Test
	public void testImageSizes() throws Exception {
		var small = new File(tmp.getRoot(), "small.hdf");
		Files.write(small.toPath(), AdfWriter.format(512, 1, "Small"));
		var console = new StringOutputStream();
		var image = DiskImage.getDiskImage(small, console);
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("Small", image.getBam().getDiskName());
		var cbmFile = new CbmFile();
		cbmFile.setName("note");
		Assert.assertTrue("a file is written on it", image.saveFile(cbmFile, false, "x".getBytes()));
		var hardDisk = new File(tmp.getRoot(), "hd.hdf");
		Files.write(hardDisk.toPath(), createRdbImage());
		DiskImage.getDiskImage(hardDisk, console);
		Assert.assertFalse(console.toString(), console.toString().contains("normal size"));
		var tiny = new File(tmp.getRoot(), "tiny.adf");
		Files.write(tiny.toPath(), new byte[1024]);
		var e = Assert.assertThrows(CbmException.class, () -> DiskImage.getDiskImage(tiny, new StringOutputStream()));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("too small"));
	}
}
