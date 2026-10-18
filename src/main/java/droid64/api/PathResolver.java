package droid64.api;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import droid64.d64.ADF;
import droid64.d64.AdfFile;
import droid64.d64.Archive;
import droid64.d64.ArchiveListing;
import droid64.d64.CbmException;
import droid64.d64.CbmFile;
import droid64.d64.CpmDirectory;
import droid64.d64.CpmFile;
import droid64.d64.DirEntry;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
import droid64.d64.FAT12;
import droid64.d64.FileType;
import droid64.d64.Utility;
import droid64.gui.Setting;
import droid64.gui.StringOutputStream;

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
 * Resolves a path which may continue into archives and disk images, like
 * <code>/games/amiga4.rar/amiga/d81p.zip/d81p/c1581_partitioned.d81/PART1</code>.<br>
 * The path is followed on the file system as far as it exists. The rest is followed one name at a time
 * through folders in archives, nested archives, disk images, partitions and ADF directories.<br>
 * A path can also start with the data of an image or archive instead of a file, see {@link #resolveData(String, byte[], String)}.
 */
class PathResolver {

	/** Where a disk image comes from, which decides if and how it can be changed. */
	private enum Origin {
		/** A file on the file system, which is saved when changed. */
		FILE_SYSTEM,
		/** Data given to the API, which is changed in memory and returned. */
		DATA,
		/** Within an archive or another disk image, which can't be changed. */
		NESTED
	}

	private final String password;
	/** The name of the file the path starts in, which listings show as their name. */
	private String rootName;
	/** The path followed within that file, which listings show as their path. */
	private final List<String> rootPath = new ArrayList<>();
	/** Messages from the disk image and archive code, which the API does not show. */
	private final StringOutputStream console = new StringOutputStream();

	/**
	 * @param password a RAR password to use for encrypted RAR archives on the path, or null
	 */
	PathResolver(String password) {
		this.password = password;
	}

	/**
	 * Resolve a path.
	 * @param path the path
	 * @return the location
	 * @throws FileNotFoundException when the path does not exist
	 * @throws IOException when a part of the path could not be read, or is not a directory, archive or disk image
	 */
	Location resolve(String path) throws IOException {
		if (path == null || path.isEmpty()) {
			throw new FileNotFoundException("No path.");
		}
		var file = new File(path);
		var rest = new ArrayDeque<String>();
		while (file != null && !file.exists()) {
			if (!file.getName().isEmpty()) {
				rest.push(file.getName());
			}
			file = file.getParentFile();
		}
		if (file == null) {
			throw new FileNotFoundException(path);
		}
		rootName = file.getName().isEmpty() ? file.getPath() : file.getName();
		var location = openFile(file);
		while (!rest.isEmpty()) {
			var segment = rest.pop();
			rootPath.add(segment);
			location = location.getChild(segment);
		}
		return location;
	}

	/**
	 * Resolve a path within the data of an image or archive.
	 * @param name the file name of the data, which decides how it is read, like games.d64 or amiga.rar
	 * @param data the data
	 * @param path the path within the data, with the names separated by /. Empty or null for the data itself.
	 * @return the location
	 * @throws FileNotFoundException when the path does not exist
	 * @throws IOException when a part of the path could not be read, or is not an archive or disk image
	 */
	Location resolveData(String name, byte[] data, String path) throws IOException {
		if (name == null || name.isEmpty()) {
			throw new IllegalArgumentException("No name.");
		}
		rootName = name;
		var location = openData(name, data, null, Origin.DATA);
		if (path != null) {
			for (var segment : path.split("/")) {
				if (!segment.isEmpty()) {
					rootPath.add(segment);
					location = location.getChild(segment);
				}
			}
		}
		return location;
	}

	private Location openFile(File file) throws IOException {
		if (file.isDirectory()) {
			return new DirectoryLocation(file);
		}
		var type = getArchiveType(file.getName());
		if (type != null) {
			return new ArchiveLocation(ArchiveListing.open(null, readArchive(file, type), type, getRarPassword(file, type)), file.length());
		} else if (Setting.isImageFileName(file)) {
			try {
				var image = DiskImage.getDiskImage(file, console);
				image.readBAM();
				image.readDirectory();
				return new ImageLocation(image, Origin.FILE_SYSTEM);
			} catch (CbmException e) {
				throw new IOException("Failed to read disk image " + file + ": " + e.getMessage(), e);
			}
		}
		throw new IOException("Not a directory, archive or disk image: " + file);
	}

	/**
	 * @return the path followed within the file the path starts in
	 */
	private String getRootPath() {
		return String.join("/", rootPath);
	}

	private String getRarPassword(File file, Archive.Type type) {
		if (type != Archive.Type.RAR) {
			return null;
		}
		return Utility.isEmpty(password) ? Utility.getArchivePassword(file) : password;
	}

	private DirEntry readArchive(File file, Archive.Type type) throws IOException {
		var archive = new DirEntry(file.getName(), 1, getDirEntryType(type), null);
		archive.setFile(file);
		try {
			switch (type) {
			case ZIP:
				Utility.getZipFileEntries(archive);
				break;
			case RAR:
				var pw = getRarPassword(file, type);
				if (Utility.isEmpty(pw) && Utility.hasRarPassword(file)) {
					throw new IOException("Password required for " + file);
				}
				Utility.getRarFileEntries(archive, pw);
				break;
			case LZX:
				Utility.getLzxFileEntries(archive, null);
				break;
			default:
				Utility.getLhaFileEntries(archive);
			}
		} catch (CbmException e) {
			throw new IOException("Failed to read archive " + file + ": " + e.getMessage(), e);
		}
		return archive;
	}

	/**
	 * Open a file read from an archive or disk image.
	 * @param name the file name
	 * @param data the file data
	 * @param parent the archive listing the file is in, or null when it is in a disk image or given to the API
	 * @param origin where the data comes from
	 * @return the location
	 * @throws IOException when the file is not an archive or disk image, or could not be read
	 */
	private Location openData(String name, byte[] data, ArchiveListing parent, Origin origin) throws IOException {
		var type = getArchiveType(name);
		try {
			if (type != null) {
				var archive = new DirEntry(name, 1, getDirEntryType(type), parent != null ? parent.getArchive() : null);
				archive.setArchiveData(data);
				switch (type) {
				case ZIP:
					Utility.getZipFileEntries(archive);
					break;
				case RAR:
					Utility.getRarFileEntries(archive, password);
					break;
				case LZX:
					Utility.getLzxFileEntries(archive, data);
					break;
				default:
					Utility.getLhaFileEntries(archive, data);
				}
				return new ArchiveLocation(ArchiveListing.open(parent, archive, type, password), (long) data.length);
			} else if (Setting.isImageFileName(name, data.length)) {
				// A compressed image is uncompressed, up to a limit, and compressed again when it is returned
				var image = DiskImage.getDiskImage(new File(name), data, console);
				image.readBAM();
				image.readDirectory();
				return new ImageLocation(image, origin);
			}
		} catch (CbmException e) {
			throw new IOException("Failed to read " + name + ": " + e.getMessage(), e);
		}
		throw new IOException("Not a directory, archive or disk image: " + name);
	}

	/**
	 * Get the name of a file in a disk image from a PC file name.
	 * An extension which gives the file type (like .prg or .seq) is removed before the name is limited to the CBM characters and length.
	 */
	private static String getCbmName(String name) {
		var base = hasTypeExtension(name) ? name.substring(0, name.length() - 4) : name;
		return Utility.cbmFileName(base, DiskImage.DISK_NAME_LENGTH);
	}

	/**
	 * @return true when the name ends with an extension which gives the file type, like .prg or .seq
	 */
	private static boolean hasTypeExtension(String name) {
		var lower = name.toLowerCase();
		return Stream.of(".prg", ".seq", ".usr", ".rel", ".del").anyMatch(lower::endsWith);
	}

	/**
	 * @return the text without the padding of disk names and IDs in disk images.
	 * Shifted spaces (0xA0), like the one between the disk ID and the DOS type, become plain spaces.
	 */
	private static String unpad(String s) {
		return s != null ? s.replace('\u00a0', ' ').stripTrailing() : null;
	}

	/**
	 * @return the MD5 checksum of the data, as hex digits
	 */
	static String md5(byte[] data) {
		return toHex(getMd5().digest(data));
	}

	/**
	 * @return the MD5 checksum of a file, as hex digits, or null when it could not be read
	 */
	private static String md5(File file) {
		var md = getMd5();
		try (var in = new DigestInputStream(new FileInputStream(file), md)) {
			in.transferTo(OutputStream.nullOutputStream());
			return toHex(md.digest());
		} catch (IOException e) {
			return null;
		}
	}

	private static MessageDigest getMd5() {
		try {
			return MessageDigest.getInstance("MD5");
		} catch (NoSuchAlgorithmException e) {
			// Every Java platform has MD5
			throw new IllegalStateException(e);
		}
	}

	private static String toHex(byte[] bytes) {
		var sb = new StringBuilder(bytes.length * 2);
		for (var b : bytes) {
			sb.append(Character.forDigit((b >> 4) & 0x0f, 16)).append(Character.forDigit(b & 0x0f, 16));
		}
		return sb.toString();
	}

	private static Archive.Type getArchiveType(String name) {
		return Stream.of(Archive.Type.values()).filter(t -> t.match(name)).findFirst().orElse(null);
	}

	/** @param size the size of the file, or {@link Setting#UNKNOWN_SIZE} */
	private static boolean isContainerName(String name, long size) {
		return getArchiveType(name) != null || Setting.isImageFileName(name, size);
	}

	private static DirEntry.DirEntryType getDirEntryType(Archive.Type type) {
		switch (type) {
		case ZIP: return DirEntry.DirEntryType.ZIP;
		case RAR: return DirEntry.DirEntryType.RAR;
		case LZX: return DirEntry.DirEntryType.LZX;
		default: return DirEntry.DirEntryType.LHA;
		}
	}

	/**
	 * Find the first item with a name, preferring an exact match over one which ignores case.
	 */
	private static <T> T findByName(List<T> items, java.util.function.Function<T, String> nameOf, String name) {
		Predicate<T> exact = t -> name.equals(nameOf.apply(t));
		Predicate<T> ignoreCase = t -> name.equalsIgnoreCase(nameOf.apply(t));
		return items.stream().filter(exact).findFirst().orElseGet(() -> items.stream().filter(ignoreCase).findFirst().orElse(null));
	}

	/** The format of the data of a file as it is stored */
	static final String RAW = "raw";

	/** @return true when the format is the data of a file as it is stored: null, empty or raw */
	static boolean isRaw(String format) {
		return format == null || format.isEmpty() || RAW.equalsIgnoreCase(format);
	}

	/** A place a path resolves to, which can be listed. */
	interface Location {
		/**
		 * @return the entries
		 * @throws IOException when the entries could not be read
		 */
		List<ListEntry> getEntries() throws IOException;

		/**
		 * @return the details of this location, with its entries as files
		 * @throws IOException when the entries could not be read
		 */
		Listing getListing() throws IOException;

		/**
		 * @param name the name of an entry
		 * @return the location of the entry
		 * @throws FileNotFoundException when there is no entry with the name
		 * @throws IOException when the entry is not a directory, archive or disk image, or could not be read
		 */
		Location getChild(String name) throws IOException;

		/**
		 * @param name the name of a file entry
		 * @return the contents of the file
		 * @throws FileNotFoundException when there is no entry with the name
		 * @throws IOException when the entry is a directory, folder or partition, or could not be read
		 */
		byte[] getData(String name) throws IOException;

		/**
		 * @param name the name of a file entry
		 * @param format the container to read the file in: null or raw for its data, or the format of the entry, like
		 * cvt for a GEOS file or r00 for a REL file
		 * @return the contents of the file, in the container
		 * @throws FileNotFoundException when there is no entry with the name
		 * @throws IOException when the entry is a directory, folder or partition, doesn't have the format, or could
		 * not be read
		 */
		default byte[] getData(String name, String format) throws IOException {
			if (!isRaw(format)) {
				throw new IOException("Only files in disk images have the format " + format + ".");
			}
			return getData(name);
		}

		/**
		 * Add a file, when no file has its name.
		 * @param name the name of the file
		 * @param data the contents of the file
		 * @throws IOException when files can't be added here, the name is taken, or the file could not be written
		 */
		default void addFile(String name, byte[] data) throws IOException {
			addFile(name, data, false);
		}

		/**
		 * Add a file.
		 * @param name the name of the file
		 * @param data the contents of the file
		 * @param overwrite true to replace a file with the name, false to refuse to add it
		 * @throws java.nio.file.FileAlreadyExistsException when a file has the name and it isn't overwritten
		 * @throws IOException when files can't be added here, or the file could not be written
		 */
		default void addFile(String name, byte[] data, boolean overwrite) throws IOException {
			addFile(name, data, overwrite, null);
		}

		/**
		 * Add a file.
		 * @param name the name of the file
		 * @param data the contents of the file
		 * @param overwrite true to replace a file with the name, false to refuse to add it
		 * @param recordLength the record length of a REL file without one, like a .rel file which isn't a PC64 file,
		 * or null to guess it from the empty records in the data
		 * @throws java.nio.file.FileAlreadyExistsException when a file has the name and it isn't overwritten
		 * @throws IllegalArgumentException when the record length is needed and can't be guessed, or is not 1 to 254
		 * @throws IOException when files can't be added here, or the file could not be written
		 */
		default void addFile(String name, byte[] data, boolean overwrite, Integer recordLength) throws IOException {
			throw new IOException("Files can only be added to disk images.");
		}

		/**
		 * Remove a file.
		 * @param name the name of the file
		 * @throws FileNotFoundException when there is no file with the name
		 * @throws IOException when files can't be removed here, or the image could not be written
		 */
		default void removeFile(String name) throws IOException {
			throw new IOException("Files can only be removed from disk images.");
		}

		/**
		 * Rename a file.
		 * @param name the name of the file
		 * @param newName the new name. An extension which gives the file type (like .seq) changes the type of a file.
		 * @throws FileNotFoundException when there is no file with the name
		 * @throws java.nio.file.FileAlreadyExistsException when another file has the new name
		 * @throws IOException when files can't be renamed here, or the image could not be written
		 */
		default void renameFile(String name, String newName) throws IOException {
			throw new IOException("Files can only be renamed in disk images.");
		}

		/**
		 * @return the data of the disk image, compressed when it was given compressed
		 * @throws IOException when this is not a disk image
		 */
		default byte[] getImageData() throws IOException {
			throw new IOException("Not a disk image.");
		}

		/**
		 * @param recursive true to list the containers in it too, all the way down
		 * @return the details of this location, with its entries, and in a recursive listing the entries of each
		 * container in it
		 * @throws IOException when the entries could not be read
		 */
		default Listing getListing(boolean recursive) throws IOException {
			var listing = getListing();
			if (recursive) {
				addContents(listing.getFiles(), 1);
			}
			return listing;
		}

		/**
		 * List the containers among the entries, and the containers in them. A container which can't be listed gets
		 * the error, and the others are still listed.
		 * @param depth how deep the entries are, from 1
		 */
		default void addContents(List<ListEntry> entries, int depth) {
			for (var entry : entries) {
				if (entry.isContainer() && depth > MAX_DEPTH) {
					entry.setError("Not listed, as it is more than " + MAX_DEPTH + " containers deep.");
				} else if (entry.isContainer()) {
					addContents(entry, depth);
				}
			}
		}

		/** List a container entry, and the containers in it, or set why it couldn't be listed. */
		private void addContents(ListEntry entry, int depth) {
			// Opening a partition or directory of a disk image moves the image into it, so it is moved back
			var open = getOpenPartition();
			try {
				var child = getChild(entry.getName());
				var listing = child.getListing();
				child.addContents(listing.getFiles(), depth + 1);
				// A directory or partition of a disk image is the same image moved into it, and a directory like a
				// folder of an archive, also when the images are of different types
				entry.setContents(child == this ? DIRECTORY : listing.getType(), listing.getFiles());
			} catch (IOException | RuntimeException e) {
				entry.setError(e.getMessage() != null ? e.getMessage() : e.toString());
			} finally {
				setOpenPartition(open);
			}
		}

		/** @return the partition or directory which a disk image shows, or null */
		default CbmFile getOpenPartition() {
			return null;
		}

		/** @param partition the partition or directory for a disk image to show again, or null for its root */
		default void setOpenPartition(CbmFile partition) {
			// Only disk images have partitions
		}
	}

	/** The deepest a recursive listing goes, against archives in archives without end */
	static final int MAX_DEPTH = 32;
	/** The type of a folder, and the content type of a directory or partition */
	static final String DIRECTORY = "DIR";

	private class DirectoryLocation implements Location {
		private final File dir;

		DirectoryLocation(File dir) {
			this.dir = dir;
		}

		@Override
		public List<ListEntry> getEntries() throws IOException {
			var files = dir.listFiles();
			if (files == null) {
				throw new IOException("Failed to read directory " + dir);
			}
			var list = new ArrayList<ListEntry>();
			for (var f : Utility.sortFiles(files)) {
				if (!f.getName().startsWith(".")) {
					list.add(f.isDirectory()
							? new ListEntry(f.getName(), DIRECTORY, null, null, null, true, null)
							: new ListEntry(f.getName(), "FILE", f.length(), null, null, isContainerName(f.getName(), f.length()), md5(f)));
				}
			}
			return list;
		}

		@Override
		public Listing getListing() throws IOException {
			return new Listing(rootName, getRootPath(), dir.getName().isEmpty() ? dir.getPath() : dir.getName(), DIRECTORY, null, null, Listing.Capabilities.READONLY, getEntries());
		}

		@Override
		public Location getChild(String name) throws IOException {
			var file = new File(dir, name);
			if (!file.exists()) {
				throw new FileNotFoundException(file.getPath());
			}
			return openFile(file);
		}

		@Override
		public byte[] getData(String name) throws IOException {
			var file = new File(dir, name);
			if (!file.exists()) {
				throw new FileNotFoundException(file.getPath());
			} else if (!file.isFile()) {
				throw new IOException("Not a file: " + file);
			}
			return Files.readAllBytes(file.toPath());
		}
	}

	private class ArchiveLocation implements Location {
		private final ArchiveListing listing;
		/** The size of the archive, or null for a folder in it. */
		private final Long size;

		ArchiveLocation(ArchiveListing listing, Long size) {
			this.listing = listing;
			this.size = size;
		}

		@Override
		public Listing getListing() {
			// A folder in an archive has no size of its own
			return new Listing(rootName, getRootPath(), listing.getName(), size != null ? listing.getType().name() : DIRECTORY, size, null, Listing.Capabilities.READONLY, getEntries());
		}

		@Override
		public List<ListEntry> getEntries() {
			var list = new ArrayList<ListEntry>();
			for (var e : listing.getEntries()) {
				if (ArchiveListing.isFolder(e)) {
					list.add(new ListEntry(e.getName(), DIRECTORY, null, null, null, true, null));
				} else {
					String md5sum;
					try {
						md5sum = md5(listing.getData(e));
					} catch (CbmException | RuntimeException ex) {
						// Like an encrypted entry without the password. The other entries can still be listed.
						md5sum = null;
					}
					list.add(new ListEntry(e.getName(), "FILE", e.getLength(), null, null, isContainerName(e.getName(), e.getLength()), md5sum));
				}
			}
			return list;
		}

		@Override
		public byte[] getData(String name) throws IOException {
			var entry = findEntry(name);
			if (ArchiveListing.isFolder(entry)) {
				throw new IOException("Not a file: " + listing.getTitle() + '/' + entry.getName());
			}
			try {
				return listing.getData(entry);
			} catch (CbmException e) {
				throw new IOException("Failed to read " + entry.getName() + ": " + e.getMessage(), e);
			}
		}

		private DirEntry findEntry(String name) throws FileNotFoundException {
			var entry = findByName(listing.getEntries(), DirEntry::getName, name);
			if (entry == null) {
				throw new FileNotFoundException(listing.getTitle() + '/' + name);
			}
			return entry;
		}

		@Override
		public Location getChild(String name) throws IOException {
			var entry = findEntry(name);
			if (ArchiveListing.isFolder(entry)) {
				return new ArchiveLocation(listing.openFolder(entry), null);
			}
			try {
				return openData(entry.getName(), listing.getData(entry), listing, Origin.NESTED);
			} catch (CbmException e) {
				throw new IOException("Failed to read " + entry.getName() + ": " + e.getMessage(), e);
			}
		}
	}

	private static final String REMOVING_FILES = "Removing files from";

	private class ImageLocation implements Location {
		private final DiskImage image;
		private final Origin origin;

		ImageLocation(DiskImage image, Origin origin) {
			this.image = image;
			this.origin = origin;
		}

		@Override
		public Listing getListing() {
			// A partition has a header of its own, with a disk name and ID, which the image reads when entering it
			var parent = image.getParent();
			long size = parent != null && parent.getFileType() == FileType.CBM
					? (long) parent.getSizeInBlocks() * DiskImage.BLOCK_SIZE : image.getImageData().length;
			var bam = image.getBam();
			return new Listing(rootName, getRootPath(), unpad(bam.getDiskName()), image.getImageFormat().name(), size, unpad(bam.getDiskId()), getCapabilities(), getEntries());
		}

		@Override
		public byte[] getImageData() throws IOException {
			if (!image.isCompressed()) {
				return image.getImageData();
			}
			var out = new ByteArrayOutputStream();
			try (var gz = new GZIPOutputStream(out)) {
				gz.write(image.getImageData());
			}
			return out.toByteArray();
		}

		/**
		 * Save a changed image to its file. Images given as data are only changed in memory.
		 */
		private void save() throws IOException {
			if (origin == Origin.FILE_SYSTEM && !image.save()) {
				throw new IOException("Failed to write " + image.getFile());
			}
		}

		/**
		 * @return what can be changed in this image, as checked by the methods which change it
		 */
		private Listing.Capabilities getCapabilities() {
			if (origin == Origin.NESTED || !image.isFileWritable()) {
				// Like ADF disks with a directory cache
				return Listing.Capabilities.READONLY;
			}
			return Listing.Capabilities.of(image.getImageFormat());
		}

		/**
		 * Check that the image can be changed.
		 * @param action what is done, like "Adding files to"
		 */
		private void checkWritable(String action) throws IOException {
			if (origin == Origin.NESTED) {
				throw new IOException(action + " disk images within archives or other disk images is not supported.");
			}
			var format = image.getImageFormat();
			if (image instanceof ADF && !image.isFileWritable()) {
				throw new IllegalArgumentException(action + " this ADF image is not supported: " + ((ADF) image).getNotWritableReason());
			} else if (!image.isFileWritable()) {
				throw new IllegalArgumentException(action + " " + format.id + " images is not supported.");
			}
		}

		@Override
		public void removeFile(String name) throws IOException {
			checkWritable(REMOVING_FILES);
			checkDeletable(REMOVING_FILES, null);
			var files = getFiles();
			var file = files.get(findIndex(files, name));
			checkDeletable(REMOVING_FILES, file);
			deleteFile(file, "remove");
			save();
		}

		/**
		 * Check that files can be deleted, like when they are removed or overwritten.
		 * @param action what is done, like "Removing files from"
		 * @param file the file, or null to only check the image
		 */
		private void checkDeletable(String action, CbmFile file) {
			if (image.getImageFormat() == DiskImageType.T64) {
				// Deleting leaves a gap in the tape directory, which the T64 code does not handle when reading it again
				throw new IllegalArgumentException(action + " T64 images is not supported.");
			} else if (file != null && (file.getFileType() == FileType.CBM || file.getFileType() == FileType.DIR)) {
				throw new IllegalArgumentException("Only files can be removed or overwritten, not partitions or directories: " + file.getName());
			}
		}

		/**
		 * Delete a file, and check that it is gone, as deleting may fail without an error. The image is not saved.
		 * @param what what is done, for the message, like remove
		 */
		private void deleteFile(CbmFile file, String what) throws IOException {
			try {
				image.deleteFile(file);
			} catch (CbmException e) {
				throw new IOException("Failed to " + what + " " + file.getName() + ": " + e.getMessage(), e);
			}
			image.readDirectory();
			if (getFiles().stream().anyMatch(f -> f != null && isSameFile(f, file))) {
				throw new IOException("Failed to " + what + " " + file.getName() + ". Removing files may not be supported for " + image.getImageFormat().id + " images.");
			}
		}

		/**
		 * @return true when an entry read from the directory again is the file: on a CP/M disk one of its directory
		 * entries, and otherwise its name and first block
		 */
		private boolean isSameFile(CbmFile f, CbmFile file) {
			if (f instanceof CpmFile && file instanceof CpmFile) {
				return !java.util.Collections.disjoint(((CpmFile) f).getDirEntryPositions(), ((CpmFile) file).getDirEntryPositions());
			}
			if (f instanceof AdfFile && file instanceof AdfFile) {
				return f.getDirSector() == file.getDirSector();
			}
			return f.getName().equals(file.getName()) && f.getTrack() == file.getTrack() && f.getSector() == file.getSector();
		}

		@Override
		public void addFile(String name, byte[] data, boolean overwrite, Integer recordLength) throws IOException {
			checkWritable("Adding files to");
			// Amiga names keep their case and extension
			var cbmName = hasLongNames() ? toLongName(name) : getCbmName(name);
			if (cbmName.isEmpty()) {
				throw new IllegalArgumentException("No valid characters in the name: " + name);
			}
			var cbmFile = new CbmFile();
			cbmFile.setName(cbmName);
			cbmFile.setNameAsBytes(Utility.getPetsciiName(cbmName));
			cbmFile.setFileType(CbmFile.getFileTypeFromFileExtension(name));
			int relLength = hasLongNames() ? 0 : getRecordLength(cbmFile, data, recordLength);
			// The name the file gets, like the one in a CVT or PC64 file, or a CP/M name. Names differ when their case
			// does, as in CBM DOS.
			var savedName = image.getNameInImage(cbmFile, false, data);
			var existing = hasLongNames() ? image.findFile(savedName)
					: getFiles().stream().filter(f -> f != null && savedName.equals(f.getName())).findFirst().orElse(null);
			if (existing != null) {
				if (!overwrite) {
					throw new FileAlreadyExistsException(savedName);
				}
				checkDeletable("Overwriting files in", existing);
			}
			// The image is only saved when the file was added, so a full disk leaves the image file unchanged. The file
			// which is overwritten is deleted after the new one is saved, like @: of CBM DOS.
			boolean saved = relLength > 0 ? image.saveImportedRelFile(cbmFile, data, relLength) : image.saveFile(cbmFile, false, data);
			if (!saved) {
				throw new IOException("Failed to add " + savedName + ". The disk may be full.");
			}
			if (existing != null) {
				deleteFile(existing, "overwrite");
			}
			save();
		}

		/**
		 * @param recordLength the record length which was given, or null
		 * @return the record length of a REL file which has none of its own, given or guessed, or 0 for other files,
		 * which have none or have it in their PC64 header
		 */
		private int getRecordLength(CbmFile cbmFile, byte[] data, Integer recordLength) {
			if (!DiskImage.needsRecordLength(cbmFile, data)) {
				return 0;
			} else if (recordLength == null) {
				int guess = DiskImage.guessRecordLength(data);
				if (guess == 0) {
					throw new IllegalArgumentException("The record length of the REL file " + cbmFile.getName()
							+ " is needed, as it has no empty records to guess it from.");
				}
				return guess;
			} else if (recordLength < 1 || recordLength > DiskImage.MAX_RECORD_LENGTH) {
				throw new IllegalArgumentException("The record length must be 1 to " + DiskImage.MAX_RECORD_LENGTH + ": " + recordLength);
			}
			return recordLength;
		}

		@Override
		public void renameFile(String name, String newName) throws IOException {
			checkWritable("Renaming files in");
			var cbmName = getNewName(newName);
			if (cbmName.isEmpty()) {
				throw new IllegalArgumentException("No valid characters in the name: " + newName);
			}
			var files = getFiles();
			int index = findIndex(files, name);
			var file = files.get(index);
			if (isNameTaken(files, file, cbmName)) {
				throw new FileAlreadyExistsException(cbmName);
			}
			var type = getNewType(file, newName);
			image.renameFile(index, cbmName, type);
			// Check that the entry was written before the image is saved
			image.readDirectory();
			var renamed = image instanceof FAT12 ? image.findFile(cbmName) : findRenamed(file, index);
			if (renamed == null || !cbmName.equals(renamed.getName()) || renamed.getFileType() != type) {
				throw new IOException("Failed to rename " + file.getName() + ". Renaming files may not be supported for " + image.getImageFormat().id + " images.");
			}
			save();
		}

		/** @return true for Amiga and MS-DOS disks, whose names keep their case and have no file type */
		private boolean hasLongNames() {
			return image.getImageFormat().hasLongNames();
		}

		/** @return the name as a file of an Amiga or MS-DOS disk can have it */
		private String toLongName(String name) {
			return image instanceof ADF ? ((ADF) image).toAmigaName(name) : FAT12.toFatName(name);
		}

		/** @return the name a file is renamed to: a CP/M name, an Amiga name with its case, or a Commodore name */
		private String getNewName(String newName) {
			if (image.isCpmImage()) {
				return CpmDirectory.getCpmName(newName);
			}
			return hasLongNames() ? toLongName(newName) : getCbmName(newName);
		}

		/** @return true when another file has the name, which on the Amiga is the name in any case */
		private boolean isNameTaken(List<CbmFile> files, CbmFile file, String newName) {
			if (hasLongNames()) {
				var taken = image.findFile(newName);
				return taken != null && taken != file;
			}
			return files.stream().anyMatch(f -> f != null && f != file && newName.equals(f.getName()));
		}

		/**
		 * @return the type of a renamed file. A type extension changes the type of a file, but partitions stay
		 * partitions, and CP/M and Amiga files have no file type, so an extension like .seq is a part of the name.
		 * @throws IllegalArgumentException when the type can't be changed
		 */
		private FileType getNewType(CbmFile file, String newName) {
			var type = file.getFileType();
			if (type != FileType.CBM && !image.isCpmImage() && !hasLongNames() && hasTypeExtension(newName)) {
				type = CbmFile.getFileTypeFromFileExtension(newName);
			}
			if (type != file.getFileType() && image.getImageFormat() == DiskImageType.T64) {
				// The tape directory code only writes the name
				throw new IllegalArgumentException("Changing the type of files in T64 images is not supported: " + file.getName());
			}
			if (type != file.getFileType() && (type == FileType.REL || file.getFileType() == FileType.REL)) {
				// Relative files have side sectors, which other types don't
				throw new IllegalArgumentException("Changing the type to or from REL is not supported: " + file.getName());
			}
			return type;
		}

		/** @return the renamed file, read again. ADF directories are sorted by name, so it is found by its header block. */
		private CbmFile findRenamed(CbmFile file, int index) {
			if (image instanceof ADF) {
				return getFiles().stream().filter(f -> f != null && f.getDirSector() == file.getDirSector()).findFirst().orElse(null);
			}
			return getFiles().get(index);
		}

		private List<CbmFile> getFiles() {
			var files = new ArrayList<CbmFile>();
			for (var i = 0; i < image.getFilesUsedCount(); i++) {
				files.add(image.getCbmFile(i));
			}
			return files;
		}

		@Override
		public List<ListEntry> getEntries() {
			var list = new ArrayList<ListEntry>();
			var files = getFiles();
			for (var i = 0; i < files.size(); i++) {
				if (files.get(i) != null) {
					list.add(toListEntry(files.get(i), i));
				}
			}
			return list;
		}

		/**
		 * @param f the file
		 * @param index its index in the image, to read its data
		 * @return the entry of the listing. Files in ADF images have no blocks or load address.
		 */
		private ListEntry toListEntry(CbmFile f, int index) {
			var type = f.getFileType() != null ? f.getFileType().name() : "???";
			var size = f.getSizeInBytes() > 0 ? Long.valueOf(f.getSizeInBytes()) : null;
			boolean isDir = f.getFileType() == FileType.CBM || (f instanceof AdfFile && f.getFileType() == FileType.DIR);
			var data = isDir ? Optional.<byte[]>empty() : getFileData(index);
			var md5sum = data.map(PathResolver::md5).orElse(null);
			// The data was read for the checksum, so its size is known
			long sizeInBytes = data.map(d -> (long) d.length).orElse(Setting.UNKNOWN_SIZE);
			boolean isFolder = f.getFileType() == FileType.CBM ? image.isPartition(f) : isDir || isContainerName(f.getName(), sizeInBytes);
			if (f instanceof AdfFile) {
				// A partition of a hard disk can be read as an image of its own, with the format adf
				return new ListEntry(f.getName(), type, size, null, null, isFolder, md5sum).setExport(image.getExportFormat(f), null);
			}
			var recordLength = f.getFileType() == FileType.REL && f.getRecordLength() > 0 && !image.isCpmImage() ? Integer.valueOf(f.getRecordLength()) : null;
			return new ListEntry(f.getName(), type, size, f.getSizeInBlocks(), getLoadAddress(f, data.orElse(null)), isFolder, md5sum)
					.setExport(image.getExportFormat(f), recordLength);
		}

		/**
		 * @return the data of a file, or empty when it could not be read. An empty file has an empty array.
		 */
		private Optional<byte[]> getFileData(int index) {
			try {
				return Optional.ofNullable(image.getFileData(index));
			} catch (CbmException | RuntimeException e) {
				return Optional.empty();
			}
		}

		/**
		 * Get the load address of a file. T64 images have it in the directory. In disk images it is the first two bytes
		 * of a program file, which the drive reads when loading with ,8,1.
		 * @return the load address, or null when the file has none
		 */
		private Integer getLoadAddress(CbmFile file, byte[] data) {
			var format = image.getImageFormat();
			if (format == DiskImageType.T64) {
				return file.getLoadAddr();
			} else if (image.isCpmImage() || file.getFileType() != FileType.PRG) {
				return null;
			} else if (format != DiskImageType.LNX && file.getTrack() != 0) {
				// Read from the first block, so a broken chain of blocks later in the file doesn't hide it
				try {
					var block = image.getBlock(file.getTrack(), file.getSector());
					boolean lastBlock = block[0] == 0;
					if (!lastBlock || (block[1] & 0xff) >= 3) {
						return (block[2] & 0xff) | ((block[3] & 0xff) << 8);
					}
				} catch (CbmException e) {
					// A first block outside the image
				}
				return null;
			} else if (data == null || data.length < 2) {
				return null;
			}
			return (data[0] & 0xff) | ((data[1] & 0xff) << 8);
		}

		/**
		 * @return the index of the file with the name
		 */
		private int findIndex(List<CbmFile> files, String name) throws FileNotFoundException {
			var file = findByName(files, f -> f != null ? f.getName() : null, name);
			if (file == null) {
				throw new FileNotFoundException(name);
			}
			// Compare by identity, as file equality compares names
			int index = 0;
			while (files.get(index) != file) {
				index++;
			}
			return index;
		}

		@Override
		public byte[] getData(String name) throws IOException {
			var files = getFiles();
			int index = findIndex(files, name);
			var file = files.get(index);
			if (file.getFileType() == FileType.CBM || (file instanceof AdfFile && file.getFileType() == FileType.DIR)) {
				throw new IOException("Not a file: " + file.getName());
			}
			try {
				return image.getFileData(index);
			} catch (CbmException e) {
				throw new IOException("Failed to read " + name + ": " + e.getMessage(), e);
			}
		}

		@Override
		public byte[] getData(String name, String format) throws IOException {
			if (isRaw(format)) {
				return getData(name);
			}
			var files = getFiles();
			int index = findIndex(files, name);
			var exportFormat = image.getExportFormat(files.get(index));
			if (!format.equalsIgnoreCase(exportFormat)) {
				throw new IOException(name + " doesn't have the format " + format + ". It has "
						+ (exportFormat != null ? exportFormat + " and " : "") + RAW + ".");
			}
			try {
				return image.getExportFile(index).data;
			} catch (CbmException e) {
				throw new IOException("Failed to read " + name + ": " + e.getMessage(), e);
			}
		}

		@Override
		public CbmFile getOpenPartition() {
			return image.getCurrentPartition();
		}

		@Override
		public void setOpenPartition(CbmFile partition) {
			image.setCurrentPartition(partition);
		}

		@Override
		public Location getChild(String name) throws IOException {
			var files = getFiles();
			int index = findIndex(files, name);
			var file = files.get(index);
			try {
				if (file.getFileType() == FileType.CBM) {
					if (!image.isPartition(file)) {
						// Reading it would leave the image where it is, and listing it would list the same directory again
						throw new IOException("Not a partition: " + file.getName());
					}
					// The image is only used for this path, so it can move into the partition
					image.readPartition(file.getTrack(), file.getSector(), file.getSizeInBlocks());
					return this;
				} else if (file instanceof AdfFile && file.getFileType() == FileType.DIR) {
					image.setCurrentPartition(file);
					return this;
				}
				return openData(file.getName(), image.getFileData(index), null, Origin.NESTED);
			} catch (CbmException e) {
				throw new IOException("Failed to read " + name + ": " + e.getMessage(), e);
			}
		}
	}
}
