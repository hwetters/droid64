package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/** A partition of a D81, saved as a disk image of its own. */
public class SavePartitionTest {

	@Test
	public void testSavePartitionAsImage() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("withpartition", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "DISK", "07"));
		var d81 = load(file, console);
		var part = d81.makedir("GAMES", 40 * 5, "07");
		Assert.assertTrue(d81.save());

		var data = new byte[3][];
		d81 = load(file, console);
		d81.setCurrentPartition(part);
		d81.setParent(d81.getPartitionFile(part.getTrack()));
		for (int i = 0; i < data.length; i++) {
			data[i] = new byte[1000 + 3000 * i];
			new Random(i).nextBytes(data[i]);
			var cbmFile = new CbmFile();
			cbmFile.setName("GAME" + i);
			cbmFile.setNameAsBytes(("GAME" + i).getBytes());
			cbmFile.setFileType(i == 1 ? FileType.SEQ : FileType.PRG);
			Assert.assertTrue(d81.saveFile(cbmFile, false, data[i]));
		}
		Assert.assertTrue(d81.save());
		d81.readDirectory();
		Assert.assertEquals("the partition is open", "GAMES", d81.getCurrentPartition().getName());

		var saved = new File(file.getParentFile(), file.getName() + ".games.d81");
		saved.deleteOnExit();
		Assert.assertNotNull(d81.savePartitionAsImage(saved));
		var image = load(saved, console);
		Assert.assertEquals("named after the partition", "GAMES", image.getBam().getDiskName().replace(' ', ' ').trim());
		Assert.assertEquals(data.length, image.getFilesUsedCount());
		for (int i = 0; i < data.length; i++) {
			Assert.assertEquals("GAME" + i, image.getCbmFile(i).getName());
			Assert.assertEquals(i == 1 ? FileType.SEQ : FileType.PRG, image.getCbmFile(i).getFileType());
			Assert.assertArrayEquals("GAME" + i, data[i], image.getFileData(i));
		}
		Assert.assertEquals("valid", 0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testNoPartitionOpen() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("nopartition", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "DISK", "07"));
		var d81 = load(file, console);
		var never = new File(file.getPath() + ".never.d81");
		Assert.assertThrows(CbmException.class, () -> d81.savePartitionAsImage(never));
		Assert.assertFalse(never.exists());
	}

	private static D81 load(File file, StringOutputStream console) throws Exception {
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		return d81;
	}

	/** REL and GEOS files get blocks of their own in the new image, not those of the partition. */
	@Test
	public void testRelAndGeosFiles() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("relgeos", ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "DISK", "07"));
		var d81 = load(file, console);
		var part = d81.makedir("MIXED", 40 * 5, "07");
		Assert.assertTrue(d81.save());
		d81 = load(file, console);
		d81.setCurrentPartition(part);
		d81.setParent(d81.getPartitionFile(part.getTrack()));
		var rel = new CbmFile();
		rel.setName("REL");
		rel.setNameAsBytes("REL".getBytes());
		rel.setFileType(FileType.REL);
		rel.setFileScratched(false);
		rel.setFileClosed(true);
		rel.setRecordLength(64);
		var relData = new byte[64 * 40];
		new Random(1).nextBytes(relData);
		Assert.assertTrue(d81.saveRelFile(rel, relData));
		var info = CvtTest.infoBlock(2);
		var index = new byte[254];
		var records = new byte[127][];
		records[0] = new byte[600];
		new Random(2).nextBytes(records[0]);
		Assert.assertTrue(d81.saveGeosFile(CvtTest.geosEntry("VLIR", 1, 5), new byte[0], new DiskImage.GeosParts(info, index, records)));
		Assert.assertTrue(d81.save());
		d81.readDirectory();

		var saved = new File(file.getParentFile(), file.getName() + ".mixed.d81");
		saved.deleteOnExit();
		Assert.assertNotNull(d81.savePartitionAsImage(saved));
		var image = load(saved, console);
		Assert.assertEquals(2, image.getFilesUsedCount());
		Assert.assertEquals("record length", 64, image.getCbmFile(0).getRecordLength());
		Assert.assertArrayEquals("REL data", relData, image.getFileData(0));
		var cvt = image.getCvtData(1).orElseThrow();
		Assert.assertArrayEquals("info block", info, java.util.Arrays.copyOfRange(cvt, 254, 2 * 254));
		Assert.assertArrayEquals("record", records[0], java.util.Arrays.copyOfRange(cvt, 3 * 254, 3 * 254 + 600));
		Assert.assertEquals("valid", 0, image.validate(new ArrayList<>()).intValue());
	}
}
