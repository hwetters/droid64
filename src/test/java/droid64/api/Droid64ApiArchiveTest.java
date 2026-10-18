package droid64.api;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.DiskImageType;
import jp.gr.java_conf.dangan.util.lha.CompressMethod;
import jp.gr.java_conf.dangan.util.lha.LhaHeader;
import jp.gr.java_conf.dangan.util.lha.LhaOutputStream;

/** The command line tool, and paths through RAR, LHA and LZX archives and ADF images. */
public class Droid64ApiArchiveTest {

	private static final byte[] HELLO = "Hello, archive!".getBytes(StandardCharsets.ISO_8859_1);
	private static final byte[] NUMBERS = IntStream.rangeClosed(1, 500).mapToObj(i -> i + "\n")
			.collect(Collectors.joining()).getBytes(StandardCharsets.ISO_8859_1);
	/** The content of the RAR5 test archives */
	private static final byte[] RAR_HELLO = "Hello, RAR5!".getBytes(StandardCharsets.ISO_8859_1);

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	@Test
	public void testCommandLineUsage() {
		var cli = new Cli();
		Assert.assertEquals("no arguments", 2, cli.run());
		Assert.assertTrue(cli.err(), cli.err().startsWith("Usage: list <path>"));
		Assert.assertEquals("too few", 2, new Cli().run("get", "x.d64"));
		Assert.assertEquals("unknown command", 2, new Cli().run("format", "x.d64", "y", "z", "w"));
	}

	@Test
	public void testCommandLine() throws Exception {
		var image = new File(tmp.getRoot(), "cli.d64").getPath();
		Assert.assertEquals(0, new Cli().run("create", "D64", image, "CLI DISK", "42"));

		// A program from standard input, with a load address
		var add = new Cli();
		add.in = new ByteArrayInputStream(HELLO);
		Assert.assertEquals(add.err(), 0, add.run("add", image, "HELLO", "-", "0801"));
		var dataFile = tmp.newFile("data.bin");
		Files.write(dataFile.toPath(), NUMBERS);
		Assert.assertEquals(0, new Cli().run("add", image, "NUMBERS.SEQ", dataFile.getPath()));

		var list = new Cli();
		Assert.assertEquals(0, list.run("list", image));
		Assert.assertTrue(list.out(), list.out().contains("\"label\":\"CLI DISK\""));
		Assert.assertTrue(list.out(), list.out().contains("\"name\":\"HELLO\",\"type\":\"PRG\""));
		Assert.assertTrue(list.out(), list.out().contains("\"name\":\"NUMBERS\",\"type\":\"SEQ\""));

		var get = new Cli();
		Assert.assertEquals(0, get.run("get", image, "HELLO"));
		var expected = new byte[HELLO.length + 2];
		expected[0] = 0x01;
		expected[1] = 0x08;
		System.arraycopy(HELLO, 0, expected, 2, HELLO.length);
		Assert.assertArrayEquals("load address first", expected, get.bytes());

		Assert.assertEquals(0, new Cli().run("rename", image, "HELLO", "GREETING"));
		Assert.assertEquals(0, new Cli().run("remove", image, "NUMBERS"));
		var after = new Cli();
		Assert.assertEquals(0, after.run("list", image));
		Assert.assertTrue(after.out(), after.out().contains("GREETING"));
		Assert.assertFalse(after.out(), after.out().contains("NUMBERS"));
	}

	@Test
	public void testCommandLineErrors() {
		var image = new File(tmp.getRoot(), "errors.d64").getPath();
		var missing = new Cli();
		Assert.assertEquals(1, missing.run("get", image, "NOPE"));
		Assert.assertTrue(missing.err(), missing.err().startsWith("FileNotFoundException: "));
		Assert.assertEquals(0, new Cli().run("create", "D64", image));
		var badAddress = new Cli();
		badAddress.in = new ByteArrayInputStream(HELLO);
		Assert.assertEquals(1, badAddress.run("add", image, "X", "-", "xyz"));
		Assert.assertTrue(badAddress.err(), badAddress.err().startsWith("IllegalArgumentException: "));
		Assert.assertEquals("again", 1, new Cli().run("create", "D64", image));
	}

	@Test
	public void testRar() throws Exception {
		var rar = copyResource("droid64/d64/rar5.rar");
		var listing = Droid64Api.list(rar.getPath());
		Assert.assertTrue(listing, listing.contains("\"name\":\"hello.txt\""));
		Assert.assertTrue(listing, listing.contains("\"name\":\"sub\",\"type\":\"DIR\""));
		Assert.assertArrayEquals(RAR_HELLO, Droid64Api.getBytes(rar.getPath(), "hello.txt", null));
		Assert.assertTrue(Droid64Api.list(rar.getPath() + "/sub").contains("numbers.txt"));
	}

	@Test
	public void testRarWithPassword() throws Exception {
		var rar = copyResource("droid64/d64/rar5-headers.rar");
		var e = Assert.assertThrows(IOException.class, () -> Droid64Api.list(rar.getPath()));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Password required"));
		Assert.assertArrayEquals(RAR_HELLO, Droid64Api.getBytes(rar.getPath(), "hello.txt", "S3cr3t"));
	}

	@Test
	public void testLha() throws Exception {
		var lha = new File(tmp.getRoot(), "test.lha");
		Files.write(lha.toPath(), lha());
		var entries = Droid64Api.listEntries(lha.getPath(), null);
		Assert.assertEquals("hello.txt", entries.get(1).getName());
		Assert.assertTrue("folder", entries.get(0).isContainer());
		Assert.assertArrayEquals(HELLO, Droid64Api.getBytes(lha.getPath(), "hello.txt", null));
		Assert.assertArrayEquals(NUMBERS, Droid64Api.getBytes(lha.getPath() + "/sub", "numbers.txt", null));
	}

	@Test
	public void testLzx() throws Exception {
		var lzx = new File(tmp.getRoot(), "test.lzx");
		Files.write(lzx.toPath(), lzx());
		Assert.assertTrue(Droid64Api.list(lzx.getPath()).contains("\"name\":\"hello.txt\""));
		Assert.assertArrayEquals(NUMBERS, Droid64Api.getBytes(lzx.getPath() + "/sub", "numbers.txt", null));
	}

	/** Archives inside a zip are read from their data. */
	@Test
	public void testArchivesInZip() throws Exception {
		var zip = new File(tmp.getRoot(), "archives.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			put(out, "test.lha", lha());
			put(out, "test.lzx", lzx());
			put(out, "test.rar", Files.readAllBytes(copyResource("droid64/d64/rar5.rar").toPath()));
		}
		Assert.assertArrayEquals(HELLO, Droid64Api.getBytes(zip.getPath() + "/test.lha", "hello.txt", null));
		Assert.assertArrayEquals(NUMBERS, Droid64Api.getBytes(zip.getPath() + "/test.lzx/sub", "numbers.txt", null));
		Assert.assertArrayEquals(RAR_HELLO, Droid64Api.getBytes(zip.getPath() + "/test.rar", "hello.txt", null));
	}

	/** The directories of an ADF image are opened like folders, and its files are read only. */
	@Test
	public void testAdfDirectories() throws Exception {
		var adf = new File(tmp.getRoot(), "test.adf");
		try (var in = new GZIPInputStream(getClass().getClassLoader().getResourceAsStream("droid64/adf/test_ofs.adf.gz"))) {
			Files.write(adf.toPath(), in.readAllBytes());
		}
		var sub = Droid64Api.listEntries(adf.getPath(), null).stream().filter(e -> e.getName().equals("Sub")).findFirst().orElseThrow();
		Assert.assertTrue("Sub is a folder", sub.isContainer());
		var deeper = Droid64Api.listEntries(adf.getPath() + "/Sub", null);
		Assert.assertEquals(2, deeper.size());
		var data = Droid64Api.getBytes(adf.getPath() + "/Sub/Deeper", "deep.txt", null);
		Assert.assertTrue(new String(data, StandardCharsets.ISO_8859_1).startsWith("Sub/Deeper/deep.txt:0\n"));
		var path = adf.getPath();
		Assert.assertThrows("directories are not removed", IllegalArgumentException.class, () -> Droid64Api.remove(path, "Sub"));
		Assert.assertThrows(IOException.class, () -> Droid64Api.getBytes(path, "Sub", null));
		// Files are written, also in directories, with names which keep their case and extension
		Droid64Api.addBytes(path + "/Sub", "Note.prg", "hello".getBytes());
		Assert.assertArrayEquals("hello".getBytes(), Droid64Api.getBytes(path + "/Sub", "note.prg", null));
		Assert.assertThrows("names don't differ by case", java.nio.file.FileAlreadyExistsException.class,
				() -> Droid64Api.addBytes(path + "/Sub", "NOTE.PRG", "x".getBytes()));
		Droid64Api.addBytes(path + "/Sub", "NOTE.PRG", "bye".getBytes(), null, true);
		Assert.assertArrayEquals("overwritten", "bye".getBytes(), Droid64Api.getBytes(path + "/Sub", "NOTE.PRG", null));
		Droid64Api.rename(path, "one.txt", "First One.txt");
		Droid64Api.remove(path + "/Sub", "NOTE.PRG");
		var names = Droid64Api.listEntries(path, null).stream().map(ListEntry::getName).collect(java.util.stream.Collectors.toSet());
		Assert.assertTrue("renamed", names.contains("First One.txt") && !names.contains("one.txt"));
		Assert.assertEquals("removed", 2, Droid64Api.listEntries(path + "/Sub", null).size());
	}

	/** The partitions of a hard disk image are listed like directories, and files are added in them. */
	@Test
	public void testRdbPartitions() throws Exception {
		var hdf = new File(tmp.getRoot(), "disk.hdf");
		Files.write(hdf.toPath(), droid64.d64.RdbTest.createRdbImage());
		var listing = Droid64Api.getListing(hdf.getPath(), null);
		Assert.assertEquals("RDSK", listing.getDiskId());
		Assert.assertEquals("readonly", Listing.Capabilities.READONLY, listing.getCapabilities());
		Assert.assertEquals("DH0,DH1", listing.getFiles().stream().map(ListEntry::getName).collect(java.util.stream.Collectors.joining(",")));
		Assert.assertTrue("a partition is a folder", listing.getFiles().get(1).isContainer());
		Assert.assertEquals("and an image of its own", "adf", listing.getFiles().get(0).getFormat());
		var dh0 = Droid64Api.getBytes(hdf.getPath(), "DH0", null, "adf");
		Assert.assertEquals("the blocks of DH0", 55 * 32 * 512, dh0.length);
		Droid64Api.addBytes(hdf.getPath() + "/DH1", "Note.txt", "hello".getBytes());
		Assert.assertEquals("writable", Listing.Capabilities.FULL, Droid64Api.getListing(hdf.getPath() + "/DH1", null).getCapabilities());
		Assert.assertArrayEquals("hello".getBytes(), Droid64Api.getBytes(hdf.getPath() + "/DH1", "note.txt", null));
		Assert.assertTrue("DH0 is empty", Droid64Api.listEntries(hdf.getPath() + "/DH0", null).isEmpty());
	}

	@Test
	public void testPathErrors() throws Exception {
		Assert.assertThrows("no path", FileNotFoundException.class, () -> Droid64Api.list(""));
		Assert.assertThrows("missing folder", FileNotFoundException.class,
				() -> Droid64Api.list(tmp.getRoot().getPath() + "/missing/deeper"));
		var text = tmp.newFile("plain.txt");
		var e = Assert.assertThrows(IOException.class, () -> Droid64Api.list(text.getPath()));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Not a directory, archive or disk image"));
		var bad = tmp.newFile("bad.d64");
		Files.write(bad.toPath(), new byte[100]);
		e = Assert.assertThrows(IOException.class, () -> Droid64Api.list(bad.getPath()));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Failed to read disk image"));

		Assert.assertThrows("missing file", FileNotFoundException.class,
				() -> Droid64Api.getBytes(tmp.getRoot().getPath(), "missing.txt", null));
		tmp.newFolder("folder");
		e = Assert.assertThrows(IOException.class, () -> Droid64Api.getBytes(tmp.getRoot().getPath(), "folder", null));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Not a file"));
		Assert.assertThrows("no name", IllegalArgumentException.class,
				() -> Droid64Api.list("", new byte[0], "", null));
		Assert.assertThrows("not a disk image", IOException.class, () -> Droid64Api.remove(tmp.getRoot().getPath(), "plain.txt"));
		Assert.assertThrows("not a disk image", IOException.class,
				() -> Droid64Api.rename(tmp.getRoot().getPath(), "plain.txt", "other.txt"));
	}

	/** A name with no characters a disk image can have. */
	@Test
	public void testNameWithoutValidCharacters() throws Exception {
		var image = new File(tmp.getRoot(), "names.d64").getPath();
		Droid64Api.create(DiskImageType.D64, image);
		Assert.assertThrows(IllegalArgumentException.class, () -> Droid64Api.addBytes(image, "åäö", HELLO));
		Droid64Api.addBytes(image, "FILE", HELLO);
		Assert.assertThrows(IllegalArgumentException.class, () -> Droid64Api.rename(image, "FILE", "åäö"));
	}

	/** hello.txt and sub/numbers.txt, packed with LH5, with the folder as an entry of its own. */
	private static byte[] lha() throws IOException {
		var bytes = new ByteArrayOutputStream();
		try (var out = new LhaOutputStream(bytes)) {
			var folder = new LhaHeader("sub/");
			folder.setCompressMethod(CompressMethod.LHD);
			out.putNextEntry(folder);
			out.closeEntry();
			for (var name : new String[] { "hello.txt", "sub/numbers.txt" }) {
				var header = new LhaHeader(name);
				header.setCompressMethod(CompressMethod.LH5);
				out.putNextEntry(header);
				out.write(name.startsWith("sub") ? NUMBERS : HELLO);
				out.closeEntry();
			}
		}
		return bytes.toByteArray();
	}

	/** hello.txt and sub/numbers.txt, stored. */
	private static byte[] lzx() {
		var out = new ByteArrayOutputStream();
		out.writeBytes(new byte[] { 'L', 'Z', 'X', 0, 0x0c, 0, 0x0a, 4, 0, 0 });
		for (var name : new String[] { "hello.txt", "sub/numbers.txt" }) {
			var data = name.startsWith("sub") ? NUMBERS : HELLO;
			var nameBytes = name.getBytes(StandardCharsets.ISO_8859_1);
			var h = new byte[31];
			putInt(h, 2, data.length);
			putInt(h, 6, data.length);
			putInt(h, 22, crc(data, 0, data.length));
			h[30] = (byte) nameBytes.length;
			var all = new byte[31 + nameBytes.length];
			System.arraycopy(h, 0, all, 0, 31);
			System.arraycopy(nameBytes, 0, all, 31, nameBytes.length);
			putInt(all, 26, crc(all, 0, all.length));
			out.writeBytes(all);
			out.writeBytes(data);
		}
		return out.toByteArray();
	}

	private static long crc(byte[] data, int start, int length) {
		var crc = new CRC32();
		crc.update(data, start, length);
		return crc.getValue();
	}

	private static void putInt(byte[] b, int pos, long value) {
		for (int i = 0; i < 4; i++) {
			b[pos + i] = (byte) (value >> (8 * i));
		}
	}

	private static void put(ZipOutputStream out, String name, byte[] data) throws IOException {
		out.putNextEntry(new ZipEntry(name));
		out.write(data);
		out.closeEntry();
	}

	private File copyResource(String name) throws IOException {
		var file = new File(tmp.getRoot(), new File(name).getName());
		try (var in = getClass().getClassLoader().getResourceAsStream(name)) {
			Files.write(file.toPath(), in.readAllBytes());
		}
		return file;
	}

	/** Runs the command line tool, with standard streams of its own. */
	private static final class Cli {
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();
		private final ByteArrayOutputStream err = new ByteArrayOutputStream();
		ByteArrayInputStream in = new ByteArrayInputStream(new byte[0]);

		int run(String... args) {
			return Droid64Api.run(args, in, new PrintStream(out, true), new PrintStream(err, true));
		}

		byte[] bytes() {
			return out.toByteArray();
		}

		String out() {
			return out.toString(StandardCharsets.ISO_8859_1);
		}

		String err() {
			return err.toString(StandardCharsets.ISO_8859_1);
		}
	}
}
