package droid64.gui;

import java.nio.file.Files;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BrowserSupportTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	@Test
	public void testImportFileReplaces() throws Exception {
		var from = tmp.newFolder("str");
		var to = tmp.newFolder("files");
		var upload = new java.io.File(from, "games.d64");
		Files.write(upload.toPath(), new byte[] { 1, 2 });
		Files.write(new java.io.File(to, "games.d64").toPath(), new byte[] { 9 });
		Assert.assertTrue("copied", BrowserSupport.importFile(upload, to));
		Assert.assertArrayEquals("replaced", new byte[] { 1, 2 }, Files.readAllBytes(new java.io.File(to, "games.d64").toPath()));
	}

	@Test
	public void testImportUploadRefusesPaths() {
		for (var name : new String[] { "", ".", "..", "../x.d64", "a/b.d64", null }) {
			Assert.assertFalse(String.valueOf(name), BrowserSupport.importUpload(name));
		}
	}

	@Test
	public void testImportMissingFile() {
		Assert.assertFalse(BrowserSupport.importFile(new java.io.File(tmp.getRoot(), "missing.d64"), tmp.getRoot()));
	}

	@Test
	public void testDescribeChangesWithContents() throws Exception {
		var folder = tmp.newFolder("watched");
		String empty = BrowserSupport.describe(folder);
		Files.write(new java.io.File(folder, "a.d64").toPath(), new byte[] { 1 });
		String one = BrowserSupport.describe(folder);
		Assert.assertNotEquals("added", empty, one);
		Assert.assertEquals("unchanged", one, BrowserSupport.describe(folder));
		Assert.assertEquals("missing folder", "", BrowserSupport.describe(new java.io.File(folder, "none")));
	}

	@Test
	public void testDeleteOldFontFiles() throws Exception {
		var folder = tmp.newFolder("files");
		var old = new java.io.File(folder, "+~JF123.tmp");
		var current = new java.io.File(folder, "+~JF456.tmp");
		var image = new java.io.File(folder, "games.d64");
		for (var f : new java.io.File[] { old, current, image }) {
			Files.write(f.toPath(), new byte[] { 1 });
		}
		Assert.assertTrue(old.setLastModified(1_000_000L));
		Assert.assertTrue(image.setLastModified(1_000_000L));
		Assert.assertEquals("deleted", 1, BrowserSupport.deleteOldFontFiles(folder, 2_000_000L));
		Assert.assertFalse("old copy", old.exists());
		Assert.assertTrue("copy in use", current.exists());
		Assert.assertTrue("other files", image.exists());
	}

	@Test
	public void testEmulatorSystem() {
		Assert.assertEquals("c64", BrowserSupport.getEmulatorSystem("x64"));
		Assert.assertEquals("c64", BrowserSupport.getEmulatorSystem("/opt/vice/bin/x64sc"));
		Assert.assertEquals("c128", BrowserSupport.getEmulatorSystem("C:\\VICE\\x128.exe".replace('\\', '/')));
		Assert.assertEquals("vic20", BrowserSupport.getEmulatorSystem("xvic"));
		Assert.assertNull("not an emulator", BrowserSupport.getEmulatorSystem("d64copy"));
		Assert.assertNull("no command", BrowserSupport.getEmulatorSystem(null));
	}
}
