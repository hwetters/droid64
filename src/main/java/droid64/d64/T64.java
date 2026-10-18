package droid64.d64;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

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
public class T64 extends DiskImage {

	/** The end address of all files in faulty T64 files made by CONV64. */
	private static final int FAULTY_END_ADDRESS = 0xc3c6;

	private static final long serialVersionUID = 1L;
	private static final String T64_SIGNATURE = "C64S tape file\r\n";
	private static final byte SPACE = 0x20;
	/** Where the name of the tape is, and its length */
	private static final int TAPE_NAME_POS = 0x28;
	private static final int TAPE_NAME_LENGTH = 24;

	public T64(DiskImageType imageFormat, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		initCbmFile(0);
		bam = new CbmBam(1, 1);
	}

	public T64(DiskImageType imageFormat, byte[] imageData, StringOutputStream consoleStream) {
		this.imageFormat  = imageFormat;
		this.feedbackStream = consoleStream;
		cbmDisk = imageData;
		int entryCapacity = Utility.getInt16(cbmDisk, 0x22);
		filesUsedCount = Utility.getInt16(cbmDisk, 0x24);
		initCbmFile(entryCapacity);
		bam = new CbmBam(1, 1);
	}

	@Override
	public byte[] getBlock(int track, int sector) throws CbmException {
		return new byte[0];
	}

	@Override
	protected DiskImage readImage(File file) throws CbmException {
		bam = new CbmBam(1, 1);
		readImage(file, DiskImageType.T64);
		int entryCapacity = Utility.getInt16(cbmDisk, 0x22);
		filesUsedCount = Utility.getInt16(cbmDisk, 0x24);
		initCbmFile(entryCapacity);
		return this;
	}

	@Override
	public void readBAM() {
		// The tape name, in PETSCII padded with spaces. The ASCII signature before it is not a name.
		bam.setDiskName(Utility.trimTrailing(Utility.getCbmString(cbmDisk, TAPE_NAME_POS, TAPE_NAME_LENGTH)));
		bam.setDiskId(Utility.EMPTY);
		checkImageFormat();
	}

	@Override
	public void readDirectory() {
		int dirPosition = 0;
		filesUsedCount = 0;
		int maxFiles = Utility.getInt16(cbmDisk, 0x22);
		var offsets = getDataOffsets(maxFiles);
		for (int i=0; i<maxFiles; i++) {
			int pos = 0x40 + i * DIR_ENTRY_SIZE;
			if (pos < cbmDisk.length && (cbmDisk[pos] & 0xff) != 0) {
				// Entry is used
				int loadStartAddr = Utility.getInt16(cbmDisk, pos + 0x02);
				int loadEndAddr = Utility.getInt16(cbmDisk, pos + 0x04);
				int offset = Utility.getInt32(cbmDisk, pos + 0x08);
				// The size of the C64 file: the load address, which is only stored in the directory, and the stored data
				int size = getStoredLength(offsets, offset, loadStartAddr, loadEndAddr) + 2;
				String name = Utility.trimTrailing(Utility.getString(cbmDisk, pos+0x10, 16));
				CbmFile cf = new CbmFile(name, getFileType(cbmDisk[pos + 0x01] & 0xff), dirPosition, dirPosition++, offset, size);
				cf.setNameAsBytes(Arrays.copyOfRange(cbmDisk, pos+0x10,pos+0x20));
				cf.setTrack(Utility.getInt16(cbmDisk, pos + 0x08));
				cf.setSector(Utility.getInt16(cbmDisk,pos + 0x0a));
				cf.setOffSet(offset);
				cf.setSizeInBytes(size);
				cf.setSizeInBlocks(size / (DiskImage.BLOCK_SIZE - 2));
				cf.setFileClosed(true);
				cf.setFileLocked(false);
				cf.setLoadAddr(loadStartAddr);
				setCbmFile(i, cf);
				filesUsedCount++;
			} else {
				getCbmFile(i).setFileType(FileType.DEL);
			}
		}
	}

	/**
	 * @return the sorted offsets of the data of all used entries
	 */
	private int[] getDataOffsets(int maxFiles) {
		return IntStream.range(0, maxFiles).map(i -> 0x40 + i * DIR_ENTRY_SIZE)
				.filter(pos -> pos < cbmDisk.length && (cbmDisk[pos] & 0xff) != 0)
				.map(pos -> Utility.getInt32(cbmDisk, pos + 0x08)).sorted().toArray();
	}

	/**
	 * Get the number of bytes stored for a file, which is end - start.
	 * Faulty T64 files made by CONV64 have the end address $C3C6 regardless of the size.
	 * When the end address can't be right, the size is the space up to the data of the next file, or the end of the image.
	 * @return the number of bytes stored, without the load address
	 */
	private int getStoredLength(int[] offsets, int offset, int start, int end) {
		int next = Arrays.stream(offsets).filter(o -> o > offset).findFirst().orElse(cbmDisk.length);
		int available = Math.max(0, Math.min(next, cbmDisk.length) - offset);
		int length = end - start;
		if (end == FAULTY_END_ADDRESS || length <= 0 || length > available) {
			feedbackStream.append("T64: End address 0x").append(Integer.toHexString(end))
				.append(" doesn't fit. Using the ").append(available).append(" bytes up to the next file.\n");
			return available;
		}
		return length;
	}

	/**
	 * The file type byte is often not a 1541 file type, like 0x01 or 0x44. Anything but a closed 1541 file type is a PRG.
	 */
	private static FileType getFileType(int type) {
		return (type & 0x80) != 0 && FileType.get(type & 0x07) != null ? FileType.get(type & 0x07) : FileType.PRG;
	}

	@Override
	public boolean addDirectoryEntry(CbmFile cbmFile, int destTrack, int destSector, boolean isCopyFile, int lengthInBytes) {
		return saveFile(cbmFile, isCopyFile, new byte[lengthInBytes]);
	}

	@Override
	public byte[] getFileData(int number) throws CbmException {
		if (number < getCbmFileSize() && number >= 0) {
			var cf = getCbmFile(number);
			if (cf.getFileType() == FileType.DEL) {
				feedbackStream.append("getFileData ["+number+"]: No data!\n");
				return new byte[0];
			}
			// The C64 file is the load address from the directory, followed by the stored data
			int storedLength = cf.getSizeInBytes() - 2;
			int dataStart = cf.getOffSet();
			int dataEnd = dataStart + storedLength;
			if (cbmDisk.length <  dataEnd || dataStart < 0 || storedLength < 0) {
				throw new CbmException("T64 file ["+number+"] ends at 0x"+Integer.toHexString(dataEnd)+" outside image of size "+Integer.toHexString(cbmDisk.length)+'.');
			}
			var data = new byte[cf.getSizeInBytes()];
			data[0] = (byte) (cf.getLoadAddr() & 0xff);
			data[1] = (byte) ((cf.getLoadAddr() >>> 8) & 0xff);
			Utility.copyBytes(cbmDisk, data, dataStart, 2, storedLength);
			return data;
		} else {
			throw new CbmException("T64 file number "+number+" does not exist.");
		}
	}

	@Override
	protected TrackSector saveFileData(byte[] saveData) {
		return new TrackSector(0,0);
	}

	@Override
	public boolean saveFile(CbmFile cbmFile, boolean isCopyFile, byte[] saveData) {
		if (saveData.length < 2) {
			// The first two bytes are the load address, which is stored in the directory
			feedbackStream.append("saveFile: A T64 file must have at least the two bytes of the load address.\n");
			return false;
		}
		// Only the data after the load address is stored
		int dataPos = expand(saveData.length - 2);
		int entryNum = findUnusedEntry();
		if (entryNum < 0) {
			feedbackStream.append("saveFile: No free directory entry!\n");
			return false;
		}
		writeEntry(cbmFile, entryNum, dataPos, saveData);
		Utility.setInt16(cbmDisk, 0x24, ++filesUsedCount);
		for (int i=2; i < saveData.length; i++) {
			cbmDisk[dataPos + i -2] = saveData[i];
		}
		feedbackStream.append("saveFile: Saved file at entry "+entryNum +" with data at 0x"+Integer.toHexString(dataPos)+".\n");
		return true;
	}

	@Override
	public boolean saveNewImage(File file, String newDiskName, String newDiskID) {
		cbmDisk = null;
		expand(0);
		Utility.setPaddedString(cbmDisk, 0x00, T64_SIGNATURE, T64_SIGNATURE.length());
		setDiskName(Utility.cbmFileName(newDiskName, DISK_NAME_LENGTH), Utility.cbmFileName(newDiskID, DISK_NAME_LENGTH));
		return saveNew(file);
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
	public void deleteFile(CbmFile cf) throws CbmException {
		int pos = 0x40 + cf.getDirPosition() * DIR_ENTRY_SIZE;
		int num = cf.getDirPosition();
		if (cbmDisk[pos] != 0) {
			feedbackStream.append("deleteFile [").append(num).append("]: ").append(cf.getName()).append('\n');
			filesUsedCount = filesUsedCount > 0 ? filesUsedCount - 1 : 0;
			cbmDisk[pos] = 0;
			getCbmFile(num).setFileType(FileType.DEL);
		} else {
			feedbackStream.append("deleteFile [").append(num).append("]: already deleted. ").append(cf.getName()).append('\n');
		}
	}

	@Override
	public Integer validate(List<ValidationError.Error> repairList) {
		feedbackStream.append("validate: not supported for T64 images.\n");
		return 0;
	}

	@Override
	public boolean isSectorFree(int track, int sector) {
		// No sectors on tape
		return false;
	}

	@Override
	public void markSectorFree(int track, int sector) {
		// No sectors on tape
	}

	@Override
	public void markSectorUsed(int track, int sector) {
		// No sectors on tape
	}

	@Override
	protected void setDiskName(String newDiskName, String newDiskID) {
		feedbackStream.append("setDiskName('").append(newDiskName).append("')\n");
		Utility.setPetsciiPadded(cbmDisk, TAPE_NAME_POS, Utility.trimTrailing(newDiskName), TAPE_NAME_LENGTH, SPACE);
	}

	@Override
	protected void writeDirectoryEntry(CbmFile cbmFile, int dirEntryNumber) {
		int pos = 0x40 + dirEntryNumber * DIR_ENTRY_SIZE;
		feedbackStream.append("T64.writeDirectoryEntry: 0x"+Integer.toHexString(pos));
		var name = Utility.getPetsciiName(cbmFile.getName());
		for (int i=0; i<16; i++) {
			if (i < name.length) {
				byte c = name[i];
				cbmDisk[pos + 0x10 + i] = c == SPACE ? Utility.BLANK : c;
			} else {
				cbmDisk[pos + 0x10 + i] = SPACE;
			}
		}
	}

	private int findUnusedEntry() {
		// The number of entries in the directory. The list of files has one more, so it can't be used here.
		int capacity = Utility.getInt16(cbmDisk, 0x22);
		for (int i=0; i<capacity; i++) {
			int pos = 0x40 + i * DIR_ENTRY_SIZE;
			if ((cbmDisk[pos] & 0xff) == 0) {
				return i;
			}
		}
		return -1;
	}

	private int expand(int dataSize) {
		int dataPos;
		int newCapacity;
		if (cbmDisk != null) {
			byte[] oldDisk = cbmDisk;
			int oldCapacity = Utility.getInt16(cbmDisk, 0x22);
			cbmDisk = new byte[cbmDisk.length + DIR_ENTRY_SIZE + dataSize];
			Arrays.fill(cbmDisk, (byte) 0);
			// copy header
			Utility.copyBytes(oldDisk, cbmDisk, 0, 0, 0x40);
			// copy entries
			for (int i=0; i < oldCapacity; i++) {
				int pos = 0x40 + i * DIR_ENTRY_SIZE;
				if (pos < oldDisk.length && (oldDisk[pos] & 0xff) != 0) {
					Utility.copyBytes(oldDisk, cbmDisk, pos, pos, DIR_ENTRY_SIZE);
					Utility.setInt32(cbmDisk, pos + 0x08, Utility.getInt32(cbmDisk, pos + 0x08) + DIR_ENTRY_SIZE);
				}
			}
			// copy data, which starts after the old directory
			for (int i=0x40 + oldCapacity * DIR_ENTRY_SIZE; i< oldDisk.length; i++) {
				cbmDisk[i + DIR_ENTRY_SIZE] = oldDisk[i];
			}
			//
			Utility.setInt16(cbmDisk, 0x22, oldCapacity + 1);
			newCapacity = oldCapacity + 1;
			dataPos = oldDisk.length + DIR_ENTRY_SIZE;
		} else {
			cbmDisk = new byte[0x40 + DIR_ENTRY_SIZE + dataSize];
			Arrays.fill(cbmDisk, (byte) 0);
			Utility.setInt16(cbmDisk, 0x20, 0x0101);	// version
			Utility.setInt16(cbmDisk, 0x22, 1);	// maxEntries
			Utility.setInt16(cbmDisk, 0x24, 0);	// usedEntries
			for (int i=0x28; i<0x40; i++) {
				cbmDisk[i] = SPACE;
			}
			newCapacity = 1;
			filesUsedCount = 0;
			dataPos = 0x40 + DIR_ENTRY_SIZE;
		}
		initCbmFile(newCapacity);
		readDirectory();
		return dataPos;
	}

	private void writeEntry(CbmFile cf, int entryNum, int dataPos, byte[] data) {
		if (entryNum >= 0) {
			int loadAddr;
			int endAddr;
			if (data != null && data.length >= 2) {
				// The end address is where loading ends: the load address and the number of bytes after it
				loadAddr = (data[0] & 0xff) | ((data[1] << 8) & 0xff00);
				endAddr = (loadAddr + data.length - 2) & 0xffff;
			} else {
				loadAddr = 0x0000;
				endAddr = data != null ? data.length : 0;
			}
			int pos = 0x40 + entryNum * DIR_ENTRY_SIZE;
			cbmDisk[pos + 0x00] = 1;	// normal file
			cbmDisk[pos + 0x01] = (byte) ((cf.getFileType().type | 0x80 ) & 0xff);
			Utility.setInt16(cbmDisk, pos + 0x02, loadAddr);	// loadAddr
			Utility.setInt16(cbmDisk, pos + 0x04, endAddr);		// loadAddr + dataLength = endAddr
			Utility.setInt32(cbmDisk, pos + 0x08, dataPos);		// offset into container for data
			var name = Utility.getPetsciiName(cf.getName());
			for (int i=0; i< 16; i++) {
				cbmDisk[pos + 0x10 + i] = i < name.length ? name[i] : SPACE;
			}
		}
	}

	@Override
	public TrackSector getSector(int offset) {
		return null;
	}

	@Override
	public int getBlocksFree() {
		return DEFAULT_ZERO;
	}

	@Override
	public int getFirstSector() {
		return DEFAULT_ZERO;
	}

	@Override
	public int getMaxSectors(int trackNumber) {
		return DEFAULT_ZERO;
	}

	@Override
	public int getTrackCount() {
		return DEFAULT_ZERO;
	}

	@Override
	public int getMaxSectorCount() {
		return DEFAULT_ZERO;
	}
}
