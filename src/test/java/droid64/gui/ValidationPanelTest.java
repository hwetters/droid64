package droid64.gui;

import java.awt.Container;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JTable;
import javax.swing.JTextArea;

import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;

import droid64.d64.ValidationError;

public class ValidationPanelTest {

	@Test
	public void test() {
		var dialogMock = Mockito.mock(JDialog.class);
		var diskPanelMock = Mockito.mock(DiskPanel.class);
		var list = new ArrayList<ValidationError>();
		list.add(ValidationError.Error.ERROR_TOO_MANY.getError(1, 1));
		ValidationPanel vp = new ValidationPanel(null);
		vp.setDialog(dialogMock);
		vp.parseErrors(list);
		vp.show(list, diskPanelMock);
		vp.show(new ArrayList<>(), diskPanelMock);
		vp.show(null, diskPanelMock);
		Mockito.verify(dialogMock, Mockito.times(3)).setContentPane(vp);
		Mockito.verify(dialogMock, Mockito.times(3)).setVisible(true);
	}

	/** Clicking an error shows its blocks, and the checked errors are repaired. */
	@Test
	public void testShowBlocksAndRepair() {
		var diskPanel = Mockito.mock(DiskPanel.class);
		var errors = new ArrayList<ValidationError>();
		for (int s = 0; s < 9; s++) {
			errors.add(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED.getError(17, s));
		}
		errors.add(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED.getError(18, 4, "GAME"));
		var panel = new ValidationPanel(null);
		panel.setDialog(Mockito.mock(JDialog.class));
		panel.show(errors, diskPanel);

		var table = find(panel, JTable.class).get(0);
		var text = find(panel, JTextArea.class).get(0);
		Assert.assertEquals(2, table.getRowCount());
		int fileRow = row(table, ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED);
		int blockRow = 1 - fileRow;
		click(table, fileRow);
		Assert.assertTrue(text.getText(), text.getText().contains(" 18/4   GAME"));
		click(table, blockRow);
		Assert.assertTrue("eight blocks to a line", text.getText().contains(" 17/7  \n 17/8"));
		Assert.assertEquals("9", table.getValueAt(blockRow, 2));

		var repair = find(panel, JButton.class).stream().filter(b -> "Repair".equals(b.getText())).findFirst().orElseThrow();
		Assert.assertTrue(repair.isEnabled());
		Mockito.when(diskPanel.repairValidationErrors(Mockito.anyList())).thenReturn(new ArrayList<>());
		repair.doClick();
		Mockito.verify(diskPanel, Mockito.never()).repairValidationErrors(Mockito.anyList());
		table.setValueAt(Boolean.TRUE, blockRow, 0);
		Assert.assertEquals(Boolean.TRUE, table.getValueAt(blockRow, 0));
		repair.doClick();
		Mockito.verify(diskPanel).repairValidationErrors(List.of(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED));
		Assert.assertFalse("nothing left to repair", repair.isEnabled());
		Assert.assertEquals(0, table.getRowCount());
	}

	/** A CP/M allocation unit outside of the image is shown as the unit, as it has no track and sector. */
	@Test
	public void testCpmAllocationUnit() {
		var errors = new ArrayList<ValidationError>();
		errors.add(ValidationError.Error.ERROR_CPM_ALLOCATION_UNIT_OUTSIDE_IMAGE.getAllocationUnitError(43485, "WS.COM"));
		var panel = new ValidationPanel(null);
		panel.setDialog(Mockito.mock(JDialog.class));
		panel.show(errors, Mockito.mock(DiskPanel.class));
		var table = find(panel, JTable.class).get(0);
		var text = find(panel, JTextArea.class).get(0);
		click(table, row(table, ValidationError.Error.ERROR_CPM_ALLOCATION_UNIT_OUTSIDE_IMAGE));
		Assert.assertTrue(text.getText(), text.getText().contains("Allocation unit"));
		Assert.assertTrue(text.getText(), text.getText().contains("unit 43485 WS.COM"));
		Assert.assertFalse(text.getText(), text.getText().contains("0/43485"));
	}

	private static int row(JTable table, ValidationError.Error error) {
		for (int r = 0; r < table.getRowCount(); r++) {
			if (error.toString().equals(table.getValueAt(r, 1))) {
				return r;
			}
		}
		throw new AssertionError(error + " not found");
	}

	private static void click(JTable table, int row) {
		int y = row * table.getRowHeight() + 1;
		for (var listener : table.getMouseListeners()) {
			listener.mousePressed(new MouseEvent(table, MouseEvent.MOUSE_PRESSED, 0, 0, 5, y, 1, false));
		}
	}

	private static <T> List<T> find(Container container, Class<T> type) {
		var found = new ArrayList<T>();
		for (var c : container.getComponents()) {
			if (type.isInstance(c)) {
				found.add(type.cast(c));
			}
			if (c instanceof Container) {
				found.addAll(find((Container) c, type));
			}
		}
		return found;
	}

}
