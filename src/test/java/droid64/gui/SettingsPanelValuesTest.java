package droid64.gui;

import java.awt.Color;
import java.awt.Container;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.JButton;
import javax.swing.JTextField;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import droid64.d64.Utility;

/** The settings panel: what it gives the settings, and resetting the colors. */
public class SettingsPanelValuesTest {

	/** The settings are shared by all tests, so they are put back as they were. */
	private final Map<Setting, Object> saved = new EnumMap<>(Setting.class);

	@Before
	public void save() {
		for (var s : Setting.values()) {
			saved.put(s, s.value);
		}
	}

	@After
	public void restore() {
		saved.forEach((s, v) -> s.value = v);
	}

	/** Every color is reset, the backgrounds of CP/M and Amiga listings too. */
	@Test
	public void testResetColors() {
		for (var s : new Setting[] { Setting.DIR_BG, Setting.DIR_FG, Setting.DIR_CPM_BG, Setting.DIR_CPM_FG,
				Setting.DIR_AMIGA_BG, Setting.DIR_AMIGA_FG, Setting.DIR_LOCAL_BG, Setting.DIR_LOCAL_FG,
				Setting.BORDER_ACTIVE, Setting.BORDER_INACTIVE }) {
			s.set(new Color(1, 2, 3));
		}
		var panel = new SettingsPanel("settings", null);
		button(panel, Utility.getMessage(Resources.DROID64_SETTINGS_COLOR_RESET)).doClick();
		for (var s : new Setting[] { Setting.DIR_BG, Setting.DIR_FG, Setting.DIR_CPM_BG, Setting.DIR_CPM_FG,
				Setting.DIR_AMIGA_BG, Setting.DIR_AMIGA_FG, Setting.DIR_LOCAL_BG, Setting.DIR_LOCAL_FG,
				Setting.BORDER_ACTIVE, Setting.BORDER_INACTIVE }) {
			Assert.assertEquals(s.name(), s.defaultValue, s.getColor());
		}
	}

	/** The values in the panel are given to the settings, the ADF file name extensions too. */
	@Test
	public void testCopyValuesToSettings() {
		var panel = new SettingsPanel("settings", null);
		textField(panel, Setting.FILE_EXT_ADF).setText(".adf; .amiga");
		textField(panel, Setting.FILE_EXT_ADF_GZ).setText(".adz");
		textField(panel, Setting.FILE_EXT_D64).setText(".d64; .c64");
		textField(panel, Setting.FILE_EXT_D90).setText(".d90; .dnp");
		textField(panel, Setting.FILE_EXT_D90_GZ).setText(".d90.gz");
		var mainPanel = Mockito.mock(MainPanel.class);
		panel.copyValuesToSettings(mainPanel);
		Assert.assertEquals(List.of(".adf", ".amiga"), Setting.FILE_EXT_ADF.getList());
		Assert.assertEquals(List.of(".adz"), Setting.FILE_EXT_ADF_GZ.getList());
		Assert.assertEquals(List.of(".d64", ".c64"), Setting.FILE_EXT_D64.getList());
		Assert.assertEquals("D90, which has fields too", List.of(".d90", ".dnp"), Setting.FILE_EXT_D90.getList());
		Mockito.verify(mainPanel, Mockito.atLeastOnce()).setPluginButtonLabel(Mockito.eq(0), Mockito.anyString());
		Assert.assertNotNull("plugin", Setting.getExternalProgram(0));
	}

	/** The field which shows the extensions of the setting, found by its text. */
	private static JTextField textField(Container panel, Setting setting) {
		var text = setting.getList().stream().collect(Collectors.joining(Setting.DELIM));
		return find(panel, JTextField.class).stream().filter(f -> text.equals(f.getText())).findFirst()
				.orElseThrow(() -> new AssertionError("No field for " + setting));
	}

	private static JButton button(Container panel, String text) {
		return find(panel, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
				.orElseThrow(() -> new AssertionError("No button " + text));
	}

	private static <T> List<T> find(Container container, Class<T> type) {
		var found = new ArrayList<T>();
		for (var c : container.getComponents()) {
			if (type.isInstance(c)) {
				found.add(type.cast(c));
			}
			if (c instanceof Container) {
				found.addAll(find((Container) c, type));
			}
		}
		return found;
	}
}
