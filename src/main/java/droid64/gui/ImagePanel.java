package droid64.gui;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

import droid64.d64.Utility;

/**
 * Shows an image, which the mouse wheel zooms around the mouse pointer. When the image is larger than the scroll pane
 * it is in, dragging it with a mouse button held moves it.
 */
public class ImagePanel extends JPanel {
	private static final long serialVersionUID = 1L;
	/** The smallest and largest zoom */
	static final double MIN_SCALE = 0.05;
	static final double MAX_SCALE = 16.0;
	/** The property of the zoom, which listeners get when it changes */
	public static final String SCALE_PROPERTY = "scale";
	/** The zoom of a step of the mouse wheel */
	private static final double WHEEL_STEP = 0.05;

	private transient BufferedImage image;
	private String name;
	private double scale = 1.0;
	private Dimension dimension = new Dimension(0,0);
	/**
	 * Copies of a large image at half the size, a quarter and so on, to draw it zoomed out from the nearest one, which
	 * looks smoother than from the image itself. Empty when the image is small, or the heap has no room for them.
	 */
	private transient List<BufferedImage> halves = List.of();
	/** Images with more pixels get halved copies */
	static final long HALVES_FROM_PIXELS = 4_000_000L;
	/** The halving stops at this width or height */
	private static final int SMALLEST_HALF = 256;
	/** Where a drag started on the screen, and the view position then, or null when nothing is dragged */
	private Point dragStart;
	private Point viewStart;

	public ImagePanel() {
		image = new BufferedImage(320, 200, BufferedImage.TYPE_INT_RGB);
		name = "";
		init(new Dimension(320, 200));
	}

	public ImagePanel(CbmPicture picture) throws IOException {
		var bufImage = picture.getImage();
		this.image = picture.getImage();
		this.name = picture.getName();
		init( new Dimension(bufImage.getWidth(), bufImage.getHeight()));
		makeHalves(Utility.getAvailableHeap((long) image.getWidth() * image.getHeight() * 4 / 3 * 2));
	}

	private void init(Dimension dim) {
		setSize(dim);
		setMinimumSize(dim);
		setPreferredSize(dim);
		addMouseWheelListener(ev -> zoom(scale - ev.getPreciseWheelRotation() * WHEEL_STEP, ev.getPoint()));
		var drag = new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent ev) {
				var viewport = getViewport();
				if (viewport != null) {
					// On the screen, as the panel moves while it is dragged
					dragStart = ev.getLocationOnScreen();
					viewStart = viewport.getViewPosition();
				}
			}

			@Override
			public void mouseDragged(MouseEvent ev) {
				var viewport = getViewport();
				if (dragStart != null && viewport != null) {
					setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
					var at = ev.getLocationOnScreen();
					moveView(viewport, viewStart.x - (at.x - dragStart.x), viewStart.y - (at.y - dragStart.y));
				}
			}

			@Override
			public void mouseReleased(MouseEvent ev) {
				dragStart = null;
				setCursor(Cursor.getDefaultCursor());
			}
		};
		addMouseListener(drag);
		addMouseMotionListener(drag);
	}

	/**
	 * Zoom the image, and keep the pixel at the point where it is in the scroll pane.
	 * @param newScale the zoom, which is kept within {@link #MIN_SCALE} and {@link #MAX_SCALE}
	 * @param at a point in this panel
	 */
	void zoom(double newScale, Point at) {
		double zoom = Math.max(Math.min(newScale, MAX_SCALE), MIN_SCALE);
		if (zoom == scale || image == null) {
			return;
		}
		var viewport = getViewport();
		var inViewport = viewport != null ? SwingUtilities.convertPoint(this, at, viewport) : null;
		double imageX = at.x / scale;
		double imageY = at.y / scale;
		double old = scale;
		scale = zoom;
		updateSize();
		if (viewport != null) {
			// Lay out the new size now, to know where the pixel is
			viewport.getParent().validate();
			var pixel = SwingUtilities.convertPoint(this, (int) Math.round(imageX * scale), (int) Math.round(imageY * scale), viewport.getView());
			moveView(viewport, pixel.x - inViewport.x, pixel.y - inViewport.y);
		}
		repaint();
		firePropertyChange(SCALE_PROPERTY, old, scale);
	}

	/**
	 * Zoom the image around the middle of the part which is shown.
	 * @param newScale the zoom, which is kept within {@link #MIN_SCALE} and {@link #MAX_SCALE}
	 */
	public void zoomAtCenter(double newScale) {
		var visible = getVisibleRect();
		var at = visible.isEmpty() ? new Point(0, 0) : new Point(visible.x + visible.width / 2, visible.y + visible.height / 2);
		zoom(newScale, at);
	}

	/** Move the view of the scroll pane to the position, but not past the edges of the image */
	private static void moveView(JViewport viewport, int x, int y) {
		var view = viewport.getViewSize();
		var extent = viewport.getExtentSize();
		viewport.setViewPosition(new Point(Math.max(0, Math.min(x, view.width - extent.width)), Math.max(0, Math.min(y, view.height - extent.height))));
	}

	/** @return the viewport of the scroll pane which the panel is in, or null when it isn't in one */
	private JViewport getViewport() {
		return (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, this);
	}

	/** @return the zoom, 1.0 for the size of the image */
	public double getScale() {
		return scale;
	}

	/**
	 * Zoom out a large image, so it fits in the size. Smaller images are shown at their size.
	 * @param max the largest size of the image on the screen
	 */
	public void fitTo(Dimension max) {
		if (image != null && max.width > 0 && max.height > 0) {
			double fit = Math.min(1.0, Math.min((double) max.width / image.getWidth(), (double) max.height / image.getHeight()));
			double old = scale;
			scale = Math.max(fit, MIN_SCALE);
			updateSize();
			firePropertyChange(SCALE_PROPERTY, old, scale);
		}
	}

	/**
	 * Draw the image at the zoom. Only the part which is shown is scaled, so a large photo zoomed in needs no more
	 * memory. Enlarged, each pixel is a sharp block, like pixels of the C64. Smaller, the pixels are blended.
	 */
	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		if (image == null) {
			return;
		}
		var g2 = (Graphics2D) g.create();
		try {
			g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale >= 1.0
					? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g2.drawImage(getSource(), 0, 0, getScaledWidth(), getScaledHeight(), this);
		} finally {
			g2.dispose();
		}
	}

	/** @return the image, or the smallest halved copy which is still at least as large as the image at the zoom */
	private BufferedImage getSource() {
		var source = image;
		double size = 1.0;
		for (var half : halves) {
			size /= 2;
			if (size < scale) {
				break;
			}
			source = half;
		}
		return source;
	}

	/**
	 * Make halved copies of a large image, when the heap has room for them: twice what they need, which is a third
	 * of the image at 4 bytes for each pixel.
	 * @param heap the bytes of heap which can be used
	 */
	void makeHalves(long heap) {
		halves = List.of();
		long pixels = (long) image.getWidth() * image.getHeight();
		if (pixels <= HALVES_FROM_PIXELS || pixels * 4 / 3 * 2 > heap) {
			return;
		}
		var list = new ArrayList<BufferedImage>();
		var source = image;
		// Transparent parts stay transparent
		int type = image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
		while (source.getWidth() / 2 >= SMALLEST_HALF && source.getHeight() / 2 >= SMALLEST_HALF) {
			var half = new BufferedImage(source.getWidth() / 2, source.getHeight() / 2, type);
			var g = half.createGraphics();
			// At half the size, each pixel is the average of four
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.drawImage(source, 0, 0, half.getWidth(), half.getHeight(), null);
			g.dispose();
			list.add(half);
			source = half;
		}
		halves = List.copyOf(list);
	}

	/** @return the halved copies, the largest first */
	List<BufferedImage> getHalves() {
		return halves;
	}

	private int getScaledWidth() {
		return Math.max(1, (int) Math.round(image.getWidth() * scale));
	}

	private int getScaledHeight() {
		return Math.max(1, (int) Math.round(image.getHeight() * scale));
	}

	public void setImage(CbmPicture picture) throws IOException {
		if (picture != null) {
			var img = picture.getImage();
			this.image = img;
			this.name = picture.getName();
			update();
		}
	}

	public void setImage(Image img, String name) {
		this.name = name;
		dimension.setSize(img.getWidth(null), img.getHeight(null));

		if (img instanceof BufferedImage) {
			image = (BufferedImage) img;
		} else {
			image = new BufferedImage(dimension.width, dimension.height, BufferedImage.TYPE_INT_ARGB);
			var bGr = image.createGraphics();
			bGr.drawImage(img, 0, 0, null);
			bGr.dispose();
		}
		update();
	}

	private void update() {
		if (image == null) {
			return;
		}
		makeHalves(Utility.getAvailableHeap((long) image.getWidth() * image.getHeight() * 4 / 3 * 2));
		updateSize();
		repaint();
	}

	/** Set the size of the panel to the image at the zoom, which the scroll pane scrolls */
	private void updateSize() {
		var dim = new Dimension(getScaledWidth(), getScaledHeight());
		setSize(dim);
		setMinimumSize(dim);
		setPreferredSize(dim);
		revalidate();
	}

	@Override
	public String getName() {
		return name;
	}

	public BufferedImage getImage() {
		return this.image;
	}
}
