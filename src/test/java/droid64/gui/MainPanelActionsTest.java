package droid64.gui;

import java.awt.Color;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.UIManager;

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
import droid64.db.DaoFactory;
import droid64.db.DaoFactoryImpl;

/** The buttons and menus of the main window. */
public class MainPanelActionsTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private JFrame frame;
	private MainPanel mainPanel;
	private DiskPanel left;
	private DialogDriver dialogs;
	private Boolean useDatabase;

	@Before
	public void setUp() {
		Assert.assertTrue("the tests have a home of their own", System.getProperty("user.home").endsWith("target"));
		useDatabase = Setting.USE_DB.getBoolean();
		Setting.USE_DB.set(Boolean.FALSE);
		frame = new JFrame();
		frame.setVisible(false);
		mainPanel = new MainPanel(frame);
		left = mainPanel.getLeftDiskPanel();
		left.setActive(true);
		dialogs = new DialogDriver();
	}

	@After
	public void tearDown() {
		dialogs.close();
		Setting.USE_DB.set(useDatabase);
		frame.dispose();
	}

	/** The view buttons open the viewers of the selected file. */
	/** Each button has a label of its own, like Rename Disk and Rename File. */
	@Test
	public void testButtonLabels() {
		var labels = new java.util.HashMap<String, ActionButton>();
		for (var action : ActionButton.values()) {
			var button = mainPanel.getButton(action);
			if (!action.isPlugin() && button != null) {
				var other = labels.put(button.getText(), action);
				Assert.assertNull(action + " has the label of " + other + ": " + button.getText(), other);
			}
		}
		Assert.assertEquals(ActionButton.RENAME_DISK_BUTTON, labels.get("Rename Disk"));
		Assert.assertEquals(ActionButton.RENAME_FILE_BUTTON, labels.get("Rename File"));
	}

	@Test(timeout = 60000)
	public void testViewButtons() throws Exception {
		left.openPath(image("view.d64", "HELLO").getPath());
		left.setSelectedRow(left.getRow("HELLO"));
		for (var button : new ActionButton[] { ActionButton.VIEW_TEXT_BUTTON, ActionButton.VIEW_HEX_BUTTON,
				ActionButton.VIEW_BASIC_BUTTON, ActionButton.VIEW_IMAGE_BUTTON }) {
			mainPanel.getButton(button).doClick();
		}
		Assert.assertTrue("viewers: " + dialogs.titles(), dialogs.titles().size() >= 3);
	}

	/** The buttons for disk images, and for their files, with an image open. */
	@Test(timeout = 60000)
	public void testImageButtons() throws Exception {
		left.openPath(image("buttons.d64", "AAA", "BBB").getPath());
		mainPanel.setButtonState();
		Assert.assertTrue("BAM", mainPanel.getButton(ActionButton.BAM_BUTTON).isEnabled());
		left.setSelectedRow(left.getRow("BBB"));
		mainPanel.getButton(ActionButton.UP_BUTTON).doClick();
		Assert.assertEquals("BBB,AAA", names(left));
		left.setSelectedRow(left.getRow("BBB"));
		mainPanel.getButton(ActionButton.DOWN_BUTTON).doClick();
		Assert.assertEquals("AAA,BBB", names(left));
		mainPanel.getButton(ActionButton.SORT_FILES_BUTTON).doClick();
		int shown = dialogs.titles().size();
		mainPanel.getButton(ActionButton.BAM_BUTTON).doClick();
		mainPanel.getButton(ActionButton.VALIDATE_DISK_BUTTON).doClick();
		mainPanel.getButton(ActionButton.RENAME_DISK_BUTTON).doClick();
		mainPanel.getButton(ActionButton.MD5_BUTTON).doClick();
		Assert.assertTrue("BAM and rename: " + dialogs.titles(), dialogs.titles().size() >= shown + 2);

		Assert.assertEquals("Unload", mainPanel.getButton(ActionButton.UNLOAD_DISK_BUTTON).getText());
		mainPanel.getButton(ActionButton.UNLOAD_DISK_BUTTON).doClick();
		Assert.assertFalse(left.isImageLoaded());
		Assert.assertEquals("Parent", mainPanel.getButton(ActionButton.UNLOAD_DISK_BUTTON).getText());
	}

	/** An image in an archive can't be changed, but its BAM can be viewed. */
	@Test(timeout = 60000)
	public void testImageInArchive() throws Exception {
		var d64 = image("inside.d64", "HELLO");
		var zip = new File(tmp.getRoot(), "pack.zip");
		try (var out = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(zip))) {
			out.putNextEntry(new java.util.zip.ZipEntry("inside.d64"));
			out.write(Files.readAllBytes(d64.toPath()));
		}
		left.openPath(zip.getPath() + "/inside.d64");
		Assert.assertTrue(left.isImageLoaded());
		mainPanel.setButtonState();
		Assert.assertTrue("BAM", mainPanel.getButton(ActionButton.BAM_BUTTON).isEnabled());
		for (var button : new ActionButton[] { ActionButton.VALIDATE_DISK_BUTTON, ActionButton.RENAME_DISK_BUTTON,
				ActionButton.UP_BUTTON, ActionButton.NEW_FILE_BUTTON, ActionButton.DELETE_FILE_BUTTON }) {
			Assert.assertFalse(button.name(), mainPanel.getButton(button).isEnabled());
		}
		var editable = new java.util.concurrent.atomic.AtomicBoolean(true);
		dialogs.then(window -> {
			var edit = Utility.getMessage(Resources.DROID64_BAM_EDIT);
			editable.set(DialogDriver.find(window, javax.swing.AbstractButton.class).stream()
					.filter(b -> edit.equals(b.getText())).allMatch(javax.swing.AbstractButton::isEnabled));
			window.dispose();
		});
		mainPanel.getButton(ActionButton.BAM_BUTTON).doClick();
		Assert.assertTrue("the BAM was shown: " + dialogs.titles(), dialogs.titles().get(0).contains("BAM"));
		Assert.assertFalse("only viewed, not edited", editable.get());

		// The folder of the archive: no image, so no BAM
		left.unloadDisk();
		mainPanel.setButtonState();
		Assert.assertTrue(left.hasArchiveLoaded());
		Assert.assertFalse(mainPanel.getButton(ActionButton.BAM_BUTTON).isEnabled());
	}

	/** Without an image, the buttons for images can't be used, and those for files on the file system can. */
	@Test(timeout = 60000)
	public void testImageButtonsWithoutImage() throws Exception {
		left.openPath(tmp.newFolder("empty").getPath());
		mainPanel.setButtonState();
		for (var button : new ActionButton[] { ActionButton.BAM_BUTTON, ActionButton.RENAME_DISK_BUTTON, ActionButton.NEW_FILE_BUTTON,
				ActionButton.UP_BUTTON, ActionButton.VALIDATE_DISK_BUTTON }) {
			Assert.assertFalse(button.name(), mainPanel.getButton(button).isEnabled());
		}
		Assert.assertTrue(mainPanel.getButton(ActionButton.DELETE_FILE_BUTTON).isEnabled());
		Assert.assertTrue(mainPanel.getButton(ActionButton.MKDIR_BUTTON).isEnabled());
	}

	@Test(timeout = 30000)
	public void testHideConsole() {
		// The console is below the panels, in the split pane which is the content of the window
		var split = (JSplitPane) frame.getContentPane();
		var hide = mainPanel.getButton(ActionButton.HIDE_CONSOLE_BUTTON);
		boolean hidden = hide.isSelected();
		hide.doClick();
		Assert.assertEquals(hidden, split.getBottomComponent().isVisible());
		hide.doClick();
		Assert.assertEquals(!hidden, split.getBottomComponent().isVisible());
	}

	/** Every item of the help menu shows a dialog. */
	@Test(timeout = 60000)
	public void testHelpMenu() {
		var help = menu(Resources.DROID64_MENU_HELP);
		for (int i = 0; i < help.getItemCount(); i++) {
			help.getItem(i).doClick();
		}
		Assert.assertEquals("dialogs: " + dialogs.titles(), help.getItemCount(), dialogs.titles().size());
	}

	/** The console is copied to the clipboard and cleared. */
	@Test(timeout = 30000)
	public void testConsoleMenu() throws Exception {
		mainPanel.appendConsole("A message to copy");
		item(menu(Resources.DROID64_MENU_PROGRAM), Resources.DROID64_MENU_PROGRAM_COPYCONSOLE).doClick();
		var copied = (String) java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
		Assert.assertTrue(copied, copied.contains("A message to copy"));
		// The file dialog, closed without a file
		item(menu(Resources.DROID64_MENU_PROGRAM), Resources.DROID64_MENU_PROGRAM_SAVECONSOLE).doClick();
		item(menu(Resources.DROID64_MENU_PROGRAM), Resources.DROID64_MENU_PROGRAM_CLEARCONSOLE).doClick();
		Assert.assertEquals("", console().getText());
	}

	/** A bookmark of the folder of the active panel is added to the menu, and opens the folder. */
	@Test(timeout = 60000)
	public void testAddAndOpenBookmark() throws Exception {
		var bookmarks = Setting.getBookmarkFile();
		Assert.assertTrue("in the test home", bookmarks.getPath().contains("target"));
		Files.deleteIfExists(bookmarks.toPath());
		var folder = tmp.newFolder("marked");
		Files.write(new File(folder, "inside.txt").toPath(), new byte[1]);
		left.openPath(folder.getPath());
		dialogs.then(DialogDriver.type("My folder"));
		item(menu("Bookmarks"), "Add bookmark...").doClick();
		Assert.assertTrue("saved", Files.readString(bookmarks.toPath()).contains("My folder"));

		left.openPath(tmp.getRoot().getPath());
		item(menu("Bookmarks"), "My folder").doClick();
		Assert.assertEquals("opened", folder.getPath(), left.getCurrentPath());
		Assert.assertTrue(left.getRow("inside.txt") >= 0);
		Files.deleteIfExists(bookmarks.toPath());
	}

	/** The command line opens a path in each panel. */
	@Test(timeout = 30000)
	public void testCommandLine() throws Exception {
		var image = image("cli.d64", "HELLO");
		var folder = tmp.newFolder("right");
		mainPanel.parseCommandLine(new String[] { image.getPath(), folder.getPath(), "", "/no/such/path" });
		Assert.assertTrue(left.isImageLoaded());
		Assert.assertEquals(folder.getPath(), mainPanel.getRightDiskPanel().getCurrentPath());
	}

	/** Images are found in folders, but not hidden ones or excluded ones, saved in the database, and removed again. */
	@Test(timeout = 60000)
	public void testScanAndSyncDatabase() throws Exception {
		var sqlFile = Paths.get(getClass().getResource("/droid64/db/setup_h2.sql").toURI()).toString();
		DaoFactoryImpl.initialize("org.h2.Driver", "jdbc:h2:mem:scan;INIT=RUNSCRIPT FROM '" + sqlFile + "';DB_CLOSE_DELAY=-1",
				"unittest", "secret", 10, 0);
		var dao = DaoFactory.getDaoFactory().getDiskDao();
		for (var disk : dao.getAllDisks(false).collect(Collectors.toList())) {
			dao.delete(disk);
		}
		var root = tmp.newFolder("scan");
		new File(root, "deeper").mkdir();
		new File(root, ".hidden").mkdir();
		image("scan/one.d64", "A");
		image("scan/deeper/two.d64", "B");
		image("scan/.hidden/three.d64", "C");
		image("scan/.four.d64", "D");
		image("scan/skip.d64", "E");
		int found = mainPanel.scanForD64Files(root, Pattern.compile(".*skip.*"));
		Assert.assertEquals("one and two", 2, found);
		Assert.assertEquals(2, dao.getAllDisks(false).count());

		Files.delete(new File(root, "one.d64").toPath());
		var search = menu("Search");
		item(search, "Sync database and files").doClick();
		Assert.assertEquals("one is gone", 1, dao.getAllDisks(false).count());
		Assert.assertTrue(dialogs.titles().toString(), dialogs.titles().stream().anyMatch(t -> t.contains("Sync")));
	}

	/** The colour themes change the colours of the user interface. */
	@Test(timeout = 60000)
	public void testColourThemes() {
		var saved = new HashMap<Object, Object>();
		UIManager.getDefaults().forEach((k, v) -> {
			if (v instanceof Color) {
				saved.put(k, v);
			}
		});
		var colour = Setting.COLOUR.getInteger();
		try {
			var key = saved.keySet().iterator().next();
			for (int theme = 1; theme <= 6; theme++) {
				Setting.COLOUR.set(theme);
				var f = new JFrame();
				new MainPanel(f);
				f.dispose();
				Assert.assertNotNull(UIManager.getColor(key));
			}
		} finally {
			Setting.COLOUR.set(colour);
			saved.forEach(UIManager::put);
		}
	}

	private JTextArea console() {
		return DialogDriver.find(frame.getContentPane(), JTextArea.class).get(0);
	}

	private JMenu menu(String keyOrText) {
		var text = keyOrText.startsWith("droid64.") ? Utility.getMessage(keyOrText) : keyOrText;
		var bar = frame.getJMenuBar();
		for (int i = 0; i < bar.getMenuCount(); i++) {
			if (bar.getMenu(i) != null && text.equals(bar.getMenu(i).getText())) {
				return bar.getMenu(i);
			}
		}
		throw new AssertionError("No menu " + text);
	}

	private static JMenuItem item(JMenu menu, String keyOrText) {
		var text = keyOrText.startsWith("droid64.") ? Utility.getMessage(keyOrText) : keyOrText;
		for (int i = 0; i < menu.getItemCount(); i++) {
			if (menu.getItem(i) != null && text.equals(menu.getItem(i).getText())) {
				return menu.getItem(i);
			}
		}
		throw new AssertionError("No menu item " + text + " in " + menu.getText());
	}

	private static String names(DiskPanel panel) {
		return panel.getDirEntries().map(DirEntry::getName).filter(n -> !"..".equals(n)).collect(Collectors.joining(","));
	}

	private File image(String path, String... names) throws Exception {
		var file = new File(tmp.getRoot(), path);
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "TEST", "01"));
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
