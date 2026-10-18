package droid64.gui;

import java.awt.image.BufferedImage;
import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;

public class CbmPictureTest {

	@Test
	public void testPlainKoala() throws IOException {
		var bytes = new byte[10003];
		for (int i = 0; i < bytes.length; i++) {
			bytes[i] = (byte) i;
		}
		var pic = new CbmPicture(bytes, "TEST");
		BufferedImage img = pic.getImage();
		Assert.assertEquals("TEST", pic.getName());
		Assert.assertNotNull("Image ", img);
	}

	@Test
	public void testCompressedKoala() throws IOException {
		var bytes = new byte[4096];
		for (int i = 0; i < bytes.length; i++) {
			bytes[i] = (byte) i;
		}
		var pic = new CbmPicture(bytes, "TEST");
		BufferedImage img = pic.getImage();
		Assert.assertNotNull("Image ", img);
	}

	@Test
	public void testNull() throws IOException {
		new CbmPicture(null, "TEST");
		var pic = new CbmPicture(new byte[0], "TEST");
		BufferedImage img = pic.getImage();
		Assert.assertNotNull("Image ", img);
	}

	/** A JPEG from a camera, with more data after the end of the image, is a JPEG and not a Koala picture. */
	@Test
	public void testJpegWithDataAfterTheImage() throws IOException {
		var photo = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
		var out = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(photo, "jpg", out);
		// Like the SEFT trailer of Samsung phones
		out.write(new byte[20000]);
		out.write("SEFT".getBytes());
		var image = new CbmPicture(out.toByteArray(), "photo.jpg").getImage();
		Assert.assertEquals("its width", 400, image.getWidth());
		Assert.assertEquals("its height", 300, image.getHeight());
	}

	/** A large file which is no picture is not shown as a Koala picture. */
	@Test
	public void testLargeFileIsNotKoala() {
		var data = new byte[100000];
		Assert.assertThrows(IOException.class, () -> new CbmPicture(data, "large.bin").getImage());
	}

	/** A picture which would need more than half of the heap is read with every second, third and so on pixel. */
	@Test
	public void testReadWithLittleHeap() throws IOException {
		var photo = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
		var out = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(photo, "jpg", out);
		var picture = new CbmPicture(out.toByteArray(), "photo.jpg");
		var full = picture.getImage(400L * 300 * 4 * 2);
		Assert.assertEquals("all pixels with room for them", 400, full.getWidth());
		Assert.assertEquals(1, picture.getSubsampling());
		var half = picture.getImage(400L * 300 * 4);
		Assert.assertEquals("every second pixel", 200, half.getWidth());
		Assert.assertEquals(150, half.getHeight());
		Assert.assertEquals(2, picture.getSubsampling());
	}

	@Test
	public void testSubsampling() {
		Assert.assertEquals(1, CbmPicture.getSubsampling(1000, 8000));
		Assert.assertEquals(2, CbmPicture.getSubsampling(1000, 4000));
		Assert.assertEquals(3, CbmPicture.getSubsampling(1000, 1000));
		// The photo of 12000 x 9000, 432 MB at 4 bytes for each pixel, with 1 GB, 256 MB and 64 MB
		Assert.assertEquals(1, CbmPicture.getSubsampling(12000L * 9000, 1L << 30));
		Assert.assertEquals(2, CbmPicture.getSubsampling(12000L * 9000, 256L << 20));
		Assert.assertEquals("27 MB of a 32 MB budget", 4, CbmPicture.getSubsampling(12000L * 9000, 64L << 20));
	}
}
