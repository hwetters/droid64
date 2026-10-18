package droid64.gui;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.io.File;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;

import droid64.d64.ADF;
import droid64.d64.AdfFile;
import droid64.d64.CbmException;
import droid64.d64.CbmFile;
import droid64.d64.FileType;

/*
 * Created on 26.06.2004
 *
 *   droiD64 - A graphical filemanager for D64 files
 *   Copyright (C) 2004 Wolfram Heyer
 *
 *   This program is free software; you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation; either version 2 of the License, or
 *   (at your option) any later version.
 *
 *   This program is distributed in the hope that it will be useful,
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *   GNU General Public License for more details.
 *
 *   You should have received a copy of the GNU General Public License
 *   along with this program; if not, write to the Free Software
 *   Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 *
 *   eMail: wolfvoz@users.sourceforge.net
 *   http://droid64.sourceforge.net
 */

/**
 * @author wolf
 */
public class RenameFilePanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final int CBM_NAME_LENGTH = 16;
	private static final int ID_LENGTH = 5;
	/** A Commodore file, with its name in the Commodore font and its file type */
	static final String CARD_CBM = "cbm";
	/** A new partition of a D81 image, with its disk ID and size */
	static final String CARD_PARTITION = "partition";
	/** A file or directory of an Amiga disk, with its protection bits */
	static final String CARD_AMIGA = "amiga";
	/** A file of the file system, and a directory, which have only a name */
	static final String CARD_NONE = "none";
	/** The protection bits, from bit 7 down, by the letters which AmigaDOS lists them with */
	private static final String[] PROTECTION_NAMES = { "Hold", "Script", "Pure", "Archived", "Readable", "Writable", "Executable", "Deletable" };

	private final JTextField oldNameTextField = new JTextField(16);
	private final JTextField newNameTextField = new JTextField(16);
	private final JTextField cbmNameTextField = new JTextField(16);
	private final JTextField partitionNameTextField = new JTextField(16);
	private final JTextField idField = new JTextField(ID_LENGTH);
	private final JTextField cbmIdTextField = new JTextField(ID_LENGTH);
	private final JComboBox<FileType> fileTypeBox = new JComboBox<>();
	private final LimitLengthDocument nameLengthDocument = new LimitLengthDocument();
	private final LimitLengthDocument idLengthDocument = new LimitLengthDocument();
	private final JLabel oldNameLabel = new JLabel("Old name:");
	private final JFormattedTextField sizeField = GuiHelper.getNumField(0, Integer.MAX_VALUE, 0, 4);
	private final JCheckBox[] protectionBoxes = new JCheckBox[PROTECTION_NAMES.length];
	/** The comment of an Amiga file or directory, of up to 79 characters */
	private final JTextField commentTextField = new JTextField(30);
	private final CardLayout cardLayout = new CardLayout();
	/** The cards, as large as the one which is shown */
	private final JPanel cards = new JPanel(cardLayout) {
		private static final long serialVersionUID = 1L;

		@Override
		public Dimension getPreferredSize() {
			for (var component : getComponents()) {
				if (component.isVisible()) {
					return component.getPreferredSize();
				}
			}
			return super.getPreferredSize();
		}
	};
	private String card = CARD_NONE;
	/** The longest name of an Amiga file or directory: 30, or 107 on a disk with long names */
	private int amigaNameLength = ADF.MAX_NAME_LENGTH;
	private final transient Component parentComponent;

	/**
	 * Constructor
	 * @param parentComponent parentComponent
	 * @throws CbmException in case of error
	 */
	public RenameFilePanel (Component parentComponent) throws CbmException {
		this.parentComponent = parentComponent;
		initGUI();
	}

	/**
	 * Show dialog for renaming this local file
	 * @param title title
	 * @param file file
	 * @return RenameResult or null if cancelled
	 */
	public RenameResult show (String title, File file) {
		return show(title, file.getName(), null, false, false);
	}

	/**
	 * Show dialog for renaming this file on an image. A file or directory of an Amiga disk also has its protection
	 * bits, and a Commodore file its file type.
	 * @param title title
	 * @param cbmFile cbmFile
	 * @return RenameResult or null if cancelled
	 */
	public RenameResult show (String title, CbmFile cbmFile) {
		if (prepare(cbmFile)) {
			return showDialog(title);
		}
		sizeField.setText(Integer.toString(cbmFile.getSizeInBlocks()));
		return show(title, cbmFile.getName(), cbmFile.getFileType(), true, false);
	}

	/**
	 * Fill in the dialog for an Amiga entry: its longer name, and its protection bits, when it has them.
	 * @return true for an Amiga entry
	 */
	boolean prepare(CbmFile cbmFile) {
		if (!(cbmFile instanceof AdfFile)) {
			return false;
		}
		var adfFile = (AdfFile) cbmFile;
		prepare(cbmFile.getName(), amigaNameLength, adfFile.getProtection() >= 0 ? CARD_AMIGA : CARD_NONE);
		setProtection(Math.max(0, adfFile.getProtection()));
		commentTextField.setText(adfFile.getComment() != null ? adfFile.getComment() : "");
		return true;
	}

	/**
	 * Show as dialog
	 * @param title title
	 * @param fileName file name
	 * @param fileType file type
	 * @param isCbmFile true if it is a CBM file
	 * @param createPartition true if it is a partition (CBM) file type
	 * @return a RenameResult or null if cancelled
	 */
	public RenameResult show(String title, String fileName, FileType fileType, boolean isCbmFile, boolean createPartition) {
		prepare(fileName, fileType, isCbmFile, createPartition);
		return showDialog(title);
	}

	/** Fill in the dialog, like {@link #show(String, String, FileType, boolean, boolean)} shows it. */
	void prepare(String fileName, FileType fileType, boolean isCbmFile, boolean createPartition) {
		String shown;
		if (createPartition) {
			shown = CARD_PARTITION;
		} else {
			shown = isCbmFile ? CARD_CBM : CARD_NONE;
		}
		prepare(fileName, isCbmFile ? CBM_NAME_LENGTH : Integer.MAX_VALUE, shown);
		fileTypeBox.setEnabled(isCbmFile && !createPartition && !FileType.CBM.equals(fileType));
		if (fileType != null) {
			fileTypeBox.setSelectedItem(fileType);
		}
	}

	private void prepare(String fileName, int nameLimit, String shown) {
		nameLengthDocument.setLimit(nameLimit);
		idLengthDocument.setLimit(ID_LENGTH);
		newNameTextField.setText(fileName);
		oldNameTextField.setText(fileName);
		oldNameLabel.setVisible(fileName != null);
		oldNameTextField.setVisible(fileName != null);
		card = shown;
		cardLayout.show(cards, card);
		cards.setVisible(!CARD_NONE.equals(card));
		newNameTextField.setRequestFocusEnabled(true);
	}

	/** @param length the longest name of a file or directory on the Amiga disk, see ADF#getMaxNameLength() */
	public void setAmigaNameLength(int length) {
		amigaNameLength = length;
	}

	/** @return the card which is shown */
	String getCard() {
		return card;
	}

	private RenameResult showDialog(String title) {
		if (JOptionPane.OK_OPTION == JOptionPane.showConfirmDialog(parentComponent, this, title, JOptionPane.OK_CANCEL_OPTION)) {
			return getResult();
		}
		return null;
	}

	/** Check the boxes of the protection bits: hold, script, pure and archive when set, the others when clear. */
	void setProtection(int protection) {
		for (int i = 0; i < protectionBoxes.length; i++) {
			int bit = protectionBoxes.length - 1 - i;
			boolean set = (protection & (1 << bit)) != 0;
			protectionBoxes[i].setSelected(bit >= 4 ? set : !set);
		}
	}

	/** @return the protection bits of the boxes, see {@link #setProtection(int)} */
	int getProtection() {
		int protection = 0;
		for (int i = 0; i < protectionBoxes.length; i++) {
			int bit = protectionBoxes.length - 1 - i;
			boolean checked = protectionBoxes[i].isSelected();
			if (bit >= 4 ? checked : !checked) {
				protection |= 1 << bit;
			}
		}
		return protection;
	}

	/** Check or clear the box of a protection bit, by its letter, like s for script. */
	void setProtectionBox(char letter, boolean checked) {
		protectionBoxes["hsparwed".indexOf(letter)].setSelected(checked);
	}

	RenameResult getResult() {
		var result = new RenameResult();
		result.setFileName(newNameTextField.getText());
		if (CARD_CBM.equals(card) && fileTypeBox.getSelectedIndex() != -1) {
			result.setFileType((FileType) fileTypeBox.getSelectedItem());
		} else if (CARD_PARTITION.equals(card)) {
			result.setFileType(FileType.CBM);
		}
		if (CARD_AMIGA.equals(card)) {
			result.setProtection(getProtection());
			result.setComment(ADF.getAmigaComment(commentTextField.getText()));
		}
		result.setPartitionSectorCount((int) sizeField.getValue());
		result.setDiskID(idField.getText());
		return result;
	}

	/** Set the comment, like the user types it */
	void setComment(String comment) {
		commentTextField.setText(comment);
	}

	/** Set the new name, like the user types it */
	void setNewName(String name) {
		newNameTextField.setText(name);
	}

	private static GridBagConstraints createConstraints() {
		var gbc = new GridBagConstraints();
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(2, 2, 2, 2);
		return gbc;
	}

	/** @return a field which shows the text of another one in the Commodore font */
	private static JTextField makePreview(JTextField preview, JTextField source) {
		preview.setEditable(false);
		preview.setFocusable(false);
		preview.setFont(Setting.CBM_FONT.getFont());
		preview.setBackground(Setting.DIR_BG.getColor());
		preview.setForeground(Setting.DIR_FG.getColor());
		preview.setBorder(BorderFactory.createCompoundBorder(preview.getBorder(), BorderFactory.createEmptyBorder(4, 4, 4, 4)));
		source.getDocument().addDocumentListener(new RenameDocumentListener(preview));
		return preview;
	}

	private void initGUI() {
		fileTypeBox.setToolTipText("Select a filetype here.");
		for (var ft : FileType.values()) {
			fileTypeBox.addItem(ft);
		}
		oldNameTextField.setEditable(false);
		newNameTextField.setEditable(true);
		newNameTextField.setToolTipText("Enter the new filename here.");
		newNameTextField.setDocument(nameLengthDocument);
		idField.setDocument(idLengthDocument);
		idField.setToolTipText("The disk ID of the partition");

		cards.add(createCbmCard(), CARD_CBM);
		cards.add(createPartitionCard(), CARD_PARTITION);
		cards.add(createAmigaCard(), CARD_AMIGA);
		cards.add(new JPanel(), CARD_NONE);

		setLayout(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, this, oldNameLabel);
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, this, oldNameTextField);
		GuiHelper.addToGridBag(0, 1, 0.0, 0.0, 1, gbc, this, new JLabel("New name:"));
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, this, newNameTextField);
		GuiHelper.addToGridBag(0, 2, 1.0, 0.0, 2, gbc, this, cards);
		GuiHelper.addToGridBag(0, 3, 1.0, 1.0, 2, gbc, this, new JPanel());

		addHierarchyListener(e -> GuiHelper.hierarchyListenerResizer(SwingUtilities.getWindowAncestor(this)));
	}

	private JPanel createCbmCard() {
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, makePreview(cbmNameTextField, newNameTextField));
		GuiHelper.addToGridBag(0, 1, 0.0, 0.0, 1, gbc, panel, new JLabel("File type:"));
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, panel, fileTypeBox);
		// The labels of the cards are as wide as the one above them
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, spacer());
		return panel;
	}

	private JPanel createPartitionCard() {
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, spacer());
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, makePreview(partitionNameTextField, newNameTextField));
		GuiHelper.addToGridBag(2, 0, 0.0, 0.0, 1, gbc, panel, makePreview(cbmIdTextField, idField));
		GuiHelper.addToGridBag(0, 1, 0.0, 0.0, 1, gbc, panel, new JLabel("Disk ID:"));
		GuiHelper.addToGridBag(1, 1, 0.0, 0.0, 1, gbc, panel, idField);
		GuiHelper.addToGridBag(0, 2, 0.0, 0.0, 1, gbc, panel, new JLabel("Size:"));
		GuiHelper.addToGridBag(1, 2, 0.0, 0.0, 1, gbc, panel, sizeField);
		return panel;
	}

	/** The protection bits, in two rows of four like AmigaDOS lists them: hspa and rwed */
	private JPanel createAmigaCard() {
		var boxes = new JPanel(new GridLayout(2, 4));
		boxes.setBorder(BorderFactory.createTitledBorder("Protection"));
		for (int i = 0; i < PROTECTION_NAMES.length; i++) {
			var letter = "hsparwed".charAt(i);
			protectionBoxes[i] = new JCheckBox(PROTECTION_NAMES[i] + " (" + letter + ")");
			protectionBoxes[i].setToolTipText(i < 4 ? "Set when the file is " + PROTECTION_NAMES[i].toLowerCase()
					: "Set when the file is " + PROTECTION_NAMES[i].toLowerCase() + ", which AmigaDOS stores as a cleared bit");
			boxes.add(protectionBoxes[i]);
		}
		commentTextField.setDocument(new LimitLengthDocument(ADF.MAX_COMMENT_LENGTH, ""));
		commentTextField.setToolTipText("The comment of the file or directory, up to " + ADF.MAX_COMMENT_LENGTH + " characters, like the Filenote command sets it");
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, new JLabel("Comment:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, commentTextField);
		GuiHelper.addToGridBag(0, 1, 1.0, 0.0, 2, gbc, panel, boxes);
		return panel;
	}

	/** @return an empty label as wide as the label New name:, so the fields of a card are under the name field */
	private static JLabel spacer() {
		var label = new JLabel();
		label.setPreferredSize(new JLabel("New name:").getPreferredSize());
		return label;
	}

	/**
	 * Shows the text of a field in another field.
	 */
	private static class RenameDocumentListener implements DocumentListener {
		private final JTextField field;

		public RenameDocumentListener(final JTextField field) {
			this.field = field;
		}

		@Override
		public void insertUpdate(DocumentEvent e) {
			updateField(e, field);
		}

		@Override
		public void removeUpdate(DocumentEvent e) {
			updateField(e, field);
		}

		@Override
		public void changedUpdate(DocumentEvent e) {
			updateField(e, field);
		}

		private void updateField(DocumentEvent e, JTextField field) {
			try {
				var originator = e.getDocument();
				field.setText(originator.getText(0, originator.getLength()));
			} catch (BadLocationException ignore) { /* ignore */ }
		}
	}
}
