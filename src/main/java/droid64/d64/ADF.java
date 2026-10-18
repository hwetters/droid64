package droid64.d64;

import java.io.File;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import droid64.d64.ValidationError.Error;
import droid64.gui.BAMPanel.BamState;
import droid64.gui.BAMPanel.BamTrack;
import droid64.gui.StringOutputStream;

/**<pre style='font-family:sans-serif;'>
 * Created on 21.12.2025
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2025 Henrik Wetterstrom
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
 */
public class ADF extends DiskImage {
	
	private static final long serialVersionUID = 1L;
	private static final int BLOCK_SIZE = 512;
	private static final int SECTOR_COUNT = 11;
	private static final int TRACK_COUNT = 80;
	private static final int HEAD_COUNT = 2;
	protected static final int ADF_SIZE = SECTOR_COUNT * HEAD_COUNT * TRACK_COUNT * BLOCK_SIZE;

	/** The file name extension of a partition of a hard disk which is copied out, as an image of its own */
	public static final String PARTITION_EXTENSION = "adf";
	/** The longest name of a file, directory or disk */
	public static final int MAX_NAME_LENGTH = AdfWriter.MAX_NAME_LENGTH;
	/** The blocks of a double density floppy, which new images have */
	private static final int DD_BLOCKS = SECTOR_COUNT * HEAD_COUNT * TRACK_COUNT;
	/** The boot blocks at the start of the disk, which the bitmap doesn't cover. */
	private static final int RESERVED_BLOCKS = 2;
	/** The offset in the root block of the pointers to the bitmap blocks. */
	private static final int BITMAP_PAGES_OFFSET = BLOCK_SIZE - 196;
	/** The number of pointers to bitmap blocks in the root block. */
	private static final int BITMAP_PAGES = 25;
	/** The offset in the root block of the first bitmap extension block, for disks larger than 25 bitmap blocks cover. */
	private static final int BITMAP_EXTENSION_OFFSET = BLOCK_SIZE - 96;
	/** The number of pointers to bitmap blocks in a bitmap extension block, before the link to the next. */
	private static final int BITMAP_EXTENSION_PAGES = BLOCK_SIZE / 4 - 1;
	/** The blocks one bitmap block covers: all of it but the checksum. */
	private static final int BITMAP_BITS_PER_BLOCK = (BLOCK_SIZE / 4 - 1) * 32;
	/** Size of directory hash in Amiga file system. */
	private static final int HASH_SIZE = 72;
	
	private int numTracks = TRACK_COUNT;
	private int numSectors = 11 * 2;
	private int rootBlock = 0;
	private int numBlocks = 0;
	/** The blocks of the file system, which can be fewer than those of the image */
	private int partitionBlocks = 0;
	private AdfFile parent = null;
	/**
	 * The whole image of a hard disk with a rigid disk block (RDB), or null for one file system. When a partition is
	 * open, its blocks are in cbmDisk, and written back here before the image is saved or the partition is left.
	 */
	private byte[] rdbImage = null;
	/** The partitions of the hard disk, as entries of the top level */
	private final List<AdfFile> partitionEntries = new ArrayList<>();
	private transient List<Rdb.Partition> rdbPartitions = null;
	/** The partition whose blocks are in cbmDisk, or null */
	private AdfFile openPartition = null;
	/** The bitmap blocks, from the root block and the extension blocks. Found when first needed. */
	private transient List<Integer> bitmapBlocks = null;
	/** The protection bits in a file or directory header block */
	private static final int PROTECTION_OFFSET = BLOCK_SIZE - 192;
	/** The comment of a file or directory, a length and up to 79 characters */
	private static final int COMMENT_OFFSET = BLOCK_SIZE - 184;
	public static final int MAX_COMMENT_LENGTH = 79;
	/** The date of the last change of a file or directory: days, minutes and ticks */
	private static final int DATE_OFFSET = BLOCK_SIZE - 92;
	// With long names, DOS6 and DOS7: the field of the name and comment, the comment block and the date
	private static final int LONG_FIELD_SIZE = 112;
	private static final int LONG_COMMENT_BLOCK_OFFSET = BLOCK_SIZE - 72;
	private static final int LONG_DATE_OFFSET = BLOCK_SIZE - 60;
	private static final int COMMENT_BLOCK_TYPE = 64;
	/** The partitions of a new hard disk, see {@link #setNewPartitions(String)} */
	private String newPartitions = null;
	/** The partitions of a new hard disk, see {@link #setNewPartitions(List)} */
	private transient List<HardDiskPartition> newPartitionList = null;
	
	/**
	 * Constructor
	 * @param imageFormat the format type
	 * @param consoleStream the console to print messages to
	 */
	public ADF(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
	}

	/**
	 * Constructor
	 * @param imageData the bytes of a disk image
	 * @param consoleStream the console to print messages to
	 */
	public ADF(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		setGeometry();
		bam = new CbmBam(0, 1);
	}
	
	/**
	 * Constructor
	 * @param imageData the bytes of a disk image
	 * @param consoleStream the console to print messages to
	 */
	public ADF(byte[] imageData, StringOutputStream consoleStream) {
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		setGeometry();
		bam = new CbmBam(0, 1);
	}

	/**
	 * Work out the size of the image: the root block in the middle, and tracks of 22 blocks for floppies. Larger
	 * images are shown as tracks of 64 blocks.
	 */
	private void setGeometry() {
		bitmapBlocks = null;
		if (rdbImage == null) {
			readRdb();
		}
		checkImageFormat();
		numBlocks = cbmDisk.length / BLOCK_SIZE;
		rootBlock = AdfWriter.findRootBlock(cbmDisk);
		partitionBlocks = AdfWriter.getPartitionBlocks(cbmDisk, rootBlock);
		if (numBlocks > TRACK_COUNT * SECTOR_COUNT * HEAD_COUNT) {
			numTracks = numBlocks / 64;
			numSectors = numBlocks / numTracks;
		} else {
			numTracks = numBlocks / (SECTOR_COUNT * HEAD_COUNT);
			numSectors = SECTOR_COUNT * HEAD_COUNT;
		}
	}

	/** When the image is a hard disk with a rigid disk block, keep it, and make an entry for each partition. */
	private void readRdb() {
		var partitions = Rdb.read(cbmDisk);
		if (partitions.isEmpty()) {
			return;
		}
		rdbImage = cbmDisk;
		rdbPartitions = partitions;
		partitionEntries.clear();
		for (int i = 0; i < partitions.size(); i++) {
			var partition = partitions.get(i);
			var entry = new AdfFile();
			entry.setName(partition.name);
			entry.setFileSystem(partition.getDosTypeName());
			entry.setPath(Utility.EMPTY);
			entry.setEntryType(EntryType.PARTITION);
			entry.setFileType(FileType.DIR);
			entry.setDirSector(i);
			entry.setSizeInBlocks((int) Math.min(partition.blocks, Integer.MAX_VALUE));
			entry.setSizeInBytes((int) Math.min(partition.blocks * BLOCK_SIZE, Integer.MAX_VALUE));
			partitionEntries.add(entry);
		}
	}

	/**
	 * The format is the content: a hard disk with a rigid disk block (RDSK), also when it was opened as an ADF image,
	 * and an ADF image, also when it was opened as a hard disk. ADF images are never CP/M or GEOS disks.
	 */
	@Override
	public DiskImageType checkImageFormat() {
		imageFormat = rdbImage != null ? DiskImageType.RDSK : DiskImageType.ADF;
		return imageFormat;
	}

	/**
	 * @param number the row of a partition in the list of partitions
	 * @return the blocks of the partition, which are an image of its own
	 * @throws CbmException when there is no such partition, or no room in the heap for it
	 */
	private byte[] getPartitionData(int number) throws CbmException {
		if (number < 0 || number >= partitionEntries.size()) {
			throw new CbmException("No partition " + number + '.');
		}
		var partition = rdbPartitions.get(number);
		long from = partition.startBlock * BLOCK_SIZE;
		long to = Math.min(rdbImage.length, from + partition.blocks * BLOCK_SIZE);
		Utility.checkHeapFor(to - from, partition.name);
		return Arrays.copyOfRange(rdbImage, (int) from, (int) to);
	}

	/** A partition of a hard disk is an image of its own, like DH0.adf. */
	@Override
	public String getExportFormat(CbmFile cf) {
		return cf instanceof AdfFile && ((AdfFile) cf).getEntryType() == EntryType.PARTITION ? PARTITION_EXTENSION : super.getExportFormat(cf);
	}

	@Override
	public ExportFile getExportFile(int number) throws CbmException {
		if (isPartitionList()) {
			return new ExportFile(PARTITION_EXTENSION, getPartitionData(number));
		}
		return super.getExportFile(number);
	}

	/** @return true for a hard disk with a rigid disk block, when the list of its partitions is shown */
	@Override
	public boolean isPartitionList() {
		return rdbImage != null && openPartition == null;
	}

	/**
	 * Open a partition of the hard disk: its blocks are put in cbmDisk, where it is read and written like a disk of
	 * its own.
	 * @throws CbmException when its file system isn't supported
	 */
	private void openPartition(AdfFile entry) throws CbmException {
		var partition = rdbPartitions.get(entry.getDirSector());
		var reason = partition.getNotSupportedReason(rdbImage.length);
		if (reason != null) {
			throw new CbmException(reason);
		}
		int from = (int) (partition.startBlock * BLOCK_SIZE);
		cbmDisk = Arrays.copyOfRange(rdbImage, from, from + (int) (partition.blocks * BLOCK_SIZE));
		openPartition = entry;
		setGeometry();
		readBAM();
	}

	/** Leave the open partition: its blocks are written back to the image of the hard disk. */
	private void closePartition() {
		syncPartition();
		cbmDisk = rdbImage;
		openPartition = null;
		setGeometry();
	}

	/** Write the blocks of the open partition back to the image of the hard disk. */
	private void syncPartition() {
		if (openPartition != null) {
			var partition = rdbPartitions.get(openPartition.getDirSector());
			System.arraycopy(cbmDisk, 0, rdbImage, (int) (partition.startBlock * BLOCK_SIZE), cbmDisk.length);
		}
	}

	/** @return the entry of the partition which an entry is in, or null when the image has no RDB */
	private AdfFile getPartitionEntry(AdfFile entry) {
		for (var e = entry; e != null; e = e.getParent()) {
			if (e.getEntryType() == EntryType.PARTITION && e.getDirSector() < partitionEntries.size()) {
				// The entry of this image, also for an entry read by another one of the same image
				return partitionEntries.get(e.getDirSector());
			}
		}
		return null;
	}

	/** The whole hard disk is written, with the partition which is open. */
	@Override
	public boolean saveAs(File file) {
		if (rdbImage == null || openPartition == null) {
			return super.saveAs(file);
		}
		syncPartition();
		var partition = cbmDisk;
		cbmDisk = rdbImage;
		try {
			return super.saveAs(file);
		} finally {
			cbmDisk = partition;
		}
	}

	@Override
	public byte[] getImageData() {
		syncPartition();
		return rdbImage != null ? rdbImage : cbmDisk;
	}

	/** A partition of a hard disk is written as an image of its own, like a hard file for an emulator. */
	@Override
	public DiskImage savePartitionAsImage(File file) throws CbmException {
		if (openPartition == null) {
			return super.savePartitionAsImage(file);
		}
		try {
			java.nio.file.Files.write(file.toPath(), cbmDisk);
		} catch (java.io.IOException e) {
			throw new CbmException("Failed to write " + file + ": " + e.getMessage(), e);
		}
		return getDiskImage(DiskImageType.ADF, file, feedbackStream);
	}

	@Override
	public int getFirstSector() {
		return 0;
	}

	@Override
	public int getBlockSize() {
		return BLOCK_SIZE;
	}

	@Override
	public int getFirstTrack() {
		return 1;
	}
	
	@Override
	public int getMaxSectors(int trackNumber) {
		return numSectors;
	}

	@Override
	public int getTrackCount() {
		return numTracks;
	}

	@Override
	public int getMaxSectorCount() {
		return numSectors;
	}

	@Override
	public int getBlocksFree() {
		if (isPartitionList()) {
			return 0;
		}
		int free = 0;
		for (int block = RESERVED_BLOCKS; block < partitionBlocks; block++) {
			if (isBlockFree(block)) {
				free++;
			}
		}
		return free;
	}

	/**
	 * Look up a block in the bitmap of the file system. The root block points to the bitmap blocks.
	 * After a checksum, each has one bit for each block after the boot blocks, set when the block is free.
	 * @param block the block number
	 * @return true when the bitmap marks the block as free. False for the boot blocks, and when the bitmap is missing.
	 */
	private boolean isBlockFree(int block) {
		if (block < RESERVED_BLOCKS || block >= partitionBlocks) {
			return false;
		}
		int index = block - RESERVED_BLOCKS;
		int page = index / BITMAP_BITS_PER_BLOCK;
		var pages = getBitmapBlocks();
		if (page >= pages.size()) {
			return false;
		}
		try {
			int bitmapBlock = pages.get(page);
			if (bitmapBlock <= 0 || bitmapBlock >= numBlocks) {
				return false;
			}
			int bit = index % BITMAP_BITS_PER_BLOCK;
			int word = getInt32(cbmDisk, bitmapBlock, 4 + 4 * (bit / 32));
			return (word & (1 << (bit % 32))) != 0;
		} catch (CbmException e) {
			return false;
		}
	}

	/**
	 * The root block points to the first 25 bitmap blocks. Larger disks have a chain of extension blocks, each with
	 * pointers to more bitmap blocks and, last, a pointer to the next extension block.
	 * @return the bitmap blocks, in the order of the blocks they cover
	 */
	private List<Integer> getBitmapBlocks() {
		if (bitmapBlocks != null) {
			return bitmapBlocks;
		}
		var pages = new ArrayList<Integer>();
		try {
			for (int i = 0; i < BITMAP_PAGES; i++) {
				pages.add(getInt32(cbmDisk, rootBlock, BITMAP_PAGES_OFFSET + 4 * i));
			}
			var seen = new HashSet<Integer>();
			for (int ext = getInt32(cbmDisk, rootBlock, BITMAP_EXTENSION_OFFSET); ext > 0 && ext < numBlocks && seen.add(ext);
					ext = getInt32(cbmDisk, ext, BLOCK_SIZE - 4)) {
				for (int i = 0; i < BITMAP_EXTENSION_PAGES; i++) {
					pages.add(getInt32(cbmDisk, ext, 4 * i));
				}
			}
		} catch (CbmException e) {
			feedbackStream.append("Bitmap: ").append(e.getMessage()).append('\n');
		}
		bitmapBlocks = pages;
		return pages;
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		readImage(file, DiskImageType.ADF);
		bam = new CbmBam(TRACK_COUNT, HEAD_COUNT * TRACK_COUNT);
		setGeometry();
		return this;
	}

	@Override
	public void readBAM() {
		if (isPartitionList()) {
			bam.setDiskName("Hard disk");
			bam.setDiskId("RDSK");
			return;
		}
		rootBlock = AdfWriter.findRootBlock(cbmDisk);
		partitionBlocks = AdfWriter.getPartitionBlocks(cbmDisk, rootBlock);
		bam.setDiskName(getRootDiskName());
		bam.setDiskId(getDosType());
		checkImageFormat();
	}

	/**
	 * @return the name of the disk in its root block, or NDOS for a disk without a file system, like most WHDLoad
	 * game disks, which have their own loaders: the middle of such a disk is data, not a name
	 */
	private String getRootDiskName() {
		if (getDosType().isEmpty() && !AdfWriter.isRootBlock(cbmDisk, rootBlock)) {
			return "NDOS";
		}
		return Utility.getString(cbmDisk, (rootBlock + 1) * BLOCK_SIZE - 79, Math.min(cbmDisk[(rootBlock + 1) * BLOCK_SIZE - 80] & 0xff, 30));
	}

	/**
	 * The file system type from the boot block, as AmigaDOS names it: DOS0 (OFS) to DOS7, where 1 is FFS,
	 * 2-3 add international mode and 4-5 directory cache.
	 * @return the type, or empty when the image has no AmigaDOS boot block
	 */
	private String getDosType() {
		if (cbmDisk.length < 4 || cbmDisk[0] != 'D' || cbmDisk[1] != 'O' || cbmDisk[2] != 'S' || (cbmDisk[3] & 0xff) > 7) {
			return Utility.EMPTY;
		}
		return "DOS" + cbmDisk[3];
	}

	@Override
	public void readDirectory() {
		if (isPartitionList()) {
			cbmFile.clear();
			cbmFile.addAll(partitionEntries);
			filesUsedCount = cbmFile.size();
			return;
		}
		try {
			bam.setDiskName(getRootDiskName());

			feedbackStream.append("readDirectory: rootBlock:").append(rootBlock).append("\n");
			// The root is in no hash chain: the word where other header blocks link the chain is the file system type
			// on newer disks
			// On a hard disk, the root is in its partition, and the paths start with the name of the partition
			var root = readEntry(openPartition, rootBlock, openPartition != null ? "/" + openPartition.getName() : "", "");
			var files = root != null ? List.of(root) : List.<AdfFile>of();
			if (parent != null && parent.getEntryType() != EntryType.PARTITION) {
				// The open directory as it was read now, which has the files after a change
				parent = root != null ? findEntry(root, parent.getDirSector()) : null;
			}
			if (parent != null && parent.getEntryType() != EntryType.PARTITION) {
				files = parent.getChildList();
			}
			
			cbmFile.clear();		
			files.stream().sorted(AdfFile::compareTo).forEach(f -> {
				if (f.getEntryType() == EntryType.ROOT) {
					f.getChildList().stream().sorted(AdfFile::compareTo).forEach(cbmFile::add);
				} else {
					cbmFile.add(f);
				}
			});
			filesUsedCount = cbmFile.size();
		} catch (CbmException ex) {
			feedbackStream.append('\n').append(ex.getMessage()).append('\n');
		}
	}
	
	/** @return the entry with the header block in the tree, or null when there is none */
	private static AdfFile findEntry(AdfFile entry, int block) {
		if (entry.getDirSector() == block && entry.getEntryType() != EntryType.ROOT) {
			return entry;
		}
		for (var child : entry.getChildList()) {
			var found = findEntry(child, block);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Read directory
	 * @param parent the parent file
	 * @param block the directory block
	 * @param path the path
	 * @param deviceName the device name
	 * @return list of AdfFile
	 * @throws CbmException
	 */
	private List<AdfFile> readDirectory(AdfFile parent, int block, String path, String deviceName) throws CbmException {
		var entryList = new ArrayList<AdfFile>();
		// The blocks with the same hash are chained
		for (int hashBlock = block; hashBlock != 0; hashBlock = getInt32(cbmDisk, hashBlock, BLOCK_SIZE - 16)) {
			if (hashBlock < 0 || hashBlock >= numBlocks) {
				throw new CbmException("Directory entry in block " + hashBlock + ", outside the disk.");
			}
			var entry = readEntry(parent, hashBlock, path, deviceName);
			if (entry != null) {
				entryList.add(entry);
			}
		}
		return entryList;
	}

	/**
	 * Read the entry of a header block: the root, a directory or a file. Other blocks are only reported.
	 * @return the entry, or null when the block is not a header block
	 */
	private AdfFile readEntry(AdfFile parent, int hashBlock, String path, String deviceName) throws CbmException {
		int blockType = getInt32(cbmDisk, hashBlock, 0);
		int blockSubType = getInt32(cbmDisk, hashBlock, BLOCK_SIZE - 4);
		if (blockType == 2) {
			switch (blockSubType) {
			case 1:
				return readRootEntry(parent, hashBlock, path, deviceName);
			case 2:
				return readDirectoryEntry(parent, hashBlock, path, deviceName);
			case -3:
				return readFileEntry(parent, hashBlock, path);
			default:
				feedbackStream.append("readDirectory: Unknown blockSubType=0x" + Integer.toHexString(blockSubType) + " block=" + hashBlock);
				return null;
			}
		} else if (blockType == 16 && blockSubType == -3) {
			feedbackStream.append("File list block:").append(hashBlock);
		} else if (blockType == 8) {
			feedbackStream.append("Datablock:").append(hashBlock);
		} else {
			feedbackStream.append("readDirectory: Block " + hashBlock+" has unknown block type/sub type: " + Integer.toHexString(blockType) + '/' + Integer.toHexString(blockSubType) + '\n');
		}
		return null;
	}

	private AdfFile readRootEntry(AdfFile parent, int hashBlock, String path, String deviceName) throws CbmException {
		var entry = new AdfFile();
		entry.setParent(parent);
		entry.setName(path);
		entry.setEntryType(EntryType.ROOT);
		entry.setDirSector(hashBlock);
		entry.setFileType(FileType.ROOT);
		addChildren(entry, hashBlock, path, deviceName);
		return entry;
	}

	private AdfFile readDirectoryEntry(AdfFile parent, int hashBlock, String path, String deviceName) throws CbmException {
		var name = getEntryName(hashBlock);
		var entry = new AdfFile();
		entry.setParent(parent);
		entry.setPath(path);
		entry.setName(name);
		entry.setEntryType(EntryType.DIRECTORY);
		entry.setFileType(FileType.DIR);
		entry.setDirSector(hashBlock);
		readAttributes(entry, hashBlock);
		addChildren(entry, hashBlock, path + '/' + name, deviceName);
		return entry;
	}

	private AdfFile readFileEntry(AdfFile parent, int hashBlock, String path) throws CbmException {
		int size = getInt32(cbmDisk, hashBlock, BLOCK_SIZE - 188);
		var entry = new AdfFile();
		entry.setParent(parent);
		entry.setPath(path);
		entry.setName(getEntryName(hashBlock));
		entry.setEntryType(EntryType.FILE);
		entry.setSizeInBytes(size);
		// An OFS data block has a header of 24 bytes
		int dataSize = isFastFileSystem() ? BLOCK_SIZE : BLOCK_SIZE - 24;
		entry.setSizeInBlocks((size + dataSize - 1) / dataSize);
		entry.setFileType(FileType.FILE);
		entry.setDirSector(hashBlock);
		readAttributes(entry, hashBlock);
		return entry;
	}

	/** Read the protection bits, the date of the last change and the comment of a file or directory header block. */
	private void readAttributes(AdfFile entry, int hashBlock) throws CbmException {
		entry.setProtection(getInt32(cbmDisk, hashBlock, PROTECTION_OFFSET));
		boolean longNames = AdfWriter.isLongNames(cbmDisk[3]);
		// With long names, the date is after the field of the name and comment
		int date = longNames ? LONG_DATE_OFFSET : DATE_OFFSET;
		entry.setDate(new int[] { getInt32(cbmDisk, hashBlock, date), getInt32(cbmDisk, hashBlock, date + 4),
				getInt32(cbmDisk, hashBlock, date + 8) });
		int pos = hashBlock * BLOCK_SIZE + COMMENT_OFFSET;
		if (longNames) {
			entry.setComment(readLongComment(hashBlock));
			return;
		}
		int length = Math.min(cbmDisk[pos] & 0xff, MAX_COMMENT_LENGTH);
		entry.setComment(new String(cbmDisk, pos + 1, length, StandardCharsets.ISO_8859_1));
	}

	/** @return the comment after the long name of a header block, or in its comment block when it didn't fit */
	private String readLongComment(int hashBlock) throws CbmException {
		int pos = hashBlock * BLOCK_SIZE + COMMENT_OFFSET;
		int nameLength = Math.min(cbmDisk[pos] & 0xff, LONG_FIELD_SIZE - 2);
		int length = cbmDisk[pos + 1 + nameLength] & 0xff;
		if (length > 0) {
			return new String(cbmDisk, pos + 2 + nameLength, Math.min(length, LONG_FIELD_SIZE - 2 - nameLength), StandardCharsets.ISO_8859_1);
		}
		int commentBlock = getInt32(cbmDisk, hashBlock, LONG_COMMENT_BLOCK_OFFSET);
		if (commentBlock > 1 && commentBlock < numBlocks && getInt32(cbmDisk, commentBlock, 0) == COMMENT_BLOCK_TYPE) {
			int cpos = commentBlock * BLOCK_SIZE + 24;
			return new String(cbmDisk, cpos + 1, Math.min(cbmDisk[cpos] & 0xff, MAX_COMMENT_LENGTH), StandardCharsets.ISO_8859_1);
		}
		return Utility.EMPTY;
	}

	/**
	 * Add the entries in the hash table of the root or a directory.
	 * @param childPath the path of the entries
	 */
	private void addChildren(AdfFile entry, int hashBlock, String childPath, String deviceName) throws CbmException {
		for (int i = 0; i < HASH_SIZE; i++) {
			int nextBlock = getInt32(cbmDisk, hashBlock, 24 + i * 4);
			if (nextBlock != 0) {
				readDirectory(entry, nextBlock, childPath, deviceName).forEach(entry::addChild);
			}
		}
	}

	/** @return the name in a header block: of up to 107 characters on a disk with long names, else of up to 30 */
	private String getEntryName(int hashBlock) {
		if (AdfWriter.isLongNames(cbmDisk[3])) {
			int pos = hashBlock * BLOCK_SIZE + COMMENT_OFFSET;
			return new String(cbmDisk, pos + 1, Math.min(cbmDisk[pos] & 0xff, LONG_FIELD_SIZE - 2), StandardCharsets.ISO_8859_1);
		}
		return Utility.getString(cbmDisk, (hashBlock + 1) * BLOCK_SIZE - 79, cbmDisk[(hashBlock + 1) * BLOCK_SIZE - 80]);
	}
	
	@Override
	protected TrackSector saveFileData(byte[] saveData) {
		// Files are saved by AdfWriter, in saveFile
		return null;
	}

	/** Changes the file system, which is as it was when the change fails. */
	@FunctionalInterface
	private interface Change {
		void apply(AdfWriter writer) throws CbmException;
	}

	/**
	 * Change the file system. When it fails, the image is as it was.
	 * @throws CbmException when the disk can't be written, or the change failed
	 */
	private void change(Change change) throws CbmException {
		var before = cbmDisk.clone();
		try {
			change.apply(new AdfWriter(cbmDisk));
		} catch (CbmException | RuntimeException e) {
			System.arraycopy(before, 0, cbmDisk, 0, before.length);
			throw e;
		}
		markDirectoryChanged();
	}

	/** @return the header block of the directory which is open: the root, or a directory in it */
	private int getCurrentDirectoryBlock() {
		return parent != null && parent.getEntryType() == EntryType.DIRECTORY ? parent.getDirSector() : rootBlock;
	}

	/**
	 * @return why files can't be written on this disk, like a directory cache or a bitmap which isn't valid, or
	 * null when they can
	 */
	public String getNotWritableReason() {
		if (isPartitionList()) {
			return "Open a partition of the hard disk to write files in it.";
		}
		return AdfWriter.getNotWritableReason(cbmDisk);
	}

	/** The list of partitions of a hard disk has no bitmap of its own. */
	@Override
	public boolean hasBam() {
		return !isPartitionList() && super.hasBam();
	}

	@Override
	public boolean isFileWritable() {
		return getNotWritableReason() == null;
	}

	/**
	 * @param name a file name
	 * @return the name as the Amiga can have it, without : and / and at most 30 characters
	 */
	public static String getAmigaName(String name) {
		return AdfWriter.getAmigaName(name);
	}

	/** The name of a file from another disk or the file system as the Amiga can have it, with its case. */
	@Override
	public String getNameInImage(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		var name = !(cbmFile instanceof AdfFile) && cbmFile.getFsFile() != null ? cbmFile.getFsFile().getName() : cbmFile.getName();
		return toAmigaName(name);
	}

	/** @return the longest name of a file or directory on this disk: 107 characters with long names, and else 30 */
	public int getMaxNameLength() {
		return cbmDisk != null && cbmDisk.length > 3 ? AdfWriter.getMaxNameLength(cbmDisk[3]) : MAX_NAME_LENGTH;
	}

	/**
	 * @param name a file name
	 * @return the name as a file or directory of this disk can have it, see {@link #getAmigaName(String)}, which is
	 * longer on a disk with long names
	 */
	public String toAmigaName(String name) {
		return AdfWriter.getAmigaName(name, getMaxNameLength());
	}

	/** Names on the Amiga are the same when only their case differs. */
	@Override
	public CbmFile findFile(String name) {
		boolean international = AdfWriter.isInternational(cbmDisk[3]);
		// The entries of the directory which is open, which have no deleted state like Commodore DOS files
		return cbmFile.stream().filter(f -> f != null && f.getName() != null && AdfWriter.isSameName(f.getName(), name, international))
				.findFirst().orElse(null);
	}

	/** Save a file in the directory which is open. */
	@Override
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData, int overrideByteSize) {
		var name = getNameInImage(cbmFile, isCopyFile, saveData);
		var data = saveData.length == overrideByteSize ? saveData : Arrays.copyOf(saveData, overrideByteSize);
		try {
			change(writer -> {
				int header = writer.addFile(getCurrentDirectoryBlock(), name, data);
				// A copy of an Amiga file keeps its protection bits, date and comment
				if (isCopyFile && cbmFile instanceof AdfFile && ((AdfFile) cbmFile).hasAttributes()) {
					var source = (AdfFile) cbmFile;
					writer.setAttributes(header, source.getProtection(), source.getDate(), source.getComment());
				}
			});
			feedbackStream.append("saveFile: '").append(name).append("' (").append(data.length).append(" bytes)\n");
			return true;
		} catch (CbmException e) {
			feedbackStream.append("saveFile: ").append(e.getMessage()).append('\n');
			return false;
		}
	}

	@Override
	public void renameFile(int cbmFileNumber, String newFileName, FileType newFileType) {
		var file = getCbmFile(cbmFileNumber);
		try {
			if (!(file instanceof AdfFile)) {
				throw new CbmException("Not a file of the disk.");
			}
			// Amiga files have no file type
			change(writer -> writer.rename(file.getDirSector(), newFileName));
		} catch (CbmException e) {
			feedbackStream.append("renameFile: ").append(e.getMessage()).append('\n');
		}
	}

	/**
	 * Give a file or directory the protection bits, date and comment of another Amiga file or directory, like a
	 * directory which was copied.
	 * @param target the file or directory of this disk
	 * @param source the one it is a copy of
	 * @throws CbmException when the disk can't be written, or they aren't files or directories of Amiga disks
	 */
	public void setAttributes(CbmFile target, AdfFile source) throws CbmException {
		if (!(target instanceof AdfFile) || ((AdfFile) target).getProtection() < 0 || !source.hasAttributes()) {
			throw new CbmException("Not a file or directory of an Amiga disk.");
		}
		change(writer -> writer.setAttributes(target.getDirSector(), source.getProtection(), source.getDate(), source.getComment()));
	}

	/**
	 * Set the comment of a file or directory of the open directory, see {@link AdfFile#getComment()}.
	 * @param file the file or directory
	 * @param comment the comment, of up to 79 Latin-1 characters, or empty for none
	 * @throws CbmException when the disk can't be written, or it is no file or directory of the disk
	 */
	public void setComment(CbmFile file, String comment) throws CbmException {
		if (!(file instanceof AdfFile) || ((AdfFile) file).getProtection() < 0) {
			throw new CbmException("Not a file or directory of the disk.");
		}
		change(writer -> writer.setComment(file.getDirSector(), getAmigaComment(comment)));
	}

	/** @return a comment as the Amiga can have it: Latin-1 characters without control characters, at most 79 */
	public static String getAmigaComment(String comment) {
		var out = new StringBuilder();
		for (char c : (comment == null ? Utility.EMPTY : comment).toCharArray()) {
			if (c >= 0x20 && c != 0x7f && c <= 0xff && !(c >= 0x80 && c < 0xa0) && out.length() < MAX_COMMENT_LENGTH) {
				out.append(c);
			}
		}
		return out.toString();
	}

	/**
	 * Set the protection bits of a file or directory of the open directory, see {@link AdfFile#getProtection()}.
	 * @param file the file or directory
	 * @param protection the bits
	 * @throws CbmException when the disk can't be written, or it is no file or directory of the disk
	 */
	public void setProtection(CbmFile file, int protection) throws CbmException {
		if (!(file instanceof AdfFile) || ((AdfFile) file).getProtection() < 0) {
			throw new CbmException("Not a file or directory of the disk.");
		}
		change(writer -> writer.setProtection(file.getDirSector(), protection));
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		// The DOS type in the disk ID can't be changed
		try {
			change(writer -> writer.setVolumeName(getAmigaName(newDiskName)));
		} catch (CbmException e) {
			feedbackStream.append("setDiskName: ").append(e.getMessage()).append('\n');
		}
	}

	@Override
	protected void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber) {
		// Entries are written by AdfWriter
	}

	/**
	 * @param partitions the partitions of a new hard disk, like <code>DH0:100:FFS:System, DH1:400</code>: the drive
	 * name and size in MB of each, optionally with its file system and volume name. Empty or null for one partition
	 * of 100 MB.
	 */
	public void setNewPartitions(String partitions) {
		newPartitions = partitions;
		newPartitionList = null;
	}

	/**
	 * @param partitions the partitions of a new hard disk, see {@link HardDiskPartition}, or null for one partition
	 * of 100 MB
	 */
	public void setNewPartitions(List<HardDiskPartition> partitions) {
		newPartitionList = partitions == null ? null : new ArrayList<>(partitions);
		newPartitions = null;
	}

	/**
	 * @param partitions the partitions of a new hard disk, see {@link #setNewPartitions(String)}
	 * @return why they can't be made, or null when they can
	 */
	public static String checkNewPartitions(String partitions) {
		try {
			HardDiskPartition.parse(partitions, 1, Utility.EMPTY);
			return null;
		} catch (CbmException e) {
			return e.getMessage();
		}
	}

	/**
	 * Make an empty double density disk (880 kB), like the Format command, or for an RDSK image, a hard disk with the
	 * partitions of {@link #setNewPartitions(String)}, each formatted.
	 * @param newDiskName the name of the disk, or of the first partition of a hard disk
	 * @param newDiskID the file system: DOS0 (or empty) for OFS, DOS1 or FFS for FFS, DOS2 or DOS3 for them in
	 * international mode, and DOS4 or DOS5 for them with a directory cache. Hard disks have FFS when it is none of
	 * them.
	 */
	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		try {
			var name = getAmigaName(newDiskName);
			if (imageFormat == DiskImageType.RDSK) {
				var id = newDiskID == null ? Utility.EMPTY : newDiskID.trim().toUpperCase();
				int dosType = id.matches(FILE_SYSTEM_ID) ? getDosType(id) : 1;
				cbmDisk = Rdb.create(newPartitionList != null ? newPartitionList : HardDiskPartition.parse(newPartitions, dosType, name));
				rdbImage = null;
			} else {
				cbmDisk = AdfWriter.format(DD_BLOCKS, getDosType(newDiskID), name.isEmpty() ? "Empty" : name);
			}
		} catch (CbmException e) {
			feedbackStream.append("saveNewImage: ").append(e.getMessage()).append('\n');
			return false;
		}
		setGeometry();
		return saveNew(file);
	}

	/** A disk ID which is a file system which can be written: OFS, FFS, or DOS0 to DOS7 or just its number */
	static final String FILE_SYSTEM_ID = "OFS|FFS|(DOS)?[0-" + AdfWriter.MAX_WRITABLE_DOS_TYPE + "]";

	/** @return the file system type of a disk ID like DOS1, 1 or FFS, which is 0 (OFS) when it isn't one */
	static int getDosType(String diskId) {
		var id = diskId == null ? Utility.EMPTY : diskId.trim().toUpperCase();
		if ("FFS".equals(id)) {
			return 1;
		}
		var digits = id.startsWith("DOS") ? id.substring(3) : id;
		return digits.length() == 1 && digits.charAt(0) >= '0' && digits.charAt(0) <= '0' + AdfWriter.MAX_WRITABLE_DOS_TYPE ? digits.charAt(0) - '0' : 0;
	}

	@Override
	public boolean addDirectoryEntry(CbmFile cbmFile, int destTrack, int destSector, boolean isCopyFile,
			int lengthInBytes) {
		// Entries are written by AdfWriter
		return false;
	}

	@Override
	public boolean supportsDirectories() {
		return isFileWritable();
	}

	/** Make a directory in the directory which is open. The size and disk ID, of partitions, are not used. */
	@Override
	public CbmFile makedir(String dirName, int size, String diskId) throws CbmException {
		var name = toAmigaName(dirName);
		change(writer -> writer.makeDirectory(getCurrentDirectoryBlock(), name));
		readDirectory();
		return findFile(name);
	}

	/** The bitmap of the file system, with a row for each track, like getSectorOffset numbers the blocks. */
	@Override
	public BamTrack[] getBamTable() {
		var bamEntry = new BamTrack[numTracks];
		for (int row = 0; row < numTracks; row++) {
			int track = row + getFirstTrack();
			bamEntry[row] = new BamTrack(track, numSectors + 1);
			for (int sector = 0; sector < numSectors; sector++) {
				bamEntry[row].bam[sector + 1] = isSectorFree(track, sector) ? BamState.FREE : BamState.USED;
			}
		}
		return bamEntry;
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return ((track-1) * numSectors + sector ) * BLOCK_SIZE ;
	}

	/** Delete a file, or an empty directory. */
	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		if (!(cbmFile instanceof AdfFile)) {
			throw new CbmException("Not a file of the disk: " + cbmFile.getName());
		}
		change(writer -> writer.delete(cbmFile.getDirSector()));
	}

	@Override
	public Integer validate(List<Error> repairList) {
		feedbackStream.append("validate: not supported for ADF images.\n");
		return 0;
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		// The blocks are numbered like in getSectorOffset
		return isBlockFree((track - 1) * numSectors + sector);
	}

	@Override
	public void markSectorFree(int track, int sector) {
		// ADF images are read-only
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		// ADF images are read-only
	}

	@Override
	public TrackSector getSector(int offset) {
		// Like getSectorOffset, the first track is 1
		return new TrackSector((offset / BLOCK_SIZE) / numSectors + getFirstTrack(), (offset / BLOCK_SIZE) % numSectors);
	}
	
	@Override
	public byte[] getFileData(int number) throws CbmException {
		if (isPartitionList()) {
			return getPartitionData(number);
		}
		int extBlock = this.cbmFile.get(number).getDirSector();
		int size = this.cbmFile.get(number).getSizeInBytes();

		int remaining = size;
		byte[] fileData;
		try {
			fileData = new byte[size];
		} catch (OutOfMemoryError e) {
			throw new CbmException("Failed to allocate " + size + " bytes of memory.");
		}
		int block = extBlock;
		do {
			for (int i=0; i<(BLOCK_SIZE / 4 - 56); i++) {
				int dataBlock = getInt32(cbmDisk, block, BLOCK_SIZE - 204 - i * 4);
				if (dataBlock != 0) {
					remaining = getBlockData(fileData, size - remaining, dataBlock, remaining);
				}
			}
			block = getInt32(cbmDisk, block, BLOCK_SIZE -8);
		} while (block != 0);
		return fileData;
	}

	/**
	 * Get data for one block
	 * @param out the byte array to put data into
	 * @param outOffset the offset to start write bytes to
	 * @param block the block number
	 * @param remaining the remaining number of bytes to read for a file.
	 * @return remaining bytes
	 * @throws CbmException
	 */
	private int getBlockData(byte[] out, int outOffset, int block, int remaining) throws CbmException {
		int addr;
		int count;

		if (block >= numBlocks || block < 0 ) {
			throw new CbmException("Invalid block "+block+" > "+numBlocks);
		}

		if (!isFastFileSystem()) {
			// OFS
			addr = BLOCK_SIZE * block + 24;
			count = getInt32(cbmDisk, block, 12);
			if (count > BLOCK_SIZE - 24) {
				throw new CbmException("Data block " + block + " has invalid length " + count + ".");
			}
		} else {
			// FFS
			addr = BLOCK_SIZE * block;
			count = BLOCK_SIZE;
		}
		int i = 0;
		while (count-- != 0 && remaining > 0) {
			out[outOffset + i++] = cbmDisk[addr++];
			remaining--;
		}
		return remaining;
	}
	
	/** @return true for the fast file system, FFS, which has no header in data blocks */
	private boolean isFastFileSystem() {
		return (cbmDisk[3] & 1) != 0;
	}

	@Override
	public void setParent(CbmFile parent) {
		// The root entry is the top level of its file system, which is represented by no parent, or by the
		// partition on a hard disk
		var entry = parent instanceof AdfFile ? (AdfFile) parent : null;
		if (entry != null && entry.getEntryType() == EntryType.ROOT) {
			entry = entry.getParent();
		}
		this.parent = entry != null && entry.getEntryType() == EntryType.PARTITION ? getPartitionEntry(entry) : entry;
	}

	@Override
	public CbmFile getParent() {
		return parent;
	}

	@Override
	public boolean isPartitionOpen() {
		return parent != null;
	}

	@Override
	public CbmFile getCurrentPartition() {
		// The open partition is the parent of the files shown
		return getParent();
	}

	/**
	 * Open a directory. Uses the already parsed directory tree, so the image is not read again.
	 * @param partition the directory to open, or null for the top level directory.
	 */
	@Override
	public void setCurrentPartition(CbmFile partition) {
		setParent(partition);
		if (rdbImage != null) {
			// On a hard disk, the partition of the directory is opened, or the list of partitions is shown
			var wanted = getPartitionEntry(parent);
			if (wanted != openPartition) {
				if (openPartition != null) {
					closePartition();
				}
				try {
					if (wanted != null) {
						openPartition(wanted);
					}
				} catch (CbmException e) {
					feedbackStream.append(e.getMessage()).append('\n');
					parent = null;
				}
			}
		}
		readDirectory();
	}

	/**
	 * Read MSB int32
	 * @param data the byte array
	 * @param block the block number
	 * @param offset the offset in the block
	 * @return the int
	 * @throws CbmException
	 */
	private static int getInt32(byte[] data, int block, int offset) throws CbmException {
		long pos = (long) block * BLOCK_SIZE + offset;
		if (block < 0 || pos >= data.length) {
			throw new CbmException("Illegal block/offset " + block + '/' + offset);
		}
		return getInt32(data, (int) pos);
	}

	/**
	 * Get the MSB 32 bit integer at index
	 * @param data the byte array with all the data
	 * @param idx the index at which the first byte contains the MSB
	 * @return the integer
	 */
	public static int getInt32(byte[] data, int idx) {
		return (data[idx+0] & 0xff)<<24 | (data[idx+1] & 0xff)<<16 | (data[idx+2]&0xff)<<8 | (data[idx+3]&0xff);
	}
	
	/**
	 * Get the string at specified index and length in the data byte array.
	 * @param data
	 * @param idx
	 * @param len
	 * @return the string
	 * @throws ArrayIndexOutOfBoundsException when idx and/or len is an illegal index.
	 */
	public static String getString(byte[] data, int idx, int len) {
		return new String(Arrays.copyOfRange(data, idx, idx + len), StandardCharsets.ISO_8859_1);
	}

	/**
	 * File entry types
	 */
	public enum EntryType implements Comparable<EntryType>, Serializable {
		/** Unknown file type */
		 UNKNOWN(-1),
		 /** The root file entry of the file system */
		 ROOT(0),
		 /** A partition file entry */
		 PARTITION(1),
		 /** Image file entry */
		 IMAGE(2),
		 /** A directory entry */
		 DIRECTORY(3),
		 /** A file entry */
		 FILE(4);
		final int code;

		/**
		 * Hidden constructor
		 * @param code the code
		 */
		private EntryType(int code) {
			this.code = code;
		}
	}
}
