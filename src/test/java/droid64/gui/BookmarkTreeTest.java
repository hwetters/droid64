package droid64.gui;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

import javax.swing.JFrame;
import javax.swing.tree.DefaultMutableTreeNode;

import org.junit.Assert;
import org.junit.Test;

import droid64.cfg.Bookmark;
import droid64.cfg.BookmarkType;

public class BookmarkTreeTest {

	private static final String BOOKMARK_FILE_NAME = "bookmarks.xml";

	@Test
	public void test() throws IOException {

		String bookmarkFile = null;
		try {
			bookmarkFile = Paths.get(getClass().getResource(BOOKMARK_FILE_NAME).toURI()).toString();
		} catch (URISyntaxException e) {
			Assert.fail(e.getMessage());
		}
		
		var bf = new File(bookmarkFile);
		Assert.assertTrue("bookmark file missing", bf.exists());
		
		var tmp =  getTempFile("_book.xml", true);
		Files.copy(bf.toPath(), tmp.toPath(),  StandardCopyOption.REPLACE_EXISTING);
		var consoleStream = new StringOutputStream();

		var bt = new BookmarkTree(new MainPanel(new JFrame()), consoleStream);
		bt.load(new File("/tmp/doid64/test/missing_bookmark_file.xml"));
		Assert.assertEquals("menuitems.size 0", 0, bt.getMenuItems().size());
		bt.load(tmp);
		Assert.assertEquals("menuitems.size 1", 6, bt.getMenuItems().size());

		var b1 = new Bookmark();
		b1.setBookmarkType(BookmarkType.DIRECTORY);
		bt.addEntry(b1, null);
		Assert.assertEquals("menuitems.size 2", 7, bt.getMenuItems().size());

		var b2 = new Bookmark();
		b2.setBookmarkType(BookmarkType.DIRECTORY);
		bt.addEntry(b2, (DefaultMutableTreeNode) bt.getModel().getRoot());
		Assert.assertEquals("menuitems.size 3", 8, bt.getMenuItems().size());
	}


	private File getTempFile(String suffix, boolean deleteOnExit) throws IOException {
		var tmpFile = File.createTempFile("UnitTest_", suffix);
		if (deleteOnExit) {
			tmpFile.deleteOnExit();
		}
		return tmpFile;
	}

	/** A folder on an FTP server has an icon of its own: a computer. */
	@Test
	public void testDirectoryIcons() {
		var local = new droid64.cfg.Bookmark();
		local.setPath("/home/c64");
		var ftp = new droid64.cfg.Bookmark();
		ftp.setPath("ftp://ftp.example.com/pub/");
		// The factory makes a new icon each time: the kind of icon is its class
		Assert.assertEquals(javax.swing.plaf.metal.MetalIconFactory.getTreeFolderIcon().getClass(), BookmarkTree.getDirectoryIcon(local).getClass());
		Assert.assertEquals(javax.swing.plaf.metal.MetalIconFactory.getTreeComputerIcon().getClass(), BookmarkTree.getDirectoryIcon(ftp).getClass());
	}
}
