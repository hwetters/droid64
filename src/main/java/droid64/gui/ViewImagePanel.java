package droid64.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.WindowConstants;

/**<pre style='font-family:sans-serif;'>
 * Created on 2015-Oct-15
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2015 Henrik Wetterström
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
 *   http://droid64.sourceforge.net
 *
 * @author Henrik
 * </pre>
 */
public class ViewImagePanel extends JPanel {

	private static final long serialVersionUID = 1L;
	private final MainPanel mainPanel;
	private final ImagePanel imgPanel = new ImagePanel();
	private final String title;
	private final JButton closeButton = new JButton("Close");
	/** The zoom in percent, which can be chosen, or typed */
	private final JComboBox<String> zoomBox = new JComboBox<>(new String[] { "25%", "50%", "75%", "100%", "125%", "150%", "175%", "200%", "250%" });
	/** True while the zoom box is set to the zoom of the image, which is not a choice of the user */
	private boolean showingZoom;
	private JDialog dialog;
	private List<byte[]> dataList;
	private List<String> nameList;
	private int currentIndex = 0;

	public ViewImagePanel(String title, MainPanel mainPanel) {
		this.mainPanel = mainPanel;
		this.title = title;
		this.dialog = new JDialog(mainPanel.getParent(), title, true);
		initGUI();
		addHierarchyListener(e -> GuiHelper.hierarchyListenerResizer(SwingUtilities.getWindowAncestor(this)));
	}

	public void show(List<byte[]> dataList, List<String> nameList) throws IOException {
		this.dataList = dataList != null ? dataList : new ArrayList<>();
		this.nameList = nameList != null ? nameList : new ArrayList<>();
		currentIndex = 0;
		showPicture(getNextImage());
		showImage();
	}

	public void show(Image img, String name) {
		setImage(img, name);
		showImage();
	}
	
	private void setImage(Image img, String name) {
		imgPanel.setImage(img, name);
		dialog.setTitle(title);
	}

	private void showImage() {
		closeButton.addActionListener(e -> dialog.dispose());

		dialog.setContentPane(this);
		dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
		fitToScreen();
		dialog.pack();
		dialog.setLocationRelativeTo(mainPanel.getParent());
		dialog.setVisible(true);
	}

	private void initGUI() {
		setLayout(new BorderLayout());
		add(new JScrollPane(drawImagePanel()), BorderLayout.CENTER);

		var printButton = new JButton("Print");
		printButton.setMnemonic('p');
		printButton.setToolTipText("Print");
		printButton.addActionListener(ae -> print(imgPanel));

		var saveButton = new JButton("Save PNG");
		saveButton.setMnemonic('s');
		saveButton.addActionListener(ae -> saveImage(imgPanel));

		var buttonPanel = new JPanel();
		buttonPanel.add(zoomBox);
		buttonPanel.add(printButton);
		buttonPanel.add(saveButton);
		buttonPanel.add(closeButton);
		setupZoomBox();

		add(buttonPanel, BorderLayout.SOUTH);
		
		var handler = new ImageTransferHandler();
		setDropTarget(handler.getDropTarget(this));
		setTransferHandler(handler);
	}

	/**
	 * The zoom box zooms the image around the middle of what is shown, to a chosen or typed percentage, and shows the
	 * zoom of the image, also after the mouse wheel.
	 */
	private void setupZoomBox() {
		zoomBox.setEditable(true);
		zoomBox.setToolTipText("Zoom");
		zoomBox.setPrototypeDisplayValue("1600%");
		zoomBox.addActionListener(e -> {
			if (!showingZoom) {
				zoomTo(String.valueOf(zoomBox.getSelectedItem()));
			}
		});
		imgPanel.addPropertyChangeListener(ImagePanel.SCALE_PROPERTY, e -> showZoom());
		showZoom();
	}

	/** Zoom to a percentage, like 150% or 150. Text which is not one shows the zoom again. */
	void zoomTo(String text) {
		try {
			double percent = Double.parseDouble(text.replace("%", "").trim());
			if (percent > 0) {
				imgPanel.zoomAtCenter(percent / 100);
			}
		} catch (NumberFormatException e) {
			// Not a number
		}
		showZoom();
	}

	/** Show the zoom of the image in the zoom box */
	private void showZoom() {
		showingZoom = true;
		try {
			zoomBox.setSelectedItem(Math.round(imgPanel.getScale() * 100) + "%");
		} finally {
			showingZoom = false;
		}
	}

	/** @return the panel with the image */
	ImagePanel getImagePanel() {
		return imgPanel;
	}

	/** @return the zoom box */
	JComboBox<String> getZoomBox() {
		return zoomBox;
	}

	/** Zoom out an image which is larger than the screen, like a photo, so the window shows all of it */
	private void fitToScreen() {
		if (GraphicsEnvironment.isHeadless()) {
			return;
		}
		var screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
		// Room for the frame of the window and the buttons
		imgPanel.fitTo(new Dimension(screen.width * 9 / 10 - 40, screen.height * 9 / 10 - 120));
	}

	private JPanel drawImagePanel() {
		var panel = new JPanel(new GridBagLayout());
		var gbc = new GridBagConstraints();
		gbc.fill = GridBagConstraints.VERTICAL;
		imgPanel.setBorder(BorderFactory.createLineBorder(Color.BLACK));
		imgPanel.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				clickedImage();
			}
		});
		GuiHelper.addToGridBag(0, 0, 0.0, 0.0, gbc, panel, imgPanel);
		return panel;
	}

	private void clickedImage() {
		try {
			showPicture(getNextImage());
		} catch (IOException e) {
			mainPanel.appendConsole("Failed to get image: " + e.getMessage());
		}
	}

	/**
	 * Show the picture. One which was read with fewer pixels, as the heap has no room for all of them, says so in the
	 * title and the console.
	 */
	private void showPicture(CbmPicture picture) throws IOException {
		imgPanel.setImage(picture);
		dialog.setTitle(title);
		if (picture != null && picture.getSubsampling() > 1) {
			var note = String.format("%s is shown at 1/%d of its size, as the Java heap is too small for all of it. Start DroiD64 with a larger heap, like -Xmx4g.",
					picture.getName(), picture.getSubsampling());
			mainPanel.appendConsole(note);
			dialog.setTitle(title + " (1/" + picture.getSubsampling() + " size, the heap is too small)");
		}
	}

	private void saveImage(ImagePanel imgPanel) {
		try {
			var filename = FileDialogHelper.openTextFileDialog("Save PNG file", null, imgPanel.getName(), true, new String[]{ ".png" });
			if (filename != null) {
				ImageIO.write(imgPanel.getImage(), "png", new File(filename));
			}
		} catch (IOException e) {	//NOSONAR
			mainPanel.appendConsole("Failed to save PNG image.\n"+e.getMessage());
		}
	}

	private CbmPicture getNextImage() {
		if (dataList == null || dataList.isEmpty()) {
			return null;
		}
		currentIndex = currentIndex % dataList.size();
		var data = dataList.get(currentIndex);
		String name = currentIndex < nameList.size() ? nameList.get(currentIndex) : null;
		var cbm = new CbmPicture(data, name);
		currentIndex++;
		return cbm;
	}

	private void print(ImagePanel imgPanel) {
		var job = PrinterJob.getPrinterJob();
		job.setPageable(new PrintPageable(imgPanel.getImage(), imgPanel.getName(), mainPanel));
		if (job.printDialog()) {
			try {
				job.print();
			} catch (PrinterException e) {	//NOSONAR
				mainPanel.appendConsole("Failed to print image.\n"+e.getMessage());
			}
		}
	}

	protected void setDialog(JDialog dialog) {
		this.dialog = dialog;
	}
	
	private class ImageTransferHandler extends TransferHandler {
		private static final long serialVersionUID = 1L;

		@Override
		public int getSourceActions(JComponent c) {
			return DnDConstants.ACTION_COPY;
		}
		
		public DropTarget getDropTarget(ViewImagePanel panel) {
			return new DropTarget() {
				@Override
				public synchronized void drop(DropTargetDropEvent event) {
					try {
						handleDropEvent(panel, event);
					} catch (Exception ex) {
						// ignore
					}
				}
			};
		}
		
		@Override
		public boolean canImport(TransferHandler.TransferSupport info) {
			return true;
		}
		
		private void handleDropEvent(ViewImagePanel panel, DropTargetDropEvent event) throws UnsupportedFlavorException, IOException {
			var trans = event.getTransferable();
			 if (trans.isDataFlavorSupported(DataFlavor.imageFlavor)) {
					event.acceptDrop(DnDConstants.ACTION_COPY);
					var img = (Image) trans.getTransferData(DataFlavor.imageFlavor);
					panel.setImage(img, "");
			 }			
		}
	}

}
