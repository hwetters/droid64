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
public class D71 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Finds the blocks for files, like the 1571. The BAM track of the second side is not used. */
	private final BlockAllocator allocator = new BlockAllocator(this, BAM_TRACK_1, BAM_TRACK_2, DIR_TRACK, TRACK_COUNT, C1571_INTERLEAVE);
	/** D71 format is restricted to a maximum of 144 directory entries (18 sectors with 8 entries each). Track 18 has 19 sectors, of which the first is the BAM. */
	protected static final int FILE_NUMBER_LIMIT = 144;
	/** Number of tracks */
	private static final int TRACK_COUNT = 70;
	/** Maximum number of sectors on any track */
	private static final int MAX_SECTORS = 21;
	/** The normal size of a D71 image (1366 * 256) */
	private static final  int D71_SIZE = 349696;
	/** Track number of directory */
	private static final int DIR_TRACK   = 18;
	/** Sector number of directory */
	private static final int DIR_SECT    = 1;
	/** The sectors on the directory track which new directory blocks are put in */
	private static final int[] DIR_SECTORS = {
			1, 4, 7, 10, 13, 16,
			2, 5, 8, 11, 14, 17,
			3, 6, 9, 12, 15, 18 };
	/** Track number of BAM 1 */
	protected static final int BAM_TRACK_1 = 18;
	/** Track number of BAM 2 */
	protected static final int BAM_TRACK_2 = 53;
	/** Sector number of BAM 1 and 2 */
	protected static final int BAM_SECT  = 0;
	/** CP/M sector skew (distance between two sectors within one allocation unit) */
	private static final int CPM_SECTOR_SKEW = 5;
	/** Number of 256 bytes blocks (3 blocks are not used) */
	private static final int CPM_BLOCK_COUNT = 680;

	private static final int BLOCKS_PER_ALLOC_UNIT = 8;
	/** The allocation units of 2 kB of C128 CP/M on a double sided disk, which the 1360 blocks have room for */
	private static final int CPM_ALLOC_UNITS = 170;

	public D71(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		bam = new CbmBam(D71Constants.D71_TRACKS.length, 4);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	public D71(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		bam = new CbmBam(D71Constants.D71_TRACKS.length, 4);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return D71Constants.D71_TRACKS[trackNumber].getSectors();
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
		bam = new CbmBam(D71Constants.D71_TRACKS.length, 4);
		return readImage(file, DiskImageType.D71);
	}

	@Override
	public void readBAM() {
		int bamOffset1 = getSectorOffset(BAM_TRACK_1, BAM_SECT);
		int bamOffset2 = getSectorOffset(BAM_TRACK_2, BAM_SECT);
		bam.setDiskName(Utility.EMPTY);
		bam.setDiskId(Utility.EMPTY);
		bam.setDiskDosType(getCbmDiskValue(bamOffset1 + 2 ));
		for (byte track = 1; track <= D71Constants.D71_TRACKS.length; track++) {
			if (track <= 35) {
				bam.setFreeSectors(track, (byte) getCbmDiskValue(bamOffset1 + 0x04 + (track-1) * 4));
				for (int i = 1; i < 4; i++) {
					bam.setTrackBits(track, i, (byte) getCbmDiskValue(bamOffset1 + 0x04 + (track-1) * 4 + i));
				}
			} else {
				bam.setFreeSectors(track, (byte) getCbmDiskValue(bamOffset1 + 0xdd + (track-1-35) * 1));
				for (int i = 0; i < 3; i++) {
					bam.setTrackBits(track, i+1, (byte) getCbmDiskValue(bamOffset2 + (track-36) * 3 + i));
				}
			}
		}
		bam.setDiskName(Utility.getCbmString(cbmDisk, bamOffset1 + 0x90, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, bamOffset1 + 0xa2, DISK_ID_LENGTH));
		checkImageFormat();
	}

	@Override
	public void readDirectory() {
		if (isCpmImage()) {
			readCpmDirectory(D71Constants.C128_DS_DIR_TRACK, D71Constants.C128_DS_DIR_SECTORS, false);
		} else {
			readDirectory(DIR_TRACK, DIR_SECT, FILE_NUMBER_LIMIT);
			validate(new ArrayList<>());
		}
	}

	/**
	 * Get track/sector from CP/M sector number.
	 * @param sector  CP/M sector number
	 * @return TrackSector of specified CP/M sector
	 */
	@Override
	protected TrackSector getCpmAllocUnitStart(int allocUnit) {
		return getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT + BLOCKS_PER_ALLOC_UNIT - 1) != null
				? getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT) : null;
	}

	@Override
	protected CpmDirectory.Layout getCpmLayout() {
		return isCpmImage() ? new CpmDirectory.Layout(D71Constants.C128_DS_DIR_TRACK, D71Constants.C128_DS_DIR_SECTORS, false, BLOCKS_PER_ALLOC_UNIT, CPM_ALLOC_UNITS) : null;
	}

	@Override
	protected int getCpmBlockOffset(int allocUnit, int block) {
		var ts = getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT + block);
		return ts != null ? getSectorOffset(ts.getTrack(), ts.getSector()) : -1;
	}

	private TrackSector getCpmTrackSector(int sector) {
		int num = sector;
		int upperHalf = 0;
		int trk = 0;
		int sec = 0;
		if (num >= CPM_BLOCK_COUNT) {
			num = num - CPM_BLOCK_COUNT;
			upperHalf = 35;
			if (num >= CPM_BLOCK_COUNT) {
				return null;
			}
		}
		for (int i=0; i<4; i++) {
			num += D71Constants.CPM_ZONES[i][3];
			if (num < D71Constants.CPM_ZONES[i][2]) {
				trk = D71Constants.CPM_ZONES[i][0] + num / D71Constants.CPM_ZONES[i][1];
				sec = (CPM_SECTOR_SKEW * num) % D71Constants.CPM_ZONES[i][1];
				return new TrackSector(trk + upperHalf, sec);
			}
			num -= D71Constants.CPM_ZONES[i][2];
		}
		return null;
	}

	/**
	 * Read a file on a CP/M disk, from its allocation units.
	 */
	@Override
	protected byte[] getCpmFileData(int number) throws CbmException {
		feedbackStream.append("getFileData: CP/M mode.\n");
		if (!(getCbmFile(number) instanceof CpmFile)) {
			throw new CbmException("Not yet implemented for CP/M format.");
		}
		CpmFile cpm = (CpmFile)getCbmFile(number);
		byte[] data = new byte[ cpm.getRecordCount() * CPM_RECORD_SIZE ];
		int dstPos = 0;
		for (Integer au : cpm.getAllocList()) {
			for (int r=0; r < BLOCKS_PER_ALLOC_UNIT; r++) {
				TrackSector ts = getCpmTrackSector(au * BLOCKS_PER_ALLOC_UNIT + r);
				if (ts == null) {
					throw new CbmException("Failed to find track/sector for allocation unit " + au + ".\n");
				}
				int srcPos = getSectorOffset(ts.getTrack(), ts.getSector());
				int count = Math.min(BLOCK_SIZE, data.length - dstPos);
				System.arraycopy(cbmDisk, srcPos, data, dstPos, count);
				dstPos += count;
			}
		}
		return data;
	}

	/**
	 * Mark a sector in BAM as used.
	 * @param track trackNumber
	 * @param sector sectorNumber
	 */
	@Override
	public void markSectorUsed(int track, int sector) {
		int trackPos;
		int freePos;
		if (track <= 35) {
			trackPos = getSectorOffset(BAM_TRACK_1, BAM_SECT) + 4 * (track);
			freePos = trackPos;
		} else {
			trackPos = getSectorOffset(BAM_TRACK_2, BAM_SECT) + 3 * (track - 36);
			freePos = getSectorOffset(BAM_TRACK_1, BAM_SECT) + 0xdd + (track - 36);
		}
		int pos = (sector / 8) + (track<=35 ? 1 : 0);
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) & INVERTED_BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(freePos, getCbmDiskValue(freePos) - 1);
	}

	/**
	 * Mark a sector in BAM as free.
	 * @param track trackNumber
	 * @param sector sectorNumber
	 */
	@Override
	public void markSectorFree(int track, int sector) {
		int trackPos;
		int freePos;
		if (track <= 35) {
			trackPos = getSectorOffset(BAM_TRACK_1, BAM_SECT) + 4 * (track);
			freePos = trackPos;
		} else {
			trackPos = getSectorOffset(BAM_TRACK_2, BAM_SECT) + 3 * (track - 36);
			freePos = getSectorOffset(BAM_TRACK_1, BAM_SECT) + 0xdd + (track - 36);
		}
		int pos = (sector / 8) + (track<=35 ? 1 : 0);
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) | BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(freePos, getCbmDiskValue(freePos) + 1);
	}

	/**
	 * Determine if a sector is free.
	 * @param track the track number of sector to check
	 * @param sector the sector number of sector to check
	 * @return when True, the sector is free; otherwise used
	 */
	@Override
	public boolean isSectorFree(int track, int sector) {
		int trackPos;
		if (track <= 35) {
			trackPos = getSectorOffset(BAM_TRACK_1, BAM_SECT) + 4 * (track) + 1;
		} else {
			trackPos = getSectorOffset(BAM_TRACK_2, BAM_SECT) + 3 * (track - 36);
		}
		int value =  getCbmDiskValue(trackPos + (sector / 8)) & BYTE_BIT_MASKS[sector & 0x07];
		return value != 0;
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		feedbackStream.append("setDiskName('").append(newDiskName).append("', '").append(newDiskID).append("')\n");
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(BAM_TRACK_1, BAM_SECT) + 144, newDiskName, DISK_NAME_LENGTH);
		Utility.setPetsciiPadded(cbmDisk, getSectorOffset(BAM_TRACK_1, BAM_SECT) + 162, getHeaderId(newDiskID), DISK_ID_LENGTH);
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		cbmDisk = new byte[D71_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		if (isCpmImage()) {
			// Like C128 CP/M formats a double sided disk: CBM in the boot block, which ends with 0xff for double sided
			writeEmptyCpmDirectory(D71Constants.C128_DS_DIR_TRACK, D71Constants.C128_DS_DIR_SECTORS);
			cbmDisk[0] = 'C';
			cbmDisk[1] = 'B';
			cbmDisk[2] = 'M';
			cbmDisk[255] = (byte) 0xff;
			int bamOffset = getSectorOffset(BAM_TRACK_1, BAM_SECT);
			writeCpmBam(bamOffset, 1, 5, true, CPM_DISKNAME_1);
			// The BAM block of the second side is a copy, as CP/M writes it
			System.arraycopy(cbmDisk, bamOffset, cbmDisk, getSectorOffset(BAM_TRACK_2, BAM_SECT), BLOCK_SIZE);
			return saveNew(file);
		}
		Utility.copyBytes(D71Constants.NEWD71BAM1DATA, cbmDisk, 0x00000, 0x16500, D71Constants.NEWD71BAM1DATA.length);
		Utility.copyBytes(D71Constants.NEWD71BAM2DATA, cbmDisk, 0x00000, 0x41000, D71Constants.NEWD71BAM2DATA.length);
		setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
		return saveNew(file);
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
			for (int cnt = 1; cnt < 4; cnt++) {
				for (int bit = 0; bit < 8; bit++) {
					if (bitCounter > getMaxSectors(trk)) {
						break;
					} else if (trk == BAM_TRACK_1 || trk == BAM_TRACK_2) {
						bamEntry[trk-1].bam[bitCounter++] = BamState.RESERVED;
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
	public int getSectorOffset(int track, int sector) {
		return D71Constants.D71_TRACKS[track].getOffset() + (BLOCK_SIZE * sector);
	}

	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		if (isCpmImage()) {
			deleteCpmFile(cbmFile);
			return;
		}
		scratchFile(cbmFile, getDirectoryEntryPosition(cbmFile.getDirPosition()));
	}

	@Override
	protected TrackSector getGeosLabelBlock() {
		return new TrackSector(BAM_TRACK_1, BAM_SECT);
	}

	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		readDirectoryBeforeValidation();
		getValidationErrorList().clear();
		if (isCpmImage()) {
			return validateCpm(D71Constants.C128_DS_DIR_SECTORS.length / BLOCKS_PER_ALLOC_UNIT);
		}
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
		validateDirEntries(BAM_TRACK_1, BAM_SECT, bamEntry);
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
		validateFiles(bamEntry, new TrackSector(BAM_TRACK_1, BAM_SECT), (t, s, n) -> validateFileData(t, s, bamEntry, n));
	}

	/**
	 * Compare a sector in the BAM with the files, and repair it when asked to.
	 * @param fileFree false when a file uses the sector, null when nothing does
	 */
	private void validateBamSector(int trk, int sec, Boolean fileFree, List<ValidationError.Error> repairList) {
		var bamFree = Boolean.valueOf(isSectorFree(trk,sec));
		if (fileFree == null && bamFree || fileFree != null && bamFree.equals(fileFree)) {
			// no action
			return;
		}
		// The BAM can't say used here, as it would have matched
		if (Boolean.FALSE.equals(fileFree)) {
			usedSectorIsFree(trk, sec, repairList);
		} else if (trk != BAM_TRACK_1 && trk != BAM_TRACK_2){
			unusedSectorIsAllocated(trk, sec, repairList);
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
		return new TrackSector(DIR_TRACK, DIR_SECT);
	}

	@Override
	protected int getFileNumberLimit() {
		return FILE_NUMBER_LIMIT;
	}

	@Override
	protected int[] getDirSectors() {
		return DIR_SECTORS;
	}

	@Override
	public TrackSector getSector(int offset) {
		return getSector(D71Constants.D71_TRACKS, offset, D71_SIZE);
	}
}
