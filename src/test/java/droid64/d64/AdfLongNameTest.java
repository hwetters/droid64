package droid64.d64;

import java.io.File;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.gui.StringOutputStream;

/**
 * Disks with long names, DOS6 (OFS) and DOS7 (FFS): names of up to 107 characters, which are with the comment in a
 * field of their own, a comment which doesn't fit after the name in a comment block, the date after that field, and
 * the used blocks in the root. test_ln.adf is a DOS7 disk.
 */
public class AdfLongNameTest {

	private static final int BSIZE = 512;
	private static final String LONG_FILE = "A file with a really long name that is more than thirty characters.txt";
	private static final String LONG_DIR = "A directory with a long name too";

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private static int getLong(byte[] disk, int block, int offset) {
		int pos = block * BSIZE + offset;
		return ((disk[pos] & 0xff) << 24) | ((disk[pos + 1] & 0xff) << 16) | ((disk[pos + 2] & 0xff) << 8) | (disk[pos + 3] & 0xff);
	}

	/** The used blocks in the root are as many as the bitmap has, which AmigaDOS counts on with long names. */
	private static void assertUsedBlocks(ADF image) throws CbmException {
		var disk = image.cbmDisk;
		int root = AdfWriter.findRootBlock(disk);
		var writer = new AdfWriter(disk.clone());
		int blocks = AdfWriter.getPartitionBlocks(disk, root);
		Assert.assertEquals("the used blocks in the root", blocks - 2 - writer.getFreeBlocks(), getLong(disk, root, BSIZE - 44));
	}

	private ADF newDisk(String dosType) throws Exception {
		var file = new File(tmp.getRoot(), dosType + ".adf");
		Assert.assertTrue(new ADF(DiskImageType.ADF, new StringOutputStream()).saveNewImage(file, "Long", dosType));
		var image = (ADF) DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		return image;
	}

	private static void save(ADF image, String name, String content) {
		var cbmFile = new CbmFile();
		cbmFile.setName(name);
		Assert.assertTrue(name, image.saveFile(cbmFile, false, content.getBytes()));
		image.readDirectory();
	}

	private static AdfFile attributes(String comment) {
		var attributes = new AdfFile();
		attributes.setProtection(0x40);
		attributes.setDate(new int[] { 9000, 100, 5 });
		attributes.setComment(comment);
		return attributes;
	}

	/** The long names, comments and dates of a disk are read. */
	@Test
	public void testDiskOfAmitools() throws Exception {
		var image = (ADF) DiskImage.getDiskImage(new File("src/test/resources/droid64/adf/test_ln.adf.gz"), new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("DOS7", image.getBam().getDiskId());
		Assert.assertEquals("LongNames", image.getBam().getDiskName());
		Assert.assertEquals(107, image.getMaxNameLength());
		Assert.assertTrue(image.isFileWritable());
		var file = (AdfFile) image.findFile(LONG_FILE);
		Assert.assertNotNull(file);
		Assert.assertEquals("xdftool writes the name as the comment, as far as it fits", LONG_FILE.substring(0, 40), file.getComment());
		Assert.assertEquals(6, file.getSizeInBytes());
		Assert.assertTrue("a date after 1978", file.getDate()[0] > 0);
		image.setCurrentPartition(image.findFile(LONG_DIR));
		Assert.assertEquals("inner file.txt", image.getCbmFile(0).getName());
		Assert.assertArrayEquals("hello\n".getBytes(), image.getFileData(0));
		image.setCurrentPartition(null);

		// Written, with the used blocks kept up to date
		save(image, "Another file with a name longer than thirty characters", "data");
		Assert.assertNotNull(image.findFile("ANOTHER FILE WITH A NAME LONGER THAN THIRTY CHARACTERS"));
		assertUsedBlocks(image);
	}

	/**
	 * New disks with long names have the file system in their root. Names are up to 107 characters, comments are
	 * after them when they fit and else in a comment block, which is freed when it isn't needed any more, and dates
	 * and protection bits are kept.
	 */
	@Test
	public void testNamesAndComments() throws Exception {
		for (var dosType : new String[] { "DOS6", "DOS7" }) {
			var image = newDisk(dosType);
			int root = AdfWriter.findRootBlock(image.cbmDisk);
			Assert.assertEquals(dosType + ": the file system in the root", 0x444f5300 | (dosType.charAt(3) - '0'), getLong(image.cbmDisk, root, BSIZE - 16));
			assertUsedBlocks(image);
			int free = image.getBlocksFree();

			var longest = "N".repeat(97) + "1234567890";
			save(image, longest, "longest");
			Assert.assertNotNull(dosType + ": a name of 107 characters", image.findFile(longest));
			var tooLong = new CbmFile();
			tooLong.setName("X".repeat(108));
			Assert.assertEquals("cut to 107", 107, image.getNameInImage(tooLong, true, new byte[0]).length());

			var name = "A name of a hundred characters, so that a comment of 79 characters doesn't fit after it at all!!!!!!";
			Assert.assertEquals(100, name.length());
			save(image, name, "x");
			var comment = "C".repeat(70) + "123456789";
			image.setAttributes(image.findFile(name), attributes(comment));
			image.readDirectory();
			var file = (AdfFile) image.findFile(name);
			Assert.assertEquals(dosType + ": the comment in its comment block", comment, file.getComment());
			Assert.assertEquals(0x40, file.getProtection());
			Assert.assertArrayEquals(new int[] { 9000, 100, 5 }, file.getDate());
			Assert.assertEquals("two files of two blocks, and the comment block", free - 2 - 2 - 1, image.getBlocksFree());
			assertUsedBlocks(image);

			// Renamed, the comment stays
			image.renameFile(indexOf(image, name), "Shorter", FileType.FILE);
			image.readDirectory();
			Assert.assertEquals("the comment fits after the name", comment, ((AdfFile) image.findFile("Shorter")).getComment());
			Assert.assertEquals("so the comment block is freed", free - 2 - 2, image.getBlocksFree());

			image.setAttributes(image.findFile("Shorter"), attributes("short"));
			// A comment set on its own, in a comment block after a long name, and freed again without one
			int before = image.getBlocksFree();
			image.setComment(image.findFile(longest), comment);
			image.readDirectory();
			Assert.assertEquals(comment, ((AdfFile) image.findFile(longest)).getComment());
			Assert.assertEquals("a comment block", before - 1, image.getBlocksFree());
			image.setComment(image.findFile(longest), "");
			image.readDirectory();
			Assert.assertEquals("", ((AdfFile) image.findFile(longest)).getComment());
			Assert.assertEquals("freed", before, image.getBlocksFree());
			var dir = image.makedir("A directory of more than thirty characters", 0, null);
			image.setCurrentPartition(dir);
			save(image, "inner", "y");
			image.setCurrentPartition(null);
			image.readDirectory();
			image.setAttributes(image.findFile(longest), attributes(comment));
			image.readDirectory();
			Assert.assertEquals(comment, ((AdfFile) image.findFile(longest)).getComment());
			image.deleteFile(image.findFile(longest));
			image.readDirectory();
			Assert.assertEquals(dosType + ": deleted with its comment block", "short", ((AdfFile) image.findFile("Shorter")).getComment());
			assertUsedBlocks(image);
			Assert.assertEquals("Shorter, the directory and the file in it", 2 + 1 + 2, free - image.getBlocksFree());
		}
	}

	private static int indexOf(DiskImage image, String name) {
		for (int i = 0; i < image.getFilesUsedCount(); i++) {
			if (name.equals(image.getCbmFile(i).getName())) {
				return i;
			}
		}
		throw new AssertionError(name);
	}
}
