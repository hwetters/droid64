package droid64.d64;

import java.io.File;
import java.util.ArrayList;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D88Test extends DiskImageBaseTest {

	/** Track 0 is a track on D88 images: the last track is 76, one less than the number of tracks. */
	@Test
	public void testFillWithSmallFiles() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("fill", ".d88");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D88.getInstance(console).saveNewImage(file, "FILL", "01"));
		var d88 = (D88) DiskImage.getDiskImage(file, console);
		d88.readBAM();
		d88.readDirectory();
		int saved = 0;
		// Large files, and then files of one block, until not even those fit
		for (int size : new int[] { 20000, 1 }) {
			boolean full = false;
			while (!full && saved < 5000) {
				var cbmFile = new CbmFile();
				cbmFile.setName("F" + saved);
				cbmFile.setNameAsBytes(cbmFile.getName().getBytes());
				cbmFile.setFileType(FileType.PRG);
				full = !d88.saveFile(cbmFile, false, new byte[size]);
				if (!full) {
					saved++;
				}
			}
		}
		Assert.assertTrue("files saved", saved > 40);
		Assert.assertTrue("then full", saved < 5000);
	}

	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("wrongbam", ".d88");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D88.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d88 = (D88) DiskImage.getDiskImage(file, console);
		d88.readBAM();
		d88.readDirectory();
		// The track below the directory track is where the first block goes. All its sectors are used, but its free
		// counters in the BAM (one for sectors 1 to 26, one for 33 to 58) still say they are free.
		int track = (d88.cbmDisk[0x04] & 0xff) - 1;
		var bamTrackPos = D88.class.getDeclaredMethod("getBamTrackPos", int.class);
		bamTrackPos.setAccessible(true);
		int counter1 = (int) bamTrackPos.invoke(d88, track);
		var groupField = D88.class.getDeclaredField("BYTES_PER_BAM_GROUP");
		groupField.setAccessible(true);
		int counter2 = counter1 + groupField.getInt(null);
		int free1 = d88.getCbmDiskValue(counter1);
		int free2 = d88.getCbmDiskValue(counter2);
		for (int s = 1; s <= 58; s = s == 26 ? 33 : s + 1) {
			d88.markSectorUsed(track, s);
		}
		d88.setCbmDiskValue(counter1, free1);
		d88.setCbmDiskValue(counter2, free2);
		d88.readBAM();

		var data = new byte[1000];
		new java.util.Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d88.saveFile(cbmFile, false, data));
		Assert.assertTrue(d88.save());

		var reread = DiskImage.getDiskImage(file, console);
		reread.readBAM();
		reread.readDirectory();
		Assert.assertEquals("the directory is intact", 1, reread.getFilesUsedCount());
		Assert.assertNotEquals("not on the full track", track, reread.getCbmFile(0).getTrack());
		Assert.assertArrayEquals("data", data, reread.getFileData(0));
	}

	@Test
	public void testGetSectorFromOffset() {
		var consoleStream = new StringOutputStream();
		var d88 = new D88(DiskImageType.D88, consoleStream);
		var buf = new StringBuilder();
		for (int t=0;t<77;t++) {
			buf.append(t).append('\t');
			for (int s=0;s<52;s++) {
				buf.append(""+d88.getSector((t*52+s)*256));
			}
			buf.append('\n');
		}
		Assert.assertFalse("sectoroffset", buf.toString().isEmpty());
	}

	@Override
	@Test
	public void testBlankNewImage() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d88");
		var d88 = new D88(DiskImageType.D88, consoleStream);
		new D88(DiskImageType.D88, d88.cbmDisk, consoleStream);
		// The same object, through another variable
		var same = d88;
		Assert.assertEquals(same, d88);
		Assert.assertTrue("Create D88 image ", d88.saveNewImage(imgFile, "D88 UNIT TEST", "00D88"));
		d88.readDirectory();
		d88.readBAM();
		Assert.assertEquals("Free block count ", 3946, d88.getBlocksFree());
		Assert.assertEquals("File number max ", 0, d88.getFilesUsedCount());
		Assert.assertEquals("D88 image type ", DiskImageType.D88, d88.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), d88.validate(new ArrayList<>()));
		DiskImage img = d88.readImage(imgFile);
		Assert.assertNotNull("Read image ", img);
		Assert.assertEquals("Image type ", DiskImageType.D88, img.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, img.cbmDisk, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img.cbmDisk.length], consoleStream);
		img.renameImage("NewDisk", "ID");
		Assert.assertEquals("BAM track count", 77, img.getBamTable().length);
		img.writeDirectoryEntry(new CbmFile(), 1);
	}

	@Override
	@Test
	public void testImportExportSizes() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d88");
		var img = new D88(DiskImageType.D88, consoleStream);
		Assert.assertTrue("Create D88 image ", img.saveNewImage(imgFile, "D88 UNIT TEST", "00D88"));
		for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
			importExportFile(img, 1, i, true);
		}
	}

	@Override
	@Test
	public void testImportExportNumFiles() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d88");
		var img = new D88(DiskImageType.D88, consoleStream);
		Assert.assertTrue("Create D88 image ", img.saveNewImage(imgFile, "D88 UNIT TEST", "00D88"));
		importExportNumfiles(img, imgFile, D88.FILE_NUMBER_LIMIT, 3946 - 50); // On D88 the directory blocks counts too
	}

	@Override
	@Test
	public void testToString() throws Exception {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D88(DiskImageType.D88, consoleStream).toString().isEmpty());
		Assert.assertEquals("10", new D88(DiskImageType.D88, consoleStream).getSectorTitle(10));
		Assert.assertEquals("33", new D88(DiskImageType.D88, consoleStream).getSectorTitle(27));
	}

	/** Each side of a track has a free counter of its own: a wrong one is found, and corrected by a repair. */
	@Test
	public void testFreeCounters() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("counters", ".d88");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D88.getInstance(console).saveNewImage(file, "COUNTERS", "01"));
		var d88 = DiskImage.getDiskImage(file, console);
		d88.readBAM();
		d88.readDirectory();
		Assert.assertEquals("a new disk is valid", 0, d88.validate(new ArrayList<>()).intValue());
		// Marking a free sector free again only adds to the counter of its side
		d88.markSectorFree(40, 5);
		d88.markSectorFree(40, 40);
		Assert.assertEquals("both sides", 2, d88.validate(new ArrayList<>()).intValue());
		Assert.assertTrue(d88.getValidationErrorList().stream()
				.allMatch(e -> e.getError() == ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH));
		d88.validate(new ArrayList<>(java.util.List.of(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH)));
		Assert.assertEquals("repaired", 0, d88.validate(new ArrayList<>()).intValue());
	}
}
