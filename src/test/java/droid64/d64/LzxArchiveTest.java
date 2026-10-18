package droid64.d64;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.zip.CRC32;

import org.junit.Assert;
import org.junit.Test;

public class LzxArchiveTest {

	private static final byte[] HELLO = "Hello, LZX!".getBytes(StandardCharsets.ISO_8859_1);
	private static final byte[] WORLD = "The Amiga world".getBytes(StandardCharsets.ISO_8859_1);

	@Test
	public void testStoredEntries() throws Exception {
		var archive = new Builder()
				.stored("docs/readme.txt", "a comment", HELLO)
				.stored("docs/", "", new byte[0])
				.build();
		var lzx = LzxArchive.read(archive);
		Assert.assertEquals("entries", 2, lzx.getEntries().size());
		var readme = lzx.getEntries().get(0);
		Assert.assertEquals("docs/readme.txt", readme.getName());
		Assert.assertEquals("a comment", readme.getComment());
		Assert.assertEquals(HELLO.length, readme.getSize());
		Assert.assertArrayEquals(HELLO, lzx.getData(readme));
		Assert.assertEquals("empty folder", 0, lzx.getData(lzx.getEntries().get(1)).length);
	}

	@Test
	public void testMergedGroup() throws Exception {
		// Two entries packed together: the first has no data of its own
		var archive = new Builder().merged("one", HELLO, "two", WORLD).build();
		var lzx = LzxArchive.read(archive);
		Assert.assertArrayEquals("second first", WORLD, lzx.getData(lzx.getEntries().get(1)));
		Assert.assertArrayEquals(HELLO, lzx.getData(lzx.getEntries().get(0)));
	}

	@Test
	public void testCompressedLiterals() throws Exception {
		var archive = new Builder().literals("hello", HELLO).stored("after", "", WORLD).build();
		var lzx = LzxArchive.read(archive);
		Assert.assertArrayEquals("compressed", HELLO, lzx.getData(lzx.getEntries().get(0)));
		Assert.assertArrayEquals("the next group", WORLD, lzx.getData(lzx.getEntries().get(1)));
	}

	@Test
	public void testCrcError() throws Exception {
		var archive = new Builder().stored("hello", "", HELLO).build();
		// Change the data, not the header
		archive[archive.length - 1] ^= 1;
		var lzx = LzxArchive.read(archive);
		try {
			lzx.getData(lzx.getEntries().get(0));
			Assert.fail("CRC error");
		} catch (CbmException e) {
			Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("CRC error in hello"));
		}
	}

	@Test(expected = CbmException.class)
	public void testDamagedHeader() throws Exception {
		var archive = new Builder().stored("hello", "", HELLO).build();
		// A byte of the name
		archive[10 + 31] ^= 1;
		LzxArchive.read(archive);
	}

	@Test(expected = CbmException.class)
	public void testNotLzx() throws Exception {
		LzxArchive.read("LHA archive".getBytes(StandardCharsets.ISO_8859_1));
	}


	/** Text with many repeats, packed with matches. */
	@Test
	public void testMatches() throws Exception {
		var text = text(20000);
		var archive = new Builder().packed(2, new Packer.Options(), "text", text).build();
		Assert.assertTrue("compressed", archive.length < text.length / 2);
		Assert.assertArrayEquals(text, LzxArchive.read(archive).getData(LzxArchive.read(archive).getEntries().get(0)));
	}

	/** Blocks with aligned offsets, where the lowest 3 bits of long offsets have a code of their own. */
	@Test
	public void testAlignedOffsets() throws Exception {
		var data = binary(40000);
		var lzx = LzxArchive.read(new Builder().packed(3, new Packer.Options(), "aligned", data).build());
		Assert.assertArrayEquals(data, lzx.getData(lzx.getEntries().get(0)));
	}

	/** A block which uses the code tables of the block before it. */
	@Test
	public void testBlockWithTablesOfBlockBefore() throws Exception {
		var options = new Packer.Options();
		options.blockSize = 3000;
		options.reuseTables = true;
		var text = text(9000);
		var lzx = LzxArchive.read(new Builder().packed(2, options, "reuse", text).build());
		Assert.assertArrayEquals(text, lzx.getData(lzx.getEntries().get(0)));
	}

	/**
	 * Symbols as frequent as Fibonacci numbers have codes longer than the 12 bits of the decode table, and code length
	 * changes longer than the 6 bits of its table.
	 */
	@Test
	public void testLongCodes() throws Exception {
		var out = new ByteArrayOutputStream();
		long a = 1;
		long b = 1;
		var random = new Random(5);
		var symbols = new ArrayList<Byte>();
		for (int k = 0; k < 20; k++) {
			for (long i = 0; i < a; i++) {
				symbols.add((byte) ('A' + k));
			}
			long next = a + b;
			a = b;
			b = next;
		}
		// Shuffled, so there are few matches
		java.util.Collections.shuffle(symbols, random);
		symbols.forEach(out::write);
		var data = out.toByteArray();
		var options = new Packer.Options();
		options.matches = false;
		var lzx = LzxArchive.read(new Builder().packed(2, options, "fibonacci", data).build());
		Assert.assertArrayEquals(data, lzx.getData(lzx.getEntries().get(0)));
	}

	/** Entries packed together in one group, and an empty one. */
	@Test
	public void testEntriesPackedTogether() throws Exception {
		var one = text(3000);
		var two = binary(5000);
		var lzx = LzxArchive.read(new Builder().packed(2, new Packer.Options(), "one", one, "empty", new byte[0], "two", two).build());
		Assert.assertEquals(3, lzx.getEntries().size());
		Assert.assertArrayEquals(two, lzx.getData(lzx.getEntries().get(2)));
		Assert.assertArrayEquals(one, lzx.getData(lzx.getEntries().get(0)));
		Assert.assertEquals(0, lzx.getData(lzx.getEntries().get(1)).length);
	}

	/**
	 * A group with matches into the data of the group before it: the packer keeps the window between groups. Read in
	 * any order.
	 */
	@Test
	public void testMatchesIntoGroupBefore() throws Exception {
		var first = text(6000);
		var second = Arrays.copyOfRange(first, 1000, 5000);
		var options = new Packer.Options();
		var archive = new Builder().packed(2, options, "first", first).packed(2, options, "second", second).build();
		var lzx = LzxArchive.read(archive);
		Assert.assertArrayEquals(second, lzx.getData(lzx.getEntries().get(1)));
		Assert.assertArrayEquals(first, lzx.getData(lzx.getEntries().get(0)));
		Assert.assertArrayEquals("again, after the first", second, lzx.getData(lzx.getEntries().get(1)));
	}

	/** Many groups: an early group is unpacked again from a saved window, not from the start. */
	@Test
	public void testManyGroups() throws Exception {
		var builder = new Builder();
		var options = new Packer.Options();
		var data = new byte[150][];
		for (int i = 0; i < data.length; i++) {
			data[i] = ("Group " + i + " has this text in it. Group " + i + '.').getBytes(StandardCharsets.ISO_8859_1);
			builder.packed(2, options, "g" + i, data[i]);
		}
		var lzx = LzxArchive.read(builder.build());
		for (int i : new int[] { 149, 100, 3, 130, 64 }) {
			Assert.assertArrayEquals("group " + i, data[i], lzx.getData(lzx.getEntries().get(i)));
		}
	}

	@Test
	public void testEntryAttributesAndDate() throws Exception {
		var lzx = LzxArchive.read(new Builder().dated("dated", HELLO, 0x0f, LocalDateTime.of(1994, 5, 17, 13, 45, 30)).build());
		var entry = lzx.getEntries().get(0);
		Assert.assertEquals(0x0f, entry.getAttributes());
		Assert.assertEquals(LocalDateTime.of(1994, 5, 17, 13, 45, 30), entry.getDate());
		Assert.assertEquals("dated (11 bytes)", entry.toString());
		Assert.assertArrayEquals(HELLO, lzx.getData(entry));
	}

	@Test
	public void testDamagedPackedData() throws Exception {
		var text = text(20000);
		var archive = new Builder().packed(2, new Packer.Options(), "text", text).build();
		// Change bits in the middle of the packed data
		for (int i = archive.length / 2; i < archive.length / 2 + 40; i++) {
			archive[i] ^= 0x5a;
		}
		var lzx = LzxArchive.read(archive);
		Assert.assertThrows(CbmException.class, () -> lzx.getData(lzx.getEntries().get(0)));
	}

	@Test
	public void testUnknownBlockMethod() throws Exception {
		var bits = new BitWriter();
		bits.write(5, 3);
		bits.write(0, 16);
		bits.write(HELLO.length, 8);
		// Valid code tables, like in Builder.literals, which are read before the method is checked
		Builder.writePretree(bits);
		for (int i = 0; i < 256; i++) {
			bits.write(0, 1);
		}
		Builder.writePretree(bits);
		for (int i = 0; i < 7; i++) {
			bits.write(1, 1);
			bits.write(63, 6);
		}
		var lzx = LzxArchive.read(new Builder().raw("unknown", HELLO, bits.toBytes(), 2).build());
		var e = Assert.assertThrows(CbmException.class, () -> lzx.getData(lzx.getEntries().get(0)));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("Unknown LZX block method"));
	}

	@Test
	public void testUnknownPackMode() throws Exception {
		var lzx = LzxArchive.read(new Builder().raw("mode", HELLO, HELLO, 7).build());
		var e = Assert.assertThrows(CbmException.class, () -> lzx.getData(lzx.getEntries().get(0)));
		Assert.assertTrue(e.getMessage(), e.getMessage().contains("Unknown LZX pack mode"));
	}

	/** A code where only one symbol has a code: the code is not complete. */
	@Test
	public void testIncompleteCode() throws Exception {
		var bits = new BitWriter();
		bits.write(2, 3);
		bits.write(0, 16);
		bits.write(HELLO.length, 8);
		// Code length changes, with a code where symbol 16 (a change of 16 + 1 = 1) has the only code, 1 bit long
		for (int part = 0; part < 2; part++) {
			for (int i = 0; i < 20; i++) {
				bits.write(i == 16 ? 1 : 0, 4);
			}
			for (int i = 0; i < (part == 0 ? 256 : 512); i++) {
				bits.write(0, 1);
			}
		}
		var lzx = LzxArchive.read(new Builder().raw("incomplete", HELLO, bits.toBytes(), 2).build());
		Assert.assertThrows(CbmException.class, () -> lzx.getData(lzx.getEntries().get(0)));
	}

	@Test
	public void testDataEndsEarly() throws Exception {
		var text = text(20000);
		var full = new Builder().packed(2, new Packer.Options(), "text", text).build();
		var packed = Arrays.copyOfRange(full, 10 + 31 + 4, full.length);
		// The same data, but cut, with its pack size in the header
		var cut = Arrays.copyOf(packed, packed.length / 3);
		var lzx = LzxArchive.read(new Builder().raw("text", text, cut, 2).build());
		var e = Assert.assertThrows(CbmException.class, () -> lzx.getData(lzx.getEntries().get(0)));
		Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Damaged LZX data in text: The LZX data ends too early"));
	}

	/** Text with words that repeat at different distances. */
	private static byte[] text(int size) {
		var words = new String[] { "Amiga", "Commodore", "disk", "image", "the", "LZX", "archive", "window", "match",
				"offset", "length", "Huffman", "code", "table", "block", "of", "and", "data" };
		var random = new Random(size);
		var out = new StringBuilder();
		while (out.length() < size) {
			out.append(words[random.nextInt(words.length)]).append(random.nextInt(9) == 0 ? ".\n" : " ");
		}
		return Arrays.copyOf(out.toString().getBytes(StandardCharsets.ISO_8859_1), size);
	}

	/** Bytes of all values, with repeats far apart, for long offsets. */
	private static byte[] binary(int size) {
		var random = new Random(size);
		var out = new byte[size];
		for (int i = 0; i < size; i++) {
			if (i > 20000 && random.nextInt(4) > 0) {
				int length = 3 + random.nextInt(40);
				int from = i - 1000 - random.nextInt(19000);
				for (int j = 0; j < length && i < size; j++, i++) {
					out[i] = out[from + j];
				}
				i--;
			} else {
				out[i] = (byte) random.nextInt(256);
			}
		}
		return out;
	}

	/** Writes LZX archives. */
	private static final class Builder {
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();
		/** The data of the packed groups so far, which the next group can have matches into */
		private final ByteArrayOutputStream history = new ByteArrayOutputStream();

		Builder() {
			out.writeBytes(new byte[] { 'L', 'Z', 'X', 0, 0x0c, 0, 0x0a, 4, 0, 0 });
		}

		Builder stored(String name, String comment, byte[] data) {
			header(name, comment, data.length, data.length, 0, crc(data));
			out.writeBytes(data);
			return this;
		}

		Builder merged(String name1, byte[] data1, String name2, byte[] data2) {
			header(name1, "", data1.length, 0, 0, crc(data1));
			header(name2, "", data2.length, data1.length + data2.length, 0, crc(data2));
			out.writeBytes(data1);
			out.writeBytes(data2);
			return this;
		}

		/** One normal block with literals only, each with an 8 bit code. */
		Builder literals(String name, byte[] data) {
			var bits = new BitWriter();
			bits.write(2, 3);
			bits.write((data.length >> 16) & 0xff, 8);
			bits.write((data.length >> 8) & 0xff, 8);
			bits.write(data.length & 0xff, 8);
			// The literal lengths are packed with a code of 20 symbols. Symbols 9 and 18 have 1 bit codes: 0 and 1.
			// Symbol 9 gives the length 0 + 17 - 9 = 8, and symbol 18 a run of zeros.
			writePretree(bits);
			for (int i = 0; i < 256; i++) {
				bits.write(0, 1);
			}
			// The 512 match symbols are unused: runs of up to 19 + 63 zeros, with 6 extra bits
			writePretree(bits);
			for (int i = 0; i < 7; i++) {
				bits.write(1, 1);
				bits.write(63, 6);
			}
			// Each literal: its 8 bit code, the most significant bit first
			for (var b : data) {
				for (int bit = 7; bit >= 0; bit--) {
					bits.write(((b & 0xff) >> bit) & 1, 1);
				}
			}
			var packed = bits.toBytes();
			header(name, "", data.length, packed.length, 2, crc(data));
			out.writeBytes(packed);
			return this;
		}

		/**
		 * One group, packed: the entries are packed together, and only the last header has the packed size.
		 * @param namesAndData pairs of names and data
		 */
		Builder packed(int method, Packer.Options options, Object... namesAndData) {
			var all = new ByteArrayOutputStream();
			for (int i = 1; i < namesAndData.length; i += 2) {
				all.writeBytes((byte[]) namesAndData[i]);
			}
			var data = all.toByteArray();
			var packed = new Packer(method, options, history.toByteArray()).pack(data);
			for (int i = 0; i < namesAndData.length; i += 2) {
				var entryData = (byte[]) namesAndData[i + 1];
				boolean last = i + 2 == namesAndData.length;
				header((String) namesAndData[i], "", entryData.length, last ? packed.length : 0, 2, crc(entryData));
			}
			out.writeBytes(packed);
			history.writeBytes(data);
			return this;
		}

		/** An entry with data as it is given, with the pack mode */
		Builder raw(String name, byte[] data, byte[] packed, int mode) {
			header(name, "", data.length, packed.length, mode, crc(data));
			out.writeBytes(packed);
			return this;
		}

		Builder dated(String name, byte[] data, int attributes, LocalDateTime date) {
			stored(name, "", data);
			int start = out.size() - data.length - 31 - name.length();
			var bytes = out.toByteArray();
			long packedDate = (long) date.getDayOfMonth() << 27 | (long) (date.getMonthValue() - 1) << 23
					| (long) (date.getYear() - 1970) << 17 | date.getHour() << 12 | date.getMinute() << 6 | date.getSecond();
			bytes[start] = (byte) attributes;
			for (int i = 0; i < 4; i++) {
				bytes[start + 18 + i] = (byte) (packedDate >> (24 - 8 * i));
			}
			// The header CRC again
			for (int i = 26; i < 30; i++) {
				bytes[start + i] = 0;
			}
			var crc = new CRC32();
			crc.update(bytes, start, 31 + name.length());
			putInt(bytes, start + 26, crc.getValue());
			out.reset();
			out.writeBytes(bytes);
			return this;
		}

		private static void writePretree(BitWriter bits) {
			for (int symbol = 0; symbol < 20; symbol++) {
				bits.write(symbol == 9 || symbol == 18 ? 1 : 0, 4);
			}
		}

		private void header(String name, String comment, int size, int packSize, int mode, long dataCrc) {
			var nameBytes = name.getBytes(StandardCharsets.ISO_8859_1);
			var commentBytes = comment.getBytes(StandardCharsets.ISO_8859_1);
			var h = new byte[31];
			putInt(h, 2, size);
			putInt(h, 6, packSize);
			h[11] = (byte) mode;
			h[14] = (byte) commentBytes.length;
			putInt(h, 22, dataCrc);
			h[30] = (byte) nameBytes.length;
			var crc = new CRC32();
			crc.update(h);
			crc.update(nameBytes);
			crc.update(commentBytes);
			putInt(h, 26, crc.getValue());
			out.writeBytes(h);
			out.writeBytes(nameBytes);
			out.writeBytes(commentBytes);
		}

		byte[] build() {
			return out.toByteArray();
		}

		private static void putInt(byte[] b, int pos, long value) {
			for (int i = 0; i < 4; i++) {
				b[pos + i] = (byte) (value >> (8 * i));
			}
		}

		private static long crc(byte[] data) {
			var crc = new CRC32();
			crc.update(data);
			return crc.getValue();
		}
	}


	/**
	 * Packs data like an LZX packer, for the decoder to unpack: matches found greedily, and Huffman codes made from
	 * how often each symbol is used. Only what the decoder reads is written the way it reads it.
	 */
	private static final class Packer {
		private static final int[] EXTRA_BITS = { 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9,
				10, 10, 11, 11, 12, 12, 13, 13, 14, 14 };
		private static final int[] BASE = { 0, 1, 2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128, 192, 256, 384,
				512, 768, 1024, 1536, 2048, 3072, 4096, 6144, 8192, 12288, 16384, 24576, 32768, 49152 };

		static final class Options {
			boolean matches = true;
			int blockSize = 1 << 20;
			/** Every other block uses the code tables of the block before it */
			boolean reuseTables = false;
		}

		private final int method;
		private final Options options;
		private final byte[] history;
		private final BitWriter bits = new BitWriter();
		/** The code lengths of the block before, which the lengths of the next are changes from */
		private final int[] lengths = new int[768];
		private int[] codes = new int[768];
		private int lastOffset = 1;

		Packer(int method, Options options, byte[] history) {
			this.method = method;
			this.options = options;
			this.history = history;
		}

		/** A literal, or a match of length bytes from offset bytes back */
		private static final class Token {
			final int literal;
			final int offset;
			final int length;

			Token(int literal, int offset, int length) {
				this.literal = literal;
				this.offset = offset;
				this.length = length;
			}

			int size() {
				return offset == 0 ? 1 : length;
			}
		}

		byte[] pack(byte[] data) {
			var tokens = tokens(data);
			int t = 0;
			int block = 0;
			while (t < tokens.size()) {
				int size = 0;
				int end = t;
				while (end < tokens.size() && size < options.blockSize) {
					size += tokens.get(end++).size();
				}
				boolean reuse = options.reuseTables && block % 2 == 1 && usesOnlyCodedSymbols(tokens.subList(t, end));
				writeBlock(reuse ? 1 : method, tokens.subList(t, end), size);
				t = end;
				block++;
			}
			return bits.toBytes();
		}

		private List<Token> tokens(byte[] data) {
			// The history comes first, so matches can reach into it
			var all = new byte[history.length + data.length];
			System.arraycopy(history, 0, all, 0, history.length);
			System.arraycopy(data, 0, all, history.length, data.length);
			var heads = new HashMap<Integer, List<Integer>>();
			var tokens = new ArrayList<Token>();
			for (int i = Math.max(0, history.length - 65535); i < history.length; i++) {
				addPosition(heads, all, i);
			}
			for (int i = history.length; i < all.length;) {
				int bestLength = 0;
				int bestOffset = 0;
				var candidates = options.matches && i + 3 <= all.length ? heads.get(key(all, i)) : null;
				if (candidates != null) {
					for (int c = candidates.size() - 1; c >= 0 && c >= candidates.size() - 64; c--) {
						int from = candidates.get(c);
						int offset = i - from;
						if (offset > 65535) {
							break;
						}
						int length = 0;
						while (length < 258 && i + length < all.length && all[from + length] == all[i + length]) {
							length++;
						}
						if (length > bestLength) {
							bestLength = length;
							bestOffset = offset;
						}
					}
				}
				int step;
				if (bestLength >= 3) {
					tokens.add(new Token(0, bestOffset, bestLength));
					step = bestLength;
				} else {
					tokens.add(new Token(all[i] & 0xff, 0, 1));
					step = 1;
				}
				for (int j = 0; j < step; j++) {
					addPosition(heads, all, i + j);
				}
				i += step;
			}
			return tokens;
		}

		private static void addPosition(HashMap<Integer, List<Integer>> heads, byte[] all, int i) {
			if (i + 3 <= all.length) {
				heads.computeIfAbsent(key(all, i), k -> new ArrayList<>()).add(i);
			}
		}

		private static int key(byte[] b, int i) {
			return (b[i] & 0xff) << 16 | (b[i + 1] & 0xff) << 8 | (b[i + 2] & 0xff);
		}

		private boolean usesOnlyCodedSymbols(List<Token> tokens) {
			int saved = lastOffset;
			try {
				for (var token : tokens) {
					if (lengths[symbol(token)] == 0) {
						return false;
					}
				}
				return true;
			} finally {
				lastOffset = saved;
			}
		}

		/** The symbol of a token. Moves lastOffset, like the decoder does. */
		private int symbol(Token token) {
			if (token.offset == 0) {
				return token.literal;
			}
			int offsetSlot = token.offset == lastOffset ? 0 : slot(token.offset, 1, 32);
			lastOffset = token.offset;
			return 256 + (slot(token.length - 3, 0, 16) << 5) + offsetSlot;
		}

		private static int slot(int value, int first, int count) {
			for (int s = first; s < count; s++) {
				if (value >= BASE[s] && value < BASE[s] + (1 << EXTRA_BITS[s])) {
					return s;
				}
			}
			throw new IllegalArgumentException("No slot for " + value);
		}

		private void writeBlock(int blockMethod, List<Token> tokens, int size) {
			int saved = lastOffset;
			var frequency = new int[768];
			var aligned = new int[8];
			for (var token : tokens) {
				int symbol = symbol(token);
				frequency[symbol]++;
				if (symbol >= 256 && (symbol & 31) != 0 && EXTRA_BITS[symbol & 31] >= 3) {
					aligned[(token.offset - BASE[symbol & 31]) & 7]++;
				}
			}
			lastOffset = saved;
			bits.write(blockMethod, 3);
			int[] alignedLengths = null;
			int[] alignedCodes = null;
			if (blockMethod == 3) {
				alignedLengths = huffmanLengths(aligned, 7);
				alignedCodes = canonicalCodes(alignedLengths);
				for (int length : alignedLengths) {
					bits.write(length, 3);
				}
			}
			bits.write((size >> 16) & 0xff, 8);
			bits.write((size >> 8) & 0xff, 8);
			bits.write(size & 0xff, 8);
			if (blockMethod != 1) {
				var newLengths = huffmanLengths(frequency, 16);
				writeLengths(newLengths, 0, 256, 1);
				writeLengths(newLengths, 256, 768, 0);
				System.arraycopy(newLengths, 0, lengths, 0, 768);
				codes = canonicalCodes(lengths);
			}
			for (var token : tokens) {
				int symbol = symbol(token);
				writeCode(codes[symbol], lengths[symbol]);
				if (symbol < 256) {
					continue;
				}
				int offsetSlot = symbol & 31;
				if (offsetSlot != 0) {
					int extra = token.offset - BASE[offsetSlot];
					int n = EXTRA_BITS[offsetSlot];
					if (n >= 3 && blockMethod == 3) {
						bits.write(extra >> 3, n - 3);
						writeCode(alignedCodes[extra & 7], alignedLengths[extra & 7]);
					} else {
						bits.write(extra, n);
					}
				}
				int lengthSlot = ((symbol - 256) >> 5) & 15;
				bits.write(token.length - 3 - BASE[lengthSlot], EXTRA_BITS[lengthSlot]);
			}
		}

		/**
		 * The code lengths from start to end, as changes from the lengths before, packed with a code of 20 symbols:
		 * 0 to 16 a change, 17 and 18 runs of zeros, and 19 a run of one changed length.
		 */
		private void writeLengths(int[] newLengths, int start, int end, int fix) {
			// The operations: the pretree symbol, its extra bits and their count, and a second symbol for 19
			var ops = new ArrayList<int[]>();
			for (int pos = start; pos < end;) {
				int run = 1;
				while (pos + run < end && newLengths[pos + run] == newLengths[pos]) {
					run++;
				}
				int value = newLengths[pos];
				if (value == 0 && run >= 19 + fix) {
					int count = Math.min(run, 19 + fix + (1 << (6 - fix)) - 1);
					ops.add(new int[] { 18, count - 19 - fix, 6 - fix, -1 });
					pos += count;
				} else if (value == 0 && run >= 3 + fix) {
					int count = Math.min(run, 3 + fix + 15);
					ops.add(new int[] { 17, count - 3 - fix, 4, -1 });
					pos += count;
				} else if (value != 0 && run >= 3 + fix) {
					int count = Math.min(run, 4 + fix);
					ops.add(new int[] { 19, count - 3 - fix, 1, (lengths[pos] + 17 - value) % 17 });
					pos += count;
				} else {
					ops.add(new int[] { (lengths[pos] + 17 - value) % 17, 0, 0, -1 });
					pos++;
				}
			}
			var frequency = new int[20];
			for (var op : ops) {
				frequency[op[0]]++;
				if (op[3] >= 0) {
					frequency[op[3]]++;
				}
			}
			var preLengths = huffmanLengths(frequency, 15);
			var preCodes = canonicalCodes(preLengths);
			for (int length : preLengths) {
				bits.write(length, 4);
			}
			for (var op : ops) {
				writeCode(preCodes[op[0]], preLengths[op[0]]);
				bits.write(op[1], op[2]);
				if (op[3] >= 0) {
					writeCode(preCodes[op[3]], preLengths[op[3]]);
				}
			}
		}

		private void writeCode(int code, int length) {
			for (int bit = length - 1; bit >= 0; bit--) {
				bits.write((code >> bit) & 1, 1);
			}
		}

		/** Codes in order of length, then symbol, like the decoder makes its table. */
		private static int[] canonicalCodes(int[] lengths) {
			var codes = new int[lengths.length];
			int code = 0;
			for (int length = 1; length <= 16; length++) {
				for (int symbol = 0; symbol < lengths.length; symbol++) {
					if (lengths[symbol] == length) {
						codes[symbol] = code++;
					}
				}
				code <<= 1;
			}
			return codes;
		}

		/**
		 * Huffman code lengths, at most maxLength bits. A complete code needs two symbols, so a second is added when
		 * only one is used.
		 */
		private static int[] huffmanLengths(int[] frequency, int maxLength) {
			var freq = frequency.clone();
			int used = (int) Arrays.stream(freq).filter(f -> f > 0).count();
			for (int s = 0; used < 2; s++) {
				if (freq[s] == 0) {
					freq[s] = 1;
					used++;
				}
			}
			while (true) {
				var lengths = huffman(freq);
				if (Arrays.stream(lengths).max().getAsInt() <= maxLength) {
					return lengths;
				}
				for (int s = 0; s < freq.length; s++) {
					if (freq[s] > 0) {
						freq[s] = (freq[s] + 1) / 2;
					}
				}
			}
		}

		private static int[] huffman(int[] freq) {
			// Nodes: leaves are the symbols, then the inner nodes
			int n = freq.length;
			var weight = new long[2 * n];
			var parent = new int[2 * n];
			var queue = new PriorityQueue<Integer>((a, b) -> weight[a] != weight[b] ? Long.compare(weight[a], weight[b]) : Integer.compare(a, b));
			for (int s = 0; s < n; s++) {
				if (freq[s] > 0) {
					weight[s] = freq[s];
					queue.add(s);
				}
			}
			int next = n;
			while (queue.size() > 1) {
				int a = queue.poll();
				int b = queue.poll();
				weight[next] = weight[a] + weight[b];
				parent[a] = next;
				parent[b] = next;
				queue.add(next++);
			}
			int root = queue.poll();
			var lengths = new int[n];
			for (int s = 0; s < n; s++) {
				if (freq[s] > 0) {
					int length = 0;
					for (int node = s; node != root; node = parent[node]) {
						length++;
					}
					lengths[s] = length;
				}
			}
			return lengths;
		}
	}

	/** Bits in 16 bit big endian words, each filled from its least significant bit. */
	private static final class BitWriter {
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();
		private int word;
		private int count;

		void write(int value, int bits) {
			for (int i = 0; i < bits; i++) {
				word |= ((value >> i) & 1) << count;
				if (++count == 16) {
					flush();
				}
			}
		}

		private void flush() {
			out.write(word >> 8);
			out.write(word & 0xff);
			word = 0;
			count = 0;
		}

		byte[] toBytes() {
			if (count > 0) {
				flush();
			}
			// Room for the decoder to read ahead
			out.writeBytes(new byte[4]);
			return out.toByteArray();
		}
	}
}
