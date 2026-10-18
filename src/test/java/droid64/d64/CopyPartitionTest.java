package droid64.d64;

import java.io.File;
import java.util.ArrayList;
import java.util.Random;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/** A partition of a D81 copied to another D81, like the copy button does. */
public class CopyPartitionTest {

	private static final int FILES = 3;
	private static final int PART_TRACKS = 8;
	private static final int REL_RECORD_LENGTH = 50;
	private final StringOutputStream console = new StringOutputStream();

	/** The tracks of the partition are free, so it keeps them. */
	@Test
	public void testCopyToSameTracks() throws Exception {
		var source = createSource();
		var dest = createImage("dest");
		var part = copyPartition(source, dest);
		Assert.assertEquals("same tracks", 1, part.getTrack());
		assertCopied(dest, part);
	}

	/**
	 * Other partitions have the tracks, so the copy is put after them, and its directory, files and BAM are moved. The
	 * root has more entries than the partition, which must not be validated as files of the partition.
	 */
	@Test
	public void testCopyToOtherTracks() throws Exception {
		var source = createSource();
		var dest = createImage("dest");
		var d81 = load(dest);
		for (int i = 0; i < 4; i++) {
			Assert.assertNotNull(d81.makedir("OTHER" + i, 40 * 3, "02"));
		}
		Assert.assertTrue(d81.save());

		var part = copyPartition(source, dest);
		Assert.assertEquals("after the other partitions", 13, part.getTrack());
		assertCopied(dest, part);
		Assert.assertEquals("all partitions", 5, load(dest).getFilesUsedCount());
	}

	/**
	 * A partition copied into an open partition is put on free tracks of that partition, as a partition in it, and is
	 * moved there. Both are valid, and the partition in it can be opened, and deleted again.
	 */
	@Test
	public void testCopyIntoOpenPartition() throws Exception {
		var source = createSource();
		var dest = createImage("dest");
		var d81 = load(dest);
		var big = d81.makedir("BIG", 40 * 20, "03");
		Assert.assertTrue(d81.save());
		Assert.assertEquals(1, big.getTrack());

		d81 = openPartition(dest, big);
		var sourceImage = load(source);
		int row = findRow(sourceImage, "GAMES");
		var copy = new CbmFile(sourceImage.getCbmFile(row));
		Assert.assertTrue(console.toString(), d81.saveFile(copy, true, sourceImage.getFileData(row)));
		Assert.assertTrue(d81.save());
		// Track 1 has the header of BIG, so the copy is on the free tracks after it
		Assert.assertEquals("in BIG", 2, copy.getTrack());

		Assert.assertEquals("root valid", 0, load(dest).validate(new ArrayList<>()).intValue());
		Assert.assertEquals("one partition in the root", 1, load(dest).getFilesUsedCount());
		d81 = openPartition(dest, big);
		Assert.assertEquals("BIG valid", 0, d81.validate(new ArrayList<>()).intValue());
		var nested = d81.getCbmFile(findRow(d81, "GAMES"));
		Assert.assertEquals(FileType.CBM, nested.getFileType());
		assertPartitionContents(openNested(dest, big, nested), nested);
		// Reopened on a loaded image, like after a reload in the panel: the partitions it is in are opened first
		d81 = load(dest);
		d81.setCurrentPartition(nested);
		Assert.assertEquals("GAMES is open", "GAMES", d81.getCurrentPartition().getName());
		assertPartitionContents(d81, nested);

		// Deleting it frees its tracks in BIG
		d81 = openPartition(dest, big);
		d81.readBAM();
		int blocksFree = d81.getBlocksFree();
		d81.deleteFile(d81.getCbmFile(findRow(d81, "GAMES")));
		Assert.assertTrue(d81.save());
		d81 = openPartition(dest, big);
		Assert.assertEquals("BIG valid after delete", 0, d81.validate(new ArrayList<>()).intValue());
		for (int t = 2; t < 2 + PART_TRACKS; t++) {
			for (int s = 0; s < 40; s++) {
				Assert.assertTrue(t + "/" + s + " free in BIG", d81.isSectorFree(t, s));
			}
		}
		d81.readBAM();
		Assert.assertEquals("the tracks are free", blocksFree + 40 * PART_TRACKS, d81.getBlocksFree());
	}

	/** An open partition without enough free tracks can't have the copy, and the image is as it was. */
	@Test
	public void testCopyIntoSmallPartition() throws Exception {
		var source = load(createSource());
		var dest = createImage("dest");
		var d81 = load(dest);
		var small = d81.makedir("SMALL", 40 * 5, "03");
		Assert.assertTrue(d81.save());
		d81 = openPartition(dest, small);
		var before = d81.cbmDisk.clone();
		int row = findRow(source, "GAMES");
		Assert.assertFalse(d81.saveFile(new CbmFile(source.getCbmFile(row)), true, source.getFileData(row)));
		Assert.assertArrayEquals("as it was", before, d81.cbmDisk);
	}

	/** A new partition in an open partition is on free tracks of that partition, and both are valid. */
	@Test
	public void testMakedirInOpenPartition() throws Exception {
		var file = createImage("makedir");
		var d81 = load(file);
		var big = d81.makedir("BIG", 40 * 10, "03");
		Assert.assertTrue(d81.save());
		d81 = openPartition(file, big);
		d81.readBAM();
		int blocksFree = d81.getBlocksFree();
		var inner = d81.makedir("INNER", 40 * 3, "04");
		Assert.assertTrue(d81.save());
		Assert.assertEquals("after the header track of BIG", big.getTrack() + 1, inner.getTrack());

		Assert.assertEquals("root valid", 0, load(file).validate(new ArrayList<>()).intValue());
		d81 = openPartition(file, big);
		Assert.assertEquals("BIG valid", 0, d81.validate(new ArrayList<>()).intValue());
		d81.readBAM();
		Assert.assertEquals("its tracks are used in BIG", blocksFree - 40 * 3, d81.getBlocksFree());
		var nested = d81.getCbmFile(findRow(d81, "INNER"));
		d81 = load(file);
		d81.setCurrentPartition(nested);
		Assert.assertEquals("INNER is open", "INNER", d81.getCurrentPartition().getName());
		Assert.assertEquals("INNER valid", 0, d81.validate(new ArrayList<>()).intValue());
		Assert.assertEquals("empty", 0, d81.getFileEntries().count());
		d81.readBAM();
		Assert.assertEquals("all free but its header, BAM and directory", 40 * 3 - 4, d81.getBlocksFree());
	}

	/** A partition too large for the open partition isn't made, and the image is as it was. */
	@Test
	public void testMakedirTooLargeForOpenPartition() throws Exception {
		var file = createImage("makedir");
		var d81 = load(file);
		var small = d81.makedir("SMALL", 40 * 4, "03");
		Assert.assertTrue(d81.save());
		var opened = openPartition(file, small);
		var before = opened.cbmDisk.clone();
		Assert.assertThrows(CbmException.class, () -> opened.makedir("INNER", 40 * 4, "04"));
		Assert.assertArrayEquals("as it was", before, opened.cbmDisk);
	}

	/**
	 * Deleting a partition which has a partition in it frees all its tracks in the partition it is in, also those of
	 * the partition in it, which are known when it was opened before.
	 */
	@Test
	public void testDeletePartitionWithPartitionInIt() throws Exception {
		for (boolean openedBefore : new boolean[] { false, true }) {
			var file = createImage("delete");
			var d81 = load(file);
			var pa = d81.makedir("PA", 40 * 7, "01");
			Assert.assertTrue(d81.save());
			d81 = load(file);
			d81.setCurrentPartition(pa);
			var pb = d81.makedir("PB", 40 * 6, "02");
			Assert.assertTrue(d81.save());
			d81 = load(file);
			d81.setCurrentPartition(pb);
			Assert.assertNotNull(d81.makedir("PC", 40 * 5, "03"));
			Assert.assertTrue(d81.save());

			d81 = load(file);
			if (openedBefore) {
				// PB is opened, so PC is known, and then PA again, like going back with Left without a reload
				d81.setCurrentPartition(pb);
				Assert.assertEquals("PB", d81.getCurrentPartition().getName());
			}
			d81.setCurrentPartition(pa);
			Assert.assertEquals("PA", d81.getCurrentPartition().getName());
			d81.readBAM();
			int blocksFree = d81.getBlocksFree();
			d81.deleteFile(d81.getCbmFile(findRow(d81, "PB")));
			Assert.assertTrue(d81.save());

			d81 = load(file);
			d81.setCurrentPartition(pa);
			Assert.assertEquals("PA valid, opened before: " + openedBefore + " " + d81.getValidationErrorList(), 0, d81.validate(new ArrayList<>()).intValue());
			for (int t = pb.getTrack(); t < pb.getTrack() + 6; t++) {
				for (int s = 0; s < 40; s++) {
					Assert.assertTrue(t + "/" + s + " free in PA, opened before: " + openedBefore, d81.isSectorFree(t, s));
				}
			}
			d81.readBAM();
			Assert.assertEquals("all of PB is free", blocksFree + 40 * 6, d81.getBlocksFree());
			Assert.assertEquals("root valid", 0, load(file).validate(new ArrayList<>()).intValue());
		}
	}

	/** Deleting a partition in the root frees all its tracks, also those of the partitions in it after they were opened. */
	@Test
	public void testDeleteRootPartitionWithPartitionsInIt() throws Exception {
		var file = createImage("delete");
		var d81 = load(file);
		int blocksFree = d81.getBlocksFree();
		var pa = d81.makedir("PA", 40 * 7, "01");
		Assert.assertTrue(d81.save());
		d81 = load(file);
		d81.setCurrentPartition(pa);
		var pb = d81.makedir("PB", 40 * 6, "02");
		Assert.assertTrue(d81.save());
		d81 = load(file);
		d81.setCurrentPartition(pb);
		var pc = d81.makedir("PC", 40 * 5, "03");
		Assert.assertTrue(d81.save());

		d81 = load(file);
		// All levels are known, then back to the root
		d81.setCurrentPartition(pc);
		Assert.assertEquals("PC", d81.getCurrentPartition().getName());
		d81.setCurrentPartition(null);
		d81.deleteFile(d81.getCbmFile(findRow(d81, "PA")));
		Assert.assertTrue(d81.save());

		d81 = load(file);
		Assert.assertEquals("root valid " + d81.getValidationErrorList(), 0, d81.validate(new ArrayList<>()).intValue());
		Assert.assertEquals("all of PA is free", blocksFree, d81.getBlocksFree());
	}

	/** Open a partition in a partition, like the panel does: first the partition, then the one in it */
	private D81 openNested(File file, CbmFile outer, CbmFile nested) throws Exception {
		var d81 = openPartition(file, outer);
		d81.readPartition(nested.getTrack(), 0, nested.getSizeInBlocks());
		d81.readBAM();
		d81.setParent(d81.getPartitionFile(nested.getTrack()));
		d81.readDirectory();
		Assert.assertEquals("the partition in it is open", "GAMES", d81.getCurrentPartition().getName());
		return d81;
	}

	/** A partition can't be copied to an image without partitions. */
	@Test
	public void testCopyToD64Fails() throws Exception {
		var source = load(createSource());
		var file = File.createTempFile("copypartition", ".d64");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "D64", "01"));
		var d64 = DiskImage.getDiskImage(file, console);
		d64.readBAM();
		d64.readDirectory();
		int row = findRow(source, "GAMES");
		Assert.assertFalse(d64.saveFile(new CbmFile(source.getCbmFile(row)), true, source.getFileData(row)));
	}

	private File createSource() throws Exception {
		var file = createImage("source");
		var d81 = load(file);
		var part = d81.makedir("GAMES", 40 * PART_TRACKS, "07");
		Assert.assertEquals(1, part.getTrack());
		Assert.assertTrue(d81.save());
		d81 = openPartition(file, part);
		for (int i = 0; i < FILES; i++) {
			var cbmFile = new CbmFile();
			cbmFile.setName("GAME" + i);
			cbmFile.setNameAsBytes(("GAME" + i).getBytes());
			cbmFile.setFileType(i == 1 ? FileType.SEQ : FileType.PRG);
			// The last one is longer than a track
			Assert.assertTrue(d81.saveFile(cbmFile, false, getData(i)));
		}
		// A REL file of more than one side sector: on a D81 a super side sector and 2 side sectors
		var rel = new CbmFile();
		rel.setName("RELDATA");
		rel.setNameAsBytes("RELDATA".getBytes());
		rel.setFileType(FileType.REL);
		rel.setFileScratched(false);
		rel.setFileClosed(true);
		rel.setGeos(0, REL_RECORD_LENGTH);
		rel.setRecordLength(REL_RECORD_LENGTH);
		Assert.assertTrue(d81.saveRelFile(rel, getRelData()));
		makeGeosVlirFile(d81, part);
		Assert.assertTrue(d81.save());
		Assert.assertEquals("valid source", 0, openPartition(file, part).validate(new ArrayList<>()).intValue());
		return file;
	}

	/** A GEOS VLIR file: an index block with the chain of a saved file as record 0, and an info block */
	private static void makeGeosVlirFile(D81 d81, CbmFile part) {
		var geos = new CbmFile();
		geos.setName("GEOSVLIR");
		geos.setNameAsBytes("GEOSVLIR".getBytes());
		geos.setFileType(FileType.PRG);
		Assert.assertTrue(d81.saveFile(geos, false, getRecordData()));
		int entry = findEntry(d81, "GEOSVLIR");
		var info = useFreeBlock(d81, part);
		int pos = d81.getSectorOffset(info.getTrack(), info.getSector());
		System.arraycopy(getInfoBlock(), 0, d81.cbmDisk, pos, 256);
		var index = useFreeBlock(d81, part);
		pos = d81.getSectorOffset(index.getTrack(), index.getSector());
		d81.setCbmDiskValue(pos, 0);
		d81.setCbmDiskValue(pos + 1, 0xff);
		d81.setCbmDiskValue(pos + 2, d81.getCbmDiskValue(entry + 3));
		d81.setCbmDiskValue(pos + 3, d81.getCbmDiskValue(entry + 4));
		d81.setCbmDiskValue(pos + 4, 0);
		d81.setCbmDiskValue(pos + 5, 0xff);
		// A closed USR file, at the index block, with the info block, VLIR structure and a GEOS application type
		d81.setCbmDiskValue(entry + 2, 0x83);
		d81.setCbmDiskValue(entry + 3, index.getTrack());
		d81.setCbmDiskValue(entry + 4, index.getSector());
		d81.setCbmDiskValue(entry + 0x15, info.getTrack());
		d81.setCbmDiskValue(entry + 0x16, info.getSector());
		d81.setCbmDiskValue(entry + 0x17, 1);
		d81.setCbmDiskValue(entry + 0x18, 6);
	}

	/** @return a free block of the open partition, after its header, BAM and first directory block, now used */
	private static TrackSector useFreeBlock(D81 d81, CbmFile part) {
		for (int t = part.getTrack(); t < part.getTrack() + PART_TRACKS; t++) {
			for (int s = t == part.getTrack() ? 4 : 0; s < 40; s++) {
				if (d81.isSectorFree(t, s)) {
					d81.markSectorUsed(t, s);
					return new TrackSector(t, s);
				}
			}
		}
		throw new AssertionError("no free block in the partition");
	}

	/** @return the position of the directory entry with the name */
	private static int findEntry(D81 d81, String name) {
		var padded = new byte[16];
		java.util.Arrays.fill(padded, (byte) 0xa0);
		System.arraycopy(name.getBytes(), 0, padded, 0, name.length());
		for (int i = 5; i + 16 <= d81.cbmDisk.length; i++) {
			if (java.util.Arrays.equals(d81.cbmDisk, i, i + 16, padded, 0, 16)) {
				return i - 5;
			}
		}
		throw new AssertionError(name + " not found");
	}

	private CbmFile copyPartition(File sourceFile, File destFile) throws Exception {
		var source = load(sourceFile);
		var dest = load(destFile);
		int row = findRow(source, "GAMES");
		var copy = new CbmFile(source.getCbmFile(row));
		Assert.assertTrue(console.toString(), dest.saveFile(copy, true, source.getFileData(row)));
		Assert.assertTrue(dest.save());
		return copy;
	}

	private void assertCopied(File file, CbmFile part) throws Exception {
		var d81 = load(file);
		Assert.assertEquals("root valid", 0, d81.validate(new ArrayList<>()).intValue());
		int row = findRow(d81, "GAMES");
		Assert.assertEquals(FileType.CBM, d81.getCbmFile(row).getFileType());
		Assert.assertEquals(part.getTrack(), d81.getCbmFile(row).getTrack());
		Assert.assertEquals(40 * PART_TRACKS, d81.getCbmFile(row).getSizeInBlocks());

		assertPartitionContents(openPartition(file, d81.getCbmFile(row)), part);
	}

	/** The files of the opened partition: valid, with their data, and all in the partition */
	private static void assertPartitionContents(D81 d81, CbmFile part) throws Exception {
		Assert.assertEquals("partition valid", 0, d81.validate(new ArrayList<>()).intValue());
		Assert.assertEquals(FILES + 2, d81.getFilesUsedCount());
		for (int i = 0; i < FILES; i++) {
			Assert.assertEquals("GAME" + i, d81.getCbmFile(i).getName());
			Assert.assertArrayEquals("GAME" + i, getData(i), d81.getFileData(i));
			assertInPartition("GAME" + i, d81.getCbmFile(i).getTrack(), part);
		}
		// The REL file: its data, and side sectors with its data blocks, all in the partition
		var rel = d81.getCbmFile(findRow(d81, "RELDATA"));
		Assert.assertArrayEquals("REL data", getRelData(), d81.getFileData(findRow(d81, "RELDATA")));
		Assert.assertEquals(REL_RECORD_LENGTH, rel.getRecordLength());
		assertSideSectors(d81, rel, part);
		// The GEOS file: its info block and record 0, in the partition
		var geos = d81.getCbmFile(findRow(d81, "GEOSVLIR"));
		Assert.assertTrue("a GEOS file", d81.isGeosFile(geos));
		assertInPartition("info block", geos.getRelTrack(), part);
		Assert.assertArrayEquals("info block", java.util.Arrays.copyOfRange(getInfoBlock(), 2, 256), d81.getData(geos.getRelTrack(), geos.getRelSector()));
		int index = d81.getSectorOffset(geos.getTrack(), geos.getSector());
		int recordTrack = d81.getCbmDiskValue(index + 2);
		assertInPartition("record 0", recordTrack, part);
		Assert.assertArrayEquals("record 0", getRecordData(), d81.getData(recordTrack, d81.getCbmDiskValue(index + 3)));
	}

	/** The super side sector, the side sectors, and the data blocks they list are in the partition and in order */
	private static void assertSideSectors(D81 d81, CbmFile rel, CbmFile part) {
		int pos = d81.getSectorOffset(rel.getRelTrack(), rel.getRelSector());
		Assert.assertEquals("super side sector", 0xfe, d81.getCbmDiskValue(pos + 2));
		assertInPartition("super side sector", rel.getRelTrack(), part);
		assertInPartition("first group", d81.getCbmDiskValue(pos + 3), part);
		var chain = new ArrayList<TrackSector>();
		for (var b = new TrackSector(rel.getTrack(), rel.getSector()); b.getTrack() != 0; ) {
			chain.add(b);
			int p = d81.getSectorOffset(b.getTrack(), b.getSector());
			b = new TrackSector(d81.getCbmDiskValue(p), d81.getCbmDiskValue(p + 1));
		}
		var listed = new ArrayList<TrackSector>();
		int sideSectors = 0;
		for (var side = new TrackSector(d81.getCbmDiskValue(pos), d81.getCbmDiskValue(pos + 1)); side.getTrack() != 0; sideSectors++) {
			assertInPartition("side sector", side.getTrack(), part);
			int p = d81.getSectorOffset(side.getTrack(), side.getSector());
			assertInPartition("group", d81.getCbmDiskValue(p + 4), part);
			int end = d81.getCbmDiskValue(p) == 0 ? d81.getCbmDiskValue(p + 1) : 255;
			for (int i = 16; i < end; i += 2) {
				listed.add(new TrackSector(d81.getCbmDiskValue(p + i), d81.getCbmDiskValue(p + i + 1)));
			}
			side = new TrackSector(d81.getCbmDiskValue(p), d81.getCbmDiskValue(p + 1));
		}
		Assert.assertEquals("2 side sectors", 2, sideSectors);
		Assert.assertEquals("the data blocks in order", chain, listed);
		chain.forEach(b -> assertInPartition("data block", b.getTrack(), part));
	}

	private static void assertInPartition(String what, int track, CbmFile part) {
		Assert.assertTrue(what + " on track " + track + " in the partition from " + part.getTrack(),
				track >= part.getTrack() && track < part.getTrack() + PART_TRACKS);
	}

	/** More than 120 data blocks */
	private static byte[] getRelData() {
		var data = new byte[150 * 254];
		new Random(50).nextBytes(data);
		return data;
	}

	private static byte[] getRecordData() {
		var data = new byte[3000];
		new Random(51).nextBytes(data);
		return data;
	}

	/** An info block: no next block, and the size of the icon */
	private static byte[] getInfoBlock() {
		var block = new byte[256];
		new Random(52).nextBytes(block);
		block[0] = 0;
		block[1] = (byte) 0xff;
		block[2] = 3;
		block[3] = 0x15;
		block[4] = (byte) 0xbf;
		return block;
	}

	private static byte[] getData(int i) {
		var data = new byte[1000 + 6000 * i];
		new Random(i).nextBytes(data);
		return data;
	}

	private static int findRow(DiskImage image, String name) {
		for (int i = 0; i < image.getCbmFileSize(); i++) {
			if (name.equals(image.getCbmFile(i).getName())) {
				return i;
			}
		}
		Assert.fail(name + " not found");
		return -1;
	}

	private File createImage(String name) throws Exception {
		var file = File.createTempFile("copypartition_" + name, ".d81");
		file.deleteOnExit();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, name.toUpperCase(), "01"));
		return file;
	}

	private D81 load(File file) throws Exception {
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		return d81;
	}

	private D81 openPartition(File file, CbmFile part) throws Exception {
		var d81 = load(file);
		d81.readPartition(part.getTrack(), 0, part.getSizeInBlocks());
		d81.readBAM();
		d81.setParent(d81.getPartitionFile(part.getTrack()));
		d81.readDirectory();
		return d81;
	}
}
