package droid64.d64;

import java.io.File;
import java.io.Serializable;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * <pre style='font-family:sans-serif;'>
 * Created on 21.06.2004
 *
 *   droiD64 - A graphical filemanager for D64 files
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
 * </pre>
 *
 * @author wolf
 */
public class CbmFile implements Comparable<CbmFile>, Serializable {

	private static final long serialVersionUID = 1L;

	public static final int MAX_NAME_LENGTH = 16;

	private boolean fileScratched;
	private FileType fileType;
	private boolean fileLocked;
	private boolean fileClosed;
	private int track;
	private int sector;
	private String name; // string[16]
	private byte[] nameAsBytes = new byte[MAX_NAME_LENGTH];
	private int relTrack;
	private int relSector;
	private int recordLength;
	/** FileStructure, FileType, Year, Month, Day. Hour, Minute */
	private int[] geos = new int[7];
	private int sizeInBytes;
	private int sizeInBlocks;
	private int dirTrack; // next directory track
	private int dirSector; // next directory sector
	private int dirPosition; // position in directory
	private int offSet;
	private int lsu; // last sector usage
	private int loadAddr;
	private File fsFile;

	public static final int GEOS_NORMAL = 0x00;
	public static final int GEOS_BASIC = 0x01;
	public static final int GEOS_ASM = 0x02;
	public static final int GEOS_DATA = 0x03;
	public static final int GEOS_SYS = 0x04;
	public static final int GEOS_DESK_ACC = 0x05;
	public static final int GEOS_APPL = 0x06;
	public static final int GEOS_APPL_DATA = 0x07;
	public static final int GEOS_FONT = 0x08;
	public static final int GEOS_PRT_DRV = 0x09;
	public static final int GEOS_INPUT_DRV = 0x0a;
	public static final int GEOS_DISK_DRV = 0x0b;
	public static final int GEOS_SYS_BOOT = 0x0c;
	public static final int GEOS_TEMP = 0x0d;
	public static final int GEOS_AUTOEXEC = 0x0e;
	public static final int GEOS_UNDFINED = 0xff;

	public CbmFile() {
		fileScratched = true;
		fileType = FileType.DEL;
		fileLocked = false;
		fileClosed = false;
		track = 0;
		sector = 0;
		name = Utility.EMPTY;
		Arrays.fill(nameAsBytes, (byte) 0);
		relTrack = 0;
		relSector = 0;
		recordLength = 0;
		geos[0] = 0;
		geos[1] = 0;
		geos[2] = 0;
		geos[3] = 0;
		geos[4] = 0;
		geos[5] = 0;
		sizeInBytes = 0;
		sizeInBlocks = 0;
		dirTrack = 0;
		dirSector = 0;
		dirPosition = 0;
		lsu = 0;
		loadAddr = 0;
	}

	public CbmFile(CbmFile that) {
		this.fileScratched = that.fileScratched;
		this.fileType = that.fileType;
		this.fileLocked = that.fileLocked;
		this.fileClosed = that.fileClosed;
		this.track = that.track;
		this.sector = that.sector;
		this.name = that.name;
		System.arraycopy(that.nameAsBytes, 0, this.nameAsBytes, 0, MAX_NAME_LENGTH);
		this.relTrack = that.relTrack;
		this.relSector = that.relSector;
		this.recordLength = that.recordLength;
		System.arraycopy(that.geos, 0, this.geos, 0, geos.length);
		this.sizeInBytes = that.sizeInBytes;
		this.sizeInBlocks = that.sizeInBlocks;
		this.dirTrack = that.dirTrack;
		this.dirSector = that.dirSector;
		this.dirPosition = that.dirPosition;
		this.lsu = that.lsu;
		this.loadAddr = that.loadAddr;
	}

	public CbmFile(String name, FileType fileType, int dirPosition, int track, int sector, int size) {
		this.name = name;
		this.fileType = fileType;
		this.dirPosition = dirPosition;
		this.track = track;
		this.sector = sector;
		this.sizeInBytes = size;
		fileScratched = false;
		fileLocked = false;
		fileClosed = false;
	}

	/**
	 * Construct entry from position in disk image.
	 *
	 * @param data
	 *            byte[]
	 * @param position
	 *            int
	 */
	public CbmFile(byte[] data, int position) {
		dirTrack = data[position + 0x00] & 0xff;
		dirSector = data[position + 0x01] & 0xff;
		fileScratched = (data[position + 0x02] & 0xff) == 0;
		int fileTypeId = data[position + 0x02] & 0x07;
		fileType = FileType.get(fileTypeId <= 5 ? fileTypeId : 0);
		fileLocked = (data[position + 0x02] & 0x40) != 0;
		fileClosed = (data[position + 0x02] & 0x80) != 0;
		track = data[position + 0x03] & 0xff;
		sector = data[position + 0x04] & 0xff;
		System.arraycopy(data, position + 0x05, nameAsBytes, 0, MAX_NAME_LENGTH);
		name = getName(nameAsBytes);
		relTrack = data[position + 0x15] & 0xff;
		relSector = data[position + 0x16] & 0xff;
		recordLength = data[position + 0x17] & 0xff;
		for (int i = 0; i < geos.length; i++) {
			geos[i] = data[position + 0x17 + i] & 0xff;
		}
		sizeInBlocks = (data[position + 0x1e] & 0xff) | ((data[position + 0x1f] & 0xff) * 256);
	}

	/**
	 * @param type type
	 * @return file type
	 */
	public static String getFileType(int type) {
		return Optional.ofNullable(FileType.get(type)).map(FileType::name).orElse(null);
	}

	/**
	 * @return string array of file type names
	 */
	public static String[] getFileTypes() {
		return FileType.getNames();
	}

	/**
	 * Checks if fileName ends with .del, .seq, .prg, .usr or .rel and returns the corresponding file type.<br>
	 * If there is no matching file extension, TYPE_PRG is return
	 * @param fileName fileName
	 * @return file type
	 */
	public static FileType getFileTypeFromFileExtension(String fileName) {
		String name = fileName != null ? fileName.toLowerCase() : Utility.EMPTY;
		if (name.endsWith(".del")) {
			return FileType.DEL;
		} else if (name.endsWith(".seq")) {
			return FileType.SEQ;
		} else if (name.endsWith(".usr")) {
			return FileType.USR;
		} else if (name.endsWith(".rel")) {
			return FileType.REL;
		} else {
			// A PC64 file, like .s00 for a SEQ file
			return Optional.ofNullable(P00.getFileType(name)).orElse(FileType.PRG);
		}
	}

	@Override
	public String toString() {
		var builder = new StringBuilder();
		builder.append("CbmFile [");
		toString(builder);
		builder.append(']');
		return builder.toString();
	}

	public String asDirString() {
		return String.format("%-5s%-18s%s%-3s%s", sizeInBlocks, '"' + name + '"', fileClosed ? Utility.SPACE : "*",
			fileType.name(), fileLocked ? "<" : Utility.SPACE);
	}

	public void toString(StringBuilder builder) {
		builder.append(" dirSector=").append(dirSector)
			.append(" dirTrack=").append(dirTrack)
			.append(" fileClosed=").append(fileClosed)
			.append(" fileLocked=").append(fileLocked)
			.append(" fileScratched=").append(fileScratched)
			.append(" fileType=").append(fileType)
			.append(" geos=").append(Arrays.toString(geos))
			.append(" loadAddr=").append(loadAddr)
			.append(" lsu=").append(lsu)
			.append(" name=").append(name)
			.append(" nameAsBytes=").append(Utility.hexDumpData(nameAsBytes))
			.append(" offSet=").append(offSet)
			.append(" relSector=").append(relSector)
			.append(" relTrack=").append(relTrack)
			.append(" recordLength=").append(recordLength)
			.append(" sector=").append(sector)
			.append(" sizeInBlocks=").append(sizeInBlocks)
			.append(" sizeInBytes=").append(sizeInBytes)
			.append(" track=").append(track);
	}

	/**
	 * @return true when file is closed
	 */
	public boolean isFileClosed() {
		return fileClosed;
	}

	/**
	 * @return true when file is locked
	 */
	public boolean isFileLocked() {
		return fileLocked;
	}

	/**
	 * @return true when file is scratched
	 */
	public boolean isFileScratched() {
		return fileScratched;
	}

	/**
	 * @return type of file
	 */
	public FileType getFileType() {
		return fileType;
	}

	/**
	 * @param whichone
	 *            goes attribute number
	 * @return true if geos
	 */
	public int getGeos(int whichone) {
		return geos[whichone];
	}

	/**
	 * @param nameAsBytes the PETSCII bytes of a name in a directory entry, padded with shifted spaces
	 * @return the name, with the characters which show the PETSCII in the C64 font, and without the padding
	 */
	public static String getName(byte[] nameAsBytes) {
		var buf = new StringBuilder();
		for (int i = 0; i < MAX_NAME_LENGTH && i < nameAsBytes.length; i++) {
			int c = nameAsBytes[i] & 0xff;
			if (c != (Utility.BLANK & 0xff)) {
				buf.append((char) (Utility.PETSCII_TABLE[c]));
			}
		}
		return buf.toString();
	}

	/**
	 * @return name
	 */
	public String getName() {
		return name;
	}
	
	/**
	 * @return name
	 */
	public byte[] getNameAsBytes() {
		return nameAsBytes;
	}

	/**
	 * @return relative sector
	 */
	public int getRelSector() {
		return relSector;
	}

	/**
	 * @return relative track
	 */
	public int getRelTrack() {
		return relTrack;
	}

	/**
	 * @return REL record length
	 */
	public int getRecordLength() {
		return recordLength;
	}

	/**
	 * @return sector
	 */
	public int getSector() {
		return sector;
	}

	/**
	 * @return size in bytes
	 */
	public int getSizeInBytes() {
		return sizeInBytes;
	}

	/**
	 * @return track
	 */
	public int getTrack() {
		return track;
	}

	/**
	 * @param b
	 *            file closed
	 */
	public void setFileClosed(boolean b) {
		fileClosed = b;
	}

	/**
	 * @param b
	 *            file locked
	 */
	public void setFileLocked(boolean b) {
		fileLocked = b;
	}

	/**
	 * @param b
	 *            file scratched
	 */
	public void setFileScratched(boolean b) {
		fileScratched = b;
	}

	/**
	 * @param ft
	 *            file type
	 */
	public void setFileType(FileType ft) {
		fileType = ft;
	}

	/**
	 * @param where
	 *            geos field number
	 * @param bs
	 *            data
	 */
	public void setGeos(int where, int bs) {
		geos[where] = bs;
	}

	/**
	 * @param string
	 *            name
	 */
	public void setName(String string) {
		name = string;
	}

	/**
	 * @param bytes the new name as bytes
	 */
	public void setNameAsBytes(byte[] bytes) {
		System.arraycopy(bytes, 0, this.nameAsBytes, 0, Math.min(MAX_NAME_LENGTH, bytes.length));
	}

	/**
	 * @param b
	 *            relative sector
	 */
	public void setRelSector(int b) {
		relSector = b;
	}

	/**
	 * @param b
	 *            relative track
	 */
	public void setRelTrack(int b) {
		relTrack = b;
	}

	/**
	 * @param b
	 *            sector
	 */
	public void setSector(int b) {
		sector = b;
	}

	/**
	 * @param i
	 *            size in bytes
	 */
	public void setSizeInBytes(int i) {
		sizeInBytes = i;
	}

	/**
	 * @param b
	 *            track
	 */
	public void setTrack(int b) {
		track = b;
	}

	/**
	 * @return directory sector
	 */
	public int getDirSector() {
		return dirSector;
	}

	/**
	 * @return directory track
	 */
	public int getDirTrack() {
		return dirTrack;
	}

	/**
	 * @return size in blocks
	 */
	public int getSizeInBlocks() {
		return sizeInBlocks;
	}

	/**
	 * @param i
	 *            directory sector
	 */
	public void setDirSector(int i) {
		dirSector = i;
	}

	/**
	 * @param i
	 *            directory track
	 */
	public void setDirTrack(int i) {
		dirTrack = i;
	}

	/**
	 * @param i
	 *            size in blocks
	 */
	public void setSizeInBlocks(int i) {
		sizeInBlocks = i;
	}

	/**
	 * @return directory position
	 */
	public int getDirPosition() {
		return dirPosition;
	}

	/**
	 * @param i
	 *            direcotry position
	 */
	public void setDirPosition(int i) {
		dirPosition = i;
	}

	public int getOffSet() {
		return offSet;
	}

	public void setOffSet(int offSet) {
		this.offSet = offSet;
	}

	public int getLsu() {
		return lsu;
	}

	/**
	 * @param lsu
	 *            last sector usage
	 */
	public void setLsu(int lsu) {
		this.lsu = lsu;
	}

	public int getLoadAddr() {
		return loadAddr;
	}

	public void setLoadAddr(int loadAddr) {
		this.loadAddr = loadAddr;
	}

	/**
	 * @param recordLength the record length of a REL file, which is in the byte of the directory entry where GEOS
	 * files have their structure, so it is set there too
	 */
	public void setRecordLength(int recordLength) {
		this.recordLength = recordLength;
		geos[0] = recordLength;
	}

	@Override
	public int compareTo(CbmFile that) {
		if (this.name == null && that.name == null) {
			return 0;
		} else if (this.name == null || that.name == null) {
			return this.name == null ? -1 : 1;
		} else {
			return name.compareToIgnoreCase(that.name);
		}
	}

	@Override
	public int hashCode() {
		int result = 1;
		result = 31 * result + ((name == null) ? 0 : name.hashCode());
		return result;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (obj == null) {
			return false;
		}
		if (!getClass().equals(obj.getClass())) {
			return false;
		}
		CbmFile other = (CbmFile) obj;
		if (name == null) {
			if (other.name != null) {
				return false;
			}
		} else if (!name.equals(other.name)) {
			return false;
		}
		return true;
	}

	/**
	 * Write CbmFile as bytes in data at offset.
	 * @param data the disk data
	 * @param offset where to start writing
	 */
	public void toBytes(byte[] data, int offset) {
		if (data == null || offset + DiskImage.DIR_ENTRY_SIZE > data.length) {
			return;
		}
		// file attributes
		data[offset + 2] = 0;
		if (!fileScratched) {
			data[offset + 2] = (byte) fileType.type;
			if (fileLocked) {
				data[offset + 2] |= 64;
			}
			if (fileClosed) {
				data[offset + 2] |= 128;
			}
		}
		// file track / sector (where to start reading)
		data[offset + 3] = (byte) track;
		data[offset + 4] = (byte) sector;
		// FileName
		for (int i = 0; i < DiskImage.DISK_NAME_LENGTH; i++) {
			data[offset + 5 + i] = i < name.length() ? (byte) nameAsBytes[i] : Utility.BLANK;
		}
		// relative Track/Sector
		data[offset + 21] = (byte) relTrack;
		data[offset + 22] = (byte) relSector;
		// GEOS: structure, type, and the date and time down to the minute
		for (int i = 0; i < geos.length; i++) {
			data[offset + 23 + i] = (byte) geos[i];
		}
		// Size
		data[offset + 30] = (byte) sizeInBlocks;
		data[offset + 31] = (byte) (sizeInBlocks / DiskImage.BLOCK_SIZE);
	}

	public File getFsFile() {
		return fsFile;
	}

	public void setFsFile(File fsFile) {
		this.fsFile = fsFile;
	}

	public CbmFile getParent() {
		return null;
	}

	public String getParentPath() {
		return Optional.ofNullable(getParent())
				.map(CbmFile::getParentPath)
				.filter(Objects::nonNull)
				.map(s -> s + File.separator + getName())
				.orElse(getName());
	}
	
}
