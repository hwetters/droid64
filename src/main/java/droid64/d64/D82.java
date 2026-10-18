package droid64.d64;

import java.io.File;
import java.util.Arrays;
import java.util.List;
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
public class D82 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Finds the blocks for files, from the BAM track. The header track is not used. */
	private final BlockAllocator allocator = new BlockAllocator(this, BAM_TRACK, HEADER_TRACK, DIR_TRACK, TRACK_COUNT, C1571_INTERLEAVE);
	/** Track of disk header block */
	protected static final int HEADER_TRACK	= 39;
	/** Sector of disk header block */
	protected static final int HEADER_SECT	= 0;
	/** Max number of directory entries in image : (29 - 1) * 8 = 224 */
	protected static final int FILE_NUMBER_LIMIT = 224;
	/** The normal size of a D82 image */
	private static final int D82_SIZE       = 1066496;
	/** Maximum number of sectors on any track */
	private static final int MAX_SECTORS    = 29;
	/** Number of tracks of image */
	private static final int TRACK_COUNT	= 154;
	/** Track of BAM block 1 and BAM block 2 */
	private static final int BAM_TRACK	    = 38;
	/** Sector of BAM block 1 (38/0) */
	private static final int BAM_SECT_1	    = 0;
	/** Sector of BAM block 2 (38/3) */
	private static final int BAM_SECT_2	    = 3;
	/** Sector of BAM block 3 (38/6) */
	private static final int BAM_SECT_3	    = 6;
	/** Sector of BAM block 4 (38/9) */
	private static final int BAM_SECT_4	    = 9;
	/** Track of first directory block */
	private static final int DIR_TRACK		= 39;
	/** Sector of first directory block (40/3) */
	private static final int DIR_SECT		= 1;

	public D82(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		bam = new CbmBam(D82Constants.D82_TRACKS.length, 5);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	public D82(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		bam = new CbmBam(D82Constants.D82_TRACKS.length, 5);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return D82Constants.D82_TRACKS[trackNumber].getSectors();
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
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(D82Constants.D82_TRACKS.length, 5);
		return readImage(file, DiskImageType.D82);
	}

	@Override
	public void readBAM() {
		int headerOffset = getSectorOffset(HEADER_TRACK, HEADER_SECT);
		bam.setDiskName(Utility.EMPTY);
		bam.setDiskId(Utility.EMPTY);
		bam.setDiskDosType(getCbmDiskValue(headerOffset + 2 ));
		for (int track = 1; track <= D82Constants.D82_TRACKS.length; track++) {
			int pos = getBamTrackPos(track);
			bam.setFreeSectors(track, (byte) getCbmDiskValue(pos));
			for (int i = 1; i <= 4; i++) {
				bam.setTrackBits(track, i, (byte) getCbmDiskValue(pos + i));
			}
		}
		bam.setDiskName(Utility.getCbmString(cbmDisk, headerOffset + 0x06, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, headerOffset + 0x18, DISK_ID_LENGTH));
		checkImageFormat();
	}

	@Override
	public void readDirectory() {
		if (isCpmImage()) {
			// Read CP/M directory here
		} else {
			readDirectory(DIR_TRACK, DIR_SECT, FILE_NUMBER_LIMIT);
			validate(null);
		}
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		feedbackStream.append("setDiskName: '").append(newDiskName).append("', '").append(newDiskID).append("'\n");
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x06, newDiskName, DISK_NAME_LENGTH);
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x18, getHeaderId(newDiskID), DISK_ID_LENGTH);
		// Shifted spaces between the disk name and the ID, and after the DOS type
		Utility.setPaddedString(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x16, Utility.EMPTY, 2);
		Utility.setPaddedString(cbmDisk, getSectorOffset(HEADER_TRACK, HEADER_SECT) + 0x1d, Utility.EMPTY, 4);
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		cbmDisk = new byte[D82_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		if (!isCpmImage()) {
			Utility.copyBytes(D82Constants.NEWD82DATA_1, cbmDisk, 0x00000, 0x43100, D82Constants.NEWD82DATA_1.length);
			Utility.copyBytes(D82Constants.NEWD82DATA_2, cbmDisk, 0x00000, 0x43400, D82Constants.NEWD82DATA_2.length);
			Utility.copyBytes(D82Constants.NEWD82DATA_3, cbmDisk, 0x00000, 0x43700, D82Constants.NEWD82DATA_3.length);
			Utility.copyBytes(D82Constants.NEWD82DATA_4, cbmDisk, 0x00000, 0x43a00, D82Constants.NEWD82DATA_4.length);
			setCbmDiskValue(0x44e00+0, 38);
			setCbmDiskValue(0x44e00+1, 0);
			setCbmDiskValue(0x44e00+2, 'C');
			setCbmDiskValue(0x44f00+1, 0xff);
			setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
			return saveNew(file);
		}
		return false;
	}

	@Override
	public BamTrack[] getBamTable() {
		var bamEntry = new BamTrack[TRACK_COUNT];
		IntStream.range(0, TRACK_COUNT).forEach(trk -> {
			bamEntry[trk] = new BamTrack(trk + getFirstTrack(), MAX_SECTORS + 1);
			Arrays.fill(bamEntry[trk].bam, BamState.INVALID);
		});
		for (int trk = 1; trk <= TRACK_COUNT; trk++) {
			int bitCounter = 1;
			for (int cnt = 1; cnt <= 4; cnt++) {
				for (int bit = 0; bit < 8; bit++) {
					if (bitCounter <= getMaxSectors(trk)) {
						setBamSector(bamEntry, trk, bitCounter++, cnt, bit);
					}
				}
			}
		}
		return bamEntry;
	}

	private void setBamSector(BamTrack[] bamEntry, int trk, int sec, int bamByteNum, int bitNum) {
		if (trk == BAM_TRACK) {
			bamEntry[trk-1].bam[sec] = BamState.RESERVED;
		} else if ((getBam().getTrackBits(trk, bamByteNum) & DiskImage.BYTE_BIT_MASKS[bitNum]) == 0) {
			bamEntry[trk-1].bam[sec] = BamState.USED;
		} else {
			bamEntry[trk-1].bam[sec] = BamState.FREE;
		}
	}

	private int getBamTrackPos(int track) {
		if (track <= 50) {
			return getSectorOffset(BAM_TRACK, BAM_SECT_1) + track * 5 + 1;
		} else if (track <= 100) {
			return getSectorOffset(BAM_TRACK, BAM_SECT_2) + (track - 50) * 5 + 1;
		} else if (track <= 150) {
			return getSectorOffset(BAM_TRACK, BAM_SECT_3) + (track - 100) * 5 + 1;
		} else {
			return getSectorOffset(BAM_TRACK, BAM_SECT_4) + (track - 150) * 5 + 1;
		}
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return D82Constants.D82_TRACKS[track].getOffset() + (BLOCK_SIZE * sector);
	}

	/** DOS 2.7 and later make REL files with a super side sector */
	@Override
	protected boolean hasSuperSideSectors() {
		return true;
	}

	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		if (isCpmImage()) {
			throw new CbmException("Delete not yet implemented for CP/M format.");
		}
		scratchFile(cbmFile, getDirectoryEntryPosition(cbmFile.getDirPosition()));
	}

	@Override
	protected TrackSector getGeosLabelBlock() {
		return new TrackSector(HEADER_TRACK, HEADER_SECT);
	}

	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		readDirectoryBeforeValidation();
		getValidationErrorList().clear();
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
		validateDirEntries(BAM_TRACK, BAM_SECT_1, bamEntry);
		validateFiles(bamEntry);
		// iterate BAM and verify used blocks is matching what we got when following data chains above.
		for (int trk = 1; trk <= getTrackCount(); trk++) {
			for (int sec = 0; sec < getMaxSectors(trk); sec++) {
				validateBamSector(trk, sec, bamEntry[trk][sec], repairList);
			}
		}
		return errors + warnings;
	}

	/**
	 * Follow each file and check its data blocks. A partition is reported with the track and sector of the file
	 * before it, or of the BAM when it is first.
	 */
	private void validateFiles(Boolean[][] bamEntry) {
		validateFiles(bamEntry, new TrackSector(BAM_TRACK, BAM_SECT_1), (t, s, n) -> validateFileData(t, s, bamEntry, n));
	}

	/**
	 * Compare a sector in the BAM with the files, and repair it when asked to.
	 * @param fileFree false when a file uses the sector, null when nothing does
	 */
	private void validateBamSector(int trk, int sec, Boolean fileFree, List<ValidationError.Error> repairList) {
		Boolean bamFree = Boolean.valueOf(isSectorFree(trk,sec));
		if (fileFree == null && bamFree || bamFree.equals(fileFree)) {
			// no action
			return;
		}
		// The BAM can't say used here, as it would have matched
		if (Boolean.FALSE.equals(fileFree)) {
			usedSectorIsFree(trk, sec, repairList);
		} else if (trk != BAM_TRACK && trk != HEADER_TRACK){
			unusedSectorIsAllocated(trk, sec, repairList);
		}
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		int trackPos = getBamTrackPos(track);
		int pos = (sector / 8) + 1;
		int value =  getCbmDiskValue(trackPos + pos) & BYTE_BIT_MASKS[sector & 0x07];
		return value != 0;
	}

	@Override
	public void markSectorFree(int track, int sector) {
		int trackPos = getBamTrackPos(track);
		int pos = (sector / 8) + 1;
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) | BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) + 1);
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		// BAM on 38/1 (track 1-50), 38/3 (track 51-100), 38/6 (track 101-150) and 38/9 (track 151-154)
		// Skip first 6 bytes on BAM sector. 5 bytes per track, the first byte is free sectors.
		int trackPos = getBamTrackPos(track);
		int pos = (sector / 8) + 1;
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) & INVERTED_BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) - 1);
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
		return new TrackSector(DIR_TRACK, DIR_SECT);
	}

	@Override
	protected int getFileNumberLimit() {
		return FILE_NUMBER_LIMIT;
	}

	@Override
	protected int[] getDirSectors() {
		return D82Constants.DIR_SECTORS;
	}

	@Override
	public TrackSector getSector(int offset) {
		return getSector(D82Constants.D82_TRACKS, offset, D82_SIZE);
	}
}
