package droid64.d64;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.Assert;
import org.junit.Test;

/** RAR5 archives, made with rar -ma5: plain, with a password, and with encrypted headers (-hp). */
public class RarTest {

	private static final String PASSWORD = "S3cr3t";
	private static final byte[] HELLO = "Hello, RAR5!".getBytes(StandardCharsets.ISO_8859_1);
	private static final byte[] NUMBERS = IntStream.rangeClosed(1, 2000).mapToObj(i -> i + "\n")
			.collect(Collectors.joining()).getBytes(StandardCharsets.ISO_8859_1);

	@Test
	public void testRar5() throws Exception {
		var file = resource("rar5.rar");
		Assert.assertFalse("no password", Utility.hasRarPassword(file));
		checkEntries(file, null);
	}

	@Test
	public void testRar5Password() throws Exception {
		var file = resource("rar5-password.rar");
		Assert.assertTrue("password", Utility.hasRarPassword(file));
		checkEntries(file, PASSWORD);
	}

	@Test
	public void testRar5EncryptedHeaders() throws Exception {
		var file = resource("rar5-headers.rar");
		// Not even the names can be read without the password
		Assert.assertTrue("password", Utility.hasRarPassword(file));
		checkEntries(file, PASSWORD);
	}

	@Test(expected = CbmException.class)
	public void testRar5WrongPassword() throws Exception {
		Utility.getRarFileEntries(new DirEntry(resource("rar5-headers.rar"), 0, null), "wrong");
	}

	private static void checkEntries(File file, String password) throws CbmException {
		var entries = Utility.getRarFileEntries(new DirEntry(file, 0, null), password);
		Assert.assertEquals("names", "hello.txt,sub,sub/numbers.txt",
				entries.stream().map(DirEntry::getName).sorted().collect(Collectors.joining(",")));
		for (var entry : entries) {
			if (entry.getName().equals("hello.txt")) {
				Assert.assertArrayEquals("hello.txt", HELLO, Utility.getRarFileData(file, entry, password));
			} else if (entry.getName().equals("sub/numbers.txt")) {
				Assert.assertArrayEquals("compressed", NUMBERS, Utility.getRarFileData(file, entry, password));
			} else {
				Assert.assertTrue("folder", ArchiveListing.isFolder(entry));
			}
		}
	}

	private static File resource(String name) throws Exception {
		return new File(RarTest.class.getResource("/droid64/d64/" + name).toURI());
	}

	/** Without encrypted headers a wrong password can be listed with, so only reading a file makes it remembered. */
	@Test
	public void testOnlyWorkingPasswordIsRemembered() throws Exception {
		var file = java.io.File.createTempFile("password", ".rar");
		file.deleteOnExit();
		java.nio.file.Files.copy(resource("rar5-password.rar").toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		var entries = Utility.getRarFileEntries(new DirEntry(file, 0, null), "wrong");
		Assert.assertNull("listed only", Utility.getArchivePassword(file));
		var hello = entries.stream().filter(e -> e.getName().equals("hello.txt")).findFirst().orElseThrow();
		Assert.assertThrows(CbmException.class, () -> Utility.getRarFileData(file, hello, "wrong"));
		Assert.assertNull("failed", Utility.getArchivePassword(file));
		Assert.assertArrayEquals(HELLO, Utility.getRarFileData(file, hello, PASSWORD));
		Assert.assertEquals(PASSWORD, Utility.getArchivePassword(file));
	}

	/** A password which works is kept when reading fails for another reason. */
	@Test
	public void testPasswordIsKeptAfterOtherFailure() throws Exception {
		var file = java.io.File.createTempFile("kept", ".rar");
		file.deleteOnExit();
		java.nio.file.Files.copy(resource("rar5-password.rar").toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		Utility.getRarFileData(file, "hello.txt", PASSWORD, new java.io.ByteArrayOutputStream());
		Assert.assertEquals(PASSWORD, Utility.getArchivePassword(file));
		Assert.assertThrows(CbmException.class, () -> Utility.getRarFileData(file, "missing.txt", PASSWORD, new java.io.ByteArrayOutputStream()));
		Assert.assertEquals(PASSWORD, Utility.getArchivePassword(file));
	}
}
