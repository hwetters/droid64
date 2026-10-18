package droid64.gui;

import java.awt.event.MouseEvent;
import java.io.File;

import javax.swing.JDialog;
import javax.swing.JTable;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.Mockito;

import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.Utility;
import droid64.gui.BAMPanel.BamState;

/** Editing the BAM: blocks are marked used and free by clicking them, or by the menu for the selected blocks. */
public class BAMPanelEditTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private File file;
	private DiskImage image;
	private BAMPanel panel;
	private JTable table;
	private DialogDriver dialogs;

	@Before
	public void setUp() throws Exception {
		file = new File(tmp.getRoot(), "bam.d64");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "BAM", "01"));
		image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		panel = new BAMPanel(Mockito.mock(MainPanel.class));
		panel.setDialog(Mockito.mock(JDialog.class));
		panel.show("BAM", image.getBamTable(), image, true);
		table = DialogDriver.find(panel, JTable.class).get(0);
		dialogs = new DialogDriver();
	}

	@After
	public void tearDown() {
		dialogs.close();
	}

	/** In edit mode, a click marks a free block used, and a used block free. The image is saved with the button. */
	@Test(timeout = 30000)
	public void testToggleAndSave() {
		Assert.assertTrue(image.isSectorFree(1, 4));
		button(Resources.DROID64_BAM_EDIT).doClick();
		click(0, 5, 1);
		Assert.assertFalse("used", image.isSectorFree(1, 4));
		Assert.assertEquals(BamState.USED, table.getValueAt(0, 5));
		var save = button(Resources.DROID64_BAM_SAVE);
		Assert.assertTrue(save.isEnabled());
		save.doClick();
		Assert.assertFalse("saved", save.isEnabled());
		Assert.assertFalse("in the file", reload().isSectorFree(1, 4));

		click(0, 5, 1);
		Assert.assertTrue("free again", image.isSectorFree(1, 4));
		Assert.assertEquals(BamState.FREE, table.getValueAt(0, 5));
		click(0, 0, 1);
		Assert.assertTrue("the track column is not a block", image.isSectorFree(1, 4));
	}

	/** The menu marks all selected blocks. */
	@Test(timeout = 30000)
	public void testSelectedBlocks() {
		button(Resources.DROID64_BAM_EDIT).doClick();
		table.changeSelection(1, 1, false, false);
		table.changeSelection(1, 4, false, true);
		menu(Resources.DROID64_BAM_ALLOCATE).doClick();
		for (int sector = 0; sector < 4; sector++) {
			Assert.assertFalse("track 2 sector " + sector, image.isSectorFree(2, sector));
		}
		Assert.assertTrue(image.isSectorFree(2, 4));
		menu(Resources.DROID64_BAM_FREE).doClick();
		for (int sector = 0; sector < 4; sector++) {
			Assert.assertTrue("free again " + sector, image.isSectorFree(2, sector));
		}
		Assert.assertTrue(button(Resources.DROID64_BAM_SAVE).isEnabled());
	}

	/** In view mode, a double click shows the block, and a click changes nothing. */
	@Test(timeout = 30000)
	public void testViewBlock() {
		button(Resources.DROID64_BAM_VIEW).doClick();
		click(17, 1, 1);
		Assert.assertEquals("not changed", reload().isSectorFree(18, 0), image.isSectorFree(18, 0));
		click(17, 1, 2);
		Assert.assertEquals("the block", 1, dialogs.titles().size());
		Assert.assertTrue(dialogs.titles().get(0).contains("Block view"));
	}

	private DiskImage reload() {
		try {
			var reloaded = DiskImage.getDiskImage(file, new StringOutputStream());
			reloaded.readBAM();
			return reloaded;
		} catch (Exception e) {
			throw new AssertionError(e);
		}
	}

	private void click(int row, int column, int clicks) {
		var cell = table.getCellRect(row, column, true);
		var event = new MouseEvent(table, MouseEvent.MOUSE_PRESSED, 0, 0, cell.x + 1, cell.y + 1, clicks, false);
		for (var listener : table.getMouseListeners()) {
			listener.mousePressed(event);
		}
	}

	private javax.swing.AbstractButton button(String key) {
		var text = Utility.getMessage(key);
		return DialogDriver.find(panel, javax.swing.AbstractButton.class).stream().filter(b -> text.equals(b.getText()))
				.findFirst().orElseThrow(() -> new AssertionError("No button " + text));
	}

	private javax.swing.JMenuItem menu(String key) {
		var text = Utility.getMessage(key);
		for (var c : table.getComponentPopupMenu().getComponents()) {
			if (c instanceof javax.swing.JMenuItem && text.equals(((javax.swing.JMenuItem) c).getText())) {
				return (javax.swing.JMenuItem) c;
			}
		}
		throw new AssertionError("No menu item " + text);
	}
}
