package droid64.gui;

import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;

import droid64.d64.DiskImageType;
import droid64.d64.FileType;

public class SearchPanelTest {

	@Test
	public void test() {
		var panel = new SearchPanel("title", null);
		Assert.assertTrue("components", panel.getComponentCount() > 0);
	}

	@Test
	public void testSearch() {
		var mainMock = Mockito.mock(MainPanel.class);
		var search = new SearchPanel("title", mainMock);
		search.search(FileType.PRG, DiskImageType.D64);
		// No database in the tests: the error goes to the console
		Mockito.verify(mainMock).appendConsole(Mockito.anyString());
	}

}
