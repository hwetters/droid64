package droid64.d64;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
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
 * Writes files and directories of the Amiga file system in an ADF image, like AmigaDOS does, as described in "The
 * .ADF (Amiga Disk File) format FAQ" by Laurent Cl&eacute;vy (http://lclevy.free.fr/adflib/adf_info.html).
 * <p>
 * The old (OFS, DOS0) and the fast (FFS, DOS1) file systems are written, also in international mode (DOS2 and DOS3),
 * which only changes how names are hashed, with a directory cache (DOS4 and DOS5), and with long names (DOS6 and
 * DOS7), which all are in international mode.
 * <p>
 * With long names, a file or directory has a name of up to 107 characters, which is with its comment in a field of
 * 112 bytes where the name, the comment and the date are on other disks. A comment which doesn't fit after the name
 * is in a comment block of its own. The date is after that field. The root block keeps its short name, and has the
 * number of used blocks.
 * <p>
 * On a disk with a directory cache, each directory has a chain of cache blocks with a short record of each of its
 * entries, which AmigaDOS lists the directory from. The cache of a directory is written again after each change of
 * it, from the header blocks of its entries.
 * <p>
 * Blocks are 512 bytes with big endian longs. A header block (the root, a directory or a file) has a hash table of
 * 72 entries, where the entries of a directory are found by the hash of their names, with the entries of the same
 * hash in a chain. The bitmap has a bit for each block after the two boot blocks, set when the block is free.
 */
final class AdfWriter {

	static final int BSIZE = 512;
	private static final int RESERVED_BLOCKS = 2;
	private static final int HT_SIZE = BSIZE / 4 - 56;
	private static final int T_HEADER = 2;
	private static final int T_DATA = 8;
	private static final int T_LIST = 16;
	private static final int T_DIRCACHE = 33;
	private static final int ST_ROOT = 1;
	private static final int ST_USERDIR = 2;
	private static final int ST_FILE = -3;
	/** The longest name of a file, directory or disk */
	static final int MAX_NAME_LENGTH = 30;
	/** The longest name of a file or directory on a disk with long names, DOS6 and DOS7 */
	static final int MAX_LONG_NAME_LENGTH = 107;
	/** The data in an OFS data block, after its header of 24 bytes */
	private static final int OFS_DATA_SIZE = BSIZE - 24;
	/** Data block pointers in a file header or extension block */
	private static final int BLOCKS_PER_TABLE = 72;

	// Offsets in a block
	private static final int OWN_KEY = 4;
	private static final int HIGH_SEQ = 8;
	private static final int HT_SIZE_POS = 12;
	private static final int FIRST_DATA = 16;
	private static final int CHECKSUM = 20;
	private static final int HASH_TABLE = 24;
	/** The first data block pointer, from where the table of a file header or extension block goes down */
	private static final int DATA_TABLE = BSIZE - 204;
	private static final int BYTE_SIZE = BSIZE - 188;
	private static final int BM_FLAG = BSIZE - 200;
	private static final int BM_PAGES = BSIZE - 196;
	private static final int BM_EXT = BSIZE - 96;
	private static final int BITMAP_PAGES_IN_ROOT = 25;
	/** Bitmap block pointers in a bitmap extension block, before the pointer to the next one */
	private static final int EXTENSION_PAGES = BSIZE / 4 - 1;
	/** The smallest disk which is made: the boot blocks, the root and its bitmap block, and room for a file */
	private static final int MIN_BLOCKS = 8;
	/** The date of the last change of an entry, and of the root */
	private static final int DATE = BSIZE - 92;
	private static final int NAME = BSIZE - 80;
	/** The date of the last change of the disk, in the root */
	private static final int DISK_DATE = BSIZE - 40;
	private static final int CREATION_DATE = BSIZE - 28;
	private static final int HASH_CHAIN = BSIZE - 16;
	private static final int PARENT = BSIZE - 12;
	private static final int EXTENSION = BSIZE - 8;
	private static final int SEC_TYPE = BSIZE - 4;
	private static final int PROTECT = BSIZE - 192;
	private static final int COMMENT = BSIZE - 184;
	private static final int MAX_COMMENT_LENGTH = 79;
	// Offsets in a directory cache block, and in its records
	private static final int DC_PARENT = 8;
	private static final int DC_RECORDS = 12;
	private static final int DC_NEXT = 16;
	private static final int DC_DATA = 24;
	private static final int DCR_SIZE = 4;
	private static final int DCR_PROTECT = 8;
	private static final int DCR_DAYS = 16;
	private static final int DCR_TYPE = 22;
	private static final int DCR_NAME = 23;
	/** A record without its name and comment: up to the length of the name, and the length of the comment */
	private static final int DCR_FIXED = 25;
	/** The highest file system type which is written: DOS7, FFS with long names */
	static final int MAX_WRITABLE_DOS_TYPE = 7;
	// Long names: the name and comment field, the comment block, the date, and the used blocks in the root
	private static final int LN_NAME_AND_COMMENT = BSIZE - 184;
	private static final int LN_FIELD_SIZE = 112;
	private static final int LN_COMMENT_BLOCK = BSIZE - 72;
	private static final int LN_DATE = BSIZE - 60;
	private static final int ROOT_BLOCKS_USED = BSIZE - 44;
	private static final int ROOT_FS_TYPE = BSIZE - 16;
	private static final int T_COMMENT = 64;
	private static final int CB_HEADER = 8;
	private static final int CB_COMMENT = 24;
	// Offsets in an OFS data block
	private static final int OFS_HEADER_KEY = 4;
	private static final int OFS_SEQ_NUM = 8;
	private static final int OFS_DATA_LENGTH = 12;
	private static final int OFS_NEXT_DATA = 16;
	/** Bits for blocks in a bitmap block, after its checksum */
	private static final int BITS_PER_BITMAP = (BSIZE / 4 - 1) * 32;
	private static final LocalDate AMIGA_EPOCH = LocalDate.of(1978, 1, 1);

	private final byte[] disk;
	private final int numBlocks;
	private final int root;
	private final boolean ffs;
	private final boolean international;
	/** Directories have a cache of their entries, on DOS4 and DOS5 */
	private final boolean dirCache;
	/** Files and directories have long names, on DOS6 and DOS7 */
	private final boolean longNames;
	/** The used blocks after the boot blocks, which the root of a disk with long names has */
	private int usedBlocks;
	private final List<Integer> bitmapPages;
	/** The bitmap blocks which were changed, whose checksums are written last */
	private final List<Integer> changedBitmapPages = new ArrayList<>();

	/**
	 * @param disk the image, which is changed in place
	 * @throws CbmException when the file system can't be written, see {@link #getNotWritableReason(byte[])}
	 */
	AdfWriter(byte[] disk) throws CbmException {
		var reason = getNotWritableReason(disk);
		if (reason != null) {
			throw new CbmException(reason);
		}
		this.disk = disk;
		this.root = findRootBlock(disk);
		this.numBlocks = getPartitionBlocks(disk, root);
		this.ffs = (disk[3] & 1) != 0;
		this.dirCache = isDirCache(disk[3]);
		this.longNames = isLongNames(disk[3]);
		this.international = isInternational(disk[3]);
		this.bitmapPages = readBitmapPages();
		this.usedBlocks = longNames ? numBlocks - RESERVED_BLOCKS - getFreeBlocks() : 0;
	}

	/**
	 * @param disk an ADF image
	 * @return why files can't be written on it, or null when they can
	 */
	static String getNotWritableReason(byte[] disk) {
		if (disk == null || disk.length < 4 * BSIZE || disk[0] != 'D' || disk[1] != 'O' || disk[2] != 'S') {
			return "The image has no AmigaDOS file system.";
		} else if ((disk[3] & 0xff) > MAX_WRITABLE_DOS_TYPE) {
			return "The file system DOS" + (disk[3] & 0xff) + " is not one of AmigaDOS, DOS0 to DOS7.";
		}
		int root = findRootBlock(disk);
		if (!isRootBlock(disk, root)) {
			return "The root block is not valid.";
		} else if (getLong(disk, root, BM_FLAG) != -1) {
			return "The bitmap of the disk is not marked as valid. Let an Amiga validate the disk first.";
		}
		return null;
	}

	/** @return true for the file systems with a directory cache, DOS4 and DOS5 */
	static boolean isDirCache(byte dosType) {
		return dosType == 4 || dosType == 5;
	}

	/** @return true for the file systems with long names, DOS6 and DOS7 */
	static boolean isLongNames(byte dosType) {
		return dosType == 6 || dosType == 7;
	}

	/** @return the longest name of a file or directory on a disk of the file system */
	static int getMaxNameLength(byte dosType) {
		return isLongNames(dosType) ? MAX_LONG_NAME_LENGTH : MAX_NAME_LENGTH;
	}

	/** @return true for international mode, DOS2 and DOS3, which the directory cache (and long names) imply */
	static boolean isInternational(byte dosType) {
		return (dosType & 2) != 0 || (dosType & 0xff) >= 4;
	}

	/** How far below the middle of the image the root block is looked for: half of a large cylinder */
	private static final int ROOT_SEARCH = 4096;

	/**
	 * Find the root block. AmigaDOS puts it in the middle of the partition, which covers whole cylinders, so in an
	 * image which is a bit larger than its partition, like a hard file of FS-UAE, it is a bit below the middle of the
	 * image. A bootable disk may also point to it from its boot block.
	 * @param disk the image
	 * @return the root block, or the middle of the image when no root block is found
	 */
	static int findRootBlock(byte[] disk) {
		int blocks = disk.length / BSIZE;
		int middle = blocks / 2;
		if (isRootBlock(disk, middle)) {
			return middle;
		}
		int fromBoot = blocks > 0 ? getLong(disk, 0, 8) : 0;
		if (fromBoot >= RESERVED_BLOCKS && fromBoot < blocks && isRootBlock(disk, fromBoot)) {
			return fromBoot;
		}
		for (int block = middle - 1; block >= Math.max(RESERVED_BLOCKS, middle - ROOT_SEARCH); block--) {
			if (isRootBlock(disk, block)) {
				return block;
			}
		}
		return middle;
	}

	/**
	 * @param root the root block
	 * @return the blocks of the partition: all of the image when the root is in its middle, and else twice the root
	 * block, as the root is in the middle of the partition
	 */
	static int getPartitionBlocks(byte[] disk, int root) {
		int blocks = disk.length / BSIZE;
		return root == blocks / 2 ? blocks : Math.min(blocks, 2 * root);
	}

	/** @return true for a root block: its type, a hash table of 72 entries and a valid checksum */
	static boolean isRootBlock(byte[] disk, int block) {
		return block >= RESERVED_BLOCKS && (block + 1) * BSIZE <= disk.length && getLong(disk, block, 0) == T_HEADER
				&& getLong(disk, block, SEC_TYPE) == ST_ROOT && getLong(disk, block, HT_SIZE_POS) == HT_SIZE
				&& calcChecksum(disk, block, CHECKSUM) == getLong(disk, block, CHECKSUM);
	}

	// Blocks

	private static int getLong(byte[] data, int block, int offset) {
		int pos = block * BSIZE + offset;
		return ((data[pos] & 0xff) << 24) | ((data[pos + 1] & 0xff) << 16) | ((data[pos + 2] & 0xff) << 8) | (data[pos + 3] & 0xff);
	}

	private int get(int block, int offset) {
		return getLong(disk, block, offset);
	}

	private static void putLong(byte[] data, int block, int offset, int value) {
		int pos = block * BSIZE + offset;
		data[pos] = (byte) (value >>> 24);
		data[pos + 1] = (byte) (value >>> 16);
		data[pos + 2] = (byte) (value >>> 8);
		data[pos + 3] = (byte) value;
	}

	private void put(int block, int offset, int value) {
		putLong(disk, block, offset, value);
	}

	/** @return the checksum which makes the sum of all longs of the block 0, leaving out the checksum itself */
	private static int calcChecksum(byte[] data, int block, int checksumOffset) {
		int sum = 0;
		for (int offset = 0; offset < BSIZE; offset += 4) {
			if (offset != checksumOffset) {
				sum += getLong(data, block, offset);
			}
		}
		return -sum;
	}

	private void writeChecksum(int block) {
		put(block, CHECKSUM, calcChecksum(disk, block, CHECKSUM));
	}

	private void clear(int block) {
		Arrays.fill(disk, block * BSIZE, (block + 1) * BSIZE, (byte) 0);
	}

	// Bitmap

	private List<Integer> readBitmapPages() throws CbmException {
		var pages = new ArrayList<Integer>();
		for (int i = 0; i < BITMAP_PAGES_IN_ROOT; i++) {
			pages.add(get(root, BM_PAGES + 4 * i));
		}
		int ext = get(root, BM_EXT);
		for (int n = 0; ext != 0; n++) {
			if (ext < RESERVED_BLOCKS || ext >= numBlocks || n > numBlocks) {
				throw new CbmException("The bitmap extension block " + ext + " is not on the disk.");
			}
			for (int i = 0; i < EXTENSION_PAGES; i++) {
				pages.add(get(ext, 4 * i));
			}
			ext = get(ext, BSIZE - 4);
		}
		int needed = (numBlocks - RESERVED_BLOCKS + BITS_PER_BITMAP - 1) / BITS_PER_BITMAP;
		for (int i = 0; i < needed; i++) {
			int page = pages.get(i);
			if (page < RESERVED_BLOCKS || page >= numBlocks) {
				throw new CbmException("The bitmap block " + page + " is not on the disk.");
			}
		}
		return pages.subList(0, needed);
	}

	boolean isFree(int block) {
		int index = block - RESERVED_BLOCKS;
		int page = bitmapPages.get(index / BITS_PER_BITMAP);
		int bit = index % BITS_PER_BITMAP;
		return (get(page, 4 + 4 * (bit / 32)) & (1 << (bit % 32))) != 0;
	}

	private void setFree(int block, boolean free) {
		int index = block - RESERVED_BLOCKS;
		int page = bitmapPages.get(index / BITS_PER_BITMAP);
		int bit = index % BITS_PER_BITMAP;
		int offset = 4 + 4 * (bit / 32);
		int word = get(page, offset);
		boolean wasFree = (word & (1 << (bit % 32))) != 0;
		if (wasFree != free) {
			usedBlocks += free ? -1 : 1;
		}
		put(page, offset, free ? word | (1 << (bit % 32)) : word & ~(1 << (bit % 32)));
		if (!changedBitmapPages.contains(page)) {
			changedBitmapPages.add(page);
		}
	}

	/** @return the number of free blocks */
	int getFreeBlocks() {
		int free = 0;
		for (int block = RESERVED_BLOCKS; block < numBlocks; block++) {
			if (isFree(block)) {
				free++;
			}
		}
		return free;
	}

	/**
	 * Take a free block, like AmigaDOS does: from the root block up to the last block, and then from the first
	 * block after the boot blocks.
	 * @return the block, which is marked as used
	 * @throws CbmException when the disk is full
	 */
	private int allocate() throws CbmException {
		for (int i = 0; i < numBlocks - RESERVED_BLOCKS; i++) {
			int block = root + i < numBlocks ? root + i : RESERVED_BLOCKS + (root + i - numBlocks);
			if (isFree(block)) {
				setFree(block, false);
				return block;
			}
		}
		throw new CbmException("The disk is full.");
	}

	/** Write the checksums of the changed bitmap blocks, and the dates of the change in the root. */
	private void finish(int changedDir) throws CbmException {
		writeDate(changedDir, getDateOffset(changedDir));
		writeDate(root, DATE);
		writeDate(root, DISK_DATE);
		if (longNames) {
			put(root, ROOT_BLOCKS_USED, usedBlocks);
		}
		if (dirCache) {
			// The record of a directory in the cache of its parent has its date, which was changed too
			writeCache(changedDir);
			if (changedDir != root) {
				writeCache(get(changedDir, PARENT));
			}
		}
		for (int page : changedBitmapPages) {
			putLong(disk, page, 0, calcChecksum(disk, page, 0));
		}
		changedBitmapPages.clear();
		if (changedDir != root) {
			writeChecksum(changedDir);
		}
		writeChecksum(root);
	}

	// Directory cache

	/** @return the header blocks of the entries of a directory, from its hash table and their hash chains */
	private List<Integer> getEntries(int dir) throws CbmException {
		var entries = new ArrayList<Integer>();
		for (int i = 0; i < HT_SIZE; i++) {
			for (int block = get(dir, HASH_TABLE + 4 * i); block != 0; block = get(block, HASH_CHAIN)) {
				if (block < RESERVED_BLOCKS || block >= numBlocks || entries.size() > numBlocks) {
					throw new CbmException("The directory \"" + getName(dir) + "\" has an entry outside the disk.");
				}
				entries.add(block);
			}
		}
		return entries;
	}

	/** @return the cache blocks of a directory, in the order of their chain */
	private List<Integer> getCacheBlocks(int dir) throws CbmException {
		var blocks = new ArrayList<Integer>();
		for (int block = get(dir, EXTENSION); block != 0; block = get(block, DC_NEXT)) {
			if (block < RESERVED_BLOCKS || block >= numBlocks || get(block, 0) != T_DIRCACHE || blocks.contains(block)) {
				throw new CbmException("The directory cache of \"" + getName(dir) + "\" has a block which isn't one.");
			}
			blocks.add(block);
		}
		return blocks;
	}

	/** @return the entries of the records in the cache blocks, in their order */
	private List<Integer> getCachedEntries(List<Integer> blocks) {
		var entries = new ArrayList<Integer>();
		for (int block : blocks) {
			int offset = DC_DATA;
			int count = get(block, DC_RECORDS);
			for (int i = 0; i < count && offset + DCR_FIXED <= BSIZE; i++) {
				entries.add(get(block, offset));
				offset += getRecordSize(block * BSIZE + offset);
			}
		}
		return entries;
	}

	/** @return the bytes of a record at the position in the disk, with its name and comment */
	private int getRecordSize(int pos) {
		int nameLength = disk[pos + DCR_NAME] & 0xff;
		int commentLength = pos + DCR_NAME + 1 + nameLength < disk.length ? disk[pos + DCR_NAME + 1 + nameLength] & 0xff : 0;
		return (DCR_FIXED + nameLength + commentLength + 1) & ~1;
	}

	/** @return the record of an entry, from its header block: its size, protection bits, date, type, name and comment */
	private byte[] getRecord(int entry) {
		var name = getName(entry).getBytes(StandardCharsets.ISO_8859_1);
		int commentLength = Math.min(disk[entry * BSIZE + COMMENT] & 0xff, MAX_COMMENT_LENGTH);
		var entryRecord = new byte[(DCR_FIXED + name.length + commentLength + 1) & ~1];
		putLong(entryRecord, 0, 0, entry);
		boolean file = get(entry, SEC_TYPE) == ST_FILE;
		putLong(entryRecord, 0, DCR_SIZE, file ? get(entry, BYTE_SIZE) : 0);
		putLong(entryRecord, 0, DCR_PROTECT, get(entry, PROTECT));
		// The date is three words: days, minutes and ticks
		for (int i = 0; i < 3; i++) {
			int value = get(entry, DATE + 4 * i);
			entryRecord[DCR_DAYS + 2 * i] = (byte) (value >>> 8);
			entryRecord[DCR_DAYS + 2 * i + 1] = (byte) value;
		}
		entryRecord[DCR_TYPE] = (byte) get(entry, SEC_TYPE);
		entryRecord[DCR_NAME] = (byte) name.length;
		System.arraycopy(name, 0, entryRecord, DCR_NAME + 1, name.length);
		entryRecord[DCR_NAME + 1 + name.length] = (byte) commentLength;
		System.arraycopy(disk, entry * BSIZE + COMMENT + 1, entryRecord, DCR_NAME + 2 + name.length, commentLength);
		return entryRecord;
	}

	/**
	 * Write the cache of a directory again, from its entries. The records keep their order, and the records of new
	 * entries come after them, like AmigaDOS adds them. The cache blocks are used again, more are taken when they
	 * are needed, and the ones which are left over are freed. A directory always has a cache block, also when it is
	 * empty.
	 */
	private void writeCache(int dir) throws CbmException {
		var entries = getEntries(dir);
		var blocks = getCacheBlocks(dir);
		var order = new ArrayList<Integer>();
		for (int entry : getCachedEntries(blocks)) {
			if (entries.contains(entry) && !order.contains(entry)) {
				order.add(entry);
			}
		}
		entries.stream().filter(e -> !order.contains(e)).sorted().forEach(order::add);
		// The records of each block
		var groups = new ArrayList<List<byte[]>>();
		var group = new ArrayList<byte[]>();
		int used = DC_DATA;
		for (int entry : order) {
			var entryRecord = getRecord(entry);
			if (used + entryRecord.length > BSIZE) {
				groups.add(group);
				group = new ArrayList<>();
				used = DC_DATA;
			}
			group.add(entryRecord);
			used += entryRecord.length;
		}
		groups.add(group);
		while (blocks.size() < groups.size()) {
			blocks.add(allocate());
		}
		while (blocks.size() > groups.size()) {
			setFree(blocks.remove(blocks.size() - 1), true);
		}
		for (int i = 0; i < blocks.size(); i++) {
			int block = blocks.get(i);
			clear(block);
			put(block, 0, T_DIRCACHE);
			put(block, OWN_KEY, block);
			put(block, DC_PARENT, dir);
			put(block, DC_RECORDS, groups.get(i).size());
			put(block, DC_NEXT, i + 1 < blocks.size() ? blocks.get(i + 1) : 0);
			int offset = block * BSIZE + DC_DATA;
			for (var entryRecord : groups.get(i)) {
				System.arraycopy(entryRecord, 0, disk, offset, entryRecord.length);
				offset += entryRecord.length;
			}
			writeChecksum(block);
		}
		put(dir, EXTENSION, blocks.get(0));
		writeChecksum(dir);
	}

	/** Free the cache blocks of a directory which is deleted. */
	private void freeCache(int dir) throws CbmException {
		for (int block : getCacheBlocks(dir)) {
			setFree(block, true);
		}
	}

	// Dates

	private void writeDate(int block, int offset) {
		var now = LocalDateTime.now();
		long days = Duration.between(AMIGA_EPOCH.atStartOfDay(), now.toLocalDate().atStartOfDay()).toDays();
		put(block, offset, (int) days);
		put(block, offset + 4, now.getHour() * 60 + now.getMinute());
		put(block, offset + 8, now.getSecond() * 50 + now.getNano() / 20_000_000);
	}

	// Names

	/**
	 * @param name a file name
	 * @return the name as the Amiga can have it: without : and /, characters which aren't Latin-1, and control
	 * characters, and at most 30 characters long
	 */
	static String getAmigaName(String name) {
		return getAmigaName(name, MAX_NAME_LENGTH);
	}

	/**
	 * @param name a file name
	 * @param maxLength the longest name, 30 or 107 on a disk with long names
	 * @return the name as the Amiga can have it, see {@link #getAmigaName(String)}, at most maxLength characters long
	 */
	static String getAmigaName(String name, int maxLength) {
		var out = new StringBuilder();
		for (char c : (name == null ? Utility.EMPTY : name.trim()).toCharArray()) {
			if (c >= 0x20 && c != 0x7f && c <= 0xff && c != ':' && c != '/' && !(c >= 0x80 && c < 0xa0) && out.length() < maxLength) {
				out.append(c);
			}
		}
		return out.toString();
	}

	private static void checkName(String name) throws CbmException {
		if (name == null || name.isEmpty() || !name.equals(getAmigaName(name))) {
			throw new CbmException("Not a valid Amiga name: \"" + name + "\". It must have 1 to 30 characters, without : and /.");
		}
	}

	private int toUpper(int c) {
		return toUpper(c, international);
	}

	/** @return the character in upper case, like AmigaDOS: a-z, and in international mode also Latin-1 letters */
	private static int toUpper(int c, boolean international) {
		if (c >= 'a' && c <= 'z' || international && c >= 224 && c <= 254 && c != 247) {
			return c - ('a' - 'A');
		}
		return c;
	}

	/** @return the index in a hash table of a name: the hash function of AmigaDOS, which ignores case */
	private int hash(String name) {
		var bytes = name.getBytes(StandardCharsets.ISO_8859_1);
		int hash = bytes.length;
		for (byte b : bytes) {
			hash = (hash * 13 + toUpper(b & 0xff)) & 0x7ff;
		}
		return hash % HT_SIZE;
	}

	private boolean isSameName(String a, String b) {
		return isSameName(a, b, international);
	}

	/**
	 * @param international true for international mode, where Latin-1 letters have cases too
	 * @return true when the names are the same, without regard to case, like AmigaDOS compares them
	 */
	static boolean isSameName(String a, String b, boolean international) {
		if (a.length() != b.length()) {
			return false;
		}
		for (int i = 0; i < a.length(); i++) {
			if (toUpper(a.charAt(i), international) != toUpper(b.charAt(i), international)) {
				return false;
			}
		}
		return true;
	}

	/** @return the date of the last change of a file or directory: after the long names, or before the short ones */
	private int getDateOffset(int block) {
		return longNames && block != root ? LN_DATE : DATE;
	}

	private String getName(int block) {
		if (longNames && block != root) {
			int pos = block * BSIZE + LN_NAME_AND_COMMENT;
			int length = Math.min(disk[pos] & 0xff, LN_FIELD_SIZE - 2);
			return new String(disk, pos + 1, length, StandardCharsets.ISO_8859_1);
		}
		int length = Math.min(disk[block * BSIZE + NAME] & 0xff, MAX_NAME_LENGTH);
		return new String(disk, block * BSIZE + NAME + 1, length, StandardCharsets.ISO_8859_1);
	}

	private void writeName(int block, String name) throws CbmException {
		if (longNames && block != root) {
			writeLongName(block, name, getComment(block));
			return;
		}
		var bytes = name.getBytes(StandardCharsets.ISO_8859_1);
		Arrays.fill(disk, block * BSIZE + NAME, block * BSIZE + NAME + MAX_NAME_LENGTH + 2, (byte) 0);
		disk[block * BSIZE + NAME] = (byte) bytes.length;
		System.arraycopy(bytes, 0, disk, block * BSIZE + NAME + 1, bytes.length);
	}

	/** @return the comment of a file or directory: after its long name, or in its comment block */
	private String getComment(int block) {
		if (!longNames) {
			int length = Math.min(disk[block * BSIZE + COMMENT] & 0xff, MAX_COMMENT_LENGTH);
			return new String(disk, block * BSIZE + COMMENT + 1, length, StandardCharsets.ISO_8859_1);
		}
		int pos = block * BSIZE + LN_NAME_AND_COMMENT;
		int nameLength = Math.min(disk[pos] & 0xff, LN_FIELD_SIZE - 2);
		int length = disk[pos + 1 + nameLength] & 0xff;
		if (length > 0) {
			return new String(disk, pos + 2 + nameLength, Math.min(length, LN_FIELD_SIZE - 2 - nameLength), StandardCharsets.ISO_8859_1);
		}
		int commentBlock = get(block, LN_COMMENT_BLOCK);
		if (commentBlock >= RESERVED_BLOCKS && commentBlock < numBlocks && get(commentBlock, 0) == T_COMMENT) {
			int cpos = commentBlock * BSIZE + CB_COMMENT;
			return new String(disk, cpos + 1, Math.min(disk[cpos] & 0xff, MAX_COMMENT_LENGTH), StandardCharsets.ISO_8859_1);
		}
		return Utility.EMPTY;
	}

	private void writeComment(int block, String comment) throws CbmException {
		if (longNames) {
			writeLongName(block, getName(block), comment);
			return;
		}
		var bytes = comment.getBytes(StandardCharsets.ISO_8859_1);
		int length = Math.min(bytes.length, MAX_COMMENT_LENGTH);
		Arrays.fill(disk, block * BSIZE + COMMENT, block * BSIZE + COMMENT + MAX_COMMENT_LENGTH + 1, (byte) 0);
		disk[block * BSIZE + COMMENT] = (byte) length;
		System.arraycopy(bytes, 0, disk, block * BSIZE + COMMENT + 1, length);
	}

	/**
	 * Write the long name and the comment of a file or directory: both in the field for them when they fit, and else
	 * the comment in a comment block, which is taken, or freed when it isn't needed any more.
	 */
	private void writeLongName(int block, String name, String comment) throws CbmException {
		var nameBytes = name.getBytes(StandardCharsets.ISO_8859_1);
		var commentBytes = comment.getBytes(StandardCharsets.ISO_8859_1);
		int commentLength = Math.min(commentBytes.length, MAX_COMMENT_LENGTH);
		int pos = block * BSIZE + LN_NAME_AND_COMMENT;
		Arrays.fill(disk, pos, pos + LN_FIELD_SIZE, (byte) 0);
		disk[pos] = (byte) nameBytes.length;
		System.arraycopy(nameBytes, 0, disk, pos + 1, nameBytes.length);
		int commentBlock = get(block, LN_COMMENT_BLOCK);
		boolean hasBlock = commentBlock >= RESERVED_BLOCKS && commentBlock < numBlocks && get(commentBlock, 0) == T_COMMENT;
		if (nameBytes.length + commentLength <= LN_FIELD_SIZE - 2) {
			disk[pos + 1 + nameBytes.length] = (byte) commentLength;
			System.arraycopy(commentBytes, 0, disk, pos + 2 + nameBytes.length, commentLength);
			if (hasBlock) {
				setFree(commentBlock, true);
			}
			put(block, LN_COMMENT_BLOCK, 0);
			return;
		}
		if (!hasBlock) {
			commentBlock = allocate();
		}
		clear(commentBlock);
		put(commentBlock, 0, T_COMMENT);
		put(commentBlock, OWN_KEY, commentBlock);
		put(commentBlock, CB_HEADER, block);
		disk[commentBlock * BSIZE + CB_COMMENT] = (byte) commentLength;
		System.arraycopy(commentBytes, 0, disk, commentBlock * BSIZE + CB_COMMENT + 1, commentLength);
		writeChecksum(commentBlock);
		put(block, LN_COMMENT_BLOCK, commentBlock);
	}

	/** Free the comment block of a file or directory which is deleted. */
	private void freeCommentBlock(int block) {
		int commentBlock = longNames ? get(block, LN_COMMENT_BLOCK) : 0;
		if (commentBlock >= RESERVED_BLOCKS && commentBlock < numBlocks && get(commentBlock, 0) == T_COMMENT) {
			setFree(commentBlock, true);
		}
	}

	/** Check a name of a file or directory, which can be longer on a disk with long names. */
	private void checkEntryName(String name) throws CbmException {
		int max = longNames ? MAX_LONG_NAME_LENGTH : MAX_NAME_LENGTH;
		if (name == null || name.isEmpty() || !name.equals(getAmigaName(name, max))) {
			throw new CbmException("Not a valid Amiga name: \"" + name + "\". It must have 1 to " + max + " characters, without : and /.");
		}
	}

	// Directories

	private void checkDirectory(int dir) throws CbmException {
		int secType = get(dir, SEC_TYPE);
		if (dir < RESERVED_BLOCKS || dir >= numBlocks || get(dir, 0) != T_HEADER || (secType != ST_ROOT && secType != ST_USERDIR)) {
			throw new CbmException("Block " + dir + " is not a directory.");
		}
	}

	/**
	 * @return the header block of the entry with the name in the directory, or 0 when there is none
	 * @param except an entry which isn't counted, or 0
	 */
	int find(int dir, String name, int except) {
		int block = get(dir, HASH_TABLE + 4 * hash(name));
		for (int n = 0; block > 0 && block < numBlocks && n < numBlocks; n++) {
			if (block != except && isSameName(getName(block), name)) {
				return block;
			}
			block = get(block, HASH_CHAIN);
		}
		return 0;
	}

	/** Put an entry in the hash chain of its name in the directory, which AmigaDOS keeps sorted by block number. */
	private void link(int dir, int entry) {
		int slot = HASH_TABLE + 4 * hash(getName(entry));
		int head = get(dir, slot);
		if (head == 0 || entry < head) {
			put(entry, HASH_CHAIN, head);
			put(dir, slot, entry);
			return;
		}
		int prev = head;
		for (int next = get(prev, HASH_CHAIN); next != 0 && next < entry; next = get(prev, HASH_CHAIN)) {
			prev = next;
		}
		put(entry, HASH_CHAIN, get(prev, HASH_CHAIN));
		put(prev, HASH_CHAIN, entry);
		writeChecksum(prev);
	}

	/** Take an entry out of the hash chain of its name in the directory. */
	private void unlink(int dir, int entry) throws CbmException {
		int slot = HASH_TABLE + 4 * hash(getName(entry));
		int block = get(dir, slot);
		if (block == entry) {
			put(dir, slot, get(entry, HASH_CHAIN));
			return;
		}
		for (int n = 0; block != 0 && n < numBlocks; n++) {
			int next = get(block, HASH_CHAIN);
			if (next == entry) {
				put(block, HASH_CHAIN, get(entry, HASH_CHAIN));
				writeChecksum(block);
				return;
			}
			block = next;
		}
		throw new CbmException("\"" + getName(entry) + "\" is not in its directory.");
	}

	// Changes

	/**
	 * Save a file in a directory. Its name must not be taken, unless the other file is deleted next, like when it is
	 * overwritten.
	 * @param dir the header block of the directory, like the root
	 * @param name the name
	 * @param data the data
	 * @return the header block of the file
	 * @throws CbmException when the name is not valid, or the file doesn't fit. The image may then be changed, so
	 * the caller keeps a copy to go back to.
	 */
	int addFile(int dir, String name, byte[] data) throws CbmException {
		checkDirectory(dir);
		checkEntryName(name);
		int dataSize = ffs ? BSIZE : OFS_DATA_SIZE;
		int dataCount = (data.length + dataSize - 1) / dataSize;
		int extCount = dataCount > BLOCKS_PER_TABLE ? (dataCount - 1) / BLOCKS_PER_TABLE : 0;
		if (1 + dataCount + extCount > getFreeBlocks()) {
			throw new CbmException("The disk is full: " + name + " needs " + (1 + dataCount + extCount) + " blocks, but " + getFreeBlocks() + " are free.");
		}
		var dataBlocks = new int[dataCount];
		var extBlocks = new int[extCount];
		int header = allocate();
		allocateFileBlocks(dataBlocks, extBlocks);
		writeData(header, data, dataBlocks, dataSize);

		clear(header);
		put(header, 0, T_HEADER);
		put(header, OWN_KEY, header);
		writeTable(header, dataBlocks, 0);
		put(header, FIRST_DATA, dataCount > 0 ? dataBlocks[0] : 0);
		put(header, BYTE_SIZE, data.length);
		writeDate(header, getDateOffset(header));
		writeName(header, name);
		put(header, PARENT, dir);
		put(header, EXTENSION, extCount > 0 ? extBlocks[0] : 0);
		put(header, SEC_TYPE, ST_FILE);
		for (int i = 0; i < extCount; i++) {
			int ext = extBlocks[i];
			clear(ext);
			put(ext, 0, T_LIST);
			put(ext, OWN_KEY, ext);
			writeTable(ext, dataBlocks, (i + 1) * BLOCKS_PER_TABLE);
			put(ext, PARENT, header);
			put(ext, EXTENSION, i + 1 < extCount ? extBlocks[i + 1] : 0);
			put(ext, SEC_TYPE, ST_FILE);
			writeChecksum(ext);
		}
		link(dir, header);
		writeChecksum(header);
		finish(dir);
		return header;
	}

	/**
	 * Take the blocks of a file in the order AmigaDOS writes them: the data blocks of the file header first. Then, on
	 * FFS, the extension blocks and the rest of the data blocks, and on OFS each extension block before its data
	 * blocks.
	 */
	private void allocateFileBlocks(int[] dataBlocks, int[] extBlocks) throws CbmException {
		int next = 0;
		for (; next < Math.min(BLOCKS_PER_TABLE, dataBlocks.length); next++) {
			dataBlocks[next] = allocate();
		}
		for (int i = 0; i < extBlocks.length; i++) {
			extBlocks[i] = allocate();
			if (!ffs) {
				for (int end = Math.min(next + BLOCKS_PER_TABLE, dataBlocks.length); next < end; next++) {
					dataBlocks[next] = allocate();
				}
			}
		}
		for (; next < dataBlocks.length; next++) {
			dataBlocks[next] = allocate();
		}
	}

	/** Write the data blocks: on OFS each with a header which links the next one, and on FFS only the data. */
	private void writeData(int header, byte[] data, int[] dataBlocks, int dataSize) {
		for (int i = 0; i < dataBlocks.length; i++) {
			int block = dataBlocks[i];
			int from = i * dataSize;
			int count = Math.min(dataSize, data.length - from);
			clear(block);
			if (ffs) {
				System.arraycopy(data, from, disk, block * BSIZE, count);
			} else {
				put(block, 0, T_DATA);
				put(block, OFS_HEADER_KEY, header);
				put(block, OFS_SEQ_NUM, i + 1);
				put(block, OFS_DATA_LENGTH, count);
				put(block, OFS_NEXT_DATA, i + 1 < dataBlocks.length ? dataBlocks[i + 1] : 0);
				System.arraycopy(data, from, disk, block * BSIZE + 24, count);
				writeChecksum(block);
			}
		}
	}

	/** Write up to 72 data block pointers of a file header or extension block, from the first one down. */
	private void writeTable(int block, int[] dataBlocks, int from) {
		int count = Math.min(BLOCKS_PER_TABLE, dataBlocks.length - from);
		put(block, HIGH_SEQ, count);
		for (int i = 0; i < count; i++) {
			put(block, DATA_TABLE - 4 * i, dataBlocks[from + i]);
		}
	}

	/**
	 * Make a directory.
	 * @param dir the directory to make it in
	 * @param name its name
	 * @return its header block
	 * @throws CbmException when the name is taken or not valid, or the disk is full
	 */
	int makeDirectory(int dir, String name) throws CbmException {
		checkDirectory(dir);
		checkEntryName(name);
		if (find(dir, name, 0) != 0) {
			throw new CbmException("\"" + name + "\" already exists.");
		}
		int block = allocate();
		clear(block);
		put(block, 0, T_HEADER);
		put(block, OWN_KEY, block);
		writeDate(block, getDateOffset(block));
		writeName(block, name);
		put(block, PARENT, dir);
		put(block, SEC_TYPE, ST_USERDIR);
		link(dir, block);
		writeChecksum(block);
		if (dirCache) {
			writeCache(block);
		}
		finish(dir);
		return block;
	}

	/**
	 * Delete a file, freeing its blocks, or an empty directory.
	 * @param entry the header block of the file or directory
	 * @throws CbmException when it is not a file or directory, or a directory which isn't empty
	 */
	void delete(int entry) throws CbmException {
		int secType = get(entry, SEC_TYPE);
		if (get(entry, 0) != T_HEADER || (secType != ST_FILE && secType != ST_USERDIR)) {
			throw new CbmException("Block " + entry + " is not a file or directory.");
		}
		if (secType == ST_USERDIR) {
			for (int i = 0; i < HT_SIZE; i++) {
				if (get(entry, HASH_TABLE + 4 * i) != 0) {
					throw new CbmException("The directory \"" + getName(entry) + "\" is not empty.");
				}
			}
			if (dirCache) {
				freeCache(entry);
			}
		} else {
			freeFileBlocks(entry);
		}
		int dir = get(entry, PARENT);
		checkDirectory(dir);
		unlink(dir, entry);
		freeCommentBlock(entry);
		setFree(entry, true);
		finish(dir);
	}

	/** Free the data and extension blocks of a file. */
	private void freeFileBlocks(int header) throws CbmException {
		int block = header;
		for (int n = 0; block != 0; n++) {
			if (block < RESERVED_BLOCKS || block >= numBlocks || n > numBlocks) {
				throw new CbmException("The file \"" + getName(header) + "\" has a block outside the disk.");
			}
			int count = Math.min(get(block, HIGH_SEQ), BLOCKS_PER_TABLE);
			for (int i = 0; i < count; i++) {
				int data = get(block, DATA_TABLE - 4 * i);
				if (data >= RESERVED_BLOCKS && data < numBlocks) {
					setFree(data, true);
				}
			}
			int next = get(block, EXTENSION);
			if (block != header) {
				setFree(block, true);
			}
			block = next;
		}
	}

	/**
	 * Rename a file or directory in its directory.
	 * @param entry its header block
	 * @param newName the new name
	 * @throws CbmException when the name is not valid, or another entry of the directory has it
	 */
	void rename(int entry, String newName) throws CbmException {
		checkEntryName(newName);
		int dir = get(entry, PARENT);
		checkDirectory(dir);
		if (find(dir, newName, entry) != 0) {
			throw new CbmException("\"" + newName + "\" already exists.");
		}
		unlink(dir, entry);
		writeName(entry, newName);
		link(dir, entry);
		writeChecksum(entry);
		finish(dir);
	}

	/**
	 * Give a file or directory protection bits, a date and a comment, like those of the file or directory it is a
	 * copy of.
	 * @param entry its header block
	 * @param protection the protection bits, see {@link #setProtection(int, int)}
	 * @param date the days since 1978, minutes and ticks, or null to keep its date
	 * @param comment the comment, of up to 79 characters, or null to keep its comment
	 * @throws CbmException when it is not a file or directory
	 */
	void setAttributes(int entry, int protection, int[] date, String comment) throws CbmException {
		int dir = checkEntry(entry);
		put(entry, PROTECT, protection);
		if (date != null && date.length == 3) {
			for (int i = 0; i < 3; i++) {
				put(entry, getDateOffset(entry) + 4 * i, date[i]);
			}
		}
		if (comment != null) {
			writeComment(entry, comment);
		}
		writeChecksum(entry);
		// The date of the entry is its own, so the directory it is in gets its date of change, but not the entry
		finish(dir);
	}

	/** @return the directory of a file or directory, after checking that it is one */
	private int checkEntry(int entry) throws CbmException {
		int secType = entry >= RESERVED_BLOCKS && entry < numBlocks ? get(entry, SEC_TYPE) : 0;
		if (entry < RESERVED_BLOCKS || entry >= numBlocks || get(entry, 0) != T_HEADER || (secType != ST_FILE && secType != ST_USERDIR)) {
			throw new CbmException("Block " + entry + " is not a file or directory.");
		}
		int dir = get(entry, PARENT);
		checkDirectory(dir);
		return dir;
	}

	/**
	 * Set the comment of a file or directory, like the Filenote command.
	 * @param entry its header block
	 * @param comment the comment, of up to 79 characters, or empty for none
	 * @throws CbmException when it is not a file or directory, or a comment block doesn't fit
	 */
	void setComment(int entry, String comment) throws CbmException {
		int dir = checkEntry(entry);
		writeComment(entry, comment != null ? comment : Utility.EMPTY);
		writeChecksum(entry);
		finish(dir);
	}

	/**
	 * Set the protection bits of a file or directory, like the Protect command.
	 * @param entry its header block
	 * @param protection the bits: hold, script, pure and archive set when they apply, and read, write, execute and
	 * delete set when they are not allowed
	 * @throws CbmException when it is not a file or directory
	 */
	void setProtection(int entry, int protection) throws CbmException {
		int dir = checkEntry(entry);
		put(entry, PROTECT, protection);
		writeChecksum(entry);
		finish(dir);
	}

	/**
	 * @param name the new name of the disk
	 * @throws CbmException when the name is not valid
	 */
	void setVolumeName(String name) throws CbmException {
		checkName(name);
		writeName(root, name);
		finish(root);
	}

	/**
	 * Make an empty disk, like the Format command: the boot block with the file system type, the root block in the
	 * middle, and the bitmap blocks after it, with all other blocks free. Disks of more than 25 bitmap blocks (about
	 * 50 MB) have bitmap extension blocks after them.
	 * @param blocks the number of blocks, like 1760 for a double density floppy
	 * @param dosType 0 for OFS to 3 for FFS in international mode, 4 and 5 for them with a directory cache, and 6 and
	 * 7 for them with long names
	 * @param name the name of the disk
	 * @return the image
	 * @throws CbmException when the name is not valid
	 */
	static byte[] format(int blocks, int dosType, String name) throws CbmException {
		checkName(name);
		var disk = new byte[blocks * BSIZE];
		disk[0] = 'D';
		disk[1] = 'O';
		disk[2] = 'S';
		disk[3] = (byte) dosType;
		int root = blocks / 2;
		int pages = (blocks - RESERVED_BLOCKS + BITS_PER_BITMAP - 1) / BITS_PER_BITMAP;
		int extensions = (Math.max(0, pages - BITMAP_PAGES_IN_ROOT) + EXTENSION_PAGES - 1) / EXTENSION_PAGES;
		int lastUsed = root + pages + extensions;
		if (blocks < MIN_BLOCKS || lastUsed >= blocks) {
			throw new CbmException("A disk of " + blocks + " blocks is too small.");
		}
		putLong(disk, root, 0, T_HEADER);
		putLong(disk, root, HT_SIZE_POS, HT_SIZE);
		putLong(disk, root, BM_FLAG, -1);
		for (int i = 0; i < pages; i++) {
			int page = root + 1 + i;
			if (i < BITMAP_PAGES_IN_ROOT) {
				putLong(disk, root, BM_PAGES + 4 * i, page);
			} else {
				// The bitmap extension blocks follow the bitmap blocks, each with 127 of them and the next one last
				int index = i - BITMAP_PAGES_IN_ROOT;
				int extension = root + 1 + pages + index / EXTENSION_PAGES;
				putLong(disk, extension, 4 * (index % EXTENSION_PAGES), page);
			}
			Arrays.fill(disk, page * BSIZE + 4, (page + 1) * BSIZE, (byte) 0xff);
		}
		for (int e = 0; e < extensions; e++) {
			int extension = root + 1 + pages + e;
			putLong(disk, e == 0 ? root : extension - 1, e == 0 ? BM_EXT : BSIZE - 4, extension);
		}
		putLong(disk, root, SEC_TYPE, ST_ROOT);
		putLong(disk, root, CHECKSUM, calcChecksum(disk, root, CHECKSUM));
		var writer = new AdfWriter(disk);
		for (int block = root; block <= lastUsed; block++) {
			writer.setFree(block, false);
		}
		// All bitmap blocks get their checksums, also the ones with no used block
		writer.changedBitmapPages.addAll(writer.bitmapPages);
		writer.writeName(root, name);
		writer.writeDate(root, CREATION_DATE);
		if (writer.longNames) {
			// The root of a disk with long names has its file system type, and its used blocks
			putLong(disk, root, ROOT_FS_TYPE, 0x444f5300 | dosType);
		}
		writer.finish(root);
		return disk;
	}
}
