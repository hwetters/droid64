package droid64.gui;

import org.junit.Assert;
import org.junit.Test;

public class SettingsPanelTest {

	@Test
	public void test() {
		var panel = new SettingsPanel("top", null);
		Assert.assertTrue("components", panel.getComponentCount() > 0);
	}

}
