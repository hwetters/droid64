package droid64.d64;

import java.io.File;
import java.util.ArrayList;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D67Test extends DiskImageBaseTest {

	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = java.io.File.createTempFile("wrongbam", ".d67");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D67.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d67 = (D67) DiskImage.getDiskImage(file, console);
		d67.readBAM();
		d67.readDirectory();
		// Track 17, next to the directory track, is where the first block goes. All its sectors are used, but its
		// free counter in the BAM still says they are free.
		int counter = d67.getSectorOffset(D67.BAM_TRACK, D67.BAM_SECTOR) + 17 * 4;
		int free = d67.getCbmDiskValue(counter);
		for (int s = 0; s < d67.getMaxSectors(17); s++) {
			d67.markSectorUsed(17, s);
		}
		d67.setCbmDiskValue(counter, free);
		d67.readBAM();

		var data = new byte[1000];
		new java.util.Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d67.saveFile(cbmFile, false, data));
		Assert.assertTrue(d67.save());

		var reread = DiskImage.getDiskImage(file, console);
		reread.readBAM();
		reread.readDirectory();
		Assert.assertEquals("the directory is intact", 1, reread.getFilesUsedCount());
		Assert.assertEquals("SAVED", reread.getCbmFile(0).getName());
		Assert.assertNotEquals("not on the full track", 17, reread.getCbmFile(0).getTrack());
		Assert.assertArrayEquals("data", data, reread.getFileData(0));
	}

	@Override
	@Test
	public void testToString() {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D67(DiskImageType.D67, consoleStream).toString().isEmpty());
	}

	@Override
	@Test
	public void testBlankNewImage() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d67");
		var d67 = new D67(DiskImageType.D67, consoleStream);
		new D67(DiskImageType.D67, d67.cbmDisk, consoleStream);
		// The same object, through another variable
		var same = d67;
		Assert.assertEquals(same, d67);
		Assert.assertTrue("Create D67 image ", d67.saveNewImage(imgFile, "D67 UNIT TEST", "00D67"));
		d67.readDirectory();
		d67.readBAM();
		Assert.assertEquals("Free block count ", 670, d67.getBlocksFree());
		Assert.assertEquals("File number max ", 0, d67.getFilesUsedCount());
		Assert.assertEquals("D64 image type ", DiskImageType.D67, d67.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), d67.validate(new ArrayList<ValidationError.Error>()));
		DiskImage img = d67.readImage(imgFile);
		Assert.assertNotNull("Read image ", img);
		Assert.assertEquals("Image type ", DiskImageType.D67, img.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img.cbmDisk.length], consoleStream);
		img.renameImage("NewDisk", "ID");
	}

	@Override
	@Test
	public void testImportExportSizes() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d67");
		var img = new D67(DiskImageType.D67, consoleStream);
		Assert.assertTrue("Create D64 image ", img.saveNewImage(imgFile, "D67 UNIT TEST", "00D67"));
		for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
			importExportFile(img, 1, i, true);
		}
	}

	@Override
	@Test
	public void testImportExportNumFiles() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d67");
		var img = new D67(DiskImageType.D67, consoleStream);
		Assert.assertTrue("Create D67 image ", img.saveNewImage(imgFile, "D67 UNIT TEST", "00D67"));
		importExportNumfiles(img, imgFile, D67.FILE_NUMBER_LIMIT, 670);
	}

	@Test(expected=CbmException.class)
	public void testGetFileData_BadFileNumFail() throws CbmException {
		var consoleStream = new StringOutputStream();
		new D67(DiskImageType.D67, consoleStream).getFileData(Integer.MAX_VALUE);
	}

	@Test(expected=CbmException.class)
	public void testReadPartition_Fail() throws CbmException {
		var consoleStream = new StringOutputStream();
		new D67(DiskImageType.D67, consoleStream).readPartition(1, 1, 2);
	}

	@Test
	public void testTrackOffsetTable() {
		var consoleStream = new StringOutputStream();
		var img = new D67(DiskImageType.D67, consoleStream);
		int secIn = 0;
		int offset = 0;
		for (int trk = img.getFirstTrack(); trk < img.getTrackCount()+img.getFirstTrack(); trk++) {
			CbmTrack cbmTrk = D67Constants.D67_TRACKS[trk];
			int trkSec;
			if (trk >= 1 && trk <= 17) {
				trkSec = 21;
			} else if (trk >= 18 && trk <= 24) {
				trkSec = 20; // D64 has 19 here. That's the only difference between D67 and D64.
			} else if (trk >= 25 && trk <= 30) {
				trkSec = 18;
			} else if (trk >= 31 && trk <= 35) {
				trkSec = 17;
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
