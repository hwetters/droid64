package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/**
 * Saving a file writes its directory entry to the image data, but not to the files in memory. A validation right after
 * it must still see the file, or its blocks look unused and a repair frees them.
 */
public class ValidateAfterSaveTest {

	private static final DiskImageType[] TYPES = { DiskImageType.D64, DiskImageType.D67, DiskImageType.D71,
			DiskImageType.D80, DiskImageType.D81, DiskImageType.D82, DiskImageType.D88, DiskImageType.D90_9060 };

	@Test
	public void testValidateAfterSave() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			for (int i = 0; i < 5; i++) {
				Assert.assertTrue(type + " saved", image.saveFile(newFile("F" + i), false, new byte[3000]));
			}
			Assert.assertEquals(type + ": no errors after saving", 0, image.validate(new ArrayList<>()).intValue());
			// Like a new empty file in the GUI
			Assert.assertTrue(type + " entry", image.addDirectoryEntry(newFile("EMPTY"), 0, 0, false, 0));
			Assert.assertEquals(type + ": no errors after a new entry", 0, image.validate(new ArrayList<>()).intValue());
		}
	}

	@Test
	public void testRepairAfterSaveKeepsFiles() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var data = new byte[3000];
			new Random(64).nextBytes(data);
			Assert.assertTrue(type + " saved", image.saveFile(newFile("KEEP"), false, data));
			// Repair everything, in memory, right after saving
			image.validate(new ArrayList<>(List.of(ValidationError.Error.values())));
			Assert.assertTrue(type + " another", image.saveFile(newFile("OTHER"), false, new byte[3000]));
			Assert.assertArrayEquals(type + ": the first file is intact", data, image.getFileData(0));
		}
	}

	/** A file which doesn't fit leaves nothing behind: its blocks would be marked as used, without a file. */
	@Test
	public void testFailedSaveLeavesImageUnchanged() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			byte[] before;
			boolean saved;
			int n = 0;
			do {
				before = image.cbmDisk.clone();
				// Large enough to fail halfway, when the disk is nearly full
				saved = image.saveFile(newFile("F" + n), false, new byte[40000 + 7919 * n]);
				n++;
			} while (saved);
			Assert.assertArrayEquals(type + ": the image is as before the failed save", before, image.cbmDisk);
			Assert.assertEquals(type + ": no blocks without a file", 0, image.validate(new ArrayList<>()).intValue());
		}
	}

	/**
	 * Each block has 254 bytes of data, so data which fills its last block exactly gets no empty block after it, like
	 * the drive saves it. The directory has the blocks the file uses.
	 */
	@Test
	public void testSaveUsesBlocksForTheData() throws Exception {
		int[][] sizesAndBlocks = { { 0, 1 }, { 1, 1 }, { 2, 1 }, { 253, 1 }, { 254, 1 }, { 255, 2 }, { 508, 2 },
				{ 509, 3 }, { 10 * 254, 10 } };
		for (var type : TYPES) {
			// One file on each image, since a new directory block would count as used on some
			for (int[] sizeAndBlocks : sizesAndBlocks) {
				int size = sizeAndBlocks[0];
				int blocks = sizeAndBlocks[1];
				var image = newImage(type);
				var data = new byte[size];
				new Random(size).nextBytes(data);
				var file = newFile("F" + size);
				int free = image.getBlocksFree();
				Assert.assertTrue(type + " saved " + size, image.saveFile(file, false, data));
				image.readBAM();
				Assert.assertEquals(type + ": blocks used for " + size + " bytes", blocks, free - image.getBlocksFree());
				Assert.assertEquals(type + ": blocks in the entry for " + size + " bytes", blocks, file.getSizeInBlocks());
				image.readDirectory();
				Assert.assertArrayEquals(type + ": data of " + size + " bytes", data, image.getFileData(0));
				Assert.assertEquals(type + ": no errors with " + size + " bytes", 0, image.validate(new ArrayList<>()).intValue());
			}
		}
	}

	private static DiskImage newImage(DiskImageType type) throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("validate", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue(type + " new image", type.getInstance(console).saveNewImage(file, "VALIDATE", "01"));
		var image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
		return image;
	}

	private static CbmFile newFile(String name) {
		var cbmFile = new CbmFile();
		cbmFile.setName(name);
		cbmFile.setNameAsBytes(name.getBytes());
		cbmFile.setFileType(FileType.PRG);
		return cbmFile;
	}
}
