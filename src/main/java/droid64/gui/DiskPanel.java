package droid64.gui;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.event.TableModelEvent;
import javax.swing.event.TableModelListener;
import javax.swing.plaf.metal.MetalIconFactory;
import javax.swing.table.TableModel;

import droid64.DroiD64;
import droid64.d64.ADF;
import droid64.d64.AdfFile;
import droid64.d64.Archive;
import droid64.d64.ArchiveListing;
import droid64.d64.BasicParser;
import droid64.d64.CbmException;
import droid64.d64.CbmFile;
import droid64.d64.CpmFile;
import droid64.d64.DirEntry;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FAT12;
import droid64.d64.FileType;
import droid64.d64.FtpListing;
import droid64.d64.HardDiskPartition;
import droid64.d64.ImageOrigin;
import droid64.d64.Utility;
import droid64.d64.ValidationError;
import droid64.db.DaoFactory;
import droid64.db.DatabaseException;

/**<pre style='font-family:sans-serif;'>
 * Created on 23.06.2004<br>
 *
 *   droiD64 - A graphical filemanager for D64 files<br>
 *   Copyright (C) 2004 Wolfram Heyer<br>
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
 *   eMail: wolfvoz@users.sourceforge.net <br>
 *   http://droid64.sourceforge.net
 *
 * @author wolf
 * @author henrik
 * </pre>
 */
public class DiskPanel extends JPanel implements TableModelListener {


	private static final long serialVersionUID = 1L;

	private static final String PARENT_DIR = "..";
	private static final String LOAD_ERROR_TITLE = "Load error";
	private static final String LOAD_ERROR_MESSAGE = "Failed to load disk image.";
	private static final String CONSOLE_ERROR = "\nError: ";
	
	private DiskPanel otherDiskPanel;
	private final EntryTableModel tableModel = new EntryTableModel();
	private final JTable table = new JTable(tableModel);
	private final MainPanel mainPanel;

	/** Disk label from loaded disk image */
	private final JLabel diskLabel = new JLabel(Utility.getMessage(Resources.DROID64_NODISK));
	/** Name (path) of current directory or loaded image */
	private final JComboBox<String> diskName = new JComboBox<>();
	private final JPanel diskLabelPane = new JPanel();
	private int rowHeight = 12;
	/** True when this is the active disk panel */
	private boolean active = false;
	/** This is the row of the last opened file in the file list */
	private Integer openedRow = null;
	private final transient ConsoleStream consoleStream;

	/**
	 * Should be migrated to DirEntries instead of strings.
	 * The list is not necessarily a valid navigated path of child/parent folder as the user can enter or drop any 
	 * file/dir into the history.
	 * Entries needs to be check/handle that the target they refer to still exists when trying open it.
	 */
	private final List<String> diskNameHistory = new ArrayList<>();
	/** The last FTP URL opened from the path field, and when that was done, to open it once for the two events Enter sends. */
	private String lastFtpUrl;
	private long lastFtpDone;
	private static final long FTP_REPEAT_MS = 1000;

	/** The currently loaded DirEntry whose contents is being listed. */
	private DirEntry currentDirEntry = null;
	/** The disk image of the currently loaded disk image, or null if no loaded image. */
	private DiskImage diskImage = null;
	/** The file which was opened as a type picked by the user, and the type, which it is read as when reloaded */
	private File openedAsFile = null;
	private DiskImageType openedAsType = null;
	
	/** True when a disk image is shown, from the file system, an archive, an FTP server or another disk image. */
	private boolean imageLoaded = false;
	/** True when a folder in an archive or on an FTP server is shown, or a disk image opened from one, see archiveListing. */
	private boolean archiveLoaded = false;
	/** Starts the message about a file which could not be written to drag it */
	private static final String NOT_DRAGGED = "Not dragged: ";
	private static final String SKIPPED = "Skipped ";
	private static final String ERROR = "Error: ";
	private static final String COPY_CANCELLED = "Copy cancelled.";
	/** Where a file is overwritten, in the overwrite question */
	private static final String THE_IMAGE = "the image";
	/** Set while the path is shown, which isn't the user picking one */
	private boolean settingDiskName = false;
	/** The archive folder being shown, or the one a disk image was opened from. Null when not in an archive. */
	private transient ArchiveListing archiveListing = null;
	/**
	 * What is shown on the file system: the folder listed, or the disk image or archive opened from it.
	 * For a folder on an FTP server, the folder or image it was opened from.
	 */
	private File currentImagePath = null;
	/** The folder the panel starts in, from the settings. File dialogs, like the one of Load Disk, start there. */
	private File directory = new File(".");

	/**
	 * Constructor
	 * @param mainPanel
	 * @param consoleStream
	 */
	public DiskPanel(final MainPanel mainPanel, ConsoleStream consoleStream)  {
		this.mainPanel = mainPanel;
		this.consoleStream = consoleStream;

		tableModel.setMode(EntryTableModel.MODE_LOCAL);
		rowHeight = Setting.FONT_SIZE.getInteger() + 2;

		var dirPanel = drawDirPanel();
		setTableColors();
		setLayout(new BorderLayout());
		add(dirPanel, BorderLayout.CENTER);
		setBorder(BorderFactory.createRaisedBevelBorder());
		setupDragDrop(this);
	}

	public void setActive(boolean active) {
		if (active) {
			setBackground(Setting.BORDER_ACTIVE.getColor());
			this.active = true;
			this.table.grabFocus();
			this.table.requestFocus();
			if (otherDiskPanel != null) {
				otherDiskPanel.active = false;
				otherDiskPanel.setBackground(Setting.BORDER_INACTIVE.getColor());
			}
			mainPanel.setButtonState();
		} else {
			setBackground(Setting.BORDER_INACTIVE.getColor());
			this.active = false;
			if (otherDiskPanel != null) {
				otherDiskPanel.active = true;
				otherDiskPanel.setBackground(Setting.BORDER_ACTIVE.getColor());
				otherDiskPanel.table.grabFocus();
				otherDiskPanel.table.requestFocus();
			}
		}
		setTableColors();
		otherDiskPanel.setTableColors();
	}

	public boolean isActive() {
		return this.active;
	}

	private void setupDragDrop(final DiskPanel diskPanel) {
		var handler = new MyTransferHandler();
		setDropTarget(handler.getDropTarget(diskPanel));
		table.setTransferHandler(handler);
		table.setDragEnabled(true);
	}

	/** The menu of the file table: viewing, copying and renaming files, and the plugins. */
	private JPopupMenu createPopupMenu() {
		var popMenu = new JPopupMenu();
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_MD5, '5', event -> calcMd5Checksum());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_COMPARE, 'o', event -> compareSelected());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_VIEWBASIC, 'b', event -> basicViewFile());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_VIEWHEX, 'h', event -> hexViewFile());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_VIEWIMAGE, 'i', event -> imageViewFile());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_VIEWTEXT, 't', event -> showFile());
		var openAsMenu = createOpenAsMenu();
		popMenu.add(openAsMenu);
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_COPYFILE, 'c', event -> copyFile());
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_RENAMEFILE, 'r', event -> renameFile());

		var pluginMenu = new JMenu("Plugins");
		pluginMenu.setMnemonic('p');
		for ( ExternalProgram ep : Setting.getExternalPrograms()) {
			if (ep != null) {
				GuiHelper.addMenuItem(pluginMenu, ep.getLabel(), null, event ->	doExternalProgram(ep));
			}
		}
		popMenu.add(pluginMenu);
		GuiHelper.addMenuItem(popMenu, Resources.DROID64_MENU_DISK_RELOAD, 'r', event -> reloadDiskImage(true));
		popMenu.addPopupMenuListener(new PopupMenuListener() {
			@Override
			public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
				updateMenuItems(popMenu.getComponents());
				openAsMenu.setEnabled(getOpenAsRow() >= 0);
			}

			@Override
			public void popupMenuWillBecomeInvisible(PopupMenuEvent e) { /* Not used */ }

			@Override
			public void popupMenuCanceled(PopupMenuEvent e) { /* Not used */ }
		});
		return popMenu;
	}

	/**
	 * The menu to open the first selected file as a disk image of a type, whatever its name, like the WHDLoad
	 * disks Disk.1 and Disk.2, whose extensions are not those of any image.
	 */
	private JMenu createOpenAsMenu() {
		var menu = new JMenu(Utility.getMessage(Resources.DROID64_MENU_DISK_OPENAS));
		menu.setMnemonic('a');
		for (var type : DiskImageType.getOpenAsTypes()) {
			var item = new JMenuItem(type.getOpenAsName());
			item.addActionListener(event -> openSelectedAs(type));
			menu.add(item);
		}
		return menu;
	}

	/**
	 * @return the first selected row, when it is a file in a folder or archive which can be opened as a disk
	 * image, or -1
	 */
	protected int getOpenAsRow() {
		int row = table.getSelectedRow();
		if (row < 0 || imageLoaded || PARENT_DIR.equals(table.getValueAt(row, EntryTableModel.NAME_COLUMN))) {
			return -1;
		} else if (archiveLoaded) {
			var entry = tableModel.getDirEntry(row);
			return entry != null && !ArchiveListing.isFolder(entry) ? row : -1;
		}
		return new File(getLocalFilename(row)).isFile() ? row : -1;
	}

	/** Open the first selected file as a disk image of a type. */
	private void openSelectedAs(DiskImageType type) {
		int row = getOpenAsRow();
		if (row < 0) {
			return;
		}
		if (archiveLoaded) {
			var entry = tableModel.getDirEntry(row);
			try {
				openArchiveEntry(entry, type);
			} catch (Exception | OutOfMemoryError e) {	//NOSONAR
				showOpenAsError(e);
			}
		} else {
			openDiskImageAs(new File(getLocalFilename(row)), type);
			if (imageLoaded) {
				openedRow = Integer.valueOf(row);
			}
		}
		mainPanel.setButtonState();
	}

	/**
	 * Open a disk image file as a type, whatever its name. When it is not an image of the type, it is not opened,
	 * and the folder stays shown.
	 * @param file the file
	 * @param type the type to open it as
	 */
	public void openDiskImageAs(File file, DiskImageType type) {
		mainPanel.appendConsole("openDiskImageAs: " + type + ' ' + file);
		DiskImage image;
		try {
			image = DiskImage.getDiskImageAs(type, file, consoleStream);
		} catch (Exception | OutOfMemoryError e) {	//NOSONAR
			showOpenAsError(e);
			return;
		}
		diskImage = image;
		openedAsFile = file;
		openedAsType = type;
		imageLoaded = true;
		archiveListing = null;
		reloadDiskImage(true);
	}

	/** A file which is not an image of the type it was opened as gets its message, other errors their stack trace. */
	private void showOpenAsError(Throwable e) {
		mainPanel.appendConsole(CONSOLE_ERROR + e.getMessage());
		if (e instanceof CbmException) {
			GuiHelper.showErrorMessage(mainPanel.getParent(), LOAD_ERROR_TITLE, "%s", e.getMessage());
		} else {
			GuiHelper.showException(mainPanel.getParent(), LOAD_ERROR_TITLE, e, LOAD_ERROR_MESSAGE);
		}
	}

	/** @return the type the image file was opened as, or null when it was opened by its name */
	private DiskImageType getOpenedAsType(File file) {
		return openedAsType != null && file != null && file.equals(openedAsFile) ? openedAsType : null;
	}

	/** A path or an FTP URL entered in the path field, or picked from its history. */
	private void diskNameEntered() {
		var text = (String) diskName.getSelectedItem();
		if (FtpListing.isFtpUrl(text)) {
			// Enter in the field, or picked from the history. Enter sends two events, as the edited text is also
			// selected, and the second comes right after the first is handled, also when it showed an error.
			var url = text.trim();
			boolean repeated = url.equals(lastFtpUrl) && System.currentTimeMillis() - lastFtpDone < FTP_REPEAT_MS;
			if (!repeated && (archiveListing == null || !url.equals(archiveListing.getTitle()) || imageLoaded)) {
				openFtpUrl(url);
				lastFtpUrl = url;
				lastFtpDone = System.currentTimeMillis();
			}
			return;
		}
		var selected = new File(text);
		if (selected.isDirectory()) {
			setDiskName(selected.getName());
			loadLocalDirectory(selected, null);
		}
		if (!active) {
			setActive(true);
		}
	}

	private JPanel drawDirPanel() {
		final var columnModel = tableModel.getTableColumnModel();
		tableModel.addTableModelListener(this);

		table.setColumnModel(columnModel);
		table.setDefaultRenderer(Object.class, new ListTableCellRenderer(tableModel));
		table.setGridColor(Setting.DIR_BG.getColor());
		table.setRowHeight(rowHeight);
		table.setBackground(Setting.DIR_BG.getColor());
		table.setForeground(Setting.DIR_FG.getColor());
		table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
		// Enter opens the selected row. The table would move the selection down first, and from the last row to the first.
		var enter = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0);
		table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(enter, "none");
		table.getInputMap(JComponent.WHEN_FOCUSED).put(enter, "none");
		table.addKeyListener(new KeyListener() {
			@Override
			public void keyTyped(KeyEvent ev) { /* Not used */ }

			@Override
			public void keyPressed(KeyEvent ev) { /* Not used */ }

			@Override
			public void keyReleased(KeyEvent ev) {
				processFileTableKeyEvent(ev.getKeyCode());
			}
		});
		table.addMouseListener(new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent me) {
				setActive(true);
				int row = table.rowAtPoint(me.getPoint());
				if (me.getClickCount() == 2 && row >= 0) {
					doubleClickedRow(row);
				}
			}
		});

		MouseAdapter mousePressedToActivate = new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent me) {
				setActive(true);
			}
		};

		var popMenu = createPopupMenu();
		table.setComponentPopupMenu(popMenu);

		diskLabel.setBackground(Setting.DIR_BG.getColor());
		diskLabel.setForeground(Setting.DIR_FG.getColor());
		diskLabel.addMouseListener(mousePressedToActivate);

		diskLabelPane.setBackground(Setting.DIR_BG.getColor());
		diskLabelPane.setForeground(Setting.DIR_FG.getColor());
		diskLabelPane.add(diskLabel);
		diskLabelPane.addMouseListener(mousePressedToActivate);

		diskNameHistory.forEach(diskName::addItem);

		diskName.setFont(Setting.SYS_FONT.getFont());
		diskName.setEditable(true);
		diskName.addMouseListener(mousePressedToActivate);
		diskName.addKeyListener(createDiskNameKeyListener());
		diskName.addActionListener(ev -> diskNameEntered());
		diskName.addItemListener(ae -> {
			// Only a path which the user picks makes the panel active, not one shown after a copy to it
			if (!active && !settingDiskName) {
				setActive(true);
			}
		});
		final var backButton = new JButton(MetalIconFactory.getFileChooserUpFolderIcon());
		backButton.addActionListener(ae -> {
			unloadDisk();
			setActive(true);
		});

		var bbMargin = backButton.getInsets();
		bbMargin.left = 1;
		bbMargin.right = 1;
		backButton.setMargin(bbMargin);

		var diskNamePanel = new JPanel(new BorderLayout());
		diskNamePanel.add(diskName, BorderLayout.CENTER);
		diskNamePanel.add(backButton, BorderLayout.EAST);

		var scrollPane = new JScrollPane(table);
		scrollPane.addMouseListener(mousePressedToActivate);
		scrollPane.setComponentPopupMenu(popMenu);

		var dirPanel = new JPanel(new BorderLayout());
		dirPanel.add(diskLabelPane, BorderLayout.NORTH);
		dirPanel.add(scrollPane, BorderLayout.CENTER);
		dirPanel.add(diskNamePanel, BorderLayout.SOUTH);
		dirPanel.setPreferredSize(new Dimension(50, 300));
		return dirPanel;
	}

	private void processFileTableKeyEvent(int keyCode) {
		int row = table.getSelectedRow();
		if (keyCode == KeyEvent.VK_TAB) {
			setActive(!isActive());
		} else if (keyCode == KeyEvent.VK_LEFT) {
			goUp();
		} else if (keyCode == KeyEvent.VK_HOME) {
			showRow(0);
		} else if (keyCode == KeyEvent.VK_END) {
			showRow(table.getRowCount() - 1);
		} else if (keyCode == KeyEvent.VK_DELETE || keyCode == KeyEvent.VK_BACK_SPACE) {
			table.clearSelection();
			table.invalidate();
			table.repaint();
		} else if (row >= 0) {
			openRowByKey(keyCode, row);
		}
	}

	/** Back to the folder, archive or image above. */
	private void goUp() {
		if (imageLoaded) {
			unloadDisk();
		} else if (archiveLoaded && archiveListing != null) {
			archiveUp();
		} else if (currentImagePath != null && currentImagePath.getParentFile() != null) {
			// A folder on the file system: its listing has no row for the parent
			var from = currentImagePath;
			loadLocalDirectory(from.getParentFile(), null);
			selectRow(from.getName());
		}
	}

	/** Select a row, and scroll to it. */
	private void showRow(int row) {
		table.getSelectionModel().setSelectionInterval(row, row);
		table.scrollRectToVisible(table.getCellRect(row, 0, true));
	}

	/** Enter, and the right arrow key except on the row of the parent folder, open the selected row. */
	private void openRowByKey(int keyCode, int row) {
		boolean onParent = row == 0 && PARENT_DIR.equals(table.getValueAt(0, EntryTableModel.NAME_COLUMN));
		if (keyCode == KeyEvent.VK_ENTER || (keyCode == KeyEvent.VK_RIGHT && !onParent)) {
			doubleClickedRow(row);
		}
	}

	private KeyListener createDiskNameKeyListener() {
		return new KeyListener() {
			@Override
			public void keyTyped(KeyEvent ev) { /* Not used */ }
			@Override
			public void keyPressed(KeyEvent ev) {
				if (!active) {
					setActive(true);
				}
			}
			@Override
			public void keyReleased(KeyEvent ev) {
				if (ev.getKeyCode() == KeyEvent.VK_ENTER) {
					String selected = (String) diskName.getSelectedItem();
					var dir = new File(selected);
					if (dir.isDirectory()) {
						setDiskName(selected);
						loadLocalDirectory(dir, null);
					}
				}
			}
		};
	}

	protected String getCurrentPath() {
		return (String) diskName.getSelectedItem();
	}

	private void setDiskName(String name) {
		if (name == null) {
			return;
		}
		settingDiskName = true;
		try {
			showDiskName(name);
		} finally {
			settingDiskName = false;
		}
	}

	/** Show the path, without the listeners which handle a path which the user enters or picks. */
	private void showDiskName(String name) {
		var listeners = diskName.getActionListeners();
		for (final var listener : listeners) {
			diskName.removeActionListener(listener);
		}

		if (!new File(name).isDirectory() && !FtpListing.isFtpUrl(name)) {
			if (diskName.getItemCount() > 0) {
				diskName.setSelectedIndex(0);
				diskName.setSelectedItem(name);
			}
			for (final var listener : listeners) {
				diskName.addActionListener(listener);
			}
			return;
		}
		if (!diskNameHistory.contains(name)) {
			diskNameHistory.add(name);
			diskName.addItem(name);
		}
		for (int i=0; i<diskName.getItemCount(); i++) {
			if (name.equals(diskName.getItemAt(i))) {
				diskName.setSelectedIndex(i);
				break;
			}
		}
		for (final var listener : listeners) {
			diskName.addActionListener(listener);
		}
	}

	private String getLocalFilename(int row) {
		return this.currentImagePath + File.separator + table.getValueAt(row, EntryTableModel.NAME_COLUMN);
	}

	protected void doubleClickedRow(int row) {
		if (row < 0) {
			return;
		}
		try {
			openedRow = null;
			if (imageLoaded) {
				doubleClickedImageFileEntry(diskImage.getCbmFile(row), row);
			} else if (archiveLoaded) {
				doubleClickedArchiveEntry(row);
			} else {
				if (PARENT_DIR.equals(table.getValueAt(row, EntryTableModel.NAME_COLUMN))) {
					doubleClickedLocalfile(currentImagePath.getParentFile(), row);
				} else {
					doubleClickedLocalfile(new File(getLocalFilename(row)), row);
				}
			}
		} catch (Exception e) {	//NOSONAR
			if (isCancelled(e)) {
				mainPanel.appendConsole(e.getMessage());
			} else {
				mainPanel.appendConsole("DiskPanel: " + e.getClass().getName() + ": " + e.getMessage());
			}
		}
		mainPanel.setButtonState();
	}

	/**
	 * @return true when the exception is from work on an FTP server which the user cancelled
	 */
	private static boolean isCancelled(Throwable e) {
		return e instanceof FtpListing.CancelledException || (e != null && e.getCause() instanceof FtpListing.CancelledException);
	}

	private void doubleClickedImageFileEntry(CbmFile file, int row) throws CbmException {
		if (file != null && file.getFileType() == FileType.CBM) {
			// Open partition
			clearDirTable();
			diskImage.readPartition(file.getTrack(), file.getSector(), file.getSizeInBlocks());
			showDirectory();

			setDiskName(getImageLocationTitle());
		} else if (file instanceof AdfFile && file.getFileType() == FileType.DIR) {
			showAdfDirectory((AdfFile) file, null);
		} else if (file != null && getArchiveType(file.getName()) != null) {
			openArchiveFromImage(file, row, getArchiveType(file.getName()));
		} else if (file != null){
			hexViewFile(row);
		}
	}

	/**
	 * Open an archive file within the loaded disk image.
	 * The image is kept, so leaving the archive returns to where in the image it was opened.
	 * @param file the archive file in the image
	 * @param row the row of the file
	 * @param type the archive type
	 * @throws CbmException when the archive could not be read
	 */
	private void openArchiveFromImage(CbmFile file, int row, Archive.Type type) throws CbmException {
		var data = diskImage.getFileData(row);
		var archive = new DirEntry(file.getName(), 1, getArchiveDirEntryType(type), null);
		archive.setArchiveData(data);
		var password = readArchiveEntries(archive, type, data, null);
		var origin = new ImageOrigin(diskImage, diskImage.getCurrentPartition(), archiveListing, getImageLocationTitle());
		diskImage = null;
		showArchiveListing(ArchiveListing.openFromImage(origin, archive, type, password), null);
	}

	/**
	 * Return to the disk image an archive was opened from.
	 * @param origin the image, and where in it the archive was opened
	 * @param select name of the entry to select
	 */
	private void returnToImage(ImageOrigin origin, String select) {
		// The image was not changed while the archive was open, so its directory is still read
		archiveListing = origin.imageListing;
		diskImage = origin.image;
		imageLoaded = true;
		clearDirTable();
		showDirectory();
		setDiskName(origin.title);
		selectRow(select);
	}

	/**
	 * @return the path of the loaded disk image, including any open partition or directory
	 */
	private String getImageLocationTitle() {
		var current = diskImage.getCurrentPartition();
		if (current instanceof AdfFile) {
			return getImageTitle() + Objects.toString(((AdfFile) current).getPath(), Utility.EMPTY) + '/' + current.getName();
		} else if (current != null) {
			// The partitions it is in, from the root
			var path = new StringBuilder();
			for (var p = current; p != null; p = diskImage.getOuterPartition(p)) {
				path.insert(0, '/' + p.getName());
			}
			return getImageTitle() + path;
		}
		return getImageTitle();
	}

	private static DirEntry.DirEntryType getArchiveDirEntryType(Archive.Type type) {
		switch (type) {
		case ZIP: return DirEntry.DirEntryType.ZIP;
		case RAR: return DirEntry.DirEntryType.RAR;
		case LZX: return DirEntry.DirEntryType.LZX;
		default: return DirEntry.DirEntryType.LHA;
		}
	}

	/**
	 * Read the entries of an archive which is in memory into its child list.
	 * @param archive the archive, with its data set
	 * @param type the archive type
	 * @param data the archive data
	 * @param password a RAR password to try first, or null
	 * @return the RAR password used, or null
	 * @throws CbmException when the archive could not be read, or no password was given
	 */
	private String readArchiveEntries(DirEntry archive, Archive.Type type, byte[] data, String password) throws CbmException {
		switch (type) {
		case ZIP:
			Utility.getZipFileEntries(archive);
			return null;
		case RAR:
			try {
				Utility.getRarFileEntries(archive, password);
				return password;
			} catch (CbmException e) {
				var newPassword = GuiHelper.getPasswordDialog(this, "Password required", "RAR password");
				if (newPassword == null) {
					throw new CbmException("No password given for " + archive.getName());
				}
				Utility.getRarFileEntries(archive, newPassword);
				return newPassword;
			}
		case LZX:
			Utility.getLzxFileEntries(archive, data);
			return null;
		default:
			Utility.getLhaFileEntries(archive, data);
			return null;
		}
	}

	/**
	 * Show a directory in an ADF image.
	 * @param dir the directory to show, or null for the top level directory
	 * @param select the entry to select after the directory is shown, or null
	 */
	private void showAdfDirectory(AdfFile dir, AdfFile select) {
		clearDirTable();
		diskImage.setCurrentPartition(dir);
		showDirectory();
		setDiskName(getImageLocationTitle());
		if (select != null) {
			for (var row = 0; row < diskImage.getFilesUsedCount(); row++) {
				if (diskImage.getCbmFile(row) == select) {
					table.getSelectionModel().setSelectionInterval(row, row);
					table.scrollRectToVisible(table.getCellRect(row, 0, true));
					break;
				}
			}
		}
	}

	protected void doubleClickedArchiveEntry(int row) throws CbmException {
		var entry = tableModel.getDirEntry(row);
		if (entry == null) {
			return;
		}
		mainPanel.appendConsole("doubleClickedArchiveEntry: " + entry.getName());
		if (PARENT_DIR.equals(entry.getName())) {
			archiveUp();
		} else if (ArchiveListing.isFolder(entry)) {
			showArchiveListing(archiveListing.openFolder(entry), null);
		} else if (entry.isImageFile()) {
			mainPanel.appendConsole("doubleClickedArchiveEntry: is disk image");
			openArchiveEntry(entry, null);
		} else if (getArchiveType(entry.getName()) != null) {
			openNestedArchive(entry, getArchiveType(entry.getName()));
		} else {
			hexViewFile(row);
		}
	}

	/**
	 * Open a disk image in the archive.
	 * @param entry the image
	 * @param type the type to open it as, or null for the type of its name
	 * @throws CbmException when it can't be read, or is not an image of the type
	 */
	private void openArchiveEntry(DirEntry entry, DiskImageType type) throws CbmException {
		var data = archiveListing.getData(entry);
		var file = new File(entry.getName());
		if (type != null) {
			// Read before anything changes, so the archive stays shown when it is not an image of the type
			diskImage = DiskImage.getDiskImageAs(type, file, data, consoleStream);
		} else {
			diskImage = DiskImage.getDiskImage(file, data, consoleStream);
			diskImage.setFile(file);
		}
		setDiskName(getImageTitle());
		clearDirTable();
		imageLoaded = true;
		archiveLoaded = true;
		updateImageFile();
		showDirectory();
	}

	/**
	 * @return the path of the loaded disk image, including the archive and folder it was opened from
	 */
	private String getImageTitle() {
		if (archiveListing != null) {
			return archiveListing.getTitle() + '/' + diskImage.getFile().getName();
		}
		return diskImage.getFile().getPath();
	}

	private static Archive.Type getArchiveType(String name) {
		return Stream.of(Archive.Type.values()).filter(t -> t.match(name)).findFirst().orElse(null);
	}

	/**
	 * Open an archive within the current archive listing.
	 * @param entry the archive entry
	 * @param type the archive type
	 * @throws CbmException when the archive could not be read
	 */
	private void openNestedArchive(DirEntry entry, Archive.Type type) throws CbmException {
		var data = archiveListing.getData(entry);
		var nested = new DirEntry(entry.getName(), 1, getArchiveDirEntryType(type), archiveListing.getArchive());
		nested.setArchiveData(data);
		// Try the password of the outer archive first
		var password = readArchiveEntries(nested, type, data, archiveListing.getType() == Archive.Type.RAR ? archiveListing.getPassword() : null);
		showArchiveListing(ArchiveListing.open(archiveListing, nested, type, password), null);
	}

	/**
	 * Go to the parent of the archive listing: the enclosing folder, the outer archive, or the file system.
	 */
	private void archiveUp() {
		var current = archiveListing;
		// Only once, as on FTP servers it lists the parent folder
		ArchiveListing parent;
		try {
			parent = current.getParent();
		} catch (RuntimeException e) {
			// The FTP server failed, or the user cancelled: stay
			mainPanel.appendConsole(e.getMessage());
			return;
		}
		if (parent != null) {
			showArchiveListing(parent, current.getName());
		} else if (current.getImageOrigin() != null) {
			returnToImage(current.getImageOrigin(), current.getName());
		} else if (current instanceof FtpListing) {
			// The top folder on the server: back to the folder on the file system
			archiveListing = null;
			var local = currentImagePath != null && !currentImagePath.isDirectory() ? currentImagePath.getParentFile() : currentImagePath;
			loadLocalDirectory(local, null);
		} else {
			// The archive on the file system: back to its folder, with the archive selected
			archiveListing = null;
			var archiveFile = currentImagePath;
			loadLocalDirectory(archiveFile.getParentFile(), null);
			selectRow(archiveFile.getName());
		}
	}

	/**
	 * Open a folder on an FTP server, or a file in it.
	 * @param url the URL, like ftp://ftp.zimmers.net/pub/cbm/
	 */
	private void openFtpUrl(String url) {
		if (BrowserSupport.IN_BROWSER) {
			// The page can't open the connections FTP needs
			JOptionPane.showMessageDialog(mainPanel.getParent(), "FTP servers can't be reached when DroiD64 is running in a web browser.",
					DroiD64.PROGNAME + " - FTP", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		try {
			var listing = FtpListing.open(url);
			var file = FtpListing.getFileName(url);
			mainPanel.appendConsole("openFtpUrl: " + listing.getTitle());
			showArchiveListing(listing, file);
			if (file != null && table.getSelectedRow() >= 0) {
				doubleClickedArchiveEntry(table.getSelectedRow());
			}
		} catch (CbmException | RuntimeException e) {
			if (isCancelled(e)) {
				mainPanel.appendConsole(e.getMessage());
			} else {
				GuiHelper.showException(mainPanel.getParent(), e, "Failed to open the FTP URL.");
			}
		}
		mainPanel.setButtonState();
	}

	/**
	 * Show an archive listing.
	 * @param listing the listing to show
	 * @param select name of the entry to select, or null
	 */
	private void showArchiveListing(ArchiveListing listing, String select) {
		clearDirTable();
		archiveListing = listing;
		var parent = new DirEntry(PARENT_DIR, 1, DirEntry.DirEntryType.DIRECTORY, null);
		tableModel.updateDirEntry(parent);
		listing.getEntries().forEach(tableModel::updateDirEntry);
		tableModel.setMode(EntryTableModel.MODE_LOCAL);
		var tcm = table.getTableHeader().getColumnModel();
		for (int i=0; i< tcm.getColumnCount(); i++) {
			tcm.getColumn(i).setHeaderValue(tableModel.getColumnName(i));
		}
		setDiskName(listing.getTitle());
		diskLabel.setText(listing.getLabel());
		archiveLoaded = true;
		// Also when an image was shown before, like one from another archive
		imageLoaded = false;
		setTableColors();
		table.setColumnModel(tableModel.getTableColumnModel());
		table.revalidate();
		repaint();
		selectRow(select);
	}

	/**
	 * Select and scroll to the first row with a name.
	 * @param name the name, or null to not select anything
	 */
	private void selectRow(String name) {
		int row = getRow(name);
		if (row >= 0) {
			table.getSelectionModel().setSelectionInterval(row, row);
			table.scrollRectToVisible(table.getCellRect(row, 0, true));
		}
	}

	/**
	 * @param name the name of an entry
	 * @return its row in the table, or -1 when there is none. The rows are sorted, so this is not its number.
	 */
	protected int getRow(String name) {
		if (name != null) {
			for (var row = 0; row < tableModel.getRowCount(); row++) {
				var entry = tableModel.getDirEntry(row);
				if (entry != null && name.equals(entry.getName())) {
					return row;
				}
			}
		}
		return -1;
	}

	protected void doubleClickedLocalfile(File file, int row) {
		doubleClickedLocalfile(file, row, new OverwriteQuestion(mainPanel.getParent(), false));
	}

	/**
	 * @param question asks whether a file which is dropped here overwrites one which is here, for all the files of a
	 * drop
	 */
	private void doubleClickedLocalfile(File file, int row, OverwriteQuestion question) {
		if (file.exists()) {
			if (Setting.isImageFileName(file)) {
				openDiskImage(file, true);
				openedRow = Integer.valueOf(row);
			} else if (file.isDirectory()) {
				loadLocalDirectory(file, currentDirEntry);
			} else if (file.isFile()) {
				if (Archive.Type.ZIP.match(file.getName())) {
					loadZipFile(file);					
				} else if (Archive.Type.RAR.match(file.getName())) {
					loadRarFile(file);					
				} else if (Archive.Type.LHA.match(file.getName())) {
					loadLhaFile(file);
				} else if (Archive.Type.LZX.match(file.getName())) {
					loadLzxFile(file);
				} else if (row >= 0) {
					hexViewFile(row);
				} else {
					addFile(file, question);
				}
			} else {
				mainPanel.appendConsole("Can't open "+file);
			}
		} else {
			mainPanel.appendConsole("Can't open "+file);
		}
	}

	private void showNoDiskLoadedMessage() {
		mainPanel.appendConsole("\nNo disk image file selected. Aborting.");
		JOptionPane.showMessageDialog(mainPanel.getParent(),
				Utility.getMessage(Resources.DROID64_INFO_NOIMAGELOADED),
				DroiD64.PROGNAME + " - No disk",
				JOptionPane.ERROR_MESSAGE);
	}

	@Override
	public void tableChanged(TableModelEvent e) {
		TableModel model = (TableModel) e.getSource();
		table.setModel(model);
		table.revalidate();
	}

	/**
	 * Execute external program (plugin) and write its stdout and stderr to the console.
	 * @param prg external program to be executed.
	 */
	public void doExternalProgram(ExternalProgram prg) {
		if (BrowserSupport.IN_BROWSER) {
			runInBrowserEmulator(prg);
			return;
		}
		var selectedFiles = getSelectedFiles();
		File imgFile;
		File otherPath;
		try {
			imgFile = imageLoaded ? getExternalImageFile() : currentImagePath;
			otherPath = otherDiskPanel.imageLoaded ? otherDiskPanel.getExternalImageFile() : otherDiskPanel.currentImagePath;
		} catch (IOException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to create temporary image file from archive.");
			return;
		}
		var imageType = imageLoaded ? diskImage.getImageFormat() : DiskImageType.UNDEFINED;
		var execArgs = prg.getExecute(imgFile, selectedFiles, otherPath, directory, imageType);
		File imgParentFile;
		if (imgFile != null) {
			imgParentFile = imgFile.getParentFile();
		} else if (currentImagePath != null) {
			imgParentFile = currentImagePath;
		} else {
			imgParentFile = null;
		}
		prg.runProgram(imgParentFile, execArgs, mainPanel);
	}

	/**
	 * In a web browser, programs can't be started, but the page has an emulator. Run the selected program file in it,
	 * or the whole disk image when no single program is selected.
	 * @param prg the external program, which decides the system to emulate
	 */
	private void runInBrowserEmulator(ExternalProgram prg) {
		var system = BrowserSupport.getEmulatorSystem(prg.getCommand());
		if (system == null) {
			showNotInBrowser(prg);
			return;
		}
		try {
			var file = prepareRunFile(table.getSelectedRows());
			if (file == null) {
				JOptionPane.showMessageDialog(mainPanel.getParent(), "Open a disk image, or select a disk image or program file.",
						DroiD64.PROGNAME + " - " + prg.getLabel(), JOptionPane.INFORMATION_MESSAGE);
				return;
			}
			BrowserSupport.startEmulator(system, file);
		} catch (IOException | CbmException e) {
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to prepare the file for the emulator.");
		}
	}

	/** Tell that the program can't run in the browser, where only the VICE emulators can. */
	private void showNotInBrowser(ExternalProgram prg) {
		var message = Utility.isEmpty(prg.getCommand()) ? "No program is set up for this button."
				: "External programs like " + prg.getCommand() + " can't be run when DroiD64 is running in a web browser."
				+ " Only the VICE emulators are, by the emulator in the browser.";
		mainPanel.appendConsole(message);
		JOptionPane.showMessageDialog(mainPanel.getParent(), message, DroiD64.PROGNAME + " - " + prg.getLabel(), JOptionPane.INFORMATION_MESSAGE);
	}

	/**
	 * Write the file for the emulator in the browser: a selected program, the open image, or a selected file.
	 * @return the file, or null when there is nothing to run
	 */
	private File prepareRunFile(int[] rows) throws IOException, CbmException {
		if (imageLoaded && rows.length == 1 && diskImage.getCbmFile(rows[0]).getFileType() == FileType.PRG) {
			var cbmFile = diskImage.getCbmFile(rows[0]);
			var file = BrowserSupport.newRunFile(cbmFile.getName(), ".prg");
			Files.write(file.toPath(), diskImage.getFileData(rows[0]));
			return file;
		} else if (imageLoaded && (archiveLoaded || diskImage.isPartitionOpen())) {
			return writeRunImage();
		} else if (imageLoaded) {
			return BrowserSupport.copyToRunFile(diskImage.getFile());
		} else if (rows.length == 1 && !archiveLoaded) {
			return BrowserSupport.copyToRunFile(new File(currentImagePath, (String) tableModel.getValueAt(rows[0], EntryTableModel.NAME_COLUMN)));
		}
		return null;
	}

	/** An image which is only in memory: write it, or a partition as an image of its own. */
	private File writeRunImage() throws IOException, CbmException {
		var name = diskImage.isPartitionOpen() ? diskImage.getCurrentPartition().getName() : diskImage.getFile().getName();
		var baseName = name.trim().replaceAll("\\.[^.]*$", "");
		var file = BrowserSupport.newRunFile(Setting.checkFileNameExtension(diskImage.getImageFormat(), false, baseName.isEmpty() ? "disk" : baseName), "");
		if (diskImage.isPartitionOpen()) {
			diskImage.savePartitionAsImage(file);
		} else if (!diskImage.saveAs(file)) {
			throw new IOException("Failed to write " + file);
		}
		return file;
	}

	/**
	 * Get a file with the loaded disk image which external programs can read.
	 * An image opened from an archive only exists in memory, so it is written to a temporary file with the same name.
	 * @return the image file
	 * @throws IOException when the temporary file could not be written
	 */
	private File getExternalImageFile() throws IOException {
		if (diskImage.isPartitionOpen()) {
			// External programs can't reach files within a partition, so put them in the root directory of a new image
			var partitionName = diskImage.getCurrentPartition().getName().trim().replaceAll("[^A-Za-z0-9._-]", "_");
			if (partitionName.isEmpty()) {
				partitionName = "partition";
			}
			var name = Setting.checkFileNameExtension(diskImage.getImageFormat(), false, partitionName);
			var tmpFile = createTempFile(name != null ? name : partitionName);
			try {
				diskImage.savePartitionAsImage(tmpFile);
			} catch (CbmException e) {
				throw new IOException(e.getMessage(), e);
			}
			mainPanel.appendConsole("Write partition " + diskImage.getCurrentPartition().getName() + " to temporary image " + tmpFile);
			return tmpFile;
		}
		if (!archiveLoaded) {
			return diskImage.getFile();
		}
		var tmpFile = createTempFile(diskImage.getFile().getName());
		if (!diskImage.saveAs(tmpFile)) {
			throw new IOException("Failed to write " + tmpFile);
		}
		mainPanel.appendConsole("Write temporary image to " + tmpFile);
		return tmpFile;
	}

	/**
	 * Get a file in a new temporary directory. Both are deleted on exit.
	 * @param name the file name
	 * @return the file
	 * @throws IOException when the directory could not be created
	 */
	private static File createTempFile(String name) throws IOException {
		var tmpDir = Files.createTempDirectory("droid64_").toFile();
		tmpDir.deleteOnExit();
		var tmpFile = new File(tmpDir, name);
		// Files registered later are deleted first, so the file is gone before the directory is deleted
		tmpFile.deleteOnExit();
		return tmpFile;
	}

	protected List<String> getSelectedFiles() {
		var selectedFiles = new ArrayList<String>();
		for (var row : table.getSelectedRows()) {
			final String selectedFile;
			if (imageLoaded) {
				selectedFile = diskImage.getCbmFile(row).getName().toLowerCase();
			} else {
				selectedFile = currentImagePath + File.separator + ((String) tableModel.getValueAt(row, EntryTableModel.NAME_COLUMN));
			}
			selectedFiles.add(selectedFile);
		}
		return selectedFiles;
	}

	public Stream<DirEntry> getDirEntries() {
		return tableModel.getEntries();
	}

	/**
	 * Open a path, like the path of a bookmark: a folder or file on the file system, a URL on an FTP server, or a path
	 * within an archive, like /games/pack.zip/demos/disk.d64. Within an archive, each folder, archive or disk image on
	 * the path is opened in turn, like when it is double-clicked.
	 * @param path the path
	 */
	protected void openPath(String path) {
		if (FtpListing.isFtpUrl(path)) {
			openFtpUrl(path.trim());
			return;
		}
		// The part of the path on the file system, and the names within it
		var names = new ArrayDeque<String>();
		var start = new File(path);
		while (start != null && !start.exists()) {
			names.push(start.getName());
			start = start.getParentFile();
		}
		if (start == null) {
			mainPanel.appendConsole("Not found: " + path);
			return;
		}
		doubleClickedLocalfile(start, 0);
		while (!names.isEmpty() && archiveLoaded) {
			int row = getRow(names.peek());
			if (row < 0) {
				break;
			}
			names.pop();
			doubleClickedRow(row);
		}
		if (!names.isEmpty()) {
			mainPanel.appendConsole("Not found: " + names.peek() + " in " + getCurrentPath());
		}
	}

	protected int getSelectedRow() {
		return table.getSelectedRow();
	}

	protected void setSelectedRow(int row) {
		if (row > -1 && row < table.getRowCount()) {
			table.setRowSelectionInterval(row, row);
		}
	}

	private void showDirectory() {
		if (!imageLoaded) {
			mainPanel.appendConsole("no image loaded");
			return;
		}
		mainPanel.appendConsole("Found " + diskImage.getFilesUsedCount() + " files in this "+DiskImage.getImageTypeName(diskImage.getImageFormat()) + " image file.");
		for (var fileNum = 0; fileNum <= diskImage.getFilesUsedCount() - 1;	fileNum++) {
			var cbmFile = diskImage.getCbmFile(fileNum);
			tableModel.updateDirEntry(cbmFile != null ? new DirEntry(cbmFile, fileNum + 1, null) : null);
		}
		diskLabel.setText(getDiskLabel());
		if (diskImage.isAdfImage() || diskImage.getImageFormat().isFat()) {
			tableModel.setMode(EntryTableModel.MODE_ADF);
		} else {
			tableModel.setMode(diskImage.isCpmImage() ? EntryTableModel.MODE_CPM : EntryTableModel.MODE_CBM);
		}
		refreshTable();
	}

	/** Show the columns of the mode of the table, with the colors of the settings. */
	private void refreshTable() {
		var tcm = table.getTableHeader().getColumnModel();
		for (var i=0; i< tcm.getColumnCount(); i++) {
			tcm.getColumn(i).setHeaderValue(tableModel.getColumnName(i));
		}
		setTableColors();
		table.setColumnModel(tableModel.getTableColumnModel());
		table.revalidate();
		repaint();
	}

	private String getDiskLabel() {
		if (imageLoaded) {
			return String.format("%s \"%s,%s\" %d BLOCKS FREE [%d]",
				diskImage.getBam().getDiskDosType(), diskImage.getBam().getDiskName(), diskImage.getBam().getDiskId(), diskImage.getBlocksFree(), diskImage.getFilesUsedCount());
		} else {
			return Utility.EMPTY;
		}
	}

	/**
	 * Load contents from a directory on local file system.
	 * @param path to a directory to open
	 */
	public void loadLocalDirectory(File path, DirEntry parentDirEntry) {
		var dir = path != null ? path : Setting.DEFAULT_IMAGE_DIR.getFile();
		if (dir.isDirectory()) {
			listFolder(dir, parentDirEntry);
		} else if (!openArchive(dir)) {
			clearDirTable();
			diskLabel.setText("ERROR");
		}
		tableModel.setMode(EntryTableModel.MODE_LOCAL);
		refreshTable();
	}

	/** List the files in a folder on the file system, but not the hidden ones. */
	private void listFolder(File dir, DirEntry parentDirEntry) {
		mainPanel.appendConsole("loadLocalDirectory: " + dir.getAbsolutePath());
		var dirEntry = new DirEntry(dir, 0, parentDirEntry);
		// Also when an image or archive was open, like when a folder is typed in the field above the table
		archiveListing = null;
		archiveLoaded = false;
		imageLoaded = false;
		diskImage = null;
		clearDirTable();
		this.currentDirEntry = dirEntry;
		this.currentImagePath = dir;
		var files = dir.listFiles();
		if (files == null) {
			diskLabel.setText("ERROR");
			return;
		}
		int fileNum = 0;
		for (var file : Utility.sortFiles(files)) {
			if (!file.getName().startsWith(".")) {
				tableModel.updateDirEntry(new DirEntry(file, ++fileNum, dirEntry));
			}
		}
		setDiskName(dir.getPath());
		diskLabel.setText("FILE SYSTEM");
	}

	/**
	 * Open an archive file, by its name.
	 * @return false when it is not an archive
	 */
	private boolean openArchive(File file) {
		if (Archive.Type.ZIP.match(file.getName())) {
			loadZipFile(file);
		} else if (Archive.Type.RAR.match(file.getName())) {
			loadRarFile(file);
		} else if (Archive.Type.LHA.match(file.getName())) {
			loadLhaFile(file);
		} else if (Archive.Type.LZX.match(file.getName())) {
			loadLzxFile(file);
		} else {
			return false;
		}
		return true;
	}

	/**
	 * Load a zip file
	 * @param file the zip file to load
	 */
	private void loadZipFile(File file) {
		mainPanel.appendConsole("loadZipFile: "+file.getName());
		try {
			var zipDirEntry = new DirEntry(file.getName(), 1, DirEntry.DirEntryType.ZIP, null);
			zipDirEntry.setFile(file);
			Utility.getZipFileEntries(zipDirEntry);
			currentImagePath = file;
			showArchiveListing(ArchiveListing.open(null, zipDirEntry, Archive.Type.ZIP, null), null);
		} catch (CbmException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to open zip file.");
		}
	}

	/**
	 * Load a rar file
	 * @param file the rar file to load
	 */
	private void loadRarFile(File file) {
		mainPanel.appendConsole("loadRarFile: "+file.getName());
		try {
			var rarDirEntry = new DirEntry(file.getName(), 1, DirEntry.DirEntryType.RAR, null);
			rarDirEntry.setFile(file);
			String password = Utility.getArchivePassword(file);
			if (Utility.isEmpty(password) && Utility.hasRarPassword(file)) {
				password = GuiHelper.getPasswordDialog(this, "Password required", "RAR password");
				if (password == null) {
					return;
				}
			}
			Utility.getRarFileEntries(rarDirEntry, password);
			currentImagePath = file;
			showArchiveListing(ArchiveListing.open(null, rarDirEntry, Archive.Type.RAR, password), null);
		} catch (CbmException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to open rar file.");
		}
	}

	/**
	 * Load a lha file
	 * @param file the lha file to load
	 */
	private void loadLzxFile(File file) {
		mainPanel.appendConsole("loadLzxFile: " + file.getName());
		try {
			var lzxDirEntry = new DirEntry(file.getName(), 1, DirEntry.DirEntryType.LZX, null);
			lzxDirEntry.setFile(file);
			Utility.getLzxFileEntries(lzxDirEntry, null);
			currentImagePath = file;
			showArchiveListing(ArchiveListing.open(null, lzxDirEntry, Archive.Type.LZX, null), null);
		} catch (CbmException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to open lzx file.");
		}
	}

	private void loadLhaFile(File file) {
		mainPanel.appendConsole("loadLhaFile: "+file.getName());
		try {
			var lhaDirEntry = new DirEntry(file.getName(), 1, DirEntry.DirEntryType.LHA, null);
			lhaDirEntry.setFile(file);
			Utility.getLhaFileEntries(lhaDirEntry);
			currentImagePath = file;
			showArchiveListing(ArchiveListing.open(null, lhaDirEntry, Archive.Type.LHA, null), null);
		} catch (CbmException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to open lha file.");
		}
	}

	public void showBAM() {
		if (!imageLoaded){
			showNoDiskLoadedMessage();
			return;
		}
		var bamTab = diskImage.getBamTable();
		if (bamTab != null && bamTab.length > 0) {
			var name = String.format("%s \"%s,%s\"", diskImage.getBam().getDiskDosType(), diskImage.getBam().getDiskName(), diskImage.getBam().getDiskId());
			new BAMPanel(mainPanel).show(name, bamTab, diskImage, isWritableImageLoaded());
			diskImage.readBAM();
		} else {
			mainPanel.appendConsole("No BAM available.");
		}
	}

	private void updateImageFile() {
		if (!imageLoaded) {
			mainPanel.appendConsole("updateImageFile: no image loaded");
			return;
		}
		diskImage.readBAM();
		diskImage.readDirectory();
		if (Boolean.TRUE.equals(Setting.USE_DB.getBoolean())) {
			saveToDatabase();
		}
	}

	/** Save the disk and its files in the database, unless the settings exclude its file. */
	private void saveToDatabase() {
		var disk = diskImage.getDisk();
		var f = diskImage.getFile();
		var excludePattern = Utility.isEmpty(Setting.EXCLUDED_IMAGE_FILES.getString()) ? null : Pattern.compile(Setting.EXCLUDED_IMAGE_FILES.getString());
		if (excludePattern != null && excludePattern.matcher(f.getAbsolutePath()).matches()) {
			return;
		}
		var p = f.getAbsoluteFile().getParentFile();
		var d = p != null ? p.getAbsolutePath() : null;
		disk.setFilePath(d);
		disk.setFileName(f.getName());
		disk.setImageType(diskImage.getImageFormat());
		disk.setHostName(Utility.getHostName());
		try {
			DaoFactory.getDaoFactory().getDiskDao().save(disk);
		} catch (DatabaseException e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to update database.");
		}
	}

	private void logFileSaveFailedAbort(String filename) {
		mainPanel.appendConsole("Failed to save copy of "+filename+".\nAborting copy.");
	}

	/**
	 * @return the data of an entry of the archive or FTP server, or empty when it could not be read, which is written
	 * to the console. An empty file has an empty array.
	 */
	private Optional<byte[]> getArchiveData(DirEntry entry) {
		try {
			return Optional.of(archiveListing.getData(entry));
		} catch (CbmException e) {
			mainPanel.appendConsole(e.getMessage());
			return Optional.empty();
		}
	}

	/** How the copy of one file went */
	private enum CopyResult { COPIED, SKIPPED, FAILED, CANCELLED }

	/** Saves a file in the image of the other panel. */
	@FunctionalInterface
	private interface ImageSave {
		boolean save() throws CbmException;
	}

	/**
	 * Copy the data of a file in the archive or on the FTP server to the other panel.
	 * @param filename the name of the file
	 * @param data its data
	 * @param row its row, for the console
	 * @return how it went
	 */
	private CopyResult copyArchiveData(String filename, byte[] data, int row, OverwriteQuestion question) throws CbmException {
		mainPanel.appendConsole("Archive copy [" + row + "] " + filename);
		if (otherDiskPanel.imageLoaded) {
			// Copy file from local file system to disk image
			var cbmFile = new CbmFile();
			cbmFile.setName(Utility.cbmFileName(filename, DiskImage.DISK_NAME_LENGTH));
			cbmFile.setNameAsBytes(Utility.getPetsciiName(cbmFile.getName()));
			cbmFile.setFileType(CbmFile.getFileTypeFromFileExtension(filename));
			if (otherDiskPanel.diskImage.getImageFormat().isFat()) {
				// Keeps its name, which a FAT disk can have
				cbmFile.setFsFile(new File(filename));
			}
			return importIntoOtherImage(filename, cbmFile, data, question);
		} else if (otherDiskPanel.archiveLoaded) {
			mainPanel.appendConsole("Target is a zip file");
			return CopyResult.FAILED;
		}
		// Copy file from file system to file system (no images involved)
		return writeToOtherFolder(filename, null, question, target -> Utility.writeFileSafe(target, data));
	}

	/**
	 * Save a file in the image of the other panel. When the image has a file with its name, it is asked first whether
	 * to overwrite it, and the file there is deleted after the new one was saved, like with @: of CBM DOS.
	 * @param name the name which the file gets in the image
	 * @return how it went
	 */
	private CopyResult saveInOtherImage(String name, OverwriteQuestion question, ImageSave save) throws CbmException {
		var image = otherDiskPanel.diskImage;
		var existing = image.findFile(name);
		if (existing != null) {
			var answer = question.ask(name, THE_IMAGE);
			if (answer != OverwriteQuestion.Answer.OVERWRITE) {
				mainPanel.appendConsole(answer == OverwriteQuestion.Answer.SKIP ? SKIPPED + name : COPY_CANCELLED);
				return answer == OverwriteQuestion.Answer.SKIP ? CopyResult.SKIPPED : CopyResult.CANCELLED;
			}
		}
		if (!save.save()) {
			return CopyResult.FAILED;
		}
		if (existing != null) {
			mainPanel.appendConsole("Overwrote " + name);
			image.deleteFile(existing);
		}
		return CopyResult.COPIED;
	}

	/**
	 * Write a file to the folder of the other panel, after asking whether to overwrite a file there with its name.
	 * @param filename the name of the file in the folder
	 * @param source the file which is copied, which fails to be copied onto itself, or null when it's no local file
	 * @param write writes the file
	 * @return how it went
	 */
	private CopyResult writeToOtherFolder(String filename, File source, OverwriteQuestion question, Predicate<File> write) {
		return writeToFolder(otherDiskPanel.currentImagePath, filename, source, question, write);
	}

	private CopyResult writeToFolder(File folder, String filename, File source, OverwriteQuestion question, Predicate<File> write) {
		var target = new File(folder, filename);
		if (source != null && isSameFile(source, target)) {
			mainPanel.appendConsole(ERROR + filename + " can't be copied onto itself.");
			return CopyResult.FAILED;
		}
		if (target.isDirectory()) {
			mainPanel.appendConsole(ERROR + filename + " is a folder.");
			return CopyResult.FAILED;
		}
		if (target.exists()) {
			var answer = question.ask(filename, folder.getPath());
			if (answer != OverwriteQuestion.Answer.OVERWRITE) {
				mainPanel.appendConsole(answer == OverwriteQuestion.Answer.SKIP ? SKIPPED + filename : COPY_CANCELLED);
				return answer == OverwriteQuestion.Answer.SKIP ? CopyResult.SKIPPED : CopyResult.CANCELLED;
			}
		}
		return write.test(target) ? CopyResult.COPIED : CopyResult.FAILED;
	}

	private static boolean isSameFile(File a, File b) {
		try {
			return b.exists() && Files.isSameFile(a.toPath(), b.toPath());
		} catch (IOException e) {	//NOSONAR
			return false;
		}
	}

	public void copyFile() {
		if (otherDiskPanel.archiveLoaded) {
			mainPanel.appendConsole("Error: copying to Zip files not supported.");
			return;
		}
		var question = new OverwriteQuestion(mainPanel.getParent(), table.getSelectedRowCount() > 1);
		// Set when a file was copied, also when a later one failed with an exception
		var filesCopied = new AtomicBoolean();
		try {
			if (imageLoaded) {
				copyFromImage(filesCopied, question);
			} else if (archiveLoaded) {
				copyFromArchive(filesCopied, question);
			} else {
				copyFromLocal(filesCopied, question);
			}
		} catch (Exception|OutOfMemoryError e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to copy file.");
		}
		if (filesCopied.get()) {
			otherDiskPanel.reloadDiskImage(true);
		}
	}

	/**
	 * Keeps whether the image of the other panel gets saved after a copy, and whether the copy goes on.
	 */
	private static final class CopyProgress {
		private final boolean stopOnFailure;
		/** The image is saved when the last file which wasn't skipped was copied */
		private boolean save;

		/** @param stopOnFailure true when a file which can't be copied stops the copy */
		CopyProgress(boolean stopOnFailure) {
			this.stopOnFailure = stopOnFailure;
		}

		/** @return true when the copy stops */
		boolean stopAfter(CopyResult result) {
			if (result == CopyResult.COPIED) {
				save = true;
			} else if (result == CopyResult.FAILED) {
				save = false;
			}
			return result == CopyResult.CANCELLED || (result == CopyResult.FAILED && stopOnFailure);
		}
	}

	/**
	 * Copy the selected files of the disk image to the other panel. Stops at the first file which can't be saved.
	 */
	private void copyFromImage(AtomicBoolean filesCopied, OverwriteQuestion question) throws CbmException {
		var progress = new CopyProgress(true);
		for (var row : table.getSelectedRows()) {
			filesCopied.set(true);
			mainPanel.appendConsole("Disk copy [" + row + "] " + tableModel.getValueAt(row, 2));
			if (progress.stopAfter(copyImageFile(row, question))) {
				break;
			}
		}
		saveOtherImage(progress.save);
	}

	/**
	 * Copy a file of the disk image to the image or the folder of the other panel.
	 * @return how it went
	 */
	private CopyResult copyImageFile(int row, OverwriteQuestion question) throws CbmException {
		var source = diskImage.getCbmFile(row);
		if (isAmigaDirectory(source) || (isAmigaPartition(source) && otherDiskPanel.imageLoaded)) {
			// A partition copied to a folder is an image of its own
			return copyAmigaDirectory(source, question);
		}
		var saveData = diskImage.getFileData(row);
		if (source instanceof AdfFile && otherDiskPanel.imageLoaded && !hasLongNames(otherDiskPanel.diskImage)) {
			// On a Commodore or CP/M disk, an Amiga file is like a file of the file system: it gets a PETSCII name,
			// and a file type from its extension
			return copyArchiveData(source.getName(), saveData, row, question);
		}
		var copy = copyOf(source);
		CopyResult result;
		if (otherDiskPanel.imageLoaded && isSameImageAsOther() && otherDiskPanel.diskImage.findFile(copy.getName()) != null) {
			mainPanel.appendConsole(ERROR + copy.getName() + " can't be copied onto itself.");
			result = CopyResult.FAILED;
		} else if (otherDiskPanel.imageLoaded) {
			result = saveInOtherImage(otherDiskPanel.diskImage.getNameInImage(copy, true, saveData), question,
					() -> saveImageFileInOtherImage(source, copy, saveData));
		} else {
			result = copyImageFileToFolder(row, copy, question);
		}
		if (result == CopyResult.FAILED) {
			logFileSaveFailedAbort(copy.getName());
		}
		return result;
	}

	/** @return true for a directory of an Amiga disk */
	private static boolean isAmigaDirectory(CbmFile file) {
		return file instanceof AdfFile && file.getFileType() == FileType.DIR && ((AdfFile) file).getEntryType() != ADF.EntryType.PARTITION;
	}

	/** @return true for a partition of an Amiga hard disk */
	private static boolean isAmigaPartition(CbmFile file) {
		return file instanceof AdfFile && ((AdfFile) file).getEntryType() == ADF.EntryType.PARTITION;
	}

	/**
	 * Copy a directory or partition of an Amiga disk with everything in it: into a directory of its name on an Amiga
	 * disk or in a folder, and a partition into the partition of its name on the hard disk of the other panel, when it
	 * shows its partitions. A directory which is there already gets the files, and files there with their names are
	 * overwritten when the question says so.
	 * @return how it went
	 */
	private CopyResult copyAmigaDirectory(CbmFile source, OverwriteQuestion question) throws CbmException {
		var name = source.getName();
		var otherPath = otherDiskPanel.getCurrentPath();
		var path = getCurrentPath() + '/' + name;
		CopyResult result;
		if (otherPath != null && (otherPath.equals(getCurrentPath()) || otherPath.equals(path) || otherPath.startsWith(path + '/'))) {
			mainPanel.appendConsole(ERROR + name + " can't be copied onto or into itself.");
			result = CopyResult.FAILED;
		} else if (!otherDiskPanel.imageLoaded) {
			result = copyAmigaDirectoryToFolder(source, otherDiskPanel.currentImagePath, question, 1);
		} else if (!hasLongNames(otherDiskPanel.diskImage)) {
			mainPanel.appendConsole(ERROR + name + ": directories can only be copied to Amiga disks and folders.");
			result = CopyResult.FAILED;
		} else if (otherDiskPanel.diskImage.isPartitionList()) {
			result = copyIntoPartition(source, question);
		} else {
			result = copyAmigaDirectoryToImage(source, question, 1);
		}
		if (result == CopyResult.FAILED) {
			logFileSaveFailedAbort(name);
		}
		return result;
	}

	/** The deepest directories which are copied, against a directory which is in itself on a broken disk */
	private static final int MAX_COPY_DEPTH = 64;

	/** Copy the files of a partition into the partition of its name on the hard disk of the other panel. */
	private CopyResult copyIntoPartition(CbmFile source, OverwriteQuestion question) throws CbmException {
		var target = otherDiskPanel.diskImage;
		var partition = isAmigaPartition(source) ? target.findFile(source.getName()) : null;
		if (partition == null) {
			mainPanel.appendConsole(ERROR + (isAmigaPartition(source)
					? "The hard disk has no partition " + source.getName() + '.'
					: "Files and directories are only copied into a partition of the hard disk."));
			return CopyResult.FAILED;
		}
		mainPanel.appendConsole("Partition " + source.getName());
		return copyAmigaContents(source, partition, question, 1);
	}

	/** Copy a directory into a directory of its name in the open directory of the other image. */
	private CopyResult copyAmigaDirectoryToImage(CbmFile source, OverwriteQuestion question, int depth) throws CbmException {
		var target = otherDiskPanel.diskImage;
		var name = target.getNameInImage(source, true, new byte[0]);
		var existing = target.findFile(name);
		var targetDir = isAmigaDirectory(existing) ? existing : null;
		boolean created = false;
		if (targetDir == null) {
			var notReplaced = existing != null ? askToReplace(name, question) : null;
			if (notReplaced != null) {
				return notReplaced;
			} else if (existing != null) {
				target.deleteFile(existing);
			}
			targetDir = target.makedir(name, 0, null);
			created = true;
		}
		mainPanel.appendConsole("Directory " + name);
		var result = copyAmigaContents(source, targetDir, question, depth);
		if (created) {
			copyAttributes(source, targetDir);
		}
		return result;
	}

	/** @return null when a file of the name is to be replaced, and else how the copy of it went: skipped or cancelled */
	private CopyResult askToReplace(String name, OverwriteQuestion question) {
		var answer = question.ask(name, THE_IMAGE);
		if (answer == OverwriteQuestion.Answer.OVERWRITE) {
			return null;
		}
		mainPanel.appendConsole(answer == OverwriteQuestion.Answer.SKIP ? SKIPPED + name : COPY_CANCELLED);
		return answer == OverwriteQuestion.Answer.SKIP ? CopyResult.SKIPPED : CopyResult.CANCELLED;
	}

	/**
	 * A new directory gets the protection bits, date and comment of the one it is a copy of, after its files, which
	 * change its date. A partition has none.
	 */
	private void copyAttributes(CbmFile source, CbmFile targetDir) throws CbmException {
		var target = otherDiskPanel.diskImage;
		if (source instanceof AdfFile && ((AdfFile) source).hasAttributes() && target instanceof ADF) {
			((ADF) target).setAttributes(targetDir, (AdfFile) source);
		}
	}

	/**
	 * Copy what is in a directory or partition of this image into a directory or partition of the other one. Both
	 * images are back in their directories afterwards.
	 */
	private CopyResult copyAmigaContents(CbmFile sourceDir, CbmFile targetDir, OverwriteQuestion question, int depth) throws CbmException {
		if (depth > MAX_COPY_DEPTH) {
			mainPanel.appendConsole(ERROR + "directories are more than " + MAX_COPY_DEPTH + " deep.");
			return CopyResult.FAILED;
		}
		var target = otherDiskPanel.diskImage;
		var sourceOpen = diskImage.getCurrentPartition();
		var targetOpen = target.getCurrentPartition();
		try {
			diskImage.setCurrentPartition(sourceDir);
			target.setCurrentPartition(targetDir);
			var progress = new CopyProgress(true);
			for (int i = 0; i < diskImage.getFilesUsedCount(); i++) {
				var result = copyAmigaEntry(i, question, depth);
				if (progress.stopAfter(result)) {
					return result;
				}
			}
			return CopyResult.COPIED;
		} finally {
			diskImage.setCurrentPartition(sourceOpen);
			target.setCurrentPartition(targetOpen);
		}
	}

	/** Copy an entry of the open directory of this image to the open directory of the other one. */
	private CopyResult copyAmigaEntry(int index, OverwriteQuestion question, int depth) throws CbmException {
		var entry = diskImage.getCbmFile(index);
		if (isAmigaDirectory(entry)) {
			return copyAmigaDirectoryToImage(entry, question, depth + 1);
		}
		var target = otherDiskPanel.diskImage;
		var data = diskImage.getFileData(index);
		// With its protection bits, date and comment
		var copy = entry instanceof AdfFile ? new AdfFile((AdfFile) entry) : new CbmFile(entry);
		var result = saveInOtherImage(target.getNameInImage(copy, true, data), question, () -> target.saveFile(copy, true, data));
		if (result == CopyResult.FAILED) {
			mainPanel.appendConsole(ERROR + "failed to copy " + entry.getName() + '.');
		}
		return result;
	}

	/** Copy a directory or partition into a folder of its name, with the files and folders in it. */
	private CopyResult copyAmigaDirectoryToFolder(CbmFile source, File folder, OverwriteQuestion question, int depth) throws CbmException {
		var name = Utility.pcFilename(source);
		var dir = new File(folder, name);
		if (".".equals(name) || "..".equals(name) || name.isEmpty()) {
			mainPanel.appendConsole(ERROR + "not a name for a folder: " + name);
			return CopyResult.FAILED;
		} else if (depth > MAX_COPY_DEPTH) {
			mainPanel.appendConsole(ERROR + "directories are more than " + MAX_COPY_DEPTH + " deep.");
			return CopyResult.FAILED;
		} else if (!dir.isDirectory() && !dir.mkdir()) {
			mainPanel.appendConsole(ERROR + "failed to make the folder " + dir);
			return CopyResult.FAILED;
		}
		mainPanel.appendConsole("Folder " + dir);
		var sourceOpen = diskImage.getCurrentPartition();
		try {
			diskImage.setCurrentPartition(source);
			var progress = new CopyProgress(true);
			for (int i = 0; i < diskImage.getFilesUsedCount(); i++) {
				var entry = diskImage.getCbmFile(i);
				CopyResult result;
				if (isAmigaDirectory(entry)) {
					result = copyAmigaDirectoryToFolder(entry, dir, question, depth + 1);
				} else {
					var export = diskImage.getExportFile(i);
					result = writeToFolder(dir, exportFilename(entry, export), null, question, f -> Utility.writeFileSafe(f, export.data));
				}
				if (progress.stopAfter(result)) {
					return result;
				}
			}
			return CopyResult.COPIED;
		} finally {
			diskImage.setCurrentPartition(sourceOpen);
		}
	}

	/**
	 * @return a copy of an entry of this image, to be saved in the other one: to another Amiga disk with the
	 * protection bits, date and comment of an Amiga file
	 */
	private CbmFile copyOf(CbmFile source) {
		if (source instanceof CpmFile) {
			return new CpmFile((CpmFile) source);
		} else if (source instanceof AdfFile && otherDiskPanel.imageLoaded && hasLongNames(otherDiskPanel.diskImage)) {
			return new AdfFile((AdfFile) source);
		}
		return new CbmFile(source);
	}

	/** @return true when the other panel shows the same directory of the same disk image */
	private boolean isSameImageAsOther() {
		var path = getCurrentPath();
		return path != null && path.equals(otherDiskPanel.getCurrentPath());
	}

	/**
	 * Copy file from image to image. A GEOS file also has an info block, and a VLIR file has its records.
	 * @return true when it was saved
	 */
	private boolean saveImageFileInOtherImage(CbmFile source, CbmFile copy, byte[] saveData) throws CbmException {
		return otherDiskPanel.diskImage.saveCopy(diskImage, source, copy, saveData);
	}

	/**
	 * Copy a file of the disk image to the folder of the other panel. A GEOS file is a CVT file, with its info block
	 * and records, and a REL file is a .R00 file, with its record length.
	 * @return how it went
	 */
	private CopyResult copyImageFileToFolder(int row, CbmFile copy, OverwriteQuestion question) throws CbmException {
		var export = diskImage.getExportFile(row);
		// Named from the entry of the image, which keeps the case of an Amiga name
		var outName = exportFilename(diskImage.getCbmFile(row), export);
		mainPanel.appendConsole("DiskPanel.copyFile: "+outName+" class="+copy.getClass().getName());
		return writeToOtherFolder(outName, null, question, target -> Utility.writeFileSafe(target, export.data));
	}

	/** @return the name of the file on the local file system */
	private static String exportFilename(CbmFile cbmFile, DiskImage.ExportFile export) {
		return export.extension != null ? Utility.pcFilename(cbmFile, export.extension) : Utility.pcFilename(cbmFile);
	}

	/**
	 * Copy the selected files of the archive or FTP server to the other panel. Stops when a file can't be read, like
	 * when a download is cancelled, or can't be saved in an image.
	 */
	private void copyFromArchive(AtomicBoolean filesCopied, OverwriteQuestion question) throws CbmException {
		var progress = new CopyProgress(otherDiskPanel.imageLoaded);
		boolean stop = false;
		for (var row = 0; row < table.getRowCount() && !stop; row++) {
			var entry = tableModel.getDirEntry(row);
			if (table.isRowSelected(row) && entry != null && entry.isFile()) {
				var data = getArchiveData(entry);
				// A file which can't be read, like a cancelled download, stops the copy
				stop = data.isEmpty();
				if (!stop) {
					filesCopied.set(true);
					stop = progress.stopAfter(copyArchiveData(entry.getName(), data.get(), row, question));
				}
			}
		}
		saveOtherImage(progress.save);
	}

	/**
	 * Copy the selected files of the folder to the other panel. Stops when a file can't be saved in an image.
	 */
	private void copyFromLocal(AtomicBoolean filesCopied, OverwriteQuestion question) throws CbmException {
		var progress = new CopyProgress(otherDiskPanel.imageLoaded);
		for (var row = 0; row < table.getRowCount(); row++) {
			if (table.isRowSelected(row)) {
				var filename = (String) tableModel.getValueAt(row, EntryTableModel.NAME_COLUMN);
				var sourceFile = new File(currentImagePath + File.separator + filename);
				if (sourceFile.isFile()) {
					filesCopied.set(true);
					mainPanel.appendConsole("Local copy [" + row + "] " + filename);
					if (progress.stopAfter(copyLocalFile(sourceFile, filename, question))) {
						break;
					}
				} else {
					mainPanel.appendConsole("Error: Is not a plain file (" + filename+")");
				}
			}
		}
		saveOtherImage(progress.save);
	}

	/**
	 * Copy a file to the image or the folder of the other panel.
	 * @return how it went
	 */
	private CopyResult copyLocalFile(File sourceFile, String filename, OverwriteQuestion question) throws CbmException {
		if (otherDiskPanel.imageLoaded) {
			// Copy file from local file system to disk image
			var data = Utility.readFile(sourceFile);
			return importIntoOtherImage(filename, newCbmFile(sourceFile), data, question);
		}
		// Copy file from file system to file system (no images involved)
		return writeToOtherFolder(filename, sourceFile, question, target -> Utility.writeFileSafe(sourceFile, target));
	}

	/**
	 * Save a file from the file system or an archive in the image of the other panel. A REL file without its record
	 * length gets one, which is asked for.
	 * @param filename the name of the file, for the console
	 * @return how it went
	 */
	private CopyResult importIntoOtherImage(String filename, CbmFile cbmFile, byte[] data, OverwriteQuestion question) throws CbmException {
		var image = otherDiskPanel.diskImage;
		var save = getImportSave(image, cbmFile, data);
		if (save == null) {
			mainPanel.appendConsole(SKIPPED + filename + ", which has no record length.");
			return CopyResult.SKIPPED;
		}
		var result = saveInOtherImage(image.getNameInImage(cbmFile, false, data), question, save);
		if (result == CopyResult.FAILED) {
			logFileSaveFailedAbort(filename);
		}
		return result;
	}

	/**
	 * @return what saves a file from the file system or an archive in an image: as a REL file with side sectors when
	 * it is one without its record length, which is asked for, or else like any file. Null when the record length
	 * was not given.
	 */
	private ImageSave getImportSave(DiskImage image, CbmFile cbmFile, byte[] data) {
		if (image.isCpmImage() || image.getImageFormat().hasLongNames() || !DiskImage.needsRecordLength(cbmFile, data)) {
			return () -> image.saveFile(cbmFile, false, data);
		}
		int recordLength = askRecordLength(cbmFile.getName(), data);
		return recordLength > 0 ? () -> image.saveImportedRelFile(cbmFile, data, recordLength) : null;
	}

	/**
	 * Ask for the record length of a REL file which doesn't have it, with a guess from its data.
	 * @return the record length, or 0 when it was not given
	 */
	private int askRecordLength(String name, byte[] data) {
		int guess = DiskImage.guessRecordLength(data);
		Object value = guess > 0 ? String.valueOf(guess) : Utility.EMPTY;
		while (true) {
			value = JOptionPane.showInputDialog(mainPanel.getParent(),
					name + " is a REL file without its record length, which a .r00 file would have.\n"
					+ "Record length (1-" + DiskImage.MAX_RECORD_LENGTH + "):",
					DroiD64.PROGNAME + " - Record length", JOptionPane.QUESTION_MESSAGE, null, null, value);
			if (value == null) {
				return 0;
			}
			try {
				int length = Integer.parseInt(value.toString().trim());
				if (length >= 1 && length <= DiskImage.MAX_RECORD_LENGTH) {
					return length;
				}
			} catch (NumberFormatException e) {	//NOSONAR
				// Asked again
			}
		}
	}

	/** @return a new entry for a file on the file system, with its name and the file type of its extension */
	private static CbmFile newCbmFile(File file) {
		var cbmFile = new CbmFile();
		cbmFile.setName(Utility.cbmFileName(file.getName(), DiskImage.DISK_NAME_LENGTH));
		cbmFile.setNameAsBytes(Utility.getPetsciiName(cbmFile.getName()));
		cbmFile.setFileType(CbmFile.getFileTypeFromFileExtension(file.getName()));
		cbmFile.setFsFile(file);
		return cbmFile;
	}

	/** Save the image of the other panel, after files were copied into it. */
	private void saveOtherImage(boolean success) {
		if (success && otherDiskPanel.imageLoaded) {
			otherDiskPanel.diskImage.save();
		}
	}

	/**
	 * Add a file from the file system, which was dropped here, to the image or the folder. When a file there has its
	 * name, it is asked first whether to overwrite it.
	 */
	private void addFile(File file, OverwriteQuestion question) {
		if (question.isCancelled()) {
			return;
		}
		if (imageLoaded) {
			try {
				var data = Utility.readFile(file);
				var cbmFile = newCbmFile(file);
				var name = diskImage.getNameInImage(cbmFile, false, data);
				var save = getImportSave(diskImage, cbmFile, data);
				var existing = diskImage.findFile(name);
				var answer = existing != null && save != null ? question.ask(name, THE_IMAGE) : OverwriteQuestion.Answer.OVERWRITE;
				if (save == null) {
					mainPanel.appendConsole(SKIPPED + file.getName() + ", which has no record length.");
				} else if (answer == OverwriteQuestion.Answer.OVERWRITE && save.save()) {
					if (existing != null) {
						mainPanel.appendConsole("Overwrote " + name);
						diskImage.deleteFile(existing);
					}
					diskImage.save();
				}
				reloadDiskImage(true);
			} catch (Exception e) { //NOSONAR
				GuiHelper.showException(mainPanel.getParent(), e, "Failed to add file.");
			}
		} else if (!archiveLoaded) {
			mainPanel.appendConsole("Add file on local filsystem.\n" + new File(currentImagePath, file.getName()).getAbsolutePath());
			writeToFolder(currentImagePath, file.getName(), file, question, target -> Utility.writeFileSafe(file, target));
			loadLocalDirectory(currentImagePath, null);
		}
	}

	/** Get data from file.
	 * @param file number in listing
	 * @return data
	 */
	private byte[] getFileData(int fileNum) {
		try {
			if (imageLoaded) {
				return diskImage.getFileData(fileNum);
			} else if (archiveLoaded) {
				var entry = tableModel.getDirEntry(fileNum);
				if (entry == null || ArchiveListing.isFolder(entry) || PARENT_DIR.equals(entry.getName())) {
					// Folders in archives and on FTP servers have no data
					mainPanel.appendConsole((entry != null ? entry.getName() : "The selection") + " is a folder, not a file.");
					return new byte[0];
				}
				return archiveListing.getData(entry);
			} else {
				var file = new File(getLocalFilename(fileNum));
				// A large file, like a video, needs room in the heap
				Utility.checkHeapFor(file.length(), file.getName());
				return Files.readAllBytes(file.toPath());
			}
		} catch (Exception | OutOfMemoryError e) {	//NOSONAR
			if (isCancelled(e)) {
				mainPanel.appendConsole(e.getMessage());
			} else {
				GuiHelper.showException(mainPanel.getParent(), e, "Failed to get file data.");
			}
		}
		return new byte[0];
	}

	public void hexViewFile() {
		for (var i : table.getSelectedRows()) {
			mainPanel.appendConsole("Hex view '" + getName(i) + "'");
			hexViewFile(i);
		}
	}

	/**
	 * @return the two entries which are selected in both panels together, which are compared: one in each panel, the
	 * one on the left first, or two in one panel. Each is the path of where it is and its name. Empty when not exactly
	 * two are selected, or one of them can't be compared, like the parent folder or an entry on an FTP server.
	 */
	List<String[]> getCompareEntries() {
		var entries = new ArrayList<String[]>();
		var left = mainPanel.getLeftDiskPanel();
		var right = mainPanel.getRightDiskPanel();
		for (var panel : new DiskPanel[] { left, right }) {
			if (panel != null && !panel.addCompareEntries(entries)) {
				return List.of();
			}
		}
		return entries.size() == 2 ? entries : List.of();
	}

	/** @return false when a selected entry can't be compared */
	private boolean addCompareEntries(List<String[]> entries) {
		var rows = table.getSelectedRows();
		var path = getCurrentPath();
		if (rows.length > 0 && (path == null || FtpListing.isFtpUrl(path))) {
			return false;
		}
		for (var row : rows) {
			var entry = tableModel.getDirEntry(row);
			if (entry == null || PARENT_DIR.equals(entry.getName())) {
				return false;
			}
			entries.add(new String[] { path, entry.getName() });
		}
		return true;
	}

	/**
	 * Compare the two selected entries, see {@link #getCompareEntries()}: two images or archives with everything in
	 * them, or two files by their types, sizes and checksums, and show how they differ.
	 */
	public void compareSelected() {
		var entries = getCompareEntries();
		if (entries.isEmpty()) {
			mainPanel.appendConsole("Select two entries to compare: one in each panel, or two in one of them.");
			return;
		}
		var first = entries.get(0);
		var second = entries.get(1);
		mainPanel.formatConsole("Compare %s/%s with %s/%s", first[0], first[1], second[0], second[1]);
		var cursor = getCursor();
		try {
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
			var comparison = droid64.api.Droid64Api.compareEntries(first[0], first[1], second[0], second[1], null);
			setCursor(cursor);
			JOptionPane.showMessageDialog(mainPanel.getParent(), new ComparePanel(comparison), DroiD64.PROGNAME + " - Compare", JOptionPane.PLAIN_MESSAGE);
		} catch (IOException | RuntimeException e) {
			GuiHelper.showException(mainPanel.getParent(), "Compare", e, "Failed to compare %s and %s.", first[1], second[1]);
		} finally {
			setCursor(cursor);
		}
	}

	public void calcMd5Checksum() {
		try {
			for (var i : table.getSelectedRows()) {
				var entry = archiveLoaded ? tableModel.getDirEntry(i) : null;
				if (entry != null && (ArchiveListing.isFolder(entry) || PARENT_DIR.equals(entry.getName()))) {
					mainPanel.appendConsole(entry.getName() + " is a folder, not a file.");
					continue;
				}
				String sum = Utility.calcMd5Checksum(getFileData(i));
				mainPanel.appendConsole(sum + "  " + getName(i));
			}
		} catch (CbmException e) {
			mainPanel.appendConsole("MD5 failed " + e);
		}
	}

	private void hexViewFile(int fileNum) {
		var data = getFileData(fileNum);
		if (data == null || data.length == 0) {
			mainPanel.appendConsole("No data");
			return;
		}
		String name = getName(fileNum);
		new HexViewPanel(DroiD64.PROGNAME+" - Hex view", mainPanel, name, data, data.length, true).showDialog();
	}

	public void basicViewFile() {
		for (var i : table.getSelectedRows()) {
			var name = getName(i);
			mainPanel.appendConsole("BASIC view '" + name + "'");
			var data = getFileData(i);
			var basic = BasicParser.parseCbmBasicPrg(data);
			if (basic != null && !basic.isEmpty()) {
				new TextViewPanel(mainPanel).show(basic, DroiD64.PROGNAME+" - BASIC view", name, Utility.MIMETYPE_TEXT);
			} else {
				mainPanel.appendConsole("Failed to parse BASIC.");
			}
		}
	}

	public void imageViewFile() {
		try {
			var imgList = new ArrayList<byte[]>();
			var imgNameList = new ArrayList<String>();
			for (var i : table.getSelectedRows()) {
				var name = getName(i);
				mainPanel.appendConsole("Image view '" + name + "'");
				var data = getFileData(i);
				if (data.length > 0) {
					imgList.add(data);
					imgNameList.add(name);
				}
			}
			if (!imgList.isEmpty()) {
				new ViewImagePanel(DroiD64.PROGNAME+" - Image view", mainPanel).show(imgList, imgNameList);
			}
		} catch (Exception e) {	//NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to view image.");
		}
	}

	public void showFile() {
		for (var i : table.getSelectedRows()) {
			var name = getName(i);
			mainPanel.appendConsole("View '" + name + "'");
			var data = getFileData(i);
			if (data.length > 0) {
				new TextViewPanel(mainPanel).show(data, DroiD64.PROGNAME, name);
			}
		}
	}

	protected void newDiskImage() {
		mainPanel.appendConsole("New disk image.");
		var result = new RenameDiskImagePanel(mainPanel).showDialog(DroiD64.PROGNAME+" - New disk");
		if (result != null) {
			mainPanel.formatConsole("New Diskname is: \"%s, %s\".", result.getDiskName(), result.getDiskID());
			if (result.getDiskType() == DiskImageType.RDSK) {
				try {
					HardDiskPartition.check(result.getPartitions());
				} catch (CbmException e) {
					GuiHelper.showErrorMessage(mainPanel.getParent(), "New disk", "%s", e.getMessage());
					return;
				}
			}
			var defaultName = Setting.checkFileNameExtension(result.getDiskType(), result.isCompressedDisk(), result.getDiskName());
			var imgFile = FileDialogHelper.openImageFileDialog(currentImagePath, defaultName, true);
			if (imgFile == null) {
				return;
			}
			var saveName = Setting.checkFileNameExtension(result.getDiskType(), result.isCompressedDisk(), imgFile.getPath());
			if (saveName != null) {
				if (createNewDisk(result, new File(saveName))) {
					reloadDiskImage(true);
				}
				mainPanel.setButtonState();
			}
		}
	}

	/** @return true when the new image was saved */
	protected boolean createNewDisk(RenameResult result, File file) {
		mainPanel.formatConsole("Selected file: \"%s\".", file);

		try {
			if (result.isCpmDisk()) {
				switch(result.getDiskType()) {
				case D64:
					diskImage = DiskImageType.D64_CPM_C128.getInstance(consoleStream);
					break;
				case D71:
					diskImage = DiskImageType.D71_CPM.getInstance(consoleStream);
					break;
				case D81:
					diskImage = DiskImageType.D81_CPM.getInstance(consoleStream);
					break;
				case D64_CPM_C64:
				case D64_CPM_C128:
				case D71_CPM:
				case D81_CPM:
					diskImage = result.getDiskType().getInstance(consoleStream);
					break;
				default:
					mainPanel.appendConsole("Filename with unknown file extension. Can't detect CP/M format.\n");
					return false;
				}
			} else {
				diskImage = result.getDiskType().getInstance(consoleStream);
			}
		} catch (Exception | OutOfMemoryError e) {
			mainPanel.appendConsole("Failed to create disk image.\n"+e.getMessage()+"\n");
			return false;
		}

		diskImage.setCompressed(result.isCompressedDisk());
		if (diskImage instanceof ADF) {
			((ADF) diskImage).setNewPartitions(result.getPartitions());
		}
		if (!diskImage.saveNewImage(file, result.getDiskName(), result.getDiskID())) {
			mainPanel.formatConsole("Failed to create disk image %s.", file);
			return false;
		}
		diskImage.setFile(file);
		imageLoaded = true;
		return true;
	}

	public void renameDisk() {
		mainPanel.appendConsole("Rename disk.");
		if (diskImage == null || diskImage.getBam() == null) {
			return;
		}
		var result = new RenameDiskImagePanel(mainPanel).showDialog(DroiD64.PROGNAME+" - Rename disk", diskImage);
		if (result != null) {
			mainPanel.formatConsole("New diskname is: \"%s, %s\".", result.getDiskName(), result.getDiskID());
			diskImage.renameImage(result.getDiskName(), result.getDiskID());
			reloadDiskImage(true);
		}
	}

	public Integer validateDisk() {
		if (diskImage == null) {
			return 0;
		}
		var errors = diskImage.validate(new ArrayList<>());
		if (errors != null && errors > 0) {
			Integer warnings = diskImage.getWarnings();
			mainPanel.formatConsole("Validated disk and found %d errors and %d warnings.", errors, warnings);
			new ValidationPanel(mainPanel.getParent()).show(diskImage.getValidationErrorList(), this);
		} else {
			mainPanel.appendConsole("Disk validated without finding any warnings or errors.");
		}
		return errors;
	}

	public void unloadDisk() {
		if (isImageLoaded()) {
			closeImage();
		} else if (archiveListing != null) {
			archiveUp();
		} else {
			mainPanel.appendConsole("Load parent.");
			var dirfile = getCurrentImagePath();
			if (dirfile != null && dirfile.getParent() != null) {
				loadLocalDirectory(dirfile.getParentFile(), null);
			}
		}
	}

	/**
	 * Leave the open ADF folder or partition, or close the image and show where it was opened from.
	 */
	private void closeImage() {
		if (diskImage.getCurrentPartition() instanceof AdfFile) {
			mainPanel.appendConsole("Leave directory.");
			var dir = (AdfFile) diskImage.getCurrentPartition();
			showAdfDirectory(dir.getParent(), dir);
			mainPanel.setButtonState();
			return;
		}
		if (diskImage.isPartitionOpen()) {
			// Back to the partition it is in, or to the root
			var outer = diskImage.getOuterPartition(diskImage.getCurrentPartition());
			mainPanel.appendConsole(outer != null ? "Leave partition." : "Unload partition.");
			diskImage.setCurrentPartition(outer);
			reloadDiskImage(true);
			return;
		}
		mainPanel.appendConsole("Unload disk.");
		var imageName = diskImage.getFile() != null ? diskImage.getFile().getName() : null;
		diskImage = null;
		setDiskName(null);
		imageLoaded = false;
		diskLabel.setText(Utility.getMessage("droid64.nodisk"));
		clearDirTable();
		if (archiveListing != null) {
			// Return to the archive folder the image was opened from
			showArchiveListing(archiveListing, imageName);
			return;
		}
		loadLocalDirectory(currentImagePath, null);
		table.revalidate();
		selectOpenedRow();
	}

	/** Select and scroll to the file which was opened last. */
	private void selectOpenedRow() {
		if (openedRow != null && openedRow < table.getRowCount() && openedRow >= 0) {
			table.getSelectionModel().setSelectionInterval(openedRow, openedRow);
			table.scrollRectToVisible(new Rectangle(table.getCellRect(openedRow, 0, true)));
			openedRow = null;
		}
	}

	public File getCurrentImagePath() {
		return currentImagePath;
	}

	public void renameFile() {
		if (archiveLoaded) {
			mainPanel.appendConsole("Error: renaming files in Zip files not supported.");
			return;
		}
		var filesRenamed = new AtomicBoolean();
		var rows = table.getSelectedRows();
		// The entries first, by where they are in the image, as a renamed file on an MS-DOS disk can move in its
		// directory, which changes the rows. The others stay where they are.
		int[] positions = imageLoaded && isFatImageLoaded() ? getEntryPositions(rows) : null;
		for (int n = 0; n < rows.length; n++) {
			int row = positions != null ? findRowOfPosition(positions[n]) : rows[n];
			if (row >= 0 && !renameRow(row, filesRenamed)) {
				// Cancelled
				break;
			}
		}
		if (filesRenamed.get()) {
			if (imageLoaded) {
				diskImage.save();
			}
			reloadDiskImage(true);
		}
	}

	/**
	 * Ask for the new name of the file of the row, and rename it.
	 * @return false when it was cancelled
	 */
	private boolean renameRow(int row, AtomicBoolean filesRenamed) {
		try {
			var result = imageLoaded ? renameImageFile(row, filesRenamed) : renameLocalFile(row, filesRenamed);
			return result != null;
		} catch (Exception e) {
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to rename file.");
			return true;
		}
	}

	/** @return where the entries of the rows are in the image, or -1 for a row without one */
	private int[] getEntryPositions(int[] rows) {
		return java.util.Arrays.stream(rows).map(row -> {
			var file = diskImage.getCbmFile(row);
			return file != null ? file.getDirSector() : -1;
		}).toArray();
	}

	/** @return the row of the entry at the position in the image as it is now, which is -1 if none */
	private int findRowOfPosition(int position) {
		for (int row = 0; position >= 0 && row < diskImage.getFilesUsedCount(); row++) {
			var file = diskImage.getCbmFile(row);
			if (file != null && file.getDirSector() == position) {
				return row;
			}
		}
		return -1;
	}

	/**
	 * Ask for the new name of a file in the disk image, and rename it.
	 * @return the new name, or null when cancelled
	 */
	private RenameResult renameImageFile(int row, AtomicBoolean filesRenamed) throws CbmException {
		var cbmFile = diskImage.getCbmFile(row);
		var filename = cbmFile.getName();
		mainPanel.appendConsole("RenameFile: \"" + filename + '"');
		var renamePanel = new RenameFilePanel(mainPanel.getParent());
		if (diskImage instanceof ADF) {
			renamePanel.setAmigaNameLength(((ADF) diskImage).getMaxNameLength());
		} else if (diskImage.getImageFormat().isFat()) {
			renamePanel.setAmigaNameLength(FAT12.MAX_NAME_LENGTH);
		}
		var result = renamePanel.show(DroiD64.PROGNAME+" - Rename file ", cbmFile);
		if (result != null) {
			filesRenamed.set(true);
			mainPanel.formatConsole("New filename is: \"%s\" %s.\n[%d] \"%s\"", result.getFileName(), result.getFileType(), cbmFile.getDirPosition(), filename);
			// The protection bits of an Amiga entry first, by its header block, while the row is still the entry
			var protection = result.getProtection();
			if (protection != null && diskImage instanceof ADF && protection != ((AdfFile) cbmFile).getProtection()) {
				((ADF) diskImage).setProtection(cbmFile, protection);
			}
			var comment = result.getComment();
			if (comment != null && diskImage instanceof ADF && !comment.equals(((AdfFile) cbmFile).getComment())) {
				((ADF) diskImage).setComment(cbmFile, comment);
			}
			diskImage.renameFile(row, result.getFileName(), result.getFileType());
		}
		return result;
	}

	/**
	 * Ask for the new name of a file on the file system, and rename it when no other file has the name.
	 * @return the new name, or null when cancelled or not a file
	 */
	private RenameResult renameLocalFile(int row, AtomicBoolean filesRenamed) throws CbmException {
		var filename = (String) tableModel.getValueAt(row, EntryTableModel.NAME_COLUMN);
		mainPanel.appendConsole("RenameFile: \"" + filename + '"');
		var oldFile = new File(currentImagePath + File.separator + filename);
		if (!oldFile.isFile()) {
			return null;
		}
		var result = new RenameFilePanel(mainPanel.getParent()).show(DroiD64.PROGNAME+" - Rename file ", oldFile);
		if (result == null || filename.equals(result.getFileName())) {
			return result;
		}
		var newFile = new File(currentImagePath + File.separator + result.getFileName());
		if (newFile.exists()) {
			mainPanel.appendConsole("Error: File "+newFile.getName()+" already exists.");
		} else {
			filesRenamed.set(true);
			mainPanel.appendConsole("New filename is: \"" + result.getFileName() + '"');
			if (!oldFile.renameTo(newFile)) {
				mainPanel.appendConsole("Error: Failed to rename "+newFile.getName());
			}
		}
		return result;
	}

	public void newFile() {
		if (archiveLoaded) {
			mainPanel.appendConsole("Error: add new files to Zip files not supported.");
			return;
		}
		try {
			var result = new RenameFilePanel(mainPanel.getParent()).show(DroiD64.PROGNAME+" - New file ", "", FileType.DEL, imageLoaded, false);
			if (result != null) {
				newFile(result);
				reloadDiskImage(true);
			}
		} catch (Exception | OutOfMemoryError e) {
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to create file.");
		}
	}

	public void mkdir() {
		if (imageLoaded && !diskImage.supportsDirectories()) {
			mainPanel.appendConsole("Error: Makedir not supported.");
			return;
		}
		var result = askDirName();
		if (result == null) {
			return;
		}
		mainPanel.appendConsole("mkdir: "+result.getFileName());
		if (imageLoaded) {
			makePartition(result);
		} else {
			makeFolder(result);
		}
		reloadDiskImage(true);
	}

	/**
	 * @return the name of the new partition or folder, or null when cancelled
	 */
	private RenameResult askDirName() {
		try {
			if (imageLoaded && hasLongNames(diskImage)) {
				// A directory on the Amiga or MS-DOS only has a name
				return new RenameFilePanel(mainPanel.getParent()).show(DroiD64.PROGNAME+" - Makedir ", null, FileType.CBM, false, false);
			} else if (imageLoaded) {
				return new RenameFilePanel(mainPanel.getParent()).show(DroiD64.PROGNAME+" - New Partition ", "", FileType.CBM, true, true);
			}
			return new RenameFilePanel(mainPanel.getParent()).show(DroiD64.PROGNAME+" - Makedir ", null, FileType.CBM, false, false);
		} catch (CbmException e) {
			GuiHelper.showException(mainPanel.getParent(), e, "Mkdir failed.");
			return null;
		}
	}

	protected void makePartition(RenameResult result) {
		try {
			if (null == diskImage.makedir(result.getFileName(), result.getPartitionSectorCount(), result.getDiskID())) {
				mainPanel.appendConsole("Error: failed to create dir " + result.getFileName() + ".");
			} else {
				diskImage.save();
			}
		} catch (Exception e) {
			GuiHelper.showException(mainPanel.getParent(), "Partition error", e, "Failed creating partition %s.",result.getFileName());
		}
	}

	private void makeFolder(RenameResult result) {
		var dir = new File(currentImagePath + File.separator + result.getFileName());
		if (dir.exists()) {
			GuiHelper.showErrorMessage(mainPanel.getParent(), "Makedir failed", "Folder with name %s already exists.",dir);
		} else if (!dir.mkdir()) {
			GuiHelper.showErrorMessage(mainPanel.getParent(), "Makedir error", "Failed to create dir %s.",dir);
		}
	}

	protected void newFile(RenameResult result) {
		var cbmFile = new CbmFile();
		cbmFile.setName(result.getFileName());
		cbmFile.setFileType(result.getFileType());
		cbmFile.setNameAsBytes(Utility.getPetsciiName(cbmFile.getName()));
		mainPanel.appendConsole("newFile: " + cbmFile.getName());
		diskImage.addDirectoryEntry(cbmFile, 0, 0, false, 0);
		diskImage.save();
	}

	private String getName(int i) {
		return imageLoaded ? diskImage.getCbmFile(i).getName() : getLocalFilename(i);
	}

	public void deleteFile() {
		if (archiveLoaded) {
			mainPanel.appendConsole("Error: deleting from Zip files not supported.");
			return;
		}
		boolean deletedFiles = false;
		// The entries first, as an MS-DOS disk reads its directory again after each delete, which changes the rows
		var entries = new CbmFile[table.getRowCount()];
		for (int i = 0; imageLoaded && i < entries.length; i++) {
			entries[i] = diskImage.getCbmFile(i);
		}
		for (int i = 0; i < table.getRowCount(); i++) {
			if (table.isRowSelected(i)) {
				var name = imageLoaded ? entries[i].getName() : getLocalFilename(i);
				mainPanel.appendConsole("Delete [" + i + "] " + name);
				deletedFiles |= deleteEntry(name, entries[i]);
			}
		}
		if (deletedFiles) {
			if (imageLoaded) {
				diskImage.save();
			}
			reloadDiskImage(true);
		}
	}

	/**
	 * @param name the name of a file
	 * @param entry its entry in the image, or null for a local file
	 * @return true when it was deleted. When it wasn't, the reason is shown.
	 */
	private boolean deleteEntry(String name, CbmFile entry) {
		try {
			if (entry != null) {
				diskImage.deleteFile(entry);
			} else {
				Files.delete(new File(name).toPath());
			}
			return true;
		} catch (Exception | OutOfMemoryError e) {
			GuiHelper.showException(mainPanel.getParent(), e, "Deleting %s failed.", name);
			return false;
		}
	}

	private void clearDirTable(){
		tableModel.clear();
		// Stays set while showing a disk image, partition or folder that was opened from an archive
		archiveLoaded = archiveListing != null;
	}

	public void setOtherDiskPanelObject ( DiskPanel otherOne ) {
		otherDiskPanel = otherOne;
	}

	public void openDiskImage(File file, boolean updateList) {
		if (file != null) {
			if (Setting.isImageFileName(file)) {
				try {
					mainPanel.appendConsole("openDiskImage: "+file);
					diskImage = DiskImage.getDiskImage(file, consoleStream);
					openedAsType = null;
					imageLoaded = true;
					archiveListing = null;
					reloadDiskImage(updateList);
				} catch (Exception | OutOfMemoryError e) {	//NOSONAR
					GuiHelper.showException(mainPanel.getParent(), LOAD_ERROR_TITLE, e, LOAD_ERROR_MESSAGE);
					mainPanel.appendConsole(CONSOLE_ERROR + e.getMessage());
					setDiskName(null);
					diskLabel.setText(Utility.getMessage(Resources.DROID64_NODISK));
					imageLoaded = false;
					repaint();
				}
			} else if (file.isDirectory()) {
				loadLocalDirectory(file, null);
			} else {
				if (isVisible()) {
					GuiHelper.showErrorMessage(mainPanel.getParent(), LOAD_ERROR_TITLE,"Unknown file type. "+file);
				} else {
					mainPanel.appendConsole("Unknown file type. " + file + '\n');
				}
			}
		} else {
			loadLocalDirectory(currentImagePath, null);
		}
	}

	public void reloadDiskImage(boolean updateList){
		mainPanel.appendConsole("reloadDiskImage "+imageLoaded+'\n');
		if (!imageLoaded) {
			loadLocalDirectory(currentImagePath, null);
		} else if (diskImage == null) {
			mainPanel.appendConsole("\nError: Loaded image is null");
		} else {
			try {
				if (archiveListing != null) {
					reparseArchivedImage(updateList);
				} else {
					reloadImageFile(updateList);
				}
			} catch (Exception | OutOfMemoryError e) {	//NOSONAR
				GuiHelper.showException(mainPanel.getParent(), LOAD_ERROR_TITLE, e, LOAD_ERROR_MESSAGE);
				mainPanel.appendConsole(CONSOLE_ERROR + e.getMessage());
				setDiskName(null);
				diskLabel.setText(Utility.getMessage(Resources.DROID64_NODISK));
				imageLoaded = false;
				repaint();
			}
		}
	}

	/** The image was read from an archive and only exists in memory, so parse it again from there. */
	private void reparseArchivedImage(boolean updateList) {
		clearDirTable();
		archiveLoaded = true;
		diskImage.readBAM();
		diskImage.readDirectory();
		setDiskName(getImageTitle());
		if (updateList) {
			showDirectory();
		}
	}

	/** Read the image again from its file, in the partition which was open. */
	private void reloadImageFile(boolean updateList) throws CbmException {
		var currentPartition = diskImage.getCurrentPartition();
		var file = diskImage.getFile();
		var type = getOpenedAsType(file);
		// An image opened as a type, like Disk.1 as an ADF image, is read as that type again
		diskImage = type != null ? DiskImage.getDiskImageAs(type, file, consoleStream) : DiskImage.getDiskImage(file, consoleStream);
		clearDirTable();
		updateImageFile();
		if (currentPartition != null) {
			diskImage.setCurrentPartition(currentPartition);
			diskImage.readBAM();
			diskImage.readDirectory();
		}
		// The path names the partition, like when it was opened
		setDiskName(getImageLocationTitle());
		if (updateList) {
			showDirectory();
		}
	}

	/** @return true for Amiga and MS-DOS disks, whose names keep their case and have no file type */
	private static boolean hasLongNames(DiskImage image) {
		return image.getImageFormat().hasLongNames();
	}

	private boolean isFatImageLoaded() {
		return diskImage != null && diskImage.getImageFormat().isFat();
	}

	public void setTableColors() {
		int mode = tableModel.getMode();
		Setting bg;
		Setting fg;
		Setting height;
		Setting font;
		switch (mode) {
		case EntryTableModel.MODE_CBM:
			bg = Setting.DIR_BG;
			fg = Setting.DIR_FG;
			height = Setting.ROW_HEIGHT;
			font = Setting.CBM_FONT;
			break;
		case EntryTableModel.MODE_CPM:
			bg = Setting.DIR_CPM_BG;
			fg = Setting.DIR_CPM_FG;
			height = Setting.ROW_HEIGHT;
			font = Setting.CBM_FONT;
			break;
		case EntryTableModel.MODE_ADF:
			// MS-DOS disks have the columns of Amiga disks, but the colors of CP/M disks
			bg = isFatImageLoaded() ? Setting.DIR_CPM_BG : Setting.DIR_AMIGA_BG;
			fg = isFatImageLoaded() ? Setting.DIR_CPM_FG : Setting.DIR_AMIGA_FG;
			height = Setting.ROW_HEIGHT;
			font = Setting.ADF_FONT;
			break;
		case EntryTableModel.MODE_LOCAL:
			bg = Setting.DIR_LOCAL_BG;
			fg = Setting.DIR_LOCAL_FG;
			height = Setting.LOCAL_ROW_HEIGHT;
			font = Setting.SYS_FONT;
			break;
		default:
			mainPanel.appendConsole("DiskPanel.setTableColors: unknown mode " + mode);
			return;
		}
		table.setRowHeight(height.getInteger());
		// Darker when the panel is not active. The grid of local files is not.
		var colorBg = active ? bg.getColor() : bg.getColor().darker();
		var colorFg = active ? fg.getColor() : fg.getColor().darker();
		var colorGrid = mode == EntryTableModel.MODE_LOCAL ? bg.getColor() : colorBg;
		table.setGridColor(colorGrid);
		table.setBackground(colorBg);
		table.setForeground(colorFg);
		diskLabel.setBackground(colorBg);
		diskLabel.setForeground(colorFg);
		diskLabelPane.setBackground(colorBg);
		diskLabelPane.setForeground(colorFg);
		table.setFont(font.getFont());
		diskLabel.setFont(font.getFont());
	}

	private ActionListener createDiskImageMenuActionListener() {
		var actions = new HashMap<String, Runnable>();
		actions.put(Resources.DROID64_MENU_DISK_NEW, this::newDiskImage);
		actions.put(Resources.DROID64_MENU_DISK_LOAD, () -> {
			openedRow = null;
			openDiskImage(FileDialogHelper.openImageFileDialog(currentImagePath, null, false), true);
		});
		actions.put(Resources.DROID64_MENU_DISK_SHOWBAM, this::showBAM);
		actions.put(Resources.DROID64_MENU_DISK_UNLOAD, this::unloadDisk);
		actions.put(Resources.DROID64_MENU_DISK_COPYFILE, this::copyFile);
		actions.put(Resources.DROID64_MENU_DISK_RENAMEDISK, this::renameDisk);
		actions.put(Resources.DROID64_MENU_DISK_RENAMEFILE, this::renameFile);
		actions.put(Resources.DROID64_MENU_DISK_DELETEFILE, this::deleteFile);
		actions.put(Resources.DROID64_MENU_DISK_VIEWTEXT, this::showFile);
		actions.put(Resources.DROID64_MENU_DISK_VIEWHEX, this::hexViewFile);
		actions.put(Resources.DROID64_MENU_DISK_VIEWBASIC, this::basicViewFile);
		actions.put(Resources.DROID64_MENU_DISK_VIEWIMAGE, this::imageViewFile);
		actions.put(Resources.DROID64_MENU_DISK_PRINTDIR, this::printDir);
		actions.put(Resources.DROID64_MENU_DISK_MD5, this::calcMd5Checksum);
		actions.put(Resources.DROID64_MENU_DISK_COMPARE, this::compareSelected);
		actions.put(Resources.DROID64_MENU_DISK_MIRROR, this::openOtherPanel);
		return event -> {
			var action = actions.get(event.getActionCommand());
			if (action != null) {
				action.run();
			}
		};
	}

	protected void openOtherPanel() {
		var type = otherDiskPanel.getOpenedAsType(otherDiskPanel.diskImage != null ? otherDiskPanel.diskImage.getFile() : null);
		if (type != null && otherDiskPanel.isImageLoaded() && !otherDiskPanel.hasArchiveLoaded()) {
			openDiskImageAs(otherDiskPanel.diskImage.getFile(), type);
		} else if (otherDiskPanel.isImageLoaded() || otherDiskPanel.hasArchiveLoaded()) {
			openDiskImage(otherDiskPanel.diskImage.getFile(), true);
		} else  {
			loadLocalDirectory(otherDiskPanel.getCurrentImagePath(), null);
		}
	}

	/**
	 * create a help drag-down menu (just for testing)
	 * @param propertyKey the propertyKey for the menu title
	 * @param mnemonic menu mnemonic
	 * @return the menu
	 */
	public JMenu createDiskImageMenu(String propertyKey, String mnemonic) {
		var menu = new JMenu(Utility.getMessage(propertyKey));
		menu.setMnemonic(mnemonic.charAt(0));
		var listener = createDiskImageMenuActionListener();
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_NEW, 'n', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_LOAD, 'l', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_SHOWBAM, 'b', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_UNLOAD, 'u', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_COPYFILE, 'c', listener);
		menu.addSeparator();
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_RENAMEDISK, 'r', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_RENAMEFILE, 'f', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_DELETEFILE, 'd', listener);
		menu.addSeparator();
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_VIEWTEXT,  't', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_VIEWHEX,   'h', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_VIEWBASIC, 'a', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_VIEWIMAGE, 'g', listener);
		menu.addSeparator();
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_PRINTDIR, 'p', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_MD5, '5', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_COMPARE, 'o', listener);
		GuiHelper.addMenuItem(menu, Resources.DROID64_MENU_DISK_MIRROR, 'm', listener);
		menu.addMenuListener(new MenuListener() {
			@Override
			public void menuSelected(MenuEvent e) {
				updateMenuItems(menu.getMenuComponents());
			}

			@Override
			public void menuDeselected(MenuEvent e) { /* Not used */ }

			@Override
			public void menuCanceled(MenuEvent e) { /* Not used */ }
		});
		return menu;
	}

	private void printDir() {
		String title;
		List<String> lines;
		if (imageLoaded) {
			title = diskImage.getFile().getName();
			mainPanel.appendConsole("Print image "+ diskImage.getFile());
			lines = imageDirLines();
		} else if (archiveLoaded) {
			title = currentImagePath.getName();
			mainPanel.appendConsole("Print zip file " + currentImagePath);
			lines = tableDirLines(entry -> PARENT_DIR.equals(entry.getName()) ? null
					: String.format("%8d %-20s\t %s", entry.getLength(), entry.getName(), entry.getFlags()));
		} else {
			title = directory.getName();
			mainPanel.appendConsole("Print directory "+ directory);
			lines = tableDirLines(entry -> String.format("%s\t %8d\t %s", entry.getFlags(), entry.getLength(), entry.getName()));
		}
		try {
			var job = PrinterJob.getPrinterJob();
			job.setPageable(new PrintPageable(lines.toArray(new String[lines.size()]), title, imageLoaded, true, mainPanel));
			if (job.printDialog()) {
				job.print();
			}
		} catch (Exception | OutOfMemoryError e) { // NOSONAR
			GuiHelper.showException(mainPanel.getParent(), e, "Failed to print.");
		}
	}

	private List<String> imageDirLines() {
		var lines = new ArrayList<String>();
		lines.add(String.format("0 \"%-16s\" %-5s", diskImage.getBam().getDiskName(), diskImage.getBam().getDiskId()));
		for (var i=0; i < diskImage.getFilesUsedCount(); i++) {
			CbmFile file = diskImage.getCbmFile(i);
			if (file instanceof CpmFile) {
				lines.add(((CpmFile)file).asDirString());
			} else {
				lines.add(file.asDirString());
			}
		}
		return lines;
	}

	/** One line per entry in the table. The format returns null for an entry which is not printed. */
	private List<String> tableDirLines(Function<DirEntry, String> format) {
		var lines = new ArrayList<String>();
		DirEntry entry;
		for (int i = 0; (entry = tableModel.getDirEntry(i)) != null; i++) {
			var row = format.apply(entry);
			if (row != null) {
				lines.add(row);
			}
		}
		return lines;
	}

	/**
	 * @return number of rows
	 */
	public int getRowHeight() {
		return rowHeight;
	}

	/**
	 * @param i height of rows
	 */
	public void setRowHeight(int i) {
		rowHeight = i;
		table.setRowHeight(rowHeight);
		table.revalidate();
	}

	public void setDirectory(File dir) {
		currentDirEntry = getDirEntry(dir);
		this.directory = dir;
	}

	public boolean isImageLoaded() {
		return imageLoaded;
	}

	public static DirEntry getDirEntry(File file) {
		var it = file.toPath().normalize().iterator();
		DirEntry leaf = null;
		DirEntry c = null;
		while (it.hasNext()) {
			var d = it.next();
			var de = new DirEntry(d.toFile(), 0, null);
			if (c != null) {
				c.setParent(de);
			} 
			if (leaf == null) {
				leaf =  de;
			}
			c = de;
		}
		return leaf;
	}
	
	
	/**
	 * @return true when files can be added, renamed and deleted here: in a writable image, or in a folder of the file
	 * system, but not in an archive or a read-only image
	 */
	public boolean canWriteFiles() {
		return isFileWritableImageLoaded() || (!imageLoaded && !archiveLoaded);
	}

	/**
	 * @return true when files can be copied to the other panel: where it can write files, and from the partitions
	 * of a hard disk to the partitions of another one
	 */
	public boolean canCopyToOther() {
		return otherDiskPanel != null && (otherDiskPanel.canWriteFiles() || (isPartitionListLoaded() && otherDiskPanel.isPartitionListLoaded()));
	}

	/** @return true when the partitions of a hard disk are shown */
	private boolean isPartitionListLoaded() {
		return imageLoaded && !archiveLoaded && diskImage != null && diskImage.isPartitionList();
	}

	/**
	 * @return true when an image is open which files can be added to, renamed in and deleted from: also CP/M and
	 * ADF disks, which are read-only for the rest
	 */
	private boolean isFileWritableImageLoaded() {
		return imageLoaded && !archiveLoaded && diskImage != null && diskImage.isFileWritable();
	}

	/** @return true when the name of the open disk can be changed: a writable image, or an ADF disk */
	public boolean canRenameDisk() {
		return isWritableImageLoaded() || (isFileWritableImageLoaded() && hasLongNames(diskImage));
	}

	/**
	 * Like the buttons for the active panel, the items of the menus of this panel can only be used where they work.
	 * @param actionKey the resource key of a menu item
	 * @return true when the menu item can be used now
	 */
	protected boolean isMenuActionEnabled(String actionKey) {
		switch (actionKey) {
		case Resources.DROID64_MENU_DISK_SHOWBAM:
			return hasBam();
		case Resources.DROID64_MENU_DISK_COPYFILE:
			return canCopyToOther();
		case Resources.DROID64_MENU_DISK_COMPARE:
			return !getCompareEntries().isEmpty();
		case Resources.DROID64_MENU_DISK_RENAMEDISK:
			return canRenameDisk();
		case Resources.DROID64_MENU_DISK_RENAMEFILE:
		case Resources.DROID64_MENU_DISK_DELETEFILE:
			return canWriteFiles();
		default:
			return true;
		}
	}

	/** Enable the items of a menu which can be used now, when it is shown */
	private void updateMenuItems(java.awt.Component[] items) {
		for (var item : items) {
			if (item instanceof JMenuItem && !(item instanceof JMenu)) {
				var menuItem = (JMenuItem) item;
				menuItem.setEnabled(isMenuActionEnabled(menuItem.getActionCommand()));
			}
		}
	}

	public boolean isWritableImageLoaded() {
		if (imageLoaded && !archiveLoaded && diskImage != null && !diskImage.isCpmImage()) {
			return !diskImage.getImageFormat().isReadonly();
		} else {
			return false;
		}
	}

	public File getDirectory() {
		return directory;
	}

	public void moveFile(final boolean upwards) {
		if (archiveLoaded) {
			mainPanel.appendConsole("Error: files can't be moved in zip file.");
			return;
		} else if (!imageLoaded) {
			mainPanel.appendConsole(Utility.getMessage(Resources.DROID64_ERROR_NOIMAGEMOUNTED));
			return;
		}
		int newPos = -1;
		for (var i = 0; i < table.getRowCount(); i++) {
			int pos = table.isRowSelected(i) ? findMovePosition(i, upwards) : -1;
			if (pos >= 0) {
				var cbmFile1 = new CbmFile(diskImage.getCbmFile(i));
				var cbmFile2 = new CbmFile(diskImage.getCbmFile(pos));
				diskImage.switchFileLocations(cbmFile1, cbmFile2);
				diskImage.readDirectory();
				newPos = pos;
			}
		}
		if (newPos >= 0) {
			diskImage.save();
		}
		reloadDiskImage(true);
		if (newPos >= 0) {
			table.setRowSelectionInterval(newPos, newPos);
		}
	}

	/**
	 * @return the nearest file which is not scratched, before or after the row, or -1 when there is none.
	 */
	private int findMovePosition(int row, boolean upwards) {
		if (upwards) {
			for (var j = row - 1; j >= 0; j--) {
				if (!diskImage.getCbmFile(j).isFileScratched()) {
					return j;
				}
			}
		} else if (row < table.getRowCount() - 1) {
			for (var j = row + 1; j < diskImage.getFilesUsedCount(); j++) {
				if (!diskImage.getCbmFile(j).isFileScratched()) {
					return j;
				}
			}
		}
		return -1;
	}

	public void sortFiles() {
		if (archiveLoaded) {
			mainPanel.appendConsole("Error: files can't be sorted in zip file.");
			return;
		} else if (!imageLoaded) {
			mainPanel.appendConsole(Utility.getMessage(Resources.DROID64_ERROR_NOIMAGEMOUNTED));
			return;
		}
		int rowCount =  table.getRowCount();
		boolean swapped = true;
		for (var i = 0; i < (rowCount - 1) && swapped; i++) {
			swapped = false;
			for (int j = 0; j < (rowCount - i - 1); j++) {
				var cbmFile1 = diskImage.getCbmFile(j);
				var cbmFile2 = diskImage.getCbmFile(j + 1);
				if (cbmFile1.compareTo(cbmFile2) > 0) {
					diskImage.setCbmFile(j, cbmFile2);
					diskImage.setCbmFile(j + 1, cbmFile1);
					diskImage.switchFileLocations(cbmFile1, cbmFile2);
					swapped = true;
					diskImage.readDirectory();
				}
			}
		}
		diskImage.save();
		reloadDiskImage(true);
	}

	public List<ValidationError> repairValidationErrors(List<ValidationError.Error> repairList) {
		if (!imageLoaded) {
			return new ArrayList<>();
		}
		diskImage.validate(repairList);
		diskImage.save();
		reloadDiskImage(true);
		return diskImage.getValidationErrorList();
	}

	public DiskImageType getDiskImageType() {
		return imageLoaded ? diskImage.getDiskImageType() : DiskImageType.UNDEFINED;
	}

	public boolean hasBam() {
		return imageLoaded && diskImage != null && diskImage.hasBam();
	}

	public boolean supportsDirectories() {
		return !imageLoaded && !archiveLoaded || (diskImage != null && diskImage.supportsDirectories());
	}

	public int getImageLength() {
		return diskImage!=null ? diskImage.size() : -1;
	}

	public boolean hasArchiveLoaded() {
	    return archiveLoaded;
}

	/**
	 * Write files of the disk image to a new temporary folder, with the names the copy button gives them. The files
	 * are deleted when DroiD64 exits.
	 * @param rows the rows of the files
	 * @return the files which could be written
	 */
	protected List<File> exportFiles(int[] rows) {
		var files = new ArrayList<File>();
		var dir = createExportDirectory();
		if (dir.isEmpty()) {
			return files;
		}
		for (var row : rows) {
			var cbmFile = diskImage.getCbmFile(row);
			if (cbmFile != null && !cbmFile.isFileScratched()) {
				exportFile(row, cbmFile, dir.get()).ifPresent(files::add);
			}
		}
		return files;
	}

	/**
	 * Write files and folders of the archive to a new temporary folder, with their names in the archive. A folder is
	 * written with all its files and folders. The files are deleted when DroiD64 exits. It runs when the files are
	 * dropped, which can be on another thread than the one of the window.
	 * @param rows the rows of the files and folders
	 * @return the files and folders which could be written
	 */
	protected List<File> exportArchiveFiles(int[] rows) {
		var files = new ArrayList<File>();
		var dir = createExportDirectory();
		if (dir.isEmpty()) {
			return files;
		}
		var listing = archiveListing;
		var cancelled = new AtomicBoolean();
		for (var row : rows) {
			var entry = tableModel.getDirEntry(row);
			if (entry != null) {
				exportArchiveEntry(listing, entry, dir.get(), cancelled).ifPresent(files::add);
			}
			if (cancelled.get()) {
				break;
			}
		}
		return files;
	}

	/**
	 * Write a file of the archive in the folder, or a folder of the archive with its files and folders.
	 * @param listing the listing which the entry is in
	 * @param cancelled set when a download from an FTP server was cancelled, which stops the rest
	 * @return the file or folder, or empty when it couldn't be written, which is written to the console. A folder
	 * is there also when some of its files couldn't be written.
	 */
	private Optional<File> exportArchiveEntry(ArchiveListing listing, DirEntry entry, File dir, AtomicBoolean cancelled) {
		var name = entry.getName();
		try {
			var file = uniqueFile(dir, name);
			// An archive can have names like .. which would be outside the folder
			if (!isSafeName(name) || !file.toPath().normalize().startsWith(dir.toPath().normalize())) {
				throw new IOException("the name is not allowed in a folder");
			}
			if (ArchiveListing.isFolder(entry) && listing instanceof FtpListing) {
				// It could be a whole server
				throw new IOException("only files on FTP servers are dragged, not folders");
			} else if (ArchiveListing.isFolder(entry)) {
				Files.createDirectory(file.toPath());
				file.deleteOnExit();
				var folder = listing.openFolder(entry);
				for (var child : folder.getEntries()) {
					exportArchiveEntry(folder, child, file, cancelled);
					if (cancelled.get()) {
						break;
					}
				}
			} else if (entry.isFile()) {
				Files.write(file.toPath(), listing.getData(entry));
				file.deleteOnExit();
			} else {
				throw new IOException("not a file or folder");
			}
			return Optional.of(file);
		} catch (CbmException | IOException | RuntimeException e) {
			if (isCancelled(e)) {
				cancelled.set(true);
			}
			appendConsoleOnWindowThread(NOT_DRAGGED + name + ": " + e.getMessage());
			return Optional.empty();
		}
	}

	/** @return true when the name can be a file in a folder: not empty, . or .., and without a path separator */
	private static boolean isSafeName(String name) {
		return name != null && !name.isEmpty() && !".".equals(name) && !"..".equals(name) && name.indexOf('/') < 0
				&& name.indexOf('\\') < 0 && name.indexOf(File.separatorChar) < 0 && name.indexOf('\0') < 0;
	}

	/** Write to the console, which is only changed on the thread of the window */
	private void appendConsoleOnWindowThread(String message) {
		if (SwingUtilities.isEventDispatchThread()) {
			mainPanel.appendConsole(message);
		} else {
			SwingUtilities.invokeLater(() -> mainPanel.appendConsole(message));
		}
	}

	/** @return a new private temporary folder for files to drag, which is deleted when DroiD64 exits, or empty when it couldn't be made */
	private Optional<File> createExportDirectory() {
		try {
			var dir = createPrivateTempDirectory();
			dir.deleteOnExit();
			return Optional.of(dir);
		} catch (IOException e) {
			mainPanel.appendConsole("Failed to write files to drag: " + e.getMessage());
			return Optional.empty();
		}
	}

	/** @return the file of the row, written in the folder, or nothing when it couldn't be written */
	private Optional<File> exportFile(int row, CbmFile cbmFile, File dir) {
		try {
			// A GEOS file is a CVT file, with its info block and records, and a REL file a .R00 file, with its record length
			var export = diskImage.getExportFile(row);
			var file = uniqueFile(dir, exportFilename(cbmFile, export));
			Files.write(file.toPath(), export.data);
			file.deleteOnExit();
			return Optional.of(file);
		} catch (CbmException | IOException e) {
			mainPanel.appendConsole(NOT_DRAGGED + cbmFile.getName() + ": " + e.getMessage());
			return Optional.empty();
		}
	}

	/**
	 * @return a new folder in the temporary folder, which others can't read or write, as the temporary folder is
	 * shared by all users
	 */
	private static File createPrivateTempDirectory() throws IOException {
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			var ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
			return Files.createTempDirectory("droid64-", ownerOnly).toFile();
		}
		// Elsewhere the temporary folder is the user's own
		return Files.createTempDirectory("droid64-").toFile();
	}

	/**
	 * Files dragged from the other panel and dropped here are copied, like with the copy button, when files can be
	 * written here. A drop on the panel they came from does nothing, and a disk image isn't copied into a disk image.
	 * @param source the panel which the files were dragged from
	 * @return true when they were copied
	 */
	protected boolean dropFromPanel(Object source) {
		if (source != otherDiskPanel || !canWriteFiles()) {
			return false;
		}
		if (imageLoaded && otherDiskPanel.hasSelectedDiskImages()) {
			mainPanel.appendConsole("A disk image can't be copied into a disk image.");
			return false;
		}
		otherDiskPanel.copyFile();
		setActive(true);
		return true;
	}

	/** @return true when a selected file is a disk image, in a folder or an archive */
	private boolean hasSelectedDiskImages() {
		for (var row : table.getSelectedRows()) {
			if (archiveLoaded && !imageLoaded) {
				var entry = tableModel.getDirEntry(row);
				if (entry != null && entry.isImageFile()) {
					return true;
				}
			} else if (!imageLoaded && Setting.isImageFileName(new File(getLocalFilename(row)))) {
				return true;
			}
		}
		return false;
	}

	/** @return a file in the folder with the name, or with a number after the name when there is one already */
	private static File uniqueFile(File dir, String name) {
		var file = new File(dir, name);
		int dot = name.lastIndexOf('.');
		for (int n = 2; file.exists(); n++) {
			file = new File(dir, dot > 0 ? name.substring(0, dot) + "_" + n + name.substring(dot) : name + "_" + n);
		}
		return file;
	}

	/** Drag and drop handler class */
	private class MyTransferHandler extends TransferHandler {

		private static final long serialVersionUID = 1L;

		@Override
		public int getSourceActions(JComponent c) {
			return DnDConstants.ACTION_COPY;
		}

		public DropTarget getDropTarget(DiskPanel diskPanel) {
			return new DropTarget() {
				private static final long serialVersionUID = 1L;
				@Override
				public synchronized void drop(DropTargetDropEvent event) {
					try {
						handleDropEvent(diskPanel, event);
					} catch (Exception e) {	//NOSONAR
						mainPanel.appendConsole("Failed to open dropped item.\n"+e.getMessage()+'\n');
					}
				}
			};
		}

		@Override
		public Transferable createTransferable(JComponent comp) {
			var dropTable = (JTable) comp;
			if (archiveLoaded && !imageLoaded) {
				// The files of the archive or FTP server are written to temporary files when they are dropped on the
				// desktop or in a file manager, but not when they are dropped on the other panel, which copies them. A
				// text editor gets the listing. Java asks for the files of a drop on the thread of the window, where
				// downloads show their progress and can be cancelled.
				int[] rows = dropTable.getSelectedRows();
				return new FileListTransferable(() -> exportArchiveFiles(rows), getSelectedAsString(dropTable), DiskPanel.this);
			} else if (!imageLoaded) {
				// Local files are offered as a file list, so they can be dropped on the desktop or a file manager
				var files = new ArrayList<File>();
				for (var row : dropTable.getSelectedRows()) {
					var file = new File(getLocalFilename(row));
					if (file.isFile()) {
						files.add(file);
					}
				}
				// Files in an archive can be dragged to the other panel, which copies them
				return files.isEmpty() && !archiveLoaded ? null : new FileListTransferable(files, null, DiskPanel.this);
			} else {
				// The files of the image are written to temporary files, to be dropped on the desktop or in a file
				// manager. A text editor gets the directory listing.
				return new FileListTransferable(exportFiles(dropTable.getSelectedRows()), getSelectedAsString(dropTable), DiskPanel.this);
			}
		}

		@Override
		public boolean canImport(TransferHandler.TransferSupport info) {
			return true;
		}

		private String getSelectedAsString(JTable table) {
			var b = new StringBuilder();
			if (imageLoaded) {
				b.append(String.format("%s \"%-16s\" %s%n",
						diskImage.getBam().getDiskDosType(), diskImage.getBam().getDiskName(), diskImage.getBam().getDiskId()));
			}
			for (int row = 0; row < table.getRowCount(); row++) {
				if (table.isRowSelected(row)) {
					b.append(rowAsString(table, row)).append('\n');
				}
			}
			if (imageLoaded) {
				b.append(diskImage.getBlocksFree()).append(" BLOCKS FREE.\n");
			}
			return b.toString();
		}

		private String rowAsString(JTable table, int row) {
			if (imageLoaded) {
				return diskImage.getCbmFile(row).asDirString();
			}
			var b = new StringBuilder();
			for (int c=0; c<table.getColumnCount(); c++) {
				if (c > 0) {
					b.append('\t');
				}
				b.append(table.getValueAt(row, c));
			}
			return b.toString();
		}

		private void handleDropEvent(final DiskPanel diskPanel, DropTargetDropEvent event) throws UnsupportedFlavorException, IOException {
			if (FtpProgressRunner.isBusy()) {
				// Nothing else is opened while an FTP transfer runs
				event.rejectDrop();
				return;
			}
			var trans = event.getTransferable();
			if (trans.isDataFlavorSupported(FileListTransferable.SOURCE_PANEL_FLAVOR)) {
				// Files dragged from a panel are copied, like with the copy button
				event.acceptDrop(DnDConstants.ACTION_COPY);
				event.dropComplete(dropFromPanel(trans.getTransferData(FileListTransferable.SOURCE_PANEL_FLAVOR)));
				return;
			}
			if (trans.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
				mainPanel.appendConsole("Dropped file list: \n");
				event.acceptDrop(DnDConstants.ACTION_COPY);
				@SuppressWarnings("unchecked")
				var fileList = (List<File>) trans.getTransferData(DataFlavor.javaFileListFlavor);
				var question = new OverwriteQuestion(mainPanel.getParent(), fileList.size() > 1);
				for (var file : fileList) {
					mainPanel.appendConsole("Dropped file "+file+'\n');
					doubleClickedLocalfile(file, -1, question);
					diskPanel.setActive(true);
				}
			} else if (trans.isDataFlavorSupported(DataFlavor.imageFlavor)) {
				mainPanel.appendConsole("Dropped image\n");
				event.acceptDrop(DnDConstants.ACTION_COPY);
				var img = (Image) trans.getTransferData(DataFlavor.imageFlavor);
				new ViewImagePanel("Image", mainPanel).show(img, "image");
			} else if (trans.isDataFlavorSupported(DataFlavor.stringFlavor)) {
				event.acceptDrop(DnDConstants.ACTION_COPY);
				var s = (String) trans.getTransferData(DataFlavor.stringFlavor);
				doubleClickedLocalfile(new File(s), -1);
				diskPanel.setActive(true);
				mainPanel.appendConsole("Dropped string: "+s+"\n");
				new TextViewPanel(mainPanel).show(s, "string", "string", "text/text");
			} else {
				mainPanel.appendConsole("Unsupported drop type.\n");
			}
		}
	}

}
