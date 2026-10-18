package droid64.gui;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.awt.image.ImageObserver;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.text.AttributedCharacterIterator;
import java.util.ArrayList;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** What is printed on each page: every line once, the title on the first page. */
public class PrintPagesTest {

	private static final int ROWS = 58;

	@Test
	public void testTextPages() throws Exception {
		var lines = new String[130];
		for (int i = 0; i < lines.length; i++) {
			lines[i] = "line " + i;
		}
		var pageable = new PrintPageable(lines, "Title", false, false, null);
		Assert.assertEquals(3, pageable.getNumberOfPages());
		var printed = new ArrayList<String>();
		for (int page = 0; page < 3; page++) {
			var strings = print(pageable, page);
			Assert.assertTrue("page " + page + " has at most " + ROWS + " lines", strings.size() <= ROWS + (page == 0 ? 1 : 0));
			printed.addAll(strings);
		}
		var expected = new ArrayList<String>();
		expected.add("Title");
		expected.addAll(List.of(lines));
		Assert.assertEquals("every line once, in order", expected, printed);
		Assert.assertEquals(Printable.NO_SUCH_PAGE, pageable.getPrintable(3).print(graphics(), new PageFormat(), 3));
	}

	@Test
	public void testFullPage() throws Exception {
		var lines = new String[ROWS];
		java.util.Arrays.fill(lines, "x");
		var pageable = new PrintPageable(lines, null, false, false, null);
		Assert.assertEquals("no empty page after a full one", 1, pageable.getNumberOfPages());
		Assert.assertEquals(ROWS, print(pageable, 0).size());
		Assert.assertEquals("empty text: one empty page", 1, new PrintPageable(new String[0], null, false, false, null).getNumberOfPages());
	}

	@Test
	public void testHexPages() throws Exception {
		var data = new byte[ROWS * 16 * 2 + 5];
		for (int i = 0; i < data.length; i++) {
			data[i] = (byte) i;
		}
		var pageable = new PrintPageable(data, false, "dump", null);
		Assert.assertEquals(3, pageable.getNumberOfPages());
		var printed = new ArrayList<String>();
		for (int page = 0; page < 3; page++) {
			printed.addAll(print(pageable, page));
		}
		Assert.assertEquals("dump", printed.get(0));
		Assert.assertEquals("title and every row once", 1 + ROWS * 2 + 1, printed.size());
		Assert.assertTrue(printed.get(1), printed.get(1).startsWith("00000000:  00 01 02"));
		var last = printed.get(printed.size() - 1);
		Assert.assertTrue(last, last.startsWith(String.format("%08X:", ROWS * 16 * 2)));
		Assert.assertTrue("text of the bytes", printed.get(3).endsWith(" !\"#$%&'()*+,-./"));
	}

	@Test
	public void testFonts() throws Exception {
		var text = new PrintPageable("one\r\ntwo", "Title", false, false, null);
		Assert.assertEquals("plain", Font.SERIF, font(text, 1).getFamily());
		var mono = new PrintPageable("one", null, false, true, null);
		Assert.assertEquals(Font.MONOSPACED, font(mono, 0).getFamily());
		var cbm = new PrintPageable("one", null, true, false, null);
		Assert.assertEquals(Setting.CBM_FONT.getFont().getFamily(), font(cbm, 0).getFamily());
		var hex = new PrintPageable(new byte[3], false, "t", null);
		Assert.assertEquals(Font.MONOSPACED, font(hex, 1).getFamily());
		Assert.assertEquals(Font.BOLD, font(hex, 0).getStyle());
	}

	@Test
	public void testImage() throws Exception {
		var image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		var pageable = new PrintPageable(image, "image", null);
		Assert.assertEquals(1, pageable.getNumberOfPages());
		var g = graphics();
		Assert.assertEquals(Printable.PAGE_EXISTS, pageable.getPrintable(0).print(g, new PageFormat(), 0));
		Mockito.verify(g).drawImage(Mockito.eq(image), Mockito.eq(0), Mockito.eq(0), Mockito.eq(4), Mockito.eq(3), Mockito.<ImageObserver>isNull());
		Assert.assertEquals(Printable.NO_SUCH_PAGE, pageable.getPrintable(1).print(graphics(), new PageFormat(), 1));
		Assert.assertEquals("no image", 0, new PrintPageable((BufferedImage) null, "none", null).getNumberOfPages());
	}

	private static Graphics2D graphics() {
		return Mockito.mock(Graphics2D.class);
	}

	/** @return the strings printed on the page */
	private static List<String> print(PrintPageable pageable, int page) throws Exception {
		return drawn(pageable, page).stream().map(PrintPagesTest::text).collect(java.util.stream.Collectors.toList());
	}

	private static List<AttributedCharacterIterator> drawn(PrintPageable pageable, int page) throws Exception {
		var g = graphics();
		Assert.assertEquals("page " + page, Printable.PAGE_EXISTS, pageable.getPrintable(page).print(g, new PageFormat(), page));
		var captor = ArgumentCaptor.forClass(AttributedCharacterIterator.class);
		Mockito.verify(g, Mockito.atLeast(0)).drawString(captor.capture(), Mockito.anyInt(), Mockito.anyInt());
		return captor.getAllValues();
	}

	private static Font font(PrintPageable pageable, int index) throws Exception {
		var it = drawn(pageable, 0).get(index);
		it.first();
		return (Font) it.getAttribute(TextAttribute.FONT);
	}

	private static String text(AttributedCharacterIterator it) {
		var sb = new StringBuilder();
		for (char c = it.first(); c != AttributedCharacterIterator.DONE; c = it.next()) {
			sb.append(c);
		}
		return sb.toString();
	}
}
