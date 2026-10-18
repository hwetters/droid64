package droid64.gui;

import javax.swing.JFrame;

import org.junit.Assert;
import org.junit.Test;

public class FontChooserTest {

	@Test
	public void test() {
		var chooser = new FontChooser(new JFrame(), "");
		Assert.assertTrue("components", chooser.getComponentCount() > 0);
	}
}
