package droid64.d64;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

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
 * A file in a PC64 container (.P00, .S00, .U00, .R00), which has the Commodore name of the file and the record
 * length of a REL file, which a file on the local file system doesn't have otherwise. VICE reads and writes them.
 * The file type is the first letter of the extension. The header is 26 bytes:
 * <ul>
 * <li>$00-07: "C64File" and $00</li>
 * <li>$08-17: the name in PETSCII, padded with $00</li>
 * <li>$18: $00</li>
 * <li>$19: the record length of a REL file, or $00</li>
 * </ul>
 * The data of the file follows.
 */
public final class P00 {

	/** The extension of a REL file, without the dot */
	public static final String REL_EXTENSION = "r00";
	/** The size of the header */
	private static final int HEADER_SIZE = 0x1a;
	/** The first bytes */
	private static final byte[] SIGNATURE = "C64File\0".getBytes(StandardCharsets.US_ASCII);
	/** Where the name is */
	private static final int NAME_POS = 0x08;
	/** Where the record length is */
	private static final int RECORD_LENGTH_POS = 0x19;
	/** In a directory entry: the name, padded with shifted spaces, and the record length */
	private static final int ENTRY_NAME_POS = 0x05;
	private static final int ENTRY_RECORD_LENGTH_POS = 0x17;
	/** The padding of names in a directory entry */
	private static final int SHIFTED_SPACE = 0xa0;

	/** A file read from a PC64 container */
	public static final class Contents {
		/** A directory entry with the name and the record length, and the file type when it is a REL file */
		public final CbmFile entry;
		/** The data of the file */
		public final byte[] data;

		private Contents(CbmFile entry, byte[] data) {
			this.entry = entry;
			this.data = data;
		}

		/** @return true when it is a REL file, with its record length */
		public boolean isRel() {
			return entry.getRecordLength() > 0;
		}
	}

	private P00() {
	}

	/** @return true when the data starts with the header of a PC64 container */
	public static boolean isP00(byte[] data) {
		return data != null && data.length >= HEADER_SIZE
				&& Arrays.equals(data, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length);
	}

	/**
	 * @param data a PC64 container
	 * @param fileType the type of the file, from the extension, which is REL when the header has a record length
	 * @return the file in it, with its name, and the record length of a REL file
	 * @throws CbmException when it isn't one, or has no name
	 */
	public static Contents parse(byte[] data, FileType fileType) throws CbmException {
		if (!isP00(data)) {
			throw new CbmException("Not a PC64 file: no C64File header.");
		}
		int recordLength = data[RECORD_LENGTH_POS] & 0xff;
		var dirEntry = new byte[DiskImage.DIR_ENTRY_SIZE];
		dirEntry[0x02] = (byte) (0x80 | (recordLength > 0 ? FileType.REL : fileType).type);
		int nameLength = 0;
		while (nameLength < DiskImage.DISK_NAME_LENGTH && data[NAME_POS + nameLength] != 0) {
			nameLength++;
		}
		if (nameLength == 0) {
			throw new CbmException("Not a PC64 file: the name is empty.");
		}
		Arrays.fill(dirEntry, ENTRY_NAME_POS, ENTRY_NAME_POS + DiskImage.DISK_NAME_LENGTH, (byte) SHIFTED_SPACE);
		System.arraycopy(data, NAME_POS, dirEntry, ENTRY_NAME_POS, nameLength);
		// The record length is in the byte after the side sector, where GEOS files have their structure
		dirEntry[ENTRY_RECORD_LENGTH_POS] = (byte) recordLength;
		return new Contents(new CbmFile(dirEntry, 0), Arrays.copyOfRange(data, HEADER_SIZE, data.length));
	}

	/**
	 * @param entry the directory entry, with the name and the record length of a REL file
	 * @param data the data of the file
	 * @return the file in a PC64 container
	 */
	public static byte[] toP00(CbmFile entry, byte[] data) {
		var p00 = new byte[HEADER_SIZE + data.length];
		System.arraycopy(SIGNATURE, 0, p00, 0, SIGNATURE.length);
		var dirEntry = new byte[DiskImage.DIR_ENTRY_SIZE];
		entry.toBytes(dirEntry, 0);
		// The name without the shifted spaces it is padded with
		int nameLength = DiskImage.DISK_NAME_LENGTH;
		while (nameLength > 0 && (dirEntry[ENTRY_NAME_POS + nameLength - 1] & 0xff) == SHIFTED_SPACE) {
			nameLength--;
		}
		System.arraycopy(dirEntry, ENTRY_NAME_POS, p00, NAME_POS, nameLength);
		p00[RECORD_LENGTH_POS] = (byte) (entry.getFileType() == FileType.REL ? entry.getRecordLength() : 0);
		System.arraycopy(data, 0, p00, HEADER_SIZE, data.length);
		return p00;
	}

	/**
	 * @param fileName a file name, like file.r00
	 * @return the file type of the extension of a PC64 container, or null when it isn't one
	 */
	public static FileType getFileType(String fileName) {
		if (fileName == null || fileName.length() < 4 || fileName.charAt(fileName.length() - 4) != '.'
				|| !Character.isDigit(fileName.charAt(fileName.length() - 2)) || !Character.isDigit(fileName.charAt(fileName.length() - 1))) {
			return null;
		}
		switch (Character.toLowerCase(fileName.charAt(fileName.length() - 3))) {
		case 'd':
			return FileType.DEL;
		case 's':
			return FileType.SEQ;
		case 'p':
			return FileType.PRG;
		case 'u':
			return FileType.USR;
		case 'r':
			return FileType.REL;
		default:
			return null;
		}
	}
}
