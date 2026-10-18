package droid64.gui;

import java.awt.Container;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.JFormattedTextField;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.CbmFile;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FileType;

/** The hex view of a block of a disk image: following links, moving between blocks, and changing bytes. */
public class HexViewPanelBlockTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	private File file;
	private DiskImage image;

	@Before
	public void setUp() throws Exception {
		file = new File(tmp.getRoot(), "hex.d64");
		var console = new StringOutputStream();
		Assert.assertTrue(DiskImageType.D64.getInstance(console).saveNewImage(file, "HEX", "01"));
		image = DiskImage.getDiskImage(file, console);
		image.readBAM();
		image.readDirectory();
		var cbmFile = new CbmFile();
		cbmFile.setName("FILE");
		cbmFile.setNameAsBytes("FILE".getBytes());
		cbmFile.setFileType(FileType.PRG);
		Assert.assertTrue(image.saveFile(cbmFile, false, new byte[600]));
		// Block 1/0: a link split over two rows, at the end of the first, and a link to a sector the track doesn't have
		int block = image.getSectorOffset(1, 0);
		image.setCbmDiskValue(block + 15, 17);
		image.setCbmDiskValue(block + 16, 2);
		image.setCbmDiskValue(block + 32, 1);
		image.setCbmDiskValue(block + 33, 21);
	}

	/** The first bytes of a block link to the next block, which the button goes to. */
	@Test
	public void testFollowLink() throws Exception {
		var panel = new HexViewPanel("block", null, 18, 0, image);
		var table = find(panel, JTable.class).get(0);
		// The first byte is selected when the block is shown
		var go = button(panel, "18:1");
		table.changeSelection(0, 1, false, false);
		Assert.assertTrue("the link at the start of the block", go.isEnabled());
		Assert.assertEquals("18:1", go.getText());
		go.doClick();
		var fields = find(panel, JFormattedTextField.class);
		Assert.assertEquals(18, fields.get(0).getValue());
		Assert.assertEquals(1, fields.get(1).getValue());
		Assert.assertEquals(" $016600 ", offsetField(panel).getText());

		// The directory block links to no block: track 0
		table.changeSelection(0, 1, false, false);
		Assert.assertFalse(go.isEnabled());
		table.changeSelection(0, 0, false, false);
		Assert.assertFalse("the address column", go.isEnabled());
	}

	@Test
	public void testLinkOverTwoRows() throws Exception {
		var panel = new HexViewPanel("block", null, 1, 0, image);
		var table = find(panel, JTable.class).get(0);
		var go = button(panel, "---:---");
		table.changeSelection(0, 16, false, false);
		Assert.assertEquals("17:2", go.getText());
		table.changeSelection(2, 1, false, false);
		Assert.assertFalse("track 1 has no sector 21", go.isEnabled());
		table.changeSelection(2, 17, false, false);
		Assert.assertFalse("the text column", go.isEnabled());
	}

	@Test
	public void testNextAndPreviousBlock() throws Exception {
		var panel = new HexViewPanel("block", null, 1, 20, image);
		var fields = find(panel, JFormattedTextField.class);
		button(panel, "+").doClick();
		Assert.assertEquals("the next track", 2, fields.get(0).getValue());
		Assert.assertEquals(0, fields.get(1).getValue());
		button(panel, "-").doClick();
		Assert.assertEquals(1, fields.get(0).getValue());
		Assert.assertEquals(20, fields.get(1).getValue());

		fields.get(0).setValue(18);
		fields.get(1).setValue(1);
		fields.get(1).postActionEvent();
		Assert.assertEquals(" $016600 ", offsetField(panel).getText());
		// A track with fewer sectors: the sector is the last one
		fields.get(1).setValue(20);
		fields.get(0).setValue(31);
		fields.get(0).postActionEvent();
		Assert.assertEquals(31, fields.get(0).getValue());
		Assert.assertEquals(16, fields.get(1).getValue());
	}

	/** A changed byte is written to the image when applied. */
	@Test
	public void testChangeByte() throws Exception {
		var panel = new HexViewPanel("block", null, 1, 0, image);
		var table = find(panel, JTable.class).get(0);
		var apply = button(panel, "Apply");
		Assert.assertFalse(apply.isEnabled());
		// Typed into the cell
		Assert.assertTrue(table.editCellAt(3, 5));
		((JTextField) table.getEditorComponent()).setText("AB");
		table.getCellEditor().stopCellEditing();
		Assert.assertTrue("changed", apply.isEnabled());
		apply.doClick();
		Assert.assertFalse(apply.isEnabled());
		var saved = Files.readAllBytes(file.toPath());
		Assert.assertEquals((byte) 0xab, saved[image.getSectorOffset(1, 0) + 3 * 16 + 4]);
	}

	/** Characters typed in the ASCII column change the bytes, from the selected one, and go on to the next row. */
	@Test
	public void testTypeInAsciiColumn() throws Exception {
		var panel = new HexViewPanel("block", null, 1, 0, image);
		var table = find(panel, JTable.class).get(0);
		var apply = button(panel, "Apply");
		// The byte at column 4 of row 3 is selected, and then its character in the ASCII column
		table.changeSelection(3, 5, false, false);
		table.changeSelection(3, 17, false, false);
		type(table, "Hi!");
		// The last character of row 3, and on to the first one of row 4
		table.changeSelection(3, 16, false, false);
		table.changeSelection(3, 17, false, false);
		type(table, "AB");
		Assert.assertEquals("on the next row", 4, table.getSelectedRow());
		// Not a character of the ASCII column
		type(table, "\u00e4\n");
		Assert.assertEquals("41", table.getValueAt(3, 16));
		Assert.assertTrue("changed", apply.isEnabled());
		apply.doClick();
		var saved = Files.readAllBytes(file.toPath());
		int block = image.getSectorOffset(1, 0);
		Assert.assertEquals("Hi!", new String(saved, block + 3 * 16 + 4, 3, java.nio.charset.StandardCharsets.US_ASCII));
		Assert.assertEquals('A', saved[block + 3 * 16 + 15]);
		Assert.assertEquals('B', saved[block + 4 * 16]);
		Assert.assertEquals("nothing else", 0, saved[block + 4 * 16 + 1]);
	}

	/** A file can't be changed, also not in the ASCII column. */
	@Test
	public void testTypeInAsciiColumnOfFile() {
		var data = new byte[64];
		var panel = new HexViewPanel("file", null, "FILE", data, data.length, false);
		var table = find(panel, JTable.class).get(0);
		table.changeSelection(0, 17, false, false);
		type(table, "X");
		Assert.assertEquals("00", table.getValueAt(0, 1));
		Assert.assertEquals(0, data[0]);
	}

	/**
	 * In C64 mode the text column shows PETSCII, and typing in it gives PETSCII like the C64 keyboard: a letter is the
	 * letter, a shifted letter its graphic character. Characters no key gives are ignored. Without C64 mode, it is
	 * ASCII again.
	 */
	@Test
	public void testTypePetsciiInC64Mode() throws Exception {
		var panel = new HexViewPanel("block", null, 18, 0, image);
		var table = find(panel, JTable.class).get(0);
		var c64 = button(panel, "C64 mode");
		c64.doClick();
		Assert.assertEquals("header", "PETSCII", table.getColumnModel().getColumn(17).getHeaderValue());
		table.changeSelection(0, 17, false, false);
		type(table, "aA1{\u00a3^_");
		var expected = new String[] { "41", "C1", "31", "5C", "5E", "5F" };
		for (int i = 0; i < expected.length; i++) {
			Assert.assertEquals("byte " + i, expected[i], table.getValueAt(0, i + 1));
		}
		var text = (String) table.getValueAt(0, 17);
		Assert.assertEquals("letter", 'A', text.charAt(0));
		Assert.assertEquals("graphic character in the C64 font", 'a', text.charAt(1));
		Assert.assertEquals("pound", '\\', text.charAt(3));
		Assert.assertEquals("left arrow in the C64 font", '_', text.charAt(5));
		Assert.assertEquals("in the image", 0xc1, image.getBlock(18, 0)[1] & 0xff);
		c64.doClick();
		Assert.assertEquals("header", "ASCII", table.getColumnModel().getColumn(17).getHeaderValue());
		// From the first byte of the row, to its character
		table.changeSelection(1, 1, false, false);
		table.changeSelection(1, 17, false, false);
		type(table, "aA");
		Assert.assertEquals("ASCII again", "61", table.getValueAt(1, 1));
		Assert.assertEquals("ASCII again", "41", table.getValueAt(1, 2));
	}

	private static void type(JTable table, String text) {
		for (var c : text.toCharArray()) {
			var event = new java.awt.event.KeyEvent(table, java.awt.event.KeyEvent.KEY_TYPED, 0, 0, java.awt.event.KeyEvent.VK_UNDEFINED, c);
			for (var listener : table.getKeyListeners()) {
				listener.keyTyped(event);
			}
		}
	}

	/** The block as code, and the C64 font, in both modes. */
	@Test
	public void testModes() throws Exception {
		var panel = new HexViewPanel("block", null, 18, 0, image);
		var mode = find(panel, AbstractButton.class).stream().filter(b -> b.getMnemonic() == 'M').findFirst().orElseThrow();
		var c64 = button(panel, "C64 mode");
		var table = find(panel, JTable.class).get(0);
		var systemFont = table.getFont();
		c64.doClick();
		Assert.assertNotEquals("C64 font", systemFont, table.getFont());
		var hexText = mode.getText();
		mode.doClick();
		Assert.assertNotEquals(hexText, mode.getText());
		var asm = find(panel, JTextArea.class).get(0);
		Assert.assertFalse("code", asm.getText().isEmpty());
		Assert.assertEquals("its own font setting", systemFont, asm.getFont());
		c64.doClick();
		Assert.assertNotEquals(systemFont, asm.getFont());
		mode.doClick();
		Assert.assertEquals(hexText, mode.getText());
		Assert.assertNotEquals("C64 font again", systemFont, table.getFont());
	}

	@Test
	public void testFileAsCode() {
		var program = new byte[] { 0x01, 0x08, (byte) 0xa9, 0x00, 0x60 };
		var panel = new HexViewPanel("file", null, "PROGRAM", program, program.length, true);
		var mode = find(panel, AbstractButton.class).stream().filter(b -> b.getMnemonic() == 'M').findFirst().orElseThrow();
		mode.doClick();
		var code = find(panel, JTextArea.class).get(0).getText();
		Assert.assertTrue(code, code.contains("LDA"));
		Assert.assertTrue(code, code.contains("RTS"));
	}

	/** Address, bytes and text have colors of their own, also when selected. */
	@Test
	public void testCellColors() throws Exception {
		var panel = new HexViewPanel("block", null, 18, 0, image);
		var table = find(panel, JTable.class).get(0);
		var colors = new ArrayList<java.awt.Color>();
		for (int column : new int[] { 0, 5, 17 }) {
			for (boolean selected : new boolean[] { false, true }) {
				var cell = table.getCellRenderer(1, column).getTableCellRendererComponent(table, "00", selected, false, 1, column);
				colors.add(cell.getBackground());
			}
		}
		Assert.assertNotEquals("hex selected", colors.get(2), colors.get(3));
		Assert.assertNotEquals("address and hex", colors.get(0), colors.get(2));
		Assert.assertNotEquals("address selected", colors.get(0), colors.get(1));
	}

	private static JTextField offsetField(Container panel) {
		return find(panel, JTextField.class).stream().filter(f -> !(f instanceof JFormattedTextField)).findFirst().orElseThrow();
	}

	private static AbstractButton button(Container panel, String text) {
		return find(panel, AbstractButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
				.orElseThrow(() -> new AssertionError("No button " + text));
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
