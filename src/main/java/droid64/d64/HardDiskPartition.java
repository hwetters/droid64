package droid64.d64;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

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
 * A partition of a new Amiga hard disk: its drive name, like DH0, its size in MB, its AmigaDOS file system and the
 * name of its volume.
 */
public final class HardDiskPartition {

	/** New hard disks are at most this large, as they are kept in memory */
	public static final int MAX_TOTAL_MB = 2047;
	/** A partition list has room for the drive names of up to 31 characters */
	public static final int MAX_DRIVE_NAME = 31;
	/** The file systems of new partitions, from DOS0 (OFS) to DOS7 (FFS with long names) */
	public static final int MAX_DOS_TYPE = AdfWriter.MAX_WRITABLE_DOS_TYPE;
	/** The partitions of a new hard disk, when none are given */
	static final String DEFAULT_PARTITIONS = "DH0:100";

	private final String name;
	private final int megabytes;
	private final int dosType;
	private final String volume;

	private HardDiskPartition(String name, int megabytes, int dosType, String volume) {
		this.name = name;
		this.megabytes = megabytes;
		this.dosType = dosType;
		this.volume = volume;
	}

	/**
	 * @param name the drive name, like DH0
	 * @param megabytes the size, 1 to 2047 MB
	 * @param dosType the file system, 0 for OFS to 3 for FFS in international mode
	 * @param volume the name of the volume, or empty to name it like the drive
	 * @return the partition
	 * @throws CbmException when one of them is not valid
	 */
	public static HardDiskPartition of(String name, int megabytes, int dosType, String volume) throws CbmException {
		var drive = name == null ? Utility.EMPTY : name.trim();
		if (drive.isEmpty() || drive.length() > MAX_DRIVE_NAME || drive.contains("/") || !drive.equals(AdfWriter.getAmigaName(drive))) {
			throw new CbmException("Not a valid drive name: " + drive);
		} else if (megabytes < 1 || megabytes > MAX_TOTAL_MB) {
			throw new CbmException("A partition size is 1 to " + MAX_TOTAL_MB + " MB, not " + megabytes + '.');
		} else if (dosType < 0 || dosType > MAX_DOS_TYPE) {
			throw new CbmException("The file system of a new partition is DOS0 to DOS7, not DOS" + dosType + '.');
		}
		var label = AdfWriter.getAmigaName(volume);
		return new HardDiskPartition(drive, megabytes, dosType, label.isEmpty() ? drive : label);
	}

	/**
	 * @param partitions the partitions of a hard disk
	 * @throws CbmException when there are none or too many, two have the same drive name or volume name, or they are
	 * too large
	 */
	public static void check(List<HardDiskPartition> partitions) throws CbmException {
		if (partitions == null || partitions.isEmpty()) {
			throw new CbmException("A hard disk needs a partition.");
		} else if (partitions.size() > Rdb.MAX_PARTITIONS) {
			throw new CbmException("A hard disk can have up to " + Rdb.MAX_PARTITIONS + " partitions.");
		}
		var names = new HashSet<String>();
		var volumes = new HashSet<String>();
		for (var partition : partitions) {
			if (!names.add(partition.name.toUpperCase(Locale.ROOT))) {
				throw new CbmException("Two partitions are named " + partition.name + '.');
			} else if (!volumes.add(partition.volume.toUpperCase(Locale.ROOT))) {
				// AmigaDOS finds a volume by its name, so it would mix them up, like the volume it booted from
				throw new CbmException("Two partitions have the volume name " + partition.volume + ". Give each volume a name of its own.");
			}
		}
		long total = getTotalMegabytes(partitions);
		if (total > MAX_TOTAL_MB) {
			throw new CbmException("The partitions are " + total + " MB, but a new hard disk can be at most " + MAX_TOTAL_MB + " MB.");
		}
	}

	/** @return the size of the partitions, in MB */
	public static long getTotalMegabytes(List<HardDiskPartition> partitions) {
		return partitions.stream().mapToLong(p -> p.megabytes).sum();
	}

	/**
	 * Read the partitions of a new hard disk, like <code>DH0:100:FFS:System, DH1:400</code>: separated by commas,
	 * each with its drive name, its size in MB (or GB, with a G after it), and optionally its file system (DOS0 to
	 * DOS3, OFS or FFS) and the name of its volume.
	 * @param spec the partitions, or empty for one of 100 MB, DH0
	 * @param dosType the file system of the partitions which have none
	 * @param diskName the volume name of the first partition which has none. The others are named like their drives.
	 * @return the partitions
	 * @throws CbmException when the partitions are not valid, or too large
	 */
	public static List<HardDiskPartition> parse(String spec, int dosType, String diskName) throws CbmException {
		var text = spec == null || spec.isBlank() ? DEFAULT_PARTITIONS : spec;
		var partitions = new ArrayList<HardDiskPartition>();
		for (var item : text.split(",")) {
			partitions.add(parsePartition(item.trim(), dosType, partitions.isEmpty() ? diskName : null));
		}
		check(partitions);
		return partitions;
	}

	/**
	 * @param item a partition, like DH0:100:FFS:System
	 * @param dosType the file system when it has none
	 * @param diskName the volume name when it has none, or null to name it like its drive
	 */
	private static HardDiskPartition parsePartition(String item, int dosType, String diskName) throws CbmException {
		var parts = item.split(":", -1);
		if (parts.length < 2 || parts.length > 4) {
			throw new CbmException("A partition is a drive name and a size in MB, like DH0:100, optionally with a file system and a volume name, like DH0:100:FFS:System. Not: " + item);
		}
		int megabytes = parseSize(parts[1].trim());
		int type = parts.length > 2 && !parts[2].isBlank() ? parseDosType(parts[2]) : dosType;
		var volume = parts.length > 3 ? AdfWriter.getAmigaName(parts[3]) : Utility.EMPTY;
		return of(parts[0], megabytes, type, volume.isEmpty() ? diskName : volume);
	}

	private static int parseSize(String size) throws CbmException {
		var text = size.toUpperCase(Locale.ROOT);
		int factor = 1;
		if (text.endsWith("G") || text.endsWith("GB")) {
			factor = 1024;
			text = text.substring(0, text.indexOf('G'));
		} else if (text.endsWith("M") || text.endsWith("MB")) {
			text = text.substring(0, text.indexOf('M'));
		}
		try {
			long megabytes = Long.parseLong(text.trim()) * factor;
			if (megabytes >= 1 && megabytes <= MAX_TOTAL_MB) {
				return (int) megabytes;
			}
		} catch (NumberFormatException e) {
			// Not a number, as below
		}
		throw new CbmException("A partition size is 1 to " + MAX_TOTAL_MB + " MB, not " + size + '.');
	}

	private static int parseDosType(String fileSystem) throws CbmException {
		var id = fileSystem.trim().toUpperCase(Locale.ROOT);
		if (id.matches(ADF.FILE_SYSTEM_ID)) {
			return ADF.getDosType(id);
		}
		throw new CbmException("The file system of a new partition is DOS0 to DOS7, OFS or FFS, not " + fileSystem.trim() + '.');
	}

	/** @return the drive name, like DH0 */
	public String getName() {
		return name;
	}

	/** @return the size in MB */
	public int getMegabytes() {
		return megabytes;
	}

	/** @return the file system: 0 for OFS to 3 for FFS in international mode */
	public int getDosType() {
		return dosType;
	}

	/** @return the name of the volume */
	public String getVolume() {
		return volume;
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof HardDiskPartition)) {
			return false;
		}
		var other = (HardDiskPartition) obj;
		return name.equals(other.name) && megabytes == other.megabytes && dosType == other.dosType && volume.equals(other.volume);
	}

	@Override
	public int hashCode() {
		return Objects.hash(name, megabytes, dosType, volume);
	}

	@Override
	public String toString() {
		return name + ':' + megabytes + ":DOS" + dosType + ':' + volume;
	}
}
