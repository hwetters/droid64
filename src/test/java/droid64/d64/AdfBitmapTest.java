package droid64.d64;

import org.junit.Assert;
import org.junit.Test;

import droid64.gui.StringOutputStream;

/**
 * The bitmap of a disk larger than the 25 bitmap blocks of the root block cover, about 50 MB, continues in bitmap
 * extension blocks.
 */
public class AdfBitmapTest {

	private static final int BLOCK_SIZE = 512;
	/** A little more than 25 bitmap blocks of 127 * 32 bits cover, after the two boot blocks */
	private static final int BLOCKS = 2 + 25 * 127 * 32 + 1000;

	@Test
	public void testFreeBlocksInExtension() {
		var data = new byte[BLOCKS * BLOCK_SIZE];
		data[0] = 'D';
		data[1] = 'O';
		data[2] = 'S';
		data[3] = 1;
		int root = BLOCKS / 2;
		setInt(data, root, 0, 2);
		setInt(data, root, BLOCK_SIZE - 4, 1);
		// 25 bitmap blocks with all blocks used, then an extension block with one bitmap block
		int firstBitmap = 10;
		for (int i = 0; i < 25; i++) {
			setInt(data, root, BLOCK_SIZE - 196 + 4 * i, firstBitmap + i);
		}
		int extension = firstBitmap + 25;
		int lastBitmap = extension + 1;
		setInt(data, root, BLOCK_SIZE - 96, extension);
		setInt(data, extension, 0, lastBitmap);
		// The first 300 blocks the last bitmap block covers are free
		for (int bit = 0; bit < 300; bit++) {
			int word = lastBitmap * BLOCK_SIZE + 4 + 4 * (bit / 32);
			data[word + 3 - (bit % 32) / 8] |= (byte) (1 << (bit % 8));
		}
		var image = new ADF(DiskImageType.ADF, data, new StringOutputStream());
		Assert.assertEquals(300, image.getBlocksFree());
	}

	private static void setInt(byte[] data, int block, int offset, int value) {
		int pos = block * BLOCK_SIZE + offset;
		data[pos] = (byte) (value >> 24);
		data[pos + 1] = (byte) (value >> 16);
		data[pos + 2] = (byte) (value >> 8);
		data[pos + 3] = (byte) value;
	}
}
