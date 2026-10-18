package droid64.gui;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.IOException;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import org.junit.Assert;
import org.junit.Test;

public class ImagePanelTest {

	@Test
	public void test() throws IOException {
		var imgPanel = new ImagePanel(createCbmPicture());
		imgPanel.setImage(createCbmPicture());
		Assert.assertEquals("name", "TEST", imgPanel.getName());
	}

	/** The wheel zooms the whole image, also past twice its size, and the scroll pane gets its size. */
	@Test
	public void testZoom() throws IOException {
		var imgPanel = new ImagePanel(createCbmPicture());
		var scrollPane = inScrollPane(imgPanel);
		int width = imgPanel.getImage().getWidth();
		int height = imgPanel.getImage().getHeight();
		wheel(imgPanel, -60, new Point(0, 0));
		Assert.assertEquals("zoomed", 4.0, imgPanel.getScale(), 0.001);
		Assert.assertEquals("its size", new Dimension(width * 4, height * 4), imgPanel.getPreferredSize());
		var painted = paint(imgPanel);
		Assert.assertEquals("the whole image", width * 4, painted.getWidth());
		Assert.assertEquals("the last pixel is drawn", imgPanel.getImage().getRGB(width - 1, height - 1) & 0xffffff,
				painted.getRGB(width * 4 - 1, height * 4 - 1) & 0xffffff);
		Assert.assertTrue("can be scrolled", scrollPane.getViewport().getViewSize().width > scrollPane.getViewport().getExtentSize().width);
		wheel(imgPanel, 1000, new Point(0, 0));
		Assert.assertEquals("the smallest", ImagePanel.MIN_SCALE, imgPanel.getScale(), 0.001);
		wheel(imgPanel, -1000, new Point(0, 0));
		Assert.assertEquals("the largest", ImagePanel.MAX_SCALE, imgPanel.getScale(), 0.001);
	}

	/** Enlarged, each pixel is a block of its own color, without colors blended at the edges. */
	@Test
	public void testZoomedPixelsAreSharp() {
		var image = new java.awt.image.BufferedImage(2, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, 0x000000);
		image.setRGB(1, 0, 0xffffff);
		var imgPanel = new ImagePanel();
		imgPanel.setImage(image, "pixels");
		imgPanel.zoom(4.0, new Point(0, 0));
		var scaled = paint(imgPanel);
		for (int x = 0; x < 8; x++) {
			for (int y = 0; y < 4; y++) {
				Assert.assertEquals("pixel " + x + "," + y, x < 4 ? 0x000000 : 0xffffff, scaled.getRGB(x, y) & 0xffffff);
			}
		}
	}

	/** The pixel under the mouse stays under it when zooming. */
	@Test
	public void testZoomAtMouse() throws IOException {
		var imgPanel = new ImagePanel(createCbmPicture());
		var viewport = inScrollPane(imgPanel).getViewport();
		imgPanel.zoom(2.0, new Point(0, 0));
		// The pixel 100,50 of the image is at 200,100 in the panel
		var at = new Point(200, 100);
		var before = SwingUtilities.convertPoint(imgPanel, at, viewport);
		imgPanel.zoom(4.0, at);
		var after = SwingUtilities.convertPoint(imgPanel, new Point(400, 200), viewport);
		Assert.assertEquals("at the same place in the scroll pane", before, after);
	}

	/** Dragging with a mouse button held moves the image, but not past its edges. */
	@Test
	public void testDragMovesImage() throws IOException {
		var imgPanel = new ImagePanel(createCbmPicture());
		var viewport = inScrollPane(imgPanel).getViewport();
		imgPanel.zoom(4.0, new Point(0, 0));
		viewport.setViewPosition(new Point(300, 200));
		mouse(imgPanel, MouseEvent.MOUSE_PRESSED, 500, 500);
		mouse(imgPanel, MouseEvent.MOUSE_DRAGGED, 460, 470);
		Assert.assertEquals("moved with the mouse", new Point(340, 230), viewport.getViewPosition());
		Assert.assertEquals("move cursor", Cursor.MOVE_CURSOR, imgPanel.getCursor().getType());
		mouse(imgPanel, MouseEvent.MOUSE_DRAGGED, 2000, 2000);
		Assert.assertEquals("not past the top left", new Point(0, 0), viewport.getViewPosition());
		mouse(imgPanel, MouseEvent.MOUSE_DRAGGED, -5000, -5000);
		var view = viewport.getViewSize();
		var extent = viewport.getExtentSize();
		Assert.assertEquals("not past the bottom right", new Point(view.width - extent.width, view.height - extent.height), viewport.getViewPosition());
		mouse(imgPanel, MouseEvent.MOUSE_RELEASED, -5000, -5000);
		Assert.assertEquals("cursor again", Cursor.DEFAULT_CURSOR, imgPanel.getCursor().getType());
		mouse(imgPanel, MouseEvent.MOUSE_DRAGGED, 0, 0);
		Assert.assertEquals("not dragged after the release", new Point(view.width - extent.width, view.height - extent.height), viewport.getViewPosition());
	}

	/**
	 * A large image, like a photo, is zoomed out to fit, and zoomed in without a copy of the whole image at the zoom,
	 * which would not fit in memory.
	 */
	@Test
	public void testLargeImage() {
		var photo = new java.awt.image.BufferedImage(6000, 4000, java.awt.image.BufferedImage.TYPE_INT_RGB);
		photo.setRGB(5999, 3999, 0x123456);
		var imgPanel = new ImagePanel();
		imgPanel.setImage(photo, "photo");
		imgPanel.fitTo(new Dimension(1200, 1000));
		Assert.assertEquals("fits the width", 0.2, imgPanel.getScale(), 0.0001);
		Assert.assertEquals(new Dimension(1200, 800), imgPanel.getPreferredSize());
		var viewport = inScrollPane(imgPanel).getViewport();
		imgPanel.zoom(ImagePanel.MAX_SCALE, new Point(0, 0));
		Assert.assertEquals(new Dimension(96000, 64000), imgPanel.getPreferredSize());
		// Only the part in the scroll pane is drawn: the last pixel of the photo, at the bottom right
		viewport.setViewPosition(new Point(96000 - 300, 64000 - 200));
		var shown = new java.awt.image.BufferedImage(300, 200, java.awt.image.BufferedImage.TYPE_INT_RGB);
		var g = shown.createGraphics();
		g.translate(-(96000 - 300), -(64000 - 200));
		g.setClip(96000 - 300, 64000 - 200, 300, 200);
		imgPanel.paint(g);
		g.dispose();
		Assert.assertEquals("a block of the last pixel", 0x123456, shown.getRGB(299, 199) & 0xffffff);
		Assert.assertEquals("a block of the last pixel", 0x123456, shown.getRGB(300 - 16, 200 - 16) & 0xffffff);
		Assert.assertEquals("the pixel before it", 0, shown.getRGB(300 - 17, 199) & 0xffffff);
		imgPanel.fitTo(new Dimension(8000, 8000));
		Assert.assertEquals("smaller images at their size", 1.0, imgPanel.getScale(), 0.0001);
	}

	/**
	 * A large image gets halved copies when the heap has room for them, which it is drawn from zoomed out: smooth, where
	 * drawing from the image itself picks single pixels. A small image, or a small heap, gets none.
	 */
	@Test
	public void testHalvedCopies() {
		// Stripes 1 pixel wide, which average to grey
		var stripes = new java.awt.image.BufferedImage(2400, 2400, java.awt.image.BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < stripes.getWidth(); x += 2) {
			for (int y = 0; y < stripes.getHeight(); y++) {
				stripes.setRGB(x, y, 0xffffff);
			}
		}
		var imgPanel = new ImagePanel();
		imgPanel.setImage(stripes, "stripes");
		imgPanel.makeHalves(1L << 30);
		Assert.assertEquals("1200, 600 and 300 wide", 3, imgPanel.getHalves().size());
		Assert.assertEquals(1200, imgPanel.getHalves().get(0).getWidth());
		imgPanel.zoom(0.13, new Point(0, 0));
		int grey = paint(imgPanel).getRGB(100, 100) & 0xff;
		Assert.assertTrue("smooth: " + grey, grey > 90 && grey < 165);
		imgPanel.makeHalves(1000);
		Assert.assertTrue("no room in the heap", imgPanel.getHalves().isEmpty());
		var small = new ImagePanel();
		small.setImage(new java.awt.image.BufferedImage(320, 200, java.awt.image.BufferedImage.TYPE_INT_RGB), "small");
		small.makeHalves(1L << 30);
		Assert.assertTrue("not for a small image", small.getHalves().isEmpty());
	}

	/** @return the panel painted at its size */
	private static java.awt.image.BufferedImage paint(ImagePanel imgPanel) {
		var size = imgPanel.getPreferredSize();
		imgPanel.setSize(size);
		var painted = new java.awt.image.BufferedImage(size.width, size.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
		var g = painted.createGraphics();
		imgPanel.paint(g);
		g.dispose();
		return painted;
	}

	/** @return a scroll pane with the panel, like in the image viewer */
	private static JScrollPane inScrollPane(ImagePanel imgPanel) {
		var panel = new JPanel(new GridBagLayout());
		panel.add(imgPanel, new GridBagConstraints());
		var scrollPane = new JScrollPane(panel);
		scrollPane.setSize(300, 200);
		scrollPane.validate();
		return scrollPane;
	}

	private static void wheel(ImagePanel imgPanel, int rotation, Point at) {
		var event = new MouseWheelEvent(imgPanel, MouseEvent.MOUSE_WHEEL, 0, 0, at.x, at.y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, rotation);
		for (var listener : imgPanel.getMouseWheelListeners()) {
			listener.mouseWheelMoved(event);
		}
	}

	/** Send a mouse event at the point on the screen */
	private static void mouse(ImagePanel imgPanel, int id, int screenX, int screenY) {
		var event = new MouseEvent(imgPanel, id, 0, id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.BUTTON1_DOWN_MASK : 0, 0, 0, screenX, screenY, 1, false, MouseEvent.BUTTON1);
		for (var listener : imgPanel.getMouseListeners()) {
			if (id == MouseEvent.MOUSE_PRESSED) {
				listener.mousePressed(event);
			} else if (id == MouseEvent.MOUSE_RELEASED) {
				listener.mouseReleased(event);
			}
		}
		if (id == MouseEvent.MOUSE_DRAGGED) {
			for (var listener : imgPanel.getMouseMotionListeners()) {
				listener.mouseDragged(event);
			}
		}
	}

	private CbmPicture createCbmPicture() {
		var bytes = new byte[10003];
		for (int i = 0; i < bytes.length; i++) {
			bytes[i] = (byte) i;
		}
		return new CbmPicture(bytes, "TEST");
	}
}
