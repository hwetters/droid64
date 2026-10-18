package droid64.d64;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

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
 * Writes files in the directory of a CP/M disk: adds, deletes and renames them, like CP/M does.
 * <p>
 * A directory entry (an extent) has the user number, the name and extension, the extent number, the number of
 * records of 128 bytes, and the allocation units of the data. CP/M finds the free allocation units from the
 * directory, so the BAM of the Commodore disk, where CP/M marks all blocks as used, is not changed.
 */
public final class CpmDirectory {

	/** The user byte of an unused directory entry */
	static final int UNUSED_ENTRY = 0xe5;
	/** The highest user number of a file. Higher values are labels, passwords and time stamps. */
	private static final int MAX_USER = 0x0f;
	private static final int ENTRY_SIZE = 32;
	private static final int ENTRIES_PER_BLOCK = 8;
	private static final int RECORD_SIZE = 128;
	/** Records in a logical extent of 16 kB */
	private static final int RECORDS_PER_EXTENT = 128;
	private static final int NAME_LENGTH = 8;
	private static final int EXT_LENGTH = 3;
	/** Characters which CP/M doesn't allow in names */
	private static final String INVALID_CHARS = "<>.,;:=?*[]";
	/** The end of a text file, which fills the last record */
	private static final byte EOF = 0x1a;

	/** How the CP/M area of a disk is laid out. */
	public static final class Layout {
		final int dirTrack;
		final int[] dirSectors;
		final boolean use16BitAllocUnits;
		final int blocksPerAllocUnit;
		final int allocUnits;

		/**
		 * @param dirTrack the track of the directory
		 * @param dirSectors the sectors of the directory, in order
		 * @param use16BitAllocUnits true when an entry has 8 allocation units of 2 bytes, false for 16 of 1 byte
		 * @param blocksPerAllocUnit the blocks of 256 bytes in an allocation unit
		 * @param allocUnits the number of allocation units, like the DSM of the disk parameter block plus one
		 */
		public Layout(int dirTrack, int[] dirSectors, boolean use16BitAllocUnits, int blocksPerAllocUnit, int allocUnits) {
			this.dirTrack = dirTrack;
			this.dirSectors = dirSectors.clone();
			this.use16BitAllocUnits = use16BitAllocUnits;
			this.blocksPerAllocUnit = blocksPerAllocUnit;
			this.allocUnits = allocUnits;
		}

		/** @return the allocation units of the directory, which start at unit 0 */
		int getDirAllocUnits() {
			return (dirSectors.length + blocksPerAllocUnit - 1) / blocksPerAllocUnit;
		}

		int getAllocUnitsPerEntry() {
			return use16BitAllocUnits ? 8 : 16;
		}

		int getAllocUnitBytes() {
			return blocksPerAllocUnit * DiskImage.BLOCK_SIZE;
		}

		/** @return the logical extents of 16 kB in an entry, which the extent mask (EXM) of CP/M is one less than */
		int getExtentsPerEntry() {
			return Math.max(1, getAllocUnitsPerEntry() * getAllocUnitBytes() / (RECORDS_PER_EXTENT * RECORD_SIZE));
		}
	}

	private final DiskImage image;
	private final Layout layout;

	/**
	 * @param image the CP/M disk
	 * @throws CbmException when the image has no CP/M directory which can be written
	 */
	CpmDirectory(DiskImage image) throws CbmException {
		this.image = image;
		this.layout = image.getCpmLayout();
		if (layout == null) {
			throw new CbmException("Writing is not supported for this CP/M format.");
		}
	}

	/**
	 * @param name a file name, like hello.txt
	 * @return the name in the CP/M directory: up to 8 characters, a dot and up to 3, in upper case, without the
	 * characters CP/M doesn't allow, like HELLO.TXT. Empty when no character is left of the name.
	 */
	public static String getCpmName(String name) {
		var parts = splitName(name);
		if (parts[0].isEmpty()) {
			return Utility.EMPTY;
		}
		return parts[1].isEmpty() ? parts[0] : parts[0] + '.' + parts[1];
	}

	/** @return the name and the extension, cleaned like {@link #getCpmName(String)}, without padding */
	private static String[] splitName(String name) {
		var trimmed = name == null ? Utility.EMPTY : name.trim();
		int dot = trimmed.lastIndexOf('.');
		var base = dot >= 0 ? trimmed.substring(0, dot) : trimmed;
		var ext = dot >= 0 ? trimmed.substring(dot + 1) : Utility.EMPTY;
		return new String[] { clean(base, NAME_LENGTH), clean(ext, EXT_LENGTH) };
	}

	private static String clean(String part, int maxLength) {
		var out = new StringBuilder();
		for (char c : part.toUpperCase(Locale.ROOT).toCharArray()) {
			if (c > 0x20 && c < 0x7f && INVALID_CHARS.indexOf(c) < 0 && out.length() < maxLength) {
				out.append(c);
			}
		}
		return out.toString();
	}

	/** @return the byte positions of all the entries of the directory */
	private List<Integer> getEntryPositions() {
		var list = new ArrayList<Integer>();
		for (int sector : layout.dirSectors) {
			int offset = image.getSectorOffset(layout.dirTrack, sector);
			for (int i = 0; i < ENTRIES_PER_BLOCK; i++) {
				list.add(offset + i * ENTRY_SIZE);
			}
		}
		return list;
	}

	/** @return the allocation units which files use, from all entries of the directory */
	private TreeSet<Integer> getUsedAllocUnits() {
		var used = new TreeSet<Integer>();
		for (int au = 0; au < layout.getDirAllocUnits(); au++) {
			used.add(au);
		}
		for (int pos : getEntryPositions()) {
			if ((image.cbmDisk[pos] & 0xff) <= MAX_USER) {
				for (int i = 0; i < layout.getAllocUnitsPerEntry(); i++) {
					int au = getAllocUnit(pos, i);
					if (au != 0) {
						used.add(au);
					}
				}
			}
		}
		return used;
	}

	private int getAllocUnit(int pos, int index) {
		if (layout.use16BitAllocUnits) {
			return (image.cbmDisk[pos + 0x10 + index * 2] & 0xff) | ((image.cbmDisk[pos + 0x11 + index * 2] & 0xff) << 8);
		}
		return image.cbmDisk[pos + 0x10 + index] & 0xff;
	}

	private void setAllocUnit(int pos, int index, int au) {
		if (layout.use16BitAllocUnits) {
			image.cbmDisk[pos + 0x10 + index * 2] = (byte) au;
			image.cbmDisk[pos + 0x11 + index * 2] = (byte) (au >> 8);
		} else {
			image.cbmDisk[pos + 0x10 + index] = (byte) au;
		}
	}

	/** @return the number of free bytes, in whole allocation units */
	public long getFreeBytes() {
		long free = 0;
		var used = getUsedAllocUnits();
		for (int au = 0; au < layout.allocUnits; au++) {
			if (!used.contains(au) && image.getCpmBlockOffset(au, 0) >= 0) {
				free++;
			}
		}
		return free * layout.getAllocUnitBytes();
	}

	/**
	 * Save a file in user area 0. The last record is filled up with the end of file character $1A, as CP/M only
	 * knows the size in records. When it doesn't fit, nothing is changed.
	 * @param name the name, like HELLO.TXT, which {@link #getCpmName(String)} makes a CP/M name of
	 * @param data the data
	 * @return true when it was saved
	 * @throws CbmException when the name is not valid, or the file doesn't fit on the disk or in the directory
	 */
	boolean save(String name, byte[] data) throws CbmException {
		var parts = splitName(name);
		if (parts[0].isEmpty()) {
			throw new CbmException("No valid characters for a CP/M name in " + name + '.');
		}
		int records = (data.length + RECORD_SIZE - 1) / RECORD_SIZE;
		int auBytes = layout.getAllocUnitBytes();
		int auCount = (data.length + auBytes - 1) / auBytes;
		int entryCount = Math.max(1, (auCount + layout.getAllocUnitsPerEntry() - 1) / layout.getAllocUnitsPerEntry());
		var freeEntries = getEntryPositions().stream().filter(p -> (image.cbmDisk[p] & 0xff) == UNUSED_ENTRY).limit(entryCount).toArray(Integer[]::new);
		if (freeEntries.length < entryCount) {
			throw new CbmException("The CP/M directory is full: " + getCpmName(name) + " needs " + entryCount + " entries.");
		}
		var freeUnits = getFreeAllocUnits(auCount);
		if (freeUnits.size() < auCount) {
			throw new CbmException("The disk is full: " + getCpmName(name) + " needs " + (long) auCount * auBytes + " bytes, but only "
					+ getFreeBytes() + " are free.");
		}
		writeData(data, records, freeUnits);
		int recordsLeft = records;
		for (int e = 0; e < entryCount; e++) {
			int perEntry = layout.getExtentsPerEntry() * RECORDS_PER_EXTENT;
			int entryRecords = Math.min(recordsLeft, perEntry);
			int from = e * layout.getAllocUnitsPerEntry();
			writeEntry(freeEntries[e], parts, e, entryRecords,
					freeUnits.subList(from, Math.min(freeUnits.size(), from + layout.getAllocUnitsPerEntry())));
			recordsLeft -= entryRecords;
		}
		return true;
	}

	/** @return the lowest free allocation units, at most the number which is needed */
	private List<Integer> getFreeAllocUnits(int needed) {
		var used = getUsedAllocUnits();
		var free = new ArrayList<Integer>();
		for (int au = 0; au < layout.allocUnits && free.size() < needed; au++) {
			if (!used.contains(au) && image.getCpmBlockOffset(au, layout.blocksPerAllocUnit - 1) >= 0) {
				free.add(au);
			}
		}
		return free;
	}

	/** Write the data in the allocation units: whole records, the last filled with $1A, and the rest of the unit with $E5 */
	private void writeData(byte[] data, int records, List<Integer> units) {
		var padded = Arrays.copyOf(data, units.size() * layout.getAllocUnitBytes());
		Arrays.fill(padded, data.length, records * RECORD_SIZE, EOF);
		Arrays.fill(padded, records * RECORD_SIZE, padded.length, (byte) UNUSED_ENTRY);
		int src = 0;
		for (int au : units) {
			for (int b = 0; b < layout.blocksPerAllocUnit; b++) {
				System.arraycopy(padded, src, image.cbmDisk, image.getCpmBlockOffset(au, b), DiskImage.BLOCK_SIZE);
				src += DiskImage.BLOCK_SIZE;
			}
		}
	}

	/**
	 * Write an entry of a file. With more than one logical extent in an entry, its extent number is the one of the
	 * last logical extent with records, and its record count the records in that one, like CP/M writes it.
	 * @param index the number of the entry of the file, from 0
	 * @param records the records in this entry
	 */
	private void writeEntry(int pos, String[] parts, int index, int records, List<Integer> units) {
		Arrays.fill(image.cbmDisk, pos, pos + ENTRY_SIZE, (byte) 0);
		writeName(pos, parts, null);
		int fullExtents = records == 0 ? 0 : (records - 1) / RECORDS_PER_EXTENT;
		int extent = index * layout.getExtentsPerEntry() + fullExtents;
		image.cbmDisk[pos + 0x0c] = (byte) (extent & 0x1f);
		image.cbmDisk[pos + 0x0e] = (byte) (extent >> 5);
		image.cbmDisk[pos + 0x0f] = (byte) (records - fullExtents * RECORDS_PER_EXTENT);
		for (int i = 0; i < units.size(); i++) {
			setAllocUnit(pos, i, units.get(i));
		}
	}

	/**
	 * Write the user number 0, unless an entry is given, and the name and extension padded with spaces. The
	 * attributes in the high bits of the extension, like read only, are kept from the entry.
	 * @param from the entry with the attributes, or null for none
	 */
	private void writeName(int pos, String[] parts, Integer from) {
		var name = String.format("%-8s%-3s", parts[0], parts[1]);
		for (int i = 0; i < NAME_LENGTH + EXT_LENGTH; i++) {
			int attribute = from != null ? image.cbmDisk[from + 1 + i] & 0x80 : 0;
			image.cbmDisk[pos + 1 + i] = (byte) (name.charAt(i) | attribute);
		}
	}

	/**
	 * Delete a file: its entries are marked as unused, and so are its allocation units, as CP/M finds the free
	 * units from the directory.
	 * @param file the file, as it was read from the directory
	 */
	void delete(CpmFile file) {
		for (int pos : file.getDirEntryPositions()) {
			image.cbmDisk[pos] = (byte) UNUSED_ENTRY;
		}
	}

	/**
	 * Rename a file in all its entries. Its user number and attributes are kept.
	 * @param file the file, as it was read from the directory
	 * @param newName the new name, like NEW.TXT
	 * @throws CbmException when the name is not valid, or another file of the user has it
	 */
	void rename(CpmFile file, String newName) throws CbmException {
		var parts = splitName(newName);
		if (parts[0].isEmpty()) {
			throw new CbmException("No valid characters for a CP/M name in " + newName + '.');
		}
		var positions = file.getDirEntryPositions();
		if (positions.isEmpty()) {
			throw new CbmException("The directory entries of " + file.getName() + " are not known.");
		}
		var padded = String.format("%-8s%-3s", parts[0], parts[1]);
		int user = image.cbmDisk[positions.get(0)] & 0xff;
		for (int pos : getEntryPositions()) {
			if (!positions.contains(pos) && (image.cbmDisk[pos] & 0xff) == user && padded.equals(Utility.getCpmString(image.cbmDisk, pos + 1, NAME_LENGTH + EXT_LENGTH))) {
				throw new CbmException("A file is already named " + getCpmName(newName) + '.');
			}
		}
		for (int pos : positions) {
			writeName(pos, parts, pos);
		}
	}
}
