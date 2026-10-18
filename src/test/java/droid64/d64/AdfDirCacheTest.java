package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.gui.StringOutputStream;

/**
 * Disks with a directory cache, DOS4 (OFS) and DOS5 (FFS): each directory has a chain of cache blocks with a record
 * of each of its entries, which is kept up to date when files and directories are written. test_dc.adf is a DOS5 disk
 * made by xdftool (amitools):
 * <pre>
 * xdftool test_dc.adf create + format TestDisk_dc DOS5 + makedir Sub + write inner.txt Sub/inner.txt
 *   + write root.txt root.txt + write f00 f00 ... + write f29 f29
 * </pre>
 * xdftool writes 0 as the type of its records, where AmigaDOS writes the type of the entry, like droid64 does.
 */
public class AdfDirCacheTest {

	private static final int BSIZE = 512;
	private static final int HT_SIZE = 72;
	private static final int T_DIRCACHE = 33;
	private static final int ST_USERDIR = 2;
	private static final int ST_FILE = -3;

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	/** A record of a directory cache: the entry, its size, type and name */
	private static final class CacheRecord {
		final int size;
		final int type;
		final String name;
		final String comment;

		CacheRecord(int size, int type, String name, String comment) {
			this.size = size;
			this.type = type;
			this.name = name;
			this.comment = comment;
		}
	}

	private static int getLong(byte[] disk, int block, int offset) {
		int pos = block * BSIZE + offset;
		return ((disk[pos] & 0xff) << 24) | ((disk[pos + 1] & 0xff) << 16) | ((disk[pos + 2] & 0xff) << 8) | (disk[pos + 3] & 0xff);
	}

	private static String getName(byte[] disk, int block) {
		int pos = block * BSIZE + BSIZE - 80;
		return new String(disk, pos + 1, disk[pos] & 0xff, StandardCharsets.ISO_8859_1);
	}

	/**
	 * Check that the cache of each directory has a record of each of its entries, with its size, name and, unless it
	 * is left out, its type, and nothing else, and that its cache blocks are used in the bitmap.
	 * @param checkTypes false for the directories which xdftool wrote, with records of the type 0
	 * @return the cache blocks of each directory, by its name, with "/" for the root
	 */
	private static Map<String, List<Integer>> checkCaches(byte[] disk, boolean checkTypes) throws CbmException {
		var writer = new AdfWriter(disk.clone());
		var caches = new HashMap<String, List<Integer>>();
		checkCache(disk, writer, AdfWriter.findRootBlock(disk), "/", checkTypes, caches);
		return caches;
	}

	private static void checkCache(byte[] disk, AdfWriter writer, int dir, String path, boolean checkTypes, Map<String, List<Integer>> caches) {
		var entries = new ArrayList<Integer>();
		for (int i = 0; i < HT_SIZE; i++) {
			for (int block = getLong(disk, dir, 24 + 4 * i); block != 0; block = getLong(disk, block, BSIZE - 16)) {
				entries.add(block);
			}
		}
		var records = new HashMap<Integer, CacheRecord>();
		var blocks = new ArrayList<Integer>();
		for (int block = getLong(disk, dir, BSIZE - 8); block != 0; block = getLong(disk, block, 16)) {
			Assert.assertFalse(path + ": a loop", blocks.contains(block));
			blocks.add(block);
			Assert.assertEquals(path + ": a cache block", T_DIRCACHE, getLong(disk, block, 0));
			Assert.assertEquals(path + ": its own block", block, getLong(disk, block, 4));
			Assert.assertEquals(path + ": its directory", dir, getLong(disk, block, 8));
			Assert.assertFalse(path + ": used in the bitmap", writer.isFree(block));
			int sum = 0;
			for (int i = 0; i < BSIZE; i += 4) {
				sum += getLong(disk, block, i);
			}
			Assert.assertEquals(path + ": the checksum", 0, sum);
			int pos = block * BSIZE + 24;
			for (int i = 0; i < getLong(disk, block, 12); i++) {
				int nameLength = disk[pos + 23] & 0xff;
				int commentLength = disk[pos + 24 + nameLength] & 0xff;
				Assert.assertTrue(path + ": the records fit in the block", pos + 25 + nameLength + commentLength <= (block + 1) * BSIZE);
				int entry = getLong(disk, 0, pos);
				records.put(entry, new CacheRecord(getLong(disk, 0, pos + 4), disk[pos + 22],
						new String(disk, pos + 24, nameLength, StandardCharsets.ISO_8859_1),
						new String(disk, pos + 25 + nameLength, commentLength, StandardCharsets.ISO_8859_1)));
				pos += (25 + nameLength + commentLength + 1) & ~1;
			}
		}
		Assert.assertFalse(path + ": a directory always has a cache block", blocks.isEmpty());
		caches.put(path, blocks);
		Assert.assertEquals(path + ": a record of each entry", entries.size(), records.size());
		for (int entry : entries) {
			var entryRecord = records.get(entry);
			Assert.assertNotNull(path + ": a record of " + getName(disk, entry), entryRecord);
			Assert.assertEquals(path, getName(disk, entry), entryRecord.name);
			int comment = entry * BSIZE + BSIZE - 184;
			Assert.assertEquals(path + entryRecord.name + ": the comment", new String(disk, comment + 1, disk[comment] & 0xff, StandardCharsets.ISO_8859_1), entryRecord.comment);
			int secType = getLong(disk, entry, BSIZE - 4);
			Assert.assertEquals(path + entryRecord.name, secType == ST_FILE ? getLong(disk, entry, BSIZE - 188) : 0, entryRecord.size);
			if (checkTypes) {
				Assert.assertEquals(path + entryRecord.name + ": the type", (byte) secType, entryRecord.type);
			}
			if (secType == ST_USERDIR) {
				checkCache(disk, writer, entry, path + entryRecord.name + '/', checkTypes, caches);
			}
		}
	}

	private ADF newDisk(String dosType) throws Exception {
		var file = new File(tmp.getRoot(), dosType + ".adf");
		var image = new ADF(DiskImageType.ADF, new StringOutputStream());
		Assert.assertTrue(image.saveNewImage(file, "Cache", dosType));
		var disk = (ADF) DiskImage.getDiskImage(file, new StringOutputStream());
		disk.readBAM();
		disk.readDirectory();
		return disk;
	}

	private static void save(DiskImage image, String name, int size) {
		var cbmFile = new CbmFile();
		cbmFile.setName(name);
		Assert.assertTrue(name, image.saveFile(cbmFile, false, new byte[size]));
	}

	private static int indexOf(DiskImage image, String name) {
		for (int i = 0; i < image.getFilesUsedCount(); i++) {
			if (name.equals(image.getCbmFile(i).getName())) {
				return i;
			}
		}
		throw new AssertionError(name);
	}

	private static CbmFile find(DiskImage image, String name) {
		var file = image.findFile(name);
		Assert.assertNotNull(name, file);
		return file;
	}

	/** A new disk with a directory cache has an empty cache block for its root, after its bitmap, like AmigaDOS. */
	@Test
	public void testNewDisks() throws Exception {
		for (var dosType : new String[] { "DOS4", "DOS5" }) {
			var image = newDisk(dosType);
			Assert.assertEquals(dosType, image.getBam().getDiskId());
			Assert.assertTrue(dosType + " is written", image.isFileWritable());
			var caches = checkCaches(image.cbmDisk, true);
			Assert.assertEquals("after the root and its bitmap block", List.of(882), caches.get("/"));
		}
	}

	/**
	 * Files and directories are added, renamed and deleted, and the caches have their records. A directory gets more
	 * cache blocks when its records don't fit in one, and gives them back when they fit again. A deleted directory
	 * frees its cache.
	 */
	@Test
	public void testChanges() throws Exception {
		for (var dosType : new String[] { "DOS4", "DOS5" }) {
			var image = newDisk(dosType);
			int free = image.getBlocksFree();
			for (int i = 0; i < 40; i++) {
				save(image, "A file with a long name " + i, 100 + i);
			}
			var sub = image.makedir("Sub", 0, null);
			image.setCurrentPartition(sub);
			save(image, "inner", 600);
			image.makedir("Empty", 0, null);
			image.setCurrentPartition(null);
			image.renameFile(indexOf(image, "A file with a long name 1"), "Renamed", FileType.PRG);
			image.deleteFile(find(image, "A file with a long name 2"));
			image.renameImage("Changed", dosType);
			var caches = checkCaches(image.cbmDisk, true);
			Assert.assertTrue(dosType + ": 40 records need more than one block", caches.get("/").size() > 1);
			Assert.assertEquals(dosType + ": an empty directory has a cache block", 1, caches.get("/Sub/Empty/").size());

			image.setCurrentPartition(find(image, "Sub"));
			image.deleteFile(find(image, "Empty"));
			image.deleteFile(find(image, "inner"));
			image.setCurrentPartition(null);
			image.deleteFile(find(image, "Sub"));
			for (int i = 0; i < 40; i++) {
				var file = image.findFile("A file with a long name " + i);
				if (file != null) {
					image.deleteFile(file);
				}
			}
			image.deleteFile(find(image, "Renamed"));
			caches = checkCaches(image.cbmDisk, true);
			Assert.assertEquals(dosType + ": back to one block", 1, caches.get("/").size());
			Assert.assertEquals(dosType + ": all blocks are free again", free, image.getBlocksFree());
		}
	}

	/** A DOS5 disk which xdftool made is read, and written with records of the types of their entries. */
	@Test
	public void testDiskOfAmitools() throws Exception {
		var file = new File("src/test/resources/droid64/adf/test_dc.adf.gz");
		var image = DiskImage.getDiskImage(DiskImageType.ADF, file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("DOS5", image.getBam().getDiskId());
		Assert.assertEquals("TestDisk_dc", image.getBam().getDiskName());
		Assert.assertArrayEquals("root file\n".getBytes(), image.getFileData(indexOf(image, "root.txt")));
		checkCaches(image.cbmDisk, false);

		save(image, "new.txt", 10);
		image.setCurrentPartition(find(image, "Sub"));
		Assert.assertArrayEquals("inner file\n".getBytes(), image.getFileData(0));
		save(image, "also new.txt", 10);
		image.setCurrentPartition(null);
		// The caches which were written again have the types
		checkCaches(image.cbmDisk, true);
		Assert.assertNotNull(image.findFile("new.txt"));
	}

	/**
	 * The protection bits of a file and a directory are set in their header blocks, and in their records of the cache.
	 * Other entries than files and directories of the disk have none.
	 */
	@Test
	public void testProtection() throws Exception {
		var image = newDisk("DOS5");
		save(image, "script", 10);
		image.makedir("Dir", 0, null);
		image.readDirectory();
		image.setProtection(find(image, "script"), 0x40);
		image.setProtection(find(image, "Dir"), 0x01);
		image.readDirectory();
		Assert.assertEquals(0x40, ((AdfFile) find(image, "script")).getProtection());
		Assert.assertEquals(0x01, ((AdfFile) find(image, "Dir")).getProtection());
		checkCaches(image.cbmDisk, true);
		int root = AdfWriter.findRootBlock(image.cbmDisk);
		int cache = getLong(image.cbmDisk, root, BSIZE - 8);
		var protections = new ArrayList<Integer>();
		int pos = cache * BSIZE + 24;
		for (int i = 0; i < getLong(image.cbmDisk, cache, 12); i++) {
			protections.add(getLong(image.cbmDisk, 0, pos + 8));
			int nameLength = image.cbmDisk[pos + 23] & 0xff;
			pos += (25 + nameLength + (image.cbmDisk[pos + 24 + nameLength] & 0xff) + 1) & ~1;
		}
		Assert.assertTrue("in the records: " + protections, protections.contains(0x40) && protections.contains(0x01));
		Assert.assertThrows("not an Amiga entry", CbmException.class, () -> image.setProtection(new CbmFile(), 0));

		var floppy = newDisk("DOS1");
		save(floppy, "plain", 1);
		floppy.readDirectory();
		floppy.setProtection(find(floppy, "plain"), 0x0f);
		floppy.readDirectory();
		Assert.assertEquals("--------", AdfFile.getProtectionString(((AdfFile) find(floppy, "plain")).getProtection()));
	}

	/** A comment is set in the header block, and in the record of the cache, and is removed again. */
	@Test
	public void testComment() throws Exception {
		var image = newDisk("DOS5");
		save(image, "script", 10);
		image.readDirectory();
		image.setComment(find(image, "script"), "Runs the demo");
		image.readDirectory();
		Assert.assertEquals("Runs the demo", ((AdfFile) find(image, "script")).getComment());
		checkCaches(image.cbmDisk, true);
		image.setComment(find(image, "script"), "");
		image.readDirectory();
		Assert.assertEquals("no comment", "", ((AdfFile) find(image, "script")).getComment());
		checkCaches(image.cbmDisk, true);
		Assert.assertThrows(CbmException.class, () -> image.setComment(new CbmFile(), "x"));

		var floppy = newDisk("DOS1");
		save(floppy, "plain", 1);
		floppy.readDirectory();
		floppy.setComment(find(floppy, "plain"), "A comment on FFS");
		floppy.readDirectory();
		Assert.assertEquals("A comment on FFS", ((AdfFile) find(floppy, "plain")).getComment());
	}

	/** The directory cache comes with international mode, where Latin-1 letters have cases too. */
	@Test
	public void testInternationalNames() throws Exception {
		var image = newDisk("DOS4");
		save(image, "Åsa", 1);
		image.readDirectory();
		Assert.assertNotNull("the same name in DOS4", image.findFile("åSA"));
		var cbmFile = new CbmFile();
		cbmFile.setName("åsa");
		Assert.assertNotNull(image.findFile(cbmFile.getName()));
	}
}
