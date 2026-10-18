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
 * @author wolf
 * @author henrik
 * </pre>
 */
public class D64 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Finds the blocks for files, like the 1541 */
	private final BlockAllocator allocator = new BlockAllocator(this, DIR_TRACK, -1, DIR_TRACK, TRACK_COUNT, C1541_INTERLEAVE);
	/** The normal size of a D64 image (683 * 256) */
	private static final int D64_SIZE = 174848;
	/** Track number of directory track */
	protected static final int DIR_TRACK = 18;
	protected static final int BAM_TRACK = 18;
	protected static final int BAM_SECTOR = 0;
	/** D64 format is restricted to a maximum of 144 directory entries (18 sectors with 8 entries each). Track 18 has 19 sectors, of which the first is the BAM. */
	protected static final int FILE_NUMBER_LIMIT = 144;
	/** Number of tracks */
	private static final int TRACK_COUNT = 35;
	/** Maximum number of sectors on any track */
	private static final int MAX_SECTORS = 21;
	/** CP/M sector skew (distance between two sectors within one allocation unit) */
	private static final int CPM_SECTOR_SKEW = 5;
	/** Number of 256 bytes blocks (3 blocks are not used) */
	private static final int CPM_BLOCK_COUNT = 680;
	/** Blocks per CP/M allocation unit (4 * 256 = 1024). */
	private static final int BLOCKS_PER_ALLOC_UNIT = 4;
	/** The allocation units of 1 kB of C64 CP/M on a 1541 disk, like its disk parameter block (DSM 135) */
	private static final int C64_CPM_ALLOC_UNITS = 136;
	/** The allocation units of 1 kB of C128 CP/M on a single sided disk, which the 680 blocks have room for */
	private static final int C128_CPM_ALLOC_UNITS = 170;

	/**
	 * Constructor
	 * @param imageFormat
	 * @param consoleStream the stream for errors
	 */
	public D64(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		initCbmFile(FILE_NUMBER_LIMIT);
		bam = new CbmBam(D64Constants.D64_TRACKS.length, 4);
	}

	/**
	 * Constructor
	 * @param imageFormat
	 * @param imageData data of a disk image
	 * @param consoleStream the stream for errors
	 */
	public D64(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		initCbmFile(FILE_NUMBER_LIMIT);
		bam = new CbmBam(D64Constants.D64_TRACKS.length, 4);
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(D64Constants.D64_TRACKS.length, 4);
		return readImage(file, DiskImageType.D64);
	}

	/**
	 * Reads the BAM of the D64 image and fills bam[] with entries.<br>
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
		for (byte track = 1; track < D64Constants.D64_TRACKS.length; track++) {
			bam.setFreeSectors(track, (byte) getCbmDiskValue(bamOffset + 4 + (track-1) * 4));
			for (int i = 1; i < 4; i++) {
				bam.setTrackBits(track, i, (byte) getCbmDiskValue(bamOffset + 4 + (track-1) * 4 + i));
			}
		}
		bam.setDiskName(Utility.getCbmString(cbmDisk, bamOffset + 144, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, bamOffset + 162, DISK_ID_LENGTH));
		checkImageFormat();
	}

	/**
	 * Get track/sector from CP/M sector number.
	 * @param num  CP/M sector number
	 * @return TrackSector of specified CP/M sector
	 */
	private TrackSector getCpmTrackSector(int num) {
		int trk = 0;
		int sec = 0;
		if (num >= CPM_BLOCK_COUNT) {
			return null;
		}
		if (imageFormat == DiskImageType.D64_CPM_C64) {
			if (num >= 544) {
				return null;
			}
			trk = num / 17 + 3;
			if (trk >= 18) {
				trk++;
			}
			sec = num % 17;
			return new TrackSector(trk, sec);
		} else if (imageFormat == DiskImageType.D64_CPM_C128) {
			int n = num;
			for (int i=0; i<4; i++) {
				n += D64Constants.CPM_ZONES[i][3];
				if (n < D64Constants.CPM_ZONES[i][2]) {
					trk = D64Constants.CPM_ZONES[i][0] + n / D64Constants.CPM_ZONES[i][1];
					sec = (CPM_SECTOR_SKEW * n) % D64Constants.CPM_ZONES[i][1];
					return new TrackSector(trk, sec);
				}
				n -= D64Constants.CPM_ZONES[i][2];
			}
			return null;
		} else {
			return null;
		}
	}

	@Override
	protected TrackSector getCpmAllocUnitStart(int allocUnit) {
		return getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT + BLOCKS_PER_ALLOC_UNIT - 1) != null
				? getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT) : null;
	}

	@Override
	protected CpmDirectory.Layout getCpmLayout() {
		if (imageFormat == DiskImageType.D64_CPM_C128) {
			return new CpmDirectory.Layout(D64Constants.C128_SS_DIR_TRACK, D64Constants.C128_SS_DIR_SECTORS, false, BLOCKS_PER_ALLOC_UNIT, C128_CPM_ALLOC_UNITS);
		} else if (imageFormat == DiskImageType.D64_CPM_C64) {
			return new CpmDirectory.Layout(D64Constants.C64_SS_DIR_TRACK, D64Constants.C64_SS_DIR_SECTORS, false, BLOCKS_PER_ALLOC_UNIT, C64_CPM_ALLOC_UNITS);
		}
		return null;
	}

	@Override
	protected int getCpmBlockOffset(int allocUnit, int block) {
		var ts = getCpmTrackSector(allocUnit * BLOCKS_PER_ALLOC_UNIT + block);
		return ts != null ? getSectorOffset(ts.getTrack(), ts.getSector()) : -1;
	}

	private void readCpmDirectory() {
		if (imageFormat == DiskImageType.D64_CPM_C128) {
			readCpmDirectory(D64Constants.C128_SS_DIR_TRACK, D64Constants.C128_SS_DIR_SECTORS, false);
		} else if (imageFormat == DiskImageType.D64_CPM_C64) {
			readCpmDirectory(D64Constants.C64_SS_DIR_TRACK, D64Constants.C64_SS_DIR_SECTORS, false);
		}
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return D64Constants.D64_TRACKS[track].getOffset() + (BLOCK_SIZE * sector);
	}

	@Override
	public void readDirectory() {
		if (isCpmImage()) {
			readCpmDirectory();
		} else {
			readDirectory(DIR_TRACK, 1, FILE_NUMBER_LIMIT);
			validate(new ArrayList<>());
		}
	}

	/**
	 * Read a file on a CP/M disk, from its allocation units.
	 */
	@Override
	protected byte[] getCpmFileData(int number) throws CbmException {
		feedbackStream.append("getFileData: CP/M mode.\n");
		if (!(getCbmFile(number) instanceof CpmFile)) {
			throw new CbmException("CP/M format but not a CP/M file.\n");
		}
		CpmFile cpm = (CpmFile)getCbmFile(number);
		var data = new byte[ cpm.getRecordCount() * CPM_RECORD_SIZE ];
		int dstPos = 0;
		for (Integer au : cpm.getAllocList()) {
			for (int r=0; r < BLOCKS_PER_ALLOC_UNIT; r++) {
				TrackSector ts = getCpmTrackSector(au * BLOCKS_PER_ALLOC_UNIT + r);
				if (ts == null) {
					throw new CbmException("Failed to find track/sector for allocation unit " + au + ".\n");
				}
				int srcPos = getSectorOffset(ts.getTrack(),  ts.getSector());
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
	 * Determine if a sector is free<BR>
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
	 * Writes a new D64 file<BR>
	 * @param file	the file
	 * @param newDiskName	the new name (label) of the disk
	 * @param newDiskID	the new disk-ID
	 * @return <code>true</code> when writing of the D64 file was successful
	 */
	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID){
		cbmDisk = new byte[D64_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		if (!isCpmImage()) {
			Utility.copyBytes(D64Constants.NEWD64DATA, cbmDisk, 0x00000, 0x16500, D64Constants.NEWD64DATA.length);
			setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
			return saveNew(file);
		} else if (imageFormat == DiskImageType.D64_CPM_C128) {
			// Like C128 CP/M formats a single sided disk: CBM in the boot block, which ends with 0 for single sided
			writeEmptyCpmDirectory(D64Constants.C128_SS_DIR_TRACK, D64Constants.C128_SS_DIR_SECTORS);
			cbmDisk[0] = 'C';
			cbmDisk[1] = 'B';
			cbmDisk[2] = 'M';
			cbmDisk[255] = 0x00;
			writeCpmBam(getSectorOffset(BAM_TRACK, BAM_SECTOR), 1, 5, true, CPM_DISKNAME_1);
			return saveNew(file);
		} else if (imageFormat == DiskImageType.D64_CPM_C64) {
			writeEmptyCpmDirectory(D64Constants.C64_SS_DIR_TRACK, D64Constants.C64_SS_DIR_SECTORS);
			writeCpmBam(getSectorOffset(BAM_TRACK, BAM_SECTOR), BAM_TRACK, 1, false, CPM_DISKNAME_2);
			return saveNew(file);
		} else {
			return false;
		}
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
		return D64Constants.D64_TRACKS[trackNumber].getSectors();
	}

	@Override
	public String toString() {
		var buf = new StringBuilder();
		buf.append("D64[");
		buf.append(" compressed=").append(compressed);
		buf.append(" imageFormat=").append(imageFormat);
		buf.append(" blocksFree=").append(getBlocksFree());
		buf.append(" cbmFile=[");
		for (int i=0; i<getCbmFileSize() && i<filesUsedCount; i++) {
			if (i>0) {
				buf.append(", ");
			}
			buf.append(this.getCbmFile(i));
		}
		buf.append(']');
		buf.append(" filesUsedCount=").append(filesUsedCount);
		buf.append(']');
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
		if (isCpmImage()) {
			deleteCpmFile(cbmFile);
			return;
		}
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
		if (isCpmImage()) {
			return validateCpm(D64Constants.C128_SS_DIR_SECTORS.length / BLOCKS_PER_ALLOC_UNIT);
		}
		// init to null
		var bamEntry = new Boolean[getTrackCount() + 1][getMaxSectorCount()];
		for (Boolean[] trk : bamEntry) {
			Arrays.fill(trk, null);
		}
		// read all the chains of BAM/directory blocks. Mark each block as used and also check that
		// the block is not already marked as used. It would mean a block is referred to twice.
		// first check the chain of directory blocks.
		int track = BAM_TRACK;
		int sector = BAM_SECTOR;
		errors = 0;
		warnings = 0;
		validateDirEntries(track, sector, bamEntry);
		validateFiles(bamEntry, new TrackSector(track, sector), (t, s, n) -> validateFileData(t, s, bamEntry, n));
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
			if (bamFree) {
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
			if (repairList != null && repairList.contains(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH)) {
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
		return D64Constants.DIR_SECTORS;
	}

	@Override
	public TrackSector getSector(int offset) {
		return getSector(D64Constants.D64_TRACKS, offset, D64_SIZE);
	}
}
