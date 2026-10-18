package droid64.gui;

import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

import droid64.d64.ADF;
import droid64.d64.CbmException;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.HardDiskPartition;
import droid64.d64.Utility;

/*
 * Created on 25.06.2004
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
 * The dialog for a new disk image, and for renaming one. It shows what can be given for the selected type, each
 * on a card of its own: a name and ID for Commodore disks, a name for tapes, nothing for CP/M disks, a volume name and
 * a file system for Amiga disks, and a table of partitions for Amiga hard disks.
 * @author wolf
 */
public class RenameDiskImagePanel extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final int CBM_NAME_LENGTH = 16;
	private static final int CBM_ID_LENGTH = 5;
	private static final int TAPE_NAME_LENGTH = 24;
	static final String CARD_CBM = "cbm";
	private static final int FAT_LABEL_LENGTH = 11;
	static final String CARD_TAPE = "tape";
	static final String CARD_CPM = "cpm";
	static final String CARD_ADF = "adf";
	static final String CARD_FAT = "fat";
	static final String CARD_RDSK = "rdsk";
	/** The file systems of new Amiga disks, by their number in DOS0 to DOS7 */
	static final String[] FILE_SYSTEMS = { "DOS0 (OFS)", "DOS1 (FFS)", "DOS2 (OFS, international)", "DOS3 (FFS, international)",
			"DOS4 (OFS, directory cache)", "DOS5 (FFS, directory cache)", "DOS6 (OFS, long names)", "DOS7 (FFS, long names)" };
	private static final int FFS = 1;
	/** The rows of partitions which are shown, and at least shown when the dialog is made smaller */
	private static final int VISIBLE_ROWS = 6;
	private static final int MIN_VISIBLE_ROWS = 3;
	/** The lines of a message about the partitions */
	private static final int MESSAGE_ROWS = 2;
	/** The widest text of each column of the partitions, by which they are as wide as their font needs */
	private static final String[] PARTITION_SAMPLES = { "DH00", "2047", FILE_SYSTEMS[5], "MMMMMMMMMMMMMMMM" };
	private static final String[] PARTITION_COLUMNS = { "Drive", "Size (MB)", "File system", "Volume" };
	/** The types which can be created as CP/M disks with the CP/M check box */
	private static final EnumSet<DiskImageType> CPM_FORMATTABLE = EnumSet.of(DiskImageType.D64, DiskImageType.D71, DiskImageType.D81);

	private final MainPanel mainPanel;
	private final JComboBox<DiskImageType> diskTypeBox = new JComboBox<>();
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
	private String card = CARD_CBM;
	private final JCheckBox compressedBox = new JCheckBox("Compressed image", false);
	// Commodore disks
	private final JTextField nameTextField = createTextField(CBM_NAME_LENGTH, 16);
	private final JTextField idTextField = createTextField(CBM_ID_LENGTH, 5);
	private final JCheckBox cpmBox = new JCheckBox("CP/M formatted", false);
	// Tapes
	private final JTextField tapeNameTextField = createTextField(TAPE_NAME_LENGTH, 24);
	// Amiga disks
	// MS-DOS disks
	private final JTextField labelTextField = createTextField(FAT_LABEL_LENGTH, 24);
	private final JTextField volumeTextField = createTextField(ADF.MAX_NAME_LENGTH, 24);
	private final JComboBox<String> fileSystemBox = new JComboBox<>();
	// Amiga hard disks
	private final transient List<HardDiskPartition> partitions = new ArrayList<>();
	private final DefaultTableModel partitionModel = new DefaultTableModel(PARTITION_COLUMNS, 0) {
		private static final long serialVersionUID = 1L;

		@Override
		public boolean isCellEditable(int row, int column) {
			return false;
		}
	};
	private final JTable partitionTable = new JTable(partitionModel);
	private final JTextField driveTextField = createTextField(HardDiskPartition.MAX_DRIVE_NAME, 8);
	private final JSpinner sizeSpinner = new JSpinner(new SpinnerNumberModel(100, 1, HardDiskPartition.MAX_TOTAL_MB, 1));
	private final JComboBox<String> partitionFileSystemBox = new JComboBox<>(FILE_SYSTEMS);
	private final JTextField partitionVolumeTextField = createTextField(ADF.MAX_NAME_LENGTH, 16);
	private final JButton addButton = new JButton("Add");
	private final JButton changeButton = new JButton("Change");
	private final JButton removeButton = new JButton("Remove");
	private final JLabel totalLabel = new JLabel();
	/** A message about the last change of the partitions, wrapped to the width of the dialog */
	private final JTextArea partitionMessage = new JTextArea();
	private boolean isNewImage = true;

	public RenameDiskImagePanel(MainPanel mainPanel) {
		this.mainPanel = mainPanel;
		initGUI();
	}

	/**
	 * Get disk image details for a new image to be created
	 * @param title title
	 * @return RenameResult or null if cancelled
	 */
	public RenameResult showDialog(String title) {
		return showDialog(title, null);
	}

	/**
	 * Get disk image details for an existing image to be changed
	 * @param title title
	 * @param diskImage the image to be changed
	 * @return RenameResult or null if cancelled
	 */
	public RenameResult showDialog(String title, DiskImage diskImage) {
		prepare(diskImage);
		if (JOptionPane.OK_OPTION == JOptionPane.showConfirmDialog(mainPanel.getParent(), this, title,JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE, null)) {
			return getResult();
		}
		return null;
	}

	/**
	 * Fill in the dialog: for a new image, D64 and empty names, and one partition of a hard disk. For an existing
	 * image, its type, which can't be changed, and its name and ID.
	 * @param diskImage the image to be changed, or null for a new image
	 */
	void prepare(DiskImage diskImage) {
		isNewImage = diskImage == null;
		// A new image can only be of a type which can be created, an existing one shows its own type
		diskTypeBox.setModel(new DefaultComboBoxModel<>(DiskImageType.stream()
				.filter(dt -> !isNewImage || dt.isCreatable())
				.sorted(Comparator.comparing(dt -> dt.id)).toArray(DiskImageType[]::new)));
		diskTypeBox.setEnabled(isNewImage);
		compressedBox.setVisible(isNewImage);
		compressedBox.setSelected(!isNewImage && diskImage.isCompressed());
		if (isNewImage) {
			setNames(Utility.EMPTY, Utility.EMPTY);
			cpmBox.setSelected(false);
			fileSystemBox.setModel(new DefaultComboBoxModel<>(FILE_SYSTEMS));
			fileSystemBox.setEnabled(true);
			try {
				setPartitions(List.of(HardDiskPartition.of("DH0", 100, FFS, "Workbench")));
			} catch (CbmException e) {
				showPartitionMessage(e.getMessage());
			}
			setPartitionFields(nextDriveName(), 100, FFS, Utility.EMPTY);
			showPartitionMessage(null);
			diskTypeBox.setSelectedItem(DiskImageType.D64);
		} else {
			var diskId = diskImage.getBam().getDiskId();
			setNames(diskImage.getBam().getDiskName(), diskId);
			cpmBox.setSelected(diskImage.isCpmImage());
			// The file system of an Amiga disk can't be changed
			fileSystemBox.setModel(new DefaultComboBoxModel<>(new String[] { diskId }));
			fileSystemBox.setEnabled(false);
			diskTypeBox.setSelectedItem(diskImage.getDiskImageType());
		}
		showCard();
	}

	private void setNames(String name, String diskId) {
		nameTextField.setText(Utility.truncate(name, CBM_NAME_LENGTH));
		idTextField.setText(Utility.truncate(diskId, CBM_ID_LENGTH));
		tapeNameTextField.setText(Utility.truncate(name, TAPE_NAME_LENGTH));
		volumeTextField.setText(Utility.truncate(name, ADF.MAX_NAME_LENGTH));
		labelTextField.setText(Utility.truncate(name, FAT_LABEL_LENGTH));
	}

	/**
	 * @param type the image type, or null
	 * @return the card for it: the partitions of a new hard disk, the volume of an Amiga disk, the name of a tape,
	 * nothing for a new CP/M disk, and else the name and ID of a Commodore disk
	 */
	String getCard(DiskImageType type) {
		if (type == null) {
			return CARD_CBM;
		} else if (type.isAmiga()) {
			return isNewImage && type == DiskImageType.RDSK ? CARD_RDSK : CARD_ADF;
		} else if (type.isFat()) {
			return CARD_FAT;
		} else if (type == DiskImageType.T64) {
			return CARD_TAPE;
		} else if (isNewImage && type.isCpm()) {
			return CARD_CPM;
		}
		return CARD_CBM;
	}

	/** @return the card which is shown */
	String getCard() {
		return card;
	}

	/** Show the card of the selected type, and make the dialog fit it. */
	private void showCard() {
		var type = (DiskImageType) diskTypeBox.getSelectedItem();
		card = getCard(type);
		cardLayout.show(cards, card);
		cpmBox.setVisible(isNewImage && CPM_FORMATTABLE.contains(type));
		updateCpm();
		cards.revalidate();
		var window = SwingUtilities.getWindowAncestor(this);
		if (window != null) {
			window.pack();
		}
	}

	/** A disk formatted for CP/M has no name or ID */
	private void updateCpm() {
		boolean cpm = cpmBox.isVisible() && cpmBox.isSelected();
		nameTextField.setEnabled(!cpm);
		idTextField.setEnabled(!cpm);
	}

	/** @return what was given for the image, by the card which is shown */
	RenameResult getResult() {
		var result = new RenameResult();
		switch (card) {
		case CARD_TAPE:
			result.setDiskName(tapeNameTextField.getText());
			result.setDiskID(Utility.EMPTY);
			break;
		case CARD_FAT:
			result.setDiskName(labelTextField.getText());
			result.setDiskID(Utility.EMPTY);
			break;
		case CARD_CPM:
			result.setDiskName(Utility.EMPTY);
			result.setDiskID(Utility.EMPTY);
			break;
		case CARD_ADF:
			result.setDiskName(volumeTextField.getText());
			result.setDiskID(isNewImage ? "DOS" + Math.max(0, fileSystemBox.getSelectedIndex()) : (String) fileSystemBox.getSelectedItem());
			break;
		case CARD_RDSK:
			result.setPartitions(new ArrayList<>(partitions));
			result.setDiskName(partitions.isEmpty() ? Utility.EMPTY : partitions.get(0).getVolume());
			result.setDiskID(partitions.isEmpty() ? Utility.EMPTY : "DOS" + partitions.get(0).getDosType());
			break;
		default:
			result.setDiskName(nameTextField.getText());
			result.setDiskID(idTextField.getText());
			result.setCpmDisk(cpmBox.isVisible() && cpmBox.isSelected());
			break;
		}
		if (isNewImage) {
			result.setDiskType((DiskImageType) diskTypeBox.getSelectedItem());
			result.setCompressedDisk(compressedBox.isSelected());
		}
		return result;
	}

	/** Select the type of a new image, like the type box does. */
	void selectType(DiskImageType type) {
		diskTypeBox.setSelectedItem(type);
	}

	// Partitions

	/** @return the partitions of a new hard disk */
	List<HardDiskPartition> getPartitions() {
		return new ArrayList<>(partitions);
	}

	private void setPartitions(List<HardDiskPartition> list) {
		var copy = new ArrayList<>(list);
		partitions.clear();
		partitions.addAll(copy);
		partitionModel.setRowCount(0);
		for (var p : partitions) {
			partitionModel.addRow(new Object[] { p.getName(), p.getMegabytes(), FILE_SYSTEMS[p.getDosType()], p.getVolume() });
		}
		totalLabel.setText(String.format("Total: %d of %d MB", HardDiskPartition.getTotalMegabytes(partitions), HardDiskPartition.MAX_TOTAL_MB));
		updatePartitionButtons();
	}

	/** A selected partition can be changed, and removed when it isn't the only one, as a hard disk needs one */
	private void updatePartitionButtons() {
		int row = partitionTable.getSelectedRow();
		changeButton.setEnabled(row >= 0);
		removeButton.setEnabled(row >= 0 && partitions.size() > 1);
	}

	/** @return true when the selected partition can be removed */
	boolean canRemovePartition() {
		return removeButton.isEnabled();
	}

	/** Show the selected partition in the fields, to be changed */
	private void selectPartition() {
		int row = partitionTable.getSelectedRow();
		updatePartitionButtons();
		if (row >= 0 && row < partitions.size()) {
			var p = partitions.get(row);
			setPartitionFields(p.getName(), p.getMegabytes(), p.getDosType(), p.getVolume());
		}
	}

	void selectPartitionRow(int row) {
		if (row < 0) {
			partitionTable.clearSelection();
		} else {
			partitionTable.setRowSelectionInterval(row, row);
		}
	}

	void setPartitionFields(String drive, int megabytes, int dosType, String volume) {
		driveTextField.setText(drive);
		sizeSpinner.setValue(megabytes);
		partitionFileSystemBox.setSelectedIndex(dosType);
		partitionVolumeTextField.setText(volume);
	}

	/** @return the message about the last change of the partitions, or empty when it was done */
	String getPartitionMessage() {
		return partitionMessage.getText();
	}

	/** Add a partition from the fields, after the others. The fields are then for the next one. */
	void addPartition() {
		if (changePartitions(-1)) {
			partitionTable.clearSelection();
			driveTextField.setText(nextDriveName());
			partitionVolumeTextField.setText(Utility.EMPTY);
		}
	}

	/** Change the selected partition to the one of the fields. */
	void changePartition() {
		int row = partitionTable.getSelectedRow();
		if (row >= 0 && changePartitions(row)) {
			partitionTable.setRowSelectionInterval(row, row);
		}
	}

	/** Remove the selected partition, but not the last one. */
	void removePartition() {
		int row = partitionTable.getSelectedRow();
		if (row >= 0 && partitions.size() > 1) {
			var list = new ArrayList<>(partitions);
			list.remove(row);
			setPartitions(list);
			partitionTable.clearSelection();
			showPartitionMessage(null);
		}
	}

	/**
	 * @param row the partition to change, or -1 to add one
	 * @return true when it was changed, and else the message says why not
	 */
	private boolean changePartitions(int row) {
		try {
			sizeSpinner.commitEdit();
		} catch (ParseException e) {
			showPartitionMessage("The size is 1 to " + HardDiskPartition.MAX_TOTAL_MB + " MB.");
			return false;
		}
		try {
			var partition = HardDiskPartition.of(driveTextField.getText(), (Integer) sizeSpinner.getValue(),
					partitionFileSystemBox.getSelectedIndex(), partitionVolumeTextField.getText());
			var list = new ArrayList<>(partitions);
			if (row < 0) {
				list.add(partition);
			} else {
				list.set(row, partition);
			}
			HardDiskPartition.check(list);
			setPartitions(list);
			showPartitionMessage(null);
			return true;
		} catch (CbmException e) {
			showPartitionMessage(e.getMessage());
			return false;
		}
	}

	/** Show a message under the partitions, or no message for null. */
	private void showPartitionMessage(String message) {
		partitionMessage.setText(message == null ? Utility.EMPTY : message);
	}

	/** @return the first drive name DH0, DH1 and so on which no partition has */
	private String nextDriveName() {
		for (int n = 0;; n++) {
			var name = "DH" + n;
			if (partitions.stream().noneMatch(p -> p.getName().toUpperCase(Locale.ROOT).equals(name))) {
				return name;
			}
		}
	}

	// Layout

	private static JTextField createTextField(int limit, int columns) {
		var field = new JTextField(Utility.EMPTY, columns);
		field.setDocument(new LimitLengthDocument(limit, Utility.EMPTY));
		return field;
	}

	private void initGUI() {
		diskTypeBox.setToolTipText("Select a disktype.");
		diskTypeBox.setEditable(false);
		diskTypeBox.addActionListener(e -> showCard());
		compressedBox.setToolTipText("GZIP new image.");

		cards.add(createCbmCard(), CARD_CBM);
		cards.add(createTapeCard(), CARD_TAPE);
		cards.add(createFatCard(), CARD_FAT);
		cards.add(createCpmCard(), CARD_CPM);
		cards.add(createAdfCard(), CARD_ADF);
		cards.add(createHardDiskCard(), CARD_RDSK);

		setLayout(new GridBagLayout());
		var gbc = createConstraints();
		int row = 0;
		GuiHelper.addToGridBag(0, row, 0.0, 0.0, 1, gbc, this, new JLabel("Image Type:"));
		GuiHelper.addToGridBag(1, row, 1.0, 0.0, 1, gbc, this, diskTypeBox);
		row++;
		GuiHelper.addToGridBag(0, row, 1.0, 0.0, 2, gbc, this, cards);
		row++;
		GuiHelper.addToGridBag(0, row, 1.0, 0.0, 2, gbc, this, compressedBox);
		row++;
		GuiHelper.addToGridBag(0, row, 1.0, 1.0, 2, gbc, this, new JPanel());

		addHierarchyListener(e -> GuiHelper.hierarchyListenerResizer(SwingUtilities.getWindowAncestor(this)));
	}

	private static GridBagConstraints createConstraints() {
		var gbc = new GridBagConstraints();
		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(2, 2, 2, 2);
		return gbc;
	}

	/** @return a field which shows the text of another one in the Commodore font */
	private static JTextField createPreview(JTextField source, int columns) {
		var preview = new JTextField(Utility.EMPTY, columns);
		preview.setBackground(Setting.DIR_BG.getColor());
		preview.setForeground(Setting.DIR_FG.getColor());
		preview.setEditable(false);
		preview.setFocusable(false);
		preview.setFont(Setting.CBM_FONT.getFont());
		preview.setBorder(BorderFactory.createCompoundBorder(preview.getBorder(), BorderFactory.createEmptyBorder(4, 4, 4, 4)));
		source.getDocument().addDocumentListener(new MyDocumentListener(preview));
		return preview;
	}

	private JPanel createCbmCard() {
		nameTextField.setToolTipText("The label of your image (max 16 characters)");
		idTextField.setToolTipText("The disk ID (max 5 characters)");
		cpmBox.setToolTipText("Format for CP/M.");
		cpmBox.addActionListener(e -> updateCpm());
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, new JLabel("Disk Name:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, nameTextField);
		GuiHelper.addToGridBag(2, 0, 0.0, 0.0, 1, gbc, panel, idTextField);
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, panel, createPreview(nameTextField, 16));
		GuiHelper.addToGridBag(2, 1, 0.0, 0.0, 1, gbc, panel, createPreview(idTextField, 5));
		GuiHelper.addToGridBag(1, 2, 1.0, 0.0, 2, gbc, panel, cpmBox);
		return panel;
	}

	private JPanel createFatCard() {
		labelTextField.setToolTipText("The label of the disk (max 11 characters)");
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, new JLabel("Volume Label:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, labelTextField);
		return panel;
	}

	private JPanel createTapeCard() {
		tapeNameTextField.setToolTipText("The name of the tape (max 24 characters)");
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, new JLabel("Tape Name:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, tapeNameTextField);
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, panel, createPreview(tapeNameTextField, 24));
		return panel;
	}

	private static JPanel createCpmCard() {
		var panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
		panel.add(new JLabel("A CP/M disk has no name or ID."));
		return panel;
	}

	private JPanel createAdfCard() {
		volumeTextField.setToolTipText("The name of the volume (max 30 characters)");
		fileSystemBox.setToolTipText("The file system. FFS needs Kickstart 2.0 or a disk with it, international mode Kickstart 2.0, and long names AmigaOS 3.2.");
		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, 1, gbc, panel, new JLabel("Volume Name:"));
		GuiHelper.addToGridBag(1, 0, 1.0, 0.0, 1, gbc, panel, volumeTextField);
		GuiHelper.addToGridBag(0, 1, 0.0, 0.0, 1, gbc, panel, new JLabel("File System:"));
		GuiHelper.addToGridBag(1, 1, 1.0, 0.0, 1, gbc, panel, fileSystemBox);
		return panel;
	}

	private JPanel createHardDiskCard() {
		partitionTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		partitionTable.getTableHeader().setReorderingAllowed(false);
		partitionTable.getSelectionModel().addListSelectionListener(e -> {
			if (!e.getValueIsAdjusting()) {
				selectPartition();
			}
		});
		var right = new DefaultTableCellRenderer();
		right.setHorizontalAlignment(SwingConstants.RIGHT);
		partitionTable.getColumnModel().getColumn(1).setCellRenderer(right);
		var scrollPane = new JScrollPane(partitionTable);
		sizePartitionTable(scrollPane);
		driveTextField.setToolTipText("The drive name, like DH0");
		sizeSpinner.setToolTipText("The size in MB, at most " + HardDiskPartition.MAX_TOTAL_MB + " MB for all partitions");
		partitionFileSystemBox.setToolTipText("The file system. FFS needs Kickstart 2.0 or a disk with it, and long names AmigaOS 3.2.");
		partitionVolumeTextField.setToolTipText("The name of the volume, or empty to name it like the drive");
		addButton.setToolTipText("Add a partition, after the others");
		changeButton.setToolTipText("Change the selected partition");
		removeButton.setToolTipText("Remove the selected partition");
		addButton.addActionListener(e -> addPartition());
		changeButton.addActionListener(e -> changePartition());
		removeButton.addActionListener(e -> removePartition());
		changeButton.setEnabled(false);
		removeButton.setEnabled(false);
		partitionMessage.setEditable(false);
		partitionMessage.setFocusable(false);
		partitionMessage.setOpaque(false);
		partitionMessage.setLineWrap(true);
		partitionMessage.setWrapStyleWord(true);
		partitionMessage.setBorder(BorderFactory.createEmptyBorder());
		partitionMessage.setForeground(Color.RED);
		partitionMessage.setFont(new JLabel().getFont().deriveFont(Font.PLAIN));
		// Room for two lines, which a message is wrapped to, so it doesn't change the size of the dialog. With one
		// column it takes the width of the table, and not the width of its text.
		partitionMessage.setRows(MESSAGE_ROWS);
		partitionMessage.setColumns(1);

		var buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
		buttons.add(addButton);
		buttons.add(changeButton);
		buttons.add(removeButton);
		buttons.add(totalLabel);

		var panel = new JPanel(new GridBagLayout());
		var gbc = createConstraints();
		int row = 0;
		gbc.fill = GridBagConstraints.BOTH;
		GuiHelper.addToGridBag(0, row, 1.0, 1.0, 4, gbc, panel, scrollPane);
		gbc.fill = GridBagConstraints.HORIZONTAL;
		row++;
		addField(panel, gbc, 0, row, "Drive:", driveTextField);
		addField(panel, gbc, 2, row, "Size (MB):", sizeSpinner);
		row++;
		addField(panel, gbc, 0, row, "File System:", partitionFileSystemBox);
		addField(panel, gbc, 2, row, "Volume:", partitionVolumeTextField);
		row++;
		GuiHelper.addToGridBag(0, row, 1.0, 0.0, 4, gbc, panel, buttons);
		row++;
		GuiHelper.addToGridBag(0, row, 1.0, 0.0, 4, gbc, panel, partitionMessage);
		return panel;
	}

	/**
	 * Make the columns of the partitions as wide as their headers and texts need in their fonts, and the rows as high
	 * as their font, which can be set in the settings. The table shows a few rows, and still some of them when the
	 * dialog is made smaller.
	 */
	private void sizePartitionTable(JScrollPane scrollPane) {
		var metrics = partitionTable.getFontMetrics(partitionTable.getFont());
		var header = partitionTable.getTableHeader();
		var headerMetrics = header.getFontMetrics(header.getFont());
		int padding = metrics.stringWidth("  ");
		int width = 0;
		for (int i = 0; i < PARTITION_COLUMNS.length; i++) {
			int column = Math.max(metrics.stringWidth(PARTITION_SAMPLES[i]), headerMetrics.stringWidth(PARTITION_COLUMNS[i])) + padding;
			partitionTable.getColumnModel().getColumn(i).setPreferredWidth(column);
			width += column;
		}
		int rowHeight = Math.max(partitionTable.getRowHeight(), metrics.getHeight() + partitionTable.getRowMargin());
		partitionTable.setRowHeight(rowHeight);
		partitionTable.setPreferredScrollableViewportSize(new Dimension(width, VISIBLE_ROWS * rowHeight));
		int headerHeight = headerMetrics.getHeight() + partitionTable.getRowMargin();
		scrollPane.setMinimumSize(new Dimension(width / 2, headerHeight + MIN_VISIBLE_ROWS * rowHeight));
	}

	private static void addField(JPanel panel, GridBagConstraints gbc, int x, int y, String label, JComponent field) {
		var name = new JLabel(label);
		// A gap of two spaces of its font before the second field of a row
		int gap = x > 0 ? name.getFontMetrics(name.getFont()).stringWidth("  ") : 0;
		name.setBorder(BorderFactory.createEmptyBorder(0, gap, 0, 0));
		name.setLabelFor(field);
		GuiHelper.addToGridBag(x, y, 0.0, 0.0, 1, gbc, panel, name);
		GuiHelper.addToGridBag(x + 1, y, 1.0, 0.0, 1, gbc, panel, field);
	}

	private static class MyDocumentListener implements DocumentListener {

		private final JTextComponent receiver;

		public MyDocumentListener(JTextComponent receiver) {
			this.receiver = receiver;
		}

		@Override
		public void insertUpdate(DocumentEvent e) {
			updateField(e);
		}

		@Override
		public void removeUpdate(DocumentEvent e) {
			updateField(e);
		}

		@Override
		public void changedUpdate(DocumentEvent e) {
			updateField(e);
		}

		private void updateField(DocumentEvent e) {
			try {
				String text = e.getDocument().getText(0, e.getDocument().getLength());
				receiver.setText(text);
			} catch (BadLocationException ignore) { /* ignored */ }
		}
	}
}
