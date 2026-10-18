package droid64.gui;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import droid64.d64.ADF;

/**<pre style='font-family:sans-serif;'>
 * Created on 27.12.2025
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2025 Henrik Wetterstrom
 *
 *   This program is free software; you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation; either version 2 of the License, or
 *   (at your option) any later version.
 *
 *   This program is distributed in the hope that it will be useful,
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *   GNU General Public License for more details.
 *
 *   You should have received a copy of the GNU General Public License
 *   along with this program; if not, write to the Free Software
 *   Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 *
 *   http://droid64.sourceforge.net
 *
 * @author henrik
 * </pre>
 */
public class IffFile {

	/** The IFF "FORM" tag */
	public static final int FORM_TAG = 0x464f524d;
	private static final String FORM_NAME = "FORM";
	private static final String ILBM_TYPE = "ILBM";
	/** Deluxe Paint's chunky format: a byte for each pixel, instead of bit planes */
	private static final String PBM_TYPE = "PBM ";
	/** An animation: a FORM ILBM for each frame, and the first is a whole picture */
	private static final String ANIM_TYPE = "ANIM";
	/** The first colors of the Workbench 2 and 3 palette: gray, black, white and blue */
	private static final int[] WORKBENCH_COLORS = { 0xaaaaaa, 0x000000, 0xffffff, 0x6688bb };
	private final String type;
	/** The type of the picture: the type of the file, or of the first frame of an animation */
	private final String pictureType;
	private final int size;
	private final List<IffChunk> chunkList = new ArrayList<>();
			
	/**
	 * Constructor
	 * @param data the image data
	 * @throws IOException when errors
	 */
	public IffFile(byte[] data) throws IOException {
		if (!CbmPicture.isIffFile(data)) {
			throw new IOException("Not an IFF file.");
		}
		size = ADF.getInt32(data, 4);
		type = ADF.getString(data, 8, 4);
		if (size > (data.length - 8)) {
			throw new IOException("Malformed IFF size.");
		}
		// The size of the FORM is the size after its name and size
		chunkList.addAll(readChunks(data, 12, 8 + size));
		var firstFrame = ANIM_TYPE.equals(type) ? chunkList.stream()
				.filter(c -> FORM_NAME.equals(c.getName()) && c.getData().length >= 4 && ILBM_TYPE.equals(ADF.getString(c.getData(), 0, 4)))
				.findFirst().orElse(null) : null;
		if (firstFrame != null) {
			// The picture of an animation is its first frame. The others only have what changes.
			var frame = firstFrame.getData();
			chunkList.clear();
			chunkList.addAll(readChunks(frame, 4, frame.length));
			pictureType = ILBM_TYPE;
		} else {
			pictureType = type;
		}
	}

	/**
	 * @param data the data with the chunks
	 * @param start where the first chunk is
	 * @param end where the chunks end
	 * @return the chunks
	 * @throws IOException when the size of a chunk is not within the data
	 */
	private static List<IffChunk> readChunks(byte[] data, int start, int end) throws IOException {
		var chunks = new ArrayList<IffChunk>();
		int idx = start;
		while (idx + 8 <= end) {
			var chunkName = ADF.getString(data, idx, 4);
			int chunkSize = ADF.getInt32(data, idx + 4);
			if (chunkSize < 0 || idx + 8 + chunkSize > end) {
				throw new IOException("Malformed IFF chunk size. chunksize="
						+ Integer.toString(chunkSize) + " chunkname=" + chunkName + " idx=" + idx);
			}
			chunks.add(new IffChunk(chunkName, chunkSize, Arrays.copyOfRange(data, idx + 8, idx + 8 + chunkSize)));
			idx = idx + 8 + ((chunkSize+1) & -0x2);
		}
		return chunks;
	}

	/**
	 * Return the bit mapped image
	 * @return The buffered image
	 */
	public BufferedImage getIlbmImage() {

		final var bmhd = getChunk(ChunkName.BMHD);
		final var body = getChunk(ChunkName.BODY);
		final var cmap = getChunk(ChunkName.CMAP);

		if (bmhd == null || body == null || !(ILBM_TYPE.equals(pictureType) || PBM_TYPE.equals(pictureType))) {
			// No picture, like a palette file
			return null;
		}

		int wdt = ((bmhd.getData()[0] & 0xff) << 8) | (bmhd.getData()[1] & 0xff);
		int hgt = ((bmhd.getData()[2] & 0xff) << 8) | (bmhd.getData()[3] & 0xff);
		int dpt = bmhd.getData()[8] & 0xff;

		int camg =	Optional.ofNullable(getChunk(ChunkName.CAMG)).map(a -> ADF.getInt32(a.getData(), 0)).orElse(0x0);
		boolean halfBrite = CamgMode.EXTRA_HALFBRITE.isSet(camg);
		int hamDepth = CamgMode.HAM.isSet(camg) && (dpt == 6 || dpt == 8) ? dpt : 0;

		// A mask plane follows the bit planes of each row when masking is mskHasMask
		boolean hasMaskPlane = (bmhd.getData()[9] & 0xff) == 1;
		int planes = dpt + (hasMaskPlane ? 1 : 0);
		boolean isCompressed = (bmhd.getData()[10] & 0xff) != 0;
		// Brushes and images for the Workbench can have no colors of their own: they use the colors of the screen
		final var palette = cmap != null ? getPalette(cmap, halfBrite) : getDefaultPalette(dpt);
		final var image = new BufferedImage(wdt, hgt, BufferedImage.TYPE_INT_RGB);
		if (PBM_TYPE.equals(pictureType)) {
			// A byte for each pixel, with rows padded to an even number of bytes
			final int rowBytes = (wdt + 1) & ~1;
			drawChunky(image, isCompressed ? decodeRLE(body.getData(), new byte[rowBytes * hgt]) : body.getData(), rowBytes, palette);
			return image;
		}
		// Rows are padded to a multiple of 16 pixels
		final int rowBytes = ((wdt + 15) >> 4) << 1;
		final byte[] data = isCompressed ? decodeRLE(body.getData(), new byte[rowBytes * planes * hgt]) : body.getData();
		if (dpt > 8) {
			drawTrueColor(image, data, wdt, hgt, rowBytes, planes, dpt);
			return image;
		}
		final var rows = new IlbmRows(data, wdt, rowBytes, planes, dpt, hamDepth, palette);
		for (int y=0; y< hgt; y++) {
			rows.draw(image, y);
		}
		return image;
	}

	/** Draw a chunky image, with a byte for each pixel. */
	private static void drawChunky(BufferedImage image, byte[] data, int rowBytes, Color[] palette) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int index = y * rowBytes + x;
				image.setRGB(x, y, IlbmRows.lookup(palette, index < data.length ? data[index] & 0xff : 0).getRGB());
			}
		}
	}

	/**
	 * Draw a true color image, which has no palette: 24 bit planes, 8 for each of red, green and blue, the lowest bit
	 * first. With 32 planes, the last 8 are alpha, which is not shown.
	 */
	private static void drawTrueColor(BufferedImage image, byte[] data, int wdt, int hgt, int rowBytes, int planes, int dpt) {
		for (int y = 0; y < hgt; y++) {
			int rowStart = rowBytes * y * planes;
			for (int x = 0; x < wdt; x++) {
				int value = 0;
				for (int plane = 0; plane < Math.min(dpt, 24); plane++) {
					int index = rowStart + plane * rowBytes + (x >> 3);
					int bit = index < data.length ? (data[index] >> (7 - (x & 7))) & 1 : 0;
					value |= bit << plane;
				}
				// Red is in the lowest bits
				int red = value & 0xff;
				int green = (value >> 8) & 0xff;
				int blue = (value >> 16) & 0xff;
				image.setRGB(x, y, (red << 16) | (green << 8) | blue);
			}
		}
	}

	/**
	 * The colors of a picture without its own: the Workbench colors, and then grays.
	 * @param depth the number of bit planes
	 * @return the colors
	 */
	static Color[] getDefaultPalette(int depth) {
		int count = 1 << Math.min(Math.max(depth, 1), 8);
		var colors = new Color[count];
		for (int i = 0; i < count; i++) {
			colors[i] = i < WORKBENCH_COLORS.length ? new Color(WORKBENCH_COLORS[i]) : new Color(i * 255 / (count - 1), i * 255 / (count - 1), i * 255 / (count - 1));
		}
		return colors;
	}

	/**
	 * @param cmap the color map
	 * @param halfBrite true for extra half-brite, where a second half of the colors has half the brightness
	 * @return the colors
	 */
	private static Color[] getPalette(IffChunk cmap, boolean halfBrite) {
		int colorCount = cmap.getData().length / 3;
		var ilbmColors = new Color[colorCount * (halfBrite ? 2 : 1)];
		for (int col=0; col<colorCount; col++) {
			int i = col * 3;
			var c = new Color(cmap.getData()[i+0] & 0xff, cmap.getData()[i+1] & 0xff, cmap.getData()[i+2] & 0xff);
			ilbmColors[col] = c;
			if (halfBrite) {
				ilbmColors[col + colorCount] = new Color(c.getRed()>>1, c.getGreen()>>1, c.getBlue()>>1);
			}
		}
		return ilbmColors;
	}

	/** Draws the rows of an ILBM image from its bit planes, 8 pixels at a time. */
	private static final class IlbmRows {
		private static final int[] DEPTH_MASK = {0, 1, 3, 7, 15, 31, 63, 127, 255, 511};
		private final byte[] data;
		private final int width;
		private final int rowBytes;
		private final int planes;
		private final int depth;
		/** 6 or 8 for HAM images, otherwise 0. */
		private final int hamDepth;
		private final Color[] palette;
		private final byte[] planeBytes = new byte[8];
		private final byte[] pixels = new byte[8];

		IlbmRows(byte[] data, int width, int rowBytes, int planes, int depth, int hamDepth, Color[] palette) {
			this.data = data;
			this.width = width;
			this.rowBytes = rowBytes;
			this.planes = planes;
			this.depth = depth;
			this.hamDepth = hamDepth;
			this.palette = palette;
		}

		void draw(BufferedImage image, int y) {
			var color = Color.BLACK;
			for (int x=0; x < rowBytes; x++) {
				readPlaneBytes(x, y);
				transposeBits8x8(planeBytes, pixels);
				// Left to right, as HAM pixels modify the color of the pixel to the left
				for (int i=0; i<8; i++) {
					color = getColor(pixels[i] & DEPTH_MASK[depth], color);
					// Skip the padding at the end of the row
					if ((x << 3) + i < width) {
						image.setRGB((x << 3) + i, y, color.getRGB());
					}
				}
			}
		}

		/** Read the byte of each bit plane for 8 pixels. Past the end of the data, they are 0. */
		private void readPlaneBytes(int x, int y) {
			for (int d=0; d<depth; d++) {
				int index = rowBytes*y*planes + d*rowBytes + x;
				planeBytes[7-d] = index < data.length ? data[index] : 0;
			}
		}

		/**
		 * @param value the pixel value
		 * @param left the color of the pixel to the left, which HAM pixels modify
		 * @return the color of the pixel
		 */
		private Color getColor(int value, Color left) {
			switch (hamDepth) {
			case 6: return ham6(value, left, palette);
			case 8: return ham8(value, left, palette);
			default: return lookup(palette, value);
			}
		}

		/** @return the color, or black when the palette has fewer colors than the value needs */
		static Color lookup(Color[] palette, int value) {
			return value < palette.length ? palette[value] : Color.BLACK;
		}

		private static Color ham6(int value, Color oldColor, Color[] ilbmColors) {
			switch (value & 0x30) {
			case 0x00: return lookup(ilbmColors, value & 0xf); // Set
			case 0x10: return new Color(oldColor.getRed(),  oldColor.getGreen(), (value & 0xf) * 0x11); // Blue
			case 0x20: return new Color((value & 0xf) * 0x11, oldColor.getGreen(), oldColor.getBlue()); // Red
			default:   return new Color(oldColor.getRed(),  (value & 0xf) * 0x11,  oldColor.getBlue()); // Green
			}
		}

		private static Color ham8(int value, Color oldColor, Color[] ilbmColors) {
			switch (value & 0xc0) {
			case 0x00: return lookup(ilbmColors, value & 0x3f); // Set
			case 0x40: return new Color(oldColor.getRed(),   oldColor.getGreen(), ham8Level(value)); // Blue
			case 0x80: return new Color(ham8Level(value), oldColor.getGreen(), oldColor.getBlue());  // Red
			default:   return new Color(oldColor.getRed(),   ham8Level(value), oldColor.getBlue());  // Green
			}
		}

		/**
		 * Scale a 6 bit HAM8 color level to 8 bits, so that the highest level is 255.
		 * @param value the HAM8 pixel value
		 * @return the color level
		 */
		private static int ham8Level(int value) {
			int level = value & 0x3f;
			return (level << 2) | (level >> 4);
		}

		/**
		 * Transpose the 8x8 pixels from array a to array b.
		 * @param a the source array
		 * @param b the target array
		 */
		private static void transposeBits8x8(byte[] a, byte[] b) {
			int x = (a[0] << 24) | ((a[1] & 0xff) << 16) | ((a[2] & 0xff) << 8) | (a[3] & 0xff);
			int y = (a[4] << 24) | ((a[5] & 0xff) << 16) | ((a[6] & 0xff) << 8) | (a[7] & 0xff);
			int t = (x ^ (x >> 7)) & 0x00aa00aa;
			x = x ^ t ^ (t << 7);
			t = (y ^ (y >> 7)) & 0x00aa00aa;
			y = y ^ t ^ (t << 7);
			t = (x ^ (x >> 14)) & 0x0000cccc;
			x = x ^ t ^ (t << 14);
			t = (y ^ (y >> 14)) & 0x0000cccc;
			y = y ^ t ^ (t << 14);
			t = (x & 0xf0f0f0f0) | ((y >> 4) & 0x0f0f0f0f);
			y = ((x << 4) & 0xf0f0f0f0) | (y & 0x0f0f0f0f);
			x = t;
			b[0] = (byte)(x >> 24);
			b[1] = (byte)(x >> 16);
			b[2] = (byte)(x >> 8);
			b[3] = (byte)(x);
			b[4] = (byte)(y >> 24);
			b[5] = (byte)(y >> 16);
			b[6] = (byte)(y >> 8);
			b[7] = (byte)(y);
		}
	}

	/** 
	 * @param name chunk name
	 * @return the IFF chunk
	 */
	public IffChunk getChunk(ChunkName name) {
		return chunkList.stream()
				.filter(c -> c.getName().equals(name.name()))
				.findFirst().orElse(null);
	}

	/**
	 * @return the image type
	 */
	public String getType() {
		return type;
	}

	/**
	 * Decode RunLengthEncoded (RLE).
	 * Get ctrl byte. If ctrl is negative add next byte abs(ctrl) times, otherwise copy ctrl+1 bytes.
	 * @param inBytes RLE encoded bytes
	 * @param outBytes output array
	 * @return outBytes 
	 */
	private byte[] decodeRLE(byte[] inBytes, byte[] outBytes) {
		int in = 0;
		int out = 0;
		while (in < inBytes.length ) {
			byte ctrl = inBytes[in++];
			if (ctrl >= 0) {
				// ctrl+1 bytes as they are, as far as there is room. Past the end of the input, they are 0.
				int count = Math.min(ctrl + 1, outBytes.length - out);
				int available = Math.min(count, inBytes.length - in);
				System.arraycopy(inBytes, in, outBytes, out, available);
				Arrays.fill(outBytes, out + available, out + count, (byte) 0);
				in += available;
				out += count;
			} else if (ctrl != -128 && in<inBytes.length) {
				// The next byte -ctrl+1 times
				int count = Math.min(-ctrl + 1, outBytes.length - out);
				Arrays.fill(outBytes, out, out + count, inBytes[in++]);
				out += count;
			}
		}
		return outBytes;
	}
}

/**
 * IFF chunk
 */
class IffChunk {
	private final int size;
	private final String name;
	private final byte[] data;
	private final List<IffChunk> chunkList = new ArrayList<>();
	
	/**
	 * Constructor
	 * @param name the name
	 * @param size the size 
	 * @param data the data
	 */
	public IffChunk(String name, int size, byte[] data) {
		this.name = name;
		this.size = size;
		this.data = data;
	}
	
	/** @return The list of chunks */
	public List<IffChunk> getChunkList() {
		return chunkList;
	}
	
	/** @param chunk another chunk */
	public void addChunk(IffChunk chunk) {
		chunkList.add(chunk);
	}
	
	/** @return name */
	public String getName() {
		return name;
	}
	
	/** @return data */
	public byte[] getData() {
		return data;
	}
	
	/**
	 * @param name the chunk name
	 * @return chunk
	 */
	public IffChunk getChunk(String name) {		
		return chunkList.stream()
				.filter(c -> c.name.equals(name))
				.findFirst().orElse(null);
	}
	
	/** @return the size */
	public int getSize() {
		return size;
	}

	@Override
	public String toString() {
		return new StringBuilder()
		.append("IffChunk[")
		.append(" .name=").append(name)
		.append(" .size=").append(size)
		.append(" .chunkList=").append(chunkList)
		.append(']')
		.toString();
	}
}

/** The IFF chunk names used/expected. */
enum ChunkName {
	/** Bitmap header */
	BMHD,
	/** Bit map body data */
	BODY,
	/** Color map */
	CMAP,
	/** Commodore Amiga details */
	CAMG;
}

enum CamgMode {
	GENLOCK_VIDEO(0x0002),
	LACE(0x0004),
	DOUBLESCAN(0x0008),
	SUPERHIRES(0x0020),
	PFBA(0x0040),
	EXTRA_HALFBRITE(0x0080),
	GENLOCK_AUDIO(0x0100),
	DUALPF(0x0400),
	HAM(0x0800),
	EXTENDED_MODE(0x1000),
	VP_HIDE(0x2000),
	SPRITES(0x4000),
	HIRES(0x8000);

	final int code;
	
	private CamgMode(int code) {
		this.code=code;
	}
	
	public boolean isSet(int code) {
		return (this.code & code) != 0;
	}
}