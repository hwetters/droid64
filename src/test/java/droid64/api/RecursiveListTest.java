package droid64.api;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.CbmFile;
import droid64.d64.D81;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FileType;
import droid64.gui.StringOutputStream;

/** Recursive listings, and comparisons of images with everything in them. */
public class RecursiveListTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	/** A disk image of the type with programs of the names, each with the name as its data. */
	private File image(String name, DiskImageType type, String... files) throws Exception {
		var file = new File(tmp.getRoot(), name);
		Droid64Api.create(type, file.getPath());
		for (var f : files) {
			Droid64Api.addBytes(file.getPath(), f + ".prg", (f + " data").getBytes());
		}
		return file;
	}

	private static String names(List<ListEntry> entries) {
		return entries.stream().map(ListEntry::getName).collect(Collectors.joining(","));
	}

	/**
	 * A recursive listing has the entries of each container: folders in archives, disk images in them, with their
	 * type, and every file with its checksum. Without recursive, containers have no entries.
	 */
	@Test
	public void testRecursiveListing() throws Exception {
		var d64 = image("inner.d64", DiskImageType.D64, "ONE", "TWO");
		var zip = new File(tmp.getRoot(), "pack.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("disks/inner.d64"));
			out.write(Files.readAllBytes(d64.toPath()));
			out.putNextEntry(new ZipEntry("readme.txt"));
			out.write("hi".getBytes());
		}
		var flat = Droid64Api.getListing(zip.getPath(), null, false);
		Assert.assertNull("not recursive", flat.getFiles().get(0).getFiles());

		var listing = Droid64Api.getListing(zip.getPath(), null, true);
		var disks = listing.getFiles().get(0);
		Assert.assertEquals("disks", disks.getName());
		Assert.assertEquals("a folder in the zip", "DIR", disks.getContentType());
		var inner = disks.getFiles().get(0);
		Assert.assertEquals("inner.d64", inner.getName());
		Assert.assertEquals("an image in the folder", "D64", inner.getContentType());
		Assert.assertEquals("ONE,TWO", names(inner.getFiles()));
		Assert.assertFalse("with checksums", inner.getFiles().get(0).getMd5sum().isEmpty());
		var json = Droid64Api.list(zip.getPath(), null, true);
		Assert.assertTrue(json, json.contains("\"contenttype\":\"D64\",\"files\":[{\"name\":\"ONE\""));
		// From a path in it
		Assert.assertEquals("ONE,TWO", names(Droid64Api.getListing(zip.getPath() + "/disks", null, true).getFiles().get(0).getFiles()));
	}

	/**
	 * Partitions of a D81 image and of an Amiga hard disk are listed with their files, and the image is back in its
	 * root after each, so the entries after them are listed too.
	 */
	@Test
	public void testPartitions() throws Exception {
		var file = new File(tmp.getRoot(), "parts.d81");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "PARTS", "01"));
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		var games = d81.makedir("GAMES", 120, "02");
		Assert.assertTrue(d81.save());
		d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		d81.readPartition(games.getTrack(), 0, games.getSizeInBlocks());
		var inside = new CbmFile();
		inside.setName("INSIDE");
		inside.setNameAsBytes("INSIDE".getBytes());
		inside.setFileType(FileType.PRG);
		Assert.assertTrue(d81.saveFile(inside, false, new byte[] { 1, 8, 0x60 }));
		Assert.assertTrue(d81.save());
		Droid64Api.addBytes(file.getPath(), "zlast.prg", new byte[] { 1, 8 });

		var listing = Droid64Api.getListing(file.getPath(), null, true);
		Assert.assertEquals("the root, after the partition", "GAMES,ZLAST", names(listing.getFiles()));
		Assert.assertEquals("INSIDE", names(listing.getFiles().get(0).getFiles()));
		Assert.assertEquals("a partition is a directory of the image", "DIR", listing.getFiles().get(0).getContentType());

		var hdf = new File(tmp.getRoot(), "disk.hdf");
		var rdb = droid64.d64.RdbTest.createRdbImage();
		Files.write(hdf.toPath(), rdb);
		Droid64Api.addBytes(hdf.getPath() + "/DH1", "Note.txt", "hello".getBytes());
		var hd = Droid64Api.getListing(hdf.getPath(), null, true);
		Assert.assertEquals("DH0,DH1", names(hd.getFiles()));
		Assert.assertEquals("DH0 is empty", "", names(hd.getFiles().get(0).getFiles()));
		Assert.assertEquals("Note.txt", names(hd.getFiles().get(1).getFiles()));
		Assert.assertEquals("DIR", hd.getFiles().get(1).getContentType());

		// The same directories in an ADF image and in a partition of a hard disk don't differ
		var disk = DiskImage.getDiskImage(hdf, new StringOutputStream());
		disk.readBAM();
		disk.readDirectory();
		disk.setCurrentPartition(disk.getCbmFile(1));
		disk.makedir("Docs", 0, null);
		Assert.assertTrue(disk.save());
		Droid64Api.addBytes(hdf.getPath() + "/DH1/Docs", "Read.me", "hi".getBytes());
		var adf = new File(tmp.getRoot(), "dh1.adf");
		Files.write(adf.toPath(), Droid64Api.getBytes(hdf.getPath(), "DH1", null, "adf"));
		Droid64Api.addBytes(hdf.getPath() + "/DH1", "Projects", new byte[0]);
		var comparison = new Comparison(Droid64Api.getListing(adf.getPath(), null, true), Droid64Api.getListing(hdf.getPath() + "/DH1", null, true));
		Assert.assertFalse("an ADF image and a hard disk", comparison.isSameType());
		Assert.assertEquals(List.of("Projects"), comparison.getOnlyRight());
		Assert.assertTrue("Docs is a directory in both", comparison.getDifferent().isEmpty());
		Assert.assertTrue(comparison.toJson(), comparison.getOnlyLeft().isEmpty());
		Assert.assertEquals("RDSK", hd.getType());
	}

	/**
	 * A container which can't be listed, like a RAR archive with encrypted headers without the password, has an
	 * error, and the rest is still listed.
	 */
	@Test
	public void testUnreadableContainer() throws Exception {
		var zip = new File(tmp.getRoot(), "bad.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("broken.rar"));
			out.write(Files.readAllBytes(new File("src/test/resources/droid64/d64/rar5-headers.rar").toPath()));
			out.putNextEntry(new ZipEntry("ok.txt"));
			out.write("ok".getBytes());
		}
		var listing = Droid64Api.getListing(zip.getPath(), null, true);
		var broken = listing.getFiles().get(0);
		Assert.assertNotNull("an error", broken.getError());
		Assert.assertNull("no entries", broken.getFiles());
		Assert.assertEquals("ok.txt", listing.getFiles().get(1).getName());
	}

	/**
	 * Two images are compared: the files only in one of them, and the files in both which differ. Identical images
	 * have no differences.
	 */
	@Test
	public void testCompare() throws Exception {
		var a = image("a.d64", DiskImageType.D64, "SAME", "CHANGED", "ONLYA");
		var b = image("b.d64", DiskImageType.D64, "SAME", "ONLYB");
		Droid64Api.addBytes(b.getPath(), "changed.prg", "other data".getBytes());
		var same = image("same.d64", DiskImageType.D64, "SAME", "CHANGED", "ONLYA");

		var comparison = new Comparison(Droid64Api.getListing(a.getPath(), null, true), Droid64Api.getListing(b.getPath(), null, true));
		Assert.assertTrue(comparison.isSameType());
		Assert.assertFalse(comparison.isIdentical());
		Assert.assertEquals(List.of("ONLYA"), comparison.getOnlyLeft());
		Assert.assertEquals(List.of("ONLYB"), comparison.getOnlyRight());
		Assert.assertEquals(List.of("CHANGED"), comparison.getDifferent());
		var json = Droid64Api.compare(a.getPath(), b.getPath(), null);
		Assert.assertTrue(json, json.contains("\"different\":[{\"path\":\"CHANGED\",\"reasons\":[\"md5sum\"]"));
		Assert.assertTrue(json, json.startsWith("{\"left\":{\"name\":\"a.d64\""));

		Assert.assertTrue("the same files", new Comparison(Droid64Api.getListing(a.getPath(), null, true),
				Droid64Api.getListing(same.getPath(), null, true)).isIdentical());
	}

	/**
	 * Images of different types differ, also with the same files. A file of another type differs, and so do disk
	 * images in archives of other types.
	 */
	@Test
	public void testCompareTypes() throws Exception {
		var d64 = image("x.d64", DiskImageType.D64, "GAME");
		var d71 = image("x.d71", DiskImageType.D71, "GAME");
		var types = new Comparison(Droid64Api.getListing(d64.getPath(), null, true), Droid64Api.getListing(d71.getPath(), null, true));
		Assert.assertFalse("different types", types.isSameType());
		Assert.assertFalse(types.isIdentical());
		Assert.assertTrue("but the same files", types.getDifferent().isEmpty() && types.getOnlyLeft().isEmpty());
		Assert.assertTrue(types.toJson().contains("\"sametype\":false"));

		var seq = image("seq.d64", DiskImageType.D64);
		Droid64Api.addBytes(seq.getPath(), "game.seq", "GAME data".getBytes());
		var fileType = new Comparison(Droid64Api.getListing(d64.getPath(), null, true), Droid64Api.getListing(seq.getPath(), null, true));
		Assert.assertEquals(List.of("GAME"), fileType.getDifferent());
		Assert.assertTrue(fileType.toJson(), fileType.toJson().contains("\"reasons\":[\"type\"]"));

		// Zip archives with an image of the same name and files, but of another type
		var zip1 = zipOf("one.zip", "disk.img", d64);
		var zip2 = zipOf("two.zip", "disk.img", d71);
		Assert.assertNotEquals(zip1.getName(), 0, zip1.length());
		var nested = new Comparison(Droid64Api.getListing(zip1.getPath(), null, true), Droid64Api.getListing(zip2.getPath(), null, true));
		Assert.assertTrue("both zip", nested.isSameType());
		Assert.assertEquals("the image differs", List.of("disk.img"), nested.getDifferent());
	}

	/**
	 * Two entries which aren't both containers are compared with each other, also with other names: by their types,
	 * sizes and checksums. Two containers are compared with everything in them.
	 */
	@Test
	public void testCompareEntries() throws Exception {
		var a = image("e1.d64", DiskImageType.D64, "GAME", "OTHER");
		var b = image("e2.d64", DiskImageType.D64, "GAME");
		Droid64Api.addBytes(b.getPath(), "copy.prg", "GAME data".getBytes());
		Droid64Api.addBytes(b.getPath(), "notes.seq", "GAME data".getBytes());

		var same = Droid64Api.compareEntries(a.getPath(), "GAME", b.getPath(), "COPY", null);
		Assert.assertTrue("the same content with another name", same.isIdentical());
		Assert.assertEquals("GAME", same.getLeft().getLabel());
		Assert.assertEquals("COPY", same.getRight().getLabel());

		var content = Droid64Api.compareEntries(a.getPath(), "GAME", a.getPath(), "OTHER", null);
		Assert.assertEquals(List.of(""), content.getDifferent());
		Assert.assertEquals(List.of("md5sum"), content.getReasons(""));
		Assert.assertNotNull(content.getLeftEntry(""));

		var type = Droid64Api.compareEntries(a.getPath(), "GAME", b.getPath(), "NOTES", null);
		Assert.assertFalse("PRG and SEQ", type.isSameType());
		Assert.assertEquals(List.of("type"), type.getReasons(""));

		// An image in a folder, and a file
		var folder = a.getParentFile().getPath();
		var mixed = Droid64Api.compareEntries(folder, "e1.d64", b.getPath(), "GAME", null);
		Assert.assertTrue(mixed.getReasons("").contains("container"));
		var images = Droid64Api.compareEntries(folder, "e1.d64", folder, "e2.d64", null);
		Assert.assertEquals(List.of("OTHER"), images.getOnlyLeft());
		Assert.assertEquals(List.of("COPY", "NOTES"), images.getOnlyRight());
		Assert.assertThrows(java.io.FileNotFoundException.class, () -> Droid64Api.compareEntries(folder, "missing.d64", folder, "e2.d64", null));
	}

	/** Duplicate names, which Commodore disks can have, are told apart by their order. */
	@Test
	public void testDuplicateNames() throws Exception {
		var a = image("dup1.d64", DiskImageType.D64, "TWICE");
		var image = DiskImage.getDiskImage(a, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		var copy = new CbmFile();
		copy.setName("TWICE");
		copy.setNameAsBytes("TWICE".getBytes());
		copy.setFileType(FileType.PRG);
		Assert.assertTrue(image.saveFile(copy, false, "second".getBytes()));
		Assert.assertTrue(image.save());
		var b = image("dup2.d64", DiskImageType.D64, "TWICE");
		var comparison = new Comparison(Droid64Api.getListing(a.getPath(), null, true), Droid64Api.getListing(b.getPath(), null, true));
		Assert.assertEquals(List.of("TWICE#2"), comparison.getOnlyLeft());
		Assert.assertTrue(comparison.getDifferent().isEmpty());
	}

	private File zipOf(String name, String entry, File content) throws Exception {
		var zip = new File(tmp.getRoot(), name);
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry(entry));
			out.write(Files.readAllBytes(content.toPath()));
		}
		return zip;
	}

	/** Entries of type CBM which aren't partitions are no containers, or a recursive listing would list the root again. */
	@Test(timeout = 60_000)
	public void testCbmEntriesWhichAreNotPartitions() throws Exception {
		var console = new StringOutputStream();
		var file = new File(tmp.getRoot(), "small.d81");
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "SMALL", "01"));
		var d81 = (D81) DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		Assert.assertNotNull(d81.makedir("ONE", 40 * 3, "01"));
		Assert.assertNotNull(d81.makedir("TWO", 40 * 3, "01"));
		// Two tracks are too small for a partition. The size is in the first two directory entries, in block 40/3.
		int dir = 39 * 40 * 256 + 3 * 256;
		d81.getImageData()[dir + 0x1e] = 80;
		d81.getImageData()[dir + 0x20 + 0x1e] = 80;
		Assert.assertTrue(d81.save());
		var files = Droid64Api.getListing(file.getPath(), null, true).getFiles();
		Assert.assertEquals("ONE,TWO", names(files));
		for (var entry : files) {
			Assert.assertFalse(entry.getName(), entry.isContainer());
		}
		Assert.assertThrows(java.io.IOException.class, () -> Droid64Api.getListing(file.getPath() + "/ONE", null, false));
	}


	/** A .img in a zip which isn't the size of a floppy is a file, not a disk image which fails to open. */
	@Test
	public void testLargeImgInZip() throws Exception {
		var zip = new File(tmp.getRoot(), "hd.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("pi.img"));
			out.write(new byte[2_000_000]);
		}
		var entry = Droid64Api.getListing(zip.getPath(), null, true).getFiles().get(0);
		Assert.assertEquals("pi.img", entry.getName());
		Assert.assertFalse(entry.isContainer());
		Assert.assertNull(entry.getError());
	}
}
