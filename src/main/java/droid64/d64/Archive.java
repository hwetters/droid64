package droid64.d64;

import java.io.File;
import java.util.List;

import droid64.d64.ValidationError.Error;
import droid64.gui.BAMPanel.BamTrack;

/**
 * Zip/Rar/LhA archive
 */
public class Archive extends DiskImage {

	private static final long serialVersionUID = 1L;

	/** Archive Types */
	public enum Type {
		/** Zip archive */
		ZIP(".zip"),
		/** Rar archive */
		RAR(".rar"),
		/** Lha archive. LZH is the same format, with the extension used outside the Amiga. */
		LHA(".lha", ".lzh"),
		/** Amiga LZX archive */
		LZX(".lzx");
		private final String[] extensions;
		/** Hidden constructor */
		Type(String... extensions) {
			this.extensions = extensions;
		}
		
		/** @return true when fileName matches one of the extensions */
		public boolean match(String fileName) {
			var name = fileName.toLowerCase();
			for (var ext : extensions) {
				if (name.endsWith(ext)) {
					return true;
				}
			}
			return false;
		}
	}

	@Override
	public int getFirstSector() {
		return 0;
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return 0;
	}

	@Override
	public int getTrackCount() {
		return 0;
	}

	@Override
	public int getMaxSectorCount() {
		return 0;
	}

	@Override
	public int getBlocksFree() {
		return 0;
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		return null;
	}

	@Override
	public void readBAM() {
		// N/A
	}

	@Override
	public void readDirectory() {
		// N/A
	}

	@Override
	public byte[] getFileData(int number) throws CbmException {
		return new byte[0];
	}

	@Override
	protected TrackSector saveFileData(byte[] saveData) {
		return null;
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		// N/A
	}

	@Override
	protected void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber) {
		// N/A
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		return false;
	}

	@Override
	public boolean addDirectoryEntry(CbmFile cbmFile, int destTrack, int destSector, boolean isCopyFile,
			int lengthInBytes) {
		return false;
	}

	@Override
	public boolean hasBam() {
		return false;
	}

	@Override
	public BamTrack[] getBamTable() {
		return new BamTrack[0];
	}

	@Override
	public int getSectorOffset(int track, int sector) {
		return 0;
	}

	@Override
	public void deleteFile(CbmFile cbmFile) throws CbmException {
		// N/A
	}

	@Override
	public Integer validate(List<Error> repairList) {
		return null;
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		return false;
	}

	@Override
	public void markSectorFree(int track, int sector) {
		// N/A
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		// N/A
	}

	@Override
	public TrackSector getSector(int offset) {
		return null;
	}
}
