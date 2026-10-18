package droid64.gui;

import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;

import javax.swing.JFrame;
import javax.swing.JMenuItem;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The bookmarks dialog: its popup menu adds folders and separators, edits and deletes bookmarks, and it is saved. */
public class BookmarkManageTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private JFrame frame;
	private BookmarkTree tree;
	private File file;
	private DialogDriver dialogs;

	@Before
	public void setUp() throws Exception {
		file = new File(tmp.getRoot(), "bookmarks.xml");
		try (var in = getClass().getResourceAsStream("bookmarks.xml")) {
			Files.write(file.toPath(), in.readAllBytes());
		}
		frame = new JFrame();
		tree = new BookmarkTree(new MainPanel(frame), new StringOutputStream());
		tree.load(file);
		dialogs = new DialogDriver();
	}

	@After
	public void tearDown() {
		dialogs.close();
		frame.dispose();
	}

	/** The items of the popup menu of a bookmark: a separator and a folder after it, edit, and delete. */
	@Test(timeout = 60000)
	public void testPopupMenu() throws Exception {
		int before = tree.getRowCount();
		Assert.assertTrue("bookmarks to work with", before > 1);
		item(selected(), "New separator").doClick();
		dialogs.then(DialogDriver.type("Games"));
		item(selected(), "New Folder...").doClick();
		item(selected(), "Edit...").doClick();
		item(selected(), "Delete").doClick();

		Assert.assertTrue("the dialogs: " + dialogs.titles(), dialogs.titles().size() >= 2);
		var saved = Files.readString(file.toPath());
		Assert.assertTrue("the new folder is saved", saved.contains("<name>Games</name>"));
		Assert.assertTrue("the separator is saved", saved.contains("<bookmarkType>SEPARATOR</bookmarkType>"));
		Assert.assertEquals("added two, deleted one", before + 1, tree.getRowCount());
		Assert.assertEquals("without a bookmark: only new folder and separator", 2, tree.createPopupMenu(null).getComponentCount());
	}

	/** The dialog shows the tree, and saves it when it is closed. */
	@Test(timeout = 60000)
	public void testManageDialog() throws Exception {
		Files.delete(file.toPath());
		tree.showTree();
		Assert.assertEquals(1, dialogs.titles().size());
		Assert.assertTrue("saved", Files.readString(file.toPath()).contains("Linux folder"));
	}

	/** A double click on a bookmark shows it. */
	@Test(timeout = 60000)
	public void testDoubleClick() {
		tree.setSelectionRow(0);
		var event = new MouseEvent(tree, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 2, false);
		for (var listener : tree.getMouseListeners()) {
			listener.mousePressed(event);
		}
		Assert.assertEquals("the bookmark dialog", 1, dialogs.titles().size());
	}

	private javax.swing.tree.DefaultMutableTreeNode selected() {
		tree.setSelectionRow(0);
		return (javax.swing.tree.DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
	}

	private JMenuItem item(javax.swing.tree.DefaultMutableTreeNode node, String text) {
		for (var c : tree.createPopupMenu(node).getComponents()) {
			if (c instanceof JMenuItem && text.equals(((JMenuItem) c).getText())) {
				return (JMenuItem) c;
			}
		}
		throw new AssertionError("No popup menu item " + text);
	}
}
