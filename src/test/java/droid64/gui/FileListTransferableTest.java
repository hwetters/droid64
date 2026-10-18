package droid64.gui;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.util.Arrays;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

/** Files dragged from a panel to the desktop or a file manager. */
public class FileListTransferableTest {

	private final File a = new File("/tmp/game one.d64");
	private final File b = new File("/tmp/game2.d81");
	private final FileListTransferable transferable = new FileListTransferable(List.of(a, b));

	@Test
	public void testFileList() throws Exception {
		Assert.assertTrue(transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor));
		Assert.assertEquals(List.of(a, b), transferable.getTransferData(DataFlavor.javaFileListFlavor));
	}

	/** File managers on Linux read a URI list, with a line for each file */
	@Test
	public void testUriList() throws Exception {
		var uriList = new DataFlavor("text/uri-list;class=java.lang.String");
		Assert.assertTrue(transferable.isDataFlavorSupported(uriList));
		var text = (String) transferable.getTransferData(uriList);
		Assert.assertEquals(a.toURI() + "\r\n" + b.toURI() + "\r\n", text);
		Assert.assertTrue("spaces are escaped", text.contains("game%20one.d64"));
	}

	@Test
	public void testPaths() throws Exception {
		Assert.assertTrue(transferable.isDataFlavorSupported(DataFlavor.stringFlavor));
		Assert.assertEquals(a.getPath() + "\n" + b.getPath(), transferable.getTransferData(DataFlavor.stringFlavor));
	}

	/** Files dragged from a panel, with the listing as text, and the panel, which only DroiD64 knows */
	@Test
	public void testFromPanel() throws Exception {
		var panel = org.mockito.Mockito.mock(DiskPanel.class);
		var fromPanel = new FileListTransferable(List.of(a), "0 \"DISK\" 01 2A", panel);
		Assert.assertEquals(List.of(a), fromPanel.getTransferData(DataFlavor.javaFileListFlavor));
		Assert.assertEquals("0 \"DISK\" 01 2A", fromPanel.getTransferData(DataFlavor.stringFlavor));
		Assert.assertSame(panel, fromPanel.getTransferData(FileListTransferable.SOURCE_PANEL_FLAVOR));
		Assert.assertFalse("not from a panel", transferable.isDataFlavorSupported(FileListTransferable.SOURCE_PANEL_FLAVOR));
	}

	@Test
	public void testUnsupportedFlavor() {
		Assert.assertEquals(3, transferable.getTransferDataFlavors().length);
		Assert.assertFalse(transferable.isDataFlavorSupported(DataFlavor.imageFlavor));
		Assert.assertThrows(UnsupportedFlavorException.class, () -> transferable.getTransferData(DataFlavor.imageFlavor));
	}

	/**
	 * Files which are made when they are asked for are not made for a drop on a panel, or for the text, and only once
	 * for the files and their URIs.
	 */
	@Test
	public void testFilesMadeWhenAskedFor() throws Exception {
		var made = new java.util.concurrent.atomic.AtomicInteger();
		var panel = org.mockito.Mockito.mock(DiskPanel.class);
		var lazy = new FileListTransferable(() -> {
			made.incrementAndGet();
			return List.of(a);
		}, "listing", panel);
		Assert.assertSame(panel, lazy.getTransferData(FileListTransferable.SOURCE_PANEL_FLAVOR));
		Assert.assertEquals("listing", lazy.getTransferData(DataFlavor.stringFlavor));
		Assert.assertEquals("not made for a panel or the text", 0, made.get());
		Assert.assertEquals(List.of(a), lazy.getTransferData(DataFlavor.javaFileListFlavor));
		var uris = Arrays.stream(lazy.getTransferDataFlavors()).filter(f -> f.getMimeType().startsWith("text/uri-list")).findFirst().orElseThrow();
		Assert.assertEquals(a.toURI() + "\r\n", lazy.getTransferData(uris));
		Assert.assertEquals("made once", 1, made.get());
	}
}
