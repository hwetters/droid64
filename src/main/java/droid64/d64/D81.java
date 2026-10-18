package droid64.d64;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import droid64.gui.BAMPanel.BamState;
import droid64.gui.BAMPanel.BamTrack;
import droid64.gui.StringOutputStream;

/**<pre style='font-family:sans-serif;'>
 * Created on 2015-Oct-15
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2015 Henrik Wetterström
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
 * @author Henrik
 * </pre>
 */
public class D81 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Finds the blocks for files outside partitions, like the 1581 */
	private final BlockAllocator allocator = new BlockAllocator(this, BAM_TRACK, -1, DIR_TRACK, TRACK_COUNT, C1581_INTERLEAVE);
	/** Track of disk header block */
	protected static final int HEADER_TRACK	= 40;
	/** Sector of disk header block */
	protected static final int HEADER_SECT	= 0;
	/** Max number of directory entries in image : (40 - 3) * 8 = 296 */
	protected static final int FILE_NUMBER_LIMIT = 296;
	/** The normal size of a D81 image (80 * 40  * 256) */
	private static final int D81_SIZE = 819200;
	/** Number of sectors per track (40) */
	private static final int TRACK_SECTORS	= 40;
	/** Any sector of the directory track can have a directory block */
	private static final int[] DIR_SECTORS = IntStream.range(0, TRACK_SECTORS).toArray();
	/** Number of tracks (80) of image */
	private static final int TRACK_COUNT	= 80;
	/** Track of BAM block 1 and BAM block 2 */
	private static final int BAM_TRACK	    = 40;
	/** Sector of BAM block 1 (40/1) */
	private static final int BAM_SECT_1	    = 1;
	/** Sector of BAM block 2 (40/2) */
	private static final int BAM_SECT_2	    = 2;
	/** Track of first directory block */
	private static final int DIR_TRACK		= 40;
	/** Sector of first directory block (40/3) */
	private static final int DIR_SECT		= 3;
	/** 1 byte for free sectors on track, and one bit per sector (5 bytes / 40 bits) */
	private static final int BYTES_PER_BAM_TRACK = 6;
	/** Blocks per CP/M allocation unit (8 * 256 = 2048). */
	private static final int BLOCKS_PER_ALLOC_UNIT = 8;
	/** The allocation units of 2 kB of C128 CP/M on a 1581 disk, like its disk parameter block (DSM 394) */
	private static final int CPM_ALLOC_UNITS = 395;
	/** Track number of first track (may be above one for sub directories on 1581 disks) */
	private static final int FIRST_TRACK    = 1;
	/** Currently open partition, or NULL if root */
	private CbmFile parent = null;
	/** Maps track to the CbmFile for partition. Note: partitions may contain partitions. */
	private Map<Integer,CbmFile> partMap = new HashMap<>();

	/** Constructor
	 * @param imageFormat
	 * @param consoleStream the stream for errors
	 */
	public D81(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_TRACK);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	public D81(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_TRACK);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return TRACK_SECTORS;
	}

	@Override
	public int getBlocksFree() {
		if (cbmDisk != null) {
			// The tracks of the root or the open partition, not those of the partitions in it
			return IntStream.rangeClosed(FIRST_TRACK, getTrackCount()).filter(t -> t != DIR_TRACK && isTrackInCurrentDirectory(t))
					.map(bam::getFreeSectors).reduce(Integer::sum).orElse(0);
		}
		return 0;
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_TRACK);
		return readImage(file, DiskImageType.D81);
	}

	@Override
	public void readBAM() {
		int headerOffset = getSectorOffset(HEADER_TRACK, HEADER_SECT);
		int bamOffset1 = getSectorOffset(BAM_TRACK, BAM_SECT_1) + 0x10;
		int bamOffset2 = getSectorOffset(BAM_TRACK, BAM_SECT_2) + 0x10;
		bam.setDiskName(Utility.EMPTY);
		bam.setDiskId(Utility.EMPTY);
		bam.setDiskDosType(getCbmDiskValue(headerOffset + 2 ));
		for (int track = 1; track <= TRACK_COUNT; track ++) {
			int bamOffset = ((track-1) < 40 ? bamOffset1 : bamOffset2 ) + ((track-1) % 40) * BYTES_PER_BAM_TRACK;
			bam.setFreeSectors(track, (byte) getCbmDiskValue(bamOffset));
			for (int cnt = 1; cnt < BYTES_PER_BAM_TRACK; cnt ++) {
				bam.setTrackBits(track, cnt, (byte) getCbmDiskValue(bamOffset + cnt));
			}
		}
		bam.setDiskName(Utility.getCbmString(cbmDisk, headerOffset + 0x04, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, headerOffset + 0x16, DISK_ID_LENGTH));
		checkImageFormat();
		partMap.values().stream().distinct().forEach(cf -> readBAM(cf.getTrack(), cf.getSizeInBlocks()/TRACK_SECTORS));
	}

	/**
	 * Read BAM from partition
	 * @param track
	 * @param numTracks
	 */
	private void readBAM(final int track, int numTracks) {
		feedbackStream.append("readBAM: track=").append(track).append(" numTracks=").append(numTracks).append('\n');
		final int headerOffset = getSectorOffset(track, 0);
		final int bamOffset1 = getSectorOffset(track, 1) + 0x10;
		final int bamOffset2 = getSectorOffset(track, 2) + 0x10;
		final int bamTrack = Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(BAM_TRACK);

		if (bamTrack == track) {
			bam.setDiskName(Utility.EMPTY);
			bam.setDiskId(Utility.EMPTY);
			bam.setDiskDosType(getCbmDiskValue(headerOffset + 2 ));
			bam.setDiskName(Utility.getCbmString(cbmDisk, headerOffset + 0x04, DISK_NAME_LENGTH));
			bam.setDiskId(Utility.getCbmString(cbmDisk, headerOffset + 0x16, DISK_ID_LENGTH));
		}
		for (int t = track; t < track+numTracks && t <= TRACK_COUNT; t++) {
			int bamOffset = (t<=40 ? bamOffset1 : bamOffset2) + ((t - 1) % 40) * BYTES_PER_BAM_TRACK;
			bam.setFreeSectors(t, (byte) getCbmDiskValue(bamOffset));
			for (int cnt = 1; cnt < BYTES_PER_BAM_TRACK; cnt ++) {
				bam.setTrackBits(t, cnt, (byte) getCbmDiskValue(bamOffset + cnt));
			}
		}
	}

	@Override
	public BamTrack[] getBamTable() {
		var bamEntry = new BamTrack[TRACK_COUNT];
		IntStream.range(0, TRACK_COUNT).forEach(trk -> {
			bamEntry[trk] = new BamTrack(trk + getFirstTrack(), TRACK_SECTORS + 1);
			Arrays.fill(bamEntry[trk].bam, BamState.INVALID);
		});
		for (int trk = 1; trk <= TRACK_COUNT; trk++) {
			int bitCounter = 1;
			for (int cnt = 1; cnt < BYTES_PER_BAM_TRACK; cnt++) {
				for (int bit = 0; bit < 8; bit++) {
					if (bitCounter > getMaxSectors(trk)) {
						break;
					} else if ((getBam().getTrackBits(trk, cnt) & DiskImage.BYTE_BIT_MASKS[bit]) == 0) {
						bamEntry[trk-1].bam[bitCounter++] = BamState.USED;
					} else {
						bamEntry[trk-1].bam[bitCounter++] = BamState.FREE;
					}
				}
			}
		}
		return bamEntry;
	}

	@Override
	public void readDirectory() {
		if (isCpmImage()) {
			readCpmDirectory(D81Constants.C1581_DIR_TRACK, D81Constants.C1581_DIR_SECTORS, true);
		} else {
			// In a partition, its own blocks are validated against its own BAM
			int dirTrack = Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(DIR_TRACK);
			readDirectory(dirTrack, DIR_SECT, parent != null, parent != null ? parent.getSizeInBlocks() : 0);
			getEntriesRead().forEach(this::addPartition);
			feedbackStream.append("partTracks: ").append(partMap.keySet().stream().sorted(Integer::compareTo).map(String::valueOf).collect(Collectors.joining(","))).append('\n');
		}
	}

	/**
	 * Remember the tracks of a partition, and read its BAM. A partition must start on sector 0, must not cross the BAM
	 * track, and must be at least 3 tracks.
	 * @param cf a directory entry, which is a partition when its type is CBM
	 */
	private void addPartition(CbmFile cf) {
		if (cf == null || cf.getFileType() != FileType.CBM) {
			return;
		}
		int numTrk = cf.getSizeInBlocks() / TRACK_SECTORS;
		int trk = cf.getTrack();
		if (isPartition(trk, cf.getSector(), cf.getSizeInBlocks())) {
			for (int t=trk; t < trk + numTrk; t++) {
				partMap.put(t, cf);
			}
			readBAM(trk, numTrk);
		}
	}

	/** Read normal Commodore directory structure */
	private void readDirectory(final int dirTrack, final int dirSector, boolean isPartition, int partitionSectorCount) {
		readDirectory(dirTrack, dirSector, FILE_NUMBER_LIMIT);
		validate(dirTrack, dirSector, isPartition, partitionSectorCount, null);
	}

	/**
	 * Read D81 partition
	 * @param track track
	 * @param sector sector
	 * @param numBlocks number of blocks
	 * @throws CbmException in case of errors
	 */
	@Override
	public void readPartition(int track, int sector, int numBlocks) throws CbmException {
		if (!isPartition(track, sector, numBlocks)) {
			feedbackStream.append("readPartition: No sub directory partition").append('\n');
			parent = null;
			return;
		}
		int dirTrack = cbmDisk[getSectorOffset(track, sector) + 0x00] & 0x0ff;
		int dirSector = cbmDisk[getSectorOffset(track, sector) + 0x01] & 0x0ff;
		feedbackStream.append("readPartition: ").append(dirTrack).append('/').append(dirSector).append('\n');
		readDirectory(dirTrack, dirSector, true, numBlocks);
		parent = partMap.get(track);
		readBAM(track, numBlocks / TRACK_SECTORS);
		// The partitions in it, so they can be opened from it
		getEntriesRead().forEach(this::addPartition);
	}

	@Override
	public boolean isPartition(CbmFile file) {
		return file != null && file.getFileType() == FileType.CBM && isPartition(file.getTrack(), file.getSector(), file.getSizeInBlocks());
	}

	/**
	 * @return true when the blocks can be a sub-directory partition: from the start of a track, at least 3 tracks, all
	 * of them below the BAM track or above it, in the image
	 */
	private static boolean isPartition(int track, int sector, int numBlocks) {
		int tracks = numBlocks / TRACK_SECTORS;
		return track >= FIRST_TRACK && sector == 0 && tracks >= 3
				&& (track < BAM_TRACK && track + tracks <= BAM_TRACK || track > BAM_TRACK && track + tracks <= TRACK_COUNT + 1);
	}

	/** @return the entries read from the open directory, not those after them from a directory read before */
	private java.util.stream.Stream<CbmFile> getEntriesRead() {
		return IntStream.range(0, Math.min(filesUsedCount, getCbmFileSize())).mapToObj(this::getCbmFile)
				.filter(cf -> cf != null && !cf.isFileScratched());
	}

	/**
	 * @param partition a partition
	 * @return the partition which it is in, or null when it is in the root: the smallest other partition with all its
	 * tracks
	 */
	@Override
	public CbmFile getOuterPartition(CbmFile partition) {
		if (partition == null) {
			return null;
		}
		int first = partition.getTrack();
		int end = first + partition.getSizeInBlocks() / TRACK_SECTORS;
		return partMap.values().stream().distinct()
				.filter(p -> p.getTrack() != first && p.getTrack() <= first && p.getTrack() + p.getSizeInBlocks() / TRACK_SECTORS >= end)
				.min(java.util.Comparator.comparingInt(CbmFile::getSizeInBlocks)).orElse(null);
	}

	/**
	 * Get partition for track
	 * @param track
	 * @return the partition or NULL if not found
	 */
	public CbmFile getPartitionFile(int track) {
		return partMap.get(track);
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

	@Override
	public void setCurrentPartition(CbmFile partition) {
		if (partition == null) {
			parent = null;
			readBAM();
			readDirectory();
		} else {
			try {
				// A partition in partitions: they are opened first, from the outermost, as each one has the tracks of
				// the partitions in it. It stops when a partition doesn't have it.
				var owner = partMap.get(partition.getTrack());
				while (owner != null && owner.getTrack() != partition.getTrack()) {
					readPartition(owner.getTrack(), owner.getSector(), owner.getSizeInBlocks());
					var next = partMap.get(partition.getTrack());
					owner = next != owner ? next : null;
				}
				readPartition(partition.getTrack(), partition.getSector(), partition.getSizeInBlocks());
			} catch (CbmException e) {
				feedbackStream.append("setCurrentPartition: " + e.getMessage());
			}
		}
	}

	@Override
	public void setParent(CbmFile parent) {
		this.parent = Optional.ofNullable(parent)
				.map(p -> partMap.get(p.getTrack())).orElse(null);
	}

	/**
	 * Read a file on a CP/M disk, from its allocation units.
	 */
	/** @return the position of a CP/M allocation unit in the image */
	private static int getCpmAllocUnitOffset(int allocUnit) {
		if (allocUnit < 195) {
			// (39 * TRACK_SECTORS * BLOCK_SIZE) / (BLOCKS_PER_ALLOC_UNIT * BLOCK_SIZE) = 195
			return allocUnit * BLOCKS_PER_ALLOC_UNIT * BLOCK_SIZE;
		}
		// After the directory track
		return (allocUnit * BLOCKS_PER_ALLOC_UNIT * BLOCK_SIZE) + (20*BLOCK_SIZE);
	}

	@Override
	protected CpmDirectory.Layout getCpmLayout() {
		return isCpmImage() ? new CpmDirectory.Layout(D81Constants.C1581_DIR_TRACK, D81Constants.C1581_DIR_SECTORS, true, BLOCKS_PER_ALLOC_UNIT, CPM_ALLOC_UNITS) : null;
	}

	@Override
	protected int getCpmBlockOffset(int allocUnit, int block) {
		int pos = getCpmAllocUnitOffset(allocUnit) + block * BLOCK_SIZE;
		return pos + BLOCK_SIZE <= cbmDisk.length ? pos : -1;
	}

	@Override
	protected TrackSector getCpmAllocUnitStart(int allocUnit) {
		int pos = getCpmAllocUnitOffset(allocUnit);
		return pos + BLOCKS_PER_ALLOC_UNIT * BLOCK_SIZE <= cbmDisk.length ? getSector(pos) : null;
	}

	@Override
	protected byte[] getCpmFileData(int number) throws CbmException {
		feedbackStream.append("getFileData: CP/M mode.\n");
		if (!(getCbmFile(number) instanceof CpmFile)) {
			throw new CbmException("Unknown CP/M format.");
		}
		CpmFile cpm = (CpmFile)getCbmFile(number);
		int dstPos = 0;
		var data = new byte[ cpm.getRecordCount() * CPM_RECORD_SIZE ];
		for (Integer au : cpm.getAllocList()) {
			int srcPos = getCpmAllocUnitOffset(au);
			int count = Math.min(BLOCKS_PER_ALLOC_UNIT * BLOCK_SIZE, data.length - dstPos);
			if (srcPos + count > cbmDisk.length) {
				throw new CbmException("Allocation unit " + au + " is outside the disk.\n");
			}
			System.arraycopy(cbmDisk, srcPos, data, dstPos, count);
			dstPos += count;
		}
		return data;
	}

	/**
	 * Create a CP/M disk like CP/M formats it: all blocks are used in the BAM, so Commodore DOS doesn't write into the CP/M area,
	 * and the CP/M directory is on track 1.
	 */
	private boolean saveNewCpmImage(File file) {
		final int hdrOffset = getSectorOffset(HEADER_TRACK, HEADER_SECT);
		cbmDisk[hdrOffset + 0x00] = HEADER_TRACK;
		cbmDisk[hdrOffset + 0x01] = 3;
		cbmDisk[hdrOffset + 0x02] = 'D';
		Utility.setPaddedString(cbmDisk, hdrOffset + 0x04, CPM_DISKNAME_1, DISK_NAME_LENGTH + 2);
		Utility.setPaddedString(cbmDisk, hdrOffset + 0x16, CPM_DISKID_1581.replace(' ', '\u00a0'), DISK_ID_LENGTH + 2);
		for (int sect : new int[] { BAM_SECT_1, BAM_SECT_2 }) {
			int bamOffset = getSectorOffset(BAM_TRACK, sect);
			cbmDisk[bamOffset + 0x00] = (byte) (sect == BAM_SECT_1 ? BAM_TRACK : 0);
			cbmDisk[bamOffset + 0x01] = (byte) (sect == BAM_SECT_1 ? BAM_SECT_2 : 0xff);
			cbmDisk[bamOffset + 0x02] = 'D';
			cbmDisk[bamOffset + 0x03] = (byte) ~'D';
			cbmDisk[bamOffset + 0x04] = '8';
			cbmDisk[bamOffset + 0x05] = '0';
			cbmDisk[bamOffset + 0x06] = 0x40;
			cbmDisk[bamOffset + 0x07] = (byte) 0x80;
		}
		writeEmptyCpmDirectory(D81Constants.C1581_DIR_TRACK, D81Constants.C1581_DIR_SECTORS);
		return saveNew(file);
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		feedbackStream.append("setDiskName('").append(newDiskName).append("', '").append(newDiskID).append("')\n");
		int bam1Offset = getSectorOffset(BAM_TRACK, BAM_SECT_1);
		int bam2Offset = getSectorOffset(BAM_TRACK, BAM_SECT_2);
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x04, newDiskName, DISK_NAME_LENGTH);
		// Shifted spaces between the disk name and the ID
		Utility.setPaddedString(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x14, Utility.EMPTY, 2);
		char id0 = newDiskID.isEmpty() ? '\u0240' : newDiskID.charAt(0);
		char id1 = newDiskID.length() > 1 ? newDiskID.charAt(1) : '\u0240';
		setCbmDiskValue(bam1Offset + 0x04, id0);
		setCbmDiskValue(bam1Offset + 0x05, id1);
		setCbmDiskValue(bam2Offset + 0x04, id0);
		setCbmDiskValue(bam2Offset + 0x05, id1);
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x16, getHeaderId(newDiskID), DISK_ID_LENGTH);
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		final int hdrOffset = getSectorOffset(HEADER_TRACK, HEADER_SECT);
		final int dirOffset = getSectorOffset(DIR_TRACK, DIR_SECT);
		cbmDisk = new byte[D81_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		if (isCpmImage()) {
			return saveNewCpmImage(file);
		}
		setCbmDiskValue( hdrOffset + 0x00,	40);
		setCbmDiskValue( hdrOffset + 0x01,	3);
		setCbmDiskValue( hdrOffset + 0x02,	0x44);
		setCbmDiskValue( hdrOffset + 0x18,	Utility.BLANK);
		setCbmDiskValue( hdrOffset + 0x19,	0x32);
		setCbmDiskValue( hdrOffset + 0x1a,	0x44);
		setCbmDiskValue( hdrOffset + 0x1b,	Utility.BLANK);
		setCbmDiskValue( hdrOffset + 0x1c,	Utility.BLANK);
		setCbmDiskValue( dirOffset + 0x01,	-1);	// next sector on first dir sector
		final int bamOffset1 = getSectorOffset(BAM_TRACK, BAM_SECT_1);
		final int bamOffset2 = getSectorOffset(BAM_TRACK, BAM_SECT_2);
		Utility.copyBytes(D81Constants.EMPTY_BAM1, cbmDisk, 0x00000, bamOffset1, D81Constants.EMPTY_BAM1.length);
		Utility.copyBytes(D81Constants.EMPTY_BAM2, cbmDisk, 0x00000, bamOffset2, D81Constants.EMPTY_BAM2.length);
		setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
		return saveNew(file);
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return ((track - 1) * TRACK_SECTORS + sector) * BLOCK_SIZE;
	}

	@Override
	public int getTrackCount() {
		return TRACK_COUNT;
	}

	@Override
	public int getMaxSectorCount() {
		return TRACK_SECTORS;
	}

	@Override
	protected TrackSector getGeosLabelBlock() {
		return new TrackSector(HEADER_TRACK, HEADER_SECT);
	}

	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		readDirectoryBeforeValidation();
		getValidationErrorList().clear();
		if (isCpmImage()) {
			return validateCpm(D81Constants.C1581_DIR_SECTORS.length / BLOCKS_PER_ALLOC_UNIT);
		}
		if (parent != null) {
			// The open partition, with its own BAM
			return validate(parent.getTrack(), DIR_SECT, true, parent.getSizeInBlocks(), repairList);
		}
		return validate(DIR_TRACK, DIR_SECT, false, 0, repairList);
	}

	/**
	 * Validate disk image
	 * @param dirTrack directory track
	 * @param dirSector directory sector
	 * @param isPartition if i is a C1581 partition
	 * @param partitionSectorCount size of partition is if it a partition.
	 * @param repairList the errors to repair in the BAM, or null to only report them
	 * @return number of validation errors
	 */
	private Integer validate(final int dirTrack, final int dirSector, boolean isPartition, int partitionSectorCount, List<ValidationError.Error> repairList) {
		feedbackStream.append("validate: D81 dirSector ").append(dirTrack).append('/').append(dirSector).append(isPartition ? " partition " : Utility.SPACE);
		// init to null
		var bamEntry = new Boolean[getTrackCount() + 1][getMaxSectorCount()];
		for (int trk = 0; trk < bamEntry.length; trk++) {
			Arrays.fill(bamEntry[trk], null);
		}
		// read all the chains of BAM/directory blocks. Mark each block as used and also check that
		// the block is not already marked as used. It would mean a block is referred to twice.
		// first check the chain of directory blocks.
		errors = 0;
		warnings = 0;
		// The header and the two BAM sectors are used, without a file
		for (int sec = 0; sec <= BAM_SECT_2; sec++) {
			bamEntry[dirTrack][sec] = Boolean.FALSE;
		}
		validateDirEntries(dirTrack, dirSector, bamEntry);
		validateFiles(bamEntry);
		// iterate BAM and verify used blocks is matching what we got when following data chains above.
		if (isPartition) {
			validatePartitionBam(dirTrack, partitionSectorCount, bamEntry, repairList);
		} else {
			for (int trk = 1; trk <= getTrackCount(); trk++) {
				for (int sec = 0; sec < getMaxSectors(trk); sec++) {
					validateBam(Boolean.valueOf(isSectorFree(trk,sec)), bamEntry[trk][sec], trk, sec, repairList);
				}
				validateFreeCount(BAM_TRACK, trk, repairList);
			}
		}
		return errors + warnings;
	}

	/**
	 * Follow each file and check its data blocks. A partition uses all its blocks, from its first one.
	 */
	private void validateFiles(Boolean[][] bamEntry) {
		// Blocks of the header, BAM and directory, before files are followed
		var directoryBlocks = copyBlocks(bamEntry);
		// The list can have entries after the ones read, like from the root when a partition with fewer is opened
		for (int n=0; n < Math.min(filesUsedCount, getCbmFileSize()); n++) {
			var cf = getCbmFile(n);
			if (isDirectoryArt(cf, directoryBlocks)) {
				continue;
			}
			if (cf.getFileType() == FileType.CBM) {
				validatePartitionBlocks(cf, bamEntry);
			} else if (cf.getFileType() != FileType.DEL && cf.getTrack() != 0) {
				validateFileChains(cf, n, (t, s, fileNum) -> validateFileData(t, s, bamEntry, fileNum));
			}
		}
	}

	/**
	 * Mark the blocks of a partition as used. A block which something else uses is an error.
	 */
	private void validatePartitionBlocks(CbmFile partition, Boolean[][] bamEntry) {
		int track = partition.getTrack();
		int sector = partition.getSector();
		int blocks = partition.getSizeInBlocks();
		for (int i=0; i<blocks; i++) {
			if (bamEntry[track][sector] == null) {
				bamEntry[track][sector] = Boolean.FALSE;	// OK
			} else {
				getValidationErrorList().add(ValidationError.Error.ERROR_PARTITION_SECTOR_ALREADY_USED.getError(track, sector, partition.getName()));
				errors++;
			}
			if (sector < 39) {
				sector++;
			} else {
				track++;
				sector = 0;
			}
		}
	}

	/**
	 * Compare the BAM of a partition with its files, from its first track and for the size of the partition. Like on
	 * the disk, the BAM is in sectors 1 and 2 of the first track, after the header in sector 0. These are used without
	 * a file.
	 */
	private void validatePartitionBam(int bamTrack, int partitionSectorCount, Boolean[][] bamEntry, List<ValidationError.Error> repairList) {
		int count = 0;
		for (int trk = bamTrack; count<partitionSectorCount && trk <= getTrackCount(); trk++) {
			for (int sec = 0; count<partitionSectorCount && sec < getMaxSectors(trk); sec++, count++) {
				boolean bamFree = isSectorFree(trk, sec, bamTrack, trk <= 40 ? BAM_SECT_1 : BAM_SECT_2);
				validateBam(Boolean.valueOf(bamFree), bamEntry[trk][sec], trk, sec, repairList);
			}
			validateFreeCount(bamTrack, trk, repairList);
		}
	}

	/**
	 * Compare the free sector counter of a track with its free sectors in the BAM, and repair it when asked to. Done
	 * after the sectors are compared, so it counts the sectors as they are after a repair.
	 * @param bamTrack the track of the BAM of the disk or of the open partition
	 */
	private void validateFreeCount(int bamTrack, int track, List<ValidationError.Error> repairList) {
		int bamSector = track <= 40 ? BAM_SECT_1 : BAM_SECT_2;
		int freeSectors = (int) IntStream.range(0, TRACK_SECTORS).filter(sec -> isSectorFree(track, sec, bamTrack, bamSector)).count();
		int pos = getBamEntryPosition(bamTrack, track);
		if (getCbmDiskValue(pos) == freeSectors) {
			return;
		}
		if (repairList != null && repairList.contains(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH)) {
			setCbmDiskValue(pos, freeSectors);
			bam.setFreeSectors(track, (byte) freeSectors);
			feedbackStream.append("Info: corrected free counter on track ").append(track).append(". New free count is ").append(freeSectors).append(".\n");
		} else {
			getValidationErrorList().add(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH.getError(track, 0));
			errors++;
		}
	}

	/**
	 * Compare a sector in the BAM with the files, and repair it when asked to.
	 * @param fileFree false when a file uses the sector, null when nothing does
	 * @param repairList the errors to repair, or null to only report them
	 */
	private void validateBam(Boolean bamFree, Boolean fileFree, int track, int sector, List<ValidationError.Error> repairList) {
		if (fileFree == null && bamFree || bamFree.equals(fileFree)) {
			// OK
			return;
		}
		if (Boolean.FALSE.equals(fileFree)) {
			usedSectorIsFree(track, sector, repairList);
		} else if (track != BAM_TRACK){
			unusedSectorIsAllocated(track, sector, repairList);
		}
	}

	/**
	 * Determine if a sector is free.
	 * @param track the track number of sector to check
	 * @param sector the sector number of sector to check
	 * @return when True, the sector is free; otherwise used
	 */
	@Override
	public boolean isSectorFree(int track, int sector) {
		return isSectorFree(track, sector, Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(BAM_TRACK), track<=40 ? BAM_SECT_1 : BAM_SECT_2);
	}

	/**
	 * Determine if a sector is free<BR>
	 * @param track the track number of sector to check
	 * @param sector the sector number of sector to check
	 * @return when True, the sector is free; otherwise used
	 */
	private boolean isSectorFree(int track, int sector, int bamTrack, int bamSector) {
		int trackPos = getSectorOffset(bamTrack, bamSector) + 0x10 + ((track - 1) % 40) * BYTES_PER_BAM_TRACK + 1;
		int value = getCbmDiskValue(trackPos + (sector / 8)) & BYTE_BIT_MASKS[sector & 0x07];
		return value != 0;
	}

	/**
	 * Mark a sector in BAM as used.
	 * @param track trackNumber
	 * @param sector sectorNumber
	 */
	@Override
	public void markSectorUsed(int track, int sector) {
		if (!isTrackInCurrentPartition(track)) {
			feedbackStream.append("\nmark used in wrong BAM!\n");
			return;
		}
		final int bamTrack = Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(BAM_TRACK);
		final int trackPos;
		if (track <= 40) {
			trackPos = getSectorOffset(bamTrack, BAM_SECT_1) + BYTES_PER_BAM_TRACK * (track - 1) + 0x10;
		} else {
			trackPos = getSectorOffset(bamTrack, BAM_SECT_2) + BYTES_PER_BAM_TRACK * (track - 41) + 0x10;
		}
		int pos = (sector / 8) + 1;
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) & INVERTED_BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) - 1);
	}

	/**
	 * Mark a sector in BAM as free.
	 * @param track trackNumber
	 * @param sector sectorNumber
	 */
	@Override
	public void markSectorFree(int track, int sector) {
		if (!isTrackInCurrentPartition(track)) {
			feedbackStream.append("\n mark free in wrong BAM!\n");
			return;
		}
		final int bamTrack = Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(BAM_TRACK);
		final int trackPos;
		if (track <= 40) {
			trackPos = getSectorOffset(bamTrack, BAM_SECT_1) + BYTES_PER_BAM_TRACK * (track - 1) + 0x10;
		} else {
			trackPos = getSectorOffset(bamTrack, BAM_SECT_2) + BYTES_PER_BAM_TRACK * (track - 41) + 0x10;
		}
		int pos = (sector / 8) + 1;
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) | BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) + 1);
	}

	protected boolean isTrackInCurrentPartition(int track) {
		return parent == null || Optional.ofNullable(partMap.get(track)).map(CbmFile::getTrack).filter(trk -> trk == parent.getTrack()).isPresent();
	}

	/**
	 * Determine if there's, at least, one free sector on a track.
	 * @param trackNumber the track number of sector to check.
	 * @return when true, there is at least one free sector on the track.
	 */
	@Override
	protected boolean isTrackFree(int trackNumber) {
		readBAM();
		return bam.getFreeSectors(trackNumber) > 0;
	}

	/**
	 * @return the first free sector in the open partition, after its first track, or null when there is none
	 */
	private TrackSector findFirstCopyBlockInPartition() {
		CbmFile partFile = partMap.get(parent.getTrack());
		if (partFile == null) {
			feedbackStream.append("findFirstCopyBlock: track " + parent.getTrack() + " is no parttion");
			return null;
		}
		// Search in partition
		int lastTrack = partFile.getTrack() + partFile.getSizeInBlocks() / TRACK_SECTORS;
		feedbackStream.append("findFirstCopyBlock: in partition: " + parent.getTrack() + "-" + lastTrack+"\n");
		for (int t=partFile.getTrack() + 1; t < lastTrack; t++) {
			var next = findFreePartitionSector(t, 0, 1);
			if (next != null) {
				return next;
			}
		}
		return null;
	}

	/**
	 * Find the first free sector in the open partition: on the track of the block after it and then before it, then on
	 * the tracks after it, and last on the tracks before it.
	 */
	private TrackSector findNextCopyBlockInPartition(TrackSector block) {
		CbmFile cf = partMap.get(parent.getTrack());
		feedbackStream.append("findNextCopyBlock: in partition: "+parent.getTrack());
		int endTrack = cf.getTrack() + cf.getSizeInBlocks() / TRACK_SECTORS;
		if (block.track < endTrack) {
			var next = findFreePartitionSector(block.track, block.sector + 1, 1);
			if (next == null) {
				next = findFreePartitionSector(block.track, block.sector - 1, -1);
			}
			if (next != null) {
				return next;
			}
		}
		for (int t=block.track + 1; t < endTrack; t++) {
			var next = findFreePartitionSector(t, 0, 1);
			if (next != null) {
				return next;
			}
		}
		for (int t=block.track-1; t > cf.getTrack(); t--) {
			var next = findFreePartitionSector(t, 0, 1);
			if (next != null) {
				return next;
			}
		}
		return null;
	}

	/**
	 * @param track a track of the open partition
	 * @param from the first sector to check
	 * @param step 1 to check the sectors after it, -1 for the ones before it
	 * @return the first free sector, or null
	 */
	private TrackSector findFreePartitionSector(int track, int from, int step) {
		for (int s = from; s >= 0 && s < getMaxSectors(track); s += step) {
			if (isSectorFree(track, s, parent.getTrack(), track <= 40 ? 1 : 2)) {
				return new TrackSector(track, s);
			}
		}
		return null;
	}

	/**
	 * Free all tracks of a deleted partition.
	 */
	private void freePartition(CbmFile partition) {
		int last = partition.getTrack() + partition.getSizeInBlocks()/TRACK_SECTORS;
		for (int trk= partition.getTrack(); trk < last; trk++) {
			// Only the tracks of a valid partition, never the BAM track or the tracks of something else
			var owner = partMap.get(trk);
			if (owner == null || owner.getTrack() != partition.getTrack()) {
				feedbackStream.append("freePartition: track ").append(trk).append(" is not in partition ").append(partition.getName()).append('\n');
				continue;
			}
			// A track of a partition in the open partition belongs to it again, and is free in its BAM
			if (parent != null) {
				partMap.put(trk, parent);
			} else {
				partMap.remove(trk);
			}
			for (int sec = 0; sec < TRACK_SECTORS; sec++) {
				markSectorFree(trk, sec);
			}
		}
	}

	/** DOS 2.7 and later make REL files with a super side sector */
	@Override
	protected boolean hasSuperSideSectors() {
		return true;
	}

	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		if (isCpmImage()) {
			deleteCpmFile(cbmFile);
			return;
		}
		int dirEntryNumber = cbmFile.getDirPosition();
		int dirEntryPos = getDirectoryEntryPosition(dirEntryNumber);
		if (dirEntryPos != -1) {
			FileType fileType = cbmFile.getFileType();
			// The info block and VLIR records of a GEOS file, while the entry still has its type
			var geosChains = getGeosChains(cbmFile);
			cbmFile.setFileType(FileType.DEL);
			cbmFile.setFileScratched(true);
			setCbmDiskValue(dirEntryPos + 0x02, 0);
			// Free used blocks
			if (fileType == FileType.CBM) {
				freePartition(cbmFile);
			} else {
				freeBlocks(cbmFile.getTrack(), cbmFile.getSector());
				if (fileType == FileType.REL && cbmFile.getRelTrack() != 0) {
					freeBlocks(cbmFile.getRelTrack(), cbmFile.getRelSector());
				}
				for (var chain : geosChains) {
					freeBlocks(chain.getTrack(), chain.getSector());
				}
			}
		} else {
			feedbackStream.append("Error: Failed to delete ").append(cbmFile.getName());
		}
	}

	@Override
	public boolean supportsDirectories() {
		return true;
	}

	@Override
	public CbmFile makedir(String dirName, int numBlocks, String diskId) throws CbmException {
		int numTracks = Math.max((numBlocks + TRACK_SECTORS - 1) / TRACK_SECTORS, 3);
		int t0 = findFreeTracks(numTracks, 0);
		if (t0 < 0) {
			throw new CbmException("Not enough free space for partiton");
		}
		int t1 = t0 + numTracks - 1;
		feedbackStream.append("D81.makedir: track ").append(t0).append('-').append(t1).append('\n');
		var cbmFile = new CbmFile();
		cbmFile.setName(dirName);
		cbmFile.setNameAsBytes(Utility.getPetsciiName(dirName));
		cbmFile.setFileType(FileType.CBM);
		cbmFile.setSizeInBlocks(numTracks * TRACK_SECTORS);
		feedbackStream.append("D81.makedir: mark used tracks: " + t0 + "-" + t1 + "\n");
		byte[] before = cbmDisk.clone();
		var owners = claimTracks(t0, numTracks, cbmFile);
		if (!addDirectoryEntry(cbmFile, t0, 0, false, numTracks * TRACK_SECTORS * 254)) {
			releaseTracks(owners, before);
			throw new CbmException("No room in the directory for the partition");
		}
		formatPartition(t0, 0, numBlocks, numTracks,  dirName, diskId);
		return cbmFile;
	}

	/**
	 * @return true when the track is unused, so a partition can be put on it: in the root a track of no partition, in
	 * an open partition one of its own tracks, and not one of a partition in it
	 */
	private boolean isTrackFreeForPartition(int track) {
		if (track < FIRST_TRACK || track > TRACK_COUNT || track == BAM_TRACK || bam.getFreeSectors(track) != TRACK_SECTORS) {
			return false;
		}
		return isTrackInCurrentDirectory(track);
	}

	/**
	 * @return true when the track belongs to the root, or to the open partition, and not to a partition in it. The
	 * blocks of its tracks are in its BAM.
	 */
	private boolean isTrackInCurrentDirectory(int track) {
		var owner = partMap.get(track);
		return parent == null ? owner == null : owner != null && owner.getTrack() == parent.getTrack();
	}

	/**
	 * Find unused tracks in a row for a partition, which can't cross the BAM track.
	 * @param numTracks the number of tracks
	 * @param preferredTrack the first track to use when those tracks are free, or 0 for the first free tracks
	 * @return the first of the tracks, or -1 when there are not enough free tracks in a row
	 */
	private int findFreeTracks(int numTracks, int preferredTrack) {
		if (preferredTrack > 0 && IntStream.range(preferredTrack, preferredTrack + numTracks).allMatch(this::isTrackFreeForPartition)) {
			return preferredTrack;
		}
		int count = 0;
		for (int t = FIRST_TRACK; t <= TRACK_COUNT; t++) {
			count = isTrackFreeForPartition(t) ? count + 1 : 0;
			if (count == numTracks) {
				return t - numTracks + 1;
			}
		}
		return -1;
	}

	/**
	 * A partition is copied as whole tracks, to the same tracks as before when they are free. Else its directory,
	 * files and BAM are moved to the tracks where it is put. In an open partition, it is put on free tracks of that
	 * partition, as a partition in it.
	 */
	@Override
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData, int overrideByteSize) {
		if (cbmFile.getFileType() != FileType.CBM || isCpmImage()) {
			return super.saveFile(cbmFile, isCopyFile, saveData, overrideByteSize);
		}
		final int trackSize = TRACK_SECTORS * BLOCK_SIZE;
		if (saveData.length < 3 * trackSize || saveData.length % trackSize != 0) {
			feedbackStream.append("saveFile: Partition '").append(cbmFile.getName()).append("' is not 3 or more whole tracks.\n");
			return false;
		}
		int numTracks = saveData.length / trackSize;
		boolean subDirectory = isSubDirectory(saveData);
		// A sub directory knows its tracks from the link to its directory, other partitions are copied as they are
		int oldTrack = subDirectory ? saveData[0] & 0xff : cbmFile.getTrack();
		int track = findFreeTracks(numTracks, oldTrack);
		if (track < 0) {
			feedbackStream.append("saveFile: Not enough free tracks in a row for partition '").append(cbmFile.getName()).append("'.\n");
			return false;
		}
		feedbackStream.append(String.format("saveFile: partition '%s' from track %d to %d-%d%n", cbmFile.getName(), oldTrack, track, track + numTracks - 1));
		byte[] before = cbmDisk.clone();
		System.arraycopy(saveData, 0, cbmDisk, getSectorOffset(track, 0), saveData.length);
		if (subDirectory && track != oldTrack) {
			new PartitionMover(oldTrack, numTracks, track - oldTrack).moveSubDirectory(track);
		}
		var owners = claimTracks(track, numTracks, cbmFile);
		cbmFile.setSizeInBlocks(numTracks * TRACK_SECTORS);
		if (addDirectoryEntry(cbmFile, track, 0, isCopyFile, numTracks * TRACK_SECTORS * 254)) {
			return true;
		}
		releaseTracks(owners, before);
		feedbackStream.append("saveFile: The image is as it was before the partition.\n");
		return false;
	}

	/**
	 * Mark the tracks of a new partition as used, and give them to it. This is done before its directory entry is
	 * added, which may need a new directory sector. They are marked in the BAM of the root or the open partition
	 * while they still belong to it.
	 * @return the partitions which had the tracks before, for {@link #releaseTracks}
	 */
	private Map<Integer, CbmFile> claimTracks(int track, int numTracks, CbmFile partition) {
		var owners = new HashMap<Integer, CbmFile>();
		for (int t = track; t < track + numTracks; t++) {
			for (int s = 0; s < TRACK_SECTORS; s++) {
				markSectorUsed(t, s);
			}
			bam.setFreeSectors(t, 0);
			owners.put(t, partMap.put(t, partition));
		}
		return owners;
	}

	/** Give the tracks back to the partitions which had them, and the image back as it was. */
	private void releaseTracks(Map<Integer, CbmFile> owners, byte[] before) {
		owners.forEach((t, owner) -> {
			if (owner == null) {
				partMap.remove(t);
			} else {
				partMap.put(t, owner);
			}
		});
		cbmDisk = before;
		readBAM();
	}

	/** @return true when the data of a partition starts with the header of a sub directory, which links to sector 3 */
	private static boolean isSubDirectory(byte[] data) {
		return data.length > 2 && (data[0] & 0xff) > 0 && data[1] == DIR_SECT && data[2] == 0x44;
	}

	/** @return position of the BAM entry of the track, in the BAM sectors of the partition or disk on bamTrack */
	private int getBamEntryPosition(int bamTrack, int track) {
		return getSectorOffset(bamTrack, track <= 40 ? BAM_SECT_1 : BAM_SECT_2) + 0x10 + ((track - 1) % 40) * BYTES_PER_BAM_TRACK;
	}

	/**
	 * Moves the track numbers in a sub directory which was copied to other tracks: in its header, BAM, directory,
	 * files, REL side sectors, GEOS records and the sub directories in it. Each pointer is moved once, also when
	 * damaged chains share blocks.
	 */
	private class PartitionMover {
		private final int oldFirst;
		private final int numTracks;
		private final int delta;
		/** Positions of pointers which were moved */
		private final Set<Integer> moved = new HashSet<>();
		/** Blocks which were followed in a chain */
		private final Set<Integer> visited = new HashSet<>();

		PartitionMover(int oldFirst, int numTracks, int delta) {
			this.oldFirst = oldFirst;
			this.numTracks = numTracks;
			this.delta = delta;
		}

		/** Move the track number at pos when it was in the partition. @return the track number after the move */
		private int moveTrack(int pos) {
			int t = getCbmDiskValue(pos);
			if (moved.add(pos) && t >= oldFirst && t < oldFirst + numTracks) {
				setCbmDiskValue(pos, t + delta);
				return t + delta;
			}
			return getCbmDiskValue(pos);
		}

		/** @return true when the block is on the disk, and wasn't followed before */
		private boolean visit(int track, int sector) {
			return track >= FIRST_TRACK && track <= TRACK_COUNT && sector >= 0 && sector < TRACK_SECTORS
					&& visited.add(getSectorOffset(track, sector));
		}

		/** Move the sub directory with its header on sector 0 of the track, after it was moved there. */
		void moveSubDirectory(int track) {
			int header = getSectorOffset(track, 0);
			if (!visit(track, 0)) {
				return;
			}
			int dirTrack = moveTrack(header);
			moveBam(track);
			int dirSector = getCbmDiskValue(header + 1);
			while (visit(dirTrack, dirSector)) {
				int pos = getSectorOffset(dirTrack, dirSector);
				for (int i = 0; i < DIR_ENTRIES_PER_SECTOR; i++) {
					moveDirEntry(pos + i * DIR_ENTRY_SIZE);
				}
				dirTrack = moveTrack(pos);
				dirSector = getCbmDiskValue(pos + 1);
			}
		}

		/** The BAM entries of the old tracks go to the new tracks, the other tracks are used. */
		private void moveBam(int track) {
			moveTrack(getSectorOffset(track, BAM_SECT_1));
			var entries = new byte[TRACK_COUNT + 1][];
			for (int t = FIRST_TRACK; t <= TRACK_COUNT; t++) {
				int pos = getBamEntryPosition(track, t);
				entries[t] = Arrays.copyOfRange(cbmDisk, pos, pos + BYTES_PER_BAM_TRACK);
			}
			for (int t = FIRST_TRACK; t <= TRACK_COUNT; t++) {
				int old = t - delta;
				var entry = old >= oldFirst && old < oldFirst + numTracks ? entries[old] : new byte[BYTES_PER_BAM_TRACK];
				System.arraycopy(entry, 0, cbmDisk, getBamEntryPosition(track, t), BYTES_PER_BAM_TRACK);
			}
		}

		private void moveDirEntry(int pos) {
			int type = getCbmDiskValue(pos + 0x02);
			if (type == 0) {
				return;
			}
			int fileType = type & 0x07;
			int track = moveTrack(pos + 0x03);
			int sector = getCbmDiskValue(pos + 0x04);
			boolean geos = getCbmDiskValue(pos + 0x18) != 0 && fileType != 4;
			if (fileType == 5) {
				// CBM: a partition in the partition
				if (sector == 0 && isSubDirectory(Arrays.copyOfRange(cbmDisk, getSectorOffset(track, 0), getSectorOffset(track, 0) + 3))) {
					moveSubDirectory(track);
				}
				return;
			} else if (fileType == 4) {
				moveSideSectors(moveTrack(pos + 0x15), getCbmDiskValue(pos + 0x16));
			} else if (geos) {
				// The info block, and the records of a VLIR file
				int infoTrack = moveTrack(pos + 0x15);
				visit(infoTrack, getCbmDiskValue(pos + 0x16));
				if (getCbmDiskValue(pos + 0x17) == 1) {
					moveVlirRecords(track, sector);
					return;
				}
			}
			moveChain(track, sector);
		}

		/** Move the links of the blocks of a file */
		private void moveChain(int track, int sector) {
			while (visit(track, sector)) {
				int pos = getSectorOffset(track, sector);
				track = moveTrack(pos);
				sector = getCbmDiskValue(pos + 1);
			}
		}

		/** The index block of a GEOS VLIR file has a track and sector for each record */
		private void moveVlirRecords(int track, int sector) {
			if (!visit(track, sector)) {
				return;
			}
			int pos = getSectorOffset(track, sector);
			for (int i = 2; i < BLOCK_SIZE; i += 2) {
				if (getCbmDiskValue(pos + i) != 0) {
					moveChain(moveTrack(pos + i), getCbmDiskValue(pos + i + 1));
				}
			}
		}

		/**
		 * A 1581 REL file has a super side sector, with the first side sector of each group. Each side sector has the
		 * side sectors of its group and the data blocks.
		 */
		private void moveSideSectors(int track, int sector) {
			if (track < FIRST_TRACK || track > TRACK_COUNT || sector >= TRACK_SECTORS) {
				return;
			}
			int pos = getSectorOffset(track, sector);
			if (getCbmDiskValue(pos + 0x02) == 0xfe && visit(track, sector)) {
				int first = moveTrack(pos);
				int firstSector = getCbmDiskValue(pos + 1);
				for (int i = 0x03; i + 1 < BLOCK_SIZE; i += 2) {
					if (getCbmDiskValue(pos + i) != 0) {
						moveSideSectorChain(moveTrack(pos + i), getCbmDiskValue(pos + i + 1));
					}
				}
				moveSideSectorChain(first, firstSector);
			} else {
				moveSideSectorChain(track, sector);
			}
		}

		private void moveSideSectorChain(int track, int sector) {
			while (visit(track, sector)) {
				int pos = getSectorOffset(track, sector);
				for (int i = 0x04; i < BLOCK_SIZE; i += 2) {
					if (getCbmDiskValue(pos + i) != 0) {
						moveTrack(pos + i);
					}
				}
				track = moveTrack(pos);
				sector = getCbmDiskValue(pos + 1);
			}
		}
	}

	private void formatPartition(final int track, final int sector, int numBlocks, int numTracks, String partName, String partId) {
		int  p0 = getSectorOffset(track, sector + 0); // header
		int  p1 = getSectorOffset(track, sector + 1); // bam1
		int  p2 = getSectorOffset(track, sector + 2); // bam2
		int  p3 = getSectorOffset(track, sector + 3); // first dir
		Arrays.fill(cbmDisk, p0, p0 + numBlocks * BLOCK_SIZE, (byte) 0);
		setCbmDiskValue(p0 + 0x00, track, sector+3, 0x44, 0x00);
		setCbmDiskValue(p0 + 0x18, 0xa0, 0x33, 0x44, 0xa0, 0xa0);
		Utility.setPetsciiPadded(cbmDisk, p0 + 0x04, partName, DISK_NAME_LENGTH);
		Utility.setPaddedString(cbmDisk, p0 + 0x16, partId, 2);
		// BAM1
		Utility.copyBytes(D81Constants.EMPTY_BAM1, cbmDisk, 0, p1, 16);
		for (int t=1; t<=TRACK_COUNT; t++) {
			int bamIdx = getBamEntryPosition(track, t);
			if (t == track) {
				setCbmDiskValue(bamIdx, 0x24, 0xf0, 0xff, 0xff, 0xff, 0xff); // 40 - header+bam1+bam2+dir
			} else if (t > track && t < track+numTracks) {
				setCbmDiskValue(bamIdx, 0x28, 0xff, 0xff, 0xff, 0xff, 0xff); // free
			} else {
				setCbmDiskValue(bamIdx, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00); // used
			}
		}
		setCbmDiskValue(p1 + 0x00, track, sector+2);
		Utility.setPaddedString(cbmDisk, p1 + 0x04, partId, 2);
		Utility.setPaddedString(cbmDisk, p2 + 0x04, partId, 2);
		// BAM2
		setCbmDiskValue(p2 + 0x00, 0x00, 0xff, 0x44, 0xbb);
		setCbmDiskValue(p2 + 0x06, 0xc0);
		// Dir1
		setCbmDiskValue(p3 + 0x00, 0x00, 0xff);
	}

	@Override
	public TrackSector getSector(int offset) {
		int t = offset / (TRACK_SECTORS * BLOCK_SIZE);
		int s = ((offset - t * TRACK_SECTORS * BLOCK_SIZE) / BLOCK_SIZE);
		return new TrackSector(t + 1,s);
	}

	@Override
	public int getFirstSector() {
		return DEFAULT_ZERO;
	}

	/**
	 * Find a sector for the first block of the file: on GEOS disks from track 1 and up, in a partition its first free
	 * sector, otherwise on the track nearest the BAM track which has free sectors.
	 */
	@Override
	protected TrackSector findFirstCopyBlock() {
		if (!geosFormat && parent != null) {
			return findFirstCopyBlockInPartition();
		}
		return allocator.findFirstCopyBlock();
	}

	/**
	 * Find a sector for the next block of the file, after the block. Like the 1581: an interleave away on the same
	 * track, or on the next track away from the directory track. In a partition, the first free sector after the block.
	 */
	@Override
	protected TrackSector findNextCopyBlock(TrackSector block) {
		if (parent != null && block.track != 0 && block.track <= TRACK_COUNT) {
			return findNextCopyBlockInPartition(block);
		}
		return allocator.findNextCopyBlock(block);
	}

	/** @return the first block of the directory of the open partition, or of the root */
	@Override
	protected TrackSector getDirBlock() {
		return new TrackSector(Optional.ofNullable(parent).map(CbmFile::getTrack).orElse(DIR_TRACK), DIR_SECT);
	}

	@Override
	protected int getFileNumberLimit() {
		return FILE_NUMBER_LIMIT;
	}

	@Override
	protected int[] getDirSectors() {
		return DIR_SECTORS;
	}

	/** A partition is read as its whole tracks. */
	@Override
	public byte[] getFileData(int number) throws CbmException {
		if (cbmDisk != null && number < getCbmFileSize() && !isCpmImage() && !getCbmFile(number).isFileScratched()
				&& getCbmFile(number).getFileType() == FileType.CBM) {
			int blockPos = getSectorOffset(getCbmFile(number).getTrack(), 0);
			int len = getCbmFile(number).getSizeInBlocks() * BLOCK_SIZE;
			return Arrays.copyOfRange(cbmDisk, blockPos, blockPos + len);
		}
		return super.getFileData(number);
	}
}
