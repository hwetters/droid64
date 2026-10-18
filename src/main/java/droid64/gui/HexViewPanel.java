package droid64.gui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.util.Date;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.WindowConstants;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;

import droid64.DroiD64;
import droid64.d64.CbmException;
import droid64.d64.DiskImage;
import droid64.d64.ProgramParser;
import droid64.d64.TrackSector;
import droid64.d64.Utility;

/**
 * Class used to show a hex dump of a byte array.
 *
 * @author Henrik
 */
public class HexViewPanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final String ASM_MODE = Utility.getMessage(Resources.DROID64_HEXVIEW_ASMMODE);
	private static final String HEX_MODE = Utility.getMessage(Resources.DROID64_HEXVIEW_HEXMODE);
	private final MainPanel mainPanel;
	private final JButton modeButton = new JButton(HEX_MODE);
	private final JTextArea asmTextArea = new JTextArea();
	private final JPanel cards = new JPanel(new CardLayout());
	/** The table model */
	private final HexTableModel model = new HexTableModel() {

		private static final long serialVersionUID = 1L;

		@Override
		public void setValue(int index, int value) {
			diskImage.setCbmDiskValue(pos + index, value);
		}

	};
	private final JTable table = new JTable(model) {
		private static final long serialVersionUID = 1L;
		private final CustomCellRenderer renderer = new CustomCellRenderer();
		@Override
		public TableCellRenderer getCellRenderer(int row, int column) {
			return column == getColumnCount() - 1 ? asciiRenderer : renderer;
		}
	};
	private final AsciiCellRenderer asciiRenderer = new AsciiCellRenderer();
	private final JToggleButton c64ModeButton = new JToggleButton("C64 mode");
	private final JButton okButton = new JButton(Utility.getMessage(Resources.DROID64_HEXVIEW_CLOSE));
	private final JButton applyButton = new JButton(Utility.getMessage(Resources.DROID64_HEXVIEW_APPLY));

	private final boolean[] c64Modes = {false, false};
	private byte[] data;
	private final DiskImage diskImage;

	private JFormattedTextField trkField;
	private JFormattedTextField secField;
	private final JTextField offset = new JTextField("0", 8);

	private final JButton goBlockButton = new JButton("---:---");

	private final String title;
	private int selectedTrack = -1;
	private int selectedSector = -1;

	private int pos = 0;
	/** The character in the ASCII column which corresponds to the selected byte */
	private int asciiIndex = 0;

	/**
	 * Constructor for disk image block
	 * @param title the title
	 * @param mainPanel the maninPanel
	 * @param track the track
	 * @param sector the sector
	 * @param diskImage the diskImage
	 * @throws CbmException when block could not be retrieved
	 */
	public HexViewPanel (String title,  MainPanel mainPanel, int track, int sector, DiskImage diskImage) throws CbmException {
		this(title, mainPanel, diskImage.getBlock(track, sector), diskImage);
		add(createTrackSectorPanel(track, sector, diskImage), BorderLayout.NORTH);
		model.setReadOnly(false);
		setup(data, diskImage.getBlockSize(), "", false);
	}

	/**
	 * Constructor for file
	 * @param title String with window title
	 * @param mainPanel main panel
	 * @param fileName String with the file name to show.
	 * @param data a byte array with the data to show
	 * @param length the length of data to show
	 * @param readLoadAddr read load address
	 */
	public HexViewPanel (String title, MainPanel mainPanel, final String fileName, final byte[] data, final int length, final boolean readLoadAddr) {
		this(title, mainPanel, data, null);
		add(new JLabel(fileName), BorderLayout.NORTH);
		model.setReadOnly(true);
		setup(data, length, fileName, readLoadAddr);
	}

	/**
	 * The parts which are the same for a block and a file.
	 * @param diskImage the image of the block, or null for a file
	 */
	private HexViewPanel (String title, MainPanel mainPanel, final byte[] data, DiskImage diskImage) {
		this.title = title;
		this.data = data;
		this.mainPanel = mainPanel;
		this.diskImage = diskImage;
		setLayout(new BorderLayout());
	}

	public void showDialog() {
		final var dialog = new JDialog(mainPanel.getParent(), title, true);
		dialog.setContentPane(this);
		dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		okButton.addActionListener(e -> dialog.dispose());
		dialog.pack();
		dialog.setLocationRelativeTo(mainPanel.getParent());
		dialog.setVisible(true);
	}

	private void setup(byte[] data, int length, String label, boolean readLoadAddr) {

		model.loadData(data, length);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
		table.setShowGrid(true);
		table.setFont(getTableFont(false));
		table.getTableHeader().setReorderingAllowed(false);

		GuiHelper.keyNavigateTable(table);
		setupAsciiHighlight();

		resizeTable(false);

		applyButton.setEnabled(false);
		applyButton.setVisible(!model.isReadOnly());

		table.addPropertyChangeListener(e -> applyButton.setEnabled(model.isDirty()));

		JScrollPane asmScrollPane = new JScrollPane(asmTextArea);
		asmTextArea.setText(Utility.EMPTY);
		asmTextArea.setEditable(false);
		asmTextArea.setFont(getTableFont(false));

		GuiHelper.keyNavigateTextArea(asmTextArea, asmScrollPane);

		// Setup cards
		cards.add(new JScrollPane(table), HEX_MODE);
		cards.add(asmScrollPane, ASM_MODE);
		add(cards, BorderLayout.CENTER);

		add(drawButtons(length, readLoadAddr, label), BorderLayout.SOUTH);
		setSize(table.getWidth(), table.getHeight());
		addHierarchyListener(e -> GuiHelper.hierarchyListenerResizer(SwingUtilities.getWindowAncestor(this)));

		table.changeSelection(0, 1, false, false);
		table.requestFocus();
	}

	/** Highlight the ASCII character of the selected byte, and the byte of the selected ASCII character. */
	private void setupAsciiHighlight() {
		table.getSelectionModel().addListSelectionListener(ev -> asciiSelectionChanged());
		table.getColumnModel().getSelectionModel().addListSelectionListener(ev -> asciiSelectionChanged());
		table.addMouseListener(new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent ev) {
				int row = table.rowAtPoint(ev.getPoint());
				if (row >= 0 && table.columnAtPoint(ev.getPoint()) == getAsciiColumn()) {
					var rect = table.getCellRect(row, getAsciiColumn(), false);
					asciiIndex = getAsciiCharAt(row, ev.getX() - rect.x);
					table.repaint();
				}
			}
		});
		table.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent ev) {
				int row = table.getSelectedRow();
				if (row < 0 || table.getSelectedColumn() != getAsciiColumn() || ev.getModifiersEx() != 0) {
					return;
				}
				// Move between the characters of the ASCII column, before leaving it
				if (ev.getKeyCode() == KeyEvent.VK_LEFT && asciiIndex > 0) {
					asciiIndex--;
				} else if (ev.getKeyCode() == KeyEvent.VK_RIGHT && asciiIndex < getRowByteCount(row) - 1) {
					asciiIndex++;
				} else {
					return;
				}
				ev.consume();
				table.repaint();
			}

			@Override
			public void keyTyped(KeyEvent ev) {
				int row = table.getSelectedRow();
				if (row >= 0 && table.getSelectedColumn() == getAsciiColumn() && !model.isReadOnly() && typeAsciiChar(row, ev.getKeyChar())) {
					ev.consume();
				}
			}
		});
	}

	/**
	 * A character typed in the ASCII column replaces the selected byte, with the character as it is shown there, and
	 * the next character is selected, on the next row after the last one. In C64 mode it is PETSCII, as typed on the
	 * C64 keyboard: a shifted letter is the graphic character of the key.
	 * @return true when the character could be typed
	 */
	private boolean typeAsciiChar(int row, char c) {
		int value = model.isPetscii() ? Utility.getPetsciiOfTyped(c) : c;
		if (value < 0x20 || value > 0x7e && !model.isPetscii()) {
			return false;
		}
		model.setByte(row * (getAsciiColumn() - 1) + asciiIndex, value);
		applyButton.setEnabled(true);
		if (asciiIndex < getRowByteCount(row) - 1) {
			asciiIndex++;
		} else if (row + 1 < table.getRowCount()) {
			asciiIndex = 0;
			table.changeSelection(row + 1, getAsciiColumn(), false, false);
		}
		table.repaint();
		return true;
	}

	private void asciiSelectionChanged() {
		int col = table.getSelectedColumn();
		if (col > 0 && col < getAsciiColumn()) {
			asciiIndex = col - 1;
		}
		int row = table.getSelectedRow();
		if (row >= 0) {
			asciiIndex = Math.max(0, Math.min(asciiIndex, getRowByteCount(row) - 1));
		}
		// The partner cell can be far from the changed selection, so repaint everything
		table.repaint();
	}

	private int getAsciiColumn() {
		return model.getColumnCount() - 1;
	}

	/** @return the number of bytes shown on the row */
	private int getRowByteCount(int row) {
		int count = 0;
		while (count < getAsciiColumn() - 1 && model.getByteAt(row, count + 1) != null) {
			count++;
		}
		return count;
	}

	/** @return index of the character at x pixels into the ASCII cell of the row */
	private int getAsciiCharAt(int row, int x) {
		var text = model.getValueAt(row, getAsciiColumn());
		var fm = table.getFontMetrics(table.getFont());
		int left = asciiRenderer.getInsets().left;
		int last = getRowByteCount(row) - 1;
		for (int i = 0; i < last; i++) {
			left += fm.charWidth(text.charAt(i));
			if (x < left) {
				return i;
			}
		}
		return Math.max(last, 0);
	}

	private void tableSelectionAction(DiskImage diskImage) {
		try {
			selectedTrack = -1;
			selectedSector = -1;

			goBlockButton.setText("---:---");
			goBlockButton.setEnabled(false);

			int r = table.getSelectedRow();
			int c = table.getSelectedColumn();
			// Only the hex columns, between the address and the text
			if (r < 0 || c < 1 || c >= table.getColumnCount() - 1) {
				return;
			}

			int t = Integer.valueOf((String) table.getValueAt(r, c), 16);
			if (++c >= table.getColumnCount() - 1) {
				c = 1;
				if (++r >= table.getRowCount()) {
					return;
				}
			}
			int s = Integer.valueOf((String) table.getValueAt(r, c), 16);
			// The image knows its tracks and sectors, also where sectors are not numbered from 0
			diskImage.verifyTrackSector(t, s);
			selectedTrack = t;
			selectedSector = s;
			goBlockButton.setText(t + ":" + s);
			goBlockButton.setEnabled(true);

		} catch (NumberFormatException | CbmException ex) {
			// Not a track and sector
		}
	}

	private JPanel createTrackSectorPanel(int track, int sector, final DiskImage diskImage) {

		pos = diskImage.getSectorOffset(track, sector);
		offset.setText(getOffset(track, sector, diskImage));
		offset.setEditable(false);

		trkField = GuiHelper.getNumField(diskImage.getFirstTrack(), diskImage.getTrackCount() + diskImage.getFirstTrack(), track, 3);
		secField = GuiHelper.getNumField(diskImage.getFirstSector(), diskImage.getLastSector(), sector, 3);

		trkField.addActionListener(event -> {
			int trk = (int) trkField.getValue();
			int sec = (int) secField.getValue();
			int maxSect = diskImage.getMaxSectors(trk + diskImage.getFirstTrack() - 1) + diskImage.getFirstSector() - 1;
			if (sec > maxSect) {
				sec = maxSect;
			}
			loadBlock(trk, sec, diskImage);
		});
		secField.addActionListener(event -> loadBlock((int)trkField.getValue(), (int) secField.getValue(), diskImage));

		goBlockButton.setEnabled(false);
		goBlockButton.setMargin(new Insets(1, 4, 1, 4));
		goBlockButton.addActionListener(ev -> loadBlock(selectedTrack, selectedSector, diskImage));
		var downButton = new JButton("-");
		var upButton = new JButton("+");
		downButton.setMargin(new Insets(0,4,0,4));
		upButton.setMargin(new Insets(0,4,0,4));

		downButton.addActionListener(ev ->
			loadBlock(diskImage.getSector(diskImage.getSectorOffset((int)trkField.getValue(), (int) secField.getValue()) - diskImage.getBlockSize()), diskImage));
		upButton.addActionListener(ev ->
			loadBlock(diskImage.getSector(diskImage.getSectorOffset((int)trkField.getValue(), (int) secField.getValue()) + diskImage.getBlockSize()), diskImage));

		var upDownPanel = new JPanel(new GridLayout(1, 2));
		upDownPanel.add(downButton);
		upDownPanel.add(upButton);

		table.getSelectionModel().addListSelectionListener(ev ->  tableSelectionAction(diskImage));
		table.getColumnModel().addColumnModelListener(new DiskImageTableModelListener(diskImage));

		var panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
		panel.add(new JLabel("Track:"));
		panel.add(trkField);
		panel.add(new JLabel("Sector:"));
		panel.add(secField);
		panel.add(new JLabel("Offset:"));
		panel.add(offset);
		panel.add(upDownPanel);
		panel.add(goBlockButton);
		return panel;
	}

	private String getOffset(int trk, int sec, DiskImage diskImage) {
		return String.format(" $%06X ", diskImage.getSectorOffset(trk, sec));
	}

	private void loadBlock(TrackSector ts, final DiskImage diskImage) {
		if (ts != null) {
			loadBlock(ts.getTrack(), ts.getSector(), diskImage);
		}
	}

	private void loadBlock(int track, int sector, final DiskImage diskImage) {
		try {
			if (track == -1 || sector == -1) {
				return;
			}
			data = diskImage.getBlock(track, sector);
			table.clearSelection();
			asmTextArea.setText(Utility.EMPTY);
			trkField.setValue(track);
			secField.setValue(sector);
			model.loadData(data, data.length);
			pos = diskImage.getSectorOffset(track, sector);
			offset.setText(getOffset(track, sector, diskImage));
			String code = ProgramParser.parse(data, diskImage.getBlockSize(), false);
			asmTextArea.setText(code);
			asmTextArea.setCaretPosition(0);
			table.changeSelection(0, 1, false, false);
			table.requestFocus();
		} catch (CbmException e) { /* ignore */ }
	}

	private JPanel drawButtons(final int length, final boolean readLoadAddr, final String fileName) {
		modeButton.setMnemonic('m');
		modeButton.addActionListener(ae -> switchHexAsmMode(length, readLoadAddr));
		c64ModeButton.setMnemonic('c');
		c64ModeButton.addActionListener(ae -> switchFont(c64ModeButton.isSelected()));

		okButton.setMnemonic('o');
		okButton.setToolTipText(Utility.getMessage(Resources.DROID64_HEXVIEW_CLOSE_TOOLTIP));

		var printButton = new JButton(Utility.getMessage(Resources.DROID64_HEXVIEW_PRINT));
		printButton.setMnemonic('p');
		printButton.addActionListener(ae -> print(data, c64Modes[isHexMode() ? 0 : 1], fileName, isHexMode()));

		var saveButton = new JButton(Utility.getMessage(Resources.DROID64_HEXVIEW_SAVETEXT));
		saveButton.setMnemonic('s');
		saveButton.addActionListener(ae-> saveText(data, fileName, isHexMode()));

		var saveDataButton = new JButton(Utility.getMessage(Resources.DROID64_HEXVIEW_SAVEDATA));
		saveDataButton.setMnemonic('d');
		saveDataButton.addActionListener(ae-> saveData(data, fileName));

		applyButton.setMnemonic('a');
		applyButton.addActionListener(ae-> applyData());

		var buttonPanel = new JPanel();
		buttonPanel.add(modeButton);
		buttonPanel.add(c64ModeButton);
		buttonPanel.add(printButton);
		buttonPanel.add(saveButton);
		buttonPanel.add(saveDataButton);
		buttonPanel.add(applyButton);
		buttonPanel.add(okButton);
		return buttonPanel;
	}

	private void switchFont(boolean useCbmFont) {
		c64ModeButton.setSelected(useCbmFont);
		if (isHexMode()) {
			c64Modes[0] = useCbmFont;
			table.setFont(getTableFont(useCbmFont));
			// The text column shows, and is typed in, PETSCII in C64 mode
			model.setPetscii(useCbmFont);
			table.getColumnModel().getColumn(getAsciiColumn()).setHeaderValue(useCbmFont ? "PETSCII" : model.getColumnName(getAsciiColumn()));
			table.getTableHeader().repaint();
			resizeTable(useCbmFont);
		} else {
			c64Modes[1] = useCbmFont;
			asmTextArea.setFont(getTableFont(useCbmFont));
		}
	}

	private boolean isHexMode() {
		return HEX_MODE.equals(modeButton.getText());
	}

	private void switchHexAsmMode(int length, boolean readLoadAddr) {
		if (isHexMode()) {
			// from hex mode to asm mode
			modeButton.setText(ASM_MODE);
			if (Utility.EMPTY.equals(asmTextArea.getText())) {
				String code = ProgramParser.parse(data, length, readLoadAddr);
				asmTextArea.setText(code);
				asmTextArea.setCaretPosition(0);
			}
			switchFont(c64Modes[1]);
		} else {
			modeButton.setText(HEX_MODE);
			switchFont(c64Modes[0]);
			resizeTable(c64ModeButton.isSelected());
		}

		asmTextArea.setSize(table.getSize());
		CardLayout cl = (CardLayout) cards.getLayout();
		cl.show(cards, modeButton.getText());
	}

	private void resizeTable(boolean useCbmFont) {
		int chrWdt = table.getFontMetrics(getTableFont(useCbmFont)).stringWidth("w");
		int colWdt = chrWdt * 3;
		int addrWdt = chrWdt * 10;
		int ascWdt = chrWdt * model.getColumnCount();
		for (int i=0; i<table.getColumnCount(); i++) {
			var column = table.getColumnModel().getColumn(i);
			if (i == 0) {
				column.setPreferredWidth(addrWdt);
			} else if (i == (model.getColumnCount() - 1)) {
				column.setPreferredWidth(ascWdt);
			} else {
				column.setPreferredWidth(colWdt);
			}
		}
		int wdt = addrWdt + colWdt*(model.getColumnCount() - 2) + ascWdt;
		int hgt=0;
		for (int i=0; i<Math.min(model.getColumnCount() - 2, table.getRowCount()); i++) {
			hgt += table.getRowHeight(i);
		}
		ToolTipManager.sharedInstance().unregisterComponent(table);
		ToolTipManager.sharedInstance().unregisterComponent(table.getTableHeader());
		table.setPreferredScrollableViewportSize(new Dimension(wdt, hgt));
		table.setSize(wdt, hgt);
		table.invalidate();
	}

	private Font getTableFont(boolean useCbmFont) {
		return useCbmFont ? Setting.CBM_FONT.getFont() : Setting.SYS_FONT.getFont();
	}

	private void saveText(byte[] data, String fileName, boolean hexMode) {
		String[] ext = hexMode ? new String[] {".txt", ".asm"} : new String[] {".asm", ".txt"};
		String ftitle = hexMode ? Utility.getMessage(Resources.DROID64_HEXVIEW_SAVEHEX) : Utility.getMessage(Resources.DROID64_HEXVIEW_SAVEASM);
		String fname = FileDialogHelper.openTextFileDialog(ftitle, null, fileName, true, ext);
		if (fname != null) {
			String outString = hexMode ? Utility.hexDump(data) : asmTextArea.getText();
			if (!outString.isEmpty()) {
				writeToFile(new File(fname), outString);
			}
		}
	}

	private void saveData(byte[] data, String fileName) {
		String[] ext = new String[] {".dat", ".bin"};
		String ftitle = Utility.getMessage(Resources.DROID64_HEXVIEW_SAVEDATA);
		String fname = FileDialogHelper.openTextFileDialog(ftitle, null, fileName, true, ext);
		if (fname != null) {
			var file = new File(fname);
			try {
				Utility.writeFile(file, data);
			} catch (CbmException e) {
				mainPanel.appendConsole("Error: failed to write to file "+file.getName()+'\n'+e.getMessage());
			}
		}
	}

	private void applyData() {
		diskImage.save();
		model.setDirty(false);
		applyButton.setEnabled(false);
	}

	private void writeToFile(File saveFile, String outString) {
		try {
			Utility.writeFile(saveFile, outString);
		} catch (CbmException e) {
			mainPanel.appendConsole("Error: failed to write to file "+saveFile.getName()+'\n'+e.getMessage());
		}
	}

	private void print(final byte[] data, boolean useCbmfont, final String title, boolean hexmode) {
		var job = PrinterJob.getPrinterJob();
		if (hexmode) {
			job.setPageable(new PrintPageable(data, useCbmfont, title, mainPanel));
		} else {
			var header = String.format("; Created by %s version %s%n; %s%n%n", DroiD64.PROGNAME, DroiD64.VERSION, new Date().toString());
			if (useCbmfont) {
				header = header.toUpperCase();
			}
			job.setPageable(new PrintPageable(header + asmTextArea.getText(), "; " + title, useCbmfont, true, mainPanel));
		}
		mainPanel.appendConsole("Print " + (hexmode ? "hex" : "asm") + " mode using " + (useCbmfont ? "C64" : "system") + " font");
		if (job.printDialog()) {
			try {
				job.print();
			} catch (PrinterException e) {
				mainPanel.appendConsole("Failed to print: " + e);
			}
		}
	}

	private class DiskImageTableModelListener implements TableColumnModelListener {
		private final DiskImage diskImage;

		public DiskImageTableModelListener(DiskImage diskImage) {
			this.diskImage = diskImage;
		}

		@Override
		public void columnAdded(TableColumnModelEvent ev) { /* ignore*/	}

		@Override
		public void columnRemoved(TableColumnModelEvent ev) { /* ignore*/	}

		@Override
		public void columnMoved(TableColumnModelEvent ev) { /* ignore*/ }

		@Override
		public void columnMarginChanged(ChangeEvent ev) { /* ignore*/ }

		@Override
		public void columnSelectionChanged(ListSelectionEvent ev) {
			if (!ev.getValueIsAdjusting()) {
				tableSelectionAction(diskImage);
			}
		}
	}

	/** Class to handle colors of the table cells */
	private class CustomCellRenderer extends DefaultTableCellRenderer {

		private static final long serialVersionUID = 1L;
		@Override
		public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
			var rendererComp = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
			if (rendererComp instanceof JLabel) {
				((JLabel)rendererComp).putClientProperty("html.disable", Boolean.TRUE);
			}
			setColor(rendererComp, column, isSelected, table);
			// The byte of the selected ASCII character
			// The whole row counts as selected, so compare with the selected cell
			if (column == asciiIndex + 1 && row == table.getSelectedRow() && table.getSelectedColumn() == getAsciiColumn()) {
				rendererComp.setForeground(HexColor.PARTNER.fg);
				rendererComp.setBackground(HexColor.PARTNER.bg);
			}
			return rendererComp;
		}

		private void setColor(Component comp, int column, boolean isSelected, JTable table) {
			if (column == 0) {
				comp.setForeground(isSelected ? HexColor.ADDR_SELECTED.fg : HexColor.ADDR.fg);
				comp.setBackground(isSelected ? HexColor.ADDR_SELECTED.bg : HexColor.ADDR.bg);
			} else if (column == table.getColumnCount() - 1) {
				comp.setForeground(isSelected ? HexColor.ASCII_SELECTED.fg : HexColor.ASCII.fg);
				comp.setBackground(isSelected ? HexColor.ASCII_SELECTED.bg : HexColor.ASCII.bg);
			} else {
				comp.setForeground(isSelected ? HexColor.HEX_SELECTED.fg : HexColor.HEX.fg);
				comp.setBackground(isSelected ? HexColor.HEX_SELECTED.bg : HexColor.HEX.bg);
			}
		}
	}

	/** Renders the ASCII column, with the character of the selected byte highlighted */
	private class AsciiCellRenderer extends CustomCellRenderer {

		private static final long serialVersionUID = 1L;
		/** Index of the highlighted character, or -1 for none */
		private int highlight = -1;
		private Color highlightColor;

		@Override
		public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
			var comp = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
			highlight = -1;
			if (row == table.getSelectedRow() && table.getSelectedColumn() > 0) {
				highlight = asciiIndex;
				// The selected character itself, or the character of the selected byte
				highlightColor = table.getSelectedColumn() == column ? HexColor.HEX_SELECTED.bg : HexColor.PARTNER.bg;
			}
			return comp;
		}

		@Override
		protected void paintComponent(Graphics g) {
			var text = getText();
			if (highlight < 0 || text == null || highlight >= text.length()) {
				super.paintComponent(g);
				return;
			}
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
			var fm = g.getFontMetrics(getFont());
			int x = getInsets().left + fm.stringWidth(text.substring(0, highlight));
			g.setColor(highlightColor);
			g.fillRect(x, 0, fm.charWidth(text.charAt(highlight)), getHeight());
			// Paint the text without the background, which would hide the highlight
			ui.paint(g, this);
		}
	}

	private enum HexColor {
		ADDR_SELECTED(Color.BLACK, new Color(100, 100, 100)),
		ASCII_SELECTED(Color.BLACK, new Color(100, 100, 100)),
		HEX_SELECTED(Color.BLACK, new Color(232, 232, 232)),
		ADDR(Color.BLACK, new Color(200, 200, 200)),
		ASCII(Color.BLACK, new Color(200, 200, 200)),
		HEX(new Color(0, 0, 80), Color.WHITE),
		/** The byte or character which corresponds to the selection */
		PARTNER(Color.BLACK, new Color(255, 214, 102));

		public final Color fg;
		public final Color bg;

		private HexColor(Color fg, Color bg) {
			this.fg = fg;
			this.bg = bg;
		}
	}
}
