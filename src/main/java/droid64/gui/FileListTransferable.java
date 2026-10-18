package droid64.gui;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Transferable of local files, so they can be dragged out to a desktop or file manager.<br>
 * Offers the file list flavor, a text/uri-list (used by X11/Wayland file managers) and plain text: the paths, or a
 * text given for it, like the directory listing of a disk image. Dragged from a panel, it also has the panel, so the
 * other panel copies the files when they are dropped there.
 */
public class FileListTransferable implements Transferable {

	private static final DataFlavor URI_LIST_FLAVOR = createFlavor("text/uri-list;class=java.lang.String");
	/** The panel which the files were dragged from. Only known within DroiD64. */
	public static final DataFlavor SOURCE_PANEL_FLAVOR = createFlavor(DataFlavor.javaJVMLocalObjectMimeType + ";class=droid64.gui.DiskPanel");

	/** Gives the files, the first time they are asked for */
	private final Supplier<List<File>> fileSupplier;
	private List<File> files;
	private final String text;
	private final DiskPanel sourcePanel;

	public FileListTransferable(List<File> files) {
		this(files, null, null);
	}

	/**
	 * @param files the files
	 * @param text the plain text, or null for the paths of the files
	 * @param sourcePanel the panel which the files are dragged from, or null
	 */
	public FileListTransferable(List<File> files, String text, DiskPanel sourcePanel) {
		var copy = List.copyOf(files);
		this.fileSupplier = () -> copy;
		this.text = text;
		this.sourcePanel = sourcePanel;
	}

	/**
	 * Files which are only made when they are asked for, like when they are dropped on the desktop. A drop on a
	 * panel, which copies the files itself, or a text editor which gets the text, doesn't make them.
	 * @param fileSupplier gives the files, once
	 * @param text the plain text
	 * @param sourcePanel the panel which the files are dragged from, or null
	 */
	public FileListTransferable(Supplier<List<File>> fileSupplier, String text, DiskPanel sourcePanel) {
		this.fileSupplier = fileSupplier;
		this.text = text;
		this.sourcePanel = sourcePanel;
	}

	/** @return the files, which are made the first time */
	private synchronized List<File> getFiles() {
		if (files == null) {
			files = List.copyOf(fileSupplier.get());
		}
		return files;
	}

	private static DataFlavor createFlavor(String mimeType) {
		try {
			return new DataFlavor(mimeType);
		} catch (ClassNotFoundException e) {	//NOSONAR
			return null;
		}
	}

	@Override
	public DataFlavor[] getTransferDataFlavors() {
		var flavors = new ArrayList<DataFlavor>();
		flavors.add(DataFlavor.javaFileListFlavor);
		if (URI_LIST_FLAVOR != null) {
			flavors.add(URI_LIST_FLAVOR);
		}
		flavors.add(DataFlavor.stringFlavor);
		if (sourcePanel != null && SOURCE_PANEL_FLAVOR != null) {
			flavors.add(SOURCE_PANEL_FLAVOR);
		}
		return flavors.toArray(new DataFlavor[0]);
	}

	@Override
	public boolean isDataFlavorSupported(DataFlavor flavor) {
		for (var f : getTransferDataFlavors()) {
			if (f.equals(flavor)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
		if (!isDataFlavorSupported(flavor)) {
			throw new UnsupportedFlavorException(flavor);
		} else if (DataFlavor.javaFileListFlavor.equals(flavor)) {
			return getFiles();
		} else if (flavor.equals(URI_LIST_FLAVOR)) {
			return getFiles().stream().map(f -> f.toURI().toString()).collect(Collectors.joining("\r\n", "", "\r\n"));
		} else if (DataFlavor.stringFlavor.equals(flavor)) {
			return text != null ? text : getFiles().stream().map(File::getPath).collect(Collectors.joining("\n"));
		}
		return sourcePanel;
	}
}
