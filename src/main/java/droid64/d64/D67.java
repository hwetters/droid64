package droid64.d64;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import droid64.gui.BAMPanel.BamState;
import droid64.gui.BAMPanel.BamTrack;
import droid64.gui.StringOutputStream;

/**<pre style='font-family:sans-serif;'>
 * Created on 21.06.2004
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
 *   eMail: wolfvoz@users.sourceforge.net
 *   http://droid64.sourceforge.net
 *
 * @author henrik
 * </pre>
 */
public class D67 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Finds the blocks for files, like the 1541 */
	private final BlockAllocator allocator = new BlockAllocator(this, DIR_TRACK, -1, DIR_TRACK, TRACK_COUNT, C1541_INTERLEAVE);
	/** Track number of directory track */
	protected static final int DIR_TRACK = 18;
	/** Track number of secondary directory track (for 1571 disks); 255 (a non-existent track), if not available */
	protected static final int DIR_TRACK2 = 255;

	protected static final int BAM_TRACK = 18;
	protected static final int BAM_SECTOR = 0;
	/** The normal size of a D67 image (690 * 256) */
	private static final int D67_SIZE = 176640;
	/** D67 format is restricted to a maximum of 144 directory entries (18 sectors with 8 entries each). Track 18 has 19 sectors, of which the first is the BAM. */
	protected static final int FILE_NUMBER_LIMIT = 144;
	/** Number of tracks */
	private static final int TRACK_COUNT = 35;
	/** Maximum number of sectors on any track */
	private static final int MAX_SECTORS = 21;

	/**
	 * Constructor
	 * @param imageFormat
	 * @param consoleStream the stream for errors
	 */
	public D67(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		initCbmFile(FILE_NUMBER_LIMIT);
		bam = new CbmBam(D67Constants.D67_TRACKS.length, 4);
	}

	/**
	 * Constructor
	 * @param imageFormat
	 * @param imageData the disk image data
	 * @param consoleStream the stream for errors
	 */
	public D67(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		initCbmFile(FILE_NUMBER_LIMIT);
		bam = new CbmBam(D67Constants.D67_TRACKS.length, 4);
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(D67Constants.D67_TRACKS.length, 4);
		return readImage(file, DiskImageType.D67);
	}

	/**
	 * Reads the BAM of the D67 image and fills bam[] with entries.<br>
	 * <pre>
	 * Bytes:$00-01: Track/Sector location of the first directory sector (should be set to 18/1
	 *          but it doesn't matter,  and don't trust  what is there,  always go to  18/1 for
	 *          first directory entry)
	 *		02: Disk DOS version type (see note below) $41 ("A")
	 *		03: Unused
	 *	 04-8F: BAM entries for each track, in groups  of  four  bytes  per
	 *			track, starting on track 1 (see below for more details)
	 *	 90-9F: Disk Name (padded with $A0)
	 *	 A0-A1: Filled with $A0
	 *	 A2-A3: Disk ID
	 *		A4: Usually $A0
	 *	 A5-A6: DOS type, usually "2A"
	 *	 A7-AA: Filled with $A0
	 *	 AB-FF: Normally unused ($00), except for 40 track extended format,
	 *			see the following two entries:
	 *	 AC-BF: DOLPHIN DOS track 36-40 BAM entries (only for 40 track)
	 *	 C0-D3: SPEED DOS track 36-40 BAM entries (only for 40 track)
	 *
	 *  BAM_struct = record
	 *  diskDosType : byte;
	 *  trackBits   : array [1..40, 1..4] of byte;
	 *  diskName    : string[16];
	 *  diskId      : string[2];
	 *  DOS_type    : string[2];
	 *</pre>
	 */
	@Override
	public void readBAM() {
		int bamOffset = getSectorOffset(BAM_TRACK, BAM_SECTOR);
		bam.setDiskName(Utility.EMPTY);
		bam.setDiskId(Utility.EMPTY);
		bam.setDiskDosType( (byte) getCbmDiskValue(bamOffset + 2 ));
		for (byte track = 1; track < D67Constants.D67_TRACKS.length; track++) {
			bam.setFreeSectors(track, (byte) getCbmDiskValue(bamOffset + 4 + (track-1) * 4));
			for (int i = 1; i < 4; i++) {
				bam.setTrackBits(track, i, (byte) getCbmDiskValue(bamOffset + 4 + (track-1) * 4 + i));
			}
		}
		bam.setDiskName(Utility.getCbmString(cbmDisk, bamOffset + 144, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, bamOffset + 162, DISK_ID_LENGTH));
		checkImageFormat();
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return D67Constants.D67_TRACKS[track].getOffset() + (BLOCK_SIZE * sector);
	}

	@Override
	public void readDirectory() {
		int track = DIR_TRACK;
		int sector = 1;
		try {
			boolean fileLimitReached = false;
			int dirPosition = 0;
			int filenumber = 0;
			do {
				if (track >= D67Constants.D67_TRACKS.length || sector >=  getMaxSectors(track)) {
					feedbackStream.append("Error: Sector ").append(track).append('/').append(sector).append(" is not within image.\n");
					break;
				}
				int dataPosition = getSectorOffset(track, sector);
				int next = readDirSector(dataPosition, filenumber, dirPosition);
				// Too many files in directory check
				fileLimitReached = next > FILE_NUMBER_LIMIT;
				filenumber = Math.min(next, FILE_NUMBER_LIMIT);
				dirPosition += DIR_ENTRIES_PER_SECTOR;
				track = getCbmDiskValue(dataPosition + 0);
				sector = getCbmDiskValue(dataPosition + 1);
			} while (track != 0 && !fileLimitReached);
			if (fileLimitReached) {
				feedbackStream.append("Error: Too many entries in directory (more than ").append(FILE_NUMBER_LIMIT).append(")!\n");
			}
			filesUsedCount = filenumber;
		} catch (ArrayIndexOutOfBoundsException e) {	//NOSONAR
			feedbackStream.append("Error: Sector ").append(track).append('/').append(sector).append(" is outside of image.\n");
		}
		validate(new ArrayList<>());
	}

	/**
	 * Read the entries of a directory sector. Files after the limit are all read into the last place.
	 * @param dataPosition the position of the sector
	 * @param filenumber the number of files before it
	 * @param dirPosition the position in the directory of its first entry
	 * @return the number of files after it, or more than {@link #FILE_NUMBER_LIMIT} when there are too many
	 */
	private int readDirSector(int dataPosition, int filenumber, int dirPosition) {
		int number = filenumber;
		boolean limitReached = false;
		for (int i = 0; i < DIR_ENTRIES_PER_SECTOR; i ++) {
			setCbmFile(number, new CbmFile(cbmDisk, dataPosition + (i * DIR_ENTRY_SIZE)));
			if (!getCbmFile(number).isFileScratched()) {
				getCbmFile(number).setDirPosition(dirPosition + i);
				if (number < FILE_NUMBER_LIMIT) {
					number++;
				} else {
					limitReached = true;
				}
			}
		}
		return limitReached ? FILE_NUMBER_LIMIT + 1 : number;
	}

	/**
	 * Mark a sector in BAM as used.
	 * @param track trackNumber
	 * @param sector sectorNumber
	 */
	@Override
	public void markSectorUsed(int track, int sector) {
		int trackPos = getSectorOffset(BAM_TRACK, BAM_SECTOR) + track * 4;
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
		int trackPos = getSectorOffset(BAM_TRACK, BAM_SECTOR) + track * 4;
		int pos = (sector / 8) + 1;
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) | BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) + 1);
	}

	/**
	 * Determine if a sector is free.
	 * @param track the track number of sector to check
	 * @param sector the sector number of sector to check
	 * @return when True, the sector is free; otherwise used
	 */
	@Override
	public boolean isSectorFree(int track, int sector) {
		int trackPos = getSectorOffset(BAM_TRACK, BAM_SECTOR) + track * 4;
		int pos = (sector / 8) + 1;
		int value =  getCbmDiskValue(trackPos + pos) & BYTE_BIT_MASKS[sector & 0x07];
		return value != 0;
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID){
		feedbackStream.append("setDiskName: '").append(newDiskName).append("', '").append(newDiskID).append("'\n");
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(BAM_TRACK, BAM_SECTOR) + 144, newDiskName, DISK_NAME_LENGTH);
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(BAM_TRACK, BAM_SECTOR) + 162, getHeaderId(newDiskID), DISK_ID_LENGTH);
	}

	/**
	 * Writes a new D67 file.
	 * @param file	the file
	 * @param newDiskName	the new name (label) of the disk
	 * @param newDiskID	the new disk-ID
	 * @return <code>true</code> when writing of the D67 file was successful
	 */
	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID){
		cbmDisk = new byte[D67_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		Utility.copyBytes(D67Constants.NEWD67DATA, cbmDisk, 0x00000, 0x16500, D67Constants.NEWD67DATA.length);
		setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
		return saveNew(file);
	}

	@Override
	public BamTrack[] getBamTable() {
		BamTrack[] bamEntry = new BamTrack[TRACK_COUNT];
		IntStream.range(0, TRACK_COUNT).forEach(trk -> {
			bamEntry[trk] = new BamTrack(trk + getFirstTrack(), MAX_SECTORS + 1);
			Arrays.fill(bamEntry[trk].bam, BamState.INVALID);
		});
		for (int trk = 1; trk <= TRACK_COUNT; trk++) {
			int bitCounter = 1;
			for (int cnt = 1; cnt < 4; cnt++) {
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
	public int getMaxSectors(int trackNumber) {
		return D67Constants.D67_TRACKS[trackNumber].getSectors();
	}

	@Override
	public String toString() {
		StringBuilder buf = new StringBuilder();
		buf.append("D67[").append(" compressed=").append(compressed).append(" imageFormat=").append(imageFormat)
		.append(" blocksFree=").append(getBlocksFree()).append(" cbmFile=[");
		for (int i=0; i < getCbmFileSize() && i < filesUsedCount; i++) {
			if (i > 0) {
				buf.append(", ");
			}
			buf.append(this.getCbmFile(i));
		}
		buf.append(']').append(" filesUsedCount=").append(filesUsedCount).append(']');
		return buf.toString();
	}

	@Override
	public int getTrackCount() {
		return TRACK_COUNT;
	}

	@Override
	public int getMaxSectorCount() {
		return MAX_SECTORS;
	}

	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		scratchFile(cbmFile, getDirectoryEntryPosition(cbmFile.getDirPosition()));
	}

	@Override
	protected TrackSector getGeosLabelBlock() {
		return new TrackSector(BAM_TRACK, BAM_SECTOR);
	}

	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		readDirectoryBeforeValidation();
		getValidationErrorList().clear();
		// init to null
		Boolean[][] bamEntry = new Boolean[getTrackCount() + 1][getMaxSectorCount()];
		for (int trk = 0; trk < bamEntry.length; trk++) {
			Arrays.fill(bamEntry[trk], null);
		}
		// read all the chains of BAM/directory blocks. Mark each block as used and also check that
		// the block is not already marked as used. It would mean a block is referred to twice.
		// first check the chain of directory blocks.
		errors = 0;
		warnings = 0;
		validateDirEntries(BAM_TRACK, BAM_SECTOR, bamEntry);
		validateFiles(bamEntry, new TrackSector(BAM_TRACK, BAM_SECTOR), (t, s, n) -> validateFileData(t, s, bamEntry, n));
		// iterate BAM and verify used blocks is matching what we got when following data chains above.
		int bamOffset = getSectorOffset(BAM_TRACK, BAM_SECTOR);
		for (int trk = 1; trk <= getTrackCount(); trk++) {
			validateBam(trk, bamEntry, repairList, bamOffset) ;
		}
		return errors + warnings;
	}

	private void validateBam(int trk, Boolean[][] bamEntry, List<ValidationError.Error> repairList, int bamOffset) {
		int freeSectors = 0;
		for (int sec = 0; sec < getMaxSectors(trk); sec++) {
			boolean bamFree = isSectorFree(trk,sec);
			if (Boolean.TRUE.equals(bamFree)) {
				freeSectors++;
			}
			validateBamSector(trk, sec, bamFree, bamEntry[trk][sec], repairList);
		}
		validateFreeCount(trk, freeSectors, repairList, bamOffset);
	}

	/**
	 * Compare a sector in the BAM with the files, and repair it when asked to.
	 * @param bamFree true when the BAM marks the sector as free
	 * @param fileFree false when a file uses the sector, null when nothing does
	 */
	private void validateBamSector(int trk, int sec, boolean bamFree, Boolean fileFree, List<ValidationError.Error> repairList) {
		if (fileFree == null && bamFree || fileFree != null && bamFree == Boolean.TRUE.equals(fileFree)) {
			// OK
			return;
		}
		// The BAM can't say used here, as it would have matched
		if (Boolean.FALSE.equals(fileFree)) {
			usedSectorIsFree(trk, sec, repairList);
		} else if (trk != BAM_TRACK){
			unusedSectorIsAllocated(trk, sec, repairList);
		}
	}

	/**
	 * Compare the free sector counter of a track in the BAM with its free sectors, and repair it when asked to.
	 */
	private void validateFreeCount(int trk, int freeSectors, List<ValidationError.Error> repairList, int bamOffset) {
		int bamFreeSectors = getCbmDiskValue(bamOffset + trk * 4);
		if (freeSectors != bamFreeSectors) {
			if (repairList.contains(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH)) {
				setCbmDiskValue(bamOffset + trk * 4, freeSectors);
				feedbackStream.append("Info: corrected free counter on track ").append(trk).append(". New free count is ").append(freeSectors).append(".\n");
			} else {
				getValidationErrorList().add(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH.getError(trk, 0));
				errors++;
			}
		}
	}

	@Override
	public int getFirstSector() {
		return DEFAULT_ZERO;
	}

	@Override
	protected TrackSector findFirstCopyBlock() {
		return allocator.findFirstCopyBlock();
	}

	@Override
	protected TrackSector findNextCopyBlock(TrackSector block) {
		return allocator.findNextCopyBlock(block);
	}

	@Override
	protected TrackSector getDirBlock() {
		return new TrackSector(DIR_TRACK, 1);
	}

	@Override
	protected int getFileNumberLimit() {
		return FILE_NUMBER_LIMIT;
	}

	@Override
	protected int[] getDirSectors() {
		return D67Constants.DIR_SECTORS;
	}

	@Override
	public TrackSector getSector(int offset) {
		return getSector(D67Constants.D67_TRACKS, offset, D67_SIZE);
	}
}
