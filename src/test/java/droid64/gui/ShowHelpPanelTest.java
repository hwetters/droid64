package droid64.gui;

import org.junit.Assert;
import org.junit.Test;

public class ShowHelpPanelTest {

	@Test
	public void test() {
		new ShowHelpPanel();
		var about = ShowHelpPanel.getAbout();
		Assert.assertFalse(about.isEmpty());
		Assert.assertTrue("the style sheet is kept", about.contains("body {font-size"));
		Assert.assertTrue("made from about.md", about.contains("<h1"));
	}

	/** The about page shows the largest heap, and what is free of it. */
	@Test
	public void testHeap() {
		var about = ShowHelpPanel.getAbout();
		var max = ShowHelpPanel.formatBytes(Runtime.getRuntime().maxMemory());
		Assert.assertTrue(about, about.contains("Java heap: " + max + " at most, of which "));
		Assert.assertFalse("all values filled in", about.contains("{5}") || about.contains("{6}"));
		Assert.assertEquals("512 MB", ShowHelpPanel.formatBytes(512L << 20));
		Assert.assertEquals("1.0 GB", ShowHelpPanel.formatBytes(1L << 30));
		Assert.assertEquals("64.0 GB", ShowHelpPanel.formatBytes(64L << 30));
		Assert.assertEquals("1.5 GB", ShowHelpPanel.formatBytes(3L << 29));
		Assert.assertTrue("a small heap", ShowHelpPanel.getHeapHint(190L << 20).contains("DROID64_HEAP"));
		Assert.assertEquals("a large heap", "", ShowHelpPanel.getHeapHint(80L << 30));
		Assert.assertEquals("from 2 GB", "", ShowHelpPanel.getHeapHint(ShowHelpPanel.SMALL_HEAP));
		Assert.assertFalse("all values filled in", about.contains("{7}"));
	}

}
