package droid64.d64;

import java.util.ArrayList;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D90Test extends DiskImageBaseTest {

	private static final boolean SKIP_SLOW = true;

	@Override
	public void testBlankNewImage() throws Exception {		
		// split into two separate
	}
	@Override
	public void testImportExportNumFiles() throws Exception {
		// split into two separate
	}
	
	@Override
	public void testImportExportSizes() throws Exception {
		// split into two separate
	}
	
	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("wrongbam", ".d90");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D90_9060.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d90 = (D90) DiskImage.getDiskImage(DiskImageType.D90_9060, file, console);
		d90.readBAM();
		d90.readDirectory();
		// The track below the directory track is where the first block goes. All its sectors are used, but the free
		// counters in the BAM, one for each head, still say they are free.
		int track = (d90.cbmDisk[0x04] & 0xff) - 1;
		var headPos = D90.class.getDeclaredMethod("getBamTrackHeadPos", int.class, int.class);
		headPos.setAccessible(true);
		int sectors = d90.getMaxSectors(track);
		var counters = new java.util.TreeMap<Integer, Integer>();
		for (int s = 0; s < sectors; s++) {
			int pos = (int) headPos.invoke(d90, track, s);
			counters.putIfAbsent(pos, d90.getCbmDiskValue(pos));
		}
		for (int s = 0; s < sectors; s++) {
			d90.markSectorUsed(track, s);
		}
		counters.forEach(d90::setCbmDiskValue);
		d90.readBAM();

		var data = new byte[1000];
		new java.util.Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d90.saveFile(cbmFile, false, data));
		Assert.assertTrue(d90.save());

		var reread = DiskImage.getDiskImage(DiskImageType.D90_9060, file, console);
		reread.readBAM();
		reread.readDirectory();
		Assert.assertEquals("the directory is intact", 1, reread.getFilesUsedCount());
		Assert.assertNotEquals("not on the full track", track, reread.getCbmFile(0).getTrack());
		Assert.assertArrayEquals("data", data, reread.getFileData(0));
	}

	@Test
	public void testFillD9060() throws Exception {
		testFill(DiskImageType.D90_9060);
	}

	@Test
	public void testFillD9090() throws Exception {
		testFill(DiskImageType.D90_9090);
	}

	/**
	 * Save files until the image is full. The last track is the one before TRACK_COUNT, as the tracks are numbered from
	 * 0: a full disk used to fail with an ArrayIndexOutOfBoundsException.
	 */
	private void testFill(DiskImageType type) throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("fill", ".d90");
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "FILL", "01"));
		var image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
		int saved = 0;
		// Large files, and then files of one block, until not even those fit. A file which doesn't fit leaves its
		// blocks free.
		for (int size : new int[] { 60000, 1 }) {
			boolean full = false;
			while (!full) {
				var cbmFile = new CbmFile();
				cbmFile.setName("F" + saved);
				cbmFile.setNameAsBytes(cbmFile.getName().getBytes());
				cbmFile.setFileType(FileType.PRG);
				full = !image.saveFile(cbmFile, false, new byte[size]);
				if (!full) {
					saved++;
				}
			}
		}
		Assert.assertTrue("files saved", saved > 50);
		// Only the directory track is left, which is kept for the directory
		int dirTrack = image.cbmDisk[0x04] & 0xff;
		int freeOnDirTrack = 0;
		for (int s = 0; s < image.getMaxSectors(dirTrack); s++) {
			if (image.isSectorFree(dirTrack, s)) {
				freeOnDirTrack++;
			}
		}
		Assert.assertEquals("free blocks", freeOnDirTrack, image.getBlocksFree());
	}

	@Test	
	public void testBlankNewImageD9060() throws Exception {
		// Track 0 reserved for ConfigSector and BadBlockList
		// Tracks*Sectors*Heads - Sectors*Heads - DirSector - BamSectors - HeaderSector
		testBlank(DiskImageType.D90_9060, D90.D9060_SIZE, 153*32*4 - 32*4 - 1 - 20 -1);
	}
	
	@Test
	public void testBlankNewImageD9090() throws Exception {		
		// Track 0 reserved for ConfigSector and BadBlockList
		// Tracks*Sectors*Heads - Sectors*Heads - DirSector - BamSectors - HeaderSector
		testBlank(DiskImageType.D90_9090, D90.D9090_SIZE, 153*32*6 - 32*6 - 1 - 20 -1);
	}
	
	@Test
	public void testImportExportSizesd9060() throws Exception {
		if (!SKIP_SLOW) {
			var consoleStream = new StringOutputStream();
			var imgFile = getTempFile(".d90");
			var img = new D90(DiskImageType.D90_9060, consoleStream);
			Assert.assertTrue("Create D90 image ", img.saveNewImage(imgFile, "D9060 UNIT TEST", "D9060"));
			for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
				importExportFile(img, 1, i, true);
			}
		}
	}

	@Test
	public void testImportExportSizesd9090() throws Exception {
		if (!SKIP_SLOW) {
			var consoleStream = new StringOutputStream();
			var imgFile = getTempFile(".d90");
			var img = new D90(DiskImageType.D90_9090, consoleStream);
			Assert.assertTrue("Create D90 image ", img.saveNewImage(imgFile, "D9090 UNIT TEST", "D9090"));
			for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
				importExportFile(img, 1, i, true);
			}
		}
	}
	
	@Test
	public void testImportExportNumFilesD9060() throws Exception {
		if (!SKIP_SLOW) {
			var consoleStream = new StringOutputStream();
			var imgFile1 = getTempFile(".d90");
			var img1 = new D90(DiskImageType.D90_9060, consoleStream);
			Assert.assertTrue("Create D90 image ", img1.saveNewImage(imgFile1, "D90 UNIT TEST", "D9060"));
			importExportNumfiles(img1, imgFile1, D90.D9060_FILE_NUMBER_LIMIT, D90.D9060_FILE_NUMBER_LIMIT);
		}
	}

	@Test
	public void testImportExportNumFilesD9090() throws Exception {
		if (!SKIP_SLOW) {
			var consoleStream = new StringOutputStream();
			var imgFile = getTempFile(".d90");
			var img = new D90(DiskImageType.D90_9090, consoleStream);
			img.setFile(imgFile);
			img.setCompressed(false);
			Assert.assertTrue("Create D90 image ", img.saveNewImage(imgFile, "D90 UNIT TEST", "D9090"));
			importExportNumfiles(img, imgFile, D90.D9090_FILE_NUMBER_LIMIT, D90.D9090_FILE_NUMBER_LIMIT);
		}
	}
	
	@Override
	@Test
	public void testToString() throws Exception {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D90(DiskImageType.D90_9060, consoleStream).toString().isEmpty());
		Assert.assertFalse(new D90(DiskImageType.D90_9090, consoleStream).toString().isEmpty());
	}
	
	private void testBlank(DiskImageType imgType, int imgSize, int freeBlocks)  throws Exception {
		var consoleStream = new StringOutputStream();

		var imgFile = getTempFile(".d90");
		
		var img1 = new D90(imgType, consoleStream);
		img1.cbmDisk = new byte[imgSize];
		new D90(imgType, img1.cbmDisk, consoleStream);
		Assert.assertTrue("Create D90 image ", img1.saveNewImage(imgFile, "D90 UNIT TEST", "D90"));
		img1.readDirectory();
		img1.readBAM();
		Assert.assertEquals("Free block count ", freeBlocks, img1.getBlocksFree());
		Assert.assertEquals("File number max ", 0, img1.getFilesUsedCount());
		Assert.assertEquals("D90 image type ", imgType, img1.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), img1.validate(new ArrayList<ValidationError.Error>()));

		var img2 = img1.readImage(imgFile);
		Assert.assertNotNull("Read image ", img2);
		Assert.assertEquals("Image type ", imgType, img2.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img2.cbmDisk.length], consoleStream);
		img2.renameImage("NewDisk", "ID");
	}
}