package droid64.d64;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import droid64.d64.DiskImage.GeosParts;

/**<pre style='font-family:sans-serif;'>
 * Created on 16.10.2026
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
 * A GEOS file in the Convert (.cvt) format, as one sequential file, the way GEOS files are moved between disks and
 * other programs. Blocks are 254 bytes, without their links:
 * <ol>
 * <li>The directory entry without its first two bytes, and the signature "PRG formatted GEOS file V1.0", or "SEQ"
 * for a sequential file.</li>
 * <li>The info block.</li>
 * <li>For a VLIR file, the index block, with the number of blocks and the index of the last byte in the last block
 * of each record, where the disk has the track and sector of its first block.</li>
 * <li>The data: of a sequential file, or the records of a VLIR file one after the other, each from a new block.</li>
 * </ol>
 * The track and sector bytes of the directory entry are not used, as the file gets new blocks when it is saved.
 */
public final class Cvt {

	/** The file name extension */
	public static final String EXTENSION = "cvt";
	/** The bytes of a block, after its link */
	private static final int BLOCK = DiskImage.BLOCK_SIZE - 2;
	/** The bytes of a directory entry, after the link to the next directory block */
	private static final int ENTRY_SIZE = DiskImage.DIR_ENTRY_SIZE - 2;
	/** Written after the directory entry, after "PRG" for a VLIR file or "SEQ" for a sequential file, like VICE does */
	private static final String SIGNATURE = " formatted GEOS file V1.0";
	/** The part of the signature which files say "PRG" or "SEQ" before */
	private static final byte[] SIGNATURE_MATCH = " formatted GEOS file ".getBytes(StandardCharsets.US_ASCII);
	/** Where the part of the signature to check is, after "PRG" or "SEQ" */
	private static final int SIGNATURE_MATCH_POS = ENTRY_SIZE + 3;
	/** The first bytes of an info block: an icon 3 bytes wide and 21 lines high, stored as 0x80 + 63 bytes */
	private static final byte[] INFO_BLOCK_START = { 0x03, 0x15, (byte) 0xbf };
	/** In the directory entry without its link: the track and sector of the data, and of the info block */
	private static final int[] TRACK_SECTOR_BYTES = { 0x01, 0x02, 0x13, 0x14 };
	/** In the directory entry without its link: 1 for a VLIR file, 0 for a sequential file */
	private static final int STRUCTURE_POS = 0x15;
	/** The records in an index block */
	private static final int RECORDS = BLOCK / 2;

	/** A GEOS file read from a CVT file */
	public static final class Contents {
		/** The directory entry, without blocks */
		public final CbmFile entry;
		/** The data of a sequential file, empty for a VLIR file */
		public final byte[] data;
		/** The info block, and the index and records of a VLIR file */
		public final GeosParts parts;

		private Contents(CbmFile entry, byte[] data, GeosParts parts) {
			this.entry = entry;
			this.data = data;
			this.parts = parts;
		}
	}

	private Cvt() {
	}

	/** @return true when the data starts like a CVT file */
	public static boolean isCvt(byte[] data) {
		return data != null && data.length >= 2 * BLOCK
				&& Arrays.equals(data, SIGNATURE_MATCH_POS, SIGNATURE_MATCH_POS + SIGNATURE_MATCH.length, SIGNATURE_MATCH, 0, SIGNATURE_MATCH.length);
	}

	/**
	 * @param entry the directory entry of the GEOS file
	 * @param data the data of a sequential file, not used for a VLIR file
	 * @param parts the info block, and the index and records of a VLIR file
	 * @return the file as a CVT file
	 */
	public static byte[] toCvt(CbmFile entry, byte[] data, GeosParts parts) {
		var out = new ByteArrayOutputStream();
		var dirEntry = new byte[DiskImage.DIR_ENTRY_SIZE];
		var copy = new CbmFile(entry);
		copy.setFileScratched(false);
		copy.toBytes(dirEntry, 0);
		var header = new byte[BLOCK];
		System.arraycopy(dirEntry, 2, header, 0, ENTRY_SIZE);
		for (int pos : TRACK_SECTOR_BYTES) {
			header[pos] = 0;
		}
		header[STRUCTURE_POS] = (byte) (parts.isVlir() ? 1 : 0);
		var signature = ((parts.isVlir() ? "PRG" : "SEQ") + SIGNATURE).getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(signature, 0, header, ENTRY_SIZE, signature.length);
		out.writeBytes(header);
		out.writeBytes(parts.getInfo());
		if (!parts.isVlir()) {
			out.writeBytes(data);
			return out.toByteArray();
		}
		var records = parts.getRecords();
		out.writeBytes(getRecordTable(parts.getIndex(), records));
		for (var r : records) {
			if (r != null && r.length > 0) {
				// Each record starts in a new block
				out.writeBytes(new byte[(BLOCK - out.size() % BLOCK) % BLOCK]);
				out.writeBytes(r);
			}
		}
		return out.toByteArray();
	}

	/**
	 * @return the index block with the number of blocks of each record, and the index of the last byte in its last
	 * block, like the link of the last block. A record without data is empty. Where there is no record, the 0/0 at
	 * the end and the 0/0xff of an empty record are kept.
	 */
	private static byte[] getRecordTable(byte[] index, byte[][] records) {
		var table = new byte[BLOCK];
		for (int i = 0; i < RECORDS; i++) {
			var r = records[i];
			if (r != null && r.length > 0) {
				table[i * 2] = (byte) ((r.length + BLOCK - 1) / BLOCK);
				table[i * 2 + 1] = (byte) (r.length % BLOCK != 0 ? r.length % BLOCK + 1 : 0xff);
			} else {
				table[i * 2 + 1] = (byte) (r == null && index[i * 2 + 1] == 0 ? 0 : 0xff);
			}
		}
		return table;
	}

	/**
	 * @param cvt a CVT file
	 * @return the GEOS file in it
	 * @throws CbmException when it isn't a valid CVT file
	 */
	public static Contents parse(byte[] cvt) throws CbmException {
		if (!isCvt(cvt)) {
			throw new CbmException("Not a CVT file: no GEOS file signature.");
		}
		var info = Arrays.copyOfRange(cvt, BLOCK, 2 * BLOCK);
		if (!Arrays.equals(info, 0, INFO_BLOCK_START.length, INFO_BLOCK_START, 0, INFO_BLOCK_START.length)) {
			throw new CbmException("Not a CVT file: the info block has no icon.");
		}
		var dirEntry = new byte[DiskImage.DIR_ENTRY_SIZE];
		System.arraycopy(cvt, 0, dirEntry, 2, ENTRY_SIZE);
		var entry = new CbmFile(dirEntry, 0);
		var type = entry.getFileType();
		if (entry.isFileScratched() || type != FileType.PRG && type != FileType.SEQ && type != FileType.USR || entry.getGeos(1) == 0) {
			throw new CbmException("Not a CVT file: the directory entry is not of a GEOS file.");
		}
		entry.setTrack(0);
		entry.setSector(0);
		entry.setRelTrack(0);
		entry.setRelSector(0);
		int structure = cvt[STRUCTURE_POS] & 0xff;
		if (structure == 0) {
			var data = Arrays.copyOfRange(cvt, 2 * BLOCK, cvt.length);
			// The info block, and the data blocks of which even an empty file has one
			entry.setSizeInBlocks(1 + Math.max(1, (data.length + BLOCK - 1) / BLOCK));
			return new Contents(entry, data, new GeosParts(info, null, null));
		} else if (structure != 1) {
			throw new CbmException("Not a CVT file: the structure " + structure + " is neither sequential nor VLIR.");
		} else if (cvt.length < 3 * BLOCK) {
			throw new CbmException("Not a CVT file: the index block of the VLIR file is missing.");
		}
		return parseVlir(cvt, entry, info);
	}

	/**
	 * @return the VLIR file: its records, after the index block with the number of blocks and last byte of each
	 * @throws CbmException when a record isn't valid, or the file is too short for it
	 */
	private static Contents parseVlir(byte[] cvt, CbmFile entry, byte[] info) throws CbmException {
		var index = Arrays.copyOfRange(cvt, 2 * BLOCK, 3 * BLOCK);
		var records = new byte[RECORDS][];
		int pos = 3 * BLOCK;
		// The info block and the index block
		int blocks = 2;
		for (int i = 0; i < RECORDS; i++) {
			int count = index[i * 2] & 0xff;
			int last = index[i * 2 + 1] & 0xff;
			if (count == 0) {
				if (last != 0 && last != 0xff) {
					throw new CbmException("Not a CVT file: record " + i + " has no blocks, but " + last + " bytes.");
				}
				continue;
			} else if (last < 2) {
				throw new CbmException("Not a CVT file: the last block of record " + i + " has no data.");
			}
			int length = BLOCK * (count - 1) + last - 1;
			if (pos + length > cvt.length) {
				throw new CbmException("Not a CVT file: record " + i + " is " + (pos + length - cvt.length) + " bytes short.");
			}
			records[i] = Arrays.copyOfRange(cvt, pos, pos + length);
			pos += BLOCK * count;
			blocks += count;
		}
		entry.setSizeInBlocks(blocks);
		return new Contents(entry, new byte[0], new GeosParts(info, index, records));
	}
}
