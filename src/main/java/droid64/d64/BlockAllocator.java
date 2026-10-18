package droid64.d64;

import java.io.Serializable;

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
 * Finds the blocks for a file like the Commodore drives do, for the images with tracks from 1 and sectors from 0: the
 * first block on the track nearest the BAM, and each next one an interleave away on the same track, or on the next
 * track away from the directory. GEOS disks fill the disk from track 1 and up.
 */
class BlockAllocator implements Serializable {

	private static final long serialVersionUID = 1L;

	/** The first track */
	private static final int FIRST_TRACK = 1;

	private final DiskImage image;
	/** The track which the first block is looked for near */
	private final int nearTrack;
	/** A track which isn't used for files, other than the directory track, or -1 */
	private final int skipTrack;
	/** The directory track, which the next tracks move away from */
	private final int dirTrack;
	/** The last track */
	private final int trackCount;
	/** Sectors between the blocks of a file on a track */
	private final int interleave;

	/**
	 * @param image the image, with its BAM
	 * @param nearTrack the track which the first block is looked for near
	 * @param skipTrack a track which isn't used for files, other than the directory track, or -1
	 * @param dirTrack the directory track
	 * @param trackCount the last track
	 * @param interleave sectors between the blocks of a file on a track
	 */
	BlockAllocator(DiskImage image, int nearTrack, int skipTrack, int dirTrack, int trackCount, int interleave) {
		this.image = image;
		this.nearTrack = nearTrack;
		this.skipTrack = skipTrack;
		this.dirTrack = dirTrack;
		this.trackCount = trackCount;
		this.interleave = interleave;
	}

	/**
	 * Find a sector for the first block of the file: on GEOS disks from track 1 and up, otherwise on the track nearest
	 * the BAM track which has free sectors.
	 * @return track/sector or null if none is available.
	 */
	TrackSector findFirstCopyBlock() {
		TrackSector block;
		if (image.geosFormat) {
			// GEOS formatted disk, so use the other routine, from track one upwards.
			block = findNextCopyBlock(new TrackSector(1, 0));
		} else {
			int track = findTrackNearBamTrack();
			// Disk full when no track has any free blocks.
			block = track != 0 ? new TrackSector(track, findFirstFreeSector(track)) : null;
		}
		if (block != null) {
			image.feedbackStream.append("firstCopyBlock: The first block will be ").append(block.track).append('/').append(block.sector).append(".\n");
		} else {
			image.feedbackStream.append("firstCopyBlock: Error: Disk is full!\n");
		}
		return block;
	}

	/**
	 * Look at the tracks just below and above the BAM track, and then further away. The skipped track is not used.
	 * @return the first track with at least one free sector, or 0 when there is none
	 */
	private int findTrackNearBamTrack() {
		for (int distance = 1; distance <= trackCount; distance++) {
			int below = nearTrack - distance;
			if (below >= FIRST_TRACK && below <= trackCount && below != skipTrack && hasFreeSector(below)) {
				return below;
			}
			int above = nearTrack + distance;
			if (above <= trackCount && above != skipTrack && hasFreeSector(above)) {
				return above;
			}
		}
		return 0;
	}

	/**
	 * @return true when the track has a free sector. A track which the free counter in the BAM says has free sectors,
	 * but which has none, is skipped: the disk needs to be validated.
	 */
	private boolean hasFreeSector(int track) {
		if (!image.isTrackFree(track)) {
			return false;
		}
		if (findFirstFreeSector(track) >= 0) {
			return true;
		}
		image.feedbackStream.append("Warning: Track ").append(track).append(" should have at least one free sector, but didn't.\n");
		return false;
	}

	/**
	 * @return the first free sector of the track, or -1 when none is free
	 */
	private int findFirstFreeSector(int track) {
		for (int sector = 0; sector < image.getMaxSectors(track); sector++) {
			if (image.isSectorFree(track, sector)) {
				return sector;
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
	TrackSector findNextCopyBlock(TrackSector block) {
		if ((block.track == 0) || (block.track > trackCount)) {
			// If we somehow already ran off the disk then there are no more free sectors left.
			return null;
		}
		int tries = 3;
		boolean found = false;
		int curTrack = block.track;		// Remember the current track number.
		while (!found && tries > 0) {
			// Keep trying until we find a free sector or run out of tries.
			if (image.isTrackFree(block.track)) {
				// If there's, at least, one free sector on the track then get searching.
				setFirstSector(block, curTrack);
				found = findFreeSector(block);
				if (!found) {
					tries = skipFullTrack(block, tries);
				}
			} else {
				tries = nextTrack(block, tries);
			}
		}
		return found ? block : null;
	}

	/**
	 * Set the sector of the block to the first sector to try on its track.
	 * @param curTrack the track of the last block of the file
	 */
	private void setFirstSector(TrackSector block, int curTrack) {
		boolean geosFormat = image.geosFormat;
		if (block.track == curTrack || !geosFormat) {
			// If this is a non-GEOS disk or we're still on the same track of a GEOS-formatted disk then...
			block.sector = block.sector + interleave;	// Move away an "interleave" number of sectors.
			if (geosFormat && block.track >= 25) {
				// Empirical GEOS optimization, get one sector backwards if over track 25.
				block.sector--;
			}
		} else {
			// For a different track of a GEOS-formatted disk, use sector skew.
			// As written: the shift is by 1 + 4 + interleave. The distance is used, as a lower track must not give a negative sector.
			block.sector = Math.abs(block.track - curTrack) << 1 + 4 + interleave;
		}
		int maxSector = image.getMaxSectors(block.track);	// Get the number of sectors on the current track.
		while (block.sector >= maxSector) {
			// If we ran off the track then correct the result.
			block.sector = block.sector - maxSector + 1;	// Subtract the number of sectors on the track.
			if (block.sector > 0 && !geosFormat) {
				// Empirical optimization, get one sector backwards if beyond sector zero.
				block.sector--;
			}
		}
	}

	/**
	 * Look for a free sector on the track of the block, from its sector and on, around the track.
	 * @return true when one was found, which is set in the block
	 */
	private boolean findFreeSector(TrackSector block) {
		int maxSector = image.getMaxSectors(block.track);
		int curSector = block.sector;	// Remember the first sector to be checked.
		boolean found;
		do {
			found = image.isSectorFree(block.track, block.sector);
			if (!found) {
				block.sector++;	// Try next sector
			}
			if (block.sector >= maxSector) {
				block.sector = 0;	// Went off track, wrap around to sector 0.
			}
		} while (!found && block.sector != curSector);	// Continue until finding a free sector, or we are back on the curSector again.
		return found;
	}

	/**
	 * According to the free sector counter in BAM, the track should have free sectors, but it didn't. Try a different
	 * track. Obviously, this disk needs to be validated.
	 * @return the tries left
	 */
	private int skipFullTrack(TrackSector block, int tries) {
		image.feedbackStream.append("Warning: Track ").append(block.track).append(" should have at least one free sector, but didn't.");
		if (block.track > FIRST_TRACK && block.track <= nearTrack) {
			block.track = block.track - 1 ;
		} else if (block.track < trackCount && block.track > nearTrack) {
			block.track = block.track + 1 ;
			if (block.track == skipTrack) {
				block.track = block.track + 1 ;
			}
		} else {
			// On the first or last track: go on from the other side of the directory, as nextTrack does
			return nextTrack(block, tries);
		}
		return tries;
	}

	/**
	 * The track is full: move away from the directory track, and to the other side of it when the disk ends.
	 * @return the tries left
	 */
	private int nextTrack(TrackSector block, int tries) {
		if (block.track == dirTrack) {
			// If we already tried the directory track then there are no more tries.
			return 0;
		}
		if (block.track < dirTrack) {
			block.track --;	//If we're below the directory track then move one track downwards.
			if (block.track < FIRST_TRACK) {
				block.track = dirTrack + 1; //If we ran off the disk then step back to the track just above the directory track and zero the sector number.
				block.sector = 0;
				//If there are no tracks available above the directory track then there are no tries left; otherwise just decrease the number of tries.
				return block.track <= trackCount ? tries - 1 : 0;
			}
		} else {
			block.track++;	//If we're above the directory track then move one track upwards.
			if (block.track == skipTrack) {
				block.track++;
			}
			if (block.track > trackCount) {
				block.track = dirTrack - 1;	//If we ran off the disk then step back to the track just below the directory track and zero the sector number.
				block.sector = 0;
				//If there are no tracks available below the directory track then there are no tries left; otherwise just decrease the number of tries.
				return block.track >= FIRST_TRACK ? tries - 1 : 0;
			}
		}
		return tries;
	}
}
