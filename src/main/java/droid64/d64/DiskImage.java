package droid64.d64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import droid64.db.Disk;
import droid64.db.DiskFile;
import droid64.gui.BAMPanel.BamTrack;
import droid64.gui.Setting;
import droid64.gui.StringOutputStream;

/**<pre style='font-family:sans-serif;'>
 * Created on 1.09.2015
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2004 Wolfram Heyer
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
public abstract class DiskImage implements Serializable {

	private static final long serialVersionUID = 1L;

	public static final int DEFAULT_ZERO = 0;
	public static final int DEFAULT_ONE = 1;

	/** Size of a disk block */
	public static final int BLOCK_SIZE = 256;
	/** CP/M used byte marker. Single density disks are filled with this value from factory. CP/M use this to detect empty disks are blank. */
	public static final byte UNUSED = (byte) 0xe5;
	/** Max size of a PRG file */
	protected static final int MAX_PRG = 65536;
	/** Eight masks used to mask a bit out of a byte. Starting with LSB. */
	protected static final int[] BYTE_BIT_MASKS = { 0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80 };
	/** Eight masks used to mask a bit out of a byte. Starting with MSB. */
	protected static final int[] REVERSE_BYTE_BIT_MASKS = { 0x80, 0x40, 0x20, 0x10, 0x08, 0x04, 0x02, 0x01 };
	/** Eight masks used to mask all but one bits out of a byte. Starting with LSB. */
	protected static final int[] INVERTED_BYTE_BIT_MASKS = { 254, 253, 251, 247, 239, 223, 191, 127 };
	protected static final String CPM_DISKNAME_1 = "CP/M PLUS";
	protected static final String CPM_DISKNAME_2 = "CP/M DISK";
	protected static final String CPM_DISKID_GCR = "65 2A";
	protected static final String CPM_DISKID_1581 = "80 3D";
	/** The GEOS label found in BAM sector on GEOS formatted images */
	protected static final String DOS_LABEL_GEOS = "GEOS format";
	/** C1541 sector interleave. The gap between two blocks when saving a file */
	protected static final int C1541_INTERLEAVE = 10;
	/** C1571 sector interleave. The gap between two blocks when saving a file */
	protected static final int C1571_INTERLEAVE = 6;
	/** C1581 sector interleave. The gap between two blocks when saving a file */
	protected static final int C1581_INTERLEAVE = 1;
	/** Size of each directory entry on DIR_TRACK. */
	protected static final int DIR_ENTRY_SIZE = 32;
	/** Number of directory entries per directory sector */
	protected static final int DIR_ENTRIES_PER_SECTOR = 8;
	/** Maximum length of disk name */
	public static final int DISK_NAME_LENGTH = 16;
	/** Maximum length of disk ID */
	protected static final int DISK_ID_LENGTH = 5;
	/** Size of a CP/M records (128 bytes) */
	protected static final int CPM_RECORD_SIZE = 128;
	/** Type of image (D64, D71, D81, CP/M ... ) */
	protected DiskImageType imageFormat = DiskImageType.UNDEFINED;
	protected static final String NOT_IMPLEMENTED_FOR_CPM = "Not yet implemented for CP/M format.\n";
	private static final String SAVE_FILE = "saveFile: '";
	/** When True, this is a GEOS-formatted disk, therefore files must be saved the GEOS way. */
	protected boolean geosFormat = false;
	/**
	 * True when entries were added to the directory in the image data since it was read. The files in memory don't
	 * have them until the directory is read again.
	 */
	private boolean directoryChanged = false;
	/** True if image is compressed */
	protected boolean compressed;
	/** Error messages are appended here, and get presented in GUI */
	protected transient StringOutputStream feedbackStream;
	/** Data of the whole image. */
	protected byte[] cbmDisk = null;
	/** Number of files in image */
	protected int filesUsedCount;
	/** The file where this image is stored */
	protected File file = null;
	/**
	 * A cbmFile holds all additional attributes (like fileName, fileType etc) for a file on the image.<br>
	 * These attributes are used in the directory and are initialized in initCbmFiles() and filled with data in readDirectory().<br>
	 * Their index is the directory-position they have in the image file (see readDirectory()).
	 */
	protected final transient List<CbmFile> cbmFile = new ArrayList<>();
	/** The number of files the directory can hold, or -1 when only the size of cbmFile says. */
	private int fileCapacity = -1;
	/** All attributes which are stored in the BAM of a image file - gets filled with data in readBAM() */
	protected CbmBam bam;
	/** The number of validation errors, or null is no validation has been done. */
	protected Integer errors = null;
	protected Integer warnings = null;
	private final List<ValidationError> validationErrorList = new ArrayList<>();

	/**
	 * The number of the first sector
	 * @return the number of the first track
	 */
	public int getFirstTrack() {
		return DEFAULT_ONE;
	}

	/**
	 * Get file
	 * @return the file
	 */
	public File getFile() {
		return file;
	}

	/**
	 * Set file
	 * @param file the file
	 */
	public void setFile(File file) {
		this.file = file;
	}

	/**
	 * The number of the first sector
	 * @return the number
	 */
	public abstract int getFirstSector();

	/**
	 * Get number of sectors on specified track
	 * @param trackNumber track number
	 * @return number of sectors on specified track.
	 */
	public abstract int getMaxSectors(int trackNumber);
	/**
	 * Get numbers of tracks on image.
	 * @return number of tracks.
	 */
	public abstract int getTrackCount();

	/**
	 * Get maximum number of sectors on any track.
	 * @return maximum number of sectors
	 */
	public abstract int getMaxSectorCount();

	/**
	 * @return The sector number of the highest sector. Usually maxSectorCount + firstSector
	 */
	public int getLastSector() {
		return getMaxSectorCount() + getFirstSector();
	}

	/**
	 * Get number of free blocks.
	 * @return blocks free
	 */
	public abstract int getBlocksFree();

	/**
	 * Reads image file.
	 * @param file	the file
	 * @return DiskImage
	 * @throws CbmException when error
	 */
	protected abstract DiskImage readImage(File file) throws CbmException;
	/**
	 * Reads the BAM of the D64 image and fills bam[] with entries.
	 */
	public abstract void readBAM();
	/**
	 * Reads the directory of the image, fills cbmFile[] with entries.
	 */
	public abstract void readDirectory();

	/**
	 * Reads the directory of the partition
	 * @param track track
	 * @param sector sector
	 * @param numBlocks number of blocks
	 * @throws CbmException if partition is not supported on the image.
	 */
	public void readPartition(int track, int sector, int numBlocks) throws CbmException {
		throw new CbmException("No partition support in " + getClass().getSimpleName() + ".");
	}

	/**
	 * @param file a directory entry of this image
	 * @return true when {@link #readPartition} can open the entry as a partition
	 */
	public boolean isPartition(CbmFile file) {
		return false;
	}

	/**
	 * Get data of a single file.
	 * @param number the file number in the image
	 * @return byte array file file contents
	 * @throws CbmException when error
	 */
	public abstract byte[] getFileData(int number) throws CbmException;
	/**
	 * Write the data of a single file to image.
	 * @param saveData byte[]
	 * @return the first track/sector of the file (for use in directory entry).
	 */
	protected abstract TrackSector saveFileData(byte[] saveData);
	/**
	 * Set a disk name and disk-id in BAM.
	 * @param newDiskName the new name of the disk
	 * @param newDiskID the new id of the disk
	 */
	protected abstract void setDiskName(String newDiskName, String newDiskID);

	/**
	 * Write the header and BAM block of a new CP/M disk on a 1541 or 1571, like CP/M formats it.
	 * All blocks are used except on track 18, so Commodore DOS doesn't write into the CP/M area.
	 * @param bamOffset the position of the BAM block (track 18, sector 0)
	 * @param linkTrack the track in the link of the block
	 * @param linkSector the sector in the link of the block
	 * @param doubleSided true for a double sided disk (C128 CP/M)
	 * @param diskName the disk name, CP/M PLUS or CP/M DISK
	 */
	protected void writeCpmBam(int bamOffset, int linkTrack, int linkSector, boolean doubleSided, String diskName) {
		Arrays.fill(cbmDisk, bamOffset, bamOffset + BLOCK_SIZE, (byte) 0);
		cbmDisk[bamOffset + 0x00] = (byte) linkTrack;
		cbmDisk[bamOffset + 0x01] = (byte) linkSector;
		cbmDisk[bamOffset + 0x02] = 'A';
		cbmDisk[bamOffset + 0x03] = (byte) (doubleSided ? 0x80 : 0x00);
		// Track 18: 17 free blocks, all but the header and the first directory block
		int track18 = bamOffset + 0x04 + 17 * 4;
		cbmDisk[track18] = 0x11;
		cbmDisk[track18 + 1] = (byte) 0xfc;
		cbmDisk[track18 + 2] = (byte) 0xff;
		cbmDisk[track18 + 3] = 0x07;
		Utility.setPaddedString(cbmDisk, bamOffset + 0x90, diskName, DISK_NAME_LENGTH + 2);
		Utility.setPaddedString(cbmDisk, bamOffset + 0xa2, CPM_DISKID_GCR.replace(' ', '\u00a0'), DISK_ID_LENGTH + 4);
	}

	/**
	 * Fill the blocks of an empty CP/M directory with unused entries.
	 * @param track the track of the directory
	 * @param sectors the sectors of the directory
	 */
	protected void writeEmptyCpmDirectory(int track, int[] sectors) {
		for (int sector : sectors) {
			int offset = getSectorOffset(track, sector);
			Arrays.fill(cbmDisk, offset, offset + BLOCK_SIZE, UNUSED);
		}
	}

	/**
	 * Get the disk ID as written in the header. A real drive writes the two characters of the ID, a shifted space and the DOS type.
	 * @param diskId the disk ID of at most two characters, or all five characters of the header, like "01 2A"
	 * @return the five characters of the header, with the DOS type of the image format when only the ID was given, like "01\u00a02A"
	 */
	protected String getHeaderId(String diskId) {
		var id = diskId != null ? diskId : Utility.EMPTY;
		if (id.length() > 2) {
			return id;
		}
		var dosVersion = getImageFormat() != null ? getImageFormat().dosVersion : "  ";
		return (id + "  ").substring(0, 2) + '\u00a0' + dosVersion;
	}
	/**
	 * Copy attributes of bufferCbmFile to a directoryEntry in cbmDisk.
	 * @param cbmFile cbm file
	 * @param dirEntryNumber position where to put this entry in the directory
	 */
	protected abstract void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber);
	/**
	 *
	 * @param file the file of the disk image
	 * @param newDiskName new disk name
	 * @param newDiskID new disk id
	 * @return true when successful
	 */
	public abstract boolean saveNewImage(File file, String newDiskName, String newDiskID);
	/**
	 * Add a directory entry of a single file to the image.<BR>
	 * @param cbmFile the CbmFile
	 * @param destTrack track where file starts
	 * @param destSector sector where file starts
	 * @param isCopyFile indicates whether a file is copied or whether a file gets inserted into the directory
	 * @param lengthInBytes length in bytes
	 * @return returns true is adding the entry to the directory was successful
	 */
	public abstract boolean addDirectoryEntry(CbmFile cbmFile, int destTrack, int destSector, boolean isCopyFile, int lengthInBytes);
	/**
	 * Parse BAM track bits and store allocated/free blocks as BamState.
	 * @return BamTrack[]
	 */
	public abstract BamTrack[] getBamTable();
	/**
	 * Get offset to start of sector from beginning of image.
	 * @param track track
	 * @param sector sector
	 * @return offset offset to position in image where sector starts
	 * */
	public abstract int getSectorOffset(int track, int sector);
	/**
	 * Delete a file from disk image
	 * @param cbmFile The file to be deleted
	 * @throws CbmException when error
	 */
	public abstract void deleteFile(CbmFile cbmFile) throws CbmException;
	/**
	 * Validate image
	 * @param repairList list of errors which should be corrected if found.
	 * @return number or validation errors
	 */
	public abstract Integer validate(List<ValidationError.Error> repairList);

	/**
	 * Note that an entry was added to the directory in the image data, but not to the files in memory.
	 */
	protected void markDirectoryChanged() {
		directoryChanged = true;
	}

	/**
	 * Read the directory again when entries were added to it since it was read, so that a validation sees their files.
	 * Otherwise their blocks would look unused, and a repair would free them. Reading the directory validates too,
	 * which then doesn't read it again.
	 */
	/**
	 * @param allocUnit a CP/M allocation unit
	 * @return the first block of the allocation unit, or null when it, or a part of it, is outside the disk
	 */
	protected TrackSector getCpmAllocUnitStart(int allocUnit) {
		return null;
	}

	/**
	 * @return how the CP/M area of the disk is laid out, for writing files, or null when the image isn't a CP/M disk
	 * which can be written
	 */
	protected CpmDirectory.Layout getCpmLayout() {
		return null;
	}

	/**
	 * @param allocUnit a CP/M allocation unit
	 * @param block the block of 256 bytes in the unit, from 0
	 * @return the position of the block in the image, or -1 when it is outside the disk
	 */
	protected int getCpmBlockOffset(int allocUnit, int block) {
		return -1;
	}

	/**
	 * @return true when files can be added to, renamed in and deleted from this image. Disk images which are
	 * read-only for Commodore DOS, like CP/M and ADF disks, can have their files written.
	 */
	public boolean isFileWritable() {
		return !getImageFormat().isReadonly() || isCpmImage();
	}

	/**
	 * @return the number of free bytes in the CP/M area, from the directory, or -1 when it can't be written
	 */
	public long getCpmFreeBytes() {
		try {
			return new CpmDirectory(this).getFreeBytes();
		} catch (CbmException e) {	//NOSONAR
			return -1;
		}
	}

	/**
	 * Save a file on a CP/M disk, in user area 0.
	 * @param cbmFile the entry: a CP/M file keeps its name, other files get a CP/M name of theirs, or of their file
	 * on the file system
	 * @return true when it was saved
	 */
	private boolean saveCpmFile(CbmFile cbmFile, byte[] data) {
		var name = getNameInImage(cbmFile, true, data);
		try {
			boolean saved = new CpmDirectory(this).save(name, data);
			feedbackStream.append(SAVE_FILE).append(name).append("' (").append(data.length).append(" bytes) on the CP/M disk.\n");
			return saved;
		} catch (CbmException e) {
			feedbackStream.append("saveFile: ").append(e.getMessage()).append('\n');
			return false;
		}
	}

	/**
	 * @param cbmFile the entry to save, like for {@link #saveFile(CbmFile, boolean, byte[])}
	 * @param isCopyFile whether the file is copied from another image
	 * @param saveData the data to save
	 * @return the name which the file gets in this image: on a CP/M disk a CP/M name like HELLO.TXT, and else like
	 * {@link #getSaveName(CbmFile, boolean, byte[])}
	 */
	public String getNameInImage(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		if (!isCpmImage()) {
			return getSaveName(cbmFile, isCopyFile, saveData);
		} else if (cbmFile instanceof CpmFile) {
			return CpmDirectory.getCpmName(cbmFile.getName());
		}
		var name = cbmFile.getFsFile() != null ? cbmFile.getFsFile().getName() : cbmFile.getName();
		return CpmDirectory.getCpmName(name);
	}

	/**
	 * Delete a file on a CP/M disk, from its directory entries.
	 * @throws CbmException when the file isn't a CP/M file of the disk, or the disk can't be written
	 */
	protected void deleteCpmFile(CbmFile cbmFile) throws CbmException {
		if (!(cbmFile instanceof CpmFile)) {
			throw new CbmException("Not a CP/M file: " + cbmFile.getName());
		}
		new CpmDirectory(this).delete((CpmFile) cbmFile);
		markDirectoryChanged();
	}

	/**
	 * Validate a CP/M disk. Its BAM isn't compared with the files: CP/M marks all blocks as used, so Commodore DOS
	 * doesn't write into the CP/M area. Instead each allocation unit of a file must be on the disk, and must not be
	 * used by the directory or by another file.
	 * @param dirAllocUnits the number of allocation units of the directory, from unit 0
	 * @return the number of errors
	 */
	protected Integer validateCpm(int dirAllocUnits) {
		errors = 0;
		warnings = 0;
		var owners = new HashMap<Integer, String>();
		for (int au = 0; au < dirAllocUnits; au++) {
			owners.put(au, "directory");
		}
		for (int n = 0; n < Math.min(filesUsedCount, getCbmFileSize()); n++) {
			if (!(getCbmFile(n) instanceof CpmFile)) {
				continue;
			}
			var cpmFile = (CpmFile) getCbmFile(n);
			for (int au : cpmFile.getAllocList()) {
				var start = getCpmAllocUnitStart(au);
				if (start == null) {
					feedbackStream.append("validate: allocation unit ").append(au).append(" of ").append(cpmFile.getName()).append(" is outside the disk.\n");
					getValidationErrorList().add(ValidationError.Error.ERROR_CPM_ALLOCATION_UNIT_OUTSIDE_IMAGE.getAllocationUnitError(au, cpmFile.getName()));
					errors++;
				} else if (owners.putIfAbsent(au, cpmFile.getName()) != null) {
					feedbackStream.append("validate: allocation unit ").append(au).append(" of ").append(cpmFile.getName()).append(" is also used by ").append(owners.get(au)).append(".\n");
					getValidationErrorList().add(ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED.getError(start, cpmFile.getName()));
					errors++;
				}
			}
		}
		return errors + warnings;
	}

	protected void readDirectoryBeforeValidation() {
		if (directoryChanged) {
			directoryChanged = false;
			readDirectory();
		}
	}
	public abstract boolean isSectorFree(int track, int sector);
	public abstract void markSectorFree(int track, int sector);
	public abstract void markSectorUsed(int track, int sector);

	/**
	 * @param block the block to be marked as free
	 */
	public void markSectorFree(TrackSector block) {
		markSectorFree(block.track, block.sector);
	}

	/**
	 * @param block the block to be marked as used
	 */
	public void markSectorUsed(TrackSector block) {
		markSectorUsed(block.track, block.sector);
	}

	/**
	 * @param block the block to check
	 * @return true if block is free
	 */
	public boolean isSectorFree(TrackSector block) {
		return isSectorFree(block.track, block.sector);
	}

	/**
	 * Initiate image structure.
	 * @param fileNumberLimit file number limit
	 */
	protected void initCbmFile(int fileNumberLimit) {
		fileCapacity = fileNumberLimit;
		cbmFile.clear();
		for (int i = 0; i < fileNumberLimit+1; i++) {
			cbmFile.add(new CbmFile());
		}
	}

	/**
	 * Check if CP/M image
	 * @return true when CP/M image
	 */
	public boolean isCpmImage() {
		return 	imageFormat == DiskImageType.D64_CPM_C64 ||
				imageFormat == DiskImageType.D64_CPM_C128 ||
				imageFormat == DiskImageType.D71_CPM ||
				imageFormat == DiskImageType.D81_CPM;
	}

	/**
	 * Check if ADF image
	 * @return true when ADF image
	 */
	public boolean isAdfImage() {
		return imageFormat.isAmiga();
	}
	
	/**
	 * Get disk image from byte array
	 * @param file the file that had the bytes
	 * @param imageData the bytes
	 * @param consoleStream the console
	 * @return DiskImage
	 * @throws CbmException
	 */
	public static DiskImage getDiskImage(File file, byte[] imageData, StringOutputStream consoleStream) throws CbmException {
		// Like images read from files, compressed images (like .d64.gz) are recognized by their data
		boolean gzip = imageData != null && imageData.length > 2 && (imageData[0] & 0xff) == 0x1f && (imageData[1] & 0xff) == 0x8b;
		if (!gzip) {
			return Setting.getDiskImageType(file.getName(), imageData != null ? imageData.length : Setting.UNKNOWN_SIZE).getInstance(imageData, consoleStream);
		}
		var image = Setting.getDiskImageType(file.getName(), Setting.UNKNOWN_SIZE).getInstance(uncompress(imageData, file.getName(), Utility.MAX_ARCHIVE_ENTRY_SIZE), consoleStream);
		image.setCompressed(true);
		return image;
	}

	/**
	 * @param data gzip compressed data
	 * @param name its name, for the error
	 * @param limit the largest size allowed
	 * @return the uncompressed data
	 * @throws CbmException when it can't be read, or is larger than the limit, like a small file with huge contents
	 */
	public static byte[] uncompress(byte[] data, String name, long limit) throws CbmException {
		try (var in = new GZIPInputStream(new ByteArrayInputStream(data))) {
			return Utility.readLimited(in, name, limit);
		} catch (IOException e) {
			throw new CbmException("Failed to uncompress " + name + ": " + e.getMessage());
		}
	}

	/**
	 * Load disk image from file. Use file name extension to identify type of disk image.
	 * @param file the file
	 * @param consoleStream the stream for error messages
	 * @return DiskImage
	 * @throws CbmException if image could not be loaded (file missing, file corrupt out of memory etc).
	 */
	public static DiskImage getDiskImage(File file, StringOutputStream consoleStream) throws CbmException {
		return getDiskImage(Setting.getDiskImageType(file), file, consoleStream);
	}

	/**
	 * Check if a partition is currently open.
	 * @return true if a partition is open
	 */
	public boolean isPartitionOpen() {
		return false;
	}

	/** @return true for a hard disk with partitions, when the list of its partitions is shown */
	public boolean isPartitionList() {
		return false;
	}

	/**
	 * Get the currently open partition.
	 * @return the partition file, or null if not in a partition
	 */
	public CbmFile getCurrentPartition() {
		return null;
	}

	/**
	 * Set the current partition.
	 * @param partition the partition to set, or null to return to root
	 */
	public void setCurrentPartition(CbmFile partition) {
		// Default implementation - overridden in D81
	}

	/**
	 * Load disk image from file using the specified type of disk image. Normally, you should use the other getDiskImage() method.
	 * @param diskImageType the disk image type
	 * @param file the file to read
	 * @param consoleStream the console
	 * @return DiskImage
	 * @throws CbmException if image could not be loaded (file missing, file corrupt out of memory, wrong disk image type etc).
	 */
	public static DiskImage getDiskImage(DiskImageType diskImageType, File file, StringOutputStream consoleStream) throws CbmException {
		if (diskImageType == null) {
			return null;
		}
		var image = diskImageType.getInstance(consoleStream).readImage(file);
		if (image != null) {
			image.setFile(file);
		}
		return image;
	}

	/**
	 * Load a disk image from a file as a type which the user picked, whatever the name of the file, like the WHDLoad
	 * disks Disk.1 and Disk.2. The variant of the type, like CP/M or an Amiga hard disk, is found from the contents.
	 * @param diskImageType the type to open it as
	 * @param file the file, which may be compressed with gzip
	 * @param consoleStream the console
	 * @return the image, with its BAM and directory read
	 * @throws CbmException when the file is not an image of the type, with a message which says why
	 */
	public static DiskImage getDiskImageAs(DiskImageType diskImageType, File file, StringOutputStream consoleStream) throws CbmException {
		if (!file.isFile()) {
			throw new CbmException("Not a regular file. " + file);
		}
		boolean gzip = Utility.isGZipped(file);
		// The size at the end of a compressed file may be wrong, so it is only checked when the image has been read
		if (!gzip) {
			ImageTypeCheck.checkSize(diskImageType, file.getName(), file.length());
			ImageTypeCheck.checkHeader(diskImageType, file.getName(), readHeader(file));
		}
		var image = diskImageType.getInstance(consoleStream).readImage(file);
		image.setFile(file);
		ImageTypeCheck.check(diskImageType, file.getName(), image.cbmDisk);
		return readAs(image, diskImageType, file.getName());
	}

	/**
	 * Load a disk image from the bytes of a file in an archive as a type which the user picked, whatever its name.
	 * @param diskImageType the type to open it as
	 * @param file the name of the file
	 * @param imageData its bytes, which may be compressed with gzip
	 * @param consoleStream the console
	 * @return the image, with its BAM and directory read
	 * @throws CbmException when the data is not an image of the type, with a message which says why
	 */
	public static DiskImage getDiskImageAs(DiskImageType diskImageType, File file, byte[] imageData, StringOutputStream consoleStream) throws CbmException {
		boolean gzip = imageData != null && imageData.length > 2 && (imageData[0] & 0xff) == 0x1f && (imageData[1] & 0xff) == 0x8b;
		var data = gzip ? uncompress(imageData, file.getName(), Utility.MAX_ARCHIVE_ENTRY_SIZE) : imageData;
		ImageTypeCheck.check(diskImageType, file.getName(), data);
		var image = diskImageType.getInstance(data, consoleStream);
		image.setCompressed(gzip);
		image.setFile(file);
		return readAs(image, diskImageType, file.getName());
	}

	/** @return the first bytes of a file, to check its type before all of it is read */
	private static byte[] readHeader(File file) throws CbmException {
		try (var in = new java.io.FileInputStream(file)) {
			return in.readNBytes(ImageTypeCheck.HEADER_SIZE);
		} catch (IOException e) {
			throw new CbmException("Failed to read " + file.getName() + ": " + e.getMessage(), e);
		}
	}

	/**
	 * Read the BAM and directory of an image opened as a picked type, so contents of another type fail here, with a
	 * message, and not later when the files are shown.
	 */
	private static DiskImage readAs(DiskImage image, DiskImageType diskImageType, String name) throws CbmException {
		try {
			image.readBAM();
			image.readDirectory();
		} catch (RuntimeException e) {
			throw new CbmException(name + " can't be read as " + diskImageType.id + ": " + e, e);
		}
		return image;
	}

	/** The smallest Amiga image: the boot blocks, the root block and a bitmap block */
	private static final int MIN_AMIGA_SIZE = 4 * 512;

	/**
	 * Load image from disk
	 * @param file file of disk image
	 * @param type the type of image to load.
	 * @return DiskImage
	 * @throws CbmException when error
	 */
	protected DiskImage readImage(File file,  DiskImageType type) throws CbmException {
		feedbackStream.append("Trying to load ").append(type).append(" image ").append(file).append('\n');
		this.cbmDisk = null;
		if (Utility.isGZipped(file)) {
			feedbackStream.append("GZIP compressed file detected.\n");
			long size = Utility.getGZippedSize(file);
			if (size > 0) {
				Utility.checkHeapFor(size, file.getName());
			}
			cbmDisk = Utility.readGZippedFile(file);
			compressed = true;
		} else {
			checkFileSize(file, type);
			Utility.checkHeapFor(file.length(), file.getName());
			this.cbmDisk = Utility.readFile(file);
		}
		this.file = file;
		feedbackStream.append(type+" disk image was loaded.\n");
		return this;
	}

	/**
	 * @param file an image file, which is not compressed
	 * @param type the type of image
	 * @throws CbmException when it is not a file, or too small or large for the type. A larger file than normal gives
	 * a warning, but Amiga images are of any size.
	 */
	private void checkFileSize(File file, DiskImageType type) throws CbmException {
		if (!file.isFile()) {
			throw new CbmException("Not a regular file. " + file);
		} else if (file.length() <= 0) {
			throw new CbmException("File is empty.");
		} else if (file.length() > Integer.MAX_VALUE) {
			throw new CbmException("File is too large.");
		} else if (type.isAmiga()) {
			// Amiga images are floppies, hard files and hard disks of any size
			if (file.length() < MIN_AMIGA_SIZE) {
				throw new CbmException("File is too small for an Amiga disk, which has at least " + MIN_AMIGA_SIZE + " bytes.");
			}
		} else if (file.length() < type.expectedSize && type.expectedSize > 0) {
			throw new CbmException("File smaller than normal size. A " + type + " file should be " + type.expectedSize + " bytes.");
		} else if (file.length() > type.expectedSize && type.expectedSize > 0) {
			feedbackStream.append("Warning: File larger than normal size. A ").append(type).append(" file should be ").append(type.expectedSize).append(" bytes.\n");
		}
	}

	/**
	 * @param dirTrack directory track
	 * @param dirSectors directory sectors
	 * @param use16bitau true if using 16 bit allocation units
	 */
	protected void readCpmDirectory(int dirTrack, int[] dirSectors, boolean use16bitau) {
		if (!isCpmImage()) {
			return;
		}
		// The entries of a file don't have to be next to each other, so they are joined by user number, name and
		// extension, in the order of their extent numbers
		var files = new LinkedHashMap<String, List<Integer>>();
		for (int s=0; s<dirSectors.length; s++) {
			int idx = getSectorOffset(dirTrack, dirSectors[s]);
			for (int i=0; i < DIR_ENTRIES_PER_SECTOR; i++) {
				int pos = idx + i * DIR_ENTRY_SIZE;
				int userNum = cbmDisk[pos] & 0xff;
				if (userNum <= 0x0f) {
					files.computeIfAbsent(userNum + ":" + Utility.getCpmString(cbmDisk, pos + 0x01, 11), k -> new ArrayList<>()).add(pos);
				} else if (userNum == 0x20) {
					readCpmLabel(pos);
				}
				// 0x10 - 0x1f: password entries, 0x21: time stamps, 0xe5: unused
			}
		}
		int filenumber = 0;
		for (var entries : files.values()) {
			entries.sort(Comparator.comparingInt(this::getCpmExtentNumber));
			cbmFile.set(filenumber++, getCpmFile(entries, use16bitau));
		}
		filesUsedCount = filenumber;
	}

	/** @return the extent number of a CP/M directory entry, from its low (EX) and high (S2) byte */
	private int getCpmExtentNumber(int pos) {
		return (cbmDisk[pos + 0x0c] & 0x1f) | ((cbmDisk[pos + 0x0e] & 0xff) << 5);
	}

	private void readCpmLabel(int pos) {
		var label = Utility.getCpmString(cbmDisk, pos + 0x01, 8);
		var labelType = Utility.getCpmString(cbmDisk, pos + 0x09, 3);
		bam.setDiskName(label+"."+labelType);
		feedbackStream.append("CP/M label "+label+"."+labelType);
	}

	/**
	 * Write the data and the directory entry of a single file to disk image.
	 * @param cbmFile the cbm file to save
	 * @param isCopyFile indicates whether a file is copied or whether a file gets inserted into the directory
	 * @param saveData the data to write to the file
	 * @return true if writing was successful (if there was enough space on disk image etc)
	 */
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		return saveFile(cbmFile, isCopyFile, saveData, saveData.length);
	}

	/**
	 * Write the data and the directory entry of a single file to disk image. Inserted data which is a CVT file is
	 * saved as the GEOS file in it, and a PC64 file (.P00, .R00 etc) as the file in it, with its name.
	 * @param cbmFile the cbm file to save
	 * @param isCopyFile indicates whether a file is copied or whether a file gets inserted into the directory
	 * @param saveData the data to write to the file
	 * @param overrideByteSize the length in bytes
	 * @return true if writing was successful (if there was enough space on disk image etc)
	 */
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData, int overrideByteSize) {
		if (isCpmImage()) {
			return saveCpmFile(cbmFile, saveData.length == overrideByteSize ? saveData : Arrays.copyOf(saveData, overrideByteSize));
		}
		if (cbmFile.getFileType() == FileType.CBM) {
			// D81 saves partitions as whole tracks
			feedbackStream.append("saveFile: Partitions are only supported on D81 images.\n");
			return false;
		}
		if (!isCopyFile) {
			var saved = saveContainer(cbmFile, saveData);
			if (saved.isPresent()) {
				return saved.get();
			}
			removeExtension(cbmFile);
		}
		return saveBlocks(cbmFile, isCopyFile, saveData, overrideByteSize);
	}

	/**
	 * Save the file in a container from another program: a CVT file as the GEOS file in it, and a PC64 file (.P00,
	 * .R00 etc) as the file in it, with its name and the record length of a REL file.
	 * @param cbmFile the entry, with the file type of the file name extension
	 * @return whether it was saved, or empty when the data is no container, or not a valid one, to save it as it is
	 */
	private Optional<Boolean> saveContainer(CbmFile cbmFile, byte[] saveData) {
		try {
			if (Cvt.isCvt(saveData)) {
				var cvt = Cvt.parse(saveData);
				feedbackStream.append("saveFile: a CVT file of '").append(cvt.entry.getName()).append("'\n");
				return Optional.of(saveGeosFile(cvt.entry, cvt.data, cvt.parts));
			} else if (P00.isP00(saveData)) {
				var p00 = P00.parse(saveData, cbmFile.getFileType());
				feedbackStream.append("saveFile: a PC64 file of '").append(p00.entry.getName()).append("'\n");
				return Optional.of(p00.isRel() ? saveRelFile(p00.entry, p00.data) : saveBlocks(p00.entry, false, p00.data, p00.data.length));
			}
		} catch (CbmException e) {
			feedbackStream.append("saveFile: ").append(e.getMessage()).append(" Saved as it is.\n");
		}
		return Optional.empty();
	}

	/**
	 * Write the data of a file in blocks, and its directory entry. When it can't be saved, the image is as it was.
	 * @return true when it was saved
	 */
	private boolean saveBlocks(CbmFile cbmFile, boolean isCopyFile, byte[] saveData, int overrideByteSize) {
		// The image as it was, to go back to when the file can't be saved. The blocks written until then are marked as
		// used, but no file would have them.
		byte[] before = cbmDisk != null ? cbmDisk.clone() : null;
		TrackSector firstBlock = saveFileContents(cbmFile, saveData);
		if (firstBlock != null && addDirectoryEntry(cbmFile, firstBlock.track, firstBlock.sector, isCopyFile, overrideByteSize)) {
			return true;
		}
		if (firstBlock == null) {
			feedbackStream.append("saveFile: Error occurred.\n");
		}
		if (before != null) {
			cbmDisk = before;
			readBAM();
			feedbackStream.append("saveFile: The image is as it was before the file.\n");
		}
		return false;
	}

	/**
	 * Remove the file name extensions in the settings from the end of the name, like .prg.
	 */
	private static void removeExtension(CbmFile cbmFile) {
		cbmFile.setName(withoutExtension(cbmFile.getName()));
	}

	/** @return the name without the file name extensions in the settings at its end, like .prg */
	private static String withoutExtension(String name) {
		var result = name;
		for (String ext : Setting.EXT_REMOVAL.getList()) {
			if (!Utility.isEmpty(ext) && result.toLowerCase().endsWith(ext.toLowerCase())) {
				result = result.substring(0, result.length() - ext.length());
			}
		}
		return result;
	}

	/**
	 * @param cbmFile the entry to save, like for {@link #saveFile(CbmFile, boolean, byte[])}
	 * @param isCopyFile whether the file is copied from another image
	 * @param saveData the data to save
	 * @return the name which the file gets in the image: the name in a CVT or PC64 file, or the name without its
	 * extension
	 */
	public static String getSaveName(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		if (isCopyFile) {
			return cbmFile.getName();
		}
		try {
			if (Cvt.isCvt(saveData)) {
				return Cvt.parse(saveData).entry.getName();
			} else if (P00.isP00(saveData)) {
				return P00.parse(saveData, cbmFile.getFileType()).entry.getName();
			}
		} catch (CbmException e) {	//NOSONAR
			// Not a valid container, which is saved as it is
		}
		return withoutExtension(cbmFile.getName());
	}

	/**
	 * Write the data of a file in blocks. An empty DEL file has no blocks.
	 * @return the first block, 0/0 for an empty DEL file, or null when it couldn't be written
	 */
	private TrackSector saveFileContents(CbmFile cbmFile, byte[] saveData) {
		if (cbmFile.getFileType() == FileType.DEL && saveData.length == 0) {
			feedbackStream.append(SAVE_FILE).append(cbmFile.getName()).append("'  (empty DEL file)\n");
			return new TrackSector(0, 0);
		}
		feedbackStream.append(SAVE_FILE).append(cbmFile.getName()).append("'  ("+saveData.length+" bytes)\n");
		return saveFileData(saveData);
	}

	/**
	 * Renames a disk image (label) <BR>
	 * @param newDiskName	the new name (label) of the disk
	 * @param newDiskID	the new disk-ID
	 * @return <code>true</code> when writing of the image file was successful
	 */
	public boolean renameImage(String newDiskName, String newDiskID){
		feedbackStream.append("renameImage(): ").append(newDiskName).append(", ").append(newDiskID);
		if (isCpmImage()) {
			feedbackStream.append(NOT_IMPLEMENTED_FOR_CPM);
			return false;
		}
		setDiskName(newDiskName, newDiskID);
		return save();
	}

	/**
	 * Sets new attributes for a single file.
	 * @param cbmFileNumber which file to rename
	 * @param newFileName the new name of the file
	 * @param newFileType the new type of the file (PRG, REL, SEQ, DEL, USR)
	 */
	public void renameFile(int cbmFileNumber, String newFileName, FileType newFileType) {
		feedbackStream.append("renameFile: oldName '").append(getCbmFile(cbmFileNumber).getName()).append(" newName '").append(newFileName).append("'\n");
		if (isCpmImage()) {
			// CP/M files have no file type
			try {
				if (!(getCbmFile(cbmFileNumber) instanceof CpmFile)) {
					throw new CbmException("Not a CP/M file.");
				}
				new CpmDirectory(this).rename((CpmFile) getCbmFile(cbmFileNumber), newFileName);
			} catch (CbmException e) {
				feedbackStream.append("renameFile: ").append(e.getMessage()).append('\n');
			}
			return;
		}
		var newFile = new CbmFile(getCbmFile(cbmFileNumber));
		if (!newFileName.equals(newFile.getName())) {
			// A name which isn't changed keeps its PETSCII codes, like $FF for π, which would be $DE
			newFile.setName(newFileName);
			newFile.setNameAsBytes(Utility.getPetsciiName(newFileName));
		}
		newFile.setFileType(newFileType);
		writeDirectoryEntry(newFile, newFile.getDirPosition());
	}

	/**
	 * @param entries the positions of the directory entries of a file, in the order of their extent numbers
	 * @param use16bitau use 16 bit allocation units
	 * @return the file, with the name and attributes of its first entry, the allocation units of all of them, and
	 * the size from the last one: its extent number of 128 records, and the records in that extent
	 */
	private CpmFile getCpmFile(List<Integer> entries, boolean use16bitau) {
		int first = entries.get(0);
		int last = entries.get(entries.size() - 1);
		var result = new CpmFile();
		String name = Utility.getCpmString(cbmDisk, first + 0x01, 8);
		String nameExt = Utility.getCpmString(cbmDisk, first + 0x09, 3);
		result.setName(name + "." + nameExt);
		result.setFileType(FileType.PRG);
		result.setCpmName(name);
		result.setCpmNameExt(nameExt);
		result.setReadOnly((cbmDisk[first + 0x09] & 0x80) == 0x80);
		result.setHidden((cbmDisk[first + 0x0a] & 0x80) == 0x80);
		result.setArchived((cbmDisk[first + 0x0b] & 0x80) == 0x80);
		result.setFileScratched(false);
		for (int pos : entries) {
			result.addDirEntryPosition(pos);
			readCpmAllocUnits(use16bitau, pos, result);
		}
		int extNum = getCpmExtentNumber(last);
		int records = extNum * 128 + (cbmDisk[last + 0x0f] & 0xff);
		result.setLastExtNum(extNum);
		result.setLastRecordByteCount(cbmDisk[last + 0x0d] & 0xff);
		result.setRecordCount(records);
		result.setSizeInBlocks(records);
		result.setSizeInBytes(records * CPM_RECORD_SIZE);
		return result;
	}

	private void readCpmAllocUnits(boolean use16bitau, int pos, CpmFile cpmFile ) {
		if (use16bitau) {
			for (int al=0; al < 8; al++) {
				int au = ((cbmDisk[pos + 0x10 + al * 2 + 1] & 0xff) << 8) | (cbmDisk[pos + 0x10 + al * 2 + 0] & 0xff);
				if (au != 0) {
					cpmFile.addAllocUnit(au);
				}
			}
		} else {
			for (int al=0; al < 16; al++) {
				int au = cbmDisk[pos + 0x10 + al] & 0xff;
				if (au != 0) {
					cpmFile.addAllocUnit(au);
				}
			}
		}
	}

	/**
	 * Set up variables in a new cbmFile which will be appended to the directory.
	 * These variables will inserted into the directory later.
	 * @param cbmFile cbmFile
	 * @param thisFilename this file name
	 * @param thisFileType  this file type
	 * @param destTrack track number
	 * @param destSector sector number
	 * @param lengthInBytes file length in bytes
	 */
	protected void setNewDirEntry(CbmFile cbmFile, String thisFilename, FileType thisFileType, int destTrack, int destSector, int lengthInBytes) {
		cbmFile.setFileScratched(false);
		cbmFile.setFileType(thisFileType);
		cbmFile.setFileLocked(false);
		cbmFile.setFileClosed(true);
		cbmFile.setTrack(destTrack);
		cbmFile.setSector(destSector);
		cbmFile.setName(thisFilename);
		cbmFile.setRecordLength(0);
		cbmFile.setRelTrack( 0);
		cbmFile.setRelSector( 0);
		cbmFile.setRecordLength( 0);
		for (int i = 0; i < 7; i++) {
			cbmFile.setGeos(i, 0);
		}
		cbmFile.setSizeInBytes(lengthInBytes);
		// Each block has 254 bytes of data. An entry without data, at track 0, has no blocks, but other files have one.
		cbmFile.setSizeInBlocks(destTrack == 0 ? 0 : Math.max(1, (lengthInBytes + BLOCK_SIZE - 3) / (BLOCK_SIZE - 2)));
	}

	/**
	 * Get <code>Disk</code> instance of current image. This is used when saving to database.
	 * @return Disk
	 */
	public Disk getDisk() {
		var disk = new Disk();
		disk.setLabel(Utility.rinseCtrlChars(getBam().getDiskName()));
		disk.setImageType(imageFormat);
		disk.setErrors(errors);
		disk.setWarnings(warnings);
		for (int filenumber = 0; filenumber <= getFilesUsedCount() - 1;	filenumber++) {
			var cf =  getCbmFile(filenumber);
			if (cf != null) {
				disk.getDiskFiles().add(new DiskFile(this, cf, filenumber));
			}
		}
		return disk;
	}

	/**
	 * Return a string from a specified position on a block and having the specified length.
	 * @param track track
	 * @param sector sector
	 * @param pos position within block
	 * @param length the length of the returned string
	 * @return String, or null if outside of disk image.
	 */
	private String getStringFromBlock(int track, int sector, int pos, int length) {
		int dataPos = getSectorOffset(track, sector) + pos;
		if (dataPos + length < cbmDisk.length) {
			return new String(Arrays.copyOfRange(cbmDisk, dataPos, dataPos + length));
		} else {
			return null;
		}
	}

	private boolean checkCpmImageFormat() {
		String diskName = bam.getDiskName() != null ? bam.getDiskName().replace('\u00a0', ' ').trim() : null;
		if (!CPM_DISKNAME_1.equals(diskName) && !CPM_DISKNAME_2.equals(diskName)) {
			return false;
		}
		String diskId = bam.getDiskId() != null ? bam.getDiskId().replace('\u00a0', ' ').trim() : null;
		if (CPM_DISKID_GCR.equals(diskId)) {
			if ("CBM".equals(getStringFromBlock(1, 0, 0, 3))) {
				if (this instanceof D71 && (getCbmDiskValue(BLOCK_SIZE - 1) & 0xff) == 0xff) {
					feedbackStream.append("CP/M C128 double sided disk detected.\n");
					imageFormat = DiskImageType.D71_CPM;
					return true;
				} else if (this instanceof D64) {
					feedbackStream.append("CP/M C128 single sided disk detected.\n");
					imageFormat = DiskImageType.D64_CPM_C128;
					return true;
				}
			} else if (this instanceof D64 ) {
				feedbackStream.append("CP/M C64 single sided disk detected.\n");
				imageFormat = DiskImageType.D64_CPM_C64;
				return true;
			}
		} else if (this instanceof D81 && CPM_DISKID_1581.equals(diskId)) {
			feedbackStream.append("CP/M 3.5\" disk detected.\n");
			imageFormat = DiskImageType.D81_CPM;
			return true;
		}
		return false;
	}

	/** A GEOS info block: no next block, then an icon 3 bytes wide and 21 lines high, stored as 0x80 + 63 bytes */
	private static final int[] GEOS_INFO_BLOCK_START = { 0x00, 0xff, 0x03, 0x15, 0xbf };

	/** Checks a chain of blocks of a file, from its first block */
	@FunctionalInterface
	protected interface ChainValidator {
		void validate(int track, int sector, int fileNum);
	}

	/**
	 * Follow each file and check its blocks. Directory art isn't a file. A partition is reported with the track and
	 * sector of the file before it, or of the first block when it is first.
	 * @param bamEntry the blocks marked so far, which are the blocks of the header, BAM and directory
	 * @param firstBlock the block to report a partition at when it is the first file
	 * @param validator checks a chain of a file
	 */
	protected void validateFiles(Boolean[][] bamEntry, TrackSector firstBlock, ChainValidator validator) {
		var directoryBlocks = copyBlocks(bamEntry);
		var previous = firstBlock;
		for (int n = 0; n < getCbmFileSize(); n++) {
			var cf = getCbmFile(n);
			if (isDirectoryArt(cf, directoryBlocks)) {
				continue;
			}
			if (cf.getFileType() == FileType.CBM) {
				getValidationErrorList().add(ValidationError.Error.ERROR_PARTITIONS_UNSUPPORTED.getError(previous, cf.getName()));
				errors++;
			} else if (cf.getFileType() != FileType.DEL) {
				previous = new TrackSector(cf.getTrack(), cf.getSector());
				if (cf.getTrack() != 0) {
					validateFileChains(cf, n, validator);
				}
			}
		}
	}

	/**
	 * Check the chains of a file: its data, the side sectors of a REL file, and the info block and records of a GEOS
	 * file.
	 */
	protected void validateFileChains(CbmFile cf, int fileNum, ChainValidator validator) {
		validator.validate(cf.getTrack(), cf.getSector(), fileNum);
		if (cf.getFileType() == FileType.REL && cf.getRelTrack() != 0) {
			validator.validate(cf.getRelTrack(), cf.getRelSector(), fileNum);
		}
		for (var chain : getGeosChains(cf)) {
			validator.validate(chain.getTrack(), chain.getSector(), fileNum);
		}
	}

	/**
	 * Delete a file: its directory entry is scratched, and the blocks of its data, the side sectors of a REL file and
	 * the info block and records of a GEOS file are free.
	 * @param cbmFile the file
	 * @param dirEntryPos the position of its directory entry, or -1 when it wasn't found
	 */
	protected void scratchFile(CbmFile cbmFile, int dirEntryPos) {
		var fileType = cbmFile.getFileType();
		// The info block and VLIR records of a GEOS file, while the entry still has its type
		var geosChains = getGeosChains(cbmFile);
		cbmFile.setFileType(FileType.DEL);
		cbmFile.setFileScratched(true);
		if (dirEntryPos == -1) {
			feedbackStream.append("Error: Failed to delete ").append(cbmFile.getName());
			return;
		}
		setCbmDiskValue(dirEntryPos + 0x02, 0);
		freeBlocks(cbmFile.getTrack(), cbmFile.getSector());
		if (fileType == FileType.REL && cbmFile.getRelTrack() != 0) {
			freeBlocks(cbmFile.getRelTrack(), cbmFile.getRelSector());
		}
		for (var chain : geosChains) {
			freeBlocks(chain.getTrack(), chain.getSector());
		}
	}

	/**
	 * @param blocks the blocks marked so far in a validation
	 * @return a copy, to keep the blocks of the header, BAM and directory before the files are followed
	 */
	protected static Boolean[][] copyBlocks(Boolean[][] blocks) {
		return Arrays.stream(blocks).map(Boolean[]::clone).toArray(Boolean[][]::new);
	}

	/**
	 * Directory art, like a line of a drawing in the directory, has a directory entry which points at a block of the
	 * header, BAM or directory, often with 0 blocks. No file can start there, so it isn't followed as a file.
	 * @param cf a directory entry
	 * @param directoryBlocks the blocks of the header, BAM and directory, which are not null
	 * @return true when the entry starts in a block of the header, BAM or directory
	 */
	protected static boolean isDirectoryArt(CbmFile cf, Boolean[][] directoryBlocks) {
		int track = cf.getTrack();
		int sector = cf.getSector();
		return track > 0 && track < directoryBlocks.length && sector >= 0 && sector < directoryBlocks[track].length
				&& directoryBlocks[track][sector] != null;
	}

	/**
	 * A copy by a tool which doesn't know GEOS can keep the GEOS bytes of the entry without the info block, and then
	 * the file is only its chain.
	 * @param cf a directory entry
	 * @return true when the entry has a GEOS file type and an info block: one which ends its chain, and starts with
	 * the size of the icon
	 */
	public boolean isGeosFile(CbmFile cf) {
		var type = cf.getFileType();
		if (type != FileType.PRG && type != FileType.SEQ && type != FileType.USR || cf.getGeos(1) == 0 || cf.getRelTrack() == 0) {
			return false;
		}
		try {
			verifyTrackSector(cf.getRelTrack(), cf.getRelSector());
		} catch (CbmException e) {
			return false;
		}
		int info = getSectorOffset(cf.getRelTrack(), cf.getRelSector());
		for (int i = 0; i < GEOS_INFO_BLOCK_START.length; i++) {
			if (getCbmDiskValue(info + i) != GEOS_INFO_BLOCK_START[i]) {
				return false;
			}
		}
		return true;
	}

	/** The parts of a GEOS file which are not in the chain from its directory entry, to copy it to another image */
	public static final class GeosParts {
		/** The info block after its link */
		private final byte[] info;
		/** The index block of a VLIR file after its link, or null for a sequential file */
		private final byte[] index;
		/** The data of each record of a VLIR file, or null where the index has no record */
		private final byte[][] records;

		GeosParts(byte[] info, byte[] index, byte[][] records) {
			this.info = info;
			this.index = index;
			this.records = records;
		}

		byte[] getInfo() {
			return info;
		}

		byte[] getIndex() {
			return index;
		}

		byte[][] getRecords() {
			return records;
		}

		public boolean isVlir() {
			return index != null;
		}
	}

	/**
	 * @param cf a directory entry of this image
	 * @return the info block, and the index and records of a VLIR file, or null when it isn't a GEOS file
	 * @throws CbmException when a record can't be read
	 */
	public GeosParts getGeosParts(CbmFile cf) throws CbmException {
		if (!isGeosFile(cf)) {
			return null;
		}
		var info = getBlockContents(cf.getRelTrack(), cf.getRelSector());
		if (cf.getGeos(0) != 1) {
			return new GeosParts(info, null, null);
		}
		verifyTrackSector(cf.getTrack(), cf.getSector());
		var index = getBlockContents(cf.getTrack(), cf.getSector());
		var records = new byte[index.length / 2][];
		for (int i = 0; i < records.length; i++) {
			int track = index[i * 2] & 0xff;
			if (track != 0) {
				records[i] = getData(track, index[i * 2 + 1] & 0xff);
			}
		}
		return new GeosParts(info, index, records);
	}

	/**
	 * @param number the number of a directory entry
	 * @return the GEOS file as a CVT file, with its info block and the records of a VLIR file, or empty when it isn't
	 * a GEOS file
	 * @throws CbmException when it can't be read
	 */
	public Optional<byte[]> getCvtData(int number) throws CbmException {
		var cf = getCbmFile(number);
		var parts = cf != null ? getGeosParts(cf) : null;
		if (parts == null) {
			return Optional.empty();
		}
		return Optional.of(Cvt.toCvt(cf, parts.isVlir() ? new byte[0] : getFileData(number), parts));
	}

	/** A file as it is written to the local file system */
	public static final class ExportFile {
		/** The file name extension, without the dot, or null for the one of the file type */
		public final String extension;
		/** The data */
		public final byte[] data;

		ExportFile(String extension, byte[] data) {
			this.extension = extension;
			this.data = data;
		}
	}

	/**
	 * @param cf a directory entry of this image
	 * @return the file name extension of the container which a file is written in on the local file system, to keep
	 * what isn't in its data: {@link Cvt#EXTENSION} for a GEOS file, {@link P00#REL_EXTENSION} for a REL file with a
	 * record length, or null for other files, which are their data
	 */
	public String getExportFormat(CbmFile cf) {
		if (cf == null || cf instanceof CpmFile) {
			return null;
		} else if (isGeosFile(cf)) {
			return Cvt.EXTENSION;
		}
		return cf.getFileType() == FileType.REL && cf.getRecordLength() > 0 ? P00.REL_EXTENSION : null;
	}

	/**
	 * @param number the number of a directory entry
	 * @return the file as it is written to the local file system, in the container of {@link #getExportFormat}: a
	 * GEOS file as a CVT file, a REL file with a record length as a PC64 .R00 file, and other files as their data
	 * @throws CbmException when it can't be read
	 */
	public ExportFile getExportFile(int number) throws CbmException {
		var cf = getCbmFile(number);
		var format = getExportFormat(cf);
		if (Cvt.EXTENSION.equals(format)) {
			return new ExportFile(format, getCvtData(number).orElseThrow());
		}
		var data = getFileData(number);
		return new ExportFile(format, format != null ? P00.toP00(cf, data) : data);
	}

	/** @return the bytes of a block after its link */
	private byte[] getBlockContents(int track, int sector) {
		int pos = getSectorOffset(track, sector);
		return Arrays.copyOfRange(cbmDisk, pos + 2, pos + BLOCK_SIZE);
	}

	/**
	 * Save a file from another image. A GEOS or REL file gets new blocks of its own for what its directory entry
	 * points at, as those in the entry are blocks of the other image.
	 * @param source the image of the file
	 * @param sourceFile the directory entry in the source image
	 * @param copy the directory entry to save, a copy of the one in the source image, which may have a new name
	 * @param data the data of the file
	 * @return true when it was saved
	 * @throws CbmException when the source file can't be read
	 */
	public boolean saveCopy(DiskImage source, CbmFile sourceFile, CbmFile copy, byte[] data) throws CbmException {
		if (isCpmImage() || getImageFormat().hasLongNames()) {
			// CP/M, Amiga and MS-DOS disks have no GEOS or REL files: only the data is copied
			return saveFile(copy, true, data);
		}
		var geosParts = source.getGeosParts(sourceFile);
		if (geosParts != null) {
			return saveGeosFile(copy, data, geosParts);
		} else if (copy.getFileType() == FileType.REL && copy.getRecordLength() > 0) {
			// A REL file gets new side sectors, with where its data is in this image
			return saveRelFile(copy, data);
		}
		// GEOS bytes without an info block, or the side sectors of a REL file without a record length, would
		// point at a block of the other image
		copy.setRelTrack(0);
		copy.setRelSector(0);
		for (int i = 0; i < 7; i++) {
			copy.setGeos(i, 0);
		}
		return saveFile(copy, true, data);
	}

	/**
	 * Save a GEOS file from another image: its chain, or the records of a VLIR file with a new index block, and its
	 * info block. The entry gets the new blocks. When it can't be saved, the image is as it was.
	 * @param cbmFile the directory entry, with its GEOS bytes
	 * @param saveData the data of the chain of a sequential file, not used for a VLIR file
	 * @param parts the info block, and the index and records of a VLIR file
	 * @return true when it was saved
	 */
	public boolean saveGeosFile(CbmFile cbmFile, byte[] saveData, GeosParts parts) {
		if (isCpmImage()) {
			feedbackStream.append("saveGeosFile: Not yet implemented for CP/M format.\n");
			return false;
		}
		feedbackStream.append("saveGeosFile: '").append(cbmFile.getName()).append(parts.isVlir() ? "' (VLIR)\n" : "'\n");
		byte[] before = cbmDisk.clone();
		var first = parts.isVlir() ? saveVlirRecords(parts) : saveFileData(saveData);
		var info = first != null ? saveLastBlock(parts.info) : null;
		if (info != null) {
			cbmFile.setRelTrack(info.track);
			cbmFile.setRelSector(info.sector);
			if (addDirectoryEntry(cbmFile, first.track, first.sector, true, saveData.length)) {
				return true;
			}
		}
		cbmDisk = before;
		readBAM();
		feedbackStream.append("saveGeosFile: The image is as it was before the file.\n");
		return false;
	}

	/** Save each record, and an index block with where they are. @return the index block, or null when the disk is full */
	private TrackSector saveVlirRecords(GeosParts parts) {
		var index = parts.index.clone();
		for (int i = 0; i < parts.records.length; i++) {
			if (parts.records[i] != null) {
				var recordBlock = saveFileData(parts.records[i]);
				if (recordBlock == null) {
					return null;
				}
				index[i * 2] = (byte) recordBlock.track;
				index[i * 2 + 1] = (byte) recordBlock.sector;
			}
		}
		return saveLastBlock(index);
	}

	/**
	 * Save one full block which ends its chain, like a GEOS info or index block: the link 0/0xff and 254 bytes.
	 * @return the block, or null when the disk is full
	 */
	private TrackSector saveLastBlock(byte[] contents) {
		var block = saveFileData(new byte[BLOCK_SIZE - 2]);
		if (block != null) {
			writeBlock(block, 0, 0xff, contents);
		}
		return block;
	}

	/** Write the link and the 254 bytes after it into a block */
	private void writeBlock(TrackSector block, int nextTrack, int nextSector, byte[] contents) {
		int pos = getSectorOffset(block.track, block.sector);
		cbmDisk[pos] = (byte) nextTrack;
		cbmDisk[pos + 1] = (byte) nextSector;
		System.arraycopy(contents, 0, cbmDisk, pos + 2, BLOCK_SIZE - 2);
	}

	/** @return the blocks of a chain, from its first block */
	private List<TrackSector> getChainBlocks(TrackSector first) {
		var blocks = new ArrayList<TrackSector>();
		var guard = new HashSet<TrackSector>();
		var block = first;
		while (block.track != 0 && guard.add(block)) {
			blocks.add(block);
			int pos = getSectorOffset(block.track, block.sector);
			block = new TrackSector(getCbmDiskValue(pos), getCbmDiskValue(pos + 1));
		}
		return blocks;
	}

	/**
	 * @return true when the side sectors of a REL file start with a super side sector, with the first side sector
	 * of each group of 6, like DOS 2.7 and later do. Otherwise there are at most 6 side sectors.
	 */
	protected boolean hasSuperSideSectors() {
		return false;
	}

	/**
	 * Save a REL file from another image: its data, and new side sectors with where its data blocks are. The entry
	 * gets the new blocks. When it can't be saved, the image is as it was.
	 * @param cbmFile the directory entry, with the record length
	 * @param data the data of the file
	 * @return true when it was saved
	 */
	public boolean saveRelFile(CbmFile cbmFile, byte[] data) {
		if (isCpmImage()) {
			feedbackStream.append("saveRelFile: Not yet implemented for CP/M format.\n");
			return false;
		}
		feedbackStream.append("saveRelFile: '").append(cbmFile.getName()).append("' record length ").append(cbmFile.getRecordLength()).append('\n');
		byte[] before = cbmDisk.clone();
		var first = saveFileData(data);
		if (first != null) {
			var blocks = getChainBlocks(first);
			var sideSectors = saveSideSectors(blocks, cbmFile.getRecordLength());
			if (!sideSectors.isEmpty()) {
				cbmFile.setRelTrack(sideSectors.get(0).track);
				cbmFile.setRelSector(sideSectors.get(0).sector);
				cbmFile.setSizeInBlocks(blocks.size() + sideSectors.size());
				if (addDirectoryEntry(cbmFile, first.track, first.sector, true, data.length)) {
					return true;
				}
			}
		}
		cbmDisk = before;
		readBAM();
		feedbackStream.append("saveRelFile: The image is as it was before the file.\n");
		return false;
	}

	/**
	 * @param cbmFile the entry of a file from the file system or an archive, with the file type of its extension
	 * @param data its data
	 * @return true when it is a REL file without its record length, which a PC64 file (.r00) would have
	 */
	public static boolean needsRecordLength(CbmFile cbmFile, byte[] data) {
		return cbmFile.getFileType() == FileType.REL && data.length > 0 && !P00.isP00(data) && !Cvt.isCvt(data);
	}

	/**
	 * Guess the record length of the data of a REL file. DOS fills records which aren't written yet with $FF and
	 * zeros, so the length which has the most of them at its record boundaries, and no records of only zeros, is
	 * taken.
	 * @param data the data of the file
	 * @return the record length, or 0 when the data has no empty records to tell it by
	 */
	public static int guessRecordLength(byte[] data) {
		int best = 0;
		int bestScore = 0;
		for (int length = 2; length <= MAX_RECORD_LENGTH && length <= data.length; length++) {
			int score = data.length % length == 0 ? scoreRecordLength(data, length) : 0;
			if (score > bestScore) {
				best = length;
				bestScore = score;
			}
		}
		return best;
	}

	/** @return the empty records at the boundaries of the record length, less the records of only zeros */
	private static int scoreRecordLength(byte[] data, int length) {
		int score = 0;
		for (int pos = 0; pos < data.length; pos += length) {
			if (isZeros(data, pos + 1, length - 1)) {
				if ((data[pos] & 0xff) == 0xff) {
					score++;
				} else if (data[pos] == 0) {
					score--;
				}
			}
		}
		return score;
	}

	/** The largest record length of a REL file */
	public static final int MAX_RECORD_LENGTH = 254;

	private static boolean isZeros(byte[] data, int pos, int length) {
		for (int i = pos; i < pos + length; i++) {
			if (data[i] != 0) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Save a REL file from the file system or an archive, which has no record length of its own, with new side
	 * sectors. Its name is the one {@link #saveFile(CbmFile, boolean, byte[])} would give it.
	 * @param cbmFile the entry, with its name and the type REL
	 * @param data the data of the file
	 * @param recordLength the record length, 1 to 254
	 * @return true when it was saved. When it can't be saved, the image is as it was.
	 */
	public boolean saveImportedRelFile(CbmFile cbmFile, byte[] data, int recordLength) {
		var name = getSaveName(cbmFile, false, data);
		cbmFile.setName(name);
		cbmFile.setNameAsBytes(Utility.getPetsciiName(name));
		cbmFile.setFileType(FileType.REL);
		cbmFile.setFileScratched(false);
		cbmFile.setFileClosed(true);
		cbmFile.setRecordLength(recordLength);
		return saveRelFile(cbmFile, data);
	}

	/** Data blocks in a side sector */
	private static final int SIDE_SECTOR_BLOCKS = 120;
	/** Side sectors in a group, which each side sector of the group lists */
	private static final int SIDE_SECTOR_GROUP = 6;
	/** Groups in a super side sector */
	private static final int SIDE_SECTOR_GROUPS = 126;

	/**
	 * Save side sectors for the data blocks of a REL file. A super side sector, when the image has them, is first and
	 * has the first side sector of each group. All are in one chain.
	 * @return the blocks, the first of which the directory entry points at, or an empty list when they can't be saved
	 */
	private List<TrackSector> saveSideSectors(List<TrackSector> blocks, int recordLength) {
		boolean superSideSector = hasSuperSideSectors();
		int count = Math.max(1, (blocks.size() + SIDE_SECTOR_BLOCKS - 1) / SIDE_SECTOR_BLOCKS);
		if (count > (superSideSector ? SIDE_SECTOR_GROUPS * SIDE_SECTOR_GROUP : SIDE_SECTOR_GROUP)) {
			feedbackStream.append("saveRelFile: Too many data blocks for the side sectors: ").append(blocks.size()).append('\n');
			return List.of();
		}
		var saved = new ArrayList<TrackSector>();
		for (int i = 0; i < count + (superSideSector ? 1 : 0); i++) {
			var block = saveLastBlock(new byte[BLOCK_SIZE - 2]);
			if (block == null) {
				return List.of();
			}
			saved.add(block);
		}
		var sideSectors = superSideSector ? saved.subList(1, saved.size()) : saved;
		for (int k = 0; k < count; k++) {
			writeSideSector(sideSectors, k, blocks, recordLength);
		}
		if (superSideSector) {
			var contents = new byte[BLOCK_SIZE - 2];
			contents[0] = (byte) 0xfe;
			for (int g = 0; g * SIDE_SECTOR_GROUP < count; g++) {
				contents[1 + g * 2] = (byte) sideSectors.get(g * SIDE_SECTOR_GROUP).track;
				contents[2 + g * 2] = (byte) sideSectors.get(g * SIDE_SECTOR_GROUP).sector;
			}
			writeBlock(saved.get(0), sideSectors.get(0).track, sideSectors.get(0).sector, contents);
		}
		return saved;
	}

	/**
	 * Write a side sector: its number in its group of 6, the record length, the side sectors of its group, and up to
	 * 120 data blocks. The last one ends with the position of its last byte.
	 * @param sideSectors all side sectors of the file
	 * @param k the number of the side sector to write
	 */
	private void writeSideSector(List<TrackSector> sideSectors, int k, List<TrackSector> blocks, int recordLength) {
		// The contents after the link: byte 2 of the block is contents[0]
		var contents = new byte[BLOCK_SIZE - 2];
		contents[0] = (byte) (k % SIDE_SECTOR_GROUP);
		contents[1] = (byte) recordLength;
		int group = k / SIDE_SECTOR_GROUP * SIDE_SECTOR_GROUP;
		for (int j = 0; j < SIDE_SECTOR_GROUP && group + j < sideSectors.size(); j++) {
			contents[2 + j * 2] = (byte) sideSectors.get(group + j).track;
			contents[3 + j * 2] = (byte) sideSectors.get(group + j).sector;
		}
		int first = k * SIDE_SECTOR_BLOCKS;
		int pointers = Math.min(SIDE_SECTOR_BLOCKS, blocks.size() - first);
		for (int i = 0; i < pointers; i++) {
			contents[14 + i * 2] = (byte) blocks.get(first + i).track;
			contents[15 + i * 2] = (byte) blocks.get(first + i).sector;
		}
		if (k + 1 < sideSectors.size()) {
			writeBlock(sideSectors.get(k), sideSectors.get(k + 1).track, sideSectors.get(k + 1).sector, contents);
		} else {
			writeBlock(sideSectors.get(k), 0, 15 + pointers * 2, contents);
		}
	}

	/**
	 * A GEOS file has an info block, and a VLIR file has a chain for each record, listed in the index block which its
	 * directory entry points at. These are not in the chain from the directory entry.
	 * @param cf a directory entry
	 * @return the first blocks of the other chains of a GEOS file, or an empty list for other files
	 */
	protected List<TrackSector> getGeosChains(CbmFile cf) {
		var chains = new ArrayList<TrackSector>();
		if (!isGeosFile(cf)) {
			return chains;
		}
		chains.add(new TrackSector(cf.getRelTrack(), cf.getRelSector()));
		if (cf.getGeos(0) == 1) {
			try {
				verifyTrackSector(cf.getTrack(), cf.getSector());
			} catch (CbmException e) {
				// The chain from the directory entry is reported as outside the image
				return chains;
			}
			// The index block has a track and sector for each of 127 records. Track 0 is no record.
			int index = getSectorOffset(cf.getTrack(), cf.getSector());
			for (int i = 2; i < BLOCK_SIZE; i += 2) {
				int track = getCbmDiskValue(index + i);
				if (track != 0) {
					chains.add(new TrackSector(track, getCbmDiskValue(index + i + 1)));
				}
			}
		}
		return chains;
	}

	/**
	 * @return the block with the GEOS label, or null for image types which can't be GEOS disks
	 */
	protected TrackSector getGeosLabelBlock() {
		return null;
	}

	/**
	 * Checks, sets and return image format.
	 * @return image format
	 */
	public DiskImageType checkImageFormat() {
		if (checkCpmImageFormat()) {
			return imageFormat;
		}
		if (this instanceof D90) {
			imageFormat = cbmDisk.length == D90.D9060_SIZE ? DiskImageType.D90_9060 : DiskImageType.D90_9090;
		} else {
			// The first type of the class, before its CP/M types
			imageFormat = Arrays.stream(DiskImageType.values()).filter(t -> t.clazz == getClass()).findFirst().orElse(DiskImageType.UNDEFINED);
		}
		var label = getGeosLabelBlock();
		geosFormat = label != null && DOS_LABEL_GEOS.equals(getStringFromBlock(label.track, label.sector, 0xad, DOS_LABEL_GEOS.length()));
		if (geosFormat) {
			feedbackStream.append("GEOS formatted image detected.\n");
		}
		return imageFormat;
	}

	public DiskImageType getDiskImageType() {
		return imageFormat;
	}

	/**
	 * @return the uncompressed image data. Not a copy, so changes to it change the image.
	 */
	public byte[] getImageData() {
		return cbmDisk;
	}

	/**
	 * Write the files of the open partition to a new disk image of the same type, with the files in its root directory.
	 * Programs which can only reach the root directory of an image, like an emulator autostarting a file, can then use the files.
	 * @param file the new image file
	 * @return the new image
	 * @throws CbmException when the image could not be created, or a file could not be copied
	 */
	public DiskImage savePartitionAsImage(File file) throws CbmException {
		var partition = getCurrentPartition();
		if (partition == null) {
			throw new CbmException("No partition is open.");
		}
		var image = imageFormat.getInstance(feedbackStream);
		if (!image.saveNewImage(file, partition.getName(), getBam().getDiskId())) {
			throw new CbmException("Failed to create " + file);
		}
		image = getDiskImage(imageFormat, file, feedbackStream);
		if (image == null) {
			throw new CbmException("Failed to read " + file);
		}
		image.readBAM();
		image.readDirectory();
		for (var i = 0; i < getFilesUsedCount(); i++) {
			var source = getCbmFile(i);
			if (source == null || source.getFileType() == FileType.CBM) {
				continue;
			}
			if (!image.saveCopy(this, source, new CbmFile(source), getFileData(i))) {
				throw new CbmException("Failed to copy " + source.getName() + " to " + file);
			}
		}
		if (!image.save()) {
			throw new CbmException("Failed to write " + file);
		}
		return image;
	}

	/**
	 * Writes a image to file system, as a copy: the image is still saved to its own file.
	 * @param file the file
	 * @return true if successfully written
	 */
	public boolean saveAs(File file) {
		if (cbmDisk == null || file == null) {
			feedbackStream.append("No disk data. Nothing to write.\n");
			return false;
		}
		feedbackStream.append("writeImage: Trying to save ").append(compressed ? " compressed " : Utility.EMPTY).append(file).append("... \n");
		try {
			if (compressed) {
				Utility.writeGZippedFile(file, cbmDisk);
			} else {
				Utility.writeFile(file, cbmDisk);
			}
			return true;
		} catch (Exception e) {	//NOSONAR
			feedbackStream.append("Error: Could not write filedata.\n").append(e.getMessage()).append('\n');
			return false;
		}
	}

	/**
	 * Save a new image to its file, which it is saved to from then on, like after it is opened from it. Unlike
	 * {@link #saveAs(File)}, which writes a copy.
	 * @param file the file
	 * @return true if save was successful
	 */
	protected boolean saveNew(File file) {
		if (!saveAs(file)) {
			return false;
		}
		this.file = file;
		return true;
	}

	/**
	 * Save disk image to file
	 * @return true if save was successful
	 */
	public boolean save() {
		return saveAs(file);
	}

	/**
	 * Switch directory locations of two files to move one of them upwards and the other downwards in the listing.
	 * @param cbmFile1 cbm file 1
	 * @param cbmFile2 cbm file 2
	 */
	public void switchFileLocations(CbmFile cbmFile1, CbmFile cbmFile2) {
		if (!isCpmImage()) {
			feedbackStream.append("DiskImage.switchFileLocations: '"+cbmFile1.getName() + "'  '"+cbmFile2.getName()+"'\n");
			int tmpDirTrack = cbmFile2.getDirTrack();
			int tmpDirSector = cbmFile2.getDirSector();
			cbmFile2.setDirTrack(cbmFile1.getDirTrack());
			cbmFile2.setDirSector(cbmFile1.getDirSector());
			cbmFile1.setDirTrack(tmpDirTrack);
			cbmFile1.setDirSector(tmpDirSector);
			writeDirectoryEntry(cbmFile1, cbmFile2.getDirPosition());
			writeDirectoryEntry(cbmFile2, cbmFile1.getDirPosition());
		}
	}

	/**
	 * Determine if there's, at least, one free sector on a track.
	 * @param trackNumber the track number of sector to check.
	 * @return when true, there is at least one free sector on the track.
	 */
	protected boolean isTrackFree(int trackNumber) {
		readBAM();
		return bam.getFreeSectors(trackNumber) > 0;
	}

	/**
	 * Get byte from a position within disk image.
	 * @param position position
	 * @return data at position, or 0 if position is not within the size of image.
	 */
	protected int getCbmDiskValue(int position){
		try {
			return cbmDisk[ position ] & 0xff;
		} catch (ArrayIndexOutOfBoundsException e) {	// NOSONAR
			feedbackStream.append("Error: reading outside of image at position ").append(position).append('\n');
			return 0;
		}
	}

	/**
	 * Get byte from a block
	 * @param track the track
	 * @param sector the sector
	 * @param offset the offset within the block
	 * @return data at position, or 0 if position is not within the size of image.
	 */
	protected int getCbmDiskValue(int track, int sector, int offset){
		int pos = getSectorOffset(track, sector) + offset;
		try {
			return cbmDisk[ pos ] & 0xff;
		} catch (ArrayIndexOutOfBoundsException e) {	// NOSONAR
			feedbackStream.append("Error: reading outside of image at position ").append(pos).append('\n');
			return 0;
		}
	}

	/**
	 * Set a byte at a position on the disk image.
	 * @param position the position within disk image
	 * @param value value
	 */
	public void setCbmDiskValue(int position, int value){
		if (cbmDisk != null) {
			cbmDisk[position] = (byte) value;
		}
	}

	protected void setCbmDiskValue(int position, int...values) {
		int i = 0;
		for (int value : values) {
			cbmDisk[position + (i++)] = (byte) value;
		}
	}

	/**
	 * Set a byte at a position on the disk image.
	 * @param track the track
	 * @param sector the sector
	 * @param offset offset within block
	 * @param value value
	 */
	protected void setCbmDiskValue(int track, int sector, int  offset, int value){
		int pos = getSectorOffset(track, sector) + offset;
		if (cbmDisk != null) {
			cbmDisk[ pos] = (byte) value;
		}
	}

	/**
	 * @return max file number
	 */
	public int getFilesUsedCount() {
		return filesUsedCount;
	}

	/**
	 * @return maximum number of file entries which can be stored
	 */
	public int getFileCapacity() {
		// cbmFile has a spare entry, after the last one which can be used
		return fileCapacity >= 0 ? fileCapacity : cbmFile.size();
	}

	/**
	 * @param number file number
	 * @return cbm file
	 */
	public CbmFile getCbmFile(int number) {
		if (number < cbmFile.size() && number >= 0) {
			return cbmFile.get(number);
		} else {
			return null;
		}
	}

	/**
	 * @param number file number
	 * @param file cbm file
	 */
	public void setCbmFile(int number, CbmFile file) {
		cbmFile.set(number, file);
	}

	public int getCbmFileSize() {
		return cbmFile.size();
	}
	
	/**
	 * @return BAM
	 */
	public CbmBam getBam() {
		return bam;
	}

	public void setCompressed(boolean compressed) {
		this.compressed  = compressed;
	}

	public boolean isCompressed() {
		return compressed;
	}

	public DiskImageType getImageFormat() {
		return imageFormat;
	}

	public void setImageFormat(DiskImageType imageFormat) {
		this.imageFormat  = imageFormat;
	}

	/**
	 * @return the number of validation errors, or null if validation has not been performed.
	 */
	public Integer getErrors() {
		return this.errors;
	}
	public Integer getWarnings() {
		return warnings;
	}
	public List<ValidationError> getValidationErrorList() {
		return validationErrorList;
	}
	public static String getImageTypeName(DiskImageType imageType) {
		return imageType.id;
	}

	/**
	 * Get data on block.
	 * @param track track
	 * @param sector sector
	 * @return data from specified block
	 * @throws CbmException when error
	 */
	public byte[] getBlock(int track, int sector) throws CbmException {
		verifyTrackSector(track, sector);
		int pos = getSectorOffset(track, sector);
		return Arrays.copyOfRange(cbmDisk, pos, pos + getBlockSize());
	}

	/** @return the number of bytes of a block, like those of {@link #getBlock(int, int)} */
	public int getBlockSize() {
		return BLOCK_SIZE;
	}

	public void verifyTrackSector(int track, int sector) throws CbmException {
		if (track < 1 || track > getTrackCount()) {
			throw new CbmException("Track "+track+" is not valid.");
		} else if (sector < 0 || sector >= getMaxSectors(track)) {
			throw new BadSectorException("Invalid sector: ", track, sector);
		}
	}

	/**
	 * Lookup first file matching criteria.
	 * @param name the name of the file
	 * @param fileType the type of file to look up
	 * @return found file or null if nothing found.
	 */
	public CbmFile findFile(String name, FileType fileType) {
		if (name == null) {
			return null;
		}
		return cbmFile.stream()
				.filter(Objects::nonNull)
				.filter(f -> f.getFileType() == fileType)
				.filter(f -> f.getName().equals(name))
				.findAny().orElse(null);
	}

	/**
	 * @param name the name of a file
	 * @return the file in the directory with the name, of any type, or null when there is none
	 */
	public CbmFile findFile(String name) {
		return getFileEntries().filter(f -> f.getName().equals(name)).findFirst().orElse(null);
	}

	public Stream<CbmFile> getFileEntries() {
		return cbmFile.stream().filter(f -> f != null && f.getName() != null && !f.isFileScratched());
	}

	/**
	 * Fill sector in image with data. Pad with zeroes if saveData is smaller than BLOCK_SIZE - 2.
	 * @param track track number
	 * @param sector sector number
	 * @param dataPosition start filling sector at this position in saveData
	 * @param nextTrack next track
	 * @param nextSector next sector
	 * @param saveData data to fill sector with
	 */
	protected void fillSector(int track, int sector, int dataPosition, int nextTrack, int nextSector, byte[] saveData) {
		final int pos = getSectorOffset(track, sector);
		Arrays.fill(cbmDisk, pos + 0x02, pos + BLOCK_SIZE, (byte) 0);
		setCbmDiskValue(pos + 0x00, nextTrack);
		setCbmDiskValue(pos + 0x01, nextSector);
		for (int i = 0; i < (BLOCK_SIZE - 2); i++) {
			int value = saveData.length > dataPosition + i ? saveData[dataPosition + i] & 0xff : 0;
			setCbmDiskValue(pos + 0x02 + i, value);
		}
	}

	/**
	 * @return true if the image has a BAM which can be shown
	 */
	public boolean hasBam() {
		return true;
	}

	/**
	 * @return true if mounted image support directories (or partitions)
	 */
	public boolean supportsDirectories() {
		return false;
	}

	/**
	 * Create a directory (or partition)
	 * @param dirName name of directory to make
	 * @param size number of blocks of partition
	 * @param diskId the disk id
	 * @return the CbmFile for the new partition
	 * @throws CbmException if partition could not be created
	 */
	public CbmFile makedir(String dirName, int size, String diskId) throws CbmException {
		throw new CbmException("Image does not support directories/partitions.");
	}

	/**
	 * @param column a column in the BAM table, where column 0 is the track number
	 * @return the sector which the column shows
	 */
	public int getSectorForColumn(int column) {
		return column - 1 + getFirstSector();
	}

	public String getSectorTitle(int i) {
		return Integer.toString(getSectorForColumn(i));
	}

	/**
	 * Read the entries of a directory sector. Files after the limit are all read into the last place.
	 * @param dataPosition the position of the sector
	 * @param filenumber the number of files before it
	 * @param dirPosition the position in the directory of its first entry
	 * @param maxNumFiles the most files the directory can have
	 * @return the number of files after it, or more than maxNumFiles when there are too many
	 */
	private int readDirSector(int dataPosition, int filenumber, int dirPosition, int maxNumFiles) {
		int number = filenumber;
		boolean limitReached = false;
		for (int i = 0; i < DIR_ENTRIES_PER_SECTOR; i ++) {
			cbmFile.set(number, new CbmFile(cbmDisk, dataPosition + i * DIR_ENTRY_SIZE));
			if (!getCbmFile(number).isFileScratched()) {
				getCbmFile(number).setDirPosition(dirPosition + i);
				if (number < maxNumFiles) {
					number++;
				} else {
					limitReached = true;
				}
			}
		}
		return limitReached ? maxNumFiles + 1 : number;
	}

	/**
	 * Read file entries from a chain of disk blocks
	 * @param dirTrack track of first directory block
	 * @param dirSector sector of first directory block
	 * @param maxNumFiles maximum number of files supported by this image
	 */
	protected void readDirectory(final int dirTrack, final int dirSector, final int maxNumFiles) {
		int track = dirTrack;
		int sector = dirSector;
		int filenumber = 0;
		var guard = new CyclicGuard<TrackSector>();
		try {
			boolean fileLimitReached = false;
			int dirPosition = 0;
			// The directory ends at a link to track 0. The sector is usually 0xff, but not always.
			do {
				verifyTrackSector(track, sector);
				if (!guard.addSilent(new TrackSector(track, sector))) {
					feedbackStream.append("Error: Directory sector ").append(track).append('/').append(sector).append(" is already read.\n");
					break;
				}
				int dataPosition = getSectorOffset(track, sector);
				int next = readDirSector(dataPosition, filenumber, dirPosition, maxNumFiles);
				// Too many files in directory check
				fileLimitReached = next > maxNumFiles;
				filenumber = Math.min(next, maxNumFiles);
				dirPosition += DIR_ENTRIES_PER_SECTOR;
				track = getCbmDiskValue(dataPosition + 0);
				sector = getCbmDiskValue(dataPosition + 1);
			} while (track != 0 && !fileLimitReached);
			if (fileLimitReached) {
				feedbackStream.append("Error: Too many entries in directory (more than ").append(maxNumFiles).append(")!\n");
			}
		} catch (ArrayIndexOutOfBoundsException | CbmException e) { //NOSONAR
			feedbackStream.append("Error: Sector ").append(track).append('/').append(sector).append(" is outside of image.\n");
		}
		// Keep the files read before an error
		filesUsedCount = filenumber;
	}

	public abstract TrackSector getSector(int offset);

	public int size() {
		return cbmDisk != null ? cbmDisk.length : -1;
	}
	
	/**
	 * Get the current parent entry.
	 * @return the current parent or NULL when not supported.
	 */
	public CbmFile getParent() {
		// default no parent
		return null;
	}

	/**
	 * @param partition a partition
	 * @return the partition which it is in, or null when it is in the root or partitions are not supported
	 */
	public CbmFile getOuterPartition(CbmFile partition) {
		return null;
	}

	/**
	 * Set current parent entry. NULL if not supported or root entry.
	 * @param parent
	 */
	public void setParent(CbmFile parent) {
		// default, ignored and no parent support
	}

	public byte[] getData(int track, int sector) throws CbmException {
		var out = new ByteArrayOutputStream();
		if (track == 0) {
			// A file without any blocks
			return out.toByteArray();
		}
		var guard = new CyclicGuard<TrackSector>();
		var ts = new TrackSector(track,sector);
		do {
			if (ts.track > getTrackCount()) {
				throw new CbmException("Track " + ts.track + " outside of image.");
			}
			int blockPos = getSectorOffset(ts.track, ts.sector);
			int nextTrack  = getCbmDiskValue(blockPos + 0x00);
			int nextSector = getCbmDiskValue(blockPos + 0x01);
			feedbackStream.append(ts.track).append('/').append(ts.sector).append(Utility.SPACE);
			if (nextTrack > 0) {
				out.write(cbmDisk, blockPos + 2, BLOCK_SIZE - 2);
			} else {
				feedbackStream.append("\nRemaining bytes: ").append(nextSector).append('\n');
				// The position of the last byte used in the block. 0 is read as a full block, like VICE does, and 1 as no data.
				int lastByte = nextSector == 0 ? BLOCK_SIZE - 1 : nextSector;
				out.write(cbmDisk, blockPos + 2, Math.max(0, lastByte - 1));
			}
			if (!guard.addSilent(ts)) {
				throw new CbmException("Cyclic error. Sector " + ts + " already seen. "+guard);
			}
			ts = new TrackSector(nextTrack, nextSector);
		} while (ts.track != 0);
		return out.toByteArray();
	}

	protected void freeBlocks(int track, int sector) {
		var guard = new CyclicGuard<TrackSector>();
		while (track != 0) {
			if (!isNextInChain(guard, track, sector)) {
				// Damaged: the blocks up to here are free, and the rest can't be known to belong to the file
				feedbackStream.append("freeBlocks: The chain ends at the bad or repeated block ").append(track).append('/').append(sector).append('\n');
				return;
			}
			int tmpTrack = getCbmDiskValue(track, sector, 0);
			int tmpSector = getCbmDiskValue(track, sector, 1);
			markSectorFree(track, sector);
			track = tmpTrack;
			sector = tmpSector;
		}
	}

	/**
	 * @param guard the blocks seen so far in the chain
	 * @return true when the block is in the image and hasn't been seen before, which also adds it to the blocks seen
	 */
	protected boolean isNextInChain(CyclicGuard<TrackSector> guard, int track, int sector) {
		try {
			verifyTrackSector(track, sector);
		} catch (CbmException e) {
			return false;
		}
		return guard.addSilent(new TrackSector(track, sector));
	}
}
