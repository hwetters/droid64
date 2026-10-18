package droid64.d64;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**<pre style='font-family:sans-serif;'>
 * Created on 17.10.2026
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2026 Henrik Wetterstrom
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
 *
 * The rigid disk block (RDB) of an Amiga hard disk image, which lists its partitions. The RDSK block is in one of the
 * first 16 blocks, and links a chain of PART blocks, each with the name of the partition (like DH0), and its
 * DosEnvVec with the cylinders it covers and its file system. New hard disks can be made, with partitions of
 * AmigaDOS file systems.
 */
final class Rdb {

	private static final int BSIZE = 512;
	/** The RDSK block is in one of these first blocks */
	private static final int RDB_LOCATION_LIMIT = 16;
	private static final int RDSK = 0x5244534b;
	private static final int PART = 0x50415254;
	/** The end of a list of blocks */
	private static final int NO_BLOCK = 0xffffffff;
	static final int MAX_PARTITIONS = 128;
	/** The geometry of new hard disks: cylinders of 16 heads and 32 blocks, 256 kB, 4 for each MB */
	static final int NEW_HEADS = 16;
	static final int NEW_SECTORS = 32;
	private static final int NEW_CYLINDER_BLOCKS = NEW_HEADS * NEW_SECTORS;
	private static final int CYLINDERS_PER_MB = 1024 * 1024 / (NEW_CYLINDER_BLOCKS * BSIZE);
	private static final int SUMMED_LONGS = 64;
	private static final int HOST_ID = 7;
	private static final int PART_BOOTABLE = 1;
	private static final int DOS = 0x444f5300;

	/** A partition of the hard disk. */
	static final class Partition {
		final String name;
		/** The first block, of 512 bytes, in the image */
		final long startBlock;
		final long blocks;
		/** The file system, like 0x444f5301 for DOS1 */
		final int dosType;
		final int reserved;
		/** The size of the file system blocks, in longs */
		final int blockLongs;
		final int sectorsPerBlock;

		Partition(String name, long startBlock, long blocks, int dosType, int reserved, int blockLongs, int sectorsPerBlock) {
			this.name = name;
			this.startBlock = startBlock;
			this.blocks = blocks;
			this.dosType = dosType;
			this.reserved = reserved;
			this.blockLongs = blockLongs;
			this.sectorsPerBlock = sectorsPerBlock;
		}

		/** @return the file system, like DOS1, or the four characters of another one, like PFS3 */
		String getDosTypeName() {
			if ((dosType >>> 8) == 0x444f53 && (dosType & 0xff) <= 7) {
				return "DOS" + (dosType & 0xff);
			}
			var chars = new StringBuilder();
			for (int shift = 24; shift >= 0; shift -= 8) {
				int c = (dosType >>> shift) & 0xff;
				chars.append(c >= 0x20 && c < 0x7f ? (char) c : (char) ('0' + (c % 10)));
			}
			return chars.toString();
		}

		/**
		 * @param imageSize the bytes of the image
		 * @return why the partition can't be opened, or null when it can: an AmigaDOS file system with blocks of 512
		 * bytes and 2 reserved blocks, which is in the image
		 */
		String getNotSupportedReason(long imageSize) {
			if ((dosType >>> 8) != 0x444f53) {
				return "The file system " + getDosTypeName() + " of " + name + " is not supported, only AmigaDOS (DOS0 to DOS7).";
			} else if (blockLongs != BSIZE / 4 || sectorsPerBlock != 1 || reserved != 2) {
				return "Only partitions with blocks of 512 bytes and 2 reserved blocks are supported, not " + name + '.';
			} else if ((startBlock + blocks) * BSIZE > imageSize || blocks < 4) {
				return name + " is not inside the image.";
			}
			return null;
		}
	}

	private Rdb() {
	}

	/**
	 * Make a new hard disk: the RDSK block and a PART block for each partition in the first cylinder, and each
	 * partition formatted after it. AmigaDOS of Kickstart 2.0 and later has these file systems, so the disk needs
	 * none of its own.
	 * @param partitions the partitions
	 * @return the image
	 * @throws CbmException when the partitions are not valid, see {@link HardDiskPartition#check(List)}, or there
	 * isn't memory enough for the image
	 */
	static byte[] create(List<HardDiskPartition> partitions) throws CbmException {
		HardDiskPartition.check(partitions);
		long cylinders = 1;
		for (var p : partitions) {
			cylinders += (long) p.getMegabytes() * CYLINDERS_PER_MB;
		}
		long size = cylinders * NEW_CYLINDER_BLOCKS * BSIZE;
		if (size > Integer.MAX_VALUE) {
			throw new CbmException("A new hard disk can be at most " + HardDiskPartition.MAX_TOTAL_MB + " MB.");
		}
		Utility.checkHeapFor(size, "the new hard disk");
		var image = new byte[(int) size];
		putLong(image, 0, 0, RDSK);
		putLong(image, 0, 1, SUMMED_LONGS);
		putLong(image, 0, 3, HOST_ID);
		putLong(image, 0, 4, BSIZE);
		putLong(image, 0, 6, NO_BLOCK);
		putLong(image, 0, 7, 1);
		for (int i = 8; i < 16; i++) {
			// No file systems, drive init code or bad blocks
			putLong(image, 0, i, NO_BLOCK);
		}
		putLong(image, 0, 16, (int) cylinders);
		putLong(image, 0, 17, NEW_SECTORS);
		putLong(image, 0, 18, NEW_HEADS);
		putLong(image, 0, 19, 1);
		putLong(image, 0, 20, (int) cylinders);
		putLong(image, 0, 24, (int) cylinders);
		putLong(image, 0, 25, (int) cylinders);
		putLong(image, 0, 26, 3);
		putLong(image, 0, 32, 0);
		putLong(image, 0, 33, NEW_CYLINDER_BLOCKS - 1);
		putLong(image, 0, 34, 1);
		putLong(image, 0, 35, (int) cylinders - 1);
		putLong(image, 0, 36, NEW_CYLINDER_BLOCKS);
		putLong(image, 0, 38, partitions.size());
		putString(image, 0, 160, "DROID64", 8);
		putString(image, 0, 168, "HARDDISK", 16);
		putString(image, 0, 184, "1.0", 4);
		checksum(image, 0);
		int lowCyl = 1;
		for (int i = 0; i < partitions.size(); i++) {
			var p = partitions.get(i);
			int cyls = p.getMegabytes() * CYLINDERS_PER_MB;
			writePartition(image, 1 + i, i + 1 < partitions.size() ? 2 + i : NO_BLOCK, p, lowCyl, lowCyl + cyls - 1);
			checksum(image, 1 + i);
			var fs = AdfWriter.format(cyls * NEW_CYLINDER_BLOCKS, p.getDosType(), p.getVolume());
			System.arraycopy(fs, 0, image, lowCyl * NEW_CYLINDER_BLOCKS * BSIZE, fs.length);
			lowCyl += cyls;
		}
		return image;
	}

	/** Write a PART block, with its DosEnvVec from long 32. The first partition is bootable. */
	private static void writePartition(byte[] image, int block, int next, HardDiskPartition p, int lowCyl, int highCyl) {
		putLong(image, block, 0, PART);
		putLong(image, block, 1, SUMMED_LONGS);
		putLong(image, block, 3, HOST_ID);
		putLong(image, block, 4, next);
		putLong(image, block, 5, block == 1 ? PART_BOOTABLE : 0);
		putLong(image, block, 6, NO_BLOCK);
		putLong(image, block, 7, NO_BLOCK);
		var name = p.getName().getBytes(StandardCharsets.ISO_8859_1);
		image[block * BSIZE + 36] = (byte) name.length;
		System.arraycopy(name, 0, image, block * BSIZE + 37, name.length);
		putLong(image, block, 32, 16);
		putLong(image, block, 33, BSIZE / 4);
		putLong(image, block, 35, NEW_HEADS);
		putLong(image, block, 36, 1);
		putLong(image, block, 37, NEW_SECTORS);
		putLong(image, block, 38, 2);
		putLong(image, block, 41, lowCyl);
		putLong(image, block, 42, highCyl);
		putLong(image, block, 43, 30);
		putLong(image, block, 45, 0x00fe0000);
		putLong(image, block, 46, 0x7ffffffe);
		putLong(image, block, 48, DOS | p.getDosType());
	}

	private static void putLong(byte[] data, int block, int index, int value) {
		int pos = block * BSIZE + index * 4;
		data[pos] = (byte) (value >>> 24);
		data[pos + 1] = (byte) (value >>> 16);
		data[pos + 2] = (byte) (value >>> 8);
		data[pos + 3] = (byte) value;
	}

	private static void putString(byte[] data, int block, int offset, String text, int length) {
		var bytes = text.getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(bytes, 0, data, block * BSIZE + offset, Math.min(bytes.length, length));
	}

	/** Write the checksum in long 2, which makes the sum of the summed longs 0 */
	private static void checksum(byte[] data, int block) {
		putLong(data, block, 2, 0);
		int sum = 0;
		for (int i = 0; i < SUMMED_LONGS; i++) {
			sum += getLong(data, block, i);
		}
		putLong(data, block, 2, -sum);
	}

	private static int getLong(byte[] data, long block, int index) {
		long pos = block * BSIZE + index * 4L;
		if (pos < 0 || pos + 4 > data.length) {
			return 0;
		}
		int p = (int) pos;
		return ((data[p] & 0xff) << 24) | ((data[p + 1] & 0xff) << 16) | ((data[p + 2] & 0xff) << 8) | (data[p + 3] & 0xff);
	}

	/** @return true when the block has the ID and the sum of its summed longs is 0 */
	private static boolean isBlock(byte[] data, long block, int id) {
		if (getLong(data, block, 0) != id) {
			return false;
		}
		int summed = getLong(data, block, 1);
		if (summed < 2 || summed > BSIZE / 4) {
			return false;
		}
		int sum = 0;
		for (int i = 0; i < summed; i++) {
			sum += getLong(data, block, i);
		}
		return sum == 0;
	}

	/** @return the block of the RDSK block, or -1 when the image has none */
	static int findRdsk(byte[] data) {
		for (int block = 0; block < RDB_LOCATION_LIMIT; block++) {
			if (isBlock(data, block, RDSK)) {
				return block;
			}
		}
		return -1;
	}

	/**
	 * @param data the image
	 * @return the partitions of the image, in the order of the list, or empty when the image has no RDB
	 */
	static List<Partition> read(byte[] data) {
		var partitions = new ArrayList<Partition>();
		int rdsk = findRdsk(data);
		if (rdsk < 0 || getLong(data, rdsk, 4) != BSIZE) {
			return partitions;
		}
		long part = getLong(data, rdsk, 7) & 0xffffffffL;
		while (part != (NO_BLOCK & 0xffffffffL) && partitions.size() < MAX_PARTITIONS && isBlock(data, part, PART)) {
			partitions.add(readPartition(data, part));
			part = getLong(data, part, 4) & 0xffffffffL;
		}
		return partitions;
	}

	/** Read a PART block: the drive name and the DosEnvVec from long 32. */
	private static Partition readPartition(byte[] data, long part) {
		int pos = (int) (part * BSIZE) + 36;
		int nameLength = Math.min(data[pos] & 0xff, 31);
		var name = new String(data, pos + 1, nameLength, StandardCharsets.ISO_8859_1);
		int blockLongs = getLong(data, part, 33);
		int surfaces = getLong(data, part, 35);
		int sectorsPerBlock = getLong(data, part, 36);
		int blocksPerTrack = getLong(data, part, 37);
		int reserved = getLong(data, part, 38);
		long lowCyl = getLong(data, part, 41) & 0xffffffffL;
		long highCyl = getLong(data, part, 42) & 0xffffffffL;
		int dosType = getLong(data, part, 48);
		long blocksPerCyl = (long) surfaces * blocksPerTrack;
		long blocks = highCyl >= lowCyl ? (highCyl - lowCyl + 1) * blocksPerCyl : 0;
		return new Partition(name.isEmpty() ? "DH" + part : name, lowCyl * blocksPerCyl, blocks, dosType, reserved, blockLongs, sectorsPerBlock);
	}
}
