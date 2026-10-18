package droid64.gui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;

public class IffFileTest {

	private static final int CAMG_HAM = 0x800;
	private static final int CAMG_EXTRA_HALFBRITE = 0x80;
	private static final int[] PALETTE = { 0x000000, 0xff0000, 0x00ff00, 0x0000ff, 0xffffff, 0x112233, 0x445566, 0x778899 };

	@Test
	public void testOddWidthIsCropped() throws IOException {
		var pixels = pattern(20, 3, 8);
		var image = decode(20, 3, 3, 0, false, 0, pixels);
		Assert.assertEquals("width", 20, image.getWidth());
		assertPalettePixels(pixels, image);
	}

	@Test
	public void testMaskPlaneIsSkipped() throws IOException {
		var pixels = pattern(20, 3, 8);
		assertPalettePixels(pixels, decode(20, 3, 3, 1, false, 0, pixels));
	}

	@Test
	public void testCompressedWithMaskPlane() throws IOException {
		var pixels = pattern(37, 4, 8);
		assertPalettePixels(pixels, decode(37, 4, 3, 1, true, 0, pixels));
	}

	@Test
	public void testHam6ModifiesPixelToTheLeft() throws IOException {
		// Set color 1 (red), modify blue to 0xf, modify green to 0x8, set color 0 (black), modify red to 0x3
		int[][] pixels = {{ 0x01, 0x1f, 0x38, 0x00, 0x23, 0x00, 0x00, 0x00 }};
		var image = decode(8, 1, 6, 0, false, CAMG_HAM, pixels);
		Assert.assertEquals(0xff0000, rgb(image, 0, 0));
		Assert.assertEquals(0xff00ff, rgb(image, 1, 0));
		Assert.assertEquals(0xff88ff, rgb(image, 2, 0));
		Assert.assertEquals(0x000000, rgb(image, 3, 0));
		Assert.assertEquals(0x330000, rgb(image, 4, 0));
	}

	@Test
	public void testHam8ModifiesPixelToTheLeft() throws IOException {
		// Set color 1 (red), modify blue to 0x3f, modify green to 0x20, set color 0 (black), modify red to 0x0c.
		// The 6 bit levels are scaled to 8 bits, so 0x3f is 0xff.
		int[][] pixels = {{ 0x01, 0x7f, 0xe0, 0x00, 0x8c, 0x00, 0x00, 0x00 }};
		var image = decode(8, 1, 8, 0, false, CAMG_HAM, pixels);
		Assert.assertEquals(0xff0000, rgb(image, 0, 0));
		Assert.assertEquals(0xff00ff, rgb(image, 1, 0));
		Assert.assertEquals(0xff82ff, rgb(image, 2, 0));
		Assert.assertEquals(0x000000, rgb(image, 3, 0));
		Assert.assertEquals(0x300000, rgb(image, 4, 0));
	}

	@Test
	public void testExtraHalfBrite() throws IOException {
		// The colors after the palette are the palette with half the brightness. A whole row, without padding,
		// as the test palette has only 8 colors.
		int[][] pixels = {{ 0x01, 0x09, 0x0c, 0x0d, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00 }};
		var image = decode(16, 1, 6, 0, false, CAMG_EXTRA_HALFBRITE, pixels);
		Assert.assertEquals(0xff0000, rgb(image, 0, 0));
		Assert.assertEquals(0x7f0000, rgb(image, 1, 0));
		Assert.assertEquals(0x7f7f7f, rgb(image, 2, 0));
		Assert.assertEquals(0x081119, rgb(image, 3, 0));
		Assert.assertEquals(0xffffff, rgb(image, 4, 0));
	}

	private static void assertPalettePixels(int[][] pixels, BufferedImage image) {
		for (int y = 0; y < pixels.length; y++) {
			for (int x = 0; x < pixels[y].length; x++) {
				Assert.assertEquals("pixel " + x + "," + y, PALETTE[pixels[y][x]], rgb(image, x, y));
			}
		}
	}

	private static int rgb(BufferedImage image, int x, int y) {
		return image.getRGB(x, y) & 0xffffff;
	}

	private static int[][] pattern(int width, int height, int colors) {
		var pixels = new int[height][width];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				pixels[y][x] = (x * 3 + y) % colors;
			}
		}
		return pixels;
	}

	/**
	 * Build an ILBM file and decode it.
	 * The padding at the end of each row and the mask plane are filled with set bits, so they show up if decoded as pixels.
	 */
	/** True color: 24 bit planes, 8 for each of red, green and blue, the lowest bit first, and no palette. */
	@Test
	public void testTrueColor() throws IOException {
		int[] colors = { 0xff0000, 0x00ff00, 0x0000ff, 0x123456 };
		var body = new ByteArrayOutputStream();
		for (int plane = 0; plane < 24; plane++) {
			var row = new byte[2];
			for (int x = 0; x < colors.length; x++) {
				// Red is in planes 0 to 7, then green and blue
				int component = plane < 8 ? colors[x] >> 16 : plane < 16 ? colors[x] >> 8 : colors[x];
				if (((component >> (plane & 7)) & 1) != 0) {
					row[x >> 3] |= 0x80 >> (x & 7);
				}
			}
			body.write(row);
		}
		var image = new IffFile(form("ILBM", bmhd(colors.length, 1, 24, false), null, body.toByteArray())).getIlbmImage();
		for (int x = 0; x < colors.length; x++) {
			Assert.assertEquals("pixel " + x, colors[x], image.getRGB(x, 0) & 0xffffff);
		}
	}

	/** Images without colors, like icons and brushes, get the colors of the Workbench. */
	@Test
	public void testWithoutColors() throws IOException {
		// One bit plane: 0, 1, 0, 1
		var body = new byte[] { 0x50, 0 };
		var image = new IffFile(form("ILBM", bmhd(4, 1, 1, false), null, body)).getIlbmImage();
		Assert.assertEquals("gray", 0xaaaaaa, image.getRGB(0, 0) & 0xffffff);
		Assert.assertEquals("black", 0x000000, image.getRGB(1, 0) & 0xffffff);
	}

	/** A palette with fewer colors than the bit planes can have: the others are black. */
	@Test
	public void testShortPalette() throws IOException {
		// Two bit planes, both set for the first pixel: color 3, which the palette doesn't have
		var body = new byte[] { (byte) 0x80, 0, (byte) 0x80, 0 };
		var image = new IffFile(form("ILBM", bmhd(2, 1, 2, false), new int[] { 0xffffff, 0xff0000 }, body)).getIlbmImage();
		Assert.assertEquals(0, image.getRGB(0, 0) & 0xffffff);
		Assert.assertEquals("color 0", 0xffffff, image.getRGB(1, 0) & 0xffffff);
	}

	/** Deluxe Paint's chunky PBM: a byte for each pixel, rows padded to an even length. */
	@Test
	public void testPbm() throws IOException {
		var body = new byte[] { 2, 1, 0, 0, 0, 2, 1, 0 };
		var image = new IffFile(form("PBM ", bmhd(3, 2, 8, false), new int[] { 0x000000, 0xff0000, 0x00ff00 }, body)).getIlbmImage();
		Assert.assertEquals(0x00ff00, image.getRGB(0, 0) & 0xffffff);
		Assert.assertEquals(0xff0000, image.getRGB(1, 0) & 0xffffff);
		Assert.assertEquals("the next row, after the padding", 0x000000, image.getRGB(0, 1) & 0xffffff);
		Assert.assertEquals(0x00ff00, image.getRGB(1, 1) & 0xffffff);
	}

	/** An animation shows its first frame, which is a whole picture. The other frames only have what changes. */
	@Test
	public void testAnimationShowsFirstFrame() throws IOException {
		// One bit plane: white, black
		var first = form("ILBM", bmhd(2, 1, 1, false), new int[] { 0x000000, 0xffffff }, new byte[] { (byte) 0x80, 0 });
		var delta = new ByteArrayOutputStream();
		delta.write("ILBM".getBytes());
		writeChunk(delta, "ANHD", new byte[40]);
		writeChunk(delta, "DLTA", new byte[8]);
		var anim = new ByteArrayOutputStream();
		anim.write("ANIM".getBytes());
		// The first frame is a FORM of its own, inside the animation
		anim.write(first);
		writeChunk(anim, "FORM", delta.toByteArray());
		var file = new ByteArrayOutputStream();
		writeChunk(file, "FORM", anim.toByteArray());

		var iff = new IffFile(file.toByteArray());
		Assert.assertEquals("ANIM", iff.getType());
		var image = iff.getIlbmImage();
		Assert.assertEquals(2, image.getWidth());
		Assert.assertEquals(0xffffff, image.getRGB(0, 0) & 0xffffff);
		Assert.assertEquals(0x000000, image.getRGB(1, 0) & 0xffffff);
		Assert.assertNotNull("the viewer shows it", new CbmPicture(file.toByteArray(), "walk.anim").getImage());
	}

	/** A palette file has no picture: the viewer tells so. */
	@Test
	public void testPaletteFile() throws IOException {
		var data = form("ILBM", bmhd(1, 1, 2, false), PALETTE, null);
		Assert.assertNull(new IffFile(data).getIlbmImage());
		var e = Assert.assertThrows(IOException.class, () -> new CbmPicture(data, "colors.palette").getImage());
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("colors.palette"));
	}

	private static byte[] bmhd(int width, int height, int depth, boolean compress) {
		var bmhd = new ByteArrayOutputStream();
		writeShort(bmhd, width);
		writeShort(bmhd, height);
		writeShort(bmhd, 0);
		writeShort(bmhd, 0);
		bmhd.write(depth);
		bmhd.write(0);
		bmhd.write(compress ? 1 : 0);
		bmhd.write(0);
		writeShort(bmhd, 0);
		bmhd.write(10);
		bmhd.write(11);
		writeShort(bmhd, width);
		writeShort(bmhd, height);
		return bmhd.toByteArray();
	}

	/** An IFF file of the type, with the chunks. No CMAP or BODY when they are null. */
	private static byte[] form(String type, byte[] bmhd, int[] palette, byte[] body) throws IOException {
		var form = new ByteArrayOutputStream();
		form.write(type.getBytes());
		writeChunk(form, "BMHD", bmhd);
		if (palette != null) {
			var cmap = new ByteArrayOutputStream();
			for (int c : palette) {
				cmap.write(c >> 16);
				cmap.write(c >> 8);
				cmap.write(c);
			}
			writeChunk(form, "CMAP", cmap.toByteArray());
		}
		if (body != null) {
			writeChunk(form, "BODY", body);
		}
		var file = new ByteArrayOutputStream();
		writeChunk(file, "FORM", form.toByteArray());
		return file.toByteArray();
	}

	private static BufferedImage decode(int width, int height, int depth, int masking, boolean compress, int camg, int[][] pixels) throws IOException {
		int rowBytes = ((width + 15) >> 4) << 1;
		var body = new ByteArrayOutputStream();
		for (int y = 0; y < height; y++) {
			for (int d = 0; d < depth + (masking == 1 ? 1 : 0); d++) {
				var row = new byte[rowBytes];
				for (int x = 0; x < rowBytes * 8; x++) {
					boolean set = d == depth || x >= width || ((pixels[y][x] >> d) & 1) != 0;
					if (set) {
						row[x >> 3] |= 0x80 >> (x & 7);
					}
				}
				if (compress) {
					// Literal runs of at most 128 bytes
					for (int i = 0; i < row.length; i += 128) {
						int n = Math.min(128, row.length - i);
						body.write(n - 1);
						body.write(row, i, n);
					}
				} else {
					body.write(row);
				}
			}
		}
		var bmhd = new ByteArrayOutputStream();
		writeShort(bmhd, width);
		writeShort(bmhd, height);
		writeShort(bmhd, 0);
		writeShort(bmhd, 0);
		bmhd.write(depth);
		bmhd.write(masking);
		bmhd.write(compress ? 1 : 0);
		bmhd.write(0);
		writeShort(bmhd, 0);
		bmhd.write(10);
		bmhd.write(11);
		writeShort(bmhd, width);
		writeShort(bmhd, height);
		var cmap = new ByteArrayOutputStream();
		for (int c : PALETTE) {
			cmap.write(c >> 16);
			cmap.write(c >> 8);
			cmap.write(c);
		}
		var form = new ByteArrayOutputStream();
		form.write("ILBM".getBytes());
		writeChunk(form, "BMHD", bmhd.toByteArray());
		writeChunk(form, "CMAP", cmap.toByteArray());
		if (camg != 0) {
			var c = new ByteArrayOutputStream();
			writeShort(c, camg >> 16);
			writeShort(c, camg);
			writeChunk(form, "CAMG", c.toByteArray());
		}
		writeChunk(form, "BODY", body.toByteArray());
		var file = new ByteArrayOutputStream();
		writeChunk(file, "FORM", form.toByteArray());
		return new IffFile(file.toByteArray()).getIlbmImage();
	}

	private static void writeChunk(ByteArrayOutputStream out, String name, byte[] data) throws IOException {
		out.write(name.getBytes());
		writeShort(out, data.length >> 16);
		writeShort(out, data.length);
		out.write(data);
		if ((data.length & 1) != 0) {
			out.write(0);
		}
	}

	private static void writeShort(ByteArrayOutputStream out, int value) {
		out.write(value >> 8);
		out.write(value);
	}

	/** A color map which isn't a whole number of colors has its last, incomplete color ignored. */
	@Test
	public void testColorMapWithIncompleteColor() throws IOException {
		var form = new ByteArrayOutputStream();
		form.write("ILBM".getBytes());
		writeChunk(form, "BMHD", bmhd(16, 1, 1, false));
		writeChunk(form, "CMAP", new byte[16]);
		writeChunk(form, "BODY", new byte[2]);
		var file = new ByteArrayOutputStream();
		writeChunk(file, "FORM", form.toByteArray());
		Assert.assertNotNull(new IffFile(file.toByteArray()).getIlbmImage());
	}
}
