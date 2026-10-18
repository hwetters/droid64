package droid64.gui;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;

import javax.swing.JTree;
import javax.swing.TransferHandler;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import droid64.cfg.Bookmark;
import droid64.cfg.BookmarkList;
import droid64.cfg.BookmarkType;

/**
 * Drag and drop of bookmarks. The tree:
 * <pre>
 * list            row 0
 *   A (folder)    row 1
 *     a1          row 2
 *     a2          row 3
 *   b             row 4
 *   C (folder)    row 5
 * </pre>
 */
public class TreeTransferHandlerTest {

	private final TreeTransferHandler handler = new TreeTransferHandler(null);
	private DefaultMutableTreeNode root;
	private DefaultMutableTreeNode folderA;
	private DefaultMutableTreeNode a1;
	private DefaultMutableTreeNode b;
	private DefaultMutableTreeNode folderC;
	private JTree tree;

	@Before
	public void setUp() {
		root = new DefaultMutableTreeNode(new BookmarkList());
		folderA = node("A", BookmarkType.FOLDER);
		a1 = node("a1", BookmarkType.DISKIMAGE);
		folderA.add(a1);
		folderA.add(node("a2", BookmarkType.DISKIMAGE));
		b = node("b", BookmarkType.DIRECTORY);
		folderC = node("C", BookmarkType.FOLDER);
		root.add(folderA);
		root.add(b);
		root.add(folderC);
		tree = new JTree(new DefaultTreeModel(root));
		for (int row = 0; row < tree.getRowCount(); row++) {
			tree.expandRow(row);
		}
		Assert.assertEquals(6, tree.getRowCount());
	}

	@Test
	public void testDropTargets() {
		tree.setSelectionRow(4);
		Assert.assertTrue("on a folder", handler.canDrop(tree, path(folderC), TransferHandler.MOVE));
		Assert.assertTrue("on the top", handler.canDrop(tree, path(root), TransferHandler.MOVE));
		Assert.assertFalse("on itself", handler.canDrop(tree, path(b), TransferHandler.MOVE));
		Assert.assertFalse("on a bookmark, not a folder", handler.canDrop(tree, path(a1), TransferHandler.MOVE));
		Assert.assertFalse("not on a node", handler.canDrop(tree, null, TransferHandler.MOVE));
		tree.clearSelection();
		Assert.assertFalse("nothing selected", handler.canDrop(tree, path(folderC), TransferHandler.MOVE));
	}

	/** A folder is only moved with all its bookmarks. */
	@Test
	public void testMoveFolder() {
		tree.setSelectionRow(1);
		Assert.assertFalse("without its bookmarks", handler.canDrop(tree, path(folderC), TransferHandler.MOVE));
		tree.setSelectionInterval(1, 2);
		Assert.assertFalse("with some of them", handler.canDrop(tree, path(folderC), TransferHandler.MOVE));
		tree.setSelectionInterval(1, 3);
		Assert.assertTrue("with all of them", handler.canDrop(tree, path(folderC), TransferHandler.MOVE));
	}

	/** A folder with bookmarks can't be copied to a higher level than it is on. */
	@Test
	public void testCopyFolder() {
		tree.setSelectionRow(1);
		Assert.assertTrue("same level", handler.canDrop(tree, path(folderC), TransferHandler.COPY));
		Assert.assertFalse("higher level", handler.canDrop(tree, path(root), TransferHandler.COPY));
		tree.setSelectionRow(2);
		Assert.assertTrue("a bookmark anywhere", handler.canDrop(tree, path(root), TransferHandler.COPY));
	}

	/** Moving a folder: copies of it and its bookmarks are added, and the folder is then removed. */
	@Test
	public void testMoveFolderIntoFolder() throws Exception {
		tree.setSelectionInterval(1, 3);
		var transferable = handler.createTransferable(tree);
		var flavor = transferable.getTransferDataFlavors()[0];
		Assert.assertTrue(transferable.isDataFlavorSupported(flavor));
		var nodes = (DefaultMutableTreeNode[]) transferable.getTransferData(flavor);
		Assert.assertEquals("the folder, with its bookmarks in it", 1, nodes.length);
		Assert.assertEquals(2, nodes[0].getChildCount());

		handler.insert(tree, nodes, path(folderC), -1);
		handler.exportDone(tree, transferable, TransferHandler.MOVE);
		Assert.assertEquals("A was moved", 2, root.getChildCount());
		Assert.assertEquals("A is in C", "A", name(folderC.getChildAt(0)));
		Assert.assertEquals("with its bookmarks", 2, folderC.getChildAt(0).getChildCount());
	}

	/** Copying siblings: they are added where dropped, and the originals stay. */
	@Test
	public void testCopySiblings() throws Exception {
		tree.setSelectionInterval(4, 5);
		var transferable = handler.createTransferable(tree);
		var nodes = (DefaultMutableTreeNode[]) transferable.getTransferData(transferable.getTransferDataFlavors()[0]);
		Assert.assertEquals(2, nodes.length);
		handler.insert(tree, nodes, path(folderA), 0);
		handler.exportDone(tree, transferable, TransferHandler.COPY);
		Assert.assertEquals("originals stay", 3, root.getChildCount());
		Assert.assertEquals("first in A", "b", name(folderA.getChildAt(0)));
		Assert.assertEquals("C", name(folderA.getChildAt(1)));
		Assert.assertEquals(4, folderA.getChildCount());
	}

	/** A selection which goes up a level ends there. */
	@Test
	public void testSelectionUpALevel() throws Exception {
		tree.setSelectionInterval(3, 4);
		var transferable = handler.createTransferable(tree);
		var nodes = (DefaultMutableTreeNode[]) transferable.getTransferData(transferable.getTransferDataFlavors()[0]);
		Assert.assertEquals("only a2", 1, nodes.length);
		Assert.assertEquals("a2", name(nodes[0]));
	}

	@Test
	public void testNothingToTransfer() {
		tree.clearSelection();
		Assert.assertNull(handler.createTransferable(tree));
	}

	@Test
	public void testWrongFlavor() {
		tree.setSelectionRow(4);
		var transferable = handler.createTransferable(tree);
		Assert.assertFalse(transferable.isDataFlavorSupported(DataFlavor.stringFlavor));
		Assert.assertThrows(UnsupportedFlavorException.class, () -> transferable.getTransferData(DataFlavor.stringFlavor));
	}

	/** Pasting, not dropping, is not supported. */
	@Test
	public void testNotADrop() {
		tree.setSelectionRow(4);
		var support = new TransferHandler.TransferSupport(tree, handler.createTransferable(tree));
		Assert.assertFalse(handler.canImport(support));
		Assert.assertFalse(handler.importData(support));
		Assert.assertEquals(TransferHandler.COPY_OR_MOVE, handler.getSourceActions(tree));
		Assert.assertEquals(TreeTransferHandler.class.getName(), handler.toString());
	}

	private static DefaultMutableTreeNode node(String name, BookmarkType type) {
		var bookmark = new Bookmark();
		bookmark.setName(name);
		bookmark.setBookmarkType(type);
		return new DefaultMutableTreeNode(bookmark);
	}

	private static String name(Object node) {
		return ((Bookmark) ((DefaultMutableTreeNode) node).getUserObject()).getName();
	}

	private static TreePath path(DefaultMutableTreeNode node) {
		return new TreePath(node.getPath());
	}
}
