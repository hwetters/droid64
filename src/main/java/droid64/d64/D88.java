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
 * Created on 2019-Jan-15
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
public class D88 extends CbmDosImage {

	private static final long serialVersionUID = 1L;
	/** Max number of directory entries in image : (26*2-1)*8 = 408 */
	protected static final int FILE_NUMBER_LIMIT = 408;
	/** The normal size of a D88 image (77 * 52 * 256) */
	private static final int D88_SIZE       = 1025024;
	/** Maximum number of sectors on any track */
	private static final int MAX_SECTORS    = 52;
	/** Number of tracks of image */
	private static final int TRACK_COUNT	= 77;
	/** Double sided, thus two heads. */
	private static final int HEAD_COUNT = 2;
	/** Array with track/sector to BAM sectors */
	private transient TrackSector[] bamSectors = {null, null, null, null}; // 0-24, 25-49, 50-74, 75-76
	/** 1 byte for free sectors on track, and one bit per sector (5 bytes / 40 bits) for each head */
	private static final int BYTES_PER_BAM_GROUP = 5;
	/** The last sector number of a track. The sectors are 1 to 26 on one side, and 33 to 58 on the other. */
	private static final int LAST_SECTOR = 58;

	public D88(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_GROUP * HEAD_COUNT - 1);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	public D88(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_GROUP * HEAD_COUNT - 1);
		initCbmFile(FILE_NUMBER_LIMIT);
	}

	@Override
	protected TrackSector getDirBlock() {
		return new TrackSector(cbmDisk[0x04] & 0xff, cbmDisk[0x05] & 0xff);
	}

	private TrackSector getHeaderBlock() {
		return new TrackSector(cbmDisk[0x06] & 0xff, cbmDisk[0x07] & 0xff);
	}

	private TrackSector[] getBamSectors() {
		try {
			int i=0;
			for (TrackSector t = new TrackSector(getCbmDiskValue(0, 1, 0x08), getCbmDiskValue(0, 1, 0x09));
					t.track != 0xff && i < bamSectors.length; t = nextBlock(t)) {
				bamSectors[i++] = t;
			}
		} catch (IndexOutOfBoundsException | CbmException e) {
			// ignore
		}
		return bamSectors;
	}

	private TrackSector nextBlock(TrackSector ts) throws CbmException {
		verifyTrackSector(ts.track, ts.sector);
		return new TrackSector(getCbmDiskValue(ts.track, ts.sector, 0), getCbmDiskValue(ts.track, ts.sector, 1));
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return MAX_SECTORS;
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
	public int getBlocksFree() {
		int blocksFree = 0;
		if (cbmDisk != null) {
			for (int track = getFirstTrack(); track < getTrackCount() + getFirstTrack(); track++) {
				blocksFree += bam.getFreeSectors(track + 1);
			}
		}
		return blocksFree;
	}
	@Override
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(TRACK_COUNT, BYTES_PER_BAM_GROUP * HEAD_COUNT - 1);
		return readImage(file, DiskImageType.D88);
	}

	@Override
	public void readBAM() {
		getBamSectors();
		int headerOffset = getSectorOffset(getHeaderBlock());
		bam.setDiskName(Utility.getCbmString(cbmDisk, headerOffset + 0x06, DISK_NAME_LENGTH));
		bam.setDiskId(Utility.getCbmString(cbmDisk, headerOffset + 0x18, DISK_ID_LENGTH));
		bam.setDiskDosType(getCbmDiskValue(headerOffset + 2 ));
		for (int track = 0; track < TRACK_COUNT; track++) {
			int pos = getBamTrackPos(track);
			if (track==0) {
				bam.setFreeSectors(track+1,0);
			} else {
				bam.setFreeSectors(track+1, getCbmDiskValue(pos) + getCbmDiskValue(pos + BYTES_PER_BAM_GROUP));
			}
			for (int i = 1; i < BYTES_PER_BAM_GROUP; i++) {
				bam.setTrackBits(track+1, i, getCbmDiskValue(pos + i));
				bam.setTrackBits(track+1, i + BYTES_PER_BAM_GROUP-1, getCbmDiskValue(pos + i + BYTES_PER_BAM_GROUP ));
			}
		}
		checkImageFormat();
	}

	@Override
	public void verifyTrackSector(int track, int sector) throws CbmException {
		if (track < getFirstTrack() || track > getTrackCount() + getFirstTrack()) {
			throw new CbmException("Track " + track + " is not valid.");
		} else if ((sector > 26 && sector < 33)
				|| sector < getFirstSector()
				|| sector > 58) {
			throw new BadSectorException("Invalid sector:", track, sector);
		}
	}

	@Override
	public int getFirstTrack() {
		return 0;
	}

	@Override
	public int getFirstSector() {
		return 1;
	}

	/** Sectors 1 to 26 are on one side, and 33 to 58 on the other. */
	@Override
	public int getSectorForColumn(int column) {
		return column <= 26 ? column : column + 6;
	}

	@Override
	public void readDirectory() {
		if (isCpmImage()) {
			// Read CP/M directory here
		} else {
			TrackSector dirBlock = getDirBlock();
			readDirectory(dirBlock.track, dirBlock.sector, FILE_NUMBER_LIMIT);
			validate(null);
		}
	}

	/**
	 * Find a sector for the first block of the file: on GEOS disks with the other routine, otherwise on the track
	 * nearest the directory track which has free sectors. The tracks are numbered from 0, and the BAM from 1.
	 * @return track/sector or null if none is available.
	 */
	@Override
	protected TrackSector findFirstCopyBlock() {
		TrackSector dirBlock = getDirBlock();
		TrackSector block;
		if (geosFormat) {
			// GEOS formatted disk, so use the other routine, from track one upwards.
			block = findNextCopyBlock(new TrackSector(0, 1));
		} else {
			int track = findTrackNearDirTrack(dirBlock.track);
			// Disk full when no track has any free blocks.
			block = track >= 0 ? new TrackSector(track, findFirstFreeSector(track)) : null;
		}
		if (block != null) {
			feedbackStream.append("firstCopyBlock: The first block will be ").append(block.track).append('/').append(block.sector).append(".\n");
		} else {
			feedbackStream.append("firstCopyBlock: Error: Disk is full!\n");
		}
		return block;
	}

	/**
	 * Look at the tracks just below and above the directory track, and then further away.
	 * @return the first track with at least one free sector, or -1 when there is none
	 */
	private int findTrackNearDirTrack(int dirTrack) {
		for (int distance = 1; distance < 200; distance++) {
			int below = dirTrack - distance;
			if (below >= getFirstTrack() && below < TRACK_COUNT+getFirstTrack() && below != dirTrack && hasFreeSector(below)) {
				return below;
			}
			int above = dirTrack + distance;
			// The tracks are numbered from 0, so the last one is before TRACK_COUNT
			if (above < TRACK_COUNT && above != dirTrack && hasFreeSector(above)) {
				return above;
			}
		}
		return -1;
	}

	/**
	 * @return true when the track has a free sector. A track which the free counters in the BAM say has free sectors,
	 * but which has none, is skipped: the disk needs to be validated.
	 */
	private boolean hasFreeSector(int track) {
		if (!isTrackFree(track+1)) {
			return false;
		}
		if (findFirstFreeSector(track) >= 0) {
			return true;
		}
		feedbackStream.append("Warning: Track ").append(track).append(" should have at least one free sector, but didn't.\n");
		return false;
	}

	/**
	 * @return the first free sector of the track, or -1 when none is free. The sectors are 1 to 26 and 33 to 58.
	 */
	private int findFirstFreeSector(int track) {
		int sector = 1;
		while (sector <= 58) {
			if (isSectorFree(track, sector)) {
				return sector;
			}
			sector++;
			if (sector > 26 && sector < 33) {
				sector = 33;
			}
		}
		return -1;
	}

	/**
	 * Find a sector for the next block of the file, after the block: an interleave away on the same track, or on the
	 * next track away from the directory track.
	 * @param block the last block of the file, which is changed to the next one
	 * @return the block, or null when there are no free blocks left
	 */
	@Override
	protected TrackSector findNextCopyBlock(TrackSector block) {
		TrackSector dirBlock = getDirBlock();
		if ((block.track == 0) || (block.track >= TRACK_COUNT)) {
			// If we somehow already ran off the disk then there are no more free sectors left.
			return null;
		}
		int tries = 3;
		boolean found = false;
		int curTrack = block.track;		// Remember the current track number.
		while (!found && tries > 0) {
			// Keep trying until we find a free sector or run out of tries.
			if (isTrackFree(block.track+1)) {
				// If there's, at least, one free sector on the track then get searching.
				setFirstSector(block, curTrack);
				found = findFreeSector(block, dirBlock.track);
				if (!found) {
					tries = skipFullTrack(block, tries, dirBlock.track);
				}
			} else {
				tries = nextTrack(block, tries, dirBlock.track);
			}
		}
		return found ? block : null;
	}

	/**
	 * Set the sector of the block to the first sector to try on its track. The sectors are 1 to 26 and 33 to 58.
	 * @param curTrack the track of the last block of the file
	 */
	private void setFirstSector(TrackSector block, int curTrack) {
		if (block.track == curTrack || !geosFormat) {
			// If this is a non-GEOS disk or we're still on the same track of a GEOS-formatted disk then...
			block.sector = block.sector + C1581_INTERLEAVE;	// Move away an "interleave" number of sectors.
			if (geosFormat && block.track >= 25) {
				// Empirical GEOS optimization, get one sector backwards if over track 25.
				block.sector = belowGap(block.sector - 1);
			}
		} else {
			// For a different track of a GEOS-formatted disk, use sector skew.
			// As written: the shift is by 1 + 4 + C1581_INTERLEAVE. The distance is used, as a lower track must not give a negative sector.
			block.sector = Math.abs(block.track - curTrack) << 1 + 4 + C1581_INTERLEAVE;
		}
		while (block.sector > 58) {
			// If we ran off the track then correct the result.
			block.sector = block.sector - 58 + 1;	// Subtract the number of sectors on the track.
			if (block.sector > 0 && !geosFormat) {
				// Empirical optimization, get one sector backwards if beyond sector zero.
				block.sector = belowGap(block.sector - 1);
			}
		}
	}

	/**
	 * @return the sector, or 26 for a sector in the gap between 26 and 33, where there are no sectors
	 */
	private static int belowGap(int sector) {
		return sector > 26 && sector < 33 ? 26 : sector;
	}

	/**
	 * Look for a free sector on the track of the block, from its sector and on, around the track. The directory track
	 * is not used.
	 * @return true when one was found, which is set in the block
	 */
	private boolean findFreeSector(TrackSector block, int dirTrack) {
		int curSector = block.sector;	// Remember the first sector to be checked.
		boolean found;
		do {
			found = isSectorFree(block.track, block.sector) && block.track!=dirTrack;
			if (!found) {
				block.sector++;	// Try next sector
			}
			if (block.sector > 26 && block.sector < 33) {
				block.sector = 33;
			}
			if (block.sector > 58) {
				block.sector = 1;	// Went off track, wrap around to sector 1.
			}
		} while (!found && block.sector != curSector);	// Continue until finding a free sector, or we are back on the curSector again.
		return found;
	}

	/**
	 * According to the free sector counter in BAM, the track should have free sectors, but it didn't. Try a different
	 * track. Obviously, this disk needs to be validated.
	 * @return the tries left
	 */
	private int skipFullTrack(TrackSector block, int tries, int dirTrack) {
		feedbackStream.append("Warning: Track ").append(block.track).append(" should have at least one free sector, but didn't.");
		if (block.track > getFirstTrack() && block.track <= dirTrack) {
			block.track = block.track - 1 ;
		} else if (block.track < TRACK_COUNT - 1 && block.track > dirTrack) {
			block.track = block.track + 1 ;
			if (block.track == getHeaderBlock().track) {
				block.track = block.track + 1 ;
			}
		} else {
			// On the first or last track: go on from the other side of the directory, as nextTrack does
			return nextTrack(block, tries, dirTrack);
		}
		return tries;
	}

	/**
	 * The track is full: move away from the directory track, and to the other side of it when the disk ends.
	 * @return the tries left
	 */
	private int nextTrack(TrackSector block, int tries, int dirTrack) {
		if (block.track == dirTrack) {
			// If we already tried the directory track then there are no more tries.
			return 0;
		}
		if (block.track < dirTrack) {
			block.track --;	//If we're below the directory track then move one track downwards.
			if (block.track < getFirstTrack()) {
				block.track = dirTrack + 1; //If we ran off the disk then step back to the track just above the directory track and 1 the sector number.
				block.sector = 1;
				//If there are no tracks available above the directory track then there are no tries left; otherwise just decrease the number of tries.
				return block.track < TRACK_COUNT ? tries - 1 : 0;
			}
		} else {
			block.track++;	//If we're above the directory track then move one track upwards.
			if (block.track == dirTrack) {
				block.track++;
			}
			if (block.track >= TRACK_COUNT) {
				block.track = dirTrack - 1;	//If we ran off the disk then step back to the track just below the directory track and 1 the sector number.
				block.sector = 1;
				//If there are no tracks available below the directory track then there are no tries left; otherwise just decrease the number of tries.
				return block.track >= getFirstTrack() ? tries - 1 : 0;
			}
		}
		return tries;
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		feedbackStream.append("setDiskName: '").append(newDiskName).append("', '").append(newDiskID).append("'\n");
		int headerPos = getSectorOffset(getHeaderBlock());
		Utility.setPetsciiPadded(cbmDisk, headerPos + 0x06, newDiskName, DISK_NAME_LENGTH);
		Utility.setPetsciiPadded(cbmDisk, headerPos + 0x18, getHeaderId(newDiskID), DISK_ID_LENGTH);
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		cbmDisk = new byte[D88_SIZE];
		Arrays.fill(cbmDisk, (byte) 0);
		if (!isCpmImage()) {
			// BadSectorBlock (0/2), ?? (00/ff), dirBlock (38/10), headerBlock (38/20), BAM (1/1)
			int[] hdr= {0, 2, 0, 0xff, 38, 10, 38, 20, 1, 1, 0x30, 0x31};
			for (int i=0; i<hdr.length;i++) {
				setCbmDiskValue(i, hdr[i]);
			}
			Arrays.fill(cbmDisk, BLOCK_SIZE, BLOCK_SIZE*2, (byte) 0xff);	// no bad sectors
			int[][] bamSectorSetup = {
					{ 1,1,  26,1, -1,-1,  0,24},
					{26,1,  51,1,  1,1,  25,49},
					{51,1,  76,1, 26,1,  50,74},
					{76,1, -1,-1, 51,1,  75,76}};
			prepareBam(bamSectorSetup);

			setCbmDiskValue(0x7cb00, 38);
			setCbmDiskValue(0x7cb01, 10);
			setCbmDiskValue(0x7cb1b, '3');
			setCbmDiskValue(0x7cb1c, 'A');
			// track 0:  reserve 0/1 and 0/2  in BAM
			setCbmDiskValue(1, 1, 6, 24);
			setCbmDiskValue(1, 1, 7, 0xf8);
			// track 1: reserve BAM1 1/1
			setCbmDiskValue(1, 1, 16, 25);
			setCbmDiskValue(1, 1, 17, 0xfc);
			// track 26: reserve BAM2 26/1
			setCbmDiskValue(26, 1, 16, 25);
			setCbmDiskValue(26, 1, 17, 0xfc);
			// track 51: reserve BAM3 51/1
			setCbmDiskValue(51, 1, 16, 25);
			setCbmDiskValue(51, 1, 17, 0xfc);
			// track 76: reserve BAM4 76/1
			setCbmDiskValue(76, 1, 16, 25);
			setCbmDiskValue(76, 1, 17, 0xfc);

			// track 38: reserve dirblock1 (38/10) and headerblock (38/20)
			setCbmDiskValue(26, 1, 0x88, 24);
			setCbmDiskValue(26, 1, 0x89, 0xfe);
			setCbmDiskValue(26, 1, 0x8a, 0xfb);
			setCbmDiskValue(26, 1, 0x8b, 0xef);
			setCbmDiskValue(26, 1, 0x8c, 0x07);

			setCbmDiskValue(38, 10, 1, 0xff);	// first dir block pointer to next.

			setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_ID_LENGTH));
			return saveNew(file);
		}
		return false;
	}

	/**
	 * Setup BAM for all tracks where all valid blocks are free.
	 * Argument is a 2D matrix where each row is:
	 * <ol start="0">
	 * <li>thisBamTrack</li><li>thisBamSector</li><li>nextBamTrack</li><li>nextbamSector</li><li>previousBamTrack</li><li>previousBamSector</li><li>firstTrack</li><li>lastTrack</li>
	 * </ol>
	 * @param bam
	 */
	private void prepareBam(int[][] bam) {
		int[] bamBytes = {26, 0xfe, 0xff, 0xff, 0x07};
		for (int b=0; b<bam.length; b++) {
			int pos = getSectorOffset(bam[b][0], bam[b][1]);
			// next bam
			setCbmDiskValue(pos+0, bam[b][2]);
			setCbmDiskValue(pos+1, bam[b][3]);
			// previous bam
			setCbmDiskValue(pos+2, bam[b][4]);
			setCbmDiskValue(pos+3, bam[b][5]);
			// first/last tracks
			setCbmDiskValue(pos+4, bam[b][6]);
			setCbmDiskValue(pos+5, bam[b][7] + 1);
			int numTracks = bam[b][7] - bam[b][6];
			for (int i = 0; i <= numTracks; i++) {
				for (int n=0; n  < bamBytes.length;n++) {
					setCbmDiskValue(pos+6 + i*BYTES_PER_BAM_GROUP*2 + n, bamBytes[n]);	// head 0
					setCbmDiskValue(pos+6 + i*BYTES_PER_BAM_GROUP*2 + n + bamBytes.length, bamBytes[n]);	// head 1
				}
			}
		}
	}

	@Override
	public BamTrack[] getBamTable() {
		 var bamEntry = new BamTrack[TRACK_COUNT];
		IntStream.range(0, TRACK_COUNT).forEach(trk -> {
			bamEntry[trk] = new BamTrack(trk, MAX_SECTORS + 1);
			Arrays.fill(bamEntry[trk].bam, BamState.INVALID);
		});
		for (int trk = getFirstTrack(); trk < TRACK_COUNT + getFirstTrack(); trk++) {
			for (int s=1; s<=26; s++) {
				if (trk ==0) {
					bamEntry[trk].bam[s] = BamState.RESERVED;
					bamEntry[trk].bam[s+26] = BamState.RESERVED;
				} else {
					boolean u1 = (bam.getTrackBits(trk+1, (s/8)+1) & DiskImage.BYTE_BIT_MASKS[s%8]) == 0;
					bamEntry[trk].bam[s] = u1 ? BamState.USED : BamState.FREE;

					boolean u2 = (bam.getTrackBits(trk+1, (s/8)+1+4) & DiskImage.BYTE_BIT_MASKS[s%8]) == 0;
					bamEntry[trk].bam[s+26] = u2 ? BamState.USED : BamState.FREE;
				}
			}
		}
		return bamEntry;
	}

	private int getBamTrackPos(int track) {
		if (track <= 24 ) {
			return getSectorOffset(bamSectors[0]) + track * BYTES_PER_BAM_GROUP*2 + 6;
		} else if (track <= 49) {
			return getSectorOffset(bamSectors[1]) + (track - 25) * BYTES_PER_BAM_GROUP*2 + 6;
		} else if (track <= 74) {
			return getSectorOffset(bamSectors[2]) + (track - 50) * BYTES_PER_BAM_GROUP*2 + 6;
		} else {
			return getSectorOffset(bamSectors[3]) + (track - 75) * BYTES_PER_BAM_GROUP*2 + 6;
		}
	}

	private int getSectorOffset(TrackSector ts) {
		return getSectorOffset(ts.track, ts.sector);
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		if (sector > 32) {
			sector -= 6;
		}
		return (track * MAX_SECTORS + sector - 1) * BLOCK_SIZE;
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

	/**
	 * Follow the chains of the directory and of each file, and compare the blocks they use with the BAM. Track 0 is
	 * the system track, which the BAM marks as used. The header and the BAM blocks are used, but by no chain.
	 */
	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		readDirectoryBeforeValidation();
		getValidationErrorList().clear();
		errors = 0;
		warnings = 0;
		// For each block: null when nothing uses it, FALSE when something does
		var used = new Boolean[TRACK_COUNT][LAST_SECTOR + 1];
		markSystemBlocks(used);
		validateChain(getDirBlock(), used, null);
		// Blocks of the header, BAM and directory, before files are followed
		var directoryBlocks = copyBlocks(used);
		for (int n = 0; n < getFilesUsedCount(); n++) {
			var cf = getCbmFile(n);
			if (cf != null && !isDirectoryArt(cf, directoryBlocks)) {
				validateFile(cf, used);
			}
		}
		if (Arrays.stream(bamSectors).anyMatch(java.util.Objects::isNull)) {
			feedbackStream.append("validate: the BAM blocks were not found.\n");
			return errors + warnings;
		}
		for (int track = 1; track < TRACK_COUNT; track++) {
			validateBamTrack(track, used, repairList);
		}
		return errors + warnings;
	}

	/** Follow the chain of a file, and of the side sectors of a REL file. Partitions are not supported. */
	private void validateFile(CbmFile cf, Boolean[][] used) {
		if (cf == null || cf.isFileScratched() || cf.getFileType() == FileType.DEL || cf.getTrack() == 0) {
			return;
		}
		if (cf.getFileType() == FileType.CBM) {
			getValidationErrorList().add(ValidationError.Error.ERROR_PARTITIONS_UNSUPPORTED.getError(cf.getTrack(), cf.getSector(), cf.getName()));
			errors++;
			return;
		}
		validateFileChains(cf, 0, (t, s, n) -> validateChain(new TrackSector(t, s), used, cf.getName()));
	}

	private static boolean isValidSector(int sector) {
		return sector >= 1 && sector <= LAST_SECTOR && (sector <= 26 || sector >= 33);
	}

	/** Track 0, the header and the BAM blocks are used by the system. */
	private void markSystemBlocks(Boolean[][] used) {
		Arrays.fill(used[0], Boolean.FALSE);
		var header = getHeaderBlock();
		if (header.track < TRACK_COUNT && isValidSector(header.sector)) {
			used[header.track][header.sector] = Boolean.FALSE;
		}
		for (var bamBlock : getBamSectors()) {
			if (bamBlock != null && bamBlock.track < TRACK_COUNT && isValidSector(bamBlock.sector)) {
				used[bamBlock.track][bamBlock.sector] = Boolean.FALSE;
			}
		}
	}

	/**
	 * Follow a chain of blocks and mark them as used: blocks outside the image, a chain which loops, and blocks which
	 * something else uses are errors.
	 * @param fileName the name of the file of the chain, or null for the directory
	 */
	private void validateChain(TrackSector start, Boolean[][] used, String fileName) {
		var seen = new ArrayList<TrackSector>();
		int track = start.track;
		int sector = start.sector;
		while (track != 0) {
			if (errors > 1000) {
				getValidationErrorList().add(ValidationError.Error.ERROR_TOO_MANY.getError(track, sector));
				return;
			}
			if (track >= TRACK_COUNT || !isValidSector(sector)) {
				addChainError(fileName, ValidationError.Error.ERROR_DIR_SECTOR_OUTSIDE_IMAGE, ValidationError.Error.ERROR_FILE_SECTOR_OUTSIDE_IMAGE, track, sector);
				return;
			}
			var block = new TrackSector(track, sector);
			if (seen.contains(block)) {
				addChainError(fileName, ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_SEEN, ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_SEEN, track, sector);
				return;
			}
			seen.add(block);
			if (used[track][sector] == null) {
				used[track][sector] = Boolean.FALSE;
			} else {
				addChainError(fileName, ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_USED, ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED, track, sector);
			}
			int offset = getSectorOffset(track, sector);
			track = getCbmDiskValue(offset);
			sector = getCbmDiskValue(offset + 1);
		}
	}

	private void addChainError(String fileName, ValidationError.Error dirError, ValidationError.Error fileError, int track, int sector) {
		getValidationErrorList().add(fileName == null ? dirError.getError(track, sector) : fileError.getError(track, sector, fileName));
		errors++;
	}

	/**
	 * Compare the sectors of a track with the BAM, and then the free counters of its two sides with the free sectors.
	 * Repair them when asked to.
	 */
	private void validateBamTrack(int track, Boolean[][] used, List<ValidationError.Error> repairList) {
		for (int sector = 1; sector <= LAST_SECTOR; sector++) {
			if (isValidSector(sector)) {
				validateBamSector(track, sector, isSectorFree(track, sector), used[track][sector], repairList);
			}
		}
		// The counters after any repair of the sectors: each side has its own
		validateFreeCount(track, 1, 26, getBamTrackPos(track), repairList);
		validateFreeCount(track, 33, LAST_SECTOR, getBamTrackPos(track) + BYTES_PER_BAM_GROUP, repairList);
	}

	/**
	 * @param bamFree true when the BAM marks the sector as free
	 * @param fileUsed FALSE when something uses the sector, null when nothing does
	 */
	private void validateBamSector(int track, int sector, boolean bamFree, Boolean fileUsed, List<ValidationError.Error> repairList) {
		if ((fileUsed == null) == bamFree) {
			return;
		}
		if (fileUsed != null) {
			usedSectorIsFree(track, sector, repairList);
		} else if (repairList != null && repairList.contains(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED)) {
			markSectorFree(track, sector);
			feedbackStream.append("Info: marked sector ").append(track).append('/').append(sector).append(" as free.\n");
		} else {
			getValidationErrorList().add(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED.getError(track, sector));
			warnings++;
		}
	}

	/** Compare the free counter of one side of a track with the free sectors of that side. */
	private void validateFreeCount(int track, int firstSector, int lastSector, int counterPos, List<ValidationError.Error> repairList) {
		int free = 0;
		for (int sector = firstSector; sector <= lastSector; sector++) {
			if (isSectorFree(track, sector)) {
				free++;
			}
		}
		if (getCbmDiskValue(counterPos) == free) {
			return;
		}
		if (repairList != null && repairList.contains(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH)) {
			setCbmDiskValue(counterPos, free);
			feedbackStream.append("Info: corrected free counter on track ").append(track).append(". New free count is ").append(free).append(".\n");
		} else {
			getValidationErrorList().add(ValidationError.Error.ERROR_BAM_FREE_SECTOR_MISMATCH.getError(track, firstSector));
			errors++;
		}
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		int pos;
		if (track == 0) {
			return false;
		} else if (sector <= 32) {
			pos = getBamTrackPos(track) + (sector / 8) + 1;
		} else {
			sector -= 32;
			pos = getBamTrackPos(track) + (sector / 8) + 1 + BYTES_PER_BAM_GROUP;
		}
		return 0 != (getCbmDiskValue(pos) & BYTE_BIT_MASKS[sector & 0x07]);
	}

	@Override
	public void markSectorFree(int track, int sector) {
		int trackPos;
		int pos;
		if (sector <= 32) {
			trackPos = getBamTrackPos(track);
			pos = (sector / 8) + 1;
		} else {
			trackPos = getBamTrackPos(track) + BYTES_PER_BAM_GROUP;
			sector -= 32;
			pos = (sector / 8) + 1;
		}
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) | BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) + 1);
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		int trackPos;
		int pos;
		if (sector <= 32) {
			trackPos = getBamTrackPos(track);
			pos = (sector / 8) + 1;
		} else {
			trackPos = getBamTrackPos(track) + BYTES_PER_BAM_GROUP;
			sector -= 32;
			pos = (sector / 8) + 1;
		}
		setCbmDiskValue(trackPos + pos, getCbmDiskValue(trackPos + pos) & INVERTED_BYTE_BIT_MASKS[sector & 0x07] );
		setCbmDiskValue(trackPos, getCbmDiskValue(trackPos) - 1);
	}

	@Override
	public TrackSector getSector(int offset) {
		if (offset < 0 || offset >= D88_SIZE) {
			return null;
		}
		int t = offset / (26 * 2 * BLOCK_SIZE);
		int s = ((offset - t * 26 * 2 * BLOCK_SIZE) / BLOCK_SIZE) + 1;
		if (s > 26) {
			s += 6;
		}
		return new TrackSector(t,s);
	}

	@Override
	protected int getFileNumberLimit() {
		return FILE_NUMBER_LIMIT;
	}

	@Override
	protected int[] getDirSectors() {
		return D88Constants.DIR_SECTORS;
	}
}
