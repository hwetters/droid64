package droid64.d64;

import java.util.ArrayList;
import java.util.List;

/**<pre style='font-family:sans-serif;'>
 * Created on 16.10.2026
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
 * A disk image of a Commodore DOS drive: files in chains of blocks, and a directory in a chain of blocks with 8
 * entries in each. This has what the images have in common: saving the blocks of a file, adding directory entries,
 * and following the chains when validating.
 */
public abstract class CbmDosImage extends DiskImage {

	private static final long serialVersionUID = 1L;

	/**
	 * Find a sector for the first block of a file.
	 * @return track/sector or null if none is available.
	 */
	protected abstract TrackSector findFirstCopyBlock();

	/**
	 * Find a sector for the next block of a file, after the block.
	 * @param block the last block of the file, which is changed to the next one
	 * @return the block, or null when there are no free blocks left
	 */
	protected abstract TrackSector findNextCopyBlock(TrackSector block);

	/** @return the first block of the directory, of the open partition when there is one */
	protected abstract TrackSector getDirBlock();

	/** @return the most entries the directory can have */
	protected abstract int getFileNumberLimit();

	/** @return the sectors on the directory track which new directory blocks are put in, in the order to try them */
	protected abstract int[] getDirSectors();

	@Override
	public int getBlocksFree() {
		int blocksFree = 0;
		if (cbmDisk != null) {
			int dirTrack = getDirBlock().track;
			for (int track = 1; track <= getTrackCount(); track++) {
				if (track != dirTrack) {
					blocksFree = blocksFree + bam.getFreeSectors(track);
				}
			}
		}
		return blocksFree;
	}

	@Override
	public byte[] getFileData(int number) throws CbmException {
		if (cbmDisk == null) {
			throw new CbmException("getFileData: No disk data exist.");
		} else if (number >= getCbmFileSize()) {
			throw new CbmException("getFileData: File number " + number + " does not exist.");
		} else if (isCpmImage()) {
			return getCpmFileData(number);
		} else if (getCbmFile(number).isFileScratched()) {
			throw new CbmException("getFileData: File number " + number + " is deleted.");
		}
		feedbackStream.append("getFileData: ").append(number).append(" '").append(getCbmFile(number).getName()).append("'\n");
		feedbackStream.append("Tracks / Sectors: ");
		return getData(getCbmFile(number).getTrack(), getCbmFile(number).getSector());
	}

	/**
	 * @return the data of a file on a CP/M disk
	 * @throws CbmException when it can't be read, or the image can't have CP/M files
	 */
	protected byte[] getCpmFileData(int number) throws CbmException {
		feedbackStream.append("getFileData: CP/M mode, file ").append(number).append(".\n");
		throw new CbmException("Not yet implemented for CP/M format.");
	}

	@Override
	protected TrackSector saveFileData(byte[] saveData) {
		if (isCpmImage()) {
			feedbackStream.append(NOT_IMPLEMENTED_FOR_CPM);
			return null;
		}
		feedbackStream.append("SaveFileData: ").append(saveData.length).append(" bytes of data.\n");
		TrackSector firstBlock = findFirstCopyBlock();
		if (firstBlock == null) {
			feedbackStream.append("\nsaveFileData: Error: No free sectors on disk. Disk is full.\n");
			return null;
		}
		return writeFileBlocks(firstBlock, saveData) ? firstBlock : null;
	}

	/**
	 * Write the data in blocks, from the first block, each linked to the next one. The last block has the rest of
	 * the data, 1 to 254 bytes, so data which fills its last block exactly gets no empty block after it.
	 * @return false when the disk was full before all data was written
	 */
	private boolean writeFileBlocks(TrackSector firstBlock, byte[] saveData) {
		int usedBlocks = 0;
		int dataRemain = saveData.length;
		int dataPos = 0;
		boolean written = true;
		var block = new TrackSector(firstBlock.track, firstBlock.sector);
		while (dataRemain >= 0 && block != null) {
			feedbackStream.append(dataRemain).append(" bytes remain: block ").append(block.track).append('/').append(block.sector).append('\n');
			int thisTrack = block.track;
			int thisSector = block.sector;
			markSectorUsed(thisTrack, thisSector);
			if (dataRemain <= (BLOCK_SIZE - 2)) {
				// The last block
				fillSector(thisTrack, thisSector, dataPos, 0, dataRemain + 1, saveData);
				usedBlocks++;
				dataRemain = -1;
			} else {
				block = findNextCopyBlock(block);
				if (block != null) {
					fillSector(thisTrack, thisSector, dataPos, block.track, block.sector, saveData);
					usedBlocks++;
					dataRemain = dataRemain - (BLOCK_SIZE - 2);
					dataPos = dataPos + (BLOCK_SIZE - 2);
				} else {
					feedbackStream.append("\nsaveFileData: Error: Not enough free sectors on disk. Disk is full.\n");
					written = false;
				}
			}
		}
		if (dataRemain <= 0) {
			feedbackStream.append("All data written (").append(usedBlocks).append(" blocks).\n");
		}
		return written;
	}

	@Override
	public boolean addDirectoryEntry(CbmFile cbmFile, int fileTrack, int fileSector, boolean isCopyFile, int lengthInBytes) {
		feedbackStream.append(String.format("addDirectoryEntry: \"%s\", %s, %d/%d%n", cbmFile.getName(), cbmFile.getFileType(), fileTrack, fileSector));
		if (isCpmImage()) {
			feedbackStream.append(NOT_IMPLEMENTED_FOR_CPM);
			return false;
		}
		if (isCopyFile) {
			// This a substitute for setNewDirectoryEntry(thisFilename, thisFiletype, destTrack, destSector, dirPosition)
			// since we do not need to set other values than destTrack and destSector when copying a file.
			cbmFile.setTrack(fileTrack);
			cbmFile.setSector(fileSector);
		} else {
			setNewDirEntry(cbmFile, cbmFile.getName(), cbmFile.getFileType(), fileTrack, fileSector, lengthInBytes);
		}
		cbmFile.setDirTrack(0);
		cbmFile.setDirSector(-1);
		int dirEntryNumber = findFreeDirEntry();
		if (dirEntryNumber != -1 && setNewDirLocation(cbmFile, dirEntryNumber)) {
			writeSingleDirectoryEntry(cbmFile, getDirectoryEntryPosition(dirEntryNumber));
			filesUsedCount++;	// increase the maximum file numbers
			markDirectoryChanged();
			return true;
		} else {
			feedbackStream.append("Error: Could not find a free sector on track ").append(getDirBlock().track).append(" for new directory entries.\n");
			return false;
		}
	}

	/**
	 * Write the link to the next directory block, and the entry, to its place in the directory.
	 * @param cbmFile the entry, with the link when it is the first entry of a directory block
	 * @param dirEntryNumber its number in the directory
	 */
	@Override
	protected void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber) {
		feedbackStream.append("writeDirectoryEntry: cbmFile to dirEntryNumber ").append(dirEntryNumber).append('\n');
		int pos = getDirectoryEntryPosition(dirEntryNumber);
		if (pos >= 0) {
			setCbmDiskValue(pos + 0, cbmFile.getDirTrack());
			setCbmDiskValue(pos + 1, cbmFile.getDirSector());
			writeSingleDirectoryEntry(cbmFile, pos);
		} else {
			feedbackStream.append("Error: writeDirectoryEntry failed for entry ").append(dirEntryNumber).append('\n');
		}
	}

	/**
	 * Copy attributes of cbmFile to a location in cbmDisk.
	 * @param cbmFile the entry
	 * @param where data position where to write to cbmDisk
	 */
	protected void writeSingleDirectoryEntry(CbmFile cbmFile, int where) {
		if (isCpmImage()) {
			feedbackStream.append(NOT_IMPLEMENTED_FOR_CPM);
			return;
		}
		feedbackStream.append("writeSingleDirectoryEntry: dirpos=").append(cbmFile.getDirPosition()).append('\n');
		cbmFile.toBytes(cbmDisk, where);
	}

	/**
	 * Find offset to a directory entry.
	 * @param dirEntryNumber directory entry number to look up
	 * @return offset in image to directory entry, or -1 if dirEntry is not available.
	 */
	protected int getDirectoryEntryPosition(int dirEntryNumber) {
		if (dirEntryNumber < 0 || dirEntryNumber >= getFileNumberLimit()) {
			return -1;
		}
		var dirBlock = getDirBlock();
		int track = dirBlock.track;
		int sector = dirBlock.sector;
		int entryPosCount = DIR_ENTRIES_PER_SECTOR;
		while (dirEntryNumber >= entryPosCount && track != 0) {
			int entryPos = getSectorOffset(track, sector);
			track = getCbmDiskValue(entryPos + 0x00);
			sector = getCbmDiskValue(entryPos + 0x01);
			entryPosCount += DIR_ENTRIES_PER_SECTOR;
		}
		return track == 0 ? -1 : getSectorOffset(track, sector) + (dirEntryNumber & 0x07) * DIR_ENTRY_SIZE;
	}

	/**
	 * Iterate directory sectors to find the specified directory entry. If needed, attempt to allocate more directory sectors
	 * and continue iterating until either directory entry is available or the file number limit is reached.
	 * @param cbmFile the entry
	 * @param dirEntryNumber position where to put this entry in the directory
	 * @return returns true if a free directory block was found
	 */
	private boolean setNewDirLocation(CbmFile cbmFile, int dirEntryNumber) {
		if (dirEntryNumber < 0 || dirEntryNumber >= getFileNumberLimit()) {
			feedbackStream.append( "Error: Invalid directory entry number ").append(dirEntryNumber).append(" at setNewDirectoryLocation.\n");
			return false;
		} else if ( (dirEntryNumber & 0x07) != 0) {
			// If this is not the eighth entry we are lucky and do not need to do anything...
			cbmFile.setDirTrack(0);
			cbmFile.setDirSector(0);
			return true;
		}
		//find the correct entry where to write new values for dirTrack and dirSector
		var dirBlock = getDirBlock();
		int thisTrack = dirBlock.track;
		int thisSector = dirBlock.sector;
		int entryPosCount = DIR_ENTRIES_PER_SECTOR;
		while (dirEntryNumber >= entryPosCount) {
			int nextTrack = getCbmDiskValue(getSectorOffset(thisTrack, thisSector) + 0x00);
			int nextSector = getCbmDiskValue(getSectorOffset(thisTrack, thisSector) + 0x01);
			if (nextTrack == 0) {
				nextTrack = thisTrack;
				nextSector = allocateDirSector(thisTrack, thisSector, dirEntryNumber);
				if (nextSector < 0) {
					return false;
				}
			}
			thisTrack = nextTrack;
			thisSector = nextSector;
			entryPosCount += DIR_ENTRIES_PER_SECTOR;
		}
		return true;
	}

	/**
	 * Add a sector to the directory, on the directory track, after the last one.
	 * @param thisTrack the track of the last directory sector
	 * @param thisSector the last directory sector, which is linked to the new one
	 * @param dirEntryNumber the entry which needs it, for the console
	 * @return the new sector, or -1 when the directory track is full
	 */
	private int allocateDirSector(int thisTrack, int thisSector, int dirEntryNumber) {
		int nextSector = -1;
		boolean found = false;
		int[] dirSectors = getDirSectors();
		for (int i = 0; !found && i < dirSectors.length; i++) {
			nextSector = dirSectors[i];
			found = isSectorFree(thisTrack, nextSector);
		}
		if (!found) {
			feedbackStream.append( "Error: no more directory sectors. Can't add file.\n");
			return -1;
		}
		markSectorUsed(thisTrack, nextSector);
		setCbmDiskValue(getSectorOffset(thisTrack, thisSector) + 0x00, thisTrack);
		setCbmDiskValue(getSectorOffset(thisTrack, thisSector) + 0x01, nextSector);
		setCbmDiskValue(getSectorOffset(thisTrack, nextSector) + 0x00, 0);
		setCbmDiskValue(getSectorOffset(thisTrack, nextSector) + 0x01, -1);
		feedbackStream.append("Allocated additonal directory sector (").append(thisTrack).append('/').append(nextSector).append(") for dir entry ").append(dirEntryNumber).append(".\n");
		return nextSector;
	}

	/**
	 * Find first free directory entry.
	 * Looks through the allocated directory sectors.
	 * @return number of next free directory entry, or -1 if none is free.
	 */
	protected int findFreeDirEntry() {
		var dirBlock = getDirBlock();
		int track = dirBlock.track;
		int sector = dirBlock.sector;
		int dirPosition = 0;
		var guard = new CyclicGuard<TrackSector>();
		do {
			if (!isNextInChain(guard, track, sector)) {
				feedbackStream.append("Error: The directory chain is damaged at ").append(track).append('/').append(sector).append(".\n");
				return -1;
			}
			int dataPosition = getSectorOffset(track, sector);
			for (int i = 0; i < DIR_ENTRIES_PER_SECTOR; i++) {
				int fileType = cbmDisk[dataPosition + (i * DIR_ENTRY_SIZE) + 0x02] & 0xff;
				if (fileType  == 0) {
					// Free or scratched entry
					return dirPosition;
				}
				dirPosition++;
			}
			track = getCbmDiskValue(dataPosition + 0);
			sector = getCbmDiskValue(dataPosition + 1);
		} while (track != 0);
		if (dirPosition < getFileNumberLimit() + 2) {
			// next entry, on a new dir sector. not yet hit max number of entries.
			return dirPosition;
		} else {
			// Hit max number of file entries. can't add more.
			feedbackStream.append("Error: No free directory entry avaiable.\n");
			return -1;
		}
	}

	/**
	 * Follow the chain of directory blocks, and mark each block as used.
	 * @param bamEntry for each block: null when nothing uses it so far, FALSE when something does
	 */
	protected void validateDirEntries(int dirTrack, int dirSector, Boolean[][] bamEntry) {
		validateChain(dirTrack, dirSector, bamEntry, null);
	}

	/**
	 * Follow the chain of blocks of a file, and mark each block as used.
	 * @param bamEntry for each block: null when nothing uses it so far, FALSE when something does
	 */
	protected void validateFileData(int startTrack, int startSector, Boolean[][] bamEntry, int fileNum) {
		validateChain(startTrack, startSector, bamEntry, getCbmFile(fileNum).getName());
	}

	/**
	 * Follow a chain of blocks, and mark each block as used.
	 * @param fileName the name of the file, or null for the directory
	 */
	private void validateChain(int startTrack, int startSector, Boolean[][] bamEntry, String fileName) {
		int track = startTrack;
		int sector = startSector;
		var errorList = new ArrayList<TrackSector>();
		while (validateChainBlock(track, sector, bamEntry, fileName, errorList)) {
			int offset = getSectorOffset(track, sector);
			track = getCbmDiskValue(offset + 0x00);
			sector = getCbmDiskValue(offset + 0x01);
			if (track == 0) {
				return;
			}
		}
	}

	/**
	 * Check a block of a chain, and mark it as used. A block which is already used, outside the image or seen before
	 * in the chain is an error.
	 * @param fileName the name of the file, or null for the directory
	 * @param errorList the blocks of the chain which were already used
	 * @return true to follow the chain on, false when it can't be followed
	 */
	private boolean validateChainBlock(int track, int sector, Boolean[][] bamEntry, String fileName, List<TrackSector> errorList) {
		boolean isDir = fileName == null;
		if (errors > 1000) {
			getValidationErrorList().add(ValidationError.Error.ERROR_TOO_MANY.getError(track, sector));
			return false;
		} else if (track >= bamEntry.length || sector >= bamEntry[track].length) {
			var error = isDir ? ValidationError.Error.ERROR_DIR_SECTOR_OUTSIDE_IMAGE : ValidationError.Error.ERROR_FILE_SECTOR_OUTSIDE_IMAGE;
			getValidationErrorList().add(error.getError(track, sector, fileName));
			errors++;
			return false;
		} else if (bamEntry[track][sector] == null) {
			bamEntry[track][sector] = Boolean.FALSE;	// OK
			return true;
		}
		errors++;
		// Detect cyclic references by keeping track of all sectors used by the chain and check if a sector is already seen.
		var thisBlock = new TrackSector(track, sector);
		if (errorList.contains(thisBlock)) {
			var error = isDir ? ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_SEEN : ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_SEEN;
			getValidationErrorList().add(error.getError(track, sector, fileName));
			return false;
		}
		errorList.add(thisBlock);
		ValidationError.Error error;
		if (bamEntry[track][sector].equals(Boolean.FALSE)) {
			error = isDir ? ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_USED : ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_USED;
		} else {
			error = isDir ? ValidationError.Error.ERROR_DIR_SECTOR_ALREADY_FREE : ValidationError.Error.ERROR_FILE_SECTOR_ALREADY_FREE;
		}
		getValidationErrorList().add(error.getError(track, sector, fileName));
		return true;
	}

	/** A file uses the sector, but the BAM says it is free: mark it as used, or report it. */
	protected void usedSectorIsFree(int trk, int sec, List<ValidationError.Error> repairList) {
		if (repairList != null && repairList.contains(ValidationError.Error.ERROR_USED_SECTOR_IS_FREE)) {
			markSectorUsed(trk, sec);
			feedbackStream.append("Info: marked sector ").append(trk).append('/').append(sec).append(" as used.\n");
		} else {
			getValidationErrorList().add(ValidationError.Error.ERROR_USED_SECTOR_IS_FREE.getError(trk, sec));
			errors++;
		}
	}

	/** No file uses the sector, but the BAM says it is used: mark it as free, or report it. */
	protected void unusedSectorIsAllocated(int trk, int sec, List<ValidationError.Error> repairList) {
		if (repairList != null && repairList.contains(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED)) {
			markSectorFree(trk, sec);
			feedbackStream.append("Info: marked sector ").append(trk).append('/').append(sec).append(" as free.\n");
		} else {
			getValidationErrorList().add(ValidationError.Error.ERROR_UNUSED_SECTOR_IS_ALLOCATED.getError(trk, sec));
			warnings++;
		}
	}

	/**
	 * @param tracks the tracks, from track 1, after a dummy entry for track 0
	 * @param offset the offset in the image
	 * @param imageSize the size of the image
	 * @return the track and sector at the offset, or null when it is outside the image
	 */
	protected static TrackSector getSector(CbmTrack[] tracks, int offset, int imageSize) {
		if (offset < 0 || offset >= imageSize) {
			return null;
		}
		int blockNum = offset / BLOCK_SIZE;
		int t;
		for (t = 1; t < tracks.length && blockNum >= tracks[t].getSectorsIn() + tracks[t].getSectors(); t++) {
			// nothing
		}
		int s = blockNum - tracks[t].getSectorsIn();
		return new TrackSector(t, s);
	}
}
