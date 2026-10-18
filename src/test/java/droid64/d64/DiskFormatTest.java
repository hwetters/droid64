package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import droid64.gui.BAMPanel.BamState;
import droid64.gui.StringOutputStream;

/** The same operations on every disk format. */
@RunWith(Parameterized.class)
public class DiskFormatTest {

	/** Filling the directory takes a file for each entry, so only formats with small directories do it. */
	private static final int MAX_FILL_CAPACITY = 500;

	private final DiskImageType type;
	private DiskImage image;

	public DiskFormatTest(DiskImageType type) {
		this.type = type;
	}

	@Parameters(name = "{0}")
	public static Collection<DiskImageType> types() {
		return Arrays.asList(DiskImageType.D64, DiskImageType.D67, DiskImageType.D71, DiskImageType.D80,
				DiskImageType.D81, DiskImageType.D82, DiskImageType.D88, DiskImageType.D90_9060);
	}

	@Before
	public void setUp() throws Exception {
		var console = new StringOutputStream();
		var file = File.createTempFile("format", "." + type.name().toLowerCase());
		file.deleteOnExit();
		Assert.assertTrue("new image", type.getInstance(console).saveNewImage(file, "FORMAT", "01"));
		image = DiskImage.getDiskImage(type, file, console);
		image.readBAM();
		image.readDirectory();
	}

	/** The BAM table, as the BAM panel shows it, says what isSectorFree says. */
	@Test
	public void testBamTable() {
		Assert.assertTrue(image.saveFile(newFile("FILE"), false, new byte[5000]));
		image.readBAM();
		var table = image.getBamTable();
		Assert.assertEquals("a row for each track", image.getTrackCount(), table.length);
		int checked = 0;
		for (int row = 0; row < table.length; row++) {
			int track = row + image.getFirstTrack();
			Assert.assertEquals("track label", track, table[row].track);
			for (int column = 1; column < table[row].bam.length; column++) {
				var state = table[row].bam[column];
				int sector = image.getSectorForColumn(column);
				if (state == BamState.INVALID) {
					Assert.assertTrue(track + "/" + sector + " is outside the track", sector >= image.getMaxSectors(track));
				} else if (state != BamState.RESERVED) {
					var expected = image.isSectorFree(track, sector) ? BamState.FREE : BamState.USED;
					Assert.assertEquals(track + "/" + sector, expected, state);
					checked++;
				}
			}
		}
		image.readBAM();
		Assert.assertTrue("free sectors are in the table", checked > image.getBlocksFree());
	}

	/**
	 * Every other track has no free sector, while its free counter in the BAM says it has. A file is saved on the
	 * other tracks.
	 */
	@Test(timeout = 30000)
	public void testSkipsTracksWithWrongFreeCounter() throws Exception {
		Assert.assertTrue(image.saveFile(newFile("FIRST"), false, new byte[10]));
		image.readDirectory();
		saveAcrossFullTracks(1 - image.getCbmFile(0).getTrack() % 2);
	}

	/** The first track is one of the full ones, so the search has to go on above the directory. */
	@Test(timeout = 30000)
	public void testSkipsFullFirstTrack() throws Exception {
		saveAcrossFullTracks(1);
	}

	/** Fill the tracks which are odd or even, as parity says, and save a file which needs more than one side. */
	private void saveAcrossFullTracks(int parity) throws Exception {
		var full = new HashSet<Integer>();
		for (int t = Math.max(1, image.getFirstTrack()); t < image.getFirstTrack() + image.getTrackCount(); t++) {
			if (t % 2 == parity && fillTrackKeepCounter(t)) {
				full.add(t);
			}
		}
		image.readBAM();
		// Large enough to need the tracks both below and above the directory
		var data = new byte[countFreeSectors() * 8 / 10 * 250];
		new Random(type.ordinal()).nextBytes(data);
		Assert.assertTrue("saved", image.saveFile(newFile("SKIPPING"), false, data));
		image.readDirectory();
		var saved = image.findFile("SKIPPING", FileType.PRG);
		Assert.assertArrayEquals("data", data, image.getFileData(saved.getDirPosition()));
		for (var block : blocks(saved)) {
			Assert.assertFalse("block " + block + " is on a full track", full.contains(block.getTrack()));
		}
	}

	@Test
	public void testRenameFile() throws Exception {
		var data = new byte[700];
		new Random(1).nextBytes(data);
		Assert.assertTrue(image.saveFile(newFile("OLDNAME"), false, data));
		image.readDirectory();
		image.renameFile(0, "NEWNAME", FileType.SEQ);
		Assert.assertTrue(image.save());
		image.readDirectory();
		Assert.assertNull("old name gone", image.findFile("OLDNAME", FileType.PRG));
		var renamed = image.findFile("NEWNAME", FileType.SEQ);
		Assert.assertNotNull("new name", renamed);
		Assert.assertArrayEquals("data", data, image.getFileData(renamed.getDirPosition()));
		Assert.assertEquals("valid", 0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testSwitchFileLocations() throws Exception {
		var data = new byte[3][];
		for (int i = 0; i < data.length; i++) {
			data[i] = new byte[300 + i * 300];
			new Random(i).nextBytes(data[i]);
			Assert.assertTrue(image.saveFile(newFile("FILE" + i), false, data[i]));
		}
		image.readDirectory();
		image.switchFileLocations(new CbmFile(image.getCbmFile(0)), new CbmFile(image.getCbmFile(1)));
		image.readDirectory();
		Assert.assertEquals("FILE1", image.getCbmFile(0).getName());
		Assert.assertEquals("FILE0", image.getCbmFile(1).getName());
		Assert.assertEquals("FILE2", image.getCbmFile(2).getName());
		Assert.assertArrayEquals(data[1], image.getFileData(0));
		Assert.assertArrayEquals(data[0], image.getFileData(1));
		Assert.assertArrayEquals(data[2], image.getFileData(2));
		Assert.assertEquals("valid", 0, image.validate(new ArrayList<>()).intValue());
	}

	/** The directory grows into new sectors until it is full, and the next file is not saved. */
	@Test(timeout = 60000)
	public void testFillDirectory() throws Exception {
		int capacity = image.getFileCapacity();
		if (capacity > MAX_FILL_CAPACITY) {
			return;
		}
		for (int i = 0; i < capacity; i++) {
			Assert.assertTrue("file " + i, image.saveFile(newFile("F" + i), false, new byte[] { (byte) i }));
		}
		image.readDirectory();
		Assert.assertEquals("full", capacity, image.getFilesUsedCount());
		Assert.assertFalse("no more room", image.saveFile(newFile("ONEMORE"), false, new byte[1]));
		image.readDirectory();
		Assert.assertEquals("still full", capacity, image.getFilesUsedCount());
		for (int i = 0; i < capacity; i += capacity / 7) {
			Assert.assertArrayEquals("file " + i, new byte[] { (byte) i }, image.getFileData(i));
		}
		Assert.assertEquals("valid", 0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testSectorOffsets() {
		for (int t = image.getFirstTrack(); t < image.getFirstTrack() + image.getTrackCount(); t += 7) {
			int lastSector = image.getSectorForColumn(image.getMaxSectors(t));
			for (int s : new int[] { image.getFirstSector(), lastSector }) {
				int offset = image.getSectorOffset(t, s);
				var ts = image.getSector(offset + 17);
				Assert.assertEquals("track of " + t + "/" + s, t, ts.getTrack());
				Assert.assertEquals("sector of " + t + "/" + s, s, ts.getSector());
			}
		}
	}

	private int countFreeSectors() {
		int free = 0;
		for (int t = Math.max(1, image.getFirstTrack()); t < image.getFirstTrack() + image.getTrackCount(); t++) {
			for (int column = 1; column <= image.getMaxSectors(t); column++) {
				if (image.isSectorFree(t, image.getSectorForColumn(column))) {
					free++;
				}
			}
		}
		return free;
	}

	/**
	 * Use all free sectors of the track, and make its free counter one more than it was.
	 * @return false when the track had no free sector
	 */
	private boolean fillTrackKeepCounter(int track) {
		Integer first = null;
		var free = new ArrayList<Integer>();
		for (int column = 1; column <= image.getMaxSectors(track); column++) {
			int s = image.getSectorForColumn(column);
			if (image.isSectorFree(track, s)) {
				free.add(s);
				if (first == null) {
					first = s;
				}
			}
		}
		if (first == null) {
			return false;
		}
		// Marking a free sector as free once more only adds to the counter
		image.markSectorFree(track, first);
		free.forEach(s -> image.markSectorUsed(track, s));
		return true;
	}

	private Set<TrackSector> blocks(CbmFile cbmFile) {
		var blocks = new HashSet<TrackSector>();
		int t = cbmFile.getTrack();
		int s = cbmFile.getSector();
		while (t != 0 && blocks.add(new TrackSector(t, s))) {
			int offset = image.getSectorOffset(t, s);
			t = image.getCbmDiskValue(offset);
			s = image.getCbmDiskValue(offset + 1);
		}
		return blocks;
	}

	private static CbmFile newFile(String name) {
		var cbmFile = new CbmFile();
		cbmFile.setName(name);
		cbmFile.setNameAsBytes(name.getBytes());
		cbmFile.setFileType(FileType.PRG);
		return cbmFile;
	}
}
