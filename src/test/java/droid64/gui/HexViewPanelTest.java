package droid64.gui;

import org.junit.Assert;
import org.junit.Test;

import droid64.d64.CbmException;
import droid64.d64.D64;
import droid64.d64.DiskImageType;

public class HexViewPanelTest {

	@Test
	public void test() throws CbmException {
		var consoleStream = new StringOutputStream();
		var filePanel = new HexViewPanel("top", null, "filename", new byte[] {1,2,3,4}, 4, false);
		Assert.assertTrue("file components", filePanel.getComponentCount() > 0);
		var sectorPanel = new HexViewPanel ("top", null, 1, 1, new D64(DiskImageType.D64, new byte[174848], consoleStream));
		Assert.assertTrue("sector components", sectorPanel.getComponentCount() > 0);
	}

}
