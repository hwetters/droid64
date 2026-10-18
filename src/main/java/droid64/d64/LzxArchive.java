package droid64.d64;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;

/**<pre style='font-family:sans-serif;'>
 * Created on 10.10.2026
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
 * Reads Amiga LZX archives.
 * <p>
 * An archive starts with a 10 byte header beginning with "LZX". Each entry has a 31 byte header, followed by its
 * name and comment. Several entries can be compressed together: entries with a packed size of 0 belong to the next
 * entry with data, and that data unpacks into all of them, in order. The data is stored, or compressed with LZ77 in a
 * 64 kB window and Huffman codes, in blocks which each have their own code tables.
 * </p>
 * <p>
 * Groups may refer to data before their start. In most groups that data is zeros, but the LZX packer doesn't always
 * clear its window between groups, so some groups refer to what earlier groups left in it. A group is unpacked with an
 * empty window first, and when its CRCs don't match, with the data of earlier groups as the window. To know that data,
 * groups are unpacked in order.
 * </p>
 */
public final class LzxArchive {

	private static final int INFO_HEADER_SIZE = 10;
	private static final int ENTRY_HEADER_SIZE = 31;
	private static final int PACK_STORED = 0;
	private static final int PACK_NORMAL = 2;
	private static final int WINDOW_SIZE = 65536;
	/** How often the window is saved, so a group far into the archive is unpacked from the nearest saved window. */
	private static final int SNAPSHOT_INTERVAL = 64;

	private final byte[] data;
	private final List<Entry> entries;
	private final List<Group> groups;
	/** The data of the last unpacked group, as most entries are unpacked one after the other. */
	private Group cachedGroup;
	private Decoded cachedData;
	/** What earlier groups left in the window, see {@link Window}, after the group windowGroup, or -1 before the first. */
	private byte[] ring = new byte[WINDOW_SIZE];
	private byte[] tail = new byte[WINDOW_SIZE];
	private int windowGroup = -1;
	/** Saved windows (ring and tail), after the group with the index. */
	private final java.util.Map<Integer, byte[][]> snapshots = new java.util.HashMap<>();

	private LzxArchive(byte[] data, List<Entry> entries, List<Group> groups) {
		this.data = data;
		this.entries = Collections.unmodifiableList(entries);
		this.groups = groups;
	}

	/**
	 * @param data the start of a file
	 * @return true when it is an LZX archive
	 */
	public static boolean isLzx(byte[] data) {
		return data != null && data.length >= INFO_HEADER_SIZE && data[0] == 'L' && data[1] == 'Z' && data[2] == 'X';
	}

	/**
	 * Read the entries of an archive.
	 * @param data the archive
	 * @return the archive
	 * @throws CbmException when it is not an LZX archive, or its headers are damaged
	 */
	public static LzxArchive read(byte[] data) throws CbmException {
		if (!isLzx(data)) {
			throw new CbmException("Not an LZX archive.");
		}
		var entries = new ArrayList<Entry>();
		var groups = new ArrayList<Group>();
		var pending = new ArrayList<Entry>();
		int pos = INFO_HEADER_SIZE;
		while (pos + ENTRY_HEADER_SIZE <= data.length) {
			var header = new byte[ENTRY_HEADER_SIZE];
			System.arraycopy(data, pos, header, 0, ENTRY_HEADER_SIZE);
			pos += ENTRY_HEADER_SIZE;
			int nameLength = header[30] & 0xff;
			int commentLength = header[14] & 0xff;
			if (pos + nameLength + commentLength > data.length) {
				throw new CbmException("The LZX archive ends within an entry header.");
			}
			var name = latin1(data, pos, nameLength);
			pos += nameLength;
			var comment = latin1(data, pos, commentLength);
			pos += commentLength;
			// The header CRC covers the header, with the CRC itself as zeros, the name and the comment
			long headerCrc = getInt32(header, 26);
			header[26] = header[27] = header[28] = header[29] = 0;
			var crc = new CRC32();
			crc.update(header);
			crc.update(data, pos - nameLength - commentLength, nameLength + commentLength);
			if (crc.getValue() != headerCrc) {
				throw new CbmException("The LZX entry header of " + name + " is damaged.");
			}
			var entry = new Entry(name, comment, getInt32(header, 2), header[0] & 0xff, getDate(header), getInt32(header, 22));
			entries.add(entry);
			pending.add(entry);
			long packSize = getInt32(header, 6);
			if (packSize > 0) {
				if (pos + packSize > data.length) {
					throw new CbmException("The LZX archive ends within the data of " + name + '.');
				}
				groups.add(newGroup(pos, (int) packSize, header[11] & 0xff, pending, groups.size()));
				pending.clear();
				pos += (int) packSize;
			}
		}
		if (!pending.isEmpty()) {
			// Empty entries, like folders, can end the archive without any data
			if (pending.stream().anyMatch(e -> e.size > 0)) {
				throw new CbmException("The LZX archive ends before the data of " + pending.get(0).getName() + '.');
			}
			groups.add(newGroup(pos, 0, PACK_STORED, pending, groups.size()));
		}
		return new LzxArchive(data, entries, groups);
	}

	private static Group newGroup(int start, int packSize, int packMode, List<Entry> pending, int index) {
		var group = new Group(start, packSize, packMode, List.copyOf(pending), index);
		long offset = 0;
		for (var e : pending) {
			e.group = group;
			e.offset = offset;
			offset += e.size;
		}
		group.size = offset;
		return group;
	}

	/**
	 * @return the entries, in the order of the archive
	 */
	public List<Entry> getEntries() {
		return entries;
	}

	/**
	 * Unpack an entry, and check its CRC.
	 * @param entry an entry of this archive
	 * @return the data
	 * @throws CbmException when the data is damaged, or packed in an unknown way
	 */
	public synchronized byte[] getData(Entry entry) throws CbmException {
		if (entry.group != cachedGroup) {
			cachedData = unpack(entry.group);
			cachedGroup = entry.group;
		}
		var unpacked = cachedData;
		if (entry.offset + entry.size > unpacked.written) {
			// Damaged before the end of the entry. The entries before the damage can still be unpacked.
			throw new CbmException("Damaged LZX data in " + entry.getName() + ": "
					+ (unpacked.error != null ? unpacked.error.getMessage() : "the data ends too early."));
		}
		var result = new byte[(int) entry.size];
		System.arraycopy(unpacked.out, (int) entry.offset, result, 0, result.length);
		var crc = new CRC32();
		crc.update(result);
		if (crc.getValue() != entry.crc) {
			throw new CbmException("CRC error in " + entry.getName() + " in the LZX archive.");
		}
		return result;
	}

	/**
	 * Unpack a group. The groups before it are unpacked first, from the nearest saved window, for their windows.
	 * A damaged group only fails its own entries: the groups after it are unpacked on their own.
	 */
	private Decoded unpack(Group group) {
		if (group.index <= windowGroup) {
			// Start again from the nearest saved window before the group
			int from = -1;
			for (var saved : snapshots.keySet()) {
				if (saved < group.index && saved > from) {
					from = saved;
				}
			}
			ring = from >= 0 ? snapshots.get(from)[0].clone() : new byte[WINDOW_SIZE];
			tail = from >= 0 ? snapshots.get(from)[1].clone() : new byte[WINDOW_SIZE];
			windowGroup = from;
		}
		Decoded result = null;
		while (windowGroup < group.index) {
			var next = groups.get(windowGroup + 1);
			result = unpackGroup(next);
			windowGroup = next.index;
			if (windowGroup % SNAPSHOT_INTERVAL == SNAPSHOT_INTERVAL - 1) {
				snapshots.computeIfAbsent(windowGroup, k -> new byte[][] { ring.clone(), tail.clone() });
			}
		}
		return result;
	}

	private Decoded unpackGroup(Group group) {
		if (group.size > Integer.MAX_VALUE - 1024) {
			return new Decoded(new byte[0], 0, new CbmException("The LZX archive entries are too large."));
		}
		switch (group.packMode) {
		case PACK_STORED:
			var stored = new byte[(int) group.size];
			int length = (int) Math.min(group.size, group.packSize);
			System.arraycopy(data, group.start, stored, 0, length);
			return new Decoded(stored, length, length < group.size ? new CbmException("The stored LZX data is too short.") : null);
		case PACK_NORMAL:
			return unpackNormal(group);
		default:
			return new Decoded(new byte[0], 0, new CbmException("Unknown LZX pack mode " + group.packMode + '.'));
		}
	}

	/**
	 * Unpack a group with an empty window, and when its CRCs don't match, with what earlier groups left in the window.
	 * Then remember the window after the group. When no window gives all entries, the one which gives the most is used.
	 */
	private Decoded unpackNormal(Group group) {
		var windows = Window.values();
		var chosen = decrunch(group, windows[0]);
		int best = countGood(group, chosen);
		for (int w = 1; w < windows.length && best < group.entries.size(); w++) {
			var decoded = decrunch(group, windows[w]);
			int good = countGood(group, decoded);
			if (good > best) {
				chosen = decoded;
				best = good;
			}
		}
		// The window as the packer has it: the group starts writing at its start, and a match may run past the end.
		// Damaged data is kept too, as the packer has the right data where it is right.
		for (int i = Math.max(0, chosen.written - WINDOW_SIZE); i < chosen.written; i++) {
			ring[i & (WINDOW_SIZE - 1)] = chosen.out[i];
		}
		// The last bytes, in order
		int size = (int) group.size;
		if (size >= WINDOW_SIZE) {
			System.arraycopy(chosen.out, size - WINDOW_SIZE, tail, 0, WINDOW_SIZE);
		} else {
			System.arraycopy(tail, size, tail, 0, WINDOW_SIZE - size);
			System.arraycopy(chosen.out, 0, tail, WINDOW_SIZE - size, size);
		}
		return chosen;
	}

	private Decoded decrunch(Group group, Window window) {
		return new Decruncher(data, group.start, group.start + group.packSize, window, ring, tail).decrunch((int) group.size);
	}

	/**
	 * @return the number of entries of the group which were unpacked with the right CRC
	 */
	private static int countGood(Group group, Decoded decoded) {
		int good = 0;
		for (var e : group.entries) {
			if (e.offset + e.size <= decoded.written) {
				var crc = new CRC32();
				crc.update(decoded.out, (int) e.offset, (int) e.size);
				if (crc.getValue() == e.crc) {
					good++;
				}
			}
		}
		return good;
	}

	/** What the data before the start of a group is. */
	private enum Window {
		/** Zeros, as in most groups. */
		EMPTY,
		/** What earlier groups left, with each group starting at the start of the window. */
		RING,
		/** The last bytes of the earlier groups. */
		TAIL
	}

	/** Unpacked data, with room for a match running past the end, and how much was written. */
	private static final class Decoded {
		final byte[] out;
		final int written;
		/** Why unpacking stopped early, or null when all data was unpacked. */
		final CbmException error;

		Decoded(byte[] out, int written, CbmException error) {
			this.out = out;
			this.written = written;
			this.error = error;
		}
	}

	private static long getInt32(byte[] b, int pos) {
		return (b[pos] & 0xffL) | (b[pos + 1] & 0xffL) << 8 | (b[pos + 2] & 0xffL) << 16 | (b[pos + 3] & 0xffL) << 24;
	}

	private static String latin1(byte[] b, int pos, int length) {
		return new String(b, pos, length, java.nio.charset.StandardCharsets.ISO_8859_1);
	}

	/**
	 * The date is packed big endian: day 5 bits, month 4, year since 1970 6, hour 5, minute 6 and second 6.
	 */
	private static LocalDateTime getDate(byte[] header) {
		long packed = (header[18] & 0xffL) << 24 | (header[19] & 0xffL) << 16 | (header[20] & 0xffL) << 8 | (header[21] & 0xffL);
		try {
			return LocalDateTime.of((int) ((packed >> 17) & 63) + 1970, (int) ((packed >> 23) & 15) + 1, (int) ((packed >> 27) & 31),
					(int) ((packed >> 12) & 31), (int) ((packed >> 6) & 63), (int) (packed & 63));
		} catch (java.time.DateTimeException e) {
			return null;
		}
	}

	/** A file in the archive. */
	public static final class Entry {
		private final String name;
		private final String comment;
		private final long size;
		private final int attributes;
		private final LocalDateTime date;
		private final long crc;
		private Group group;
		/** Where the file starts in the unpacked data of its group. */
		private long offset;

		Entry(String name, String comment, long size, int attributes, LocalDateTime date, long crc) {
			this.name = name;
			this.comment = comment;
			this.size = size;
			this.attributes = attributes;
			this.date = date;
			this.crc = crc;
		}

		/**
		 * @return the name, with any folders separated by /
		 */
		public String getName() {
			return name;
		}

		public String getComment() {
			return comment;
		}

		public long getSize() {
			return size;
		}

		/**
		 * @return the Amiga protection bits
		 */
		public int getAttributes() {
			return attributes;
		}

		/**
		 * @return the date, or null when it is not valid
		 */
		public LocalDateTime getDate() {
			return date;
		}

		@Override
		public String toString() {
			return name + " (" + size + " bytes)";
		}
	}

	/** Entries packed together. */
	private static final class Group {
		final int start;
		final int packSize;
		final int packMode;
		final List<Entry> entries;
		/** The position among the groups of the archive. */
		final int index;
		long size;

		Group(int start, int packSize, int packMode, List<Entry> entries, int index) {
			this.start = start;
			this.packSize = packSize;
			this.packMode = packMode;
			this.entries = entries;
			this.index = index;
		}
	}

	/**
	 * Unpacks LZX compressed data.
	 * <p>
	 * Bits are read from 16 bit big endian words, least significant bit first. Each block starts with its method
	 * (2 normal, 3 with aligned offsets, 1 with the code tables of the block before), the code table for aligned
	 * offsets, its length in bytes, and the code lengths for the 768 literal and match symbols, which are packed with
	 * a code of 20 symbols.
	 * </p>
	 */
	private static final class Decruncher {
		private static final int[] TABLE_ONE = { 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9,
				10, 10, 11, 11, 12, 12, 13, 13, 14, 14 };
		private static final int[] TABLE_TWO = { 0, 1, 2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128, 192, 256, 384,
				512, 768, 1024, 1536, 2048, 3072, 4096, 6144, 8192, 12288, 16384, 24576, 32768, 49152 };
		private static final int[] TABLE_THREE = { 0, 1, 3, 7, 15, 31, 63, 127, 255, 511, 1023, 2047, 4095, 8191,
				16383, 32767 };
		private static final int[] TABLE_FOUR = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 0, 1, 2,
				3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 };

		private final byte[] source;
		private int sourcePos;
		private final int sourceEnd;

		/** Bits not read yet, least significant first. Holds shift + 16 bits. */
		private long control;
		private int shift = -16;

		private int method;
		private int blockLength;
		private int lastOffset = 1;
		private final int[] offsetLength = new int[8];
		private final int[] offsetTable = new int[128];
		private final int[] huffman20Length = new int[20];
		private final int[] huffman20Table = new int[96];
		private final int[] literalLength = new int[768];
		private final int[] literalTable = new int[5120];

		/** What the data before the start of the group is. */
		private final Window window;
		private final byte[] ring;
		private final byte[] tail;

		Decruncher(byte[] source, int start, int end, Window window, byte[] ring, byte[] tail) {
			this.source = source;
			this.sourcePos = start;
			this.sourceEnd = end;
			this.window = window;
			this.ring = ring;
			this.tail = tail;
		}

		private int nextByte() {
			// Past the end of the data, like the zeros a buffer would have. Counted, to know when the data ends too early.
			return sourcePos < sourceEnd ? source[sourcePos++] & 0xff : zeroPastEnd();
		}

		private int zeroPastEnd() {
			sourcePos++;
			return 0;
		}

		/** Use n bits, and read another word when fewer than 16 are left. */
		private void drop(int n) {
			control >>>= n;
			shift -= n;
			if (shift < 0) {
				shift += 16;
				control += (long) nextByte() << (8 + shift);
				control += (long) nextByte() << shift;
			}
		}

		/** Use one bit, reading another word first when only 16 are left. */
		private void dropOne() {
			if (shift-- == 0) {
				shift += 16;
				control += (long) nextByte() << 24;
				control += (long) nextByte() << 16;
			}
			control >>>= 1;
		}

		private int bits(int mask) {
			return (int) (control & mask);
		}

		/**
		 * @return the unpacked data. When the data is damaged, what was unpacked before the damage, with the error.
		 */
		Decoded decrunch(int size) {
			// Room for a match running past the end
			var out = new byte[size + 258];
			int pos = 0;
			try {
				drop(0);
				while (pos < size) {
					if (blockLength <= 0) {
						readTables();
					}
					int start = pos;
					int end = Math.min(start + blockLength, size);
					if (end <= start) {
						throw new CbmException("Damaged LZX data.");
					}
					while (pos < end) {
						pos = decodeSymbol(out, pos);
						if (sourcePos >= sourceEnd + 4 && pos < end) {
							throw new CbmException("The LZX data ends too early.");
						}
					}
					blockLength -= pos - start;
				}
			} catch (CbmException e) {
				return new Decoded(out, Math.min(pos, out.length), e);
			}
			return new Decoded(out, pos, null);
		}

		private int decodeSymbol(byte[] out, int pos) throws CbmException {
			int symbol = literalTable[bits(4095)];
			int temp = 0;
			if (symbol >= 768) {
				drop(12);
				do {
					// Longer than 12 bits
					symbol = literalTable[bits(1) + (symbol << 1)];
					dropOne();
				} while (symbol >= 768);
			} else {
				drop(literalLength[symbol]);
			}
			if (symbol < 256) {
				out[pos] = (byte) symbol;
				return pos + 1;
			}
			symbol -= 256;
			// The offset
			temp = symbol & 31;
			int count = TABLE_TWO[temp];
			temp = TABLE_ONE[temp];
			if (temp >= 3 && method == 3) {
				temp -= 3;
				count += bits(TABLE_THREE[temp]) << 3;
				drop(temp);
				temp = offsetTable[bits(127)];
				count += temp;
				temp = offsetLength[temp];
			} else {
				count += bits(TABLE_THREE[temp]);
				if (count == 0) {
					count = lastOffset;
				}
			}
			drop(temp);
			lastOffset = count;
			// The length
			temp = (symbol >> 5) & 15;
			count = TABLE_TWO[temp] + 3;
			temp = TABLE_ONE[temp];
			count += bits(TABLE_THREE[temp]);
			drop(temp);
			if (pos + count > out.length) {
				throw new CbmException("Damaged LZX data: a match runs past the end.");
			}
			for (int i = 0; i < count; i++, pos++) {
				int from = pos - lastOffset;
				// Before the start of the group: what an earlier group left in the window
				out[pos] = from >= 0 ? out[from] : before(from);
			}
			return pos;
		}

		/** A byte before the start of the group. */
		private byte before(int from) {
			switch (window) {
			case RING: return ring[from & (WINDOW_SIZE - 1)];
			case TAIL: return from >= -WINDOW_SIZE ? tail[WINDOW_SIZE + from] : 0;
			default: return 0;
			}
		}

		private void readTables() throws CbmException {
			method = bits(7);
			drop(3);
			if (method == 3) {
				for (int i = 0; i < 8; i++) {
					offsetLength[i] = bits(7);
					drop(3);
				}
				makeDecodeTable(8, 7, offsetLength, offsetTable);
			}
			blockLength = bits(255) << 16;
			drop(8);
			blockLength += bits(255) << 8;
			drop(8);
			blockLength += bits(255);
			drop(8);
			if (method != 1) {
				readLiteralLengths();
				makeDecodeTable(768, 12, literalLength, literalTable);
			}
			if (method < 1 || method > 3) {
				throw new CbmException("Unknown LZX block method " + method + '.');
			}
		}

		/** The code lengths of the literals and matches, packed with a code of 20 symbols, in two parts. */
		private void readLiteralLengths() throws CbmException {
			// The 256 literals, then the 512 matches. The runs in the first part are one longer.
			readLengths(0, 256, 1);
			readLengths(256, 768, 0);
		}

		/** Read the code lengths of the symbols from start up to end, each a change from its length in the previous block. */
		private void readLengths(int start, int end, int fix) throws CbmException {
			for (int i = 0; i < 20; i++) {
				huffman20Length[i] = bits(15);
				drop(4);
			}
			makeDecodeTable(20, 6, huffman20Length, huffman20Table);
			int pos = start;
			while (pos < end) {
				pos = readLength(pos, end, fix);
			}
		}

		/**
		 * Read one symbol of the packed code lengths: a change of one length, a run of zeros, or a run of one changed length.
		 * @return the position after the lengths it gave
		 */
		private int readLength(int pos, int end, int fix) {
			int symbol = readHuffman20();
			switch (symbol) {
			case 17:
				return fillLengths(pos, end, readBits(4) + 3 + fix, 0);
			case 18:
				return fillLengths(pos, end, readBits(6 - fix) + 19 + fix, 0);
			case 19:
				int count = bits(1) + 3 + fix;
				dropOne();
				return fillLengths(pos, end, count, TABLE_FOUR[literalLength[pos] + 17 - readHuffman20()]);
			default:
				literalLength[pos] = TABLE_FOUR[literalLength[pos] + 17 - symbol];
				return pos + 1;
			}
		}

		/** @return the position after count lengths set to length, but not past end */
		private int fillLengths(int pos, int end, int count, int length) {
			int last = Math.min(end, pos + count);
			Arrays.fill(literalLength, pos, last, length);
			return last;
		}

		private int readBits(int n) {
			int value = bits(TABLE_THREE[n]);
			drop(n);
			return value;
		}

		private int readHuffman20() {
			int symbol = huffman20Table[bits(63)];
			int length;
			if (symbol >= 20) {
				do {
					// Longer than 6 bits
					symbol = huffman20Table[(int) ((control >>> 6) & 1) + (symbol << 1)];
					dropOne();
				} while (symbol >= 20);
				length = 6;
			} else {
				length = huffman20Length[symbol];
			}
			drop(length);
			return symbol;
		}

		/**
		 * Build a table to decode a Huffman code from the code lengths. Codes up to tableSize bits are looked up
		 * directly with the bits reversed. Longer codes continue in a tree after the table, one bit at a time.
		 */
		private static void makeDecodeTable(int numberSymbols, int tableSize, int[] length, int[] table) throws CbmException {
			int tableMask = 1 << tableSize;
			int pos = fillShortCodes(numberSymbols, tableSize, length, table);
			if (pos != tableMask) {
				for (int symbol = pos; symbol < tableMask; symbol++) {
					table[reverse(symbol, tableSize)] = 0;
				}
				fillLongCodes(numberSymbols, tableSize, length, table, pos);
			}
		}

		/**
		 * Fill the table with the codes up to tableSize bits, the shortest first. A code fills every entry which starts
		 * with its bits.
		 * @return the position in the table after the codes, which is the table size when no codes are longer
		 */
		private static int fillShortCodes(int numberSymbols, int tableSize, int[] length, int[] table) throws CbmException {
			int pos = 0;
			int tableMask = 1 << tableSize;
			int bitMask = tableMask >> 1;
			for (int bitNum = 1; bitNum <= tableSize; bitNum++, bitMask >>= 1) {
				for (int symbol = 0; symbol < numberSymbols; symbol++) {
					if (length[symbol] != bitNum) {
						continue;
					}
					int leaf = reverse(pos, tableSize);
					pos += bitMask;
					if (pos > tableMask) {
						throw new CbmException("Damaged LZX code table.");
					}
					for (int fill = bitMask; fill > 0; fill--) {
						table[leaf] = symbol;
						leaf += 1 << bitNum;
					}
				}
			}
			return pos;
		}

		/**
		 * Add the codes longer than tableSize bits, up to 16 bits. They continue from the table entry of their first bits
		 * in a tree after the table, one bit at a time.
		 * @param pos the position in the table after the short codes
		 */
		private static void fillLongCodes(int numberSymbols, int tableSize, int[] length, int[] table, int pos) throws CbmException {
			int tableMask = 1 << tableSize;
			int nextSymbol = tableMask >> 1;
			long longPos = (long) pos << 16;
			long longMask = (long) tableMask << 16;
			int longBit = 32768;
			for (int bitNum = tableSize + 1; bitNum <= 16; bitNum++, longBit >>= 1) {
				for (int symbol = 0; symbol < numberSymbols; symbol++) {
					if (length[symbol] != bitNum) {
						continue;
					}
					nextSymbol = addLongCode(tableSize, table, symbol, bitNum, longPos, nextSymbol);
					longPos += longBit;
					if (longPos > longMask) {
						throw new CbmException("Damaged LZX code table.");
					}
				}
			}
			if (longPos != longMask) {
				throw new CbmException("Incomplete LZX code table.");
			}
		}

		/**
		 * Add a code longer than the table to the tree, making the nodes it passes through when missing.
		 * @param longPos the code, in the upper bits
		 * @param nextSymbol the next free node of the tree
		 * @return the next free node after the ones made
		 */
		private static int addLongCode(int tableSize, int[] table, int symbol, int bitNum, long longPos, int nextSymbol) {
			int leaf = reverse((int) (longPos >> 16), tableSize);
			for (int fill = 0; fill < bitNum - tableSize; fill++) {
				if (table[leaf] == 0) {
					table[nextSymbol << 1] = 0;
					table[(nextSymbol << 1) + 1] = 0;
					table[leaf] = nextSymbol++;
				}
				leaf = table[leaf] << 1;
				leaf += (int) ((longPos >> (15 - fill)) & 1);
			}
			table[leaf] = symbol;
			return nextSymbol;
		}

		private static int reverse(int value, int bits) {
			int result = 0;
			for (int i = 0; i < bits; i++) {
				result = (result << 1) | (value & 1);
				value >>= 1;
			}
			return result;
		}
	}
}
