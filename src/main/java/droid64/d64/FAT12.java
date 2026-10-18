package droid64.d64;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import droid64.d64.ADF.EntryType;
import droid64.gui.BAMPanel.BamState;
import droid64.gui.BAMPanel.BamTrack;
import droid64.gui.StringOutputStream;

/**<pre style='font-family:sans-serif;'>
 * Created on 9.11.2026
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
 * MS-DOS floppy disks of 720 kB and 1.44 MB, with the FAT12 file system. Directories are shown like those of an
 * Amiga disk, with the entries as {@link AdfFile}. An entry has its first cluster as its track, and its position in
 * the image, in directory entries, as its directory sector. Tracks count both sides of a cylinder, from 1.
 */
public class FAT12 extends DiskImage {

	private static final long serialVersionUID = 1L;

	public static final int SIZE_720K = 737280;
	public static final int SIZE_1440K = 1474560;

	private static final int SECTOR_SIZE = 512;
	private static final String NOT_A_FLOPPY = "Not a 720 kB or 1.44 MB floppy disk image.";
	private static final int ENTRY_SIZE = 32;
	private static final int CYLINDERS = 80;
	private static final int FIRST_CLUSTER = 2;
	private static final int BAD_CLUSTER = 0xff7;
	private static final int END_OF_CHAIN = 0xfff;
	/** The longest name of a file or directory */
	public static final int MAX_NAME_LENGTH = 255;
	/** Names which DOS gives devices, whatever their extension */
	private static final Set<String> DEVICE_NAMES = Set.of("CON", "PRN", "AUX", "NUL", "CLOCK$", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6",
			"COM7", "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");
	private static final String NOT_IN_FAT_NAMES = "<>:\"/\\|?*";
	private static final int LONG_NAME_CHARS = 13;
	private static final String SHORT_NAME_CHARS = "!#$%&'()-@^_`{}~";
	private static final int ATTR_VOLUME = 0x08;
	private static final int ATTR_DIRECTORY = 0x10;
	private static final int ATTR_ARCHIVE = 0x20;
	private static final int ATTR_LONG_NAME = 0x0f;
	private static final int DELETED = 0xe5;
	private static final int LOWER_CASE_BASE = 0x08;
	private static final int LOWER_CASE_EXT = 0x10;
	/** The offsets of the 13 UTF-16 characters of a long name entry */
	private static final int[] LONG_NAME_OFFSETS = { 1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30 };
	private static final Charset CHARSET = Charset.isSupported("IBM437") ? Charset.forName("IBM437") : java.nio.charset.StandardCharsets.ISO_8859_1;

	private int sectorsPerCluster;
	private int reservedSectors;
	private int sectorsPerFat;
	private int fatCount;
	private int rootStart;
	private int rootEntries;
	private int dataStart;
	private int clusterCount;
	/** The entries of the root directory, or null until the image has been read */
	private transient List<AdfFile> rootFiles;
	/** The open directory, or null for the root directory */
	private AdfFile parent;

	public FAT12(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat = imageFormat;
		this.feedbackStream = consoleStream;
		bam = new CbmBam(0, 1);
	}

	/**
	 * @param imageFormat the type of image
	 * @param imageData the bytes of the disk
	 * @param consoleStream the console
	 * @throws CbmException when it isn't a FAT12 disk
	 */
	public FAT12(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) throws CbmException {
		this(imageFormat, consoleStream);
		cbmDisk = imageData;
		readLayout();
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		// Other .img files can be very large, also compressed, and are not read
		boolean gzip = Utility.isGZipped(file);
		long size = gzip ? Utility.getGZippedSize(file) : file.length();
		if (size != SIZE_720K && size != SIZE_1440K) {
			throw new CbmException(NOT_A_FLOPPY);
		}
		if (gzip) {
			// The size at the end of a compressed file may be wrong, so no more than a floppy is read
			try (var in = new java.util.zip.GZIPInputStream(new java.io.FileInputStream(file))) {
				cbmDisk = Utility.readLimited(in, file.getName(), SIZE_1440K);
			} catch (java.io.IOException e) {
				throw new CbmException("Failed to read " + file.getName() + ": " + e.getMessage(), e);
			}
			compressed = true;
			this.file = file;
		} else {
			readImage(file, size > SIZE_720K ? DiskImageType.FAT12_1440K : DiskImageType.FAT12_720K);
		}
		readLayout();
		return this;
	}

	/** The format is the size of the image. */
	@Override
	public DiskImageType checkImageFormat() {
		if (cbmDisk != null) {
			imageFormat = cbmDisk.length == SIZE_720K ? DiskImageType.FAT12_720K : DiskImageType.FAT12_1440K;
		}
		return imageFormat;
	}

	/**
	 * Read where the parts of the file system are from the boot sector, or use the normal layout of the size of the
	 * disk when it has no valid one, like disks of early DOS versions.
	 * @throws CbmException when the image doesn't have the size of a disk of these types
	 */
	private void readLayout() throws CbmException {
		if (cbmDisk == null || (cbmDisk.length != SIZE_720K && cbmDisk.length != SIZE_1440K)) {
			throw new CbmException(NOT_A_FLOPPY);
		}
		checkImageFormat();
		int sectorSize = getWord(11);
		int perCluster = cbmDisk[13] & 0xff;
		int reserved = getWord(14);
		int fats = cbmDisk[16] & 0xff;
		int entries = getWord(17);
		int perFat = getWord(22);
		int total = getWord(19) != 0 ? getWord(19) : getWord(32) | getWord(34) << 16;
		// Some formatters leave the number of sectors 0, and then it is that of the image
		if (isBootSectorLayout(sectorSize, perCluster, reserved, fats, entries, perFat) && total != 0 && total != cbmDisk.length / SECTOR_SIZE) {
			// Like a 720 kB disk in a 1.44 MB image: the parts of the file system aren't where the size has them
			sectorsPerCluster = 0;
			throw new CbmException("The file system has " + total + " sectors, but the image " + cbmDisk.length / SECTOR_SIZE + '.');
		}
		if (!setLayout(sectorSize, perCluster, reserved, fats, entries, perFat)) {
			setNormalLayout();
		}
	}

	/**
	 * Use the layout which disks of the size of the image normally have, when the FAT after the boot sector is one of it.
	 * @throws CbmException when it isn't
	 */
	private void setNormalLayout() throws CbmException {
		boolean small = cbmDisk.length == SIZE_720K;
		if (!hasFatAfterBootSector(small ? 0xf9 : 0xf0) || !setLayout(SECTOR_SIZE, small ? 2 : 1, 1, 2, small ? 112 : 224, small ? 3 : 9)) {
			sectorsPerCluster = 0;
			throw new CbmException("Not a FAT12 disk image.");
		}
		feedbackStream.append("FAT12: No valid boot sector, using the normal layout of the disk size.\n");
	}

	/**
	 * @param media the media byte of a disk of the size of the image: F9 for 720 kB, and F0 for 1.44 MB
	 * @return true when the sector after the boot sector starts like a FAT of it: the media byte and two bytes of FF
	 */
	private boolean hasFatAfterBootSector(int media) {
		return (cbmDisk[SECTOR_SIZE] & 0xff) == media && (cbmDisk[SECTOR_SIZE + 1] & 0xff) == 0xff && (cbmDisk[SECTOR_SIZE + 2] & 0xff) == 0xff;
	}

	/** @return true when the values of a boot sector can be those of a FAT file system, whatever its size */
	private static boolean isBootSectorLayout(int sectorSize, int perCluster, int reserved, int fats, int entries, int perFat) {
		return sectorSize == SECTOR_SIZE && perCluster != 0 && Integer.bitCount(perCluster) == 1 && reserved != 0 && fats != 0 && fats <= 2
				&& entries != 0 && perFat != 0;
	}

	/** @return true when the values are valid for the image. They are then used. */
	private boolean setLayout(int sectorSize, int perCluster, int reserved, int fats, int entries, int perFat) {
		if (!isBootSectorLayout(sectorSize, perCluster, reserved, fats, entries, perFat)) {
			return false;
		}
		int total = cbmDisk.length / SECTOR_SIZE;
		int start = reserved + fats * perFat;
		int data = start + (entries * ENTRY_SIZE + SECTOR_SIZE - 1) / SECTOR_SIZE;
		if (data >= total) {
			return false;
		}
		int clusters = (total - data) / perCluster;
		if (perFat * SECTOR_SIZE * 2 / 3 < clusters + FIRST_CLUSTER) {
			return false;
		}
		sectorsPerCluster = perCluster;
		reservedSectors = reserved;
		sectorsPerFat = perFat;
		fatCount = fats;
		rootStart = start;
		rootEntries = entries;
		dataStart = data;
		clusterCount = clusters;
		return true;
	}

	private int getWord(int pos) {
		return (cbmDisk[pos] & 0xff) | (cbmDisk[pos + 1] & 0xff) << 8;
	}

	/** @return the value of the cluster in the first FAT */
	private int getFat(int cluster) {
		int pos = reservedSectors * SECTOR_SIZE + cluster * 3 / 2;
		int value = getWord(pos);
		return (cluster & 1) != 0 ? value >> 4 : value & 0xfff;
	}

	private boolean isValidCluster(int cluster) {
		return cluster >= FIRST_CLUSTER && cluster < clusterCount + FIRST_CLUSTER;
	}

	private int getClusterSector(int cluster) {
		return dataStart + (cluster - FIRST_CLUSTER) * sectorsPerCluster;
	}

	@Override
	public void readBAM() {
		try {
			readLayout();
			var root = readRoot();
			bam.setDiskName(getVolumeLabel());
			bam.setDiskId("FAT12");
			rootFiles = root;
		} catch (CbmException e) {
			feedbackStream.append(e.getMessage()).append('\n');
		}
	}

	/** @return the name of the volume entry in the root directory, or empty */
	private String getVolumeLabel() {
		for (int i = 0; i < rootEntries; i++) {
			int pos = rootStart * SECTOR_SIZE + i * ENTRY_SIZE;
			int first = cbmDisk[pos] & 0xff;
			if (first == 0) {
				break;
			}
			int attributes = cbmDisk[pos + 11] & 0xff;
			if (first != DELETED && attributes != ATTR_LONG_NAME && (attributes & ATTR_VOLUME) != 0) {
				return new String(cbmDisk, pos, 11, CHARSET).trim();
			}
		}
		return Utility.EMPTY;
	}

	private List<AdfFile> readRoot() {
		return readEntries(getRootSlots(), null, Utility.EMPTY, new HashSet<>());
	}

	/** @return the positions in the image of the entries of the root directory */
	private int[] getRootSlots() {
		return java.util.stream.IntStream.range(0, rootEntries).map(i -> rootStart * SECTOR_SIZE + i * ENTRY_SIZE).toArray();
	}

	/**
	 * @param first the first cluster of a directory
	 * @return the positions in the image of its entries
	 * @throws CbmException when its chain leaves the disk or loops
	 */
	private int[] getSlots(int first) throws CbmException {
		var slots = new ArrayList<Integer>();
		for (int cluster : getChain(first)) {
			int start = getClusterSector(cluster) * SECTOR_SIZE;
			for (int i = 0; i < sectorsPerCluster * SECTOR_SIZE / ENTRY_SIZE; i++) {
				slots.add(start + i * ENTRY_SIZE);
			}
		}
		return slots.stream().mapToInt(Integer::intValue).toArray();
	}

	/** @return the positions of the entries of a directory entry, or of the root directory for null */
	private int[] getSlots(AdfFile directory) throws CbmException {
		return directory == null ? getRootSlots() : getSlots(directory.getTrack());
	}

	/**
	 * @param first the first cluster
	 * @return the clusters of the chain, which is empty for a first cluster not on the disk
	 * @throws CbmException when the chain leaves the disk or loops
	 */
	private List<Integer> getChain(int first) throws CbmException {
		var chain = new ArrayList<Integer>();
		var guard = new CyclicGuard<Integer>();
		int cluster = first;
		while (isValidCluster(cluster)) {
			if (!guard.addSilent(cluster)) {
				throw new CbmException("Cluster " + cluster + " is used twice in the chain.");
			}
			chain.add(cluster);
			int next = getFat(cluster);
			if (next >= BAD_CLUSTER) {
				break;
			} else if (!isValidCluster(next)) {
				throw new CbmException("Cluster " + cluster + " is followed by " + next + ", which isn't on the disk.");
			}
			cluster = next;
		}
		return chain;
	}

	/**
	 * @param slots the positions of the entries of the directory
	 * @param owner the directory entry of it, or null for the root directory
	 * @param path the path of the entries
	 * @param visited the first clusters of the directories read so far, against directories which contain themselves
	 * @return the entries, in the order of the directory
	 */
	private List<AdfFile> readEntries(int[] slots, AdfFile owner, String path, Set<Integer> visited) {
		var files = new ArrayList<AdfFile>();
		var longName = new LongName();
		for (int pos : slots) {
			int first = cbmDisk[pos] & 0xff;
			if (first == 0) {
				break;
			}
			int attributes = cbmDisk[pos + 11] & 0xff;
			if (first == DELETED) {
				longName.clear();
			} else if (attributes == ATTR_LONG_NAME) {
				longName.add(cbmDisk, pos);
			} else if ((attributes & ATTR_VOLUME) != 0) {
				longName.clear();
			} else {
				var name = longName.get(cbmDisk, pos);
				longName.clear();
				if (name == null) {
					name = getShortName(cbmDisk, pos);
				}
				if (!".".equals(name) && !"..".equals(name)) {
					files.add(readEntry(cbmDisk, pos, name, owner, path, visited));
				}
			}
		}
		return files;
	}

	private AdfFile readEntry(byte[] data, int pos, String name, AdfFile owner, String path, Set<Integer> visited) {
		int cluster = (data[pos + 26] & 0xff) | (data[pos + 27] & 0xff) << 8;
		var entry = new AdfFile();
		entry.setParent(owner);
		entry.setPath(path);
		entry.setName(name);
		entry.setTrack(cluster);
		entry.setDirSector(pos / ENTRY_SIZE);
		if ((data[pos + 11] & ATTR_DIRECTORY) != 0) {
			entry.setEntryType(EntryType.DIRECTORY);
			entry.setFileType(FileType.DIR);
			if (visited.add(cluster)) {
				try {
					entry.getChildList().addAll(readEntries(getSlots(cluster), entry, path + '/' + name, visited));
				} catch (CbmException e) {
					feedbackStream.append("FAT12: Directory ").append(name).append(": ").append(e.getMessage()).append('\n');
				}
			} else {
				feedbackStream.append("FAT12: Directory ").append(name).append(" is already in the tree.\n");
			}
		} else {
			long size = (data[pos + 28] & 0xffL) | (data[pos + 29] & 0xffL) << 8 | (data[pos + 30] & 0xffL) << 16 | (data[pos + 31] & 0xffL) << 24;
			int sizeInBytes = (int) Math.min(size, Integer.MAX_VALUE);
			entry.setEntryType(EntryType.FILE);
			entry.setFileType(FileType.FILE);
			entry.setSizeInBytes(sizeInBytes);
			entry.setSizeInBlocks((int) ((size + SECTOR_SIZE - 1) / SECTOR_SIZE));
		}
		return entry;
	}

	/** @return the name in the entry, with a dot before the extension when it has one */
	private static String getShortName(byte[] data, int pos) {
		var bytes = Arrays.copyOfRange(data, pos, pos + 11);
		if ((bytes[0] & 0xff) == 0x05) {
			// A first character of 0xE5 is stored as 5, since 0xE5 is a deleted entry
			bytes[0] = (byte) DELETED;
		}
		var base = new String(bytes, 0, 8, CHARSET).stripTrailing();
		var extension = new String(bytes, 8, 3, CHARSET).stripTrailing();
		int caseFlags = data[pos + 12] & 0xff;
		if ((caseFlags & LOWER_CASE_BASE) != 0) {
			base = base.toLowerCase(Locale.ROOT);
		}
		if ((caseFlags & LOWER_CASE_EXT) != 0) {
			extension = extension.toLowerCase(Locale.ROOT);
		}
		return extension.isEmpty() ? base : base + '.' + extension;
	}

	/** The long file name of the entries before a directory entry */
	private static final class LongName {
		private final String[] parts = new String[20];
		private int checksum = -1;

		void clear() {
			Arrays.fill(parts, null);
			checksum = -1;
		}

		void add(byte[] data, int pos) {
			int sequence = data[pos] & 0x1f;
			if (sequence == 0 || sequence > parts.length) {
				clear();
				return;
			}
			int sum = data[pos + 13] & 0xff;
			if (checksum != sum) {
				clear();
				checksum = sum;
			}
			var part = new StringBuilder();
			for (int offset : LONG_NAME_OFFSETS) {
				char c = (char) ((data[pos + offset] & 0xff) | (data[pos + offset + 1] & 0xff) << 8);
				if (c == 0) {
					break;
				}
				part.append(c);
			}
			parts[sequence - 1] = part.toString();
		}

		/** @return the long name of the short entry, or null when it has none, or not all of it */
		String get(byte[] data, int pos) {
			if (checksum != getChecksum(data, pos)) {
				return null;
			}
			int count = 0;
			while (count < parts.length && parts[count] != null) {
				count++;
			}
			if (count == 0 || Arrays.stream(parts, count, parts.length).anyMatch(p -> p != null)) {
				return null;
			}
			return String.join(Utility.EMPTY, Arrays.copyOf(parts, count));
		}

		private static int getChecksum(byte[] data, int pos) {
			int sum = 0;
			for (int i = 0; i < 11; i++) {
				sum = (((sum & 1) << 7) + (sum >> 1) + (data[pos + i] & 0xff)) & 0xff;
			}
			return sum;
		}
	}

	/**
	 * @param first the first cluster
	 * @param size the size of the file
	 * @return the data of the file
	 * @throws CbmException when the chain leaves the disk, loops, or is shorter than the file
	 */
	private byte[] readChain(int first, int size) throws CbmException {
		int clusterSize = sectorsPerCluster * SECTOR_SIZE;
		if (size > clusterCount * clusterSize) {
			throw new CbmException("The file is larger than the disk.");
		}
		var data = new byte[size];
		int done = 0;
		for (int cluster : getChain(first)) {
			if (done >= size) {
				break;
			}
			int length = Math.min(clusterSize, size - done);
			System.arraycopy(cbmDisk, getClusterSector(cluster) * SECTOR_SIZE, data, done, length);
			done += length;
		}
		if (done < size) {
			throw new CbmException("The chain is shorter than the file.");
		}
		return data;
	}

	@Override
	public void readDirectory() {
		if (rootFiles == null) {
			readBAM();
		}
		cbmFile.clear();
		parent = findDirectory(parent);
		if (parent != null) {
			cbmFile.addAll(parent.getChildList());
		} else if (rootFiles != null) {
			cbmFile.addAll(rootFiles);
		}
		filesUsedCount = cbmFile.size();
	}

	@Override
	public byte[] getFileData(int number) throws CbmException {
		if (number < 0 || number >= cbmFile.size()) {
			throw new CbmException("No file " + number + '.');
		}
		var file = cbmFile.get(number);
		if (file.getFileType() == FileType.DIR) {
			throw new CbmException(file.getName() + " is a directory.");
		}
		if (file.getSizeInBytes() == 0) {
			return new byte[0];
		}
		return readChain(file.getTrack(), file.getSizeInBytes());
	}

	@Override
	public void setParent(CbmFile parent) {
		this.parent = parent instanceof AdfFile ? findDirectory((AdfFile) parent) : null;
	}

	@Override
	public CbmFile getParent() {
		return parent;
	}

	@Override
	public boolean isPartitionOpen() {
		return parent != null;
	}

	/** A directory isn't a disk of its own, so a program run from one, like in an emulator, gets the whole disk. */
	@Override
	public DiskImage savePartitionAsImage(File file) throws CbmException {
		try {
			java.nio.file.Files.write(file.toPath(), cbmDisk);
		} catch (java.io.IOException e) {
			throw new CbmException("Failed to write " + file + ": " + e.getMessage());
		}
		return this;
	}

	@Override
	public CbmFile getCurrentPartition() {
		return getParent();
	}

	@Override
	public void setCurrentPartition(CbmFile partition) {
		setParent(partition);
		readDirectory();
	}

	/** Follow the chain of every file and directory: chains which leave the disk, loop, share clusters or are too short are errors. */
	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		if (rootFiles == null) {
			readBAM();
		}
		getValidationErrorList().clear();
		if (rootFiles != null) {
			var used = new HashSet<Integer>();
			rootFiles.forEach(f -> validateEntry(f, used));
		}
		errors = getValidationErrorList().size();
		warnings = 0;
		return errors;
	}

	private void validateEntry(AdfFile entry, Set<Integer> used) {
		validateChain(entry, used);
		entry.getChildList().forEach(child -> validateEntry(child, used));
	}

	private void validateChain(AdfFile entry, Set<Integer> used) {
		boolean directory = entry.getFileType() == FileType.DIR;
		int cluster = entry.getTrack();
		if (cluster == 0 && !directory && entry.getSizeInBytes() == 0) {
			return;
		}
		var name = entry.getName();
		int clusters = 0;
		var chain = new HashSet<Integer>();
		while (true) {
			var block = getSector(getClusterSector(Math.max(cluster, FIRST_CLUSTER)) * SECTOR_SIZE);
			if (!isValidCluster(cluster)) {
				getValidationErrorList().add(ValidationError.Error.ERROR_FILE_SECTOR_OUTSIDE_IMAGE.getError(block, name));
				return;
			} else if (!chain.add(cluster)) {
				getValidationErrorList().add(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_SEEN.getError(block, name));
				return;
			} else if (!used.add(cluster)) {
				getValidationErrorList().add(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED.getError(block, name));
			}
			clusters++;
			int next = getFat(cluster);
			if (next >= BAD_CLUSTER) {
				break;
			}
			cluster = next;
		}
		long capacity = (long) clusters * sectorsPerCluster * SECTOR_SIZE;
		if (!directory && capacity < entry.getSizeInBytes()) {
			getValidationErrorList().add(ValidationError.Error.ERROR_FILE_CHAIN_TOO_SHORT.getError(getSector(getClusterSector(cluster) * SECTOR_SIZE), name));
		}
	}

	@Override
	public int getFirstSector() {
		return 0;
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return getMaxSectorCount();
	}

	@Override
	public int getTrackCount() {
		return CYLINDERS;
	}

	@Override
	public int getMaxSectorCount() {
		return cbmDisk != null ? cbmDisk.length / SECTOR_SIZE / CYLINDERS : 0;
	}

	@Override
	public int getBlocksFree() {
		int free = 0;
		for (int cluster = FIRST_CLUSTER; cluster < clusterCount + FIRST_CLUSTER; cluster++) {
			if (getFat(cluster) == 0) {
				free += sectorsPerCluster;
			}
		}
		return free;
	}

	@Override
	public BamTrack[] getBamTable() {
		int sectors = getMaxSectorCount();
		var table = new BamTrack[CYLINDERS];
		for (int row = 0; row < CYLINDERS; row++) {
			table[row] = new BamTrack(row + getFirstTrack(), sectors + 1);
			for (int sector = 0; sector < sectors; sector++) {
				table[row].bam[sector + 1] = isSectorFree(row + getFirstTrack(), sector) ? BamState.FREE : BamState.USED;
			}
		}
		return table;
	}

	@Override
	public int getBlockSize() {
		return SECTOR_SIZE;
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return ((track - getFirstTrack()) * getMaxSectorCount() + sector) * SECTOR_SIZE;
	}

	@Override
	public TrackSector getSector(int offset) {
		int sector = offset / SECTOR_SIZE;
		return new TrackSector(sector / getMaxSectorCount() + getFirstTrack(), sector % getMaxSectorCount());
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		int number = (track - getFirstTrack()) * getMaxSectorCount() + sector;
		if (number < dataStart) {
			return false;
		}
		int cluster = (number - dataStart) / sectorsPerCluster + FIRST_CLUSTER;
		return isValidCluster(cluster) && getFat(cluster) == 0;
	}

	@Override
	public void markSectorFree(int track, int sector) {
		// Read-only
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		// Read-only
	}

	/** @return the directory as it is in the tree of the image now, by its first cluster, or null when it isn't */
	private AdfFile findDirectory(AdfFile directory) {
		if (directory == null || rootFiles == null) {
			return directory;
		}
		return findDirectory(rootFiles, directory.getTrack());
	}

	private static AdfFile findDirectory(List<AdfFile> entries, int cluster) {
		for (var entry : entries) {
			if (entry.getFileType() == FileType.DIR) {
				var found = entry.getTrack() == cluster ? entry : findDirectory(entry.getChildList(), cluster);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	@Override
	protected TrackSector saveFileData(byte[] saveData) {
		return null;
	}

	@Override
	public boolean isFileWritable() {
		return sectorsPerCluster > 0;
	}

	@Override
	public boolean supportsDirectories() {
		return true;
	}

	/** A change of the file system. */
	private interface Change {
		void apply() throws CbmException;
	}

	/**
	 * Change the file system, and read it again. When it fails, the image is as it was.
	 * @throws CbmException when the change failed
	 */
	private void change(Change change) throws CbmException {
		var before = cbmDisk.clone();
		try {
			change.apply();
		} catch (CbmException | RuntimeException e) {
			System.arraycopy(before, 0, cbmDisk, 0, before.length);
			throw e;
		} finally {
			reread();
		}
	}

	private void reread() {
		rootFiles = null;
		readBAM();
		readDirectory();
	}

	/**
	 * @param name a file name
	 * @return the name as a file of a FAT disk can have it, without the characters it can't have, and at most 255
	 * characters. Empty when nothing is left of it.
	 */
	public static String toFatName(String name) {
		var text = name == null ? Utility.EMPTY : name;
		int start = 0;
		while (start < text.length() && text.charAt(start) == ' ') {
			start++;
		}
		var clean = new StringBuilder();
		for (int i = start; i < text.length(); i++) {
			char c = text.charAt(i);
			clean.append(c < 0x20 || NOT_IN_FAT_NAMES.indexOf(c) >= 0 ? '_' : c);
		}
		dropTrailingSpacesAndDots(clean);
		if (clean.length() > MAX_NAME_LENGTH) {
			clean.setLength(MAX_NAME_LENGTH);
			dropTrailingSpacesAndDots(clean);
		}
		return clean.toString();
	}

	private static void dropTrailingSpacesAndDots(StringBuilder text) {
		int length = text.length();
		while (length > 0 && (text.charAt(length - 1) == ' ' || text.charAt(length - 1) == '.')) {
			length--;
		}
		text.setLength(length);
	}

	/** A file from the file system keeps its name, and one from a Commodore disk gets its file type as extension. */
	@Override
	public String getNameInImage(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		if (!(cbmFile instanceof AdfFile) && cbmFile.getFsFile() != null) {
			return toFatName(cbmFile.getFsFile().getName());
		}
		return toFatName(!(cbmFile instanceof AdfFile) && isCopyFile ? Utility.pcFilename(cbmFile) : cbmFile.getName());
	}

	/** Names on FAT disks are the same when only their case differs. */
	@Override
	public CbmFile findFile(String name) {
		return cbmFile.stream().filter(f -> f != null && name.equalsIgnoreCase(f.getName())).findFirst().orElse(null);
	}

	/** Save a file in the directory which is open. */
	@Override
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData, int overrideByteSize) {
		var name = getNameInImage(cbmFile, isCopyFile, saveData);
		var data = saveData.length == overrideByteSize ? saveData : Arrays.copyOf(saveData, overrideByteSize);
		try {
			if (name.isEmpty()) {
				throw new CbmException("No valid characters in the name.");
			}
			var existing = findFile(name);
			if (existing != null && existing.getFileType() == FileType.DIR) {
				throw new CbmException("There is a directory named " + existing.getName() + '.');
			}
			change(() -> {
				int first = writeData(data);
				addEntry(parent, name, ATTR_ARCHIVE, first, data.length);
			});
			feedbackStream.append("saveFile: '").append(name).append("' (").append(data.length).append(" bytes)\n");
			return true;
		} catch (CbmException e) {
			feedbackStream.append("saveFile: ").append(e.getMessage()).append('\n');
			return false;
		}
	}

	private void setFat(int cluster, int value) {
		for (int fat = 0; fat < fatCount; fat++) {
			int pos = (reservedSectors + fat * sectorsPerFat) * SECTOR_SIZE + cluster * 3 / 2;
			int word = getWord(pos);
			word = (cluster & 1) != 0 ? (word & 0x000f) | value << 4 : (word & 0xf000) | value;
			cbmDisk[pos] = (byte) word;
			cbmDisk[pos + 1] = (byte) (word >> 8);
		}
	}

	/** @return the first count free clusters, lowest first */
	private int[] findFreeClusters(int count) throws CbmException {
		var free = new int[count];
		int found = 0;
		for (int cluster = FIRST_CLUSTER; found < count && cluster < clusterCount + FIRST_CLUSTER; cluster++) {
			if (getFat(cluster) == 0) {
				free[found++] = cluster;
			}
		}
		if (found < count) {
			throw new CbmException("The disk is full.");
		}
		return free;
	}

	/** @return the first cluster of the data, in new clusters, or 0 for no data */
	private int writeData(byte[] data) throws CbmException {
		if (data.length == 0) {
			return 0;
		}
		int clusterSize = sectorsPerCluster * SECTOR_SIZE;
		var clusters = findFreeClusters((data.length + clusterSize - 1) / clusterSize);
		for (int i = 0; i < clusters.length; i++) {
			int start = getClusterSector(clusters[i]) * SECTOR_SIZE;
			Arrays.fill(cbmDisk, start, start + clusterSize, (byte) 0);
			System.arraycopy(data, i * clusterSize, cbmDisk, start, Math.min(clusterSize, data.length - i * clusterSize));
			setFat(clusters[i], i + 1 < clusters.length ? clusters[i + 1] : END_OF_CHAIN);
		}
		return clusters[0];
	}

	/** Add a new entry to a directory, with a long name when the name can't be a short one as it is. */
	private void addEntry(AdfFile directory, String name, int attributes, int first, int size) throws CbmException {
		var entry = new byte[ENTRY_SIZE];
		entry[11] = (byte) attributes;
		setDate(entry);
		setCluster(entry, first);
		putInt(entry, 28, size);
		writeEntry(directory, name, entry);
	}

	/** Write the entry in the directory with the name, in the first entries free for it. */
	private void writeEntry(AdfFile directory, String name, byte[] entry) throws CbmException {
		var taken = getShortNames(directory);
		var shortName = getExactShortName(name);
		boolean exact = shortName.length > 0 && !taken.contains(new String(shortName, CHARSET));
		if (!exact) {
			// A name like config.sys is CONFIG.SYS for DOS, and its case is kept in a long name
			var upper = getExactShortName(name.toUpperCase(Locale.ROOT));
			shortName = upper.length > 0 && !taken.contains(new String(upper, CHARSET)) ? upper : makeShortName(name, taken);
		}
		System.arraycopy(shortName, 0, entry, 0, 11);
		int longEntries = exact ? 0 : (name.length() + LONG_NAME_CHARS - 1) / LONG_NAME_CHARS;
		int[] slots = findFreeSlots(directory, longEntries + 1);
		int checksum = LongName.getChecksum(entry, 0);
		for (int i = 0; i < longEntries; i++) {
			int number = longEntries - i;
			writeLongEntry(slots[i], name, number, number == longEntries, checksum);
		}
		System.arraycopy(entry, 0, cbmDisk, slots[longEntries], ENTRY_SIZE);
	}

	private void writeLongEntry(int pos, String name, int number, boolean last, int checksum) {
		Arrays.fill(cbmDisk, pos, pos + ENTRY_SIZE, (byte) 0);
		cbmDisk[pos] = (byte) (number | (last ? 0x40 : 0));
		cbmDisk[pos + 11] = (byte) ATTR_LONG_NAME;
		cbmDisk[pos + 13] = (byte) checksum;
		int start = (number - 1) * LONG_NAME_CHARS;
		for (int i = 0; i < LONG_NAME_CHARS; i++) {
			int index = start + i;
			int c = getLongNameChar(name, index);
			cbmDisk[pos + LONG_NAME_OFFSETS[i]] = (byte) c;
			cbmDisk[pos + LONG_NAME_OFFSETS[i] + 1] = (byte) (c >> 8);
		}
	}

	/** @return the character of a long name at the index: after the name a zero, and then padding */
	private static int getLongNameChar(String name, int index) {
		if (index < name.length()) {
			return name.charAt(index);
		}
		return index == name.length() ? 0 : 0xffff;
	}

	/** @return the 11 bytes of the short name when the name is one as it is, or else no bytes */
	private static byte[] getExactShortName(String name) {
		int dot = name.lastIndexOf('.');
		var base = dot >= 0 ? name.substring(0, dot) : name;
		var extension = dot >= 0 ? name.substring(dot + 1) : Utility.EMPTY;
		if (base.isEmpty() || base.length() > 8 || extension.length() > 3 || !isShortNameText(base) || !isShortNameText(extension)
				|| DEVICE_NAMES.contains(base)) {
			return new byte[0];
		}
		return toShortNameBytes(base, extension);
	}

	private static boolean isShortNameText(String text) {
		return text.chars().allMatch(FAT12::isShortNameChar);
	}

	private static boolean isShortNameChar(int c) {
		return (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || SHORT_NAME_CHARS.indexOf(c) >= 0;
	}

	private static byte[] toShortNameBytes(String base, String extension) {
		var bytes = new byte[11];
		Arrays.fill(bytes, (byte) ' ');
		for (int i = 0; i < base.length(); i++) {
			bytes[i] = (byte) base.charAt(i);
		}
		for (int i = 0; i < extension.length(); i++) {
			bytes[8 + i] = (byte) extension.charAt(i);
		}
		return bytes;
	}

	/** @return only the characters of a short name, in upper case, with an underscore for others */
	private static String toShortNameText(String text) {
		var out = new StringBuilder();
		for (char c : text.toUpperCase(Locale.ROOT).toCharArray()) {
			if (c != ' ' && c != '.') {
				out.append(isShortNameChar(c) ? c : '_');
			}
		}
		return out.toString();
	}

	/** @return a short name for a long name, like LONGFI~1.TXT, which no other entry of the directory has */
	private static byte[] makeShortName(String name, Set<String> taken) throws CbmException {
		int dot = name.lastIndexOf('.');
		var base = toShortNameText(dot > 0 ? name.substring(0, dot) : name);
		var extension = toShortNameText(dot > 0 ? name.substring(dot + 1) : Utility.EMPTY);
		extension = extension.substring(0, Math.min(3, extension.length()));
		if (base.isEmpty() || DEVICE_NAMES.contains(base)) {
			// A device name gets a number, like CON~1
			base = base.isEmpty() ? "_" : base;
		}
		for (int n = 1; n < 1_000_000; n++) {
			var tail = "~" + n;
			var bytes = toShortNameBytes(base.substring(0, Math.min(8 - tail.length(), base.length())) + tail, extension);
			if (!taken.contains(new String(bytes, CHARSET))) {
				return bytes;
			}
		}
		throw new CbmException("No short name for " + name + '.');
	}

	/** @return the short names of the entries of the directory */
	private Set<String> getShortNames(AdfFile directory) throws CbmException {
		var names = new HashSet<String>();
		for (int pos : getSlots(directory)) {
			int first = cbmDisk[pos] & 0xff;
			if (first == 0) {
				break;
			}
			if (first != DELETED && (cbmDisk[pos + 11] & 0xff) != ATTR_LONG_NAME) {
				names.add(new String(cbmDisk, pos, 11, CHARSET));
			}
		}
		return names;
	}

	/**
	 * @return the positions of count free entries after each other in the directory. A sub-directory gets a new
	 * cluster when it needs one.
	 * @throws CbmException when the root directory is full, or the disk
	 */
	private int[] findFreeSlots(AdfFile directory, int count) throws CbmException {
		var slots = getSlots(directory);
		int run = 0;
		for (int i = 0; i < slots.length; i++) {
			int first = cbmDisk[slots[i]] & 0xff;
			if (first == 0) {
				// The end of the directory: what is after it is free, and the entries there are not read
				for (int j = i; j < slots.length; j++) {
					Arrays.fill(cbmDisk, slots[j], slots[j] + ENTRY_SIZE, (byte) 0);
				}
				if (i - run + count <= slots.length) {
					return Arrays.copyOfRange(slots, i - run, i - run + count);
				}
				break;
			}
			run = first == DELETED ? run + 1 : 0;
			if (run == count) {
				return Arrays.copyOfRange(slots, i - run + 1, i + 1);
			}
		}
		if (directory == null) {
			throw new CbmException("The root directory is full.");
		}
		extendDirectory(directory);
		return findFreeSlots(directory, count);
	}

	/** Add an empty cluster to the end of the chain of a directory. */
	private void extendDirectory(AdfFile directory) throws CbmException {
		var chain = getChain(directory.getTrack());
		if (chain.isEmpty()) {
			throw new CbmException("The directory " + directory.getName() + " has no clusters.");
		}
		int cluster = findFreeClusters(1)[0];
		int start = getClusterSector(cluster) * SECTOR_SIZE;
		Arrays.fill(cbmDisk, start, start + sectorsPerCluster * SECTOR_SIZE, (byte) 0);
		setFat(chain.get(chain.size() - 1), cluster);
		setFat(cluster, END_OF_CHAIN);
	}

	private static void setCluster(byte[] entry, int cluster) {
		entry[26] = (byte) cluster;
		entry[27] = (byte) (cluster >> 8);
	}

	private static void putInt(byte[] data, int pos, int value) {
		for (int i = 0; i < 4; i++) {
			data[pos + i] = (byte) (value >> (8 * i));
		}
	}

	/** Set the times of creation and of the last change, and the date of the last access, to now. */
	private static void setDate(byte[] entry) {
		var now = java.time.LocalDateTime.now();
		int time = now.getHour() << 11 | now.getMinute() << 5 | now.getSecond() / 2;
		int date = Math.max(0, now.getYear() - 1980) << 9 | now.getMonthValue() << 5 | now.getDayOfMonth();
		for (int pos : new int[] { 14, 22 }) {
			entry[pos] = (byte) time;
			entry[pos + 1] = (byte) (time >> 8);
		}
		for (int pos : new int[] { 16, 18, 24 }) {
			entry[pos] = (byte) date;
			entry[pos + 1] = (byte) (date >> 8);
		}
	}

	private static int indexOf(int[] values, int value) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == value) {
				return i;
			}
		}
		return -1;
	}

	/** Free the entry at the index of the slots, and the long name entries before it. */
	private void freeSlots(int[] slots, int index) {
		freeLongSlots(slots, index);
		cbmDisk[slots[index]] = (byte) DELETED;
	}

	/** Free the long name entries before the entry at the index of the slots, which needs its name for the checksum. */
	private void freeLongSlots(int[] slots, int index) {
		int position = slots[index];
		int checksum = LongName.getChecksum(cbmDisk, position);
		for (int i = index - 1; i >= 0 && isLongEntryOf(slots[i], checksum); i--) {
			boolean last = (cbmDisk[slots[i]] & 0x40) != 0;
			cbmDisk[slots[i]] = (byte) DELETED;
			if (last) {
				break;
			}
		}
	}

	/** Give the long name entries before the entry at the index of the slots the checksum of its new short name. */
	private void setLongSlotsChecksum(int[] slots, int index, int newChecksum) {
		int checksum = LongName.getChecksum(cbmDisk, slots[index]);
		for (int i = index - 1; i >= 0 && isLongEntryOf(slots[i], checksum); i--) {
			boolean last = (cbmDisk[slots[i]] & 0x40) != 0;
			cbmDisk[slots[i] + 13] = (byte) newChecksum;
			if (last) {
				break;
			}
		}
	}

	private boolean isLongEntryOf(int pos, int checksum) {
		int first = cbmDisk[pos] & 0xff;
		return first != 0 && first != DELETED && (cbmDisk[pos + 11] & 0xff) == ATTR_LONG_NAME && (cbmDisk[pos + 13] & 0xff) == checksum;
	}

	/** Delete a file, or an empty directory. */
	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		if (!(cbmFile instanceof AdfFile)) {
			throw new CbmException("Not a file of the disk: " + cbmFile.getName());
		}
		var entry = (AdfFile) cbmFile;
		var directory = findDirectory(entry.getParent());
		change(() -> {
			if (entry.getFileType() == FileType.DIR && !isEmptyDirectory(entry)) {
				throw new CbmException("The directory " + entry.getName() + " isn't empty.");
			}
			removeEntry(directory, entry);
		});
		try {
			restoreShortName(directory, entry.getName());
		} catch (CbmException e) {
			// The file is deleted: only its short name is left as it was
			feedbackStream.append("FAT12: ").append(e.getMessage()).append('\n');
		}
	}

	private boolean isEmptyDirectory(AdfFile entry) throws CbmException {
		for (int pos : getSlots(entry.getTrack())) {
			int first = cbmDisk[pos] & 0xff;
			if (first == 0) {
				return true;
			}
			if (first != DELETED && first != '.' && (cbmDisk[pos + 11] & 0xff) != ATTR_LONG_NAME) {
				return false;
			}
		}
		return true;
	}

	private void removeEntry(AdfFile directory, AdfFile entry) throws CbmException {
		int position = entry.getDirSector() * ENTRY_SIZE;
		var slots = getSlots(directory);
		int index = indexOf(slots, position);
		if (index < 0 || (cbmDisk[position] & 0xff) == 0 || (cbmDisk[position] & 0xff) == DELETED) {
			throw new CbmException("The entry isn't in the directory any more.");
		}
		freeSlots(slots, index);
		freeChain(entry.getTrack());
	}

	/** Free the clusters of a chain, up to where it is damaged: a loop ends at a cluster which is free by then. */
	private void freeChain(int first) {
		int cluster = first;
		while (isValidCluster(cluster) && getFat(cluster) != 0) {
			int next = getFat(cluster);
			setFat(cluster, 0);
			cluster = next;
		}
	}

	/**
	 * A file which replaced another of its name has a short name like GAME~1.EXE, as they were both there when it was
	 * saved. When the other one is gone and its name can be a short one, it gets that in its own entry.
	 */
	private void restoreShortName(AdfFile directory, String name) throws CbmException {
		var open = parent;
		try {
			setParent(directory);
			readDirectory();
			var survivor = findFile(name);
			if (survivor == null) {
				return;
			}
			var exact = getExactShortName(survivor.getName());
			var shortName = exact.length > 0 ? exact : getExactShortName(survivor.getName().toUpperCase(Locale.ROOT));
			if (shortName.length > 0) {
				var owner = findDirectory(directory);
				int position = survivor.getDirSector() * ENTRY_SIZE;
				change(() -> {
					if (!getShortNames(owner).contains(new String(shortName, CHARSET))) {
						var slots = getSlots(owner);
						int index = indexOf(slots, position);
						if (exact.length > 0) {
							freeLongSlots(slots, index);
						} else {
							setLongSlotsChecksum(slots, index, LongName.getChecksum(shortName, 0));
						}
						System.arraycopy(shortName, 0, cbmDisk, position, shortName.length);
					}
				});
			}
		} finally {
			setParent(open);
			readDirectory();
		}
	}

	/** Write an entry again with the name, with what else it has. */
	private void rewriteEntry(AdfFile directory, AdfFile entry, String name) throws CbmException {
		int position = entry.getDirSector() * ENTRY_SIZE;
		var saved = Arrays.copyOfRange(cbmDisk, position, position + ENTRY_SIZE);
		var slots = getSlots(directory);
		int index = indexOf(slots, position);
		if (index < 0) {
			throw new CbmException("The entry isn't in the directory any more.");
		}
		freeSlots(slots, index);
		saved[12] = 0;
		writeEntry(directory, name, saved);
	}

	@Override
	public void renameFile(int cbmFileNumber, String newFileName, FileType newFileType) {
		var file = getCbmFile(cbmFileNumber);
		try {
			if (!(file instanceof AdfFile)) {
				throw new CbmException("Not a file of the disk.");
			}
			var name = toFatName(newFileName);
			if (name.isEmpty()) {
				throw new CbmException("No valid characters in the name.");
			}
			var taken = findFile(name);
			if (taken != null && taken != file) {
				throw new CbmException("There already is a file named " + name + '.');
			}
			var directory = findDirectory(((AdfFile) file).getParent());
			change(() -> rewriteEntry(directory, (AdfFile) file, name));
		} catch (CbmException e) {
			feedbackStream.append("renameFile: ").append(e.getMessage()).append('\n');
		}
	}

	/** Make a directory in the directory which is open. The size and disk ID, of partitions, are not used. */
	@Override
	public CbmFile makedir(String dirName, int size, String diskId) throws CbmException {
		var name = toFatName(dirName);
		if (name.isEmpty()) {
			throw new CbmException("No valid characters in the name.");
		} else if (findFile(name) != null) {
			throw new CbmException("There already is a file named " + name + '.');
		}
		var owner = parent;
		change(() -> {
			int cluster = findFreeClusters(1)[0];
			int start = getClusterSector(cluster) * SECTOR_SIZE;
			Arrays.fill(cbmDisk, start, start + sectorsPerCluster * SECTOR_SIZE, (byte) 0);
			setFat(cluster, END_OF_CHAIN);
			writeDotEntry(start, ".          ", cluster);
			writeDotEntry(start + ENTRY_SIZE, "..         ", owner != null ? owner.getTrack() : 0);
			addEntry(owner, name, ATTR_DIRECTORY, cluster, 0);
		});
		return findFile(name);
	}

	private void writeDotEntry(int pos, String name, int cluster) {
		var entry = new byte[ENTRY_SIZE];
		System.arraycopy(name.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, entry, 0, 11);
		entry[11] = (byte) ATTR_DIRECTORY;
		setDate(entry);
		setCluster(entry, cluster);
		System.arraycopy(entry, 0, cbmDisk, pos, ENTRY_SIZE);
	}

	/** @return the name as the label of a disk can have it: at most 11 characters in upper case */
	private static String toLabel(String name) {
		var label = new StringBuilder();
		for (char c : (name == null ? Utility.EMPTY : name).toUpperCase(Locale.ROOT).toCharArray()) {
			if (label.length() < 11) {
				label.append(c == ' ' || isShortNameChar(c) ? c : '_');
			}
		}
		return label.toString().stripTrailing();
	}

	private static byte[] toPaddedLabel(String label) {
		var bytes = new byte[11];
		Arrays.fill(bytes, (byte) ' ');
		System.arraycopy(label.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, bytes, 0, label.length());
		return bytes;
	}

	/** The label is in the root directory, and also in the boot sector when it has a place for it. The ID is not used. */
	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		var label = toLabel(newDiskName);
		try {
			change(() -> {
				var bytes = toPaddedLabel(label);
				if (cbmDisk[0x26] == 0x29) {
					System.arraycopy(bytes, 0, cbmDisk, 0x2b, bytes.length);
				}
				setVolumeEntry(label, bytes);
			});
		} catch (CbmException e) {
			feedbackStream.append("setDiskName: ").append(e.getMessage()).append('\n');
		}
	}

	private void setVolumeEntry(String label, byte[] bytes) throws CbmException {
		for (int pos : getRootSlots()) {
			int first = cbmDisk[pos] & 0xff;
			if (first == 0) {
				break;
			}
			int attributes = cbmDisk[pos + 11] & 0xff;
			if (first != DELETED && attributes != ATTR_LONG_NAME && (attributes & ATTR_VOLUME) != 0) {
				if (label.isEmpty()) {
					cbmDisk[pos] = (byte) DELETED;
				} else {
					System.arraycopy(bytes, 0, cbmDisk, pos, bytes.length);
				}
				return;
			}
		}
		if (!label.isEmpty()) {
			int pos = findFreeSlots(null, 1)[0];
			var entry = new byte[ENTRY_SIZE];
			System.arraycopy(bytes, 0, entry, 0, bytes.length);
			entry[11] = (byte) ATTR_VOLUME;
			setDate(entry);
			System.arraycopy(entry, 0, cbmDisk, pos, ENTRY_SIZE);
		}
	}

	@Override
	protected void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber) {
		// The order of the entries can't be changed
	}

	/** Make an empty disk of the size of the image type, like the FORMAT command. The ID is not used. */
	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		boolean small = imageFormat == DiskImageType.FAT12_720K;
		cbmDisk = new byte[small ? SIZE_720K : SIZE_1440K];
		writeBootSector(small, toPaddedLabel(toLabel(newDiskName).isEmpty() ? "NO NAME" : toLabel(newDiskName)));
		int perFat = small ? 3 : 9;
		for (int fat = 0; fat < 2; fat++) {
			int pos = (1 + fat * perFat) * SECTOR_SIZE;
			cbmDisk[pos] = (byte) (small ? 0xf9 : 0xf0);
			cbmDisk[pos + 1] = (byte) 0xff;
			cbmDisk[pos + 2] = (byte) 0xff;
		}
		try {
			readLayout();
			var label = toLabel(newDiskName);
			setVolumeEntry(label, toPaddedLabel(label));
		} catch (CbmException e) {
			feedbackStream.append("saveNewImage: ").append(e.getMessage()).append('\n');
			return false;
		}
		rootFiles = null;
		parent = null;
		return saveNew(file);
	}

	private void writeBootSector(boolean small, byte[] label) {
		var boot = cbmDisk;
		boot[0] = (byte) 0xeb;
		boot[1] = 0x3c;
		boot[2] = (byte) 0x90;
		System.arraycopy("DROID64 ".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, boot, 3, 8);
		setWord(11, SECTOR_SIZE);
		boot[13] = (byte) (small ? 2 : 1);
		setWord(14, 1);
		boot[16] = 2;
		setWord(17, small ? 112 : 224);
		setWord(19, cbmDisk.length / SECTOR_SIZE);
		boot[21] = (byte) (small ? 0xf9 : 0xf0);
		setWord(22, small ? 3 : 9);
		setWord(24, small ? 9 : 18);
		setWord(26, 2);
		boot[0x26] = 0x29;
		putInt(boot, 0x27, (int) (System.currentTimeMillis() / 1000));
		System.arraycopy(label, 0, boot, 0x2b, label.length);
		System.arraycopy("FAT12   ".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, boot, 0x36, 8);
		// No system on the disk: ask the BIOS for the next boot device
		boot[0x3e] = (byte) 0xcd;
		boot[0x3f] = 0x18;
		boot[510] = 0x55;
		boot[511] = (byte) 0xaa;
	}

	private void setWord(int pos, int value) {
		cbmDisk[pos] = (byte) value;
		cbmDisk[pos + 1] = (byte) (value >> 8);
	}

	@Override
	public boolean addDirectoryEntry(CbmFile cbmFile, int destTrack, int destSector, boolean isCopyFile, int lengthInBytes) {
		// Entries are written by saveFile and makedir
		return false;
	}
}
