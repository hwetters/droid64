package droid64.d64;

import org.junit.Assert;
import org.junit.Test;

import droid64.d64.ADF.EntryType;

public class AdfFileTest {

	private static final String STARTUP_SEQUENCE = "Startup-Sequence";

	@Test
	public void testEquals() {
		var file = newFile(STARTUP_SEQUENCE, EntryType.FILE);
		Assert.assertEquals("itself", file, file);
		Assert.assertEquals("a copy", new AdfFile(file), file);
		Assert.assertEquals("the same hash code", new AdfFile(file).hashCode(), file.hashCode());
		Assert.assertNotEquals("another name", newFile("Shell-Startup", EntryType.FILE), file);
		Assert.assertNotEquals("a folder", newFile(STARTUP_SEQUENCE, EntryType.DIRECTORY), file);
	}

	@Test
	public void testNotEqualToOtherTypes() {
		var file = newFile(STARTUP_SEQUENCE, EntryType.FILE);
		// The file first, so its equals() is called
		Assert.assertNotEquals("null", file, null);
		// Declared as Object, as equals() takes any object
		Object name = STARTUP_SEQUENCE;
		Assert.assertNotEquals("a string", file, name);
		var cbmFile = new CbmFile();
		cbmFile.setName(STARTUP_SEQUENCE);
		Assert.assertNotEquals("a CBM file", file, cbmFile);
	}

	/**
	 * The protection bits are listed like AmigaDOS does: hold, script, pure and archive when they are set, and read,
	 * write, execute and delete when their bits are clear.
	 */
	@Test
	public void testProtectionString() {
		Assert.assertEquals("a normal file", "----rwed", AdfFile.getProtectionString(0));
		Assert.assertEquals("a script", "-s--rwed", AdfFile.getProtectionString(0x40));
		Assert.assertEquals("pure and archived", "--parwed", AdfFile.getProtectionString(0x30));
		Assert.assertEquals("nothing allowed", "--------", AdfFile.getProtectionString(0x0f));
		Assert.assertEquals("not deletable", "----rwe-", AdfFile.getProtectionString(0x01));
		Assert.assertEquals("all set", "hspa----", AdfFile.getProtectionString(0xff));
	}

	/**
	 * In the list of an Amiga disk, the attributes of files and directories are their protection bits, and a
	 * directory has Dir as its size. A partition of a hard disk shows its file system.
	 */
	@Test
	public void testDirEntries() {
		var file = newFile(STARTUP_SEQUENCE, EntryType.FILE);
		file.setFileType(FileType.FILE);
		file.setProtection(0x40);
		file.setSizeInBytes(1754);
		var fileEntry = new DirEntry(file, 1, null);
		Assert.assertEquals("-s--rwed", fileEntry.getFlags());
		Assert.assertFalse(fileEntry.isAmigaDirectory());
		Assert.assertEquals(1754, fileEntry.getBlocks());

		var dir = newFile("C", EntryType.DIRECTORY);
		dir.setFileType(FileType.DIR);
		dir.setProtection(0);
		var dirEntry = new DirEntry(dir, 2, null);
		Assert.assertEquals("----rwed", dirEntry.getFlags());
		Assert.assertTrue(dirEntry.isAmigaDirectory());

		var partition = newFile("DH0", EntryType.PARTITION);
		partition.setFileType(FileType.DIR);
		partition.setFileSystem("DOS1");
		var partitionEntry = new DirEntry(partition, 3, null);
		Assert.assertEquals("DOS1", partitionEntry.getFlags());
		Assert.assertFalse("a partition has a size", partitionEntry.isAmigaDirectory());

		var copy = new AdfFile(file);
		Assert.assertEquals(0x40, copy.getProtection());
		Assert.assertNull(copy.getFileSystem());
	}

	private static AdfFile newFile(String name, EntryType type) {
		var file = new AdfFile();
		file.setName(name);
		file.setEntryType(type);
		return file;
	}
}
