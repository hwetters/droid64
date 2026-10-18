package droid64.d64;

import java.io.File;
import java.util.ArrayList;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D82Test extends DiskImageBaseTest {

	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("wrongbam", ".d82");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D82.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d82 = (D82) DiskImage.getDiskImage(file, console);
		d82.readBAM();
		d82.readDirectory();
		// Track 37, next to the directory, is where the first block goes. All its sectors are used, but its
		// free counter in the BAM still says they are free.
		int counter = d82.getSectorOffset(38, 0) + 1 + 37 * 5;
		int free = d82.getCbmDiskValue(counter);
		for (int s = 0; s < d82.getMaxSectors(37); s++) {
			d82.markSectorUsed(37, s);
		}
		d82.setCbmDiskValue(counter, free);
		d82.readBAM();

		var data = new byte[1000];
		new java.util.Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d82.saveFile(cbmFile, false, data));
		Assert.assertTrue(d82.save());

		var reread = DiskImage.getDiskImage(file, console);
		reread.readBAM();
		reread.readDirectory();
		Assert.assertEquals("the directory is intact", 1, reread.getFilesUsedCount());
		Assert.assertEquals("SAVED", reread.getCbmFile(0).getName());
		Assert.assertNotEquals("not on the full track", 37, reread.getCbmFile(0).getTrack());
		Assert.assertArrayEquals("data", data, reread.getFileData(0));
	}

	@Override
	@Test
	public void testToString() {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D82(DiskImageType.D82, consoleStream).toString().isEmpty());
	}

	@Override
	@Test
	public void testBlankNewImage() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d82");
		var d82 = new D82(DiskImageType.D82, consoleStream);
		new D82(DiskImageType.D82, d82.cbmDisk, consoleStream);
		// The same object, through another variable
		var same = d82;
		Assert.assertEquals(same, d82);
		Assert.assertTrue("Create D82 image ", d82.saveNewImage(imgFile, "D82 UNIT TEST", "00D82"));
		d82.readDirectory();
		d82.readBAM();
		Assert.assertEquals("Free block count ", 4133, d82.getBlocksFree());
		Assert.assertEquals("File number max ", 0, d82.getFilesUsedCount());
		Assert.assertEquals("D64 image type ", DiskImageType.D82, d82.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), d82.validate(new ArrayList<ValidationError.Error>()));
		DiskImage img = d82.readImage(imgFile);
		Assert.assertNotNull("Read image ", img);
		Assert.assertEquals("Image type ", DiskImageType.D82, img.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img.cbmDisk.length], consoleStream);
		img.renameImage("NewDisk", "ID");
	}

	@Override
	@Test
	public void testImportExportSizes() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d82");
		var img = new D82(DiskImageType.D82, consoleStream);
		Assert.assertTrue("Create D82 image ", img.saveNewImage(imgFile, "D82 UNIT TEST", "00D82"));
		for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
			importExportFile(img, 1, i, true);
		}
	}

	@Override
	@Test
	public void testImportExportNumFiles() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d82");
		var img = new D82(DiskImageType.D82, consoleStream);
		Assert.assertTrue("Create D82 image ", img.saveNewImage(imgFile, "D82 UNIT TEST", "00D82"));
		importExportNumfiles(img, imgFile, D82.FILE_NUMBER_LIMIT, 4133);
	}

	@Test
	public void testTrackOffsetTable() {
		var consoleStream = new StringOutputStream();
		var img = new D82(DiskImageType.D82, consoleStream);
		int secIn = 0;
		int offset = 0;
		for (int trk = img.getFirstTrack(); trk < img.getTrackCount()+img.getFirstTrack(); trk++) {
			CbmTrack cbmTrk = D82Constants.D82_TRACKS[trk];
			int trkSec;
			if (trk >= 1 && trk <= 39 || trk >= 78 && trk <= 116) {
				trkSec = 29;
			} else if (trk >= 40 && trk <= 53 || trk >= 117 && trk <= 130) {
				trkSec = 27;
			} else if (trk >= 54 && trk <= 64 || trk >= 131 && trk <= 141) {
				trkSec = 25;
			} else if (trk >= 65 && trk <= 77 || trk >= 142 && trk <= 154) {
				trkSec = 23;
			} else {
				Assert.fail("Illegal track " + trk);
				return;
			}
			Assert.assertEquals("Wrong sector count: " + trk, cbmTrk.getSectors(), trkSec);
			Assert.assertEquals("Wrong offset: " + trk, cbmTrk.getOffset(), offset);
			Assert.assertEquals("Wrong sectorsIn count: " + trk, cbmTrk.getSectorsIn(), secIn);
			secIn += trkSec;
			offset += trkSec * DiskImage.BLOCK_SIZE;
		}
	}

}
