package droid64.api;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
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
import droid64.gui.Setting;
import droid64.gui.StringOutputStream;

public class Droid64ApiTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	@Test
	public void testListThroughZipIntoDiskImage() throws Exception {
		var zip = createZip();
		var base = zip.getPath();
		Assert.assertEquals("zip",
				"{\"name\":\"test.zip\",\"path\":\"\",\"label\":\"test.zip\",\"type\":\"ZIP\",\"size\":" + zip.length() + ",\"diskid\":\"\",\"capabilities\":{\"support\":\"readonly\",\"add\":false,\"rename\":false,\"remove\":false},\"files\":["
				+ "{\"name\":\"games\",\"type\":\"DIR\",\"loadaddress\":\"\",\"container\":true,\"md5sum\":\"\"},"
				+ "{\"name\":\"say \\\"hi\\\".txt\",\"type\":\"FILE\",\"size\":2,\"loadaddress\":\"\",\"container\":false,\"md5sum\":\"49f68a5c8493ec2c0bf489821c21fc3b\"}]}",
				Droid64Api.list(base));
		var d64 = Droid64Api.getBytes(base + "/games", "test.d64", null);
		Assert.assertEquals("folder in zip",
				"{\"name\":\"test.zip\",\"path\":\"games\",\"label\":\"games\",\"type\":\"DIR\",\"diskid\":\"\",\"capabilities\":{\"support\":\"readonly\",\"add\":false,\"rename\":false,\"remove\":false},\"files\":["
				+ "{\"name\":\"test.d64\",\"type\":\"FILE\",\"size\":174848,\"loadaddress\":\"\",\"container\":true,\"md5sum\":\"" + md5(d64) + "\"}]}",
				Droid64Api.list(base + "/games"));
		Assert.assertTrue("image", Droid64Api.list(base + "/games/test.d64").startsWith("{\"name\":\"test.zip\",\"path\":\"games/test.d64\",\"label\":\"TEST\",\"type\":\"D64\",\"size\":174848,\"diskid\":\"01 2A\",\"capabilities\":{\"support\":\"readonly\",\"add\":false,\"rename\":false,\"remove\":false},\"files\":["));
		var image = Droid64Api.listEntries(base + "/games/test.d64", null);
		Assert.assertEquals("files in image", 1, image.size());
		Assert.assertEquals("name", "HELLO", image.get(0).getName());
		Assert.assertEquals("type", "PRG", image.get(0).getType());
		Assert.assertEquals("blocks", Integer.valueOf(1), image.get(0).getBlocks());
		Assert.assertFalse("container", image.get(0).isContainer());
		Assert.assertEquals("md5", "fe3d55ddcd8364979101045a8b97a671", image.get(0).getMd5sum());
	}

	@Test
	public void testLoadAddress() throws Exception {
		var path = new File(tmp.getRoot(), "load.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "basic.prg", new byte[] { 0x01, 0x08, 0x0b, 0x08 });
		Droid64Api.addBytes(path, "code.prg", new byte[] { 0x00, (byte) 0xc0, 0x60 });
		Droid64Api.addBytes(path, "text.seq", new byte[] { 0x01, 0x08, 0x41 });
		Droid64Api.addBytes(path, "short.prg", new byte[] { 0x01 });
		var entries = Droid64Api.listEntries(path, null);
		Assert.assertEquals("basic", Integer.valueOf(0x0801), entries.get(0).getLoadAddress());
		Assert.assertEquals("machine code", Integer.valueOf(0xc000), entries.get(1).getLoadAddress());
		Assert.assertNull("not a program", entries.get(2).getLoadAddress());
		Assert.assertNull("too short", entries.get(3).getLoadAddress());
		Assert.assertTrue("json", Droid64Api.list(path).contains("\"name\":\"CODE\",\"type\":\"PRG\",\"blocks\":1,\"loadaddress\":\"c000\""));
	}

	@Test
	public void testAddWithLoadAddress() throws Exception {
		var path = new File(tmp.getRoot(), "load.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "code.prg", new byte[] { 0x60 }, Droid64Api.parseLoadAddress("$c000"));
		Assert.assertArrayEquals("load address first", new byte[] { 0x00, (byte) 0xc0, 0x60 }, Droid64Api.getBytes(path, "CODE", null));
		Assert.assertEquals("listed", Integer.valueOf(0xc000), Droid64Api.listEntries(path, null).get(0).getLoadAddress());
		var image = Droid64Api.createImage(DiskImageType.T64, "t.t64", null, null);
		image = Droid64Api.addBytes("t.t64", image, null, "code", new byte[] { 0x60, 0x60 }, 0x1000);
		Assert.assertArrayEquals("t64", new byte[] { 0x00, 0x10, 0x60, 0x60 }, Droid64Api.getBytes("t.t64", image, null, "CODE", null));
		try {
			Droid64Api.addBytes(path, "text.seq", new byte[] { 0x41 }, 0x0801);
			Assert.fail("Only program files have a load address");
		} catch (IllegalArgumentException e) {
			Assert.assertEquals("not added", 1, Droid64Api.listEntries(path, null).size());
		}
	}

	@Test
	public void testParseLoadAddress() {
		Assert.assertEquals(Integer.valueOf(0x0801), Droid64Api.parseLoadAddress("0801"));
		Assert.assertEquals(Integer.valueOf(0xc000), Droid64Api.parseLoadAddress("$C000"));
		Assert.assertEquals(Integer.valueOf(0xffff), Droid64Api.parseLoadAddress("0xffff"));
		Assert.assertNull(Droid64Api.parseLoadAddress(" "));
		for (var bad : new String[] { "10000", "g000", "-1", "$" }) {
			try {
				Droid64Api.parseLoadAddress(bad);
				Assert.fail(bad);
			} catch (IllegalArgumentException e) {
				// expected
			}
		}
	}

	@Test
	public void testCreateCpmImages() throws Exception {
		for (var type : new DiskImageType[] { DiskImageType.D64_CPM_C64, DiskImageType.D64_CPM_C128, DiskImageType.D71_CPM, DiskImageType.D81_CPM }) {
			var name = "cpm" + Setting.checkFileNameExtension(type, false, "x").substring(1);
			var listing = Droid64Api.getListing(name, Droid64Api.createImage(type, name, null, null), null, null);
			Assert.assertEquals(type + " type", type.name(), listing.getType());
			Assert.assertEquals(type + " no files", 0, listing.getFiles().size());
			Assert.assertEquals(type + " files can be written", Listing.Capabilities.FULL, listing.getCapabilities());
		}
	}

	/** Files are added to, renamed in and removed from CP/M disks with CP/M names. */
	@Test
	public void testWriteCpmFiles() throws Exception {
		var name = "cpm.d71";
		var image = Droid64Api.createImage(DiskImageType.D71_CPM, name, null, null);
		image = Droid64Api.addBytes(name, image, null, "hello.txt", "Hello".getBytes());
		image = Droid64Api.addBytes(name, image, null, "game.seq", new byte[] { 1, 2, 3 });
		var files = Droid64Api.getListing(name, image, null, null).getFiles();
		Assert.assertEquals("names", "HELLO.TXT,GAME", files.stream().map(ListEntry::getName).collect(java.util.stream.Collectors.joining(",")));
		var data = Droid64Api.getBytes(name, image, null, "HELLO.TXT", null);
		Assert.assertEquals("a whole record", 128, data.length);
		Assert.assertEquals("Hello", new String(data, 0, 5, StandardCharsets.US_ASCII));
		var duplicate = image;
		Assert.assertThrows("the name is taken", FileAlreadyExistsException.class, () -> Droid64Api.addBytes(name, duplicate, null, "hello.txt", new byte[] { 1 }));
		image = Droid64Api.addBytes(name, image, null, "hello.txt", "Bye".getBytes(), null, true);
		Assert.assertEquals("overwritten", "Bye", new String(Droid64Api.getBytes(name, image, null, "HELLO.TXT", null), 0, 3, StandardCharsets.US_ASCII));
		image = Droid64Api.rename(name, image, null, "GAME", "game.seq");
		image = Droid64Api.remove(name, image, null, "HELLO.TXT");
		files = Droid64Api.getListing(name, image, null, null).getFiles();
		Assert.assertEquals("renamed with the extension, and removed", "GAME.SEQ", files.stream().map(ListEntry::getName).collect(java.util.stream.Collectors.joining(",")));
	}

	@Test
	public void testDirectoryEndingWithZeroSector() throws Exception {
		var file = new File(tmp.getRoot(), "end.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		Droid64Api.addBytes(file.getPath(), "a.prg", new byte[] { 1, 8 });
		// The last directory block links to track 0, sector 0 instead of the usual sector 0xff
		var bytes = Files.readAllBytes(file.toPath());
		bytes[0x16601] = 0;
		Files.write(file.toPath(), bytes);
		Assert.assertEquals("files", 1, Droid64Api.listEntries(file.getPath(), null).size());
	}

	@Test
	public void testLoadAddressInT64() throws Exception {
		var path = new File(tmp.getRoot(), "tape.t64").getPath();
		Droid64Api.create(DiskImageType.T64, path);
		Droid64Api.addBytes(path, "code.prg", new byte[] { 0x00, (byte) 0xc0, 0x60, 0x60 });
		Assert.assertEquals("from the directory", Integer.valueOf(0xc000), Droid64Api.listEntries(path, null).get(0).getLoadAddress());
	}

	@Test
	public void testReadLastBlockWithoutByteCount() throws Exception {
		var file = new File(tmp.getRoot(), "zero.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		var data = new byte[300];
		for (var i = 0; i < data.length; i++) {
			data[i] = (byte) i;
		}
		Droid64Api.addBytes(file.getPath(), "two.prg", data);
		// Set the number of bytes used in the last block to 0, which is read as a full block
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		var first = image.getBlock(image.getCbmFile(0).getTrack(), image.getCbmFile(0).getSector());
		var bytes = Files.readAllBytes(file.toPath());
		var lastPos = image.getSectorOffset(first[0], first[1]);
		bytes[lastPos + 1] = 0;
		Files.write(file.toPath(), bytes);
		var read = Droid64Api.getBytes(file.getPath(), "TWO", null);
		Assert.assertEquals("two full blocks", 2 * 254, read.length);
		Assert.assertArrayEquals("data", data, java.util.Arrays.copyOf(read, data.length));
	}

	@Test
	public void testAdfVolumeNameAndDosType() throws Exception {
		// An empty FFS floppy: a boot block, and a root block in the middle with the volume name
		var adf = new byte[901120];
		adf[0] = 'D';
		adf[1] = 'O';
		adf[2] = 'S';
		adf[3] = 1;
		int nameEnd = (adf.length / 1024 + 1) * 512 - 80;
		adf[nameEnd] = 4;
		System.arraycopy("Work".getBytes(), 0, adf, nameEnd + 1, 4);
		var listing = Droid64Api.getListing("ffs.adf", adf, null, null);
		Assert.assertEquals("volume name", "Work", listing.getLabel());
		Assert.assertEquals("file system", "DOS1", listing.getDiskId());
		Assert.assertEquals("type", "ADF", listing.getType());
	}

	@Test
	public void testCapabilities() throws Exception {
		var d64 = new File(tmp.getRoot(), "c.d64").getPath();
		Droid64Api.create(DiskImageType.D64, d64);
		Assert.assertEquals("d64", Listing.Capabilities.FULL, Droid64Api.getListing(d64, null).getCapabilities());
		var t64 = new File(tmp.getRoot(), "c.t64").getPath();
		Droid64Api.create(DiskImageType.T64, t64);
		Assert.assertEquals("t64", Listing.Capabilities.PARTIAL, Droid64Api.getListing(t64, null).getCapabilities());
		var zip = createZip().getPath();
		Assert.assertEquals("archive", Listing.Capabilities.READONLY, Droid64Api.getListing(zip, null).getCapabilities());
		Assert.assertEquals("image in archive", Listing.Capabilities.READONLY, Droid64Api.getListing(zip + "/games/test.d64", null).getCapabilities());
		Assert.assertEquals("directory", Listing.Capabilities.READONLY, Droid64Api.getListing(tmp.getRoot().getPath(), null).getCapabilities());
		Assert.assertTrue("json", Droid64Api.list(t64).contains(",\"capabilities\":{\"support\":\"partial\",\"add\":true,\"rename\":true,\"remove\":false},"));
	}

	@Test
	public void testMd5MatchesData() throws Exception {
		var path = new File(tmp.getRoot(), "md5.d81").getPath();
		Droid64Api.create(DiskImageType.D81, path);
		Droid64Api.addBytes(path, "big.prg", new byte[5000]);
		Droid64Api.addBytes(path, "text.seq", "some text".getBytes());
		for (var entry : Droid64Api.listEntries(path, null)) {
			Assert.assertEquals(entry.getName(), md5(Droid64Api.getBytes(path, entry.getName(), null)), entry.getMd5sum());
		}
	}

	@Test
	public void testNoMd5ForPartitions() throws Exception {
		var file = new File(tmp.getRoot(), "part.d81");
		Droid64Api.create(DiskImageType.D81, file.getPath());
		var d81 = (D81) DiskImage.getDiskImage(file, new StringOutputStream());
		d81.readBAM();
		d81.readDirectory();
		Assert.assertNotNull("partition", d81.makedir("PART1", 0, "01"));
		Assert.assertTrue("save", d81.save());
		Droid64Api.addBytes(file.getPath() + "/PART1", "inner.prg", new byte[] { 1, 8, 0x60 });
		var root = Droid64Api.listEntries(file.getPath(), null);
		Assert.assertEquals("partition", "CBM", root.get(0).getType());
		Assert.assertEquals("partition md5", "", root.get(0).getMd5sum());
		var disk = Droid64Api.getListing(file.getPath(), null);
		Assert.assertEquals("disk name", "PART", disk.getLabel());
		Assert.assertEquals("disk size", Long.valueOf(819200), disk.getSize());
		Assert.assertEquals("disk id", "01 3D", disk.getDiskId());
		var partition = Droid64Api.getListing(file.getPath() + "/PART1", null);
		Assert.assertEquals("partition name", "PART1", partition.getLabel());
		Assert.assertEquals("file name", "part.d81", partition.getName());
		Assert.assertEquals("path", "PART1", partition.getPath());
		Assert.assertEquals("path from data", "PART1", Droid64Api.getListing("part.d81", Files.readAllBytes(file.toPath()), "/PART1//", null).getPath());
		Assert.assertEquals("partition type", "D81", partition.getType());
		Assert.assertEquals("partition size", Long.valueOf(120 * 256), partition.getSize());
		Assert.assertEquals("partition id", "01 3D", partition.getDiskId());
		var inner = Droid64Api.listEntries(file.getPath() + "/PART1", null);
		Assert.assertEquals("file in partition md5", "fe3d55ddcd8364979101045a8b97a671", inner.get(0).getMd5sum());
	}

	@Test
	public void testNamesMatchIgnoringCase() throws Exception {
		var base = createZip().getPath();
		Assert.assertEquals("entries", 1, Droid64Api.listEntries(base + "/GAMES/TEST.D64", null).size());
	}

	@Test
	public void testListDirectory() throws Exception {
		var zip = createZip();
		Assert.assertEquals("directory",
				"{\"name\":\"" + tmp.getRoot().getName() + "\",\"path\":\"\",\"label\":\"" + tmp.getRoot().getName() + "\",\"type\":\"DIR\",\"diskid\":\"\",\"capabilities\":{\"support\":\"readonly\",\"add\":false,\"rename\":false,\"remove\":false},\"files\":["
				+ "{\"name\":\"test.zip\",\"type\":\"FILE\",\"size\":" + zip.length() + ",\"loadaddress\":\"\",\"container\":true,\"md5sum\":\""
				+ md5(Files.readAllBytes(zip.toPath())) + "\"}]}",
				Droid64Api.list(tmp.getRoot().getPath()));
	}

	@Test(expected = FileNotFoundException.class)
	public void testMissingEntry() throws Exception {
		Droid64Api.list(createZip().getPath() + "/games/missing.d64");
	}

	@Test(expected = IOException.class)
	public void testFileIsNotAContainer() throws Exception {
		Droid64Api.list(createZip().getPath() + "/say \"hi\".txt");
	}

	@Test
	public void testGetFileFromDiskImage() throws Exception {
		var base = createZip().getPath();
		Assert.assertArrayEquals("bytes", new byte[] { 0x01, 0x08, 0x60 }, Droid64Api.getBytes(base + "/games/test.d64", "HELLO", null));
		Assert.assertArrayEquals("base64", new byte[] { 0x01, 0x08, 0x60 },
				Base64.getDecoder().decode(Droid64Api.get(base + "/games/test.d64", "hello")));
	}

	@Test
	public void testGetFileFromArchive() throws Exception {
		var base = createZip().getPath();
		Assert.assertEquals("text", "hi", new String(Base64.getDecoder().decode(Droid64Api.get(base, "say \"hi\".txt"))));
		Assert.assertEquals("image", 174848, Droid64Api.getBytes(base + "/games", "test.d64", null).length);
	}

	@Test
	public void testGetFileFromDirectory() throws Exception {
		var zip = createZip();
		Assert.assertArrayEquals("zip", Files.readAllBytes(zip.toPath()), Droid64Api.getBytes(tmp.getRoot().getPath(), "test.zip", null));
	}

	@Test(expected = IOException.class)
	public void testGetFolderIsNotAFile() throws Exception {
		Droid64Api.get(createZip().getPath(), "games");
	}

	@Test(expected = FileNotFoundException.class)
	public void testGetMissingFile() throws Exception {
		Droid64Api.get(createZip().getPath() + "/games/test.d64", "MISSING");
	}

	@Test
	public void testCreateD64() throws Exception {
		var path = new File(tmp.getRoot(), "my.game.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Assert.assertEquals("size", 174848, new File(path).length());
		Assert.assertEquals("empty", "{\"name\":\"my.game.d64\",\"path\":\"\",\"label\":\"MY.GAME\",\"type\":\"D64\",\"size\":174848,\"diskid\":\"01 2A\",\"capabilities\":{\"support\":\"full\",\"add\":true,\"rename\":true,\"remove\":true},\"files\":[]}", Droid64Api.list(path));
		var image = DiskImage.getDiskImage(new File(path), new StringOutputStream());
		image.readBAM();
		Assert.assertEquals("disk name", "MY.GAME", unpad(image.getBam().getDiskName()));
		Assert.assertEquals("disk id and DOS type", "01\u00a02A", unpad(image.getBam().getDiskId()));
	}

	@Test
	public void testCreateWithNameAndId() throws Exception {
		var path = new File(tmp.getRoot(), "x.d81").getPath();
		Droid64Api.create(DiskImageType.D81, path, "Games", "g1");
		var image = DiskImage.getDiskImage(new File(path), new StringOutputStream());
		image.readBAM();
		Assert.assertEquals("disk name", "GAMES", unpad(image.getBam().getDiskName()));
		Assert.assertEquals("disk id and DOS type", "G1\u00a03D", unpad(image.getBam().getDiskId()));
	}

	@Test
	public void testCreateCompressed() throws Exception {
		var path = new File(tmp.getRoot(), "packed.d81.gz").getPath();
		Droid64Api.create(DiskImageType.D81, path);
		var data = Files.readAllBytes(new File(path).toPath());
		Assert.assertEquals("gzip magic", 0x1f, data[0] & 0xff);
		Assert.assertEquals("gzip magic", 0x8b, data[1] & 0xff);
		Assert.assertEquals("empty", "{\"name\":\"packed.d81.gz\",\"path\":\"\",\"label\":\"PACKED\",\"type\":\"D81\",\"size\":819200,\"diskid\":\"01 3D\",\"capabilities\":{\"support\":\"full\",\"add\":true,\"rename\":true,\"remove\":true},\"files\":[]}", Droid64Api.list(path));
	}

	@Test(expected = FileAlreadyExistsException.class)
	public void testCreateDoesNotOverwrite() throws Exception {
		Droid64Api.create(DiskImageType.D64, createZip().getPath());
	}

	@Test(expected = IllegalArgumentException.class)
	public void testCreateWrongExtension() throws Exception {
		Droid64Api.create(DiskImageType.D64, new File(tmp.getRoot(), "x.d81").getPath());
	}

	@Test
	public void testCreateUnsupportedType() {
		var file = new File(tmp.getRoot(), "x.lnx");
		var path = file.getPath();
		Assert.assertThrows("LNX images can't be created", IllegalArgumentException.class,
				() -> Droid64Api.create(DiskImageType.LNX, path));
		Assert.assertFalse("no file left", file.exists());
	}

	/** An Amiga hard disk with partitions, of FFS when the disk ID is no file system, and of 100 MB by default. */
	@Test
	public void testCreateHardDisk() throws Exception {
		var path = new File(tmp.getRoot(), "hd.rdsk").getPath();
		Droid64Api.create(DiskImageType.RDSK, path, "Boot", null, "DH0:1, DH1:2:DOS3");
		var listing = Droid64Api.getListing(path, null, true);
		Assert.assertEquals("RDSK", listing.getType());
		Assert.assertEquals(2, listing.getFiles().size());
		Assert.assertEquals("DH1", listing.getFiles().get(1).getName());
		var dh0 = Droid64Api.getListing(path + "/DH0", null, false);
		Assert.assertEquals("Boot", dh0.getLabel());
		Assert.assertTrue(dh0.getDiskId(), dh0.getDiskId().contains("DOS1"));
		Assert.assertTrue(Droid64Api.getListing(path + "/DH1", null, false).getDiskId().contains("DOS3"));
		var data = Droid64Api.createImage(DiskImageType.RDSK, "default.hdf", null, "OFS");
		Assert.assertEquals("one partition of 100 MB", (1 + 400) * 256 * 1024, data.length);
		var badPath = new File(tmp.getRoot(), "bad.hdf");
		var bad = badPath.getPath();
		var e = Assert.assertThrows(IllegalArgumentException.class, () -> Droid64Api.create(DiskImageType.RDSK, bad, null, null, "DH0:1,DH0:1"));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("Two partitions"));
		Assert.assertFalse(badPath.exists());
	}

	@Test(expected = IOException.class)
	public void testCreateInArchive() throws Exception {
		Droid64Api.create(DiskImageType.D64, createZip().getPath() + "/games/new.d64");
	}

	@Test
	public void testAddFiles() throws Exception {
		var path = new File(tmp.getRoot(), "add.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		var prg = new byte[] { 0x01, 0x08, 0x60 };
		Droid64Api.add(path, "hello.prg", Base64.getEncoder().encodeToString(prg));
		Droid64Api.addBytes(path, "Notes.seq", "text".getBytes());
		Droid64Api.addBytes(path, "noext", new byte[] { 1 });
		var entries = Droid64Api.listEntries(path, null);
		Assert.assertEquals("count", 3, entries.size());
		Assert.assertEquals("name", "HELLO", entries.get(0).getName());
		Assert.assertEquals("type", "PRG", entries.get(0).getType());
		Assert.assertEquals("name", "NOTES", entries.get(1).getName());
		Assert.assertEquals("type", "SEQ", entries.get(1).getType());
		Assert.assertEquals("default type", "PRG", entries.get(2).getType());
		Assert.assertArrayEquals("data", prg, Droid64Api.getBytes(path, "HELLO", null));
		Assert.assertEquals("data", "text", new String(Droid64Api.getBytes(path, "NOTES", null)));
	}

	@Test
	public void testAddLongNameRemovesExtensionFirst() throws Exception {
		var path = new File(tmp.getRoot(), "long.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "averyverylongfilename.seq", new byte[] { 1 });
		var entry = Droid64Api.listEntries(path, null).get(0);
		Assert.assertEquals("name", "AVERYVERYLONGFIL", entry.getName());
		Assert.assertEquals("type", "SEQ", entry.getType());
	}

	@Test(expected = FileAlreadyExistsException.class)
	public void testAddDuplicate() throws Exception {
		var path = new File(tmp.getRoot(), "dup.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "hello.prg", new byte[] { 1 });
		Droid64Api.addBytes(path, "HELLO", new byte[] { 2 });
	}

	/**
	 * With overwrite, a file with the name is replaced, and its blocks are freed. A name which only differs in case,
	 * like the graphic characters of shifted letters, is another file. Partitions and files in T64 images are not
	 * overwritten.
	 */
	@Test
	public void testAddOverwrite() throws Exception {
		var file = new File(tmp.getRoot(), "over.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		var path = file.getPath();
		Droid64Api.addBytes(path, "hello.prg", new byte[] { 1, 8, 1 });
		Droid64Api.addBytes(path, "hello.prg", new byte[] { 1, 8, 2 }, null, true);
		Assert.assertEquals("one file", 1, Droid64Api.listEntries(path, null).size());
		Assert.assertArrayEquals("the new data", new byte[] { 1, 8, 2 }, Droid64Api.getBytes(path, "HELLO", null));
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("the old block is free", Integer.valueOf(0), image.validate(new java.util.ArrayList<>()));
		Assert.assertEquals("one block used", 663, image.getBlocksFree());

		// A file with graphic characters, which show as lower case letters
		var graphic = new CbmFile();
		graphic.setName("other");
		graphic.setNameAsBytes(droid64.d64.Utility.getPetsciiName("other"));
		graphic.setFileType(FileType.PRG);
		Assert.assertTrue(image.saveFile(graphic, false, new byte[] { 1, 8, 3 }));
		Assert.assertTrue(image.save());
		Droid64Api.addBytes(path, "OTHER.prg", new byte[] { 1, 8, 4 });
		Assert.assertEquals("another file", "other,HELLO,OTHER", Droid64Api.listEntries(path, null).stream().map(ListEntry::getName).collect(java.util.stream.Collectors.joining(",")));

		var t64 = Droid64Api.addBytes("t.t64", Droid64Api.createImage(DiskImageType.T64, "t.t64", "TAPE", null), null, "code.prg", new byte[] { 1, 8 });
		var t64Image = t64;
		Assert.assertThrows("T64", IllegalArgumentException.class,
				() -> Droid64Api.addBytes("t.t64", t64Image, null, "code.prg", new byte[] { 1, 8 }, null, true));
	}

	/**
	 * A REL file without a PC64 header gets the record length which is given, or a guess from its empty records, and
	 * side sectors. Without either, or with a length out of range, it is refused.
	 */
	@Test
	public void testAddRelFileWithRecordLength() throws Exception {
		var file = new File(tmp.getRoot(), "rel.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		var path = file.getPath();
		var data = new byte[40];
		System.arraycopy("RECORD ONE".getBytes(), 0, data, 0, 10);
		data[20] = (byte) 0xff;
		data[30] = (byte) 0xff;
		Droid64Api.addBytes(path, "guessed.rel", data);
		Droid64Api.addBytes(path, "given.rel", data, new Droid64Api.AddOptions().recordLength(20));
		var entries = Droid64Api.listEntries(path, null);
		Assert.assertEquals("guessed", Integer.valueOf(10), entries.get(0).getRecordLength());
		Assert.assertEquals("given", Integer.valueOf(20), entries.get(1).getRecordLength());
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("side sectors which validate", Integer.valueOf(0), image.validate(new java.util.ArrayList<>()));

		var noEmptyRecords = "JOHN SMITHJANE DOE  ".getBytes();
		Assert.assertThrows("can't be guessed", IllegalArgumentException.class, () -> Droid64Api.addBytes(path, "names.rel", noEmptyRecords));
		Droid64Api.addBytes(path, "names.rel", noEmptyRecords, new Droid64Api.AddOptions().recordLength(10));
		Assert.assertThrows("out of range", IllegalArgumentException.class, () -> Droid64Api.parseRecordLength("255"));
		Assert.assertThrows("not a number", IllegalArgumentException.class, () -> Droid64Api.parseRecordLength("x"));
		Assert.assertNull("none", Droid64Api.parseRecordLength(""));
	}

	@Test
	public void testAddToFullDiskLeavesImageUnchanged() throws Exception {
		var file = new File(tmp.getRoot(), "full.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		var before = Files.readAllBytes(file.toPath());
		try {
			Droid64Api.addBytes(file.getPath(), "big.prg", new byte[200000]);
			Assert.fail("The file does not fit");
		} catch (IOException e) {
			Assert.assertArrayEquals("unchanged", before, Files.readAllBytes(file.toPath()));
		}
	}

	@Test(expected = IOException.class)
	public void testAddToImageInArchive() throws Exception {
		Droid64Api.addBytes(createZip().getPath() + "/games/test.d64", "x.prg", new byte[] { 1 });
	}

	@Test(expected = IOException.class)
	public void testAddToDirectory() throws Exception {
		Droid64Api.addBytes(tmp.getRoot().getPath(), "x.prg", new byte[] { 1 });
	}

	@Test
	public void testRemoveFreesBlocks() throws Exception {
		var file = new File(tmp.getRoot(), "rm.d64");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		Droid64Api.addBytes(file.getPath(), "first.prg", new byte[3000]);
		Droid64Api.addBytes(file.getPath(), "second.seq", "keep".getBytes());
		Droid64Api.remove(file.getPath(), "first");
		var entries = Droid64Api.listEntries(file.getPath(), null);
		Assert.assertEquals("count", 1, entries.size());
		Assert.assertEquals("name", "SECOND", entries.get(0).getName());
		Assert.assertEquals("data", "keep", new String(Droid64Api.getBytes(file.getPath(), "SECOND", null)));
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("blocks free", 663, image.getBlocksFree());
	}

	@Test(expected = FileNotFoundException.class)
	public void testRemoveMissing() throws Exception {
		var path = new File(tmp.getRoot(), "rm.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.remove(path, "MISSING");
	}

	@Test(expected = IllegalArgumentException.class)
	public void testRemoveFromT64() throws Exception {
		var path = new File(tmp.getRoot(), "tape.t64").getPath();
		Droid64Api.create(DiskImageType.T64, path);
		Droid64Api.addBytes(path, "a.prg", new byte[100]);
		Droid64Api.remove(path, "A");
	}

	@Test(expected = IOException.class)
	public void testRemoveFromImageInArchive() throws Exception {
		Droid64Api.remove(createZip().getPath() + "/games/test.d64", "HELLO");
	}

	@Test
	public void testRenameKeepsTypeAndData() throws Exception {
		var path = new File(tmp.getRoot(), "ren.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "first.seq", "data".getBytes());
		Droid64Api.addBytes(path, "second.prg", new byte[] { 1 });
		Droid64Api.rename(path, "first", "renamed");
		var entries = Droid64Api.listEntries(path, null);
		Assert.assertEquals("name", "RENAMED", entries.get(0).getName());
		Assert.assertEquals("type kept", "SEQ", entries.get(0).getType());
		Assert.assertEquals("data", "data", new String(Droid64Api.getBytes(path, "RENAMED", null)));
		Assert.assertEquals("other file", "SECOND", entries.get(1).getName());
	}

	@Test
	public void testRenameWithTypeExtensionChangesType() throws Exception {
		var path = new File(tmp.getRoot(), "ren.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "file.prg", new byte[] { 1, 8 });
		Droid64Api.rename(path, "FILE", "file.usr");
		var entry = Droid64Api.listEntries(path, null).get(0);
		Assert.assertEquals("name", "FILE", entry.getName());
		Assert.assertEquals("type", "USR", entry.getType());
	}

	@Test(expected = FileAlreadyExistsException.class)
	public void testRenameToExistingName() throws Exception {
		var path = new File(tmp.getRoot(), "ren.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.addBytes(path, "a.prg", new byte[] { 1 });
		Droid64Api.addBytes(path, "b.prg", new byte[] { 1 });
		Droid64Api.rename(path, "A", "b");
	}

	@Test(expected = FileNotFoundException.class)
	public void testRenameMissing() throws Exception {
		var path = new File(tmp.getRoot(), "ren.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		Droid64Api.rename(path, "MISSING", "X");
	}

	@Test
	public void testT64StoresDataAfterLoadAddress() throws Exception {
		var file = new File(tmp.getRoot(), "files.t64");
		Droid64Api.create(DiskImageType.T64, file.getPath());
		var first = new byte[300];
		var second = new byte[100];
		for (var i = 2; i < first.length; i++) {
			first[i] = (byte) i;
		}
		first[0] = 0x01;
		first[1] = 0x08;
		second[0] = 0x00;
		second[1] = (byte) 0xc0;
		java.util.Arrays.fill(second, 2, second.length, (byte) 0x55);
		Droid64Api.addBytes(file.getPath(), "first.prg", first);
		Droid64Api.addBytes(file.getPath(), "second.prg", second);
		// As in the T64 format: the load address in the directory, the end address after the last byte, and the data without the load address
		var t64 = Files.readAllBytes(file.toPath());
		Assert.assertEquals("start", 0x0801, (t64[0x42] & 0xff) | (t64[0x43] & 0xff) << 8);
		Assert.assertEquals("end", 0x0801 + 298, (t64[0x44] & 0xff) | (t64[0x45] & 0xff) << 8);
		int offset = (t64[0x48] & 0xff) | (t64[0x49] & 0xff) << 8;
		Assert.assertArrayEquals("stored", java.util.Arrays.copyOfRange(first, 2, first.length), java.util.Arrays.copyOfRange(t64, offset, offset + 298));
		Assert.assertArrayEquals("first", first, Droid64Api.getBytes(file.getPath(), "FIRST", null));
		Assert.assertArrayEquals("second", second, Droid64Api.getBytes(file.getPath(), "SECOND", null));
		Assert.assertEquals("size", Long.valueOf(300), Droid64Api.listEntries(file.getPath(), null).get(0).getSize());
	}

	@Test
	public void testT64WithFaultyEndAddress() throws Exception {
		var file = new File(tmp.getRoot(), "conv64.t64");
		Droid64Api.create(DiskImageType.T64, file.getPath());
		var first = new byte[] { 0x01, 0x08, 1, 2, 3, 4 };
		var second = new byte[] { 0x00, (byte) 0xc0, 5, 6 };
		Droid64Api.addBytes(file.getPath(), "first.prg", first);
		Droid64Api.addBytes(file.getPath(), "second.prg", second);
		// Like T64 files made by CONV64: the end address $C3C6, and a file type byte which isn't a 1541 file type
		var t64 = Files.readAllBytes(file.toPath());
		for (var pos = 0x40; pos < 0x80; pos += 0x20) {
			t64[pos + 0x01] = 0x01;
			t64[pos + 0x04] = (byte) 0xc6;
			t64[pos + 0x05] = (byte) 0xc3;
		}
		Files.write(file.toPath(), t64);
		var entries = Droid64Api.listEntries(file.getPath(), null);
		Assert.assertEquals("type", "PRG", entries.get(0).getType());
		Assert.assertArrayEquals("first", first, Droid64Api.getBytes(file.getPath(), "FIRST", null));
		Assert.assertArrayEquals("second, up to the end of the image", second, Droid64Api.getBytes(file.getPath(), "SECOND", null));
	}

	@Test
	public void testRenameInT64() throws Exception {
		var path = new File(tmp.getRoot(), "tape.t64").getPath();
		Droid64Api.create(DiskImageType.T64, path);
		Droid64Api.addBytes(path, "a.prg", new byte[] { 1, 8, 0x60 });
		Droid64Api.rename(path, "A", "game");
		Assert.assertArrayEquals("data", new byte[] { 1, 8, 0x60 }, Droid64Api.getBytes(path, "GAME", null));
		try {
			Droid64Api.rename(path, "GAME", "game.seq");
			Assert.fail("The type can't be changed in T64 images");
		} catch (IllegalArgumentException e) {
			Assert.assertEquals("unchanged", "PRG", Droid64Api.listEntries(path, null).get(0).getType());
		}
	}

	@Test(expected = IOException.class)
	public void testRenameInImageInArchive() throws Exception {
		Droid64Api.rename(createZip().getPath() + "/games/test.d64", "HELLO", "BYE");
	}

	@Test
	public void testRenameInImageData() throws Exception {
		var image = Droid64Api.createImage(DiskImageType.D81, "d.d81.gz", null, null);
		image = Droid64Api.addBytes("d.d81.gz", image, null, "old.prg", new byte[] { 7 });
		image = Droid64Api.rename("d.d81.gz", image, null, "OLD", "new");
		assertGzip(image);
		Assert.assertArrayEquals("data", new byte[] { 7 }, Droid64Api.getBytes("d.d81.gz", image, null, "NEW", null));
		Assert.assertEquals("uncompressed size", Long.valueOf(819200), Droid64Api.getListing("d.d81.gz", image, null, null).getSize());
	}

	@Test
	public void testChangeCompressedImage() throws Exception {
		var file = new File(tmp.getRoot(), "packed.d64.gz");
		Droid64Api.create(DiskImageType.D64, file.getPath());
		Droid64Api.addBytes(file.getPath(), "first.prg", new byte[] { 1, 2, 3 });
		Droid64Api.addBytes(file.getPath(), "second.prg", new byte[] { 4 });
		assertGzip(file);
		Droid64Api.remove(file.getPath(), "FIRST");
		assertGzip(file);
		Assert.assertEquals("list", 1, Droid64Api.listEntries(file.getPath(), null).size());
		Assert.assertArrayEquals("data", new byte[] { 4 }, Droid64Api.getBytes(file.getPath(), "SECOND", null));
	}

	@Test
	public void testCompressedImageInArchiveIsReadOnly() throws Exception {
		var gz = new File(tmp.getRoot(), "inner.d64.gz");
		Droid64Api.create(DiskImageType.D64, gz.getPath());
		Droid64Api.addBytes(gz.getPath(), "hello.prg", new byte[] { 1 });
		var zip = new File(tmp.getRoot(), "outer.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("inner.d64.gz"));
			out.write(Files.readAllBytes(gz.toPath()));
		}
		var path = zip.getPath() + "/inner.d64.gz";
		Assert.assertArrayEquals("readable", new byte[] { 1 }, Droid64Api.getBytes(path, "HELLO", null));
		try {
			Droid64Api.addBytes(path, "x.prg", new byte[] { 1 });
			Assert.fail("Images in archives can't be changed");
		} catch (IOException e) {
			// expected
		}
	}

	@Test
	public void testListAndGetFromData() throws Exception {
		var zip = Files.readAllBytes(createZip().toPath());
		Assert.assertEquals("list", Droid64Api.list(tmp.getRoot().getPath() + "/test.zip/games"), Droid64Api.list("test.zip", zip, "games", null));
		Assert.assertEquals("image", "HELLO", Droid64Api.listEntries("test.zip", zip, "/games/test.d64/", null).get(0).getName());
		Assert.assertArrayEquals("get", new byte[] { 0x01, 0x08, 0x60 }, Droid64Api.getBytes("test.zip", zip, "games/test.d64", "HELLO", null));
	}

	@Test
	public void testChangeImageData() throws Exception {
		var image = Droid64Api.createImage(DiskImageType.D64, "new.d64", "Data", null);
		Assert.assertEquals("size", 174848, image.length);
		image = Droid64Api.addBytes("new.d64", image, null, "a.prg", new byte[] { 1 });
		image = Droid64Api.addBytes("new.d64", image, "", "b.seq", new byte[] { 2 });
		image = Droid64Api.remove("new.d64", image, null, "A");
		var entries = Droid64Api.listEntries("new.d64", image, null, null);
		Assert.assertEquals("count", 1, entries.size());
		Assert.assertEquals("type", "SEQ", entries.get(0).getType());
		Assert.assertArrayEquals("data", new byte[] { 2 }, Droid64Api.getBytes("new.d64", image, null, "B", null));
	}

	@Test
	public void testChangeCompressedImageData() throws Exception {
		var image = Droid64Api.createImage(DiskImageType.D81, "new.d81.gz", null, null);
		assertGzip(image);
		image = Droid64Api.addBytes("new.d81.gz", image, null, "a.prg", new byte[] { 1 });
		assertGzip(image);
		Assert.assertArrayEquals("data", new byte[] { 1 }, Droid64Api.getBytes("new.d81.gz", image, null, "A", null));
	}

	@Test(expected = IOException.class)
	public void testChangeImageInArchiveData() throws Exception {
		Droid64Api.addBytes("test.zip", Files.readAllBytes(createZip().toPath()), "games/test.d64", "x.prg", new byte[] { 1 });
	}

	@Test(expected = IOException.class)
	public void testChangeArchiveData() throws Exception {
		Droid64Api.addBytes("test.zip", Files.readAllBytes(createZip().toPath()), null, "x.prg", new byte[] { 1 });
	}

	private static void assertGzip(File file) throws IOException {
		assertGzip(Files.readAllBytes(file.toPath()));
	}

	private static void assertGzip(byte[] data) {
		Assert.assertTrue("gzip", (data[0] & 0xff) == 0x1f && (data[1] & 0xff) == 0x8b);
	}

	/**
	 * A GEOS file is listed with the format cvt, and a REL file with r00 and its record length. They are read as their
	 * data, or in that format, which keeps the info block of the GEOS file and the record length of the REL file.
	 */
	@Test
	public void testFormats() throws Exception {
		var path = new File(tmp.getRoot(), "formats.d64").getPath();
		Droid64Api.create(DiskImageType.D64, path);
		var geosData = new byte[300];
		Arrays.fill(geosData, (byte) 0x42);
		var cvt = cvtFile("DESKTOP", geosData);
		var relData = new byte[100];
		Arrays.fill(relData, (byte) 0x17);
		var r00 = r00File("RECORDS", 40, relData);
		// Uploads in the containers are saved as what is in them, with their names
		Droid64Api.addBytes(path, "desktop.cvt", cvt);
		Droid64Api.addBytes(path, "records.r00", r00);
		Droid64Api.addBytes(path, "plain.seq", new byte[] { 1, 2, 3 });
		var entries = Droid64Api.listEntries(path, null);
		Assert.assertEquals("GEOS file", "DESKTOP", entries.get(0).getName());
		Assert.assertEquals("GEOS format", "cvt", entries.get(0).getFormat());
		Assert.assertNull("no record length", entries.get(0).getRecordLength());
		Assert.assertEquals("REL file", "REL", entries.get(1).getType());
		Assert.assertEquals("REL format", "r00", entries.get(1).getFormat());
		Assert.assertEquals("record length", Integer.valueOf(40), entries.get(1).getRecordLength());
		Assert.assertNull("no format", entries.get(2).getFormat());
		var json = Droid64Api.list(path);
		Assert.assertTrue("GEOS json", json.contains("\"name\":\"DESKTOP\",\"type\":\"USR\",\"blocks\":3,\"loadaddress\":\"\",\"format\":\"cvt\",\"container\":false"));
		Assert.assertTrue("REL json", json.contains("\"name\":\"RECORDS\",\"type\":\"REL\",\"blocks\":2,\"loadaddress\":\"\",\"recordlength\":40,\"format\":\"r00\",\"container\":false"));
		Assert.assertTrue("plain json", json.contains("\"name\":\"PLAIN\",\"type\":\"SEQ\",\"blocks\":1,\"loadaddress\":\"\",\"container\":false"));
		Assert.assertArrayEquals("GEOS data", geosData, Droid64Api.getBytes(path, "DESKTOP", null));
		Assert.assertArrayEquals("GEOS raw", geosData, Droid64Api.getBytes(path, "DESKTOP", null, "raw"));
		Assert.assertArrayEquals("GEOS as cvt", cvt, Droid64Api.getBytes(path, "DESKTOP", null, "cvt"));
		Assert.assertArrayEquals("REL data", relData, Droid64Api.getBytes(path, "RECORDS", null));
		Assert.assertArrayEquals("REL as r00", r00, Droid64Api.getBytes(path, "RECORDS", null, "R00"));
		Assert.assertThrows("GEOS file as r00", IOException.class, () -> Droid64Api.getBytes(path, "DESKTOP", null, "r00"));
		Assert.assertThrows("plain file as cvt", IOException.class, () -> Droid64Api.getBytes(path, "PLAIN", null, "cvt"));
		Assert.assertThrows("folder file as cvt", IOException.class, () -> Droid64Api.getBytes(tmp.getRoot().getPath(), "formats.d64", null, "cvt"));
	}

	/** @return a CVT file of a sequential GEOS application: its entry and signature, its info block, and its data */
	private static byte[] cvtFile(String name, byte[] data) {
		var cvt = new byte[2 * 254 + data.length];
		// A closed USR file, padded with shifted spaces
		cvt[0] = (byte) 0x83;
		Arrays.fill(cvt, 3, 3 + 16, (byte) 0xa0);
		System.arraycopy(name.getBytes(StandardCharsets.US_ASCII), 0, cvt, 3, name.length());
		// Sequential, an application, and the info block and data blocks
		cvt[0x16] = 6;
		cvt[0x1c] = (byte) (1 + (data.length + 253) / 254);
		var signature = "SEQ formatted GEOS file V1.0".getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(signature, 0, cvt, 0x1e, signature.length);
		// An info block with an icon
		cvt[254] = 0x03;
		cvt[255] = 0x15;
		cvt[256] = (byte) 0xbf;
		System.arraycopy(data, 0, cvt, 2 * 254, data.length);
		return cvt;
	}

	/** @return a PC64 file of a REL file, with its name and record length */
	private static byte[] r00File(String name, int recordLength, byte[] data) {
		var r00 = new byte[0x1a + data.length];
		System.arraycopy("C64File".getBytes(StandardCharsets.US_ASCII), 0, r00, 0, 7);
		System.arraycopy(name.getBytes(StandardCharsets.US_ASCII), 0, r00, 8, name.length());
		r00[0x19] = (byte) recordLength;
		System.arraycopy(data, 0, r00, 0x1a, data.length);
		return r00;
	}

	/** Remove the padding of disk names, which is shifted spaces (0xa0) */
	/**
	 * MD5 computed independently of the API.
	 */
	private static String md5(byte[] data) throws Exception {
		return String.format("%032x", new BigInteger(1, MessageDigest.getInstance("MD5").digest(data)));
	}

	private static String unpad(String s) {
		return s.replaceAll("[ \\u00a0]+$", "");
	}

	/**
	 * Create test.zip with games/test.d64, holding the program HELLO, and a file with a name which must be escaped in JSON.
	 */
	private File createZip() throws Exception {
		var console = new StringOutputStream();
		var d64 = new File(tmp.getRoot(), "test.d64");
		Assert.assertTrue("new image", DiskImageType.D64.getInstance(console).saveNewImage(d64, "TEST", "01"));
		var image = DiskImage.getDiskImage(d64, console);
		image.readBAM();
		image.readDirectory();
		var file = new CbmFile();
		file.setName("HELLO");
		file.setNameAsBytes("HELLO".getBytes());
		file.setFileType(FileType.PRG);
		Assert.assertTrue("save file", image.saveFile(file, false, new byte[] { 0x01, 0x08, 0x60 }));
		Assert.assertTrue("save image", image.save());

		var zip = new File(tmp.getRoot(), "test.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("games/test.d64"));
			out.write(Files.readAllBytes(d64.toPath()));
			out.putNextEntry(new ZipEntry("say \"hi\".txt"));
			out.write("hi".getBytes());
		}
		Files.delete(d64.toPath());
		return zip;
	}
}
