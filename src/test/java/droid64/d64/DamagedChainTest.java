package droid64.d64;

import java.io.File;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/** Block chains of damaged images which loop or leave the image don't hang the code which follows them. */
public class DamagedChainTest {

	private static final DiskImageType[] TYPES = { DiskImageType.D64, DiskImageType.D81, DiskImageType.D90_9060 };

	private static DiskImage newImage(DiskImageType type) throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("damaged", "." + type.name().substring(0, 3).toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue(type.getInstance(console).saveNewImage(file, "DAMAGED", "01"));
		var image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		return image;
	}

	private static TrackSector saveFile(DiskImage image) {
		var file = new CbmFile();
		file.setName("FILE");
		file.setNameAsBytes("FILE".getBytes());
		file.setFileType(FileType.PRG);
		Assert.assertTrue(image.saveFile(file, false, new byte[1000]));
		image.readDirectory();
		var saved = image.getCbmFile(0);
		return new TrackSector(saved.getTrack(), saved.getSector());
	}

	private static void link(DiskImage image, int track, int sector, int nextTrack, int nextSector) {
		int pos = image.getSectorOffset(track, sector);
		image.getImageData()[pos] = (byte) nextTrack;
		image.getImageData()[pos + 1] = (byte) nextSector;
	}

	private static TrackSector dirBlock(DiskImage image) {
		return image instanceof D90 ? ((D90) image).getDirBlock() : ((CbmDosImage) image).getDirBlock();
	}

	private static int findFreeDirEntry(DiskImage image) {
		return image instanceof D90 ? ((D90) image).findFreeDirEntry() : ((CbmDosImage) image).findFreeDirEntry();
	}

	@Test(timeout = 30_000)
	public void testFreeBlocksOfLoopingChain() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var start = saveFile(image);
			link(image, start.track, start.sector, start.track, start.sector);
			image.freeBlocks(start.track, start.sector);
			Assert.assertTrue(type.name(), image.isSectorFree(start.track, start.sector));
		}
	}

	@Test(timeout = 30_000)
	public void testFreeBlocksOfChainOutsideImage() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var start = saveFile(image);
			link(image, start.track, start.sector, 255, 255);
			image.freeBlocks(start.track, start.sector);
			Assert.assertTrue(type.name(), image.isSectorFree(start.track, start.sector));
		}
	}

	/** Every entry of the directory block is used, and the block is followed by itself. */
	@Test(timeout = 30_000)
	public void testLoopingDirectoryHasNoFreeEntry() throws Exception {
		for (var type : TYPES) {
			var image = newImage(type);
			var dir = dirBlock(image);
			int pos = image.getSectorOffset(dir.track, dir.sector);
			for (int i = 0; i < 8; i++) {
				image.getImageData()[pos + i * DiskImage.DIR_ENTRY_SIZE + 2] = (byte) 0x82;
			}
			link(image, dir.track, dir.sector, dir.track, dir.sector);
			Assert.assertEquals(type.name(), -1, findFreeDirEntry(image));
		}
	}
}
