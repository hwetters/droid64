package droid64.d64;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

public class UtilityTest {

	@Test
	public void testCbmFileName() {
		Assert.assertEquals("ABC@", Utility.cbmFileName("abc@", 16));
		Assert.assertEquals("0123456789", Utility.cbmFileName("0123456789ABCDEF", 10));
	}

	@Test
	public void testPcFilename() {
		CbmFile cbmFile = new CbmFile();
		cbmFile.setFileType(FileType.PRG);
		cbmFile.setName("ABCDEFG;:/");
		Assert.assertEquals("abcdefg___.prg", Utility.pcFilename(cbmFile));
		// Amiga names keep their case, and only lose what a file name can't have
		var amiga = new AdfFile();
		amiga.setName("Read Me: First?");
		amiga.setFileType(FileType.FILE);
		Assert.assertEquals("Read Me_ First_", Utility.pcFilename(amiga));
		Assert.assertEquals("Read Me_ First_.adf", Utility.pcFilename(amiga, "adf"));
		amiga.setName("..");
		Assert.assertEquals("not the folder above", "_..", Utility.pcFilename(amiga));
		Assert.assertEquals("bcdC", Utility.getCpmString("abcd\u00ecXYZ".getBytes(), 1, 4));
	}

	@Test
	public void testWrite() throws CbmException, IOException {
		File tmpFile = getTempFile("tmp");

		Utility.writeFile(tmpFile, "Hello world!");
		Assert.assertEquals("Hello world!\n", new String(Utility.readFile(tmpFile), StandardCharsets.UTF_8));
		Assert.assertFalse(Utility.isGZipped(new File(tmpFile.getAbsolutePath())));

		Utility.writeFile(tmpFile, getTempFile("tmp"));
		Assert.assertTrue("", Utility.writeFileSafe(tmpFile, getTempFile("tmp")));
		Assert.assertTrue("", Utility.writeFileSafe(getTempFile("tmp"), "Hello world!".getBytes()));
		Assert.assertTrue("", Utility.writeFileSafe(getTempFile("tmp"), "Hello world!".getBytes()));
		Assert.assertFalse("", Utility.writeFileSafe(getTempFile("tmp"), (File)null));
		Assert.assertFalse("", Utility.writeFileSafe((File)null, getTempFile("tmp")));
		Assert.assertFalse("", Utility.writeFileSafe((File)null, (File)null));
		Assert.assertFalse("", Utility.writeFileSafe((File)null, (byte[])null));
		Assert.assertFalse("", Utility.writeFileSafe(getTempFile("tmp"), (File)null));
		Assert.assertFalse("", Utility.writeFileSafe(getTempFile("tmp"), (byte[])null));

		File f1 = getTempFile("tmp");
		Assert.assertTrue(f1.delete());
		Assert.assertFalse(Utility.writeFileSafe(f1, getTempFile("tmp")));

		try {
			Utility.writeFile(new File("/No/Such/File"), getTempFile("tmp"));
			Assert.fail("Expected a CbmException");
		} catch (CbmException e) {
			// ignored
		}
		try {
			Utility.writeFile(null, getTempFile("tmp"));
			Assert.fail("Expected a CbmException");
		} catch (CbmException e) {
			// ignored
		}
		try {
			Utility.writeFile(getTempFile("tmp"), (File) null);
			Assert.fail("Expected a CbmException");
		} catch (CbmException e) {
			// ignored
		}
	}

	@Test(expected=CbmException.class)
	public void testGzip() throws CbmException {
		Utility.readGZippedFile(new File("/tmp/File/UnitTest_GzipDoesNotExist"));
	}

	@Test
	public void testTrim() {
		Assert.assertNull(Utility.safeTrim(null));
		Assert.assertNull(Utility.safeTrim(""));
		Assert.assertNull(Utility.safeTrim("  "));
		Assert.assertEquals("x", Utility.safeTrim(" x "));
		Assert.assertEquals("234", Utility.getTrimmedString("0123456789".getBytes(), 2, 3));
		Assert.assertEquals("1 23", Utility.getTrimmedString(new byte[] {48, 49, -96, 50, 51, 52, 53}, 1, 4));
	}

	@Test
	public void testBytes() throws CbmException {
		Assert.assertEquals(0x03, Utility.getInt8(getData(16), 3));
		Assert.assertEquals(0x00, Utility.getInt8(getData(16), 17));
		Assert.assertEquals(0, Utility.getInt8(null, 3));

		Assert.assertEquals(0x0504, Utility.getInt16(getData(16), 4));
		Assert.assertEquals(0, Utility.getInt16(null, 3));
		Assert.assertEquals(0x08070605, Utility.getInt32(getData(16), 5));

		Assert.assertEquals(42, Utility.parseInteger("", 42));
		Assert.assertEquals(42, Utility.parseInteger("42", 42));
		Assert.assertEquals(42, Utility.parseInteger("42", 11));
		Assert.assertEquals(12, Utility.parseInteger("X", 12));
		Assert.assertEquals(11, Utility.parseInteger(null, 11));

		Assert.assertEquals(0x78, Utility.trimIntByte(0x78));
		Assert.assertEquals(0, Utility.trimIntByte(-5));
		Assert.assertEquals(255, Utility.trimIntByte(256));

		byte[] strData = getData(32);
		Utility.setPaddedString(strData, 4, "ABCD", 8);
		Assert.assertTrue(Utility.getString(strData, 4, 8).startsWith("ABCD"));

		Assert.assertEquals("18c77f6046b49d927ddc3aa9c840a7f3",
				Utility.calcMd5Checksum("abcdefGHIJKL012345-.,?+()".getBytes()));
		Assert.assertEquals("f2", Utility.getByteString(0xf2));
		Assert.assertEquals("BA", Utility.getByteStringUpperCase(0xba));
		Assert.assertEquals("00cafe00", Utility.getIntHexString(0x00cafe00));
	}

	@Test
	public void testZip() throws Exception {

		File gzipTemp = getTempFile("tmp.gz");
		Utility.writeGZippedFile(gzipTemp, "Hello world!".getBytes());
		Utility.writeGZippedFile(gzipTemp, null);

		byte[] b = Utility.readGZippedFile(gzipTemp);

		Utility.hexDump(b);

		Assert.assertEquals(Utility.hexDump(b), 12, Utility.readGZippedFile(gzipTemp).length);

		File zipTemp = getTempFile("tmp.zip");
		byte[] testData = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };
		Utility.createNewZipFile(zipTemp, "TestEntryName", testData);

		byte[] readZipData = Utility.getZipFileData(zipTemp, "TestEntryName");
		Assert.assertEquals(testData.length, readZipData.length);
		
		List<DirEntry> entryList = Utility.getZipFileEntries(new DirEntry(zipTemp, 0, null));
		Assert.assertEquals(1, entryList.size());
		Assert.assertEquals("TestEntryName", entryList.get(0).getName());
	}

	@Test
	public void testHexDump() {
		Assert.assertEquals("null", Utility.hexDump(null));
		Assert.assertEquals("", Utility.hexDump(new byte[0]));
		Assert.assertEquals("00000000:  41 42 43 44 45 46  ABCDEF", Utility.hexDump(new byte[] {65,66,67,68,69,70}).trim());
	}

	@Test(expected=CbmException.class)
	public void testWriteFileFail() throws Exception {
		Utility.writeFile(getTempFile("tst"), (File) null);
	}

	@Test
	public void testSetString() {
		Utility.setString(new byte[10], 0, null);
		Utility.setString(new byte[10], 0, "ABCDEF");
		Assert.assertEquals("hex","F2",  Utility.getByteStringUpperCase(242));
	}

	@Test
	public void testSortFiles() {
		Assert.assertNotNull("empty", Utility.sortFiles(new File[] {}));
		Utility.sortFiles(new File[] {new File("A")});
		Utility.sortFiles(new File[] {new File("A"), new File("B"), new File(".")});
	}

	@Test
	public void testRinseCtrlChars() {
		Assert.assertNull("null", Utility.rinseCtrlChars(null));
		Assert.assertEquals("empty", "", Utility.rinseCtrlChars(""));
		Assert.assertEquals("ctrl", "ABCD", Utility.rinseCtrlChars("\tA\nB\fC\bD"));
		Assert.assertEquals("only ctrl", "", Utility.rinseCtrlChars("\t\n\f\b"));
	}

	@Test
	public void testGetPetSciiString() throws ParseException {
		Assert.assertEquals("1", "CDEF", Utility.getPetsciiString("ABCDEFG".getBytes(), 2, 6));
		Assert.assertEquals("2", "#b\u00a4%", Utility.getPetsciiString("!\"#\u00a4%&/()=".getBytes(), 2, 6));
	}

	private byte[] getData(int size) {
		byte[] data = new byte[size];
		for (int i = 0; i < size; i++) {
			data[i] = (byte) (i & 0xff);
		}
		return data;
	}

	private File getTempFile(String suffix) throws IOException {
		File tmpFile = File.createTempFile("UnitTest_", suffix);
		tmpFile.deleteOnExit();
		return tmpFile;
	}

	@Test
	public void testTruncate() {
		Assert.assertNull("null", Utility.truncate(null, 10));
		Assert.assertEquals("empty", "", Utility.truncate("", 10));
		Assert.assertEquals("exact", "1234", Utility.truncate("1234", 4));
		Assert.assertEquals("shorter", "1234", Utility.truncate("1234", 10));
		Assert.assertEquals("longer", "12345", Utility.truncate("1234567890", 5));
	}

	@Test
	public void testGetListItem() {
		Assert.assertNull("null", Utility.getListItem(null, 0));
		Assert.assertNull("negative", Utility.getListItem(Arrays.asList(new Integer[] {1, 2, 3}), -1));
		Assert.assertNull("after end", Utility.getListItem(Arrays.asList(new Integer[] {1, 2, 3}), 3));
		Assert.assertNull("empty", Utility.getListItem(Arrays.asList(new Integer[0]), 0));
		Assert.assertEquals("first", Integer.valueOf(10), Utility.getListItem(Arrays.asList(new Integer[] {10, 20, 30}), 0));
		Assert.assertEquals("first", Integer.valueOf(30), Utility.getListItem(Arrays.asList(new Integer[] {10, 20, 30}), 2));
	}

	@Test
	public void testStringStartsWith() {
		Assert.assertFalse("empty string",	Utility.stringStartsWith(""));
		Assert.assertFalse("null string",	Utility.stringStartsWith(null));
		Assert.assertFalse("null array",	Utility.stringStartsWith("abcdefgh", (String[]) null));
		Assert.assertFalse("null starter",	Utility.stringStartsWith("abcdefgh", (String) null));
		Assert.assertFalse("empty starters",	Utility.stringStartsWith("abcdefgh", new String[0]));
		Assert.assertTrue("first",	Utility.stringStartsWith("abcdefgh", "abc"));
		Assert.assertFalse("miss 1",	Utility.stringStartsWith("abcdefgh", "bcd"));
		Assert.assertFalse("miss empties",	Utility.stringStartsWith("abcdefgh", "", "123", "456", "789", ""));
		Assert.assertTrue("first match",	Utility.stringStartsWith("abcdefgh", "abc", "123", "456", "789", ""));
		Assert.assertTrue("last match",	Utility.stringStartsWith("abcdefgh", "123", "456", "789", "abc"));
		Assert.assertTrue("full match",	Utility.stringStartsWith("abcdefgh", "123", "456", "789", "abcdefgh"));
		Assert.assertFalse("miss longer",	Utility.stringStartsWith("abcdefgh", "123", "456", "789", "abcdefghij"));
	}

	@Test
	public void testSetListItem() {
		Assert.assertNull("null list", Utility.setListItem(null, 0, "a"));
		Assert.assertEquals("negative index", 0, Utility.setListItem(new ArrayList<String>(), -1, "a").size());

		Assert.assertEquals("index 0", 1, Utility.setListItem(new ArrayList<String>(), 0, "a").size());
		Assert.assertEquals("index 1", 2, Utility.setListItem(new ArrayList<String>(), 1, "a").size());
		Assert.assertEquals("index 2", 3, Utility.setListItem(new ArrayList<String>(), 2, "a").size());

		ArrayList<String> list = new ArrayList<>();

		Assert.assertEquals("index -1", 0, Utility.setListItem(list, -1, "a").size());
		Assert.assertEquals("index 3", 4, Utility.setListItem(list, 3, "c").size());
		Assert.assertEquals("index 0", 4, Utility.setListItem(list, 0, "a").size());
		Assert.assertEquals("index 10", 11, Utility.setListItem(list, 10, "a").size());
	}

	@Test
	public void testMakeList() {
		Assert.assertEquals("null", 0, Utility.makeList((String[])null).size());
		Assert.assertEquals("empty", 0, Utility.makeList().size());
		Assert.assertEquals("1", 1, Utility.makeList("a").size());
		Assert.assertEquals("2", 2, Utility.makeList("a", "b").size());
		Assert.assertEquals("3", 3, Utility.makeList("a", "b", "c").size());
	}

	@Test
	public void testCloneList() {
		Assert.assertEquals("null", 0, Utility.cloneList((List<String>)null).size());
		Assert.assertEquals("1", 1, Utility.cloneList(Arrays.asList("a")).size());
		Assert.assertEquals("2", 2, Utility.cloneList(Arrays.asList("a","b")).size());

		List<String> list1 = new ArrayList<>();
		list1.add("a");
		list1.add("b");
		list1.add("c");

		List<String> list2 = Utility.cloneList(list1);
		Assert.assertEquals("size", list1.size(), list2.size());
		Assert.assertEquals("size", list1, list2);
		Assert.assertNotSame("equivalence test", list1, list2);
	}

	@Test
	public void testIsOneOf() {
		Assert.assertFalse("both null", Utility.isOneOf((String) null, (String[]) null));
		Assert.assertFalse("straw null", Utility.isOneOf(null, new String[] {"1"}));
		Assert.assertFalse("haystack null", Utility.isOneOf("", (String[]) null));
		Assert.assertFalse("absent", Utility.isOneOf("2", new String[] {"1", "3", "4"}));
		Assert.assertTrue("present", Utility.isOneOf("2", new String[] {"1", "2", "3", "4"}));
	}

	@Test
	public void testRepeat() {
		Assert.assertNull("null", Utility.repeat((String) null, 5));
		Assert.assertEquals("empty", "", Utility.repeat("", 5));
		Assert.assertEquals("one", "a", Utility.repeat("a", 1));
		Assert.assertEquals("5x1", "aaaaa", Utility.repeat("a", 5));
		Assert.assertEquals("5x2", "1212121212", Utility.repeat("12", 5));
	}

	/** PETSCII as shown in the C64 font, and as typed on the C64 keyboard. */
	@Test
	public void testPetsciiCharacters() {
		Assert.assertEquals("letter", 'A', Utility.getCbmFontChar(0x41));
		Assert.assertEquals("graphic of a shifted letter", 'a', Utility.getCbmFontChar(0xc1));
		Assert.assertEquals("control code", '.', Utility.getCbmFontChar(0x0d));
		Assert.assertEquals("control code", '.', Utility.getCbmFontChar(0x93));
		Assert.assertEquals("shifted space", ' ', Utility.getCbmFontChar(0xa0));
		Assert.assertEquals("left arrow in the C64 font", '_', Utility.getCbmFontChar(0x5f));
		Assert.assertEquals("pi in the C64 font", '~', Utility.getCbmFontChar(0xff));
		Assert.assertEquals("pi in the C64 font", '~', Utility.getCbmFontChar(0xde));
		Assert.assertEquals("letter", 0x41, Utility.getPetsciiOfTyped('a'));
		Assert.assertEquals("shifted letter", 0xda, Utility.getPetsciiOfTyped('Z'));
		Assert.assertEquals("digit", 0x39, Utility.getPetsciiOfTyped('9'));
		Assert.assertEquals("at", 0x40, Utility.getPetsciiOfTyped('@'));
		Assert.assertEquals("pound", 0x5c, Utility.getPetsciiOfTyped('\u00a3'));
		Assert.assertEquals("up arrow", 0x5e, Utility.getPetsciiOfTyped('\u2191'));
		Assert.assertEquals("left arrow", 0x5f, Utility.getPetsciiOfTyped('_'));
		Assert.assertEquals("pi", 0xff, Utility.getPetsciiOfTyped('\u03c0'));
		Assert.assertEquals("no key", -1, Utility.getPetsciiOfTyped('{'));
		Assert.assertEquals("no key", -1, Utility.getPetsciiOfTyped('\n'));
	}

	/**
	 * File names show ← ($5F) as _ and π ($FF and $DE) as ~, the characters of the C64 font, and are written back
	 * with the PETSCII codes which show the same characters.
	 */
	@Test
	public void testPetsciiNames() {
		Assert.assertEquals("one character for each code", 256, Utility.PETSCII_TABLE.length);
		Assert.assertEquals("left arrow", '_', Utility.PETSCII_TABLE[0x5f]);
		Assert.assertEquals("pi", '~', Utility.PETSCII_TABLE[0xff]);
		Assert.assertEquals("pi", '~', Utility.PETSCII_TABLE[0xde]);
		Assert.assertEquals("bar at the bottom", 0xa4, Utility.PETSCII_TABLE[0xa4]);
		Assert.assertArrayEquals("left arrow, pi, graphic, bar", new byte[] { 'A', 0x5f, (byte) 0xde, (byte) 0xc1, (byte) 0xa4 },
				Utility.getPetsciiName("A_~a\u00a4"));
		Assert.assertArrayEquals("no PETSCII code", new byte[] { '?' }, Utility.getPetsciiName("\u00e9"));
		for (int petscii = 0x20; petscii < 0x100; petscii++) {
			if (petscii < 0x80 || petscii >= 0xa0) {
				var shown = String.valueOf((char) Utility.PETSCII_TABLE[petscii]);
				var written = Utility.getPetsciiName(shown)[0] & 0xff;
				Assert.assertEquals("$" + Integer.toHexString(petscii) + " shows like it", shown,
						String.valueOf((char) Utility.PETSCII_TABLE[written]));
			}
		}
	}

	/** Opening something needs room for it and a copy in the heap, or the message says how to start with more. */
	@Test
	public void testCheckHeapFor() throws Exception {
		Utility.checkHeapFor(100L << 20, 200L << 20, "ok.adf");
		var e = Assert.assertThrows(CbmException.class, () -> Utility.checkHeapFor(200L << 20, 300L << 20, "HD1.adf"));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("HD1.adf is 200 MB, but only 300 MB of the Java heap is free"));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("-Xmx") && e.getMessage().contains("DROID64_HEAP="));
		var huge = Assert.assertThrows("larger than an array, whatever the heap", CbmException.class,
				() -> Utility.checkHeapFor(12L << 30, 64L << 30, "video.mp4"));
		Assert.assertTrue(huge.getMessage(), huge.getMessage().startsWith("video.mp4 is 12288 MB, which is too large to read into memory."));
	}

	/** The size of a GZIP file is in its last bytes, and the data is read whole, also when the size is wrong. */
	@Test
	public void testGZippedSize() throws Exception {
		var data = new byte[70000];
		new java.util.Random(1).nextBytes(data);
		var file = java.io.File.createTempFile("size", ".gz");
		file.deleteOnExit();
		try (var out = new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(file))) {
			out.write(data);
		}
		Assert.assertEquals(70000, Utility.getGZippedSize(file));
		Assert.assertArrayEquals(data, Utility.readGZippedFile(file));
		// A file of two parts, where the last bytes have the size of the last part
		var parts = java.io.File.createTempFile("parts", ".gz");
		parts.deleteOnExit();
		try (var out = new java.io.FileOutputStream(parts)) {
			for (int part = 0; part < 2; part++) {
				var gz = new java.util.zip.GZIPOutputStream(out);
				gz.write(data, part * 60000, part == 0 ? 60000 : 10000);
				gz.finish();
			}
		}
		Assert.assertEquals("the last part", 10000, Utility.getGZippedSize(parts));
		Assert.assertArrayEquals("all of the data", data, Utility.readGZippedFile(parts));
		var tiny = java.io.File.createTempFile("tiny", ".gz");
		tiny.deleteOnExit();
		Assert.assertEquals("too short", -1, Utility.getGZippedSize(tiny));
	}
}
