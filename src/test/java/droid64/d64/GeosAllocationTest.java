package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/** On GEOS disks a large file goes on to tracks below the directory, which are lower than the track before them. */
public class GeosAllocationTest {

	/** Write the label, and read the image type again, which finds it. */
	private static void setGeosLabel(DiskImage image) {
		var label = image.getGeosLabelBlock();
		var text = DiskImage.DOS_LABEL_GEOS.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
		System.arraycopy(text, 0, image.getImageData(), image.getSectorOffset(label.track, label.sector) + 0xad, text.length);
	}

	private static void fillMostOfDisk(DiskImageType type, int blocks) throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("geosfill", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue(type.name(), type.getInstance(console).saveNewImage(file, "GEOS", "01"));
		var image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		setGeosLabel(image);
		var data = new byte[blocks * 254];
		new Random(blocks).nextBytes(data);
		var cbmFile = new CbmFile();
		cbmFile.setName("LARGE");
		cbmFile.setNameAsBytes("LARGE".getBytes());
		cbmFile.setFileType(FileType.PRG);
		image.checkImageFormat();
		Assert.assertTrue(type.name() + " GEOS", image.geosFormat);
		Assert.assertTrue(type.name() + " saved", image.saveFile(cbmFile, false, data));
		image.readDirectory();
		Assert.assertArrayEquals(type.name() + " data", data, image.getFileData(0));
		Assert.assertEquals(type.name() + " valid", 0, image.validate(new ArrayList<>()).intValue());
	}

	@Test(timeout = 60_000)
	public void testFileReachesTracksBelowTheDirectory() throws Exception {
		fillMostOfDisk(DiskImageType.D64, 600);
		fillMostOfDisk(DiskImageType.D67, 620);
		fillMostOfDisk(DiskImageType.D71, 1200);
		fillMostOfDisk(DiskImageType.D80, 1850);
		fillMostOfDisk(DiskImageType.D81, 2850);
		fillMostOfDisk(DiskImageType.D82, 3700);
	}

	/** When the last track is full the search goes on below the directory, a lower track, from a sector on that track. */
	@Test
	public void testNoNegativeSectorOnLowerTrack() throws Exception {
		var lowest = new int[] { 0 };
		var console = new StringOutputStream();
		var image = new D64(DiskImageType.D64, console) {
			private static final long serialVersionUID = 1L;

			@Override
			public boolean isSectorFree(int track, int sector) {
				lowest[0] = Math.min(lowest[0], sector);
				return super.isSectorFree(track, sector);
			}
		};
		var file = File.createTempFile("geoslower", ".d64");
		file.deleteOnExit();
		Assert.assertTrue(image.saveNewImage(file, "GEOS", "01"));
		setGeosLabel(image);
		for (int sector = 0; sector < image.getMaxSectors(35); sector++) {
			image.markSectorUsed(35, sector);
		}
		image.checkImageFormat();
		var allocator = new BlockAllocator(image, 18, -1, 18, 35, 10);
		var block = allocator.findNextCopyBlock(new TrackSector(35, 0));
		Assert.assertNotNull(block);
		Assert.assertEquals("below the directory", 17, block.track);
		Assert.assertTrue("a GEOS disk", image.geosFormat);
		Assert.assertEquals("no negative sector tried", 0, lowest[0]);
	}
}
