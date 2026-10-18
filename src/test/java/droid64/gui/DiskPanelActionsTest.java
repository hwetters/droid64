package droid64.gui;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.swing.JComboBox;
import javax.swing.JFormattedTextField;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JTable;
import javax.swing.TransferHandler;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.CbmFile;
import droid64.d64.DirEntry;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FileType;
import droid64.d64.Utility;

/** What the user does in a disk panel: keys, opening and leaving images, folders and archives, and the dialogs. */
public class DiskPanelActionsTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private MainPanel mainPanel;
	private DiskPanel panel;
	private JTable table;
	private DialogDriver dialogs;
	private Boolean useDatabase;

	@Before
	public void setUp() {
		useDatabase = Setting.USE_DB.getBoolean();
		Setting.USE_DB.set(Boolean.FALSE);
		var frame = new JFrame();
		frame.setVisible(false);
		mainPanel = new MainPanel(frame);
		panel = mainPanel.getLeftDiskPanel();
		table = DialogDriver.find(panel, JTable.class).get(0);
		dialogs = new DialogDriver();
	}

	@After
	public void tearDown() {
		dialogs.close();
		Setting.USE_DB.set(useDatabase);
	}

	/**
	 * The items of the Disk menu of a panel can only be used where they work, like the buttons: a T64 has no BAM, and
	 * files of the file system can be renamed but not the disk.
	 */
	@Test(timeout = 30000)
	public void testDiskMenuItemsLikeButtons() throws Exception {
		var menu = panel.createDiskImageMenu(Resources.DROID64_MENU_DISK_1, "1");
		var other = mainPanel.getRightDiskPanel();
		other.loadLocalDirectory(tmp.getRoot(), null);

		panel.openPath(image("menu.d64", "AAA").getPath());
		assertMenu(menu, true, true, true, true);

		var t64 = new File(tmp.getRoot(), "menu.t64");
		Assert.assertTrue(DiskImageType.T64.getInstance(new StringOutputStream()).saveNewImage(t64, "TAPE", "01"));
		panel.openPath(t64.getPath());
		Assert.assertTrue(panel.isImageLoaded());
		assertMenu(menu, false, true, true, true);

		panel.loadLocalDirectory(tmp.getRoot(), null);
		assertMenu(menu, false, false, true, true);

		// Nothing can be copied to an archive in the other panel
		var zip = new File(tmp.getRoot(), "menu.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("readme.txt"));
			out.write("hello".getBytes());
		}
		other.openPath(zip.getPath());
		Assert.assertTrue(other.hasArchiveLoaded());
		Assert.assertFalse("copy", item(menu, Resources.DROID64_MENU_DISK_COPYFILE, true).isEnabled());
	}

	/** Open the menu, and check its items for the BAM, renaming the disk, renaming and deleting files, and copying */
	private void assertMenu(javax.swing.JMenu menu, boolean bam, boolean renameDisk, boolean files, boolean copy) {
		Assert.assertEquals("show BAM", bam, item(menu, Resources.DROID64_MENU_DISK_SHOWBAM, true).isEnabled());
		Assert.assertEquals("rename disk", renameDisk, item(menu, Resources.DROID64_MENU_DISK_RENAMEDISK, false).isEnabled());
		Assert.assertEquals("rename file", files, item(menu, Resources.DROID64_MENU_DISK_RENAMEFILE, false).isEnabled());
		Assert.assertEquals("delete file", files, item(menu, Resources.DROID64_MENU_DISK_DELETEFILE, false).isEnabled());
		Assert.assertEquals("copy", copy, item(menu, Resources.DROID64_MENU_DISK_COPYFILE, false).isEnabled());
		Assert.assertTrue("view", item(menu, Resources.DROID64_MENU_DISK_VIEWHEX, false).isEnabled());
	}

	/** @return the item of the menu, after opening the menu when asked to */
	private static JMenuItem item(javax.swing.JMenu menu, String key, boolean open) {
		if (open) {
			for (var listener : menu.getMenuListeners()) {
				listener.menuSelected(new javax.swing.event.MenuEvent(menu));
			}
		}
		for (var component : menu.getMenuComponents()) {
			if (component instanceof JMenuItem && key.equals(((JMenuItem) component).getActionCommand())) {
				return (JMenuItem) component;
			}
		}
		throw new AssertionError(key + " not in the menu");
	}

	/** Files are moved up and down in the directory of an image. */
	@Test(timeout = 30000)
	public void testMoveFiles() throws Exception {
		var image = image("move.d64", "AAA", "BBB", "CCC");
		panel.openPath(image.getPath());
		Assert.assertEquals("AAA,BBB,CCC", names());
		panel.setSelectedRow(panel.getRow("BBB"));
		panel.moveFile(true);
		Assert.assertEquals("BBB,AAA,CCC", names());
		panel.setSelectedRow(panel.getRow("BBB"));
		panel.moveFile(false);
		panel.setSelectedRow(panel.getRow("BBB"));
		panel.moveFile(false);
		Assert.assertEquals("AAA,CCC,BBB", names());
		panel.setSelectedRow(panel.getRow("BBB"));
		panel.moveFile(false);
		Assert.assertEquals("already last", "AAA,CCC,BBB", names());
	}

	/** The keys of the file table: open with Enter or right, leave with left, and move the selection. */
	@Test(timeout = 30000)
	public void testKeys() throws Exception {
		var folder = tmp.newFolder("disks");
		image("disks/keys.d64", "HELLO");
		new File(folder, "sub").mkdir();
		panel.openPath(folder.getPath());
		int imageRow = panel.getRow("keys.d64");
		Assert.assertEquals("the last row", table.getRowCount() - 1, imageRow);
		panel.setSelectedRow(imageRow);
		key(KeyEvent.VK_ENTER);
		Assert.assertTrue("opened", panel.isImageLoaded());
		Assert.assertEquals("HELLO", names());

		key(KeyEvent.VK_LEFT);
		Assert.assertFalse("left", panel.isImageLoaded());
		Assert.assertEquals("the image is selected again", imageRow, panel.getSelectedRow());

		panel.setSelectedRow(panel.getRow("sub"));
		key(KeyEvent.VK_RIGHT);
		Assert.assertTrue(panel.getCurrentPath(), panel.getCurrentPath().endsWith("sub"));
		key(KeyEvent.VK_LEFT);
		Assert.assertEquals("up again", folder.getPath(), panel.getCurrentPath());

		key(KeyEvent.VK_END);
		Assert.assertEquals(table.getRowCount() - 1, panel.getSelectedRow());
		key(KeyEvent.VK_HOME);
		Assert.assertEquals(0, panel.getSelectedRow());
		key(KeyEvent.VK_DELETE);
		Assert.assertEquals("no selection", -1, panel.getSelectedRow());
		boolean active = panel.isActive();
		key(KeyEvent.VK_TAB);
		Assert.assertNotEquals("the other panel", active, panel.isActive());
	}

	/** Left goes up through the folders of an archive, and out of it to its folder. */
	@Test(timeout = 30000)
	public void testUpThroughArchive() throws Exception {
		var d64 = image("in.d64", "HELLO");
		var zip = new File(tmp.getRoot(), "pack.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("a/b/in.d64"));
			out.write(Files.readAllBytes(d64.toPath()));
		}
		panel.openPath(zip.getPath() + "/a/b/in.d64");
		Assert.assertTrue(panel.isImageLoaded());
		key(KeyEvent.VK_LEFT);
		Assert.assertTrue("the folder in the archive", panel.hasArchiveLoaded());
		Assert.assertEquals(zip.getAbsolutePath() + "/a/b", panel.getCurrentPath());
		key(KeyEvent.VK_LEFT);
		key(KeyEvent.VK_LEFT);
		Assert.assertEquals("the top of the archive", "a", names());
		key(KeyEvent.VK_LEFT);
		Assert.assertFalse("out of the archive", panel.hasArchiveLoaded());
		Assert.assertEquals("the archive is selected", panel.getRow("pack.zip"), panel.getSelectedRow());
	}

	/** A partition of a D81 is opened like a folder, and left with left. */
	@Test(timeout = 30000)
	public void testPartition() throws Exception {
		var file = new File(tmp.getRoot(), "part.d81");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "PARTS", "01"));
		var d81 = DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		Assert.assertNotNull(d81.makedir("GAMES", 120, "02"));
		Assert.assertTrue(d81.save());
		panel.openPath(file.getPath());
		panel.doubleClickedRow(panel.getRow("GAMES"));
		Assert.assertTrue("in the partition", panel.getCurrentPath().contains("GAMES"));
		Assert.assertEquals("an empty partition", "", names());
		key(KeyEvent.VK_LEFT);
		Assert.assertEquals("back on the disk", "GAMES", names());
		Assert.assertTrue(panel.isImageLoaded());
	}

	/**
	 * A partition copied to the other panel, where a partition is open, is put in that partition. It is shown there,
	 * and can be opened, with its files.
	 */
	@Test(timeout = 30000)
	public void testCopyPartitionIntoOpenPartition() throws Exception {
		var console = new StringOutputStream();
		var source = new File(tmp.getRoot(), "source.d81");
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(source, "SOURCE", "01"));
		var d81 = (droid64.d64.D81) DiskImage.getDiskImage(source, console);
		d81.readBAM();
		d81.readDirectory();
		var games = d81.makedir("GAMES", 120, "02");
		Assert.assertTrue(d81.save());
		d81 = (droid64.d64.D81) DiskImage.getDiskImage(source, console);
		d81.readBAM();
		d81.readDirectory();
		d81.readPartition(games.getTrack(), 0, games.getSizeInBlocks());
		d81.readBAM();
		d81.setParent(d81.getPartitionFile(games.getTrack()));
		var hello = new CbmFile();
		hello.setName("HELLO");
		hello.setNameAsBytes("HELLO".getBytes());
		hello.setFileType(FileType.PRG);
		Assert.assertTrue(d81.saveFile(hello, false, new byte[] { 1, 8, 0x60 }));
		Assert.assertTrue(d81.save());

		var dest = new File(tmp.getRoot(), "dest.d81");
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(dest, "DEST", "01"));
		var image = DiskImage.getDiskImage(dest, console);
		image.readBAM();
		image.readDirectory();
		Assert.assertNotNull(image.makedir("BIG", 40 * 10, "03"));
		Assert.assertTrue(image.save());

		var other = mainPanel.getRightDiskPanel();
		other.openPath(dest.getPath());
		other.doubleClickedRow(other.getRow("BIG"));
		Assert.assertTrue("in BIG", other.getCurrentPath().contains("BIG"));
		panel.openPath(source.getPath());
		panel.setSelectedRow(panel.getRow("GAMES"));
		panel.copyFile();

		Assert.assertTrue("still in BIG: " + other.getCurrentPath(), other.getCurrentPath().contains("BIG"));
		Assert.assertTrue("the copy is in BIG", other.getRow("GAMES") >= 0);
		other.doubleClickedRow(other.getRow("GAMES"));
		Assert.assertTrue("in GAMES", other.getCurrentPath().contains("GAMES"));
		Assert.assertTrue("its file", other.getRow("HELLO") >= 0);
		// A reload, like after a copy to it, stays in the partition in BIG
		other.reloadDiskImage(true);
		Assert.assertTrue("still in GAMES: " + other.getCurrentPath(), other.getCurrentPath().endsWith("/GAMES"));
		Assert.assertTrue("its file", other.getRow("HELLO") >= 0);
	}

	/**
	 * A copy into an image which has a file with the name asks first. Skip keeps the file there, and Overwrite all
	 * replaces both files with one question, without leaving two files with a name.
	 */
	@Test(timeout = 30000)
	public void testCopyIntoImageAsksBeforeOverwriting() throws Exception {
		var other = mainPanel.getRightDiskPanel();
		other.openPath(image("dest.d64", "AAA", "CCC").getPath());
		panel.openPath(image("source.d64", "AAA", "BBB").getPath());
		selectRows("AAA", "BBB");
		dialogs.then(DialogDriver.press(OverwriteQuestion.SKIP));
		panel.copyFile();
		Assert.assertEquals("asked once", 1, dialogs.titles().size());
		Assert.assertEquals("AAA skipped, BBB copied", "AAA,BBB,CCC", sortedNames(other));

		selectRows("AAA", "BBB");
		dialogs.then(DialogDriver.press(OverwriteQuestion.OVERWRITE_ALL));
		panel.copyFile();
		Assert.assertEquals("asked once for both", 2, dialogs.titles().size());
		Assert.assertEquals("replaced, not added", "AAA,BBB,CCC", sortedNames(other));
		var image = DiskImage.getDiskImage(new File(tmp.getRoot(), "dest.d64"), new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("the old blocks are free", Integer.valueOf(0), image.validate(new java.util.ArrayList<>()));

		// The same image in both panels: a file isn't copied onto itself
		panel.openPath(new File(tmp.getRoot(), "dest.d64").getPath());
		selectRows("AAA");
		panel.copyFile();
		Assert.assertEquals("not asked", 2, dialogs.titles().size());
		Assert.assertEquals("not copied", "AAA,BBB,CCC", sortedNames(other));
	}

	/**
	 * A REL file from a folder, without the record length of a .r00 file, asks for it with a guess, and is saved
	 * with side sectors. Cancelling skips it.
	 */
	@Test(timeout = 30000)
	public void testCopyRelFileAsksForRecordLength() throws Exception {
		var from = tmp.newFolder("rel");
		var data = new byte[40];
		System.arraycopy("RECORD ONE".getBytes(), 0, data, 0, 10);
		data[20] = (byte) 0xff;
		data[30] = (byte) 0xff;
		Files.write(new File(from, "people.rel").toPath(), data);
		var other = mainPanel.getRightDiskPanel();
		other.openPath(image("rel.d64").getPath());
		panel.loadLocalDirectory(from, null);

		selectRows("people.rel");
		dialogs.then(window -> {
			var guess = DialogDriver.find(window, javax.swing.JTextField.class).get(0).getText();
			Assert.assertEquals("the guess", "10", guess);
			DialogDriver.pressOk().accept(window);
		});
		panel.copyFile();
		var image = DiskImage.getDiskImage(new File(tmp.getRoot(), "rel.d64"), new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("one file", 1, image.getFilesUsedCount());
		Assert.assertEquals("REL", FileType.REL, image.getCbmFile(0).getFileType());
		Assert.assertEquals("record length", 10, image.getCbmFile(0).getRecordLength());
		Assert.assertEquals("valid", Integer.valueOf(0), image.validate(new java.util.ArrayList<>()));

		// Cancelled: not copied, and not asked whether to overwrite
		selectRows("people.rel");
		panel.copyFile();
		Assert.assertEquals("asked twice", 2, dialogs.titles().size());
		Assert.assertEquals("still one file", 1, other.getDirEntries().filter(e -> !"..".equals(e.getName())).count());
	}

	/**
	 * Files are copied to a CP/M disk with CP/M names, and the copy asks before overwriting one. Files can be
	 * deleted and renamed there, but the disk can't be renamed.
	 */
	@Test(timeout = 30000)
	public void testCopyToCpmDisk() throws Exception {
		var from = tmp.newFolder("cpmfiles");
		Files.write(new File(from, "hello.txt").toPath(), "Hello".getBytes());
		var cpm = new File(tmp.getRoot(), "cpm.d71");
		Assert.assertTrue(DiskImageType.D71_CPM.getInstance(new StringOutputStream()).saveNewImage(cpm, "CPM", "65"));
		var other = mainPanel.getRightDiskPanel();
		other.openPath(cpm.getPath());
		Assert.assertTrue("files can be written", other.canWriteFiles());
		Assert.assertFalse("but not the disk", other.isWritableImageLoaded());
		panel.loadLocalDirectory(from, null);

		selectRows("hello.txt");
		panel.copyFile();
		Assert.assertEquals("a CP/M name", "HELLO.TXT", other.getDirEntries().map(DirEntry::getName).collect(Collectors.joining(",")));
		selectRows("hello.txt");
		dialogs.then(DialogDriver.press(OverwriteQuestion.OVERWRITE));
		panel.copyFile();
		Assert.assertEquals("asked", 1, dialogs.titles().size());
		Assert.assertEquals("overwritten, not added", "HELLO.TXT", other.getDirEntries().map(DirEntry::getName).collect(Collectors.joining(",")));
		var image = DiskImage.getDiskImage(cpm, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("saved", 1, image.getFilesUsedCount());
		Assert.assertEquals("valid", Integer.valueOf(0), image.validate(new java.util.ArrayList<>()));
	}

	/**
	 * Files are copied to an ADF disk with their names as they are, and the copy asks before overwriting one, also
	 * when only the case differs. The disk can be renamed and get directories.
	 */
	@Test(timeout = 30000)
	public void testCopyToAdfDisk() throws Exception {
		var from = tmp.newFolder("amigafiles");
		Files.write(new File(from, "Hello World.txt").toPath(), "Hello".getBytes());
		var adf = new File(tmp.getRoot(), "new.adf");
		Assert.assertTrue(DiskImageType.ADF.getInstance(new StringOutputStream()).saveNewImage(adf, "Empty", "DOS1"));
		var other = mainPanel.getRightDiskPanel();
		other.openPath(adf.getPath());
		Assert.assertTrue("files can be written", other.canWriteFiles());
		Assert.assertTrue("the disk can be renamed", other.canRenameDisk());
		Assert.assertTrue("directories can be made", other.supportsDirectories());
		panel.loadLocalDirectory(from, null);

		selectRows("Hello World.txt");
		panel.copyFile();
		Assert.assertEquals("the name as it is", "Hello World.txt", other.getDirEntries().map(DirEntry::getName).collect(Collectors.joining(",")));
		Files.write(new File(from, "Hello World.txt").toPath(), "Bye".getBytes());
		selectRows("Hello World.txt");
		dialogs.then(DialogDriver.press(OverwriteQuestion.OVERWRITE));
		panel.copyFile();
		Assert.assertEquals("asked", 1, dialogs.titles().size());
		var image = DiskImage.getDiskImage(adf, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("overwritten, not added", 1, image.getFilesUsedCount());
		Assert.assertArrayEquals("Bye".getBytes(), image.getFileData(0));
	}

	/** Without the setting to ask, a copy overwrites a file with the same name. */
	@Test(timeout = 30000)
	public void testCopyOverwritesWithoutAsking() throws Exception {
		var ask = Setting.ASK_OVERWRITE.getBoolean();
		try {
			Setting.ASK_OVERWRITE.set(Boolean.FALSE);
			var from = tmp.newFolder("from");
			var to = tmp.newFolder("to");
			Files.write(new File(from, "a.txt").toPath(), "new a".getBytes());
			Files.write(new File(to, "a.txt").toPath(), "old a".getBytes());
			mainPanel.getRightDiskPanel().loadLocalDirectory(to, null);
			panel.loadLocalDirectory(from, null);
			selectRows("a.txt");
			panel.copyFile();
			Assert.assertTrue("not asked", dialogs.titles().isEmpty());
			Assert.assertEquals("overwritten", "new a", read(new File(to, "a.txt")));
		} finally {
			Setting.ASK_OVERWRITE.set(ask);
		}
	}

	/**
	 * A copy to a folder with a file of the name asks first: Skip keeps it, Overwrite replaces it, and Cancel stops the
	 * copy. A file isn't copied onto itself, which would empty it.
	 */
	@Test(timeout = 30000)
	public void testCopyToFolderAsksBeforeOverwriting() throws Exception {
		var from = tmp.newFolder("from");
		var to = tmp.newFolder("to");
		Files.write(new File(from, "a.txt").toPath(), "new a".getBytes());
		Files.write(new File(from, "b.txt").toPath(), "new b".getBytes());
		Files.write(new File(to, "a.txt").toPath(), "old a".getBytes());
		Files.write(new File(to, "b.txt").toPath(), "old b".getBytes());
		var other = mainPanel.getRightDiskPanel();
		other.loadLocalDirectory(to, null);
		panel.loadLocalDirectory(from, null);

		selectRows("a.txt", "b.txt");
		dialogs.then(DialogDriver.press(OverwriteQuestion.SKIP)).then(DialogDriver.press(OverwriteQuestion.OVERWRITE));
		panel.copyFile();
		Assert.assertEquals("skipped", "old a", read(new File(to, "a.txt")));
		Assert.assertEquals("overwritten", "new b", read(new File(to, "b.txt")));

		Files.write(new File(to, "b.txt").toPath(), "old b".getBytes());
		selectRows("a.txt", "b.txt");
		dialogs.then(DialogDriver.press(OverwriteQuestion.CANCEL));
		panel.copyFile();
		Assert.assertEquals("asked three times", 3, dialogs.titles().size());
		Assert.assertEquals("cancelled", "old a", read(new File(to, "a.txt")));
		Assert.assertEquals("not copied after the cancel", "old b", read(new File(to, "b.txt")));

		// The same folder in both panels: the copy fails, and doesn't empty the file
		other.loadLocalDirectory(from, null);
		panel.loadLocalDirectory(from, null);
		panel.setSelectedRow(panel.getRow("a.txt"));
		panel.copyFile();
		Assert.assertEquals("not asked", 3, dialogs.titles().size());
		Assert.assertEquals("not emptied", "new a", read(new File(from, "a.txt")));
	}

	private void selectRows(String... names) {
		table.clearSelection();
		for (var name : names) {
			int row = panel.getRow(name);
			Assert.assertTrue(name, row >= 0);
			table.addRowSelectionInterval(row, row);
		}
	}

	private static String sortedNames(DiskPanel diskPanel) {
		return diskPanel.getDirEntries().map(DirEntry::getName).filter(n -> !"..".equals(n)).sorted()
				.collect(Collectors.joining(","));
	}

	private static String read(File file) throws java.io.IOException {
		return new String(Files.readAllBytes(file.toPath()));
	}

	/**
	 * A partition in a partition is opened from it, is valid, and the path shows both. Left goes back to the partition
	 * it is in, and then to the root.
	 */
	@Test(timeout = 30000)
	public void testNestedPartition() throws Exception {
		var file = new File(tmp.getRoot(), "nested.d81");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "NESTED", "01"));
		var d81 = DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		var p1 = d81.makedir("P1", 40 * 6, "02");
		Assert.assertTrue(d81.save());
		d81 = DiskImage.getDiskImage(file, console);
		d81.readBAM();
		d81.readDirectory();
		d81.setCurrentPartition(p1);
		Assert.assertNotNull(d81.makedir("P1-1", 40 * 3, "03"));
		Assert.assertTrue(d81.save());

		panel.openPath(file.getPath());
		panel.doubleClickedRow(panel.getRow("P1"));
		Assert.assertTrue(panel.getCurrentPath(), panel.getCurrentPath().endsWith("nested.d81/P1"));
		Assert.assertEquals("P1 valid", Integer.valueOf(0), panel.validateDisk());
		panel.doubleClickedRow(panel.getRow("P1-1"));
		Assert.assertTrue(panel.getCurrentPath(), panel.getCurrentPath().endsWith("nested.d81/P1/P1-1"));
		Assert.assertEquals("an empty partition", "", names());
		Assert.assertEquals("P1-1 valid", Integer.valueOf(0), panel.validateDisk());

		key(KeyEvent.VK_LEFT);
		Assert.assertTrue("back in P1: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("nested.d81/P1"));
		Assert.assertEquals("P1-1", names());
		key(KeyEvent.VK_LEFT);
		Assert.assertEquals("back on the disk", file.getPath(), panel.getCurrentPath());
		Assert.assertEquals("P1", names());
	}

	/**
	 * A new partition in a partition 4 levels deep: after the reload, the panel is still in the partition where it
	 * was made, and Left goes up one level at a time.
	 */
	@Test(timeout = 30000)
	public void testDeeplyNestedPartition() throws Exception {
		var file = new File(tmp.getRoot(), "deep.d81");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D81.getInstance(console).saveNewImage(file, "DEEP", "01"));
		String[] names = { "PA", "PB", "PC", "PD" };
		droid64.d64.CbmFile current = null;
		for (int i = 0; i < names.length; i++) {
			var d81 = DiskImage.getDiskImage(file, console);
			d81.readBAM();
			d81.readDirectory();
			if (current != null) {
				d81.setCurrentPartition(current);
			}
			current = d81.makedir(names[i], 40 * (7 - i), "0" + i);
			Assert.assertTrue(d81.save());
		}
		panel.openPath(file.getPath());
		for (var name : names) {
			panel.doubleClickedRow(panel.getRow(name));
		}
		Assert.assertTrue(panel.getCurrentPath(), panel.getCurrentPath().endsWith("deep.d81/PA/PB/PC/PD"));

		// As when a partition is made with the button: it is made, and the panel is reloaded
		var result = new RenameResult();
		result.setFileName("PE");
		result.setPartitionSectorCount(40 * 3);
		result.setDiskID("05");
		panel.makePartition(result);
		panel.reloadDiskImage(true);
		Assert.assertTrue("still in PD: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("deep.d81/PA/PB/PC/PD"));
		Assert.assertEquals("PE", names());
		Assert.assertEquals("PD valid", Integer.valueOf(0), panel.validateDisk());

		key(KeyEvent.VK_LEFT);
		Assert.assertTrue("in PC: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("deep.d81/PA/PB/PC"));
		key(KeyEvent.VK_LEFT);
		Assert.assertTrue("in PB: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("deep.d81/PA/PB"));
	}

	/** A folder of an ADF image is opened, and left. */
	@Test(timeout = 30000)
	public void testAdfFolder() throws Exception {
		var adf = new File(tmp.getRoot(), "test.adf");
		try (var in = new GZIPInputStream(getClass().getClassLoader().getResourceAsStream("droid64/adf/test_ofs.adf.gz"))) {
			Files.write(adf.toPath(), in.readAllBytes());
		}
		panel.openPath(adf.getPath());
		panel.doubleClickedRow(panel.getRow("Sub"));
		Assert.assertEquals("Deeper,inner.txt", names());
		key(KeyEvent.VK_LEFT);
		Assert.assertTrue("back at the top", panel.getRow("Sub") >= 0);
	}

	/**
	 * A hard disk image with partitions lists them. A partition is opened like a folder, shown in the path, and files
	 * can be copied into it. Left goes back to the root of the partition, and then to the list.
	 */
	/** An MS-DOS disk opens with its folders, can be written, and has the colors of CP/M disks. */
	@Test(timeout = 30000)
	public void testFat12Disk() throws Exception {
		var file = new File(tmp.getRoot(), "dos.img.gz");
		try (var in = getClass().getResourceAsStream("/droid64/fat/test_1440.img.gz")) {
			Files.copy(in, file.toPath());
		}
		panel.openPath(file.getPath());
		Assert.assertTrue("an image", panel.isImageLoaded());
		Assert.assertTrue("files can be written", panel.canWriteFiles());
		panel.setTableColors();
		var background = table.getBackground();
		var expected = Setting.DIR_CPM_BG.getColor();
		Assert.assertTrue("the background of CP/M: " + background, background.equals(expected) || background.equals(expected.darker()));
		panel.doubleClickedRow(panel.getRow("GAMES"));
		Assert.assertTrue("in GAMES: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("/GAMES"));
		Assert.assertEquals("OLD", names());
	}

	/** An MS-DOS disk with the files, read again after each change, where rows move. */
	private File fatDisk(String... names) throws Exception {
		var file = new File(tmp.getRoot(), "multi.img");
		droid64.api.Droid64Api.create(droid64.d64.DiskImageType.FAT12_720K, file.getPath());
		for (var name : names) {
			droid64.api.Droid64Api.addBytes(file.getPath(), name, name.getBytes());
		}
		panel.openPath(file.getPath());
		return file;
	}

	@Test(timeout = 30000)
	public void testFat12DeleteSeveralFiles() throws Exception {
		fatDisk("A.TXT", "B.TXT", "C.TXT");
		selectRows("A.TXT", "B.TXT");
		panel.deleteFile();
		Assert.assertEquals("C.TXT", names());
		selectRows("C.TXT");
		panel.deleteFile();
		Assert.assertEquals(0, table.getRowCount());
	}

	@Test(timeout = 30000)
	public void testFat12RenameSeveralFiles() throws Exception {
		fatDisk("A.TXT", "B.TXT", "C.TXT");
		selectRows("A.TXT", "B.TXT");
		// The long name doesn't fit where the entry was, so it moves after C.TXT
		dialogs.then(DialogDriver.type("a much longer name for this file.txt"));
		dialogs.then(DialogDriver.type("B2.TXT"));
		panel.renameFile();
		Assert.assertEquals("B2.TXT,C.TXT,a much longer name for this file.txt", sortedNames(panel));
	}

	@Test(timeout = 30000)
	public void testRdbPartitions() throws Exception {
		var hdf = new File(tmp.getRoot(), "disk.hdf");
		Files.write(hdf.toPath(), droid64.d64.RdbTest.createRdbImage());
		panel.openPath(hdf.getPath());
		Assert.assertTrue("an image", panel.isImageLoaded());
		Assert.assertEquals("the partitions", "DH0,DH1", names());
		Assert.assertFalse("not in the list of partitions", panel.canWriteFiles());
		Assert.assertEquals("the file system of a partition", "DOS1", table.getModel().getValueAt(panel.getRow("DH1"), 1));
		panel.doubleClickedRow(panel.getRow("DH1"));
		Assert.assertTrue("in DH1: " + panel.getCurrentPath(), panel.getCurrentPath().endsWith("/DH1"));
		Assert.assertTrue("files can be written in it", panel.canWriteFiles());

		var from = tmp.newFolder("copy");
		Files.write(new File(from, "readme.txt").toPath(), "hi".getBytes());
		var other = mainPanel.getRightDiskPanel();
		other.loadLocalDirectory(from, null);
		other.setSelectedRow(other.getRow("readme.txt"));
		other.copyFile();
		Assert.assertEquals("copied into DH1", "readme.txt", names());
		Assert.assertEquals("its protection bits", "----rwed", table.getModel().getValueAt(panel.getRow("readme.txt"), 1));
		Assert.assertEquals("its size", 2, table.getModel().getValueAt(panel.getRow("readme.txt"), 2));

		key(KeyEvent.VK_LEFT);
		Assert.assertEquals("back at the partitions", "DH0,DH1", names());

		// A partition copied to a folder is an image of its own, named after it
		var out = tmp.newFolder("partitions");
		other.loadLocalDirectory(out, null);
		panel.setSelectedRow(panel.getRow("DH1"));
		panel.copyFile();
		var adf = new File(out, "DH1.adf");
		Assert.assertTrue("DH1.adf", adf.isFile());
		var image = DiskImage.getDiskImage(adf, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		Assert.assertEquals("an ADF image", DiskImageType.ADF, image.getImageFormat());
		Assert.assertEquals("with the copied file", "readme.txt", image.getCbmFile(0).getName());
		Assert.assertArrayEquals("hi".getBytes(), image.getFileData(0));

		// A file of the partition keeps its Amiga name
		panel.doubleClickedRow(panel.getRow("DH1"));
		panel.setSelectedRow(panel.getRow("readme.txt"));
		panel.copyFile();
		Assert.assertTrue("not readme.txt.file", new File(out, "readme.txt").isFile());
	}

	/** @return the paths of everything in an image or a partition of it, with a / after directories */
	private static String tree(String path) throws Exception {
		var names = new java.util.ArrayList<String>();
		addTree(droid64.api.Droid64Api.getListing(path, null, true).getFiles(), "", names);
		return String.join(",", names);
	}

	private static void addTree(java.util.List<droid64.api.ListEntry> entries, String prefix, java.util.List<String> names) {
		for (var entry : entries) {
			names.add(prefix + entry.getName() + (entry.isContainer() ? "/" : ""));
			if (entry.getFiles() != null) {
				addTree(entry.getFiles(), prefix + entry.getName() + '/', names);
			}
		}
	}

	/** The panel which files are copied from stays active, also when the other panel shows another path after it. */
	@Test(timeout = 30000)
	public void testCopyKeepsActivePanel() throws Exception {
		var d64 = image("source.d64", "ONE", "TWO");
		var target = image("target.d64");
		var folder = tmp.newFolder("target");
		var other = mainPanel.getRightDiskPanel();
		for (var to : new File[] { target, folder }) {
			other.openPath(to.getPath());
			panel.openPath(d64.getPath());
			panel.setActive(true);
			panel.setSelectedRow(panel.getRow("ONE"));
			panel.copyFile();
			Assert.assertTrue("the source is active after copying to " + to.getName(), panel.isActive());
			Assert.assertFalse(other.isActive());
		}
		Assert.assertEquals("copied to the folder", 1, folder.list().length);
	}

	/** A hard disk with a directory Docs in DH1, with a file and a directory with a file in it, and a file. */
	private File amigaSource() throws Exception {
		var hdf = new File(tmp.getRoot(), "source.hdf");
		Files.write(hdf.toPath(), droid64.d64.RdbTest.createRdbImage());
		var image = DiskImage.getDiskImage(hdf, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		image.setCurrentPartition(image.getCbmFile(1));
		var docs = image.makedir("Docs", 0, null);
		image.setCurrentPartition(docs);
		var file = new CbmFile();
		file.setName("a.txt");
		Assert.assertTrue(image.saveFile(file, false, "a".getBytes()));
		var deep = image.makedir("Deep", 0, null);
		image.setCurrentPartition(deep);
		file.setName("b.txt");
		Assert.assertTrue(image.saveFile(file, false, "b".getBytes()));
		image.setCurrentPartition(null);
		Assert.assertTrue(image.save());
		droid64.api.Droid64Api.addBytes(hdf.getPath() + "/DH1", "note.txt", "note".getBytes());
		return hdf;
	}

	/** The Rename File dialog of an Amiga file changes its comment and protection bits, and keeps its name. */
	@Test(timeout = 30000)
	public void testRenameAmigaComment() throws Exception {
		var adf = new File(tmp.getRoot(), "comment.adf");
		droid64.api.Droid64Api.create(DiskImageType.ADF, adf.getPath(), "Comments", "FFS");
		droid64.api.Droid64Api.addBytes(adf.getPath(), "Startup", "echo hi".getBytes());
		panel.openPath(adf.getPath());
		panel.setSelectedRow(panel.getRow("Startup"));
		dialogs.then(window -> {
			var renamePanel = DialogDriver.find(window, RenameFilePanel.class).get(0);
			renamePanel.setComment("Runs at boot");
			renamePanel.setProtectionBox('s', true);
			DialogDriver.pressOk().accept(window);
		});
		panel.renameFile();
		var file = amigaEntry(adf.getPath(), "Startup");
		Assert.assertEquals("Runs at boot", file.getComment());
		Assert.assertEquals("-s--rwed", droid64.d64.AdfFile.getProtectionString(file.getProtection()));
		Assert.assertEquals("the name is kept", "Startup", sortedNames(panel));
	}

	/**
	 * A file whose name is not that of an image, like the WHDLoad disk Disk.1, is opened as the type picked in the
	 * Open As menu, and read as that type when it is reloaded. A file of another type fails with a message, and the
	 * folder stays shown.
	 */
	@Test(timeout = 30000)
	public void testOpenAs() throws Exception {
		var made = new File(tmp.getRoot(), "game.adf");
		droid64.api.Droid64Api.create(DiskImageType.ADF, made.getPath(), "Game", "OFS");
		droid64.api.Droid64Api.addBytes(made.getPath(), "Loader", "data".getBytes());
		Assert.assertTrue(made.renameTo(new File(tmp.getRoot(), "Disk.1")));
		panel.loadLocalDirectory(tmp.getRoot(), null);
		Assert.assertEquals("nothing selected", -1, panel.getOpenAsRow());
		panel.setSelectedRow(panel.getRow("Disk.1"));
		Assert.assertTrue("a file", panel.getOpenAsRow() >= 0);

		dialogs.then(java.awt.Window::dispose);
		openAs(DiskImageType.D64);
		Assert.assertEquals("an error was shown", 1, dialogs.titles().size());
		Assert.assertFalse("not opened", panel.isImageLoaded());
		Assert.assertTrue("the folder is still shown", sortedNames(panel).contains("Disk.1"));

		openAs(DiskImageType.ADF);
		Assert.assertTrue(panel.isImageLoaded());
		Assert.assertEquals("Loader", sortedNames(panel));
		Assert.assertEquals("no images are opened in an image", -1, panel.getOpenAsRow());
		panel.reloadDiskImage(true);
		Assert.assertTrue("reloaded as ADF", panel.isImageLoaded());
		Assert.assertEquals("Loader", sortedNames(panel));
		Assert.assertEquals("no more errors", 1, dialogs.titles().size());
	}

	/** Click the type in the Open As menu of the file table. */
	private void openAs(DiskImageType type) {
		var popup = table.getComponentPopupMenu();
		var menu = java.util.Arrays.stream(popup.getComponents()).filter(javax.swing.JMenu.class::isInstance)
				.map(javax.swing.JMenu.class::cast)
				.filter(m -> Utility.getMessage(Resources.DROID64_MENU_DISK_OPENAS).equals(m.getText())).findFirst().orElseThrow();
		java.util.Arrays.stream(menu.getMenuComponents()).map(JMenuItem.class::cast)
				.filter(item -> type.getOpenAsName().equals(item.getText())).findFirst().orElseThrow().doClick();
	}

	/** Compare the selected entries, and return the panel of the dialog which shows how they differ. */
	private ComparePanel compare() {
		var shown = new java.util.concurrent.atomic.AtomicReference<ComparePanel>();
		dialogs.then(window -> {
			shown.set(DialogDriver.find(window, ComparePanel.class).get(0));
			window.dispose();
		});
		panel.compareSelected();
		Assert.assertNotNull("the comparison is shown", shown.get());
		return shown.get();
	}

	private static boolean isCompareEnabled(DiskPanel diskPanel) {
		return diskPanel.isMenuActionEnabled(Resources.DROID64_MENU_DISK_COMPARE);
	}

	/**
	 * Two entries are compared when exactly two are selected: two disk images in one panel with everything in them,
	 * also in an archive. Fewer or more, or the parent folder, can't be compared.
	 */
	@Test(timeout = 30000)
	public void testCompare() throws Exception {
		var folder = tmp.newFolder("images");
		image("images/one.d64", "SAME", "ONLY1");
		image("images/two.d64", "SAME", "ONLY2");
		image("images/three.d64", "SAME");
		var other = mainPanel.getRightDiskPanel();
		other.loadLocalDirectory(tmp.newFolder("empty"), null);
		panel.loadLocalDirectory(folder, null);
		selectRows("one.d64");
		Assert.assertFalse("one entry", isCompareEnabled(panel));
		selectRows("one.d64", "two.d64");
		Assert.assertTrue("two entries", isCompareEnabled(panel));
		var images = compare();
		Assert.assertTrue(images.getVerdict(), images.getVerdict().contains("same type, D64, but 2 entries differ"));
		Assert.assertEquals(2, images.getRowCount());
		Assert.assertEquals("ONLY1", images.getValueAt(0, 0));
		Assert.assertEquals("Only on the left", images.getValueAt(0, 1));
		Assert.assertEquals("Only on the right", images.getValueAt(1, 1));
		selectRows("one.d64", "two.d64", "three.d64");
		Assert.assertFalse("three entries", isCompareEnabled(panel));

		// Two images in a folder of an archive, which has the parent folder too
		var zip = new File(tmp.getRoot(), "images.zip");
		try (var out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
			for (var name : new String[] { "one.d64", "three.d64" }) {
				out.putNextEntry(new java.util.zip.ZipEntry("disks/" + name));
				out.write(Files.readAllBytes(new File(folder, name).toPath()));
			}
		}
		panel.openPath(zip.getPath());
		panel.doubleClickedRow(panel.getRow("disks"));
		Assert.assertEquals("the parent folder first", "..", panel.getDirEntries().findFirst().get().getName());
		selectRows("one.d64", "three.d64");
		var zipped = compare();
		Assert.assertTrue(zipped.getVerdict(), zipped.getVerdict().contains("1 entry differs"));
		Assert.assertEquals("ONLY1", zipped.getValueAt(0, 0));
		selectRows("one.d64");
		table.addRowSelectionInterval(0, 0);
		Assert.assertFalse("the parent folder", isCompareEnabled(panel));
	}

	/** Two files, one in each panel, are compared by their contents, the left one first, also with other names. */
	@Test(timeout = 30000)
	public void testCompareFiles() throws Exception {
		var folder = tmp.newFolder("images");
		image("images/one.d64", "SAME", "ONLY1");
		image("images/three.d64", "SAME");
		var other = mainPanel.getRightDiskPanel();
		// Other files have the same content
		panel.openPath(new File(folder, "one.d64").getPath());
		other.openPath(new File(folder, "three.d64").getPath());
		selectRows("ONLY1");
		other.setSelectedRow(other.getRow("SAME"));
		Assert.assertTrue("one in each panel", isCompareEnabled(panel));
		Assert.assertEquals("ONLY1", panel.getCompareEntries().get(0)[1]);
		var files = compare();
		Assert.assertTrue("the same content: " + files.getVerdict(), files.getVerdict().contains("identical"));
		Assert.assertEquals(0, files.getRowCount());
		DialogDriver.find(other, JTable.class).get(0).clearSelection();
		selectRows("ONLY1", "SAME");
		Assert.assertTrue("two in the same panel", isCompareEnabled(panel));
	}

	/** @return the entry of the name in an image or a directory of it */
	private static droid64.d64.AdfFile amigaEntry(String path, String name) throws Exception {
		var listing = droid64.api.Droid64Api.getListing(path, null, false);
		Assert.assertTrue(name, listing.getFiles().stream().anyMatch(e -> name.equals(e.getName())));
		var file = new File(path.substring(0, path.indexOf(".adf") + 4));
		var image = DiskImage.getDiskImage(file, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		var inner = path.substring(file.getPath().length());
		for (var dir : inner.split("/")) {
			if (!dir.isEmpty()) {
				image.setCurrentPartition(image.findFile(dir));
			}
		}
		return (droid64.d64.AdfFile) image.findFile(name);
	}

	/**
	 * Files and directories copied to another Amiga disk keep their protection bits, dates and comments, also on a
	 * disk with a directory cache.
	 */
	@Test(timeout = 30000)
	public void testCopyKeepsAmigaAttributes() throws Exception {
		var source = new File(tmp.getRoot(), "attributes.adf");
		droid64.api.Droid64Api.create(DiskImageType.ADF, source.getPath(), "Source", "FFS");
		var image = (droid64.d64.ADF) DiskImage.getDiskImage(source, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		var docs = image.makedir("Docs", 0, null);
		image.setCurrentPartition(docs);
		var script = new CbmFile();
		script.setName("script");
		Assert.assertTrue(image.saveFile(script, false, "echo hi".getBytes()));
		image.readDirectory();
		var attributes = new droid64.d64.AdfFile();
		attributes.setProtection(0x40);
		attributes.setDate(new int[] { 6000, 600, 25 });
		attributes.setComment("A script with a comment");
		image.setAttributes(image.findFile("script"), attributes);
		image.setCurrentPartition(null);
		var dirAttributes = new droid64.d64.AdfFile();
		dirAttributes.setProtection(0x01);
		dirAttributes.setDate(new int[] { 5000, 60, 0 });
		dirAttributes.setComment("Documents");
		image.setAttributes(image.findFile("Docs"), dirAttributes);
		Assert.assertTrue(image.save());

		for (var dosType : new String[] { "FFS", "DOS5" }) {
			var target = new File(tmp.getRoot(), "target" + dosType + ".adf");
			droid64.api.Droid64Api.create(DiskImageType.ADF, target.getPath(), "Target", dosType);
			var other = mainPanel.getRightDiskPanel();
			other.openPath(target.getPath());
			panel.openPath(source.getPath());
			panel.setSelectedRow(panel.getRow("Docs"));
			panel.copyFile();
			var dir = amigaEntry(target.getPath(), "Docs");
			Assert.assertEquals(dosType + ": the protection of the directory", 0x01, dir.getProtection());
			Assert.assertArrayEquals(dosType + ": its date, after its files were copied", new int[] { 5000, 60, 0 }, dir.getDate());
			Assert.assertEquals("Documents", dir.getComment());
			var file = amigaEntry(target.getPath() + "/Docs", "script");
			Assert.assertEquals(dosType + ": a script", 0x40, file.getProtection());
			Assert.assertArrayEquals(new int[] { 6000, 600, 25 }, file.getDate());
			Assert.assertEquals("A script with a comment", file.getComment());
			Assert.assertArrayEquals("echo hi".getBytes(), droid64.api.Droid64Api.getBytes(target.getPath() + "/Docs", "script", null));
		}
		// To a Commodore disk, a file has none of them
		var d64 = image("plain.d64");
		mainPanel.getRightDiskPanel().openPath(d64.getPath());
		panel.openPath(source.getPath());
		panel.doubleClickedRow(panel.getRow("Docs"));
		panel.setSelectedRow(panel.getRow("script"));
		panel.copyFile();
		Assert.assertEquals("SCRIPT", sortedNames(mainPanel.getRightDiskPanel()));
	}

	/**
	 * A partition copied to the partitions of another hard disk goes into the partition of its name, with all of its
	 * directories. A directory which is there already gets the files, and keeps its own.
	 */
	@Test(timeout = 30000)
	public void testCopyPartitionToPartition() throws Exception {
		var source = amigaSource();
		var target = new File(tmp.getRoot(), "target.hdf");
		Files.write(target.toPath(), droid64.d64.RdbTest.createRdbImage());
		var image = DiskImage.getDiskImage(target, new StringOutputStream());
		image.readBAM();
		image.readDirectory();
		image.setCurrentPartition(image.getCbmFile(1));
		image.makedir("Docs", 0, null);
		image.setCurrentPartition(null);
		Assert.assertTrue(image.save());
		droid64.api.Droid64Api.addBytes(target.getPath() + "/DH1/Docs", "old.txt", "old".getBytes());

		var other = mainPanel.getRightDiskPanel();
		other.openPath(target.getPath());
		panel.openPath(source.getPath());
		Assert.assertTrue("from partitions to partitions", panel.canCopyToOther());
		panel.setSelectedRow(panel.getRow("DH1"));
		panel.copyFile();
		Assert.assertEquals("the source shows its partitions again", "DH0,DH1", names());
		Assert.assertEquals("Docs/,Docs/Deep/,Docs/Deep/b.txt,Docs/a.txt,Docs/old.txt,note.txt", tree(target.getPath() + "/DH1"));
		Assert.assertArrayEquals("b".getBytes(), droid64.api.Droid64Api.getBytes(target.getPath() + "/DH1/Docs/Deep", "b.txt", null));

		// A partition copied into an open partition is a directory there
		other.doubleClickedRow(other.getRow("DH0"));
		panel.setSelectedRow(panel.getRow("DH1"));
		panel.copyFile();
		Assert.assertEquals("DH1/,DH1/Docs/,DH1/Docs/Deep/,DH1/Docs/Deep/b.txt,DH1/Docs/a.txt,DH1/note.txt", tree(target.getPath() + "/DH0"));

		// Files are only written in a partition, so a D64 copies nothing to the partitions
		var d64 = image("plain.d64", "PRG");
		panel.openPath(d64.getPath());
		other.openPath(target.getPath());
		Assert.assertFalse("files only go into a partition", panel.canCopyToOther());
	}

	/**
	 * A directory of an Amiga disk is copied with everything in it: to another Amiga disk, and to a folder. A
	 * Commodore disk has no directories, so it gets nothing. A directory isn't copied into itself.
	 */
	@Test(timeout = 30000)
	public void testCopyAmigaDirectory() throws Exception {
		var source = amigaSource();
		var adf = new File(tmp.getRoot(), "floppy.adf");
		droid64.api.Droid64Api.create(DiskImageType.ADF, adf.getPath(), "Floppy", "FFS");
		var other = mainPanel.getRightDiskPanel();
		other.openPath(adf.getPath());
		panel.openPath(source.getPath());
		panel.doubleClickedRow(panel.getRow("DH1"));
		panel.setSelectedRow(panel.getRow("Docs"));
		panel.copyFile();
		Assert.assertEquals("Docs/,Docs/Deep/,Docs/Deep/b.txt,Docs/a.txt", tree(adf.getPath()));
		Assert.assertEquals("still in DH1", "Docs,note.txt", sortedNames(panel));

		var folder = tmp.newFolder("out");
		other.loadLocalDirectory(folder, null);
		panel.setSelectedRow(panel.getRow("Docs"));
		panel.copyFile();
		Assert.assertEquals("b", read(new File(folder, "Docs/Deep/b.txt")));
		Assert.assertEquals("a", read(new File(folder, "Docs/a.txt")));

		var d64 = image("plain.d64", "PRG");
		other.openPath(d64.getPath());
		panel.setSelectedRow(panel.getRow("Docs"));
		panel.copyFile();
		Assert.assertEquals("no Docs file", "PRG", sortedNames(other));

		// Into a directory of itself, in the other panel
		other.openPath(source.getPath());
		other.doubleClickedRow(other.getRow("DH1"));
		other.doubleClickedRow(other.getRow("Docs"));
		panel.setSelectedRow(panel.getRow("Docs"));
		panel.copyFile();
		Assert.assertEquals("Docs/,Docs/Deep/,Docs/Deep/b.txt,Docs/a.txt,note.txt", tree(source.getPath() + "/DH1"));
	}

	/** The viewers, the BAM and the print dialog are opened, and closed by the user. */
	@Test(timeout = 60000)
	public void testViewers() throws Exception {
		panel.openPath(image("view.d64", "HELLO").getPath());
		panel.setSelectedRow(panel.getRow("HELLO"));
		panel.hexViewFile();
		panel.basicViewFile();
		panel.showFile();
		panel.showBAM();
		menu(Resources.DROID64_MENU_DISK_PRINTDIR);
		Assert.assertTrue("dialogs: " + dialogs.titles(), dialogs.titles().size() >= 4);
	}

	/**
	 * A file larger than the heap, like a video, is not read: an error says so, instead of running out of memory. The
	 * file is sparse, so it takes no room on the disk.
	 */
	@Test(timeout = 30000)
	public void testHexViewOfFileLargerThanHeap() throws Exception {
		var folder = tmp.newFolder("large");
		var large = new File(folder, "video.mp4");
		try (var raf = new java.io.RandomAccessFile(large, "rw")) {
			raf.setLength(Runtime.getRuntime().maxMemory() + (1L << 20));
		}
		panel.openPath(folder.getPath());
		panel.setSelectedRow(panel.getRow("video.mp4"));
		panel.hexViewFile();
		var titles = dialogs.titles();
		Assert.assertFalse("an error: " + titles, titles.isEmpty());
		Assert.assertTrue("no hex view: " + titles, titles.stream().noneMatch(t -> t.contains("Hex view")));
	}

	/** A new folder on the file system, and a new partition on a D81, with the name typed by the user. */
	@Test(timeout = 30000)
	public void testMkdir() throws Exception {
		var folder = tmp.newFolder("mkdir");
		panel.openPath(folder.getPath());
		dialogs.then(DialogDriver.type("made"));
		panel.mkdir();
		Assert.assertTrue("created", new File(folder, "made").isDirectory());
		dialogs.then(DialogDriver.type("made")).then(DialogDriver.pressOk());
		panel.mkdir();
		Assert.assertTrue("already there: an error", dialogs.titles().size() >= 3);

		var file = new File(folder, "p.d81");
		Assert.assertTrue(DiskImageType.D81.getInstance(new StringOutputStream()).saveNewImage(file, "P", "01"));
		panel.openPath(file.getPath());
		dialogs.then(window -> {
			DialogDriver.find(window, JFormattedTextField.class).stream().filter(JFormattedTextField::isEditable)
					.forEach(f -> f.setValue(120));
			DialogDriver.type("NEWPART").accept(window);
		});
		panel.mkdir();
		Assert.assertEquals("NEWPART", names());
	}

	/** A file on the file system is renamed, with the name typed by the user. */
	@Test(timeout = 30000)
	public void testRenameLocalFile() throws Exception {
		var folder = tmp.newFolder("rename");
		Files.write(new File(folder, "old.txt").toPath(), new byte[] { 1 });
		panel.openPath(folder.getPath());
		panel.setSelectedRow(panel.getRow("old.txt"));
		dialogs.then(DialogDriver.type("new.txt"));
		panel.renameFile();
		Assert.assertTrue(new File(folder, "new.txt").exists());
		Assert.assertFalse(new File(folder, "old.txt").exists());
	}

	/**
	 * Files dragged out of an image are written to temporary files, with the names the copy button gives them, for
	 * the desktop or a file manager. A text editor gets the listing.
	 */
	@Test(timeout = 30000)
	public void testDragFilesOutOfImage() throws Exception {
		panel.openPath(image("drag.d64", "HELLO", "WORLD").getPath());
		table.selectAll();
		var clipboard = new Clipboard("drag");
		table.getTransferHandler().exportToClipboard(table, clipboard, TransferHandler.COPY);
		@SuppressWarnings("unchecked")
		var files = (java.util.List<File>) clipboard.getData(DataFlavor.javaFileListFlavor);
		Assert.assertEquals(2, files.size());
		Assert.assertEquals("hello.prg", files.get(0).getName());
		Assert.assertEquals("world.prg", files.get(1).getName());
		for (var file : files) {
			Assert.assertArrayEquals(file.getName(), new byte[] { 1, 8, 0x60 }, Files.readAllBytes(file.toPath()));
		}
		Assert.assertSame("from the panel", panel, clipboard.getData(FileListTransferable.SOURCE_PANEL_FLAVOR));
		var dir = files.get(0).getParentFile().toPath();
		if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
			Assert.assertEquals("only the user can read them", "rwx------",
					java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(dir)));
		}
		var text = (String) clipboard.getData(DataFlavor.stringFlavor);
		Assert.assertTrue(text, text.contains("\"HELLO\"") && text.contains("BLOCKS FREE."));
	}

	/**
	 * Files dragged from one panel to the other are copied, like with the copy button: from an image to a folder and
	 * to an image, and from a folder to an image. Not to the panel they came from, and not to an archive.
	 */
	@Test(timeout = 30000)
	public void testDragToOtherPanel() throws Exception {
		var other = mainPanel.getRightDiskPanel();
		var folder = tmp.newFolder("target");
		other.loadLocalDirectory(folder, null);
		panel.openPath(image("source.d64", "HELLO", "WORLD").getPath());
		panel.setSelectedRow(panel.getRow("HELLO"));
		Assert.assertTrue("to a folder", other.dropFromPanel(dragged(table)));
		Assert.assertArrayEquals(new byte[] { 1, 8, 0x60 }, Files.readAllBytes(new File(folder, "hello.prg").toPath()));
		Assert.assertFalse("on the panel it came from", panel.dropFromPanel(dragged(table)));

		other.openPath(image("dest.d64").getPath());
		panel.setSelectedRow(panel.getRow("WORLD"));
		Assert.assertTrue("to an image", other.dropFromPanel(dragged(table)));
		Assert.assertTrue("copied to the image", other.getRow("WORLD") >= 0);

		// From the folder to the image
		panel.loadLocalDirectory(folder, null);
		panel.setSelectedRow(panel.getRow("hello.prg"));
		Assert.assertTrue("from a folder", other.dropFromPanel(dragged(table)));
		Assert.assertTrue("copied from the folder", other.getRow("HELLO") >= 0);

		var zip = new File(tmp.getRoot(), "target.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("readme.txt"));
			out.write("hello".getBytes());
		}
		other.openPath(zip.getPath());
		Assert.assertFalse("not to an archive", other.dropFromPanel(dragged(table)));

		// From the archive to the folder
		other.loadLocalDirectory(folder, null);
		panel.openPath(zip.getPath());
		panel.setSelectedRow(panel.getRow("readme.txt"));
		Assert.assertTrue("from an archive", other.dropFromPanel(dragged(table)));
		Assert.assertEquals("hello", Files.readString(new File(folder, "readme.txt").toPath()));
	}

	/** A disk image dragged to a disk image isn't copied into it, from a folder or an archive. To a folder it is. */
	@Test(timeout = 30000)
	public void testDragDiskImageToDiskImage() throws Exception {
		var other = mainPanel.getRightDiskPanel();
		var folder = tmp.newFolder("images");
		var d64 = image("images/game.d64", "GAME");
		Files.write(new File(folder, "loader.prg").toPath(), new byte[] { 1, 8, 0x60 });
		var dest = image("dest.d64");

		other.openPath(dest.getPath());
		panel.loadLocalDirectory(folder, null);
		panel.setSelectedRow(panel.getRow("game.d64"));
		Assert.assertFalse("not into an image", other.dropFromPanel(dragged(table)));
		Assert.assertTrue("nothing copied", other.getRow("GAME") < 0 && other.getRow("GAME.D64") < 0);
		panel.setSelectedRow(panel.getRow("loader.prg"));
		Assert.assertTrue("other files are", other.dropFromPanel(dragged(table)));
		Assert.assertTrue(other.getRow("LOADER") >= 0);

		var zip = new File(tmp.getRoot(), "images.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("game.d64"));
			out.write(Files.readAllBytes(d64.toPath()));
		}
		panel.openPath(zip.getPath());
		panel.setSelectedRow(panel.getRow("game.d64"));
		Assert.assertFalse("not from an archive into an image", other.dropFromPanel(dragged(table)));

		var target = tmp.newFolder("target");
		other.loadLocalDirectory(target, null);
		Assert.assertTrue("to a folder", other.dropFromPanel(dragged(table)));
		Assert.assertTrue(new File(target, "game.d64").exists());
	}

	/**
	 * Files dragged out of an archive are written to temporary files, with their names in the archive, when they are
	 * dropped on the desktop or in a file manager. A folder is written with its files and folders. A name which would
	 * be outside the folder is not written. A text editor gets the listing.
	 */
	@Test(timeout = 30000)
	public void testDragFilesOutOfArchive() throws Exception {
		var zip = new File(tmp.getRoot(), "drag.zip");
		try (var out = new ZipOutputStream(new FileOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("readme.txt"));
			out.write(new byte[] { 'h', 'i' });
			out.putNextEntry(new ZipEntry("game.prg"));
			out.write(new byte[] { 1, 8, 0x60 });
			out.putNextEntry(new ZipEntry("sub/inner.txt"));
			out.write(new byte[] { 'x' });
			out.putNextEntry(new ZipEntry("sub/deeper/data.bin"));
			out.write(new byte[] { 7, 7 });
			out.putNextEntry(new ZipEntry("evil/../../escaped.txt"));
			out.write(new byte[] { 'e' });
		}
		panel.openPath(zip.getPath());
		table.selectAll();
		var clipboard = new Clipboard("drag");
		table.getTransferHandler().exportToClipboard(table, clipboard, TransferHandler.COPY);
		@SuppressWarnings("unchecked")
		var files = (java.util.List<File>) clipboard.getData(DataFlavor.javaFileListFlavor);
		var names = files.stream().map(File::getName).sorted().collect(java.util.stream.Collectors.toList());
		Assert.assertEquals("the files and folders", java.util.List.of("evil", "game.prg", "readme.txt", "sub"), names);
		var dir = files.get(0).getParentFile();
		Assert.assertArrayEquals(new byte[] { 'h', 'i' }, Files.readAllBytes(new File(dir, "readme.txt").toPath()));
		Assert.assertArrayEquals(new byte[] { 1, 8, 0x60 }, Files.readAllBytes(new File(dir, "game.prg").toPath()));
		Assert.assertArrayEquals("in the folder", new byte[] { 'x' }, Files.readAllBytes(new File(dir, "sub/inner.txt").toPath()));
		Assert.assertArrayEquals("in a folder in the folder", new byte[] { 7, 7 }, Files.readAllBytes(new File(dir, "sub/deeper/data.bin").toPath()));
		Assert.assertArrayEquals("nothing in the folder named ..", new String[0], new File(dir, "evil").list());
		Assert.assertFalse("not outside the folder", new File(dir.getParentFile(), "escaped.txt").exists());
		Assert.assertFalse("not outside the folder", new File(dir.getParentFile().getParentFile(), "escaped.txt").exists());
		if (dir.toPath().getFileSystem().supportedFileAttributeViews().contains("posix")) {
			Assert.assertEquals("only the user can read them", "rwx------",
					java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.toPath())));
		}
		Assert.assertSame("from the panel", panel, clipboard.getData(FileListTransferable.SOURCE_PANEL_FLAVOR));
		var text = (String) clipboard.getData(DataFlavor.stringFlavor);
		Assert.assertTrue(text, text.contains("readme.txt") && text.contains("game.prg"));
	}

	/**
	 * Files on an FTP server are dragged out like files in an archive, downloaded when they are dropped. A folder on
	 * the server isn't, as it could be the whole server.
	 */
	@Test(timeout = 30000)
	public void testDragFtpFilesOut() throws Exception {
		var fs = new org.mockftpserver.fake.filesystem.UnixFakeFileSystem();
		fs.add(new org.mockftpserver.fake.filesystem.DirectoryEntry("/pub/more"));
		var readme = new org.mockftpserver.fake.filesystem.FileEntry("/pub/README.txt");
		readme.setContents("hello");
		fs.add(readme);
		var server = new org.mockftpserver.fake.FakeFtpServer();
		server.setServerControlPort(0);
		server.setFileSystem(fs);
		server.addUserAccount(new org.mockftpserver.fake.UserAccount("anonymous", "droid64@", "/"));
		server.start();
		try {
			panel.openPath("ftp://localhost:" + server.getServerControlPort() + "/pub/");
			Assert.assertTrue("on the server", panel.hasArchiveLoaded());
			selectRows("README.txt", "more");
			var clipboard = new Clipboard("drag");
			table.getTransferHandler().exportToClipboard(table, clipboard, TransferHandler.COPY);
			@SuppressWarnings("unchecked")
			var files = (java.util.List<File>) clipboard.getData(DataFlavor.javaFileListFlavor);
			Assert.assertEquals("only the file", 1, files.size());
			Assert.assertEquals("its name", "README.txt", files.get(0).getName());
			Assert.assertEquals("downloaded", "hello", read(files.get(0)));
			Assert.assertSame("from the panel", panel, clipboard.getData(FileListTransferable.SOURCE_PANEL_FLAVOR));
		} finally {
			droid64.d64.FtpListing.closeAll();
			server.stop();
		}
	}

	/** @return the panel which the selected rows of the table are dragged from */
	private static Object dragged(JTable fromTable) throws Exception {
		var clipboard = new Clipboard("drag");
		fromTable.getTransferHandler().exportToClipboard(fromTable, clipboard, TransferHandler.COPY);
		return clipboard.getData(FileListTransferable.SOURCE_PANEL_FLAVOR);
	}

	/** Copying the selected rows as text: the listing of an image, or the columns of a folder. */
	@Test(timeout = 30000)
	public void testCopyAsText() throws Exception {
		panel.openPath(image("copy.d64", "HELLO", "WORLD").getPath());
		table.selectAll();
		var text = copied();
		// The name is padded with shifted spaces, as on the disk
		Assert.assertTrue(text, text.contains("\"COPY\u00a0"));
		Assert.assertTrue(text, text.contains("\"HELLO\""));
		Assert.assertTrue(text, text.contains("BLOCKS FREE."));

		var folder = tmp.newFolder("text");
		Files.write(new File(folder, "a.txt").toPath(), new byte[3]);
		panel.openPath(folder.getPath());
		panel.setSelectedRow(panel.getRow("a.txt"));
		Assert.assertFalse("the image is not open any more", panel.isImageLoaded());
		var folderText = copied();
		Assert.assertTrue(folderText, folderText.contains("a.txt"));
	}

	/** A folder typed in the field above the table is opened. */
	@Test(timeout = 30000)
	public void testTypeFolder() throws Exception {
		var folder = tmp.newFolder("typed");
		Files.write(new File(folder, "x.txt").toPath(), new byte[1]);
		@SuppressWarnings("unchecked")
		var field = (JComboBox<String>) DialogDriver.find(panel, JComboBox.class).get(0);
		field.setSelectedItem(folder.getPath());
		Assert.assertTrue(panel.getRow("x.txt") >= 0);
		Assert.assertTrue(panel.isActive());
	}

	private String copied() throws Exception {
		var clipboard = new Clipboard("test");
		table.getTransferHandler().exportToClipboard(table, clipboard, TransferHandler.COPY);
		return (String) clipboard.getData(DataFlavor.stringFlavor);
	}

	private void menu(String key) {
		var menu = panel.createDiskImageMenu(Resources.DROID64_MENU_DISK_1, "1");
		for (int i = 0; i < menu.getItemCount(); i++) {
			JMenuItem item = menu.getItem(i);
			if (item != null && Utility.getMessage(key).equals(item.getText())) {
				item.doClick();
				return;
			}
		}
		throw new AssertionError("No menu item " + key);
	}

	private void key(int keyCode) {
		for (var listener : table.getKeyListeners()) {
			listener.keyReleased(new KeyEvent(table, KeyEvent.KEY_RELEASED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED));
		}
	}

	private String names() {
		return panel.getDirEntries().map(DirEntry::getName).filter(n -> !"..".equals(n)).collect(Collectors.joining(","));
	}

	/** A D64 with programs of the names, in the temporary folder. */
	private File image(String path, String... names) throws Exception {
		var file = new File(tmp.getRoot(), path);
		var console = new StringOutputStream();
		var title = file.getName().replaceFirst("\\..*", "").toUpperCase();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, title, "01"));
		var image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		for (var name : names) {
			var cbmFile = new CbmFile();
			cbmFile.setName(name);
			cbmFile.setNameAsBytes(name.getBytes());
			cbmFile.setFileType(FileType.PRG);
			Assert.assertTrue(image.saveFile(cbmFile, false, new byte[] { 1, 8, 0x60 }));
		}
		Assert.assertTrue(image.save());
		return file;
	}
}
