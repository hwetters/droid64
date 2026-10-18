package droid64.d64;

import java.io.File;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;

import com.github.junrar.rarfile.BaseBlock;
import com.github.junrar.rarfile.FileHeader;

import droid64.gui.Setting;
import jp.gr.java_conf.dangan.util.lha.LhaHeader;

/**<pre style='font-family:sans-serif;'>
 * Created on 05.07.2004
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
 *</pre>
 * @author wolf
 */
public class DirEntry implements Serializable {
	// Num, Blk, Name, Type, Flag, Trk, Sec

	private static final long serialVersionUID = 1L;
	private int number;
	private int blocks;
	/** The size in bytes of a file in an archive or on an FTP server, or -1 when it isn't known */
	private long size = -1;
	private String name;
	private String type;
	private String flags;
	/** A directory of an Amiga disk, which has no size */
	private boolean amigaDirectory;
	private int track;
	private int sector;

	private boolean isFile = true;
	private boolean isImageFile = false;
	private File file;

	private DirEntryType dirEntryType;
	private DirEntry parent = null;
	private String longName;
	/** The data of an archive which is not a file of its own, like one within another archive, a disk image or on an FTP server. */
	private byte[] archiveData;
	/** An LZX archive read from this entry, kept for unpacking its entries. */
	private transient LzxArchive lzxArchive;
	private final List<DirEntry> childList = new ArrayList<>();

	/** Directory entry types */
	public enum DirEntryType {
		/** File system file */
		FILE, 
		/** File system directory */
		DIRECTORY,
		/** Disk image */
		IMAGE,
		/** Disk image file */
		IMAGE_FILE,
		/** Zip file */
		ZIP,
		/** Zip folder */
		ZIP_FOLDER,
		/** Rar file */
		RAR,
		/** Rar folder */
		RAR_FOLDER,
		/** Lha entry */
		LHA,
		/** Lha folder */
		LHA_FOLDER,
		/** Disk image partition */
		PARTITION,
		/** Lzx entry */
		LZX,
		/** Lzx folder */
		LZX_FOLDER,
		/** File on an FTP server */
		FTP,
		/** Folder on an FTP server */
		FTP_FOLDER;
	}

	public DirEntry(CbmFile file, int fileNum, DirEntry parent) {
		this.parent = parent;
		dirEntryType = DirEntryType.IMAGE_FILE;
		number = fileNum;
		name = file.getName();

		type = file.getFileType()!=null ? file.getFileType().name() : "???";
		longName = name;
		if (file instanceof AdfFile) {
			// Amiga files have a size in bytes, and are found by their header block. The attributes are the
			// protection bits, or the file system of a partition, and directories have Dir as their size.
			var adfFile = (AdfFile) file;
			amigaDirectory = adfFile.getEntryType() == ADF.EntryType.DIRECTORY;
			if (adfFile.getFileSystem() != null) {
				flags = adfFile.getFileSystem();
			} else {
				flags = adfFile.getProtection() >= 0 ? AdfFile.getProtectionString(adfFile.getProtection()) : Utility.EMPTY;
			}
			blocks = file.getSizeInBytes();
			track = file.getDirTrack();
			sector = file.getDirSector();
		} else {
			// CBM and CP/M files
			blocks = file.getSizeInBlocks();
			flags = (file.isFileLocked() ? "<" : Utility.EMPTY) + (file.isFileClosed() ? Utility.EMPTY : "*");
			track = file.getTrack();
			sector = file.getSector();
		}
	}

	public DirEntry(File file, int fileNum, DirEntry parent) {
		this.parent = parent;
		dirEntryType = file.isDirectory() ? DirEntryType.DIRECTORY : DirEntryType.FILE;
		number = fileNum;
		name = file.getName();
		// Files of over 2 GB, like virtual machine disks, have their size, not one which wraps around to below 0
		size = file.length();
		blocks = (int) Math.min(size, Integer.MAX_VALUE);
		isFile = !file.isDirectory();
		type = file.isDirectory() ? "DIR" : "FILE";
		flags =	(file.canRead() ? "r" : "-") + (file.canWrite() ? "w" : "-") + (file.canExecute() ? "x" : "-");
		isImageFile = isFile && Setting.isImageFileName(file);
		this.file = file;
		longName = file.getPath();
	}

	public DirEntry(File zipFile, ZipEntry zipEntry, int fileNum, DirEntry parent) {
		this.parent = parent;
		dirEntryType = zipEntry.isDirectory() ? DirEntryType.ZIP_FOLDER : DirEntryType.ZIP;
		number = fileNum;
		longName = zipEntry.getName();
		var path = longName.endsWith("/") ? longName.substring(0, longName.length() - 1) : longName;
		name = path.substring(path.lastIndexOf('/') + 1);
		size = zipEntry.getSize();
		blocks = (int) Math.min(size, Integer.MAX_VALUE);
		isFile = !zipEntry.isDirectory();
		isImageFile = isFile && Setting.isImageFileName(name, size);
		flags = zipEntry.getComment() != null ? zipEntry.getComment() : Utility.EMPTY;
		file = zipFile;
	}

	public DirEntry(File rarFile, FileHeader rarEntry, int fileNum, DirEntry parent) {
		this.parent = parent;
		longName = rarEntry.getFileName();
		name = rarEntry.getFileName().substring(rarEntry.getFileName().lastIndexOf('\\') + 1);
		dirEntryType = rarEntry.isDirectory() ? DirEntryType.RAR_FOLDER : DirEntryType.RAR;
		number = fileNum;
		size = rarEntry.getFullUnpackSize();
		blocks = (int) Math.min(size, Integer.MAX_VALUE);
		isFile = !rarEntry.isDirectory();
		isImageFile = isFile && Setting.isImageFileName(name, size);
		flags = rarFlags(rarEntry.getFlags());
		file = rarFile;
	}

	/**
	 * An entry in an LZX archive.
	 * @param lzxEntry the entry
	 * @param fileNum the row number
	 * @param parent the archive
	 */
	public DirEntry(LzxArchive.Entry lzxEntry, int fileNum, DirEntry parent) {
		this.parent = parent;
		longName = lzxEntry.getName();
		// Folders have a trailing path separator
		isFile = !longName.endsWith("/");
		var path = isFile ? longName : longName.substring(0, longName.length() - 1);
		name = path.substring(path.lastIndexOf('/') + 1);
		flags = lzxEntry.getComment();
		dirEntryType = isFile ? DirEntryType.LZX : DirEntryType.LZX_FOLDER;
		number = fileNum;
		size = lzxEntry.getSize();
		blocks = (int) Math.min(size, Integer.MAX_VALUE);
		isImageFile = isFile && Setting.isImageFileName(name, size);
		file = parent != null ? parent.getFile() : null;
	}

	public DirEntry(File lhaFile, LhaHeader lhaEntry, int fileNum, DirEntry parent) {
		this.parent = parent;
		longName = lhaEntry.getPath();
		// Folders have a trailing path separator
		isFile = !longName.endsWith("\\") && !longName.endsWith("/");
		var path = isFile ? longName : longName.substring(0, longName.length() - 1);
		name = path.substring(Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/')) + 1);
		// Amiga LHA archives store a file comment after a NUL in the name. The long name is kept as is, as it is used to find the entry.
		int nul = name.indexOf('\0');
		if (nul >= 0) {
			flags = name.substring(nul + 1);
			name = name.substring(0, nul);
		}
		dirEntryType = isFile ? DirEntryType.LHA : DirEntryType.LHA_FOLDER;
		number = fileNum;
		size = lhaEntry.getOriginalSize();
		blocks = (int) Math.min(size, Integer.MAX_VALUE);
		isImageFile = isFile && Setting.isImageFileName(name, size);
		file = lhaFile;
	}

	public DirEntry(String archiveName, int row, DirEntryType dirEntryType, DirEntry parent) {
		this.parent = parent;
		longName = archiveName;
		name = archiveName;
		this.dirEntryType = dirEntryType;
		number = row;
		isImageFile = isFile && Setting.isImageFileName(name, size);
	}

	/**
	 * An entry on an FTP server.
	 * @param name the name
	 * @param row the row number
	 * @param folder true for a folder
	 * @param size the size in bytes of a file
	 * @param parent the folder the entry is in
	 */
	public DirEntry(String name, int row, boolean folder, long size, DirEntry parent) {
		this(name, row, folder ? DirEntryType.FTP_FOLDER : DirEntryType.FTP, parent);
		isFile = !folder;
		// A size below 0 is one the server didn't give
		isImageFile = isFile && Setting.isImageFileName(name, size >= 0 ? size : Setting.UNKNOWN_SIZE);
		this.size = Math.max(0, size);
		blocks = (int) Math.min(this.size, Integer.MAX_VALUE);
		flags = folder ? "DIR" : Utility.EMPTY;
	}

	private String rarFlags(short value) {
		String s = "";
		if ((value & BaseBlock.LHD_WINDOWMASK) == BaseBlock.LHD_DIRECTORY) {
			s += "DIR";
		}
		return s;
	}

	public DirEntry getParent() {
		return parent;
	}

	public DirEntryType getDirEntryType() {
		return dirEntryType;
	}

	public void setParent(DirEntry parent) {
		this.parent = parent;
	}

	public File getFile() {
		return file;
	}

	public void setFile(File file) {
		this.file = file;
	}

	public byte[] getArchiveData() {
		return archiveData;
	}

	public LzxArchive getLzxArchive() {
		return lzxArchive;
	}

	public void setLzxArchive(LzxArchive lzxArchive) {
		this.lzxArchive = lzxArchive;
	}

	public void setArchiveData(byte[] archiveData) {
		this.archiveData = archiveData;
	}

	public boolean isImageFile() {
		return isImageFile;
	}

	@Override
	public String toString() {
		return String.format("%3d %3d \"%16s\" %3s%3s %2d %2d", number, blocks,
				name != null ? name : Utility.EMPTY, type != null ? type : Utility.EMPTY,
				flags != null ? flags : Utility.EMPTY, track, sector);
	}

	/**
	 * @return num blocks
	 */
	public int getBlocks() {
		return blocks;
	}

	/**
	 * @return the size in bytes of a file in a folder, an archive or on an FTP server, or -1 when it isn't known
	 */
	public long getSize() {
		return size;
	}

	/**
	 * @return the size in bytes, also of files of over 2 GB, when it is known, and else the blocks, like of a file
	 * of a disk image
	 */
	public long getLength() {
		return size >= 0 ? size : blocks;
	}

	/**
	 * @return flags
	 */
	public String getFlags() {
		return flags;
	}

	/** @return true for a directory of an Amiga disk */
	public boolean isAmigaDirectory() {
		return amigaDirectory;
	}

	/**
	 * @return name
	 */
	public String getName() {
		return name;
	}

	/**
	 * @return number
	 */
	public int getNumber() {
		return number;
	}

	/**
	 * @return sector
	 */
	public int getSector() {
		return sector;
	}

	/**
	 * @return track
	 */
	public int getTrack() {
		return track;
	}

	/**
	 * @return type
	 */
	public String getType() {
		return type;
	}

	/**
	 * @param i blocks
	 */
	public void setBlocks(int i) {
		blocks = i;
	}

	/**
	 * @param string flags
	 */
	public void setFlags(String string) {
		flags = string;
	}

	/**
	 * @param string name
	 */
	public void setName(String string) {
		name = string;
	}

	/**
	 * @param i number
	 */
	public void setNumber(int i) {
		number = i;
	}

	/**
	 * @param i sector
	 */
	public void setSector(int i) {
		sector = i;
	}

	/**
	 * @param i track
	 */
	public void setTrack(int i) {
		track = i;
	}

	/**
	 * @param string type
	 */
	public void setType(String string) {
		type = string;
	}

	/**
	 * @return is file
	 */
	public boolean isFile() {
		return isFile;
	}

	public List<DirEntry> getChildList() {
		return childList;
	}

	public String getLongName() {
		return longName;
	}

	public void setLongName(String longName) {
		this.longName = longName;
	}

	public String getFullPath() {
		return Optional.ofNullable(parent).map(p -> p.getFullPath() + '/').orElse("") + name;
	}

}
