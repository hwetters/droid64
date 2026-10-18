package droid64.d64;

import java.io.Serializable;

public class ValidationError implements Serializable {

	private static final long serialVersionUID = 1L;

	public enum Error {
		UNKNOWN("Unknown"),
		/** 1. Too many errors encountered. Giving up. */
		ERROR_TOO_MANY("Too many errors"),
		/** 2. Referred directory sector outside of image. */
		ERROR_DIR_SECTOR_OUTSIDE_IMAGE("Directory sector outside of image"),
		/** 3. Directory sector was already seen (cyclic reference detected). */
		ERROR_DIR_SECTOR_ALREADY_SEEN("Cyclic directory sector references"),
		/** 4. Directory sector already seen and marked as used. */
		ERROR_DIR_SECTOR_ALREADY_USED("Directory sector already used"),
		/** 5. Directory sector already seen and marked as free. */
		ERROR_DIR_SECTOR_ALREADY_FREE("Directory sector already free"),
		/** 6. Partitions are only supported on D81 images. */
		ERROR_PARTITIONS_UNSUPPORTED("Partitions only supported on D81 images"),
		/** 7. Referred file sector outside of image. */
		ERROR_FILE_SECTOR_OUTSIDE_IMAGE("File sector outside of image"),
		/** 8. File sector already seen (cyclic reference detected). */
		ERROR_FILE_SECTOR_ALREADY_SEEN("Cyclic file sector references"),
		/** 9. File sector already seen and marked as used. */
		ERROR_FILE_SECTOR_ALREADY_USED("File sector already used"),
		/** 10. File sector already seen and marked as free. */
		ERROR_FILE_SECTOR_ALREADY_FREE("File sector already free"),
		/** 11. Used sector is marked as free. */
		ERROR_USED_SECTOR_IS_FREE("Used sector is marked as free"),
		/** 12. Unused sector is marked as used. */
		ERROR_UNUSED_SECTOR_IS_ALLOCATED("Unused sector is marked as used"),
		/** 13. BAM free sector mismatch. */
		ERROR_BAM_FREE_SECTOR_MISMATCH("BAM free sector mismatch"),
		/** 14. A block of a partition is also used by something else. */
		ERROR_PARTITION_SECTOR_ALREADY_USED("Partition sector already used"),
		/** 15. A CP/M allocation unit of a file is outside of the image. */
		ERROR_CPM_ALLOCATION_UNIT_OUTSIDE_IMAGE("CP/M allocation unit outside of image"),
		/** 16. The blocks of a file are fewer than its size needs. */
		ERROR_FILE_CHAIN_TOO_SHORT("File chain shorter than its size");

		private final String msg;

		private Error(String msg) {
			this.msg = msg;
		}

		@Override
		public String toString() {
			return msg;
		}

		public ValidationError getError(int track, int sector) {
			return new ValidationError(track, sector, this);
		}

		public ValidationError getError(TrackSector block) {
			return getError(block.track, block.sector);
		}

		public ValidationError getError(TrackSector block, String fileName) {
			return getError(block.track, block.sector, fileName);
		}

		public ValidationError getError(int track, int sector, String fileName) {
			return new ValidationError(track, sector, this, fileName);
		}

		/** @return an error of a CP/M allocation unit, which has no track and sector when it is outside of the image */
		public ValidationError getAllocationUnitError(int allocationUnit, String fileName) {
			var error = new ValidationError(0, 0, this, fileName);
			error.allocationUnit = allocationUnit;
			return error;
		}
	}

	private final int track;
	private final int sector;
	private final String fileName;
	private final Error error;
	/** The CP/M allocation unit, or -1 when the error is at a track and sector */
	private int allocationUnit = -1;

	private ValidationError(int track, int sector, Error error) {
		this.track = track;
		this.sector = sector;
		this.error = error;
		this.fileName = null;
	}

	private ValidationError(int track, int sector, Error error, String fileName) {
		this.track = track;
		this.sector = sector;
		this.error = error;
		this.fileName = fileName;
	}

	public int getTrack() {
		return track;
	}

	public int getSector() {
		return sector;
	}

	public Error getError() {
		return error;
	}

	public String getFileName() {
		return fileName;
	}

	/** @return the CP/M allocation unit, or -1 when the error is at a track and sector */
	public int getAllocationUnit() {
		return allocationUnit;
	}

	/** @return where the error is: the track and sector, or the CP/M allocation unit */
	public String getLocation() {
		return allocationUnit >= 0 ? "unit " + allocationUnit : String.format("%3d/%-3d", track, sector);
	}

	@Override
	public String toString() {
		return new StringBuilder()
		.append("ValidationError[")
		.append(" .track=").append(track)
		.append(" .sector=").append(sector)
		.append(" .allocationUnit=").append(allocationUnit)
		.append(" .error=").append(error)
		.append(" .fileName=").append(fileName)
		.append(']').toString();
	}

}
