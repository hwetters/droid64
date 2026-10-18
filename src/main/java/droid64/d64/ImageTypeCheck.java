package droid64.d64;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Checks that a file is an image of the type it is opened as, when the type was picked by the user and not found
 * from the name of the file, like disks Disk.1 and Disk.2.
 * A file of the wrong type fails with a message which says why, instead of showing garbage.
 */
final class ImageTypeCheck {

	private static final int BLOCK = 256;
	/** Double and high density Amiga floppies */
	private static final long ADF_DD_SIZE = ADF.ADF_SIZE;
	private static final long ADF_HD_SIZE = 2L * ADF.ADF_SIZE;
	private static final int AMIGA_BLOCK = 512;
	/** What is checked of the start of a file. Lynx archives start with a BASIC line, which says to use Lynx. */
	static final int HEADER_SIZE = 512;

	private ImageTypeCheck() {
	}

	/**
	 * Check the size of an image before it is read, so a large file of the wrong type isn't read first.
	 * @param type the type it is opened as
	 * @param name the name of the file, for the error
	 * @param size the size of the image, uncompressed
	 * @throws CbmException when the size is not one which the type has
	 */
	static void checkSize(DiskImageType type, String name, long size) throws CbmException {
		var sizes = getSizes(type);
		if (!sizes.isEmpty() && !sizes.contains(size)) {
			throw new CbmException(name + " can't be opened as " + getName(type) + ": it has " + size + " bytes, but "
					+ getName(type) + " images have " + describe(sizes) + " bytes.");
		}
		if (type.isAmiga() && size < 4L * AMIGA_BLOCK) {
			throw new CbmException(name + " can't be opened as ADF: it has " + size + " bytes, which is too small for an Amiga disk.");
		}
	}

	/**
	 * Check the size and the contents of an image.
	 * @param type the type it is opened as
	 * @param name the name of the file, for the error
	 * @param data the image, uncompressed
	 * @throws CbmException when it is not an image of the type
	 */
	static void check(DiskImageType type, String name, byte[] data) throws CbmException {
		if (data == null || data.length == 0) {
			throw new CbmException(name + " is empty.");
		}
		checkSize(type, name, data.length);
		checkHeader(type, name, data);
		if (type.isAmiga()) {
			checkAmiga(name, data);
		}
	}

	/**
	 * Check the start of a tape image or Lynx archive.
	 * @param type the type it is opened as
	 * @param name the name of the file, for the error
	 * @param data the image, or at least its first {@link #HEADER_SIZE} bytes
	 * @throws CbmException when it doesn't start like an image of the type
	 */
	static void checkHeader(DiskImageType type, String name, byte[] data) throws CbmException {
		switch (type) {
		case T64:
			if (!startsWith(data, "C64")) {
				throw new CbmException(name + " can't be opened as T64: it doesn't start with \"C64S tape file\" or \"C64 tape image file\".");
			}
			break;
		case LNX:
			var header = new String(data, 0, Math.min(data.length, HEADER_SIZE), StandardCharsets.ISO_8859_1);
			if (!header.toUpperCase().contains("LYNX")) {
				throw new CbmException(name + " can't be opened as LNX: it has no Lynx header.");
			}
			break;
		default:
			break;
		}
	}

	/**
	 * An Amiga image has an AmigaDOS boot block, or a rigid disk block. A floppy without a file system, like most
	 * WHDLoad game disks, is accepted by its size: it shows no files.
	 */
	private static void checkAmiga(String name, byte[] data) throws CbmException {
		boolean dos = data[0] == 'D' && data[1] == 'O' && data[2] == 'S' && (data[3] & 0xff) <= 7;
		if (!dos && data.length != ADF_DD_SIZE && data.length != ADF_HD_SIZE && Rdb.read(data).isEmpty()) {
			throw new CbmException(name + " can't be opened as ADF: it has no AmigaDOS boot block (DOS0 to DOS7)"
					+ " or rigid disk block, and is not the size of an 880 kB or 1.76 MB floppy.");
		}
	}

	/** @return the sizes of the images of the type, or an empty list when they are of any size */
	static List<Long> getSizes(DiskImageType type) {
		switch (type) {
		case D64:
		case D64_CPM_C64:
		case D64_CPM_C128:
			// 35 and 40 tracks, with and without the error bytes
			return List.of(174848L, 175531L, 196608L, 197376L);
		case D67:
		case D71:
		case D71_CPM:
		case D80:
		case D81:
		case D81_CPM:
		case D82:
		case D88:
			return withErrors(type.expectedSize);
		case D90_9060:
		case D90_9090:
			return List.of((long) D90.D9060_SIZE, (long) D90.D9090_SIZE);
		case FAT12_720K:
		case FAT12_1440K:
			return List.of((long) FAT12.SIZE_720K, (long) FAT12.SIZE_1440K);
		default:
			return List.of();
		}
	}

	/** @return the size of the image, and the size with the error byte of each block after it */
	private static List<Long> withErrors(long size) {
		return List.of(size, size + size / BLOCK);
	}

	private static String getName(DiskImageType type) {
		if (type.isFat()) {
			return "FAT12";
		} else if (type == DiskImageType.D90_9060 || type == DiskImageType.D90_9090) {
			return "D90";
		} else if (type.isCpm()) {
			return type.id.substring(0, 3);
		}
		return type.id;
	}

	private static String describe(List<Long> sizes) {
		var text = sizes.stream().map(String::valueOf).collect(Collectors.toList());
		return text.size() == 1 ? text.get(0)
				: String.join(", ", text.subList(0, text.size() - 1)) + " or " + text.get(text.size() - 1);
	}

	private static boolean startsWith(byte[] data, String text) {
		var bytes = text.getBytes(StandardCharsets.US_ASCII);
		if (data.length < bytes.length) {
			return false;
		}
		for (int i = 0; i < bytes.length; i++) {
			if (data[i] != bytes[i]) {
				return false;
			}
		}
		return true;
	}
}
