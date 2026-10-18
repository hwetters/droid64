package droid64.d64;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

import droid64.d64.DirEntry.DirEntryType;

/**<pre style='font-family:sans-serif;'>
 * Created on 10.10.2026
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
 * One folder level of an archive, as shown in a DiskPanel.<br>
 * Every listing knows its child entries and the listing it was opened from (its parent),
 * so navigating up returns to the previous listing. A folder within an archive has the enclosing folder as parent,
 * the top level of a nested archive has the folder of the outer archive as parent,
 * the top level of an archive within a disk image has no parent but knows the image to return to,
 * and the top level of an archive on the file system has no parent.
 */
public class ArchiveListing {

	private final ArchiveListing parent;
	/** Path of what contains the archive, or null when the archive is on the file system. */
	private final String prefix;
	/** When the archive was opened from a disk image: where to return to when leaving the archive. Otherwise null. */
	private final ImageOrigin imageOrigin;
	/** The archive, with all its entries in the child list. */
	private final DirEntry archive;
	private final Archive.Type type;
	private final String password;
	/** Path of the folder within the archive, empty for the top level. */
	private final String folder;
	/** Folders first, then files. */
	private final List<DirEntry> entries;

	private ArchiveListing(ArchiveListing parent, String prefix, ImageOrigin imageOrigin, DirEntry archive, Archive.Type type, String password, String folder) {
		this.parent = parent;
		this.prefix = prefix;
		this.imageOrigin = imageOrigin;
		this.archive = archive;
		this.type = type;
		this.password = password;
		this.folder = folder;
		this.entries = Collections.unmodifiableList(buildEntries());
	}

	/**
	 * For listings of other kinds of folders, like on FTP servers, which override the methods.
	 * @param parent the listing this listing was opened from, or null
	 * @param type the type of archive, or null when this is not an archive
	 */
	protected ArchiveListing(ArchiveListing parent, Archive.Type type) {
		this.parent = parent;
		this.prefix = null;
		this.imageOrigin = null;
		this.archive = null;
		this.type = type;
		this.password = null;
		this.folder = Utility.EMPTY;
		this.entries = Collections.emptyList();
	}

	/**
	 * Get the top level listing of an archive.
	 * @param parent the listing the archive was opened from, or null when opened from the file system
	 * @param archive the archive with its entries already read into its child list
	 * @param type the archive type
	 * @param password the password, or null
	 * @return the listing
	 */
	public static ArchiveListing open(ArchiveListing parent, DirEntry archive, Archive.Type type, String password) {
		return new ArchiveListing(parent, parent != null ? parent.getTitle() : null, null, archive, type, password, Utility.EMPTY);
	}

	/**
	 * Get the top level listing of an archive within a disk image.
	 * @param origin the disk image, and where in it the archive was opened
	 * @param archive the archive with its entries already read into its child list
	 * @param type the archive type
	 * @param password the password, or null
	 * @return the listing
	 */
	public static ArchiveListing openFromImage(ImageOrigin origin, DirEntry archive, Archive.Type type, String password) {
		return new ArchiveListing(null, origin.title, origin, archive, type, password, Utility.EMPTY);
	}

	/**
	 * Get the listing of a folder in this listing.
	 * @param folderEntry the folder entry, which must be one of the entries of this listing
	 * @return the listing of the folder
	 */
	public ArchiveListing openFolder(DirEntry folderEntry) {
		return new ArchiveListing(this, prefix, null, archive, type, password, getPath(folderEntry));
	}

	/**
	 * @return the listing this listing was opened from, or null when it was opened from the file system
	 */
	public ArchiveListing getParent() {
		return parent;
	}

	/**
	 * @return the disk image to return to when leaving this listing, or null when this is not the top level of an archive within a disk image
	 */
	public ImageOrigin getImageOrigin() {
		return imageOrigin;
	}

	/**
	 * @return the child entries, folders first and then files
	 */
	public List<DirEntry> getEntries() {
		return entries;
	}

	/**
	 * @return the name of this folder or archive, as it is shown in the parent listing
	 */
	public String getName() {
		if (folder.isEmpty()) {
			return archive.getName();
		}
		return folder.substring(folder.lastIndexOf('/') + 1);
	}

	/**
	 * @return the full path to this listing, including any outer archives and folders
	 */
	public String getTitle() {
		// An archive on the file system is shown with its full path
		var name = prefix == null && archive.getFile() != null ? archive.getFile().getAbsolutePath() : archive.getName();
		return Optional.ofNullable(prefix).map(p -> p + '/').orElse(Utility.EMPTY)
				+ (folder.isEmpty() ? name : name + '/' + folder);
	}

	/**
	 * @return the type of archive, or null when this is not an archive
	 */
	public Archive.Type getType() {
		return type;
	}

	/**
	 * @return what kind of listing this is, to show as a heading, like ZIP FILE
	 */
	public String getLabel() {
		return type + " FILE";
	}

	public String getPassword() {
		return password;
	}

	/**
	 * @return the archive this listing is a part of
	 */
	public DirEntry getArchive() {
		return archive;
	}

	/**
	 * Read the data of a file entry in this listing.
	 * @param entry the entry
	 * @return the data
	 * @throws CbmException when reading failed, or the heap has no room for the data
	 */
	public byte[] getData(DirEntry entry) throws CbmException {
		checkHeapFor(entry);
		switch (type) {
		case ZIP: return Utility.getDataFromZipFileEntry(archive, entry.getLongName());
		case RAR: return Utility.getDataFromRarFileEntry(archive, entry.getLongName(), password);
		case LHA: return Utility.getDataFromLhaFileEntry(archive, entry.getLongName());
		case LZX: return Utility.getDataFromLzxFileEntry(archive, entry.getLongName());
		default: throw new CbmException("Unsupported archive type " + type);
		}
	}

	/**
	 * Check that the heap has room for the data of an entry, and a copy of it, before it is read.
	 * @param entry the entry
	 * @throws CbmException when there is no room, which says how to start DroiD64 with a larger heap
	 */
	protected static void checkHeapFor(DirEntry entry) throws CbmException {
		if (entry.getSize() > 0) {
			Utility.checkHeapFor(entry.getSize(), entry.getName());
		}
	}

	/**
	 * @param entry the entry
	 * @return true when entry is a folder
	 */
	public static boolean isFolder(DirEntry entry) {
		var t = entry.getDirEntryType();
		return t == DirEntryType.ZIP_FOLDER || t == DirEntryType.RAR_FOLDER || t == DirEntryType.LHA_FOLDER || t == DirEntryType.LZX_FOLDER
				|| t == DirEntryType.FTP_FOLDER;
	}

	/**
	 * @param entry an archive entry
	 * @return the path of the entry within the archive, using / as separator
	 */
	private static String getPath(DirEntry entry) {
		var path = Optional.ofNullable(entry.getLongName()).orElse(entry.getName()).replace('\\', '/');
		// Leave out any Amiga LHA file comment, which follows a NUL
		int nul = path.indexOf('\0');
		if (nul >= 0) {
			path = path.substring(0, nul);
		}
		while (path.endsWith("/")) {
			path = path.substring(0, path.length() - 1);
		}
		return path;
	}

	private DirEntryType getFolderType() {
		switch (type) {
		case ZIP: return DirEntryType.ZIP_FOLDER;
		case RAR: return DirEntryType.RAR_FOLDER;
		case LZX: return DirEntryType.LZX_FOLDER;
		default: return DirEntryType.LHA_FOLDER;
		}
	}

	/**
	 * Get the entries directly within this folder.
	 * Folders are created both from folder entries and from the paths of files,
	 * since archives are not required to have entries for folders.
	 */
	private List<DirEntry> buildEntries() {
		var folders = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
		var files = new ArrayList<DirEntry>();
		var folderPrefix = folder.isEmpty() ? Utility.EMPTY : folder + '/';
		for (var entry : archive.getChildList()) {
			var path = getPath(entry);
			if (!path.startsWith(folderPrefix) || path.length() == folderPrefix.length()) {
				continue;
			}
			var rel = path.substring(folderPrefix.length());
			int x = rel.indexOf('/');
			if (x >= 0) {
				folders.putIfAbsent(rel.substring(0, x), folderPrefix + rel.substring(0, x));
			} else if (isFolder(entry)) {
				folders.putIfAbsent(rel, path);
			} else {
				files.add(entry);
			}
		}
		var list = new ArrayList<DirEntry>();
		int num = 1;
		for (var f : folders.entrySet()) {
			var folderEntry = new DirEntry(f.getKey(), ++num, getFolderType(), archive);
			folderEntry.setLongName(f.getValue());
			folderEntry.setFlags("DIR");
			list.add(folderEntry);
		}
		files.sort(Comparator.comparing(DirEntry::getName, String.CASE_INSENSITIVE_ORDER));
		list.addAll(files);
		return list;
	}
}
