package droid64.gui;

import java.awt.Color;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import droid64.d64.DiskImageType;

/** Settings set from values of other types than their own, and parsed from the settings file. */
public class SettingValueTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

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

	@Test
	public void testBoolean() {
		var s = Setting.ASK_QUIT;
		s.set("yes");
		Assert.assertTrue(s.getBoolean());
		s.set("false");
		Assert.assertFalse(s.getBoolean());
		s.set(1);
		Assert.assertTrue("not zero", s.getBoolean());
		s.set(0);
		Assert.assertFalse("zero", s.getBoolean());
		s.set(null);
		Assert.assertFalse(s.getBoolean());
		s.set(3.5);
		Assert.assertEquals("default", Boolean.TRUE, s.getBoolean());
		s.parse(null);
		Assert.assertFalse(s.getBoolean());
	}

	@Test
	public void testColor() {
		var s = Setting.DIR_BG;
		s.set("10, 20, 30");
		Assert.assertEquals(new Color(10, 20, 30), s.getColor());
		s.set(0x405060);
		Assert.assertEquals(new Color(0x40, 0x50, 0x60), s.getColor());
		s.set(Boolean.TRUE);
		Assert.assertNotNull("default", s.getColor());
		s.parse("1;2;3");
		Assert.assertEquals(new Color(1, 2, 3), s.getColor());
		s.parse("1,2");
		Assert.assertEquals("too few: the default", s.defaultValue, s.getColor());
		s.parse(null);
		Assert.assertEquals(s.defaultValue, s.getColor());
	}

	@Test
	public void testInteger() {
		var s = Setting.FONT_SIZE;
		s.set("14");
		Assert.assertEquals(Integer.valueOf(14), s.getInteger());
		s.set(Boolean.TRUE);
		Assert.assertEquals("default", s.defaultValue, s.getInteger());
		s.parse("not a number");
		Assert.assertEquals("default", s.defaultValue, s.getInteger());
		s.parse(null);
		Assert.assertEquals(s.defaultValue, s.getInteger());
	}

	@Test
	public void testStringAndFile() {
		var string = Setting.WINDOW;
		string.set(42);
		Assert.assertEquals("42", string.getString());
		var file = Setting.DEFAULT_IMAGE_DIR;
		file.set(Path.of("/a/b"));
		Assert.assertEquals(new File("/a/b"), file.getFile());
		file.set(new File("/c"));
		Assert.assertEquals(new File("/c"), file.getFile());
		file.set("/d");
		Assert.assertEquals(new File("/d"), file.getFile());
		file.parse(null);
		Assert.assertEquals("the home folder", new File(System.getProperty("user.home")), file.getFile());
	}

	@Test
	public void testLists() {
		var list = Setting.FILE_EXT_D64;
		list.set(".x64; .y64");
		Assert.assertEquals(List.of(".x64", ".y64"), list.getList());
		list.set(Boolean.TRUE);
		Assert.assertTrue("not a list", list.getList().isEmpty());
		var indexed = Setting.PLUGIN_LABEL;
		indexed.set("not a list");
		Assert.assertTrue(indexed.getList().isEmpty());
		indexed.value = null;
		indexed.parse("first");
		indexed.parse("second");
		Assert.assertEquals(List.of("first", "second"), indexed.getList());
	}

	/** A font named in the settings file, given by name, style and size, or by a TrueType file. */
	@Test
	public void testFont() throws Exception {
		var s = Setting.CBM_FONT;
		s.parse("Monospaced; 1; 15");
		Assert.assertEquals(15, s.getFont().getSize());
		Assert.assertTrue(s.getFont().isBold());
		var ttf = tmp.newFile("font.ttf");
		try (var in = Setting.class.getResourceAsStream("resources/droiD64_cbm.ttf")) {
			Files.write(ttf.toPath(), in.readAllBytes());
		}
		Setting.FONT_SIZE.set(20);
		s.parse(ttf.getPath());
		Assert.assertEquals(20, s.getFont().getSize());
		var notAFont = tmp.newFile("broken.ttf");
		s.parse(notAFont.getPath());
		Assert.assertNull("not a font file", s.value);
		Assert.assertThrows(IllegalArgumentException.class, () -> s.parse("Monospaced"));
		s.set("not a font");
		Assert.assertEquals("default", s.defaultValue, s.value);
	}

	/** A value which can't be read gives only its own setting the default value, and the others are read. */
	@Test
	public void testLoadWithBadValues() throws Exception {
		Setting.DIR_FG.set(new Color(1, 1, 1));
		var file = String.join("\n",
				"# A settings file with mistakes",
				"color_dir_bg=10,20,blue",
				"cbm_font=Monospaced",
				"font_size=15",
				"ask_quit=no",
				"ask_quit=yes",
				"color_dir_fg=4,5,6");
		Setting.load(new java.io.InputStreamReader(new java.io.ByteArrayInputStream(file.getBytes()), java.nio.charset.StandardCharsets.ISO_8859_1));
		Assert.assertEquals("bad color: the default", Setting.DIR_BG.defaultValue, Setting.DIR_BG.getColor());
		Assert.assertEquals("font without attributes: the default", Setting.CBM_FONT.defaultValue, Setting.CBM_FONT.value);
		Assert.assertEquals("read after the bad ones", Integer.valueOf(15), Setting.FONT_SIZE.getInteger());
		Assert.assertEquals(new Color(4, 5, 6), Setting.DIR_FG.getColor());
		Assert.assertTrue("the last of two lines", Setting.ASK_QUIT.getBoolean());
	}

	/** Names get the file extension of their image type, unless they have one. */
	@Test
	public void testFileNameExtension() {
		for (var type : new DiskImageType[] { DiskImageType.D67, DiskImageType.D80, DiskImageType.D82,
				DiskImageType.D88, DiskImageType.D90_9060, DiskImageType.LNX }) {
			var name = Setting.checkFileNameExtension(type, false, "disk");
			Assert.assertNotEquals(type.name(), "disk", name);
			Assert.assertEquals("has it already", name, Setting.checkFileNameExtension(type, false, name));
			Assert.assertTrue(type.name(), Setting.checkFileNameExtension(type, true, "disk").length() > name.length());
		}
		Assert.assertEquals("no extensions", "disk", Setting.checkFileNameExtension(DiskImageType.UNDEFINED, false, "disk"));
		Setting.FILE_EXT_D80.set(List.of());
		Assert.assertEquals("none set", "disk", Setting.checkFileNameExtension(DiskImageType.D80, false, "disk"));
		Assert.assertNull(Setting.checkFileNameExtension(DiskImageType.D80, false, null));
	}
}
