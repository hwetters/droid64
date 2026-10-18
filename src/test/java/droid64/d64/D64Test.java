package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

public class D64Test extends DiskImageBaseTest {

	@Test
	public void testFirstBlockOnTrackWithWrongFreeCounter() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("wrongbam", ".d64");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "WRONG BAM", "01"));
		var d64 = (D64) DiskImage.getDiskImage(file, console);
		d64.readBAM();
		d64.readDirectory();
		// Track 17, next to the directory track, is where the first block goes. All its 21 sectors are used, but
		// its free counter in the BAM still says they are free.
		int counter = d64.getSectorOffset(D64.BAM_TRACK, D64.BAM_SECTOR) + 17 * 4;
		int free = d64.getCbmDiskValue(counter);
		for (int s = 0; s < d64.getMaxSectors(17); s++) {
			d64.markSectorUsed(17, s);
		}
		d64.setCbmDiskValue(counter, free);
		d64.readBAM();

		var data = new byte[1000];
		new Random(17).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("SAVED");
		cbmFile.setNameAsBytes("SAVED".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue("saved", d64.saveFile(cbmFile, false, data));
		Assert.assertTrue(d64.save());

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
		Assert.assertFalse(new D64(DiskImageType.D64, consoleStream).toString().isEmpty());
	}

	@Test
	public void test() {
		var consoleStream = new StringOutputStream();
		Assert.assertFalse(new D64(DiskImageType.D64, consoleStream).isCpmImage());
	}

	@Override
	@Test
	public void testBlankNewImage() throws Exception {
		var consoleStream = new StringOutputStream();
		File imgFile = getTempFile(".d64");
		D64 d64 = new D64(DiskImageType.D64, consoleStream);
		new D64(DiskImageType.D64, d64.cbmDisk, consoleStream);
		// The same object, through another variable
		var same = d64;
		Assert.assertEquals(same, d64);
		Assert.assertTrue("Create D64 image ", d64.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));
		d64.readDirectory();
		d64.readBAM();
		Assert.assertEquals("Free block count ", 664, d64.getBlocksFree());
		Assert.assertEquals("File number max ", 0, d64.getFilesUsedCount());
		Assert.assertEquals("D64 image type ", DiskImageType.D64, d64.getImageFormat());
		Assert.assertEquals("Validation errors ", Integer.valueOf(0), d64.validate(new ArrayList<ValidationError.Error>()));
		DiskImage img = d64.readImage(imgFile);
		Assert.assertNotNull("Read image ", img);
		Assert.assertEquals("Image type ", DiskImageType.D64, img.getImageFormat());
		DiskImage.getDiskImage(imgFile, consoleStream);
		DiskImage.getDiskImage(imgFile, new byte[img.cbmDisk.length], consoleStream);
		img.renameImage("NewDisk", "ID");
	}

	@Test
	public void testGetDisk() throws Exception {
		var consoleStream = new StringOutputStream();
		var d64 = new D64(DiskImageType.D64, consoleStream);
		File imgFile = getTempFile(".d64");
		Assert.assertTrue("Create D64 image ", d64.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));
		d64.addDirectoryEntry(new CbmFile(), 1, 1, false, 11);

		d64.renameFile(0, "newName", FileType.PRG);
		Assert.assertNotNull(d64.getDisk());
		Assert.assertNotNull(d64.getBlock(18, 1));
	}

	/**
	 * A name with ← and π shows them as _ and ~. A new name is written with ← as $5F, not as $A4, and a rename which
	 * keeps the name keeps its codes, like $FF for π.
	 */
	@Test
	public void testRenameKeepsPetscii() throws Exception {
		var consoleStream = new StringOutputStream();
		var d64 = new D64(DiskImageType.D64, consoleStream);
		var imgFile = getTempFile(".d64");
		Assert.assertTrue(d64.saveNewImage(imgFile, "NAMES", "01"));
		var cbmFile = new CbmFile();
		cbmFile.setName("CMD_MOVE~");
		cbmFile.setNameAsBytes(new byte[] { 'C', 'M', 'D', 0x5f, 'M', 'O', 'V', 'E', (byte) 0xff });
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue(d64.saveFile(cbmFile, false, new byte[] { 1, 8, 0x60 }));
		d64.readDirectory();
		Assert.assertEquals("shown", "CMD_MOVE~", d64.getCbmFile(0).getName());

		d64.renameFile(0, "CMD_MOVE~", FileType.SEQ);
		d64.readDirectory();
		Assert.assertEquals("the type", FileType.SEQ, d64.getCbmFile(0).getFileType());
		Assert.assertEquals("pi as it was", (byte) 0xff, d64.getCbmFile(0).getNameAsBytes()[8]);

		d64.renameFile(0, "CMD_COPY~", FileType.PRG);
		d64.readDirectory();
		Assert.assertEquals("renamed", "CMD_COPY~", d64.getCbmFile(0).getName());
		var bytes = d64.getCbmFile(0).getNameAsBytes();
		Assert.assertEquals("left arrow", 0x5f, bytes[3]);
		Assert.assertEquals("pi of a new name", (byte) 0xde, bytes[8]);
		Assert.assertEquals("padded", Utility.BLANK, bytes[9]);
	}

	/**
	 * A disk name shows PETSCII like file names: π ($FF) as ~ and a shifted letter ($C1) as a. A rename writes new
	 * characters as PETSCII and keeps the codes of the characters which are left as they were.
	 */
	@Test
	public void testDiskNamePetscii() throws Exception {
		var d64 = new D64(DiskImageType.D64, new StringOutputStream());
		var imgFile = getTempFile(".d64");
		Assert.assertTrue(d64.saveNewImage(imgFile, "NAME", "01"));
		int pos = d64.getSectorOffset(18, 0) + 144;
		d64.cbmDisk[pos + 4] = (byte) 0xff;
		d64.cbmDisk[pos + 5] = (byte) 0xc1;
		d64.readBAM();
		Assert.assertEquals("shown", "NAME~a\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0", d64.getBam().getDiskName());
		Assert.assertEquals("the ID", "01\u00a02A", d64.getBam().getDiskId());

		d64.renameImage("NAME~a_~", "02");
		d64.readBAM();
		Assert.assertEquals("renamed", "NAME~a_~", d64.getBam().getDiskName().replace("\u00a0", ""));
		Assert.assertEquals("pi kept", (byte) 0xff, d64.cbmDisk[pos + 4]);
		Assert.assertEquals("letter kept", (byte) 0xc1, d64.cbmDisk[pos + 5]);
		Assert.assertEquals("left arrow", 0x5f, d64.cbmDisk[pos + 6]);
		Assert.assertEquals("new pi", (byte) 0xde, d64.cbmDisk[pos + 7]);
		Assert.assertEquals("padded", Utility.BLANK, d64.cbmDisk[pos + 8]);
		Assert.assertEquals("the new ID", "02\u00a02A", d64.getBam().getDiskId());
	}

	/**
	 * The record length of a REL file without one is guessed from the empty records DOS writes, $FF and zeros, and
	 * the file is saved with side sectors which validate.
	 */
	@Test
	public void testImportedRelFile() throws Exception {
		var data = new byte[50];
		System.arraycopy("JOHN SMITH".getBytes(), 0, data, 0, 10);
		System.arraycopy("JANE DOE".getBytes(), 0, data, 10, 8);
		for (int pos = 20; pos < 50; pos += 10) {
			data[pos] = (byte) 0xff;
		}
		Assert.assertEquals("guessed", 10, DiskImage.guessRecordLength(data));
		Assert.assertEquals("no empty records", 0, DiskImage.guessRecordLength("JOHN SMITHJANE DOE  ".getBytes()));

		var d64 = new D64(DiskImageType.D64, new StringOutputStream());
		Assert.assertTrue(d64.saveNewImage(getTempFile(".d64"), "REL", "01"));
		var cbmFile = new CbmFile();
		cbmFile.setName("PEOPLE");
		cbmFile.setFileType(CbmFile.getFileTypeFromFileExtension("people.rel"));
		Assert.assertTrue("needs one", DiskImage.needsRecordLength(cbmFile, data));
		Assert.assertTrue(d64.saveImportedRelFile(cbmFile, data, 10));
		d64.readDirectory();
		var saved = d64.getCbmFile(0);
		Assert.assertEquals("name", "PEOPLE", saved.getName());
		Assert.assertEquals("type", FileType.REL, saved.getFileType());
		Assert.assertEquals("record length", 10, saved.getRecordLength());
		Assert.assertNotEquals("side sector", 0, saved.getRelTrack());
		Assert.assertEquals("valid", Integer.valueOf(0), d64.validate(new ArrayList<ValidationError.Error>()));
		Assert.assertArrayEquals("data", data, d64.getFileData(0));
	}

	/** A new image is saved to its file from then on, like one which was opened, and saveAs writes a copy. */
	@Test
	public void testNewImageKeepsItsFile() throws Exception {
		var d64 = new D64(DiskImageType.D64, new StringOutputStream());
		var imgFile = getTempFile(".d64");
		Assert.assertTrue(d64.saveNewImage(imgFile, "NEW", "01"));
		Assert.assertEquals("the file", imgFile, d64.getFile());
		Assert.assertTrue("renamed and saved", d64.renameImage("RENAMED", "02"));
		var copy = getTempFile(".d64");
		Assert.assertTrue(d64.saveAs(copy));
		Assert.assertEquals("still its file", imgFile, d64.getFile());
		var opened = DiskImage.getDiskImage(imgFile, new StringOutputStream());
		opened.readBAM();
		Assert.assertTrue("the new name in the file", opened.getBam().getDiskName().startsWith("RENAMED"));
	}

	@Test
	public void testSwitchFileLocations() throws Exception {
		File imgFile = getTempFile(".d64");
		var consoleStream = new StringOutputStream();
		var img = new D64(DiskImageType.D64, consoleStream);
		Assert.assertTrue("Create D64 image ", img.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));
		CbmFile cf1 = addFileToImage(img, "file1", new byte[10]);
		CbmFile cf2 = addFileToImage(img, "file2", new byte[10]);
		img.switchFileLocations(cf1, cf2);
	}

	@Override
	@Test
	public void testImportExportNumFiles() throws Exception {
		File imgFile = getTempFile(".d64");
		var consoleStream = new StringOutputStream();
		var img = new D64(DiskImageType.D64, consoleStream);
		Assert.assertTrue("Create D64 image ", img.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));
		importExportNumfiles(img, imgFile, D64.FILE_NUMBER_LIMIT, 664);
	}

	@Override
	@Test
	public void testImportExportSizes() throws Exception {
		File imgFile = getTempFile(".d64");
		var consoleStream = new StringOutputStream();
		var img = new D64(DiskImageType.D64, consoleStream);
		Assert.assertTrue("Create D64 image ", img.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));
		for (int i = 0; i < TEST_FILE_SIZE_MAX; i++) {
			importExportFile(img, 1, i, true);
		}
	}

	@Test(expected=CbmException.class)
	public void testGetFileData_BadFileNumFail() throws CbmException {
		var consoleStream = new StringOutputStream();
		new D64(DiskImageType.D64, consoleStream).getFileData(Integer.MAX_VALUE);
	}

	@Test(expected=CbmException.class)
	public void testReadPartition_Fail() throws CbmException {
		var consoleStream = new StringOutputStream();
		new D64(DiskImageType.D64, consoleStream).readPartition(1, 1, 2);
	}

	@Test
	public void testGetSectorFromOffset() {
		var consoleStream = new StringOutputStream();
		var d64 = new D64(DiskImageType.D64, consoleStream);
		int t=-1;
		var buf = new StringBuilder();
		for (int b = 0; b<683; b++) {
			TrackSector ts = d64.getSector(b*256);
			if (t!=ts.getTrack() && b>0) {
				if(t!=-1) {
					buf.append('\n');
				}
				t=ts.track;
			}
			buf.append(String.format(" %3d=%2d/%-3d",b,ts.track,ts.sector));
		}
		Assert.assertFalse("sector from offset buffer", buf.toString().isEmpty());
	}


	@Test
	public void testTorture() throws Exception {
		var consoleStream = new StringOutputStream();
		var img = new D64(DiskImageType.D64, consoleStream);
		var fileRandom = new Random(img.getClass().getName().hashCode());

		File imgFile = getTempFile(".d64");
		Assert.assertTrue("Save image ", img.saveNewImage(imgFile, "D64 UNIT TEST", "00D64"));

		for (int i = 0; i < D64.FILE_NUMBER_LIMIT; i++) {
			img.readDirectory();
			img.readBAM();
			int size = Math.abs(fileRandom.nextInt()) % 8192; // random file size. even if all files are large, there should be a couple of them

			if (img.getBlocksFree()>(size/254)+1) {
				importExportFile(img, i + 1, size, false);
			} else {
				break;
			}
		}
		img.saveAs(imgFile);
		img.readDirectory();
		img.readBAM();

		Assert.assertTrue("no files", img.getFilesUsedCount() > 0);
		Assert.assertTrue("too many files", img.getFilesUsedCount() < D64.FILE_NUMBER_LIMIT );
		Assert.assertTrue("too many free blocks", img.getBlocksFree() < 664);
	}

	@Test
	public void testTrackOffsetTable() {
		var consoleStream = new StringOutputStream();
		var img = new D64(DiskImageType.D64, consoleStream);
		int secIn = 0;
		int offset = 0;
		for (int trk = img.getFirstTrack(); trk < img.getTrackCount()+img.getFirstTrack(); trk++) {
			CbmTrack cbmTrk = D64Constants.D64_TRACKS[trk];
			int trkSec;
			if (trk >= 1 && trk <= 17) {
				trkSec = 21;
			} else if (trk >= 18 && trk <= 24) {
				trkSec = 19;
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
