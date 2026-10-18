package droid64.d64;

import java.io.File;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import org.junit.Assert;
import org.junit.Test;

import droid64.api.Droid64Api;
import droid64.gui.StringOutputStream;

/** MS-DOS floppy images. */
public class FAT12Test {

	private static final String BIG_MD5 = "8b7015c83924edc1ac07b72cda952d58";
	private static final String DEEP_MD5 = "6e89e0eb238cb79462013109f1755f5d";
	private static final int[][] DISKS = { { 720, 582656 / 512 }, { 1440, 1312768 / 512 } };

	private static File resource(int size) throws Exception {
		return new File(FAT12Test.class.getResource("/droid64/fat/test_" + size + ".img.gz").toURI());
	}

	private static byte[] bytes(int size) throws Exception {
		try (var in = new GZIPInputStream(java.nio.file.Files.newInputStream(resource(size).toPath()))) {
			return in.readAllBytes();
		}
	}

	private static FAT12 open(byte[] data) throws CbmException {
		var image = new FAT12(DiskImageType.FAT12_1440K, data, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		return image;
	}

	private static String md5(byte[] data) throws Exception {
		var sb = new StringBuilder();
		for (byte b : MessageDigest.getInstance("MD5").digest(data)) {
			sb.append(String.format("%02x", b));
		}
		return sb.toString();
	}

	private static List<String> names(DiskImage image) {
		return java.util.stream.IntStream.range(0, image.getFilesUsedCount())
				.mapToObj(i -> image.getCbmFile(i).getName())
				.collect(Collectors.toList());
	}

	private static int row(DiskImage image, String name) {
		int row = names(image).indexOf(name);
		Assert.assertTrue(name, row >= 0);
		return row;
	}

	@Test
	public void testReadDisks() throws Exception {
		for (var disk : DISKS) {
			var image = DiskImage.getDiskImage(resource(disk[0]), new StringOutputStream());
			image.readBAM();
			image.readDirectory();
			var type = disk[0] == 720 ? DiskImageType.FAT12_720K : DiskImageType.FAT12_1440K;
			Assert.assertEquals(type, image.getImageFormat());
			Assert.assertEquals("TESTDISK", image.getBam().getDiskName());
			Assert.assertEquals(List.of("BIG.BIN", "README.TXT", "EMPTY.TXT", "A long file name.bin", "GAMES"), names(image));
			Assert.assertEquals(disk[1], image.getBlocksFree());
			Assert.assertEquals(BIG_MD5, md5(image.getFileData(row(image, "BIG.BIN"))));
			Assert.assertEquals(BIG_MD5, md5(image.getFileData(row(image, "A long file name.bin"))));
			Assert.assertEquals("Hello FAT12!\r\n", new String(image.getFileData(row(image, "README.TXT"))));
			Assert.assertEquals(0, image.getFileData(row(image, "EMPTY.TXT")).length);
			Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());
			Assert.assertTrue("writable", image.isFileWritable());
		}
	}

	@Test
	public void testSubDirectories() throws Exception {
		var image = open(bytes(1440));
		var games = image.getCbmFile(row(image, "GAMES"));
		image.setCurrentPartition(games);
		Assert.assertEquals(List.of("OLD"), names(image));
		var old = (AdfFile) image.getCbmFile(0);
		image.setCurrentPartition(old);
		Assert.assertEquals("/GAMES", old.getPath());
		Assert.assertEquals(List.of("DEEP.DAT"), names(image));
		Assert.assertEquals(DEEP_MD5, md5(image.getFileData(0)));
		image.setCurrentPartition(null);
		Assert.assertEquals(5, image.getFilesUsedCount());
	}

	@Test
	public void testApiListing() throws Exception {
		var listing = Droid64Api.getListing(resource(720).getPath(), null, true);
		var games = listing.getFiles().stream().filter(f -> f.getName().equals("GAMES")).findFirst().orElseThrow();
		Assert.assertTrue(games.isContainer());
		Assert.assertEquals("OLD", games.getFiles().get(0).getName());
		Assert.assertEquals(DEEP_MD5, games.getFiles().get(0).getFiles().get(0).getMd5sum());
	}

	private static void setFat(byte[] data, int cluster, int value) {
		int pos = 512 + cluster * 3 / 2;
		int old = (data[pos] & 0xff) | (data[pos + 1] & 0xff) << 8;
		int word = (cluster & 1) != 0 ? (old & 0xf) | value << 4 : (old & 0xf000) | value;
		data[pos] = (byte) word;
		data[pos + 1] = (byte) (word >> 8);
	}

	@Test(timeout = 30_000)
	public void testLoopingChain() throws Exception {
		var data = bytes(1440);
		var image = open(data);
		int row = row(image, "BIG.BIN");
		setFat(data, image.getCbmFile(row).getTrack(), image.getCbmFile(row).getTrack());
		Assert.assertThrows(CbmException.class, () -> image.getFileData(row));
		Assert.assertTrue(image.validate(new ArrayList<>()) > 0);
	}

	@Test
	public void testChainOutsideDisk() throws Exception {
		var data = bytes(720);
		var image = open(data);
		int row = row(image, "BIG.BIN");
		setFat(data, image.getCbmFile(row).getTrack(), 0xf00);
		Assert.assertThrows(CbmException.class, () -> image.getFileData(row));
		Assert.assertTrue(image.validate(new ArrayList<>()) > 0);
	}

	/** Without a boot sector layout, the normal layout of the size of the disk is used. */
	@Test
	public void testNoBootSector() throws Exception {
		var data = bytes(1440);
		java.util.Arrays.fill(data, 0, 512, (byte) 0);
		var image = open(data);
		Assert.assertEquals(BIG_MD5, md5(image.getFileData(row(image, "BIG.BIN"))));
	}

	@Test
	public void testWrongSize() {
		var e = Assert.assertThrows(CbmException.class, () -> new FAT12(DiskImageType.FAT12_720K, new byte[1000], new StringOutputStream()));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("720 kB"));
	}

	@Test
	public void testCreatable() {
		Assert.assertTrue(DiskImageType.FAT12_720K.isCreatable());
		Assert.assertTrue(DiskImageType.FAT12_1440K.isCreatable());
	}

	private static byte[] random(int size) {
		var data = new byte[size];
		new java.util.Random(size).nextBytes(data);
		return data;
	}

	private static CbmFile named(File file) {
		var cbmFile = new CbmFile();
		cbmFile.setName(file.getName());
		cbmFile.setFsFile(file);
		cbmFile.setFileType(FileType.PRG);
		return cbmFile;
	}

	/** @return the data of a test file: none for EMPTY, and else more for each index */
	private static byte[] fileData(String name, int index) {
		return "EMPTY".equals(name) ? new byte[0] : random((index + 1) * (index + 1) * 700);
	}

	private static FAT12 blank(DiskImageType type) throws Exception {
		var file = File.createTempFile("blank", ".img");
		Assert.assertTrue(file.delete());
		file.deleteOnExit();
		var console = new StringOutputStream();
		Assert.assertTrue(type.getInstance(console).saveNewImage(file, "My Disk", ""));
		var image = (FAT12) DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		return image;
	}

	private static void save(FAT12 image, String name, byte[] data) {
		Assert.assertTrue(name, image.saveFile(named(new File(name)), false, data));
	}

	private static boolean hasShortName(FAT12 image, String shortName) {
		var data = image.getImageData();
		var wanted = shortName.getBytes();
		for (int pos = 0; pos + 32 <= data.length; pos += 32) {
			if (java.util.Arrays.equals(java.util.Arrays.copyOfRange(data, pos, pos + 11), wanted)) {
				return true;
			}
		}
		return false;
	}

	@Test
	public void testBlankDisks() throws Exception {
		var small = blank(DiskImageType.FAT12_720K);
		Assert.assertEquals(DiskImageType.FAT12_720K, small.getImageFormat());
		Assert.assertEquals(1426, small.getBlocksFree());
		Assert.assertEquals("MY DISK", small.getBam().getDiskName());
		var large = blank(DiskImageType.FAT12_1440K);
		Assert.assertEquals(2847, large.getBlocksFree());
		Assert.assertEquals(0, large.validate(new ArrayList<>()).intValue());
	}

	/** Files with short and long names are there after the image is read again from its file. */
	@Test
	public void testWriteFiles() throws Exception {
		for (var type : new DiskImageType[] { DiskImageType.FAT12_720K, DiskImageType.FAT12_1440K }) {
			var image = blank(type);
			var names = List.of("README.TXT", "lower.txt", "A long file name with spaces.data", "\u00e5\u00e4\u00f6.bin", "EMPTY", "two.dots.tar");
			for (int i = 0; i < names.size(); i++) {
				save(image, names.get(i), fileData(names.get(i), i));
			}
			Assert.assertTrue(image.save());
			var again = (FAT12) DiskImage.getDiskImage(image.getFile(), new StringOutputStream());
			again.readBAM();
			again.readDirectory();
			Assert.assertEquals(names, names(again));
			Assert.assertEquals(0, again.validate(new ArrayList<>()).intValue());
			for (int i = 0; i < names.size(); i++) {
				Assert.assertArrayEquals(names.get(i), fileData(names.get(i), i), again.getFileData(row(again, names.get(i))));
			}
		}
	}

	@Test
	public void testDirectoriesRenameAndDelete() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		int free = image.getBlocksFree();
		var dir = image.makedir("Sub Dir", 0, null);
		image.setCurrentPartition(dir);
		// More entries than fit in the cluster of the directory
		for (int i = 0; i < 40; i++) {
			save(image, "file number " + i + ".txt", random(100 + i));
		}
		var inner = image.makedir("INNER", 0, null);
		image.setCurrentPartition(inner);
		save(image, "DEEP.BIN", random(5000));
		image.setCurrentPartition(image.getParent() instanceof AdfFile ? ((AdfFile) image.getParent()).getParent() : null);
		Assert.assertEquals(41, image.getFilesUsedCount());
		Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());

		image.renameFile(row(image, "file number 3.txt"), "RENAMED.TXT", FileType.FILE);
		Assert.assertArrayEquals(random(103), image.getFileData(row(image, "RENAMED.TXT")));
		Assert.assertFalse(names(image).contains("file number 3.txt"));

		var innerNow = image.getCbmFile(row(image, "INNER"));
		Assert.assertThrows("not empty", CbmException.class, () -> image.deleteFile(innerNow));
		image.setCurrentPartition(innerNow);
		image.deleteFile(image.getCbmFile(0));
		image.setCurrentPartition(((AdfFile) image.getParent()).getParent());
		image.deleteFile(image.getCbmFile(row(image, "INNER")));
		for (var name : new ArrayList<>(names(image))) {
			image.deleteFile(image.getCbmFile(row(image, name)));
		}
		image.setCurrentPartition(null);
		image.deleteFile(image.getCbmFile(row(image, "Sub Dir")));
		Assert.assertEquals("all clusters are free again", free, image.getBlocksFree());
		Assert.assertEquals(0, image.getFilesUsedCount());
		Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());
	}

	/** Like an overwrite: the new file is saved, the old one deleted, and the new one then has the plain short name. */
	@Test
	public void testOverwriteKeepsShortName() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		save(image, "GAME.EXE", random(1000));
		var old = image.findFile("game.exe");
		save(image, "GAME.EXE", random(2000));
		Assert.assertTrue("both while saving", hasShortName(image, "GAME~1  EXE"));
		image.deleteFile(old);
		Assert.assertEquals(List.of("GAME.EXE"), names(image));
		Assert.assertArrayEquals(random(2000), image.getFileData(0));
		Assert.assertTrue(hasShortName(image, "GAME    EXE"));
		Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testFullDiskLeavesImageUnchanged() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		save(image, "A.BIN", random(1000));
		var before = image.getImageData().clone();
		Assert.assertFalse(image.saveFile(named(new File("HUGE.BIN")), false, new byte[800_000]));
		Assert.assertArrayEquals(before, image.getImageData());
		Assert.assertEquals(List.of("A.BIN"), names(image));
	}

	@Test
	public void testRootDirectoryFull() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		int saved = 0;
		while (image.saveFile(named(new File("F" + saved + ".TXT")), false, new byte[1])) {
			saved++;
		}
		Assert.assertEquals("112 entries, one for the label", 111, saved);
		Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testDiskLabel() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		Assert.assertTrue(image.renameImage("new label", ""));
		Assert.assertEquals("NEW LABEL", image.getBam().getDiskName());
	}

	@Test
	public void testFatNames() {
		Assert.assertEquals("a_b_c", FAT12.toFatName("a/b*c"));
		Assert.assertEquals("name", FAT12.toFatName("  name. "));
		Assert.assertEquals("", FAT12.toFatName("..."));
		Assert.assertEquals(255, FAT12.toFatName("x".repeat(400)).length());
	}

	@Test
	public void testApiAddRenameRemove() throws Exception {
		var file = File.createTempFile("api", ".img");
		Assert.assertTrue(file.delete());
		file.deleteOnExit();
		Droid64Api.create(DiskImageType.FAT12_720K, file.getPath());
		var name = file.getName();
		var added = Droid64Api.addBytes(name, java.nio.file.Files.readAllBytes(file.toPath()), null, "My Program.exe", random(4000),
				new Droid64Api.AddOptions().overwrite(false));
		Assert.assertEquals(List.of("My Program.exe"), names(open(added)));
		var again = Droid64Api.addBytes(name, added, null, "MY PROGRAM.EXE", random(5000), new Droid64Api.AddOptions().overwrite(true));
		Assert.assertEquals(1, open(again).getFilesUsedCount());
		var renamed = Droid64Api.rename(name, again, null, open(again).getCbmFile(0).getName(), "new name.bin");
		Assert.assertEquals(List.of("new name.bin"), names(open(renamed)));
		var removed = Droid64Api.remove(name, renamed, null, "new name.bin");
		Assert.assertEquals(0, open(removed).getFilesUsedCount());
	}

	/** Without a valid boot sector, the sector after it must start like a FAT, or it is another kind of disk. */
	@Test
	public void testOtherFileSystemIsNotFat() {
		var data = new byte[FAT12.SIZE_1440K];
		var e = Assert.assertThrows(CbmException.class, () -> new FAT12(DiskImageType.FAT12_1440K, data, new StringOutputStream()));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("Not a FAT12"));
		// As it comes from an archive or an FTP server, with the reason
		var fromArchive = Assert.assertThrows(CbmException.class, () -> DiskImage.getDiskImage(new File("other.img"), data, new StringOutputStream()));
		Assert.assertTrue(fromArchive.getMessage(), fromArchive.getMessage().contains("Not a FAT12"));
	}

	/** A file which isn't the size of a floppy is refused without being read. */
	@Test
	public void testOtherSizeOfFile() throws Exception {
		var file = File.createTempFile("large", ".img");
		file.deleteOnExit();
		java.nio.file.Files.write(file.toPath(), new byte[2_000_000]);
		Assert.assertThrows("not a disk image", CbmException.class, () -> DiskImage.getDiskImage(file, new StringOutputStream()));
		var image = DiskImageType.FAT12_1440K.getInstance(new StringOutputStream());
		var e = Assert.assertThrows(CbmException.class, () -> image.readImage(file));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("720 kB"));
	}

	/** A name which only differs from a short name by its case has that short name, without a number, for DOS. */
	@Test
	public void testLowerCaseNameHasPlainShortName() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		save(image, "config.sys", random(10));
		save(image, "Autoexec.Bat", random(20));
		Assert.assertTrue(hasShortName(image, "CONFIG  SYS"));
		Assert.assertTrue(hasShortName(image, "AUTOEXECBAT"));
		Assert.assertEquals(List.of("config.sys", "Autoexec.Bat"), names(image));
		var old = image.findFile("config.sys");
		save(image, "config.sys", random(30));
		image.deleteFile(old);
		Assert.assertEquals("the name is kept, with its long name valid", List.of("Autoexec.Bat", "config.sys"), names(image));
		Assert.assertTrue(hasShortName(image, "CONFIG  SYS"));
		Assert.assertEquals(30, image.getFileData(row(image, "config.sys")).length);
	}

	@Test
	public void testValidationCountsAreKept() throws Exception {
		var data = bytes(720);
		var image = open(data);
		image.validate(new ArrayList<>());
		Assert.assertEquals(Integer.valueOf(0), image.getErrors());
		setFat(data, image.getCbmFile(row(image, "BIG.BIN")).getTrack(), 0xf00);
		int errors = image.validate(new ArrayList<>());
		Assert.assertTrue(errors > 0);
		Assert.assertEquals(Integer.valueOf(errors), image.getErrors());
	}

	@Test
	public void testBlocksAreSectors() throws Exception {
		var image = open(bytes(1440));
		var boot = image.getBlock(1, 0);
		Assert.assertEquals(512, boot.length);
		Assert.assertEquals(0x55, boot[510] & 0xff);
	}

	@Test
	public void testNamesDoNotDependOnTheLocale() throws Exception {
		var locale = java.util.Locale.getDefault();
		java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
		try {
			var image = blank(DiskImageType.FAT12_720K);
			save(image, "file.txt", random(10));
			Assert.assertTrue(hasShortName(image, "FILE    TXT"));
		} finally {
			java.util.Locale.setDefault(locale);
		}
	}

	@Test
	public void testFileDoesNotReplaceDirectory() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		image.makedir("GAMES", 0, null);
		var before = image.getImageData().clone();
		Assert.assertFalse(image.saveFile(named(new File("games")), false, new byte[10]));
		Assert.assertArrayEquals(before, image.getImageData());
	}

	/** The case of the name of the new file is kept when it replaces one in upper case, and the other way round. */
	@Test
	public void testOverwriteWithOtherCase() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		save(image, "GAME.EXE", random(1000));
		var old = image.findFile("GAME.EXE");
		save(image, "Game.exe", random(2000));
		image.deleteFile(old);
		Assert.assertEquals(List.of("Game.exe"), names(image));
		var mixed = image.findFile("Game.exe");
		save(image, "GAME.EXE", random(3000));
		var survivor = image.getCbmFile(row(image, "GAME.EXE"));
		image.deleteFile(mixed);
		Assert.assertEquals(List.of("GAME.EXE"), names(image));
		Assert.assertEquals(3000, image.getFileData(0).length);
		Assert.assertNotNull(survivor);
		Assert.assertTrue(hasShortName(image, "GAME    EXE"));
		Assert.assertEquals(0, image.validate(new ArrayList<>()).intValue());
	}

	@Test
	public void testHugeSizeInDirectoryEntry() throws Exception {
		var data = bytes(720);
		var image = open(data);
		int row = row(image, "BIG.BIN");
		int entry = image.getCbmFile(row).getDirSector() * 32;
		java.util.Arrays.fill(data, entry + 28, entry + 32, (byte) 0xff);
		image.readBAM();
		image.readDirectory();
		Assert.assertThrows(CbmException.class, () -> image.getFileData(row));
	}

	@Test
	public void testDirectoryWithoutClusters() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		var dir = image.makedir("BROKEN", 0, null);
		int entry = dir.getDirSector() * 32;
		image.getImageData()[entry + 26] = 0;
		image.getImageData()[entry + 27] = 0;
		image.readBAM();
		image.readDirectory();
		image.setCurrentPartition(image.findFile("BROKEN"));
		Assert.assertFalse("fails without an exception", image.saveFile(named(new File("A.TXT")), false, new byte[5]));
	}

	/** A delete frees the clusters of a file up to where its chain is damaged. */
	@Test
	public void testDeleteFreesDamagedChain() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		int free = image.getBlocksFree();
		save(image, "DAMAGED.BIN", random(5000));
		int first = image.getCbmFile(0).getTrack();
		setFat(image.getImageData(), first + 3, 0xf00);
		image.deleteFile(image.getCbmFile(0));
		Assert.assertEquals("all but those after the damage", free - 5000 / 512 - 1 + 4, image.getBlocksFree());

		var looping = blank(DiskImageType.FAT12_1440K);
		save(looping, "LOOP.BIN", random(5000));
		int start = looping.getCbmFile(0).getTrack();
		setFat(looping.getImageData(), start + 3, start);
		looping.deleteFile(looping.getCbmFile(0));
		Assert.assertEquals(0, looping.getFilesUsedCount());
	}

	/** A directory isn't a disk, so the whole disk is what a program gets. */
	@Test
	public void testSaveOpenDirectoryAsImage() throws Exception {
		var image = open(bytes(1440));
		image.setCurrentPartition(image.getCbmFile(row(image, "GAMES")));
		var file = File.createTempFile("whole", ".img");
		file.deleteOnExit();
		image.savePartitionAsImage(file);
		Assert.assertArrayEquals(bytes(1440), java.nio.file.Files.readAllBytes(file.toPath()));
	}

	@Test
	public void testUncompressLimit() throws Exception {
		var bytes = new java.io.ByteArrayOutputStream();
		try (var gz = new java.util.zip.GZIPOutputStream(bytes)) {
			gz.write(new byte[1000]);
		}
		Assert.assertEquals(1000, DiskImage.uncompress(bytes.toByteArray(), "x", 1000).length);
		Assert.assertThrows(CbmException.class, () -> DiskImage.uncompress(bytes.toByteArray(), "x", 999));
	}

	/** A 720 kB file system in an image of 1.44 MB has its parts elsewhere than the size has them, so it isn't read. */
	@Test
	public void testFileSystemOfOtherSize() throws Exception {
		var small = blank(DiskImageType.FAT12_720K).getImageData();
		var data = java.util.Arrays.copyOf(small, FAT12.SIZE_1440K);
		var e = Assert.assertThrows(CbmException.class, () -> new FAT12(DiskImageType.FAT12_1440K, data, new StringOutputStream()));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("1440 sectors"));
	}

	/** A delete which went well is not reported as failed when the short name of the other file can't be restored. */
	@Test
	public void testDeleteSucceedsWhenRestoreFails() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		var dir = image.makedir("DIR", 0, null);
		image.setCurrentPartition(dir);
		save(image, "X.BIN", random(100));
		var old = image.findFile("X.BIN");
		save(image, "X.BIN", random(200));
		// The old file's chain goes on into the cluster of the directory, which the delete then frees
		setFat(image.getImageData(), old.getTrack(), dir.getTrack());
		image.deleteFile(old);
	}

	/** Device names of DOS get a number in their short name, as DOS can't open files with them. */
	@Test
	public void testDeviceNames() throws Exception {
		var image = blank(DiskImageType.FAT12_720K);
		save(image, "con.prg", random(10));
		save(image, "AUX", random(10));
		Assert.assertFalse(hasShortName(image, "CON     PRG"));
		Assert.assertTrue(hasShortName(image, "CON~1   PRG"));
		Assert.assertTrue(hasShortName(image, "AUX~1      "));
		Assert.assertEquals(List.of("con.prg", "AUX"), names(image));
	}

	/** In the database, files of MS-DOS disks have their size in bytes, as in the directory table. */
	@Test
	public void testDatabaseSizeInBytes() throws Exception {
		var image = open(bytes(720));
		var file = image.getCbmFile(row(image, "README.TXT"));
		Assert.assertEquals(14, new droid64.db.DiskFile(image, file, 0).getSize());
	}

	/** Names like .img are also used for other disks, so only files of the size of a floppy are disk images. */
	@Test
	public void testImgFilesOfOtherSizes() throws Exception {
		var large = File.createTempFile("large", ".img");
		large.deleteOnExit();
		java.nio.file.Files.write(large.toPath(), new byte[2_000_000]);
		Assert.assertFalse(droid64.gui.Setting.isImageFileName(large));
		var floppy = File.createTempFile("floppy", ".img");
		floppy.deleteOnExit();
		java.nio.file.Files.write(floppy.toPath(), new byte[FAT12.SIZE_720K]);
		Assert.assertTrue(droid64.gui.Setting.isImageFileName(floppy));
		Assert.assertTrue("in an archive", droid64.gui.Setting.isImageFileName(new File("not/on/disk.img")));
	}

	/** Amiga and MS-DOS disks have no GEOS or REL files, so only the data of one is copied to them. */
	@Test
	public void testGeosAndRelFilesCopiedToAmigaAndMsdos() throws Exception {
		var console = new StringOutputStream();
		var d64File = File.createTempFile("geos", ".d64");
		d64File.deleteOnExit();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(d64File, "GEOS", "01"));
		var d64 = DiskImage.getDiskImage(d64File, console);
		d64.readBAM();
		d64.readDirectory();
		var data = random(600);
		Assert.assertTrue(d64.saveGeosFile(CvtTest.geosEntry("SEQFILE", 0, 4), data, new DiskImage.GeosParts(CvtTest.infoBlock(2), null, null)));
		d64.readDirectory();
		var adfFile = File.createTempFile("target", ".adf");
		Assert.assertTrue(adfFile.delete());
		adfFile.deleteOnExit();
		Assert.assertTrue(DiskImageType.ADF.getInstance(console).saveNewImage(adfFile, "Target", "DOS1"));
		var adf = DiskImage.getDiskImage(adfFile, console);
		adf.readBAM();
		adf.readDirectory();
		var source = d64.getCbmFile(0);
		Assert.assertTrue("to an Amiga disk", adf.saveCopy(d64, source, new CbmFile(source), d64.getFileData(0)));
		var fat = blank(DiskImageType.FAT12_720K);
		Assert.assertTrue("to an MS-DOS disk", fat.saveCopy(d64, source, new CbmFile(source), d64.getFileData(0)));
		Assert.assertArrayEquals(data, fat.getFileData(0));
	}

	/** The blocks of Amiga disks are 512 bytes, like those of MS-DOS disks. */
	@Test
	public void testAmigaBlockSize() throws Exception {
		var console = new StringOutputStream();
		var adfFile = File.createTempFile("blocks", ".adf");
		Assert.assertTrue(adfFile.delete());
		adfFile.deleteOnExit();
		Assert.assertTrue(DiskImageType.ADF.getInstance(console).saveNewImage(adfFile, "Blocks", "DOS1"));
		var adf = DiskImage.getDiskImage(adfFile, console);
		Assert.assertEquals(512, adf.getBlock(1, 0).length);
	}

	/** A REL file from the file system is only data on an Amiga disk. */
	@Test
	public void testRelFileToAmigaDisk() throws Exception {
		var adfFile = File.createTempFile("rel", ".adf");
		Assert.assertTrue(adfFile.delete());
		adfFile.deleteOnExit();
		Droid64Api.create(DiskImageType.ADF, adfFile.getPath());
		Droid64Api.addBytes(adfFile.getPath(), "data.rel", random(500));
		var adf = DiskImage.getDiskImage(adfFile, new StringOutputStream());
		adf.readBAM();
		adf.readDirectory();
		Assert.assertArrayEquals(random(500), adf.getFileData(0));
	}

	/** Files in archives and other images have a known size, which tells an MS-DOS floppy from another .img. */
	@Test
	public void testImgSizeOfEntries() {
		Assert.assertFalse("a hard disk", droid64.gui.Setting.isImageFileName("pi.img", 20_000_000));
		Assert.assertTrue(droid64.gui.Setting.isImageFileName("dos.img", FAT12.SIZE_720K));
		Assert.assertTrue("size not known", droid64.gui.Setting.isImageFileName("dos.img", droid64.gui.Setting.UNKNOWN_SIZE));
		Assert.assertTrue("compressed", droid64.gui.Setting.isImageFileName("dos.img.gz", 5000));
	}

	/** A chain which ends before the size of its file is a chain which is too short, not a block outside the disk. */
	@Test
	public void testChainTooShort() throws Exception {
		var image = blank(DiskImageType.FAT12_1440K);
		save(image, "TEN.BIN", random(10_000));
		setFat(image.getImageData(), image.getCbmFile(0).getTrack() + 1, 0xfff);
		Assert.assertEquals(1, image.validate(new ArrayList<>()).intValue());
		Assert.assertEquals(ValidationError.Error.ERROR_FILE_CHAIN_TOO_SHORT, image.getValidationErrorList().get(0).getError());
	}

	private static File gzip(String name, byte[] data) throws Exception {
		var file = File.createTempFile(name, ".img.gz");
		file.deleteOnExit();
		try (var gz = new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(file))) {
			gz.write(data);
		}
		return file;
	}

	/** A compressed .img is a floppy only when its uncompressed size, at the end of the file, is that of one. */
	@Test
	public void testCompressedImgOfOtherSize() throws Exception {
		var large = gzip("linux", new byte[3_000_000]);
		Assert.assertFalse(droid64.gui.Setting.isImageFileName(large));
		var image = DiskImageType.FAT12_720K.getInstance(new StringOutputStream());
		var e = Assert.assertThrows(CbmException.class, () -> image.readImage(large));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("720 kB"));
		var floppy = gzip("floppy", bytes(1440));
		Assert.assertEquals(DiskImageType.FAT12_1440K, droid64.gui.Setting.getDiskImageType(floppy));
		var read = DiskImage.getDiskImage(floppy, new StringOutputStream());
		read.readBAM();
		read.readDirectory();
		Assert.assertTrue(read.isCompressed());
		Assert.assertEquals(5, read.getFilesUsedCount());
	}

	@Test
	public void testTypeBySize() {
		Assert.assertEquals(DiskImageType.FAT12_1440K, droid64.gui.Setting.getDiskImageType("x.img", FAT12.SIZE_1440K));
		Assert.assertEquals(DiskImageType.FAT12_720K, droid64.gui.Setting.getDiskImageType("x.img", FAT12.SIZE_720K));
	}

	/** A boot sector which leaves the number of sectors 0 has that of the image. */
	@Test
	public void testBootSectorWithoutSectorCount() throws Exception {
		var data = bytes(720);
		data[19] = 0;
		data[20] = 0;
		var image = open(data);
		Assert.assertEquals(BIG_MD5, md5(image.getFileData(row(image, "BIG.BIN"))));
	}

	/** A file named like an image on a Commodore disk has its size, so it isn't taken for an MS-DOS floppy. */
	@Test
	public void testImgNamedFileOnCommodoreDisk() throws Exception {
		var file = File.createTempFile("names", ".d64");
		Assert.assertTrue(file.delete());
		file.deleteOnExit();
		Droid64Api.create(DiskImageType.D64, file.getPath());
		Droid64Api.addBytes(file.getPath(), "game.img", random(700));
		var entry = Droid64Api.getListing(file.getPath(), null, false).getFiles().get(0);
		Assert.assertFalse(entry.getName(), entry.isContainer());
	}

	/** An FTP server which gives no size: the size isn't known, and the entry may be an MS-DOS floppy. */
	@Test
	public void testFtpEntryWithoutSize() {
		var entry = new DirEntry("disk.img", 2, false, -1, null);
		Assert.assertTrue(entry.isImageFile());
		Assert.assertEquals(0, entry.getBlocks());
	}

	/** Only the check of the password is a wrong password, not a damaged file, whose CRC is wrong. */
	@Test
	public void testPasswordFailures() {
		Assert.assertTrue(Utility.isPasswordFailure(new CbmException("x", new com.github.junrar.exception.WrongPasswordException())));
		Assert.assertFalse(Utility.isPasswordFailure(new CbmException("x", new com.github.junrar.exception.CrcErrorException())));
	}
}
