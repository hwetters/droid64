package droid64.gui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JDialog;

import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;

public class ViewImagePanelTest {

	@Test
	public void test() throws IOException {
		var mainMock = Mockito.mock(MainPanel.class);
		var dialogMock = Mockito.mock(JDialog.class);
		var vip = new ViewImagePanel("title", mainMock);
		vip.setDialog(dialogMock);

		vip.show(new ArrayList<byte[]>(), new ArrayList<String>());
		vip.show((List<byte[]>)null, (List<String>)null);
		vip.show(new BufferedImage(4, 8, BufferedImage.TYPE_INT_RGB), "name");
		Mockito.verify(dialogMock, Mockito.times(3)).setTitle("title");
		Mockito.verify(dialogMock, Mockito.times(3)).setVisible(true);
	}

	/** The zoom box zooms to a chosen or typed percentage, and shows the zoom, also after the mouse wheel. */
	@Test
	public void testZoomBox() {
		var vip = new ViewImagePanel("title", Mockito.mock(MainPanel.class));
		vip.setDialog(Mockito.mock(JDialog.class));
		vip.show(new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB), "name");
		var box = vip.getZoomBox();
		var panel = vip.getImagePanel();
		Assert.assertEquals("the size of the image", "100%", box.getSelectedItem());
		Assert.assertEquals("the choices", 9, box.getItemCount());
		box.setSelectedItem("250%");
		Assert.assertEquals("chosen", 2.5, panel.getScale(), 0.0001);
		Assert.assertEquals(new java.awt.Dimension(1000, 750), panel.getPreferredSize());
		vip.zoomTo("75");
		Assert.assertEquals("typed", 0.75, panel.getScale(), 0.0001);
		Assert.assertEquals("75%", box.getSelectedItem());
		vip.zoomTo("lots");
		Assert.assertEquals("not a number", 0.75, panel.getScale(), 0.0001);
		Assert.assertEquals("shows the zoom again", "75%", box.getSelectedItem());
		panel.zoom(1.234, new java.awt.Point(0, 0));
		Assert.assertEquals("like after the mouse wheel", "123%", box.getSelectedItem());
		vip.zoomTo("100000%");
		Assert.assertEquals("the largest", "1600%", box.getSelectedItem());
	}
}
