package droid64.api;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;

import droid64.d64.ADF;
import droid64.d64.CbmException;
import droid64.d64.CbmFile;
import droid64.d64.DiskImage;
import droid64.d64.DiskImageType;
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
 * API for using droiD64 without the GUI.<br>
 * Paths may continue into archives and disk images, and through folders, partitions and nested archives within them, like
 * <code>/games/amiga4.rar/amiga/d81p.zip/d81p/c1581_partitioned.d81/PART1</code>.
 * A path which does not exist gives a {@link java.io.FileNotFoundException}.<br>
 * Disk images and archives within archives or other disk images can be read, but not changed.
 * Only disk images which are files on the file system can be changed.
 * GZIP compressed disk images (like .d64.gz) are supported everywhere, and stay compressed when changed.<br>
 * Each method has a variant which works on the data of an image or archive instead of a file, as used by a server.
 * Those take the file name of the data, which decides how it is read, and a path within the data.
 * The variants which change an image return the changed image, and only change the given image itself, or a partition in it.
 */
public final class Droid64Api {

	private Droid64Api() {
	}

	/**
	 * List the contents of a directory, archive, disk image, or a folder or partition within them.
	 * @param path the path
	 * @return a JSON object with the details of what is listed and its entries as files, like
	 * <code>{"name":"games.d81","path":"","label":"GAMES","type":"D81","size":819200,"diskid":"01","files":[{"name":"PART1","type":"CBM","blocks":160,"loadaddress":"","container":true,"md5sum":""},
	 * {"name":"HAZE","type":"PRG","blocks":24,"loadaddress":"0801","container":false,"md5sum":"e4d758fd31c68794bacd996f233b6d59"}]}</code>.<br>
	 * The name is the name of the file the path starts in, like games.d81 for <code>/disks/games.d81/PART1</code>,
	 * or the name given with the data. The path is the path followed within that file, like PART1, without empty names.
	 * The label is the disk name of a disk image or partition, otherwise the name of the archive, folder or directory.
	 * The type is the type of disk image, as named by {@link DiskImageType} (like D64, D81 or D64_CPM_C128), the type of archive
	 * (ZIP, RAR or LHA), or DIR for a folder or directory.
	 * The size is the size in bytes of the disk image (uncompressed), partition or archive, and is left out for folders and directories.
	 * The disk ID is the ID and DOS type from the header of a Commodore disk image or partition, like 01 2A,
	 * and the file system type from the boot block of an ADF image, DOS0 (OFS) to DOS7. It is empty for archives and directories.
	 * The capabilities tell what can be changed, like <code>{"support":"full","add":true,"rename":true,"remove":true}</code>.
	 * Support is full for disk images, partial for T64 images, which can't have files removed, and readonly for archives, directories,
	 * images within archives or other images, and LNX, ADF and CP/M images.<br>
	 * Each file has a name and a type, the size in bytes and blocks when known, the load address in hex,
	 * container set when the entry can be listed itself,
	 * and the MD5 checksum of its contents, which is empty for folders, directories and partitions.<br>
	 * The load address is the first two bytes of a program (PRG) file in a Commodore disk image, and is in the directory of T64 images.
	 * It is empty for other files, and for files in directories, archives and ADF or CP/M images.
	 * @throws IOException when the path does not exist or could not be read
	 */
	public static String list(String path) throws IOException {
		return list(path, null);
	}

	/**
	 * List the contents of a path, using a password for encrypted RAR archives on the path.
	 * @param path the path
	 * @param password the RAR password, or null
	 * @return the listing as a JSON object
	 * @throws IOException when the path does not exist or could not be read
	 * @see #list(String)
	 */
	public static String list(String path, String password) throws IOException {
		return getListing(path, password).toJson();
	}

	/**
	 * List the contents of a path as an object.
	 * @param path the path
	 * @param password the RAR password, or null
	 * @return the listing
	 * @throws IOException when the path does not exist or could not be read
	 * @see #list(String)
	 */
	public static Listing getListing(String path, String password) throws IOException {
		return new PathResolver(password).resolve(path).getListing();
	}

	/**
	 * List the contents of a path, and with recursive also the contents of each container in it, all the way down:
	 * folders, directories, partitions, and archives and disk images within others. Each container entry then has
	 * its entries, and the type of what it is, like D64 or ZIP. A container which can't be listed, like an encrypted
	 * archive without the password, has an error instead.
	 * @param path the path, as for {@link #list(String)}
	 * @param password the RAR password, or null
	 * @param recursive true to list the containers in it too
	 * @return the listing
	 * @throws IOException when the path does not exist or could not be read
	 */
	public static Listing getListing(String path, String password, boolean recursive) throws IOException {
		return new PathResolver(password).resolve(path).getListing(recursive);
	}

	/**
	 * @return the listing as a JSON object, see {@link #getListing(String, String, boolean)}
	 * @throws IOException when the path does not exist or could not be read
	 */
	public static String list(String path, String password, boolean recursive) throws IOException {
		return getListing(path, password, recursive).toJson();
	}

	/**
	 * Compare two paths, like two disk images, with everything in them.
	 * @param path1 the first path, as for {@link #list(String)}
	 * @param path2 the second path
	 * @param password the RAR password for both, or null
	 * @return the comparison as a JSON object, see {@link Comparison#toJson()}
	 * @throws IOException when a path does not exist or could not be read
	 */
	public static String compare(String path1, String path2, String password) throws IOException {
		return new Comparison(getListing(path1, password, true), getListing(path2, password, true)).toJson();
	}

	/**
	 * Compare two entries, like two disk images in folders, two files in disk images, or a file in an image with a
	 * file in an archive. Two containers, like images, archives, folders and partitions, are compared with everything
	 * in them, see {@link #compare(String, String, String)}. Other entries are compared with each other, by their
	 * types, sizes and checksums, also when their names differ.
	 * @param parent1 the path of the first entry's folder, image or archive
	 * @param name1 the name of the first entry
	 * @param parent2 the path of the second entry's folder, image or archive
	 * @param name2 the name of the second entry
	 * @param password the RAR password for both, or null
	 * @return the comparison
	 * @throws IOException when an entry does not exist or could not be read
	 */
	public static Comparison compareEntries(String parent1, String name1, String parent2, String name2, String password) throws IOException {
		var leftParent = getListing(parent1, password, false);
		var rightParent = getListing(parent2, password, false);
		var left = findEntry(leftParent, name1);
		var right = findEntry(rightParent, name2);
		if (left.isContainer() && right.isContainer()) {
			return new Comparison(getListing(parent1 + '/' + name1, password, true), getListing(parent2 + '/' + name2, password, true));
		}
		return Comparison.ofEntries(leftParent, left, rightParent, right);
	}

	private static ListEntry findEntry(Listing listing, String name) throws IOException {
		return listing.getFiles().stream().filter(e -> name.equals(e.getName())).findFirst()
				.orElseThrow(() -> new java.io.FileNotFoundException(name + " is not in " + listing.getName()));
	}

	/**
	 * List the contents of a path as objects.
	 * @param path the path
	 * @param password the RAR password, or null
	 * @return the entries
	 * @throws IOException when the path does not exist or could not be read
	 * @see #list(String)
	 */
	public static List<ListEntry> listEntries(String path, String password) throws IOException {
		return new PathResolver(password).resolve(path).getEntries();
	}

	/**
	 * Get the contents of a file in a directory, archive, disk image, or a folder or partition within them.
	 * @param path the path, as for {@link #list(String)}
	 * @param name the name of the file, as listed for the path
	 * @return the contents of the file, Base64 encoded
	 * @throws IOException when the path or file does not exist, the entry is not a file, or it could not be read
	 */
	public static String get(String path, String name) throws IOException {
		return get(path, name, null);
	}

	/**
	 * Get the contents of a file, using a password for encrypted RAR archives on the path.
	 * @param path the path
	 * @param name the name of the file
	 * @param password the RAR password, or null
	 * @return the contents of the file, Base64 encoded
	 * @throws IOException when the path or file does not exist, the entry is not a file, or it could not be read
	 * @see #get(String, String)
	 */
	public static String get(String path, String name, String password) throws IOException {
		return Base64.getEncoder().encodeToString(getBytes(path, name, password));
	}

	/**
	 * Get the contents of a file as bytes.
	 * @param path the path
	 * @param name the name of the file
	 * @param password the RAR password, or null
	 * @return the contents of the file
	 * @throws IOException when the path or file does not exist, the entry is not a file, or it could not be read
	 * @see #get(String, String)
	 */
	public static byte[] getBytes(String path, String name, String password) throws IOException {
		return getBytes(path, name, password, null);
	}

	/**
	 * Get the contents of a file as bytes, in a container which keeps what a file in a disk image has besides its
	 * data, as listed in its <code>format</code>.
	 * @param path the path
	 * @param name the name of the file
	 * @param password the RAR password, or null
	 * @param format null or <code>raw</code> for the data as stored, <code>cvt</code> for a GEOS file as a CVT file with
	 * its info block and VLIR records, or <code>r00</code> for a REL file as a PC64 file with its record length
	 * @return the contents of the file
	 * @throws IOException when the path or file does not exist, the entry is not a file, doesn't have the format, or
	 * it could not be read
	 * @see #get(String, String)
	 */
	public static byte[] getBytes(String path, String name, String password, String format) throws IOException {
		return new PathResolver(password).resolve(path).getData(name, format);
	}

	/**
	 * Add a file to a disk image on the file system, or a partition within it.
	 * @param imagePath the path of the disk image, optionally followed by a partition, like <code>/disks/games.d81/PART1</code>
	 * @param entryName the name of the file. An extension which gives the file type (.prg, .seq, .usr, .rel or .del) sets the type and is removed.
	 * Other names get type PRG. The name is upper cased, and limited to the characters and length allowed in disk images.
	 * @param base64Data the contents of the file, Base64 encoded
	 * @throws IllegalArgumentException when files can't be added to images of the type, or the name or data is not valid
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists
	 * @throws IOException when the path does not exist, is not a disk image on the file system, the disk is full, or the image could not be written
	 * @see #addBytes(String, String, byte[])
	 */
	public static void add(String imagePath, String entryName, String base64Data) throws IOException {
		addBytes(imagePath, entryName, Base64.getDecoder().decode(base64Data));
	}

	/**
	 * @param value a record length in decimal, like 64, or null or empty for none
	 * @return the record length, or null when none was given
	 * @throws IllegalArgumentException when it is not a number from 1 to 254
	 */
	public static Integer parseRecordLength(String value) {
		if (Utility.isBlank(value)) {
			return null;
		}
		try {
			int length = Integer.parseInt(value.trim());
			if (length >= 1 && length <= DiskImage.MAX_RECORD_LENGTH) {
				return length;
			}
		} catch (NumberFormatException e) {	//NOSONAR
			// Not a number, which is refused below
		}
		throw new IllegalArgumentException("The record length must be a number from 1 to " + DiskImage.MAX_RECORD_LENGTH + ": " + value);
	}

	/**
	 * Add a file to a disk image on the file system, or a partition within it.
	 * @param imagePath the path of the disk image, see {@link #add(String, String, String)}
	 * @param entryName the name of the file, see {@link #add(String, String, String)}
	 * @param data the contents of the file
	 * @throws IllegalArgumentException when files can't be added to images of the type, or the name is not valid
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists
	 * @throws IOException when the path does not exist, is not a disk image on the file system, the disk is full, or the image could not be written
	 */
	public static void addBytes(String imagePath, String entryName, byte[] data) throws IOException {
		addBytes(imagePath, entryName, data, (Integer) null);
	}

	/**
	 * Add a program file to a disk image on the file system, with a load address which is not in the data.
	 * @param imagePath the path of the disk image, see {@link #add(String, String, String)}
	 * @param entryName the name of the file, see {@link #add(String, String, String)}
	 * @param data the contents of the file
	 * @param loadAddress the load address, which is put before the data as its first two bytes, or null when the data starts with it
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid,
	 * or a load address is given for a file which isn't a program (PRG)
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists
	 * @throws IOException when the path does not exist, is not a disk image on the file system, the disk is full, or the image could not be written
	 * @see #parseLoadAddress(String)
	 */
	public static void addBytes(String imagePath, String entryName, byte[] data, Integer loadAddress) throws IOException {
		addBytes(imagePath, entryName, data, loadAddress, false);
	}

	/**
	 * Add a file to a disk image on the file system, replacing a file with its name when asked to.
	 * @param imagePath the path of the disk image, see {@link #add(String, String, String)}
	 * @param entryName the name of the file, see {@link #add(String, String, String)}
	 * @param data the contents of the file
	 * @param loadAddress the load address, see {@link #addBytes(String, String, byte[], Integer)}, or null
	 * @param overwrite true to replace a file with the same name, which is deleted after the new file is saved. Names
	 * which differ in case are different names, as in CBM DOS.
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid, or
	 * the file with the name is a partition or directory, or in a T64 image, which can't be overwritten
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists, and isn't overwritten
	 * @throws IOException when the path does not exist, is not a disk image on the file system, the disk is full, or the image could not be written
	 */
	public static void addBytes(String imagePath, String entryName, byte[] data, Integer loadAddress, boolean overwrite) throws IOException {
		addBytes(imagePath, entryName, data, new AddOptions().loadAddress(loadAddress).overwrite(overwrite));
	}

	/**
	 * How a file is added: its load address, whether it replaces a file with its name, and the record length of a REL
	 * file which has none of its own.
	 */
	public static final class AddOptions {
		private Integer loadAddress;
		private boolean overwrite;
		private Integer recordLength;

		/**
		 * @param loadAddress the load address, see {@link Droid64Api#addBytes(String, String, byte[], Integer)}, or null
		 * @return these options
		 */
		public AddOptions loadAddress(Integer loadAddress) {
			this.loadAddress = loadAddress;
			return this;
		}

		/**
		 * @param overwrite true to replace a file with the same name, see {@link Droid64Api#addBytes(String, String, byte[], Integer, boolean)}
		 * @return these options
		 */
		public AddOptions overwrite(boolean overwrite) {
			this.overwrite = overwrite;
			return this;
		}

		/**
		 * @param recordLength for a REL file (.rel) which isn't a PC64 file (.r00), the record length, 1 to 254, which
		 * its side sectors are made for. Null to guess it from the empty records DOS writes, $FF and zeros. Other
		 * files ignore it.
		 * @return these options
		 */
		public AddOptions recordLength(Integer recordLength) {
			this.recordLength = recordLength;
			return this;
		}
	}

	/**
	 * Add a file to a disk image on the file system.
	 * @param imagePath the path of the disk image, see {@link #add(String, String, String)}
	 * @param entryName the name of the file, see {@link #add(String, String, String)}
	 * @param data the contents of the file
	 * @param options the load address, overwrite and record length
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid, the
	 * file with the name can't be overwritten, or a REL file's record length is not valid or can't be guessed
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists, and isn't overwritten
	 * @throws IOException when the path does not exist, is not a disk image on the file system, the disk is full, or the image could not be written
	 */
	public static void addBytes(String imagePath, String entryName, byte[] data, AddOptions options) throws IOException {
		if (Utility.isEmpty(entryName)) {
			throw new IllegalArgumentException("No name.");
		}
		new PathResolver(null).resolve(imagePath).addFile(entryName, withLoadAddress(entryName, data, options.loadAddress),
				options.overwrite, options.recordLength);
	}

	/**
	 * Parse a load address, written in hex like the load addresses in listings.
	 * @param value the load address, like 0801, $0801 or 0x0801, or null or empty for none
	 * @return the load address, or null when none was given
	 * @throws IllegalArgumentException when it is not a hex number from 0000 to ffff
	 */
	public static Integer parseLoadAddress(String value) {
		if (Utility.isBlank(value)) {
			return null;
		}
		var hex = value.trim().toLowerCase();
		if (hex.startsWith("$")) {
			hex = hex.substring(1);
		} else if (hex.startsWith("0x")) {
			hex = hex.substring(2);
		}
		try {
			int address = Integer.parseInt(hex, 16);
			if (hex.length() <= 4 && address >= 0) {
				return address;
			}
		} catch (NumberFormatException e) {
			// handled below
		}
		throw new IllegalArgumentException("Not a load address from 0000 to ffff in hex: " + value);
	}

	/**
	 * Put a load address before the data of a program file, as its first two bytes like on a real disk.
	 */
	private static byte[] withLoadAddress(String entryName, byte[] data, Integer loadAddress) {
		if (loadAddress == null) {
			return data;
		} else if (loadAddress < 0 || loadAddress > 0xffff) {
			throw new IllegalArgumentException("Not a load address from 0000 to ffff: " + loadAddress);
		} else if (CbmFile.getFileTypeFromFileExtension(entryName) != FileType.PRG) {
			throw new IllegalArgumentException("Only program (PRG) files have a load address: " + entryName);
		}
		var file = new byte[data.length + 2];
		file[0] = (byte) (loadAddress & 0xff);
		file[1] = (byte) (loadAddress >> 8);
		System.arraycopy(data, 0, file, 2, data.length);
		return file;
	}

	/**
	 * Remove a file from a disk image on the file system, or a partition within it.
	 * The directory entry is marked as deleted and the blocks of the file are freed, as when deleting on a real drive.
	 * @param imagePath the path of the disk image, optionally followed by a partition, like <code>/disks/games.d81/PART1</code>
	 * @param entryName the name of the file, as listed for the path
	 * @throws IllegalArgumentException when files can't be removed from images of the type, or the entry is a partition or directory
	 * @throws java.io.FileNotFoundException when the path or file does not exist
	 * @throws IOException when the path is not a disk image on the file system, or the image could not be written
	 */
	public static void remove(String imagePath, String entryName) throws IOException {
		new PathResolver(null).resolve(imagePath).removeFile(entryName);
	}

	/**
	 * Rename a file in a disk image on the file system, or a partition within it. Partitions can be renamed too.
	 * @param imagePath the path of the disk image, optionally followed by a partition, like <code>/disks/games.d81/PART1</code>
	 * @param entryName the name of the file, as listed for the path
	 * @param newName the new name. An extension which gives the file type (.prg, .seq, .usr or .del) changes the type of a file
	 * and is removed. Without one the type is kept. The name is upper cased, and limited to the characters and length allowed in disk images.
	 * @throws IllegalArgumentException when files can't be renamed in images of the type, the name is not valid,
	 * or the type would change to or from REL
	 * @throws java.io.FileNotFoundException when the path or file does not exist
	 * @throws java.nio.file.FileAlreadyExistsException when another file has the new name
	 * @throws IOException when the path is not a disk image on the file system, or the image could not be written
	 */
	public static void rename(String imagePath, String entryName, String newName) throws IOException {
		if (Utility.isEmpty(newName)) {
			throw new IllegalArgumentException("No new name.");
		}
		new PathResolver(null).resolve(imagePath).renameFile(entryName, newName);
	}

	/**
	 * Create an empty disk image on the file system. The disk name is taken from the file name, and the disk ID is 01.
	 * @param type the type of disk image
	 * @param path the path of the new image. It must end with an extension of the type, like .d64,
	 * or its compressed extension, like .d64.gz, to create a GZIP compressed image.
	 * @throws IllegalArgumentException when images of the type can't be created, or the path has the wrong extension
	 * @throws FileAlreadyExistsException when the path already exists
	 * @throws IOException when the directory does not exist, or the image could not be written
	 * @see #create(DiskImageType, String, String, String)
	 */
	public static void create(DiskImageType type, String path) throws IOException {
		create(type, path, null, null);
	}

	/**
	 * Create an empty disk image on the file system.
	 * @param type the type of disk image
	 * @param path the path of the new image, see {@link #create(DiskImageType, String)}
	 * @param diskName the disk name, or null to use the file name
	 * @param diskId the disk ID, or null to use 01
	 * @throws IllegalArgumentException when images of the type can't be created, or the path has the wrong extension
	 * @throws FileAlreadyExistsException when the path already exists
	 * @throws IOException when the directory does not exist, or the image could not be written
	 */
	public static void create(DiskImageType type, String path, String diskName, String diskId) throws IOException {
		create(type, path, diskName, diskId, null);
	}

	/**
	 * Create an empty disk image on the file system, or an Amiga hard disk with partitions.
	 * @param type the type of disk image
	 * @param path the path of the new image, see {@link #create(DiskImageType, String)}
	 * @param diskName the disk name, or null to use the file name. On a hard disk, the volume name of the first
	 * partition.
	 * @param diskId the disk ID, or null to use 01. On Amiga disks the file system, like DOS0, OFS or FFS, which is
	 * FFS on a hard disk when it is none of them.
	 * @param partitions for an RDSK image, the partitions of the hard disk, separated by commas: the drive name and
	 * size in MB (or GB, with a G) of each, optionally with its file system and volume name, like
	 * <code>DH0:100:FFS:System, DH1:1G</code>. Null for one partition of 100 MB, DH0. Ignored for other types.
	 * @throws IllegalArgumentException when images of the type can't be created, the path has the wrong extension, or
	 * the partitions are not valid
	 * @throws FileAlreadyExistsException when the path already exists
	 * @throws IOException when the directory does not exist, or the image could not be written
	 */
	public static void create(DiskImageType type, String path, String diskName, String diskId, String partitions) throws IOException {
		try {
			var file = new File(path);
			var name = file.getName();
			boolean compressed = checkNewImage(type, file, partitions);
			var console = new StringOutputStream();
			var image = type.getInstance(console);
			image.setCompressed(compressed);
			if (image instanceof ADF) {
				((ADF) image).setNewPartitions(partitions);
			}
			// The file name without the image extension, and the .gz of a compressed image
			var baseName = compressed ? name.substring(0, name.lastIndexOf('.')) : name;
			baseName = baseName.lastIndexOf('.') > 0 ? baseName.substring(0, baseName.lastIndexOf('.')) : baseName;
			if (!image.saveNewImage(file, diskName != null ? diskName : baseName, diskId != null ? diskId : "01")) {
				Files.deleteIfExists(file.toPath());
				var reason = console.toString().trim();
				throw new IllegalArgumentException("Creating " + type.id + " images is not supported." + (reason.isEmpty() ? "" : ' ' + reason));
			}
		} catch (CbmException e) {
			throw new IllegalArgumentException("Creating " + type.id + " images is not supported: " + e.getMessage(), e);
		}
	}

	/**
	 * @return true when the new image is compressed, by the extension of its file
	 * @throws IllegalArgumentException when there is no type, the partitions are not valid, or the file has the wrong
	 * extension
	 * @throws FileAlreadyExistsException when the file exists
	 * @throws IOException when its directory does not exist
	 */
	private static boolean checkNewImage(DiskImageType type, File file, String partitions) throws IOException {
		if (type == null || type == DiskImageType.UNDEFINED) {
			throw new IllegalArgumentException("No disk image type.");
		}
		var partitionError = type == DiskImageType.RDSK ? ADF.checkNewPartitions(partitions) : null;
		if (partitionError != null) {
			throw new IllegalArgumentException(partitionError);
		}
		var path = file.getPath();
		if (file.exists()) {
			throw new FileAlreadyExistsException(path);
		}
		var dir = file.getAbsoluteFile().getParentFile();
		if (dir == null || !dir.isDirectory()) {
			throw new IOException("Disk images can only be created in an existing directory on the file system: " + path);
		}
		var name = file.getName();
		boolean compressed = name.equals(Setting.checkFileNameExtension(type, true, name));
		if (!compressed && !name.equals(Setting.checkFileNameExtension(type, false, name))) {
			var ext = Setting.checkFileNameExtension(type, false, "x").substring(1);
			var gzExt = Setting.checkFileNameExtension(type, true, "x").substring(1);
			throw new IllegalArgumentException("The path of a " + type.id + " image must end with " + ext + " or " + gzExt + ": " + path);
		}
		return compressed;
	}

	/**
	 * List the contents of an image or archive given as data, or a folder or partition within it.
	 * @param name the file name of the data, like games.d64 or amiga.rar, which decides how it is read
	 * @param data the image or archive
	 * @param path the path within the data, with names separated by /, or null for the data itself
	 * @param password the RAR password, or null
	 * @return the listing as a JSON object, see {@link #list(String)}
	 * @throws IOException when the path does not exist or could not be read
	 */
	public static String list(String name, byte[] data, String path, String password) throws IOException {
		return getListing(name, data, path, password).toJson();
	}

	/**
	 * List the contents of an image or archive given as data, as an object.
	 * @see #list(String, byte[], String, String)
	 */
	public static Listing getListing(String name, byte[] data, String path, String password) throws IOException {
		return new PathResolver(password).resolveData(name, data, path).getListing();
	}

	/**
	 * List an image or archive given as data, and with recursive also each container in it.
	 * @see #getListing(String, String, boolean)
	 */
	public static Listing getListing(String name, byte[] data, String path, String password, boolean recursive) throws IOException {
		return new PathResolver(password).resolveData(name, data, path).getListing(recursive);
	}

	/**
	 * @return the listing of an image or archive given as data as a JSON object, see {@link #getListing(String, String, boolean)}
	 * @throws IOException when the path does not exist or could not be read
	 */
	public static String list(String name, byte[] data, String path, String password, boolean recursive) throws IOException {
		return getListing(name, data, path, password, recursive).toJson();
	}

	/**
	 * List the contents of an image or archive given as data, as objects.
	 * @see #list(String, byte[], String, String)
	 */
	public static List<ListEntry> listEntries(String name, byte[] data, String path, String password) throws IOException {
		return new PathResolver(password).resolveData(name, data, path).getEntries();
	}

	/**
	 * Get the contents of a file in an image or archive given as data.
	 * @param name the file name of the data
	 * @param data the image or archive
	 * @param path the path within the data, or null for the data itself
	 * @param entry the name of the file
	 * @param password the RAR password, or null
	 * @return the contents of the file
	 * @throws IOException when the path or file does not exist, the entry is not a file, or it could not be read
	 */
	public static byte[] getBytes(String name, byte[] data, String path, String entry, String password) throws IOException {
		return getBytes(name, data, path, entry, password, null);
	}

	/**
	 * Get the contents of a file in an image or archive given as data, in a container as listed in its
	 * <code>format</code>.
	 * @param name the file name of the data
	 * @param data the image or archive
	 * @param path the path within the data, or null for the data itself
	 * @param entry the name of the file
	 * @param password the RAR password, or null
	 * @param format null or <code>raw</code> for the data as stored, <code>cvt</code> for a GEOS file, or <code>r00</code>
	 * for a REL file, see {@link #getBytes(String, String, String, String)}
	 * @return the contents of the file
	 * @throws IOException when the path or file does not exist, the entry is not a file, doesn't have the format, or
	 * it could not be read
	 */
	public static byte[] getBytes(String name, byte[] data, String path, String entry, String password, String format) throws IOException {
		return new PathResolver(password).resolveData(name, data, path).getData(entry, format);
	}

	/**
	 * Create an empty disk image as data.
	 * @param type the type of disk image
	 * @param name the file name of the image, which must end with an extension of the type, see {@link #create(DiskImageType, String)}
	 * @param diskName the disk name, or null to use the file name
	 * @param diskId the disk ID, or null to use 01
	 * @return the image, GZIP compressed when the name has a compressed extension
	 * @throws IllegalArgumentException when images of the type can't be created, or the name has the wrong extension
	 * @throws IOException when the image could not be created
	 */
	public static byte[] createImage(DiskImageType type, String name, String diskName, String diskId) throws IOException {
		return createImage(type, name, diskName, diskId, null);
	}

	/**
	 * Create an empty disk image as data, or an Amiga hard disk with partitions.
	 * @param type the type of disk image
	 * @param name the file name of the image, see {@link #createImage(DiskImageType, String, String, String)}
	 * @param diskName the disk name, or null to use the file name
	 * @param diskId the disk ID, or null to use 01
	 * @param partitions the partitions of an RDSK image, see {@link #create(DiskImageType, String, String, String, String)}
	 * @return the image, GZIP compressed when the name has a compressed extension
	 * @throws IllegalArgumentException when images of the type can't be created, the name has the wrong extension,
	 * or the partitions are not valid
	 * @throws IOException when the image could not be created
	 */
	public static byte[] createImage(DiskImageType type, String name, String diskName, String diskId, String partitions) throws IOException {
		if (Utility.isEmpty(name) || name.contains("/") || name.contains(File.separator)) {
			throw new IllegalArgumentException("Not a valid file name: " + name);
		}
		// The image code writes new images to files
		var dir = Files.createTempDirectory("droid64_");
		var file = dir.resolve(name);
		try {
			create(type, file.toString(), diskName, diskId, partitions);
			return Files.readAllBytes(file);
		} finally {
			Files.deleteIfExists(file);
			Files.deleteIfExists(dir);
		}
	}

	/**
	 * Add a file to a disk image given as data, or a partition within it.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file, see {@link #add(String, String, String)}
	 * @param fileData the contents of the file
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be added to images of the type, or the name is not valid
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists
	 * @throws IOException when the data is not a disk image, the path does not exist, or the disk is full
	 */
	public static byte[] addBytes(String name, byte[] image, String path, String entry, byte[] fileData) throws IOException {
		return addBytes(name, image, path, entry, fileData, (Integer) null);
	}

	/**
	 * Add a program file to a disk image given as data, with a load address which is not in the data.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file, see {@link #add(String, String, String)}
	 * @param fileData the contents of the file
	 * @param loadAddress the load address, which is put before the data as its first two bytes, or null when the data starts with it
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid,
	 * or a load address is given for a file which isn't a program (PRG)
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists
	 * @throws IOException when the data is not a disk image, the path does not exist, or the disk is full
	 */
	public static byte[] addBytes(String name, byte[] image, String path, String entry, byte[] fileData, Integer loadAddress) throws IOException {
		return addBytes(name, image, path, entry, fileData, loadAddress, false);
	}

	/**
	 * Add a file to a disk image given as data, replacing a file with its name when asked to.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file, see {@link #add(String, String, String)}
	 * @param fileData the contents of the file
	 * @param loadAddress the load address, see {@link #addBytes(String, String, byte[], Integer)}, or null
	 * @param overwrite true to replace a file with the same name, see {@link #addBytes(String, String, byte[], Integer, boolean)}
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid, or
	 * the file with the name can't be overwritten
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists, and isn't overwritten
	 * @throws IOException when the data is not a disk image, the path does not exist, or the disk is full
	 */
	public static byte[] addBytes(String name, byte[] image, String path, String entry, byte[] fileData, Integer loadAddress,
			boolean overwrite) throws IOException {
		return addBytes(name, image, path, entry, fileData, new AddOptions().loadAddress(loadAddress).overwrite(overwrite));
	}

	/**
	 * Add a file to a disk image given as data.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file, see {@link #add(String, String, String)}
	 * @param fileData the contents of the file
	 * @param options the load address, overwrite and record length
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be added to images of the type, the name is not valid, the
	 * file with the name can't be overwritten, or a REL file's record length is not valid or can't be guessed
	 * @throws java.nio.file.FileAlreadyExistsException when a file with the name already exists, and isn't overwritten
	 * @throws IOException when the data is not a disk image, the path does not exist, or the disk is full
	 */
	public static byte[] addBytes(String name, byte[] image, String path, String entry, byte[] fileData, AddOptions options) throws IOException {
		if (Utility.isEmpty(entry)) {
			throw new IllegalArgumentException("No name.");
		}
		var location = new PathResolver(null).resolveData(name, image, path);
		location.addFile(entry, withLoadAddress(entry, fileData, options.loadAddress), options.overwrite, options.recordLength);
		return location.getImageData();
	}

	/**
	 * Remove a file from a disk image given as data, or a partition within it.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be removed from images of the type, or the entry is a partition or directory
	 * @throws java.io.FileNotFoundException when the path or file does not exist
	 * @throws IOException when the data is not a disk image
	 */
	public static byte[] remove(String name, byte[] image, String path, String entry) throws IOException {
		var location = new PathResolver(null).resolveData(name, image, path);
		location.removeFile(entry);
		return location.getImageData();
	}

	/**
	 * Rename a file in a disk image given as data, or a partition within it.
	 * @param name the file name of the image, like games.d64
	 * @param image the disk image
	 * @param path a partition within the image, or null for the image itself
	 * @param entry the name of the file
	 * @param newName the new name, see {@link #rename(String, String, String)}
	 * @return the changed image, GZIP compressed when the given image was
	 * @throws IllegalArgumentException when files can't be renamed in images of the type, the name is not valid,
	 * or the type would change to or from REL
	 * @throws java.io.FileNotFoundException when the path or file does not exist
	 * @throws java.nio.file.FileAlreadyExistsException when another file has the new name
	 * @throws IOException when the data is not a disk image
	 */
	public static byte[] rename(String name, byte[] image, String path, String entry, String newName) throws IOException {
		if (Utility.isEmpty(newName)) {
			throw new IllegalArgumentException("No new name.");
		}
		var location = new PathResolver(null).resolveData(name, image, path);
		location.renameFile(entry, newName);
		return location.getImageData();
	}

	/**
	 * Run from the command line:<br>
	 * <code>list &lt;path&gt; [password]</code> prints the listing as JSON.<br>
	 * <code>get &lt;path&gt; &lt;name&gt; [password]</code> writes the contents of the file to standard output, unencoded.<br>
	 * <code>create &lt;type&gt; &lt;path&gt; [diskname] [diskid]</code> creates an empty disk image, where type is like D64 or D81.<br>
	 * <code>add &lt;imagepath&gt; &lt;name&gt; &lt;file&gt; [loadaddress]</code> adds a file to a disk image. Use - as file to read from standard input.
	 * A load address in hex, like 0801, is put before the data of a program file which doesn't start with it.<br>
	 * <code>remove &lt;imagepath&gt; &lt;name&gt;</code> removes a file from a disk image.<br>
	 * <code>rename &lt;imagepath&gt; &lt;name&gt; &lt;newname&gt;</code> renames a file in a disk image.
	 * @param args the arguments
	 */
	public static void main(String[] args) {
		int status = run(args, System.in, System.out, System.err); // NOSONAR the command line tool's own streams
		if (status != 0) {
			System.exit(status);
		}
	}

	/**
	 * Run the command line tool.
	 * @param args the command and its arguments
	 * @param in standard input, for add with - as file
	 * @param out standard output, for the result: the listing or the unencoded file data
	 * @param err standard error, for messages to the user
	 * @return the exit status: 0 when done, 1 when the command failed, 2 when the arguments are wrong
	 */
	static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
		if (args.length == 0 || args.length < getArgumentCount(args[0])) {
			err.println(String.join(System.lineSeparator(),
					"Usage: list <path> [password]",
					"       get <path> <name> [password]",
					"       create <type> <path> [diskname] [diskid]",
					"       add <imagepath> <name> <file> [loadaddress]",
					"       remove <imagepath> <name>",
					"       rename <imagepath> <name> <newname>"));
			return 2;
		}
		try {
			out.write(runCommand(args, in));
			out.flush();
			return 0;
		} catch (IOException | IllegalArgumentException e) {
			err.println(e.getClass().getSimpleName() + ": " + e.getMessage());
			return 1;
		}
	}

	/**
	 * @param command the command, like list
	 * @return the number of arguments the command needs, the command included, or more than any for an unknown command
	 */
	private static int getArgumentCount(String command) {
		switch (command) {
		case "list":
			return 2;
		case "get":
		case "create":
		case "remove":
			return 3;
		case "add":
		case "rename":
			return 4;
		default:
			return Integer.MAX_VALUE;
		}
	}

	/**
	 * Run a command from the command line, which has the arguments it needs.
	 * @param args the command and its arguments
	 * @param in standard input
	 * @return what to write to standard output, empty for nothing
	 */
	private static byte[] runCommand(String[] args, InputStream in) throws IOException {
		switch (args[0]) {
		case "list":
			return (list(args[1], getOptional(args, 2)) + System.lineSeparator()).getBytes(Charset.defaultCharset());
		case "get":
			return getBytes(args[1], args[2], getOptional(args, 3));
		case "create":
			create(DiskImageType.get(args[1]), args[2], getOptional(args, 3), getOptional(args, 4));
			return new byte[0];
		case "add":
			var data = "-".equals(args[3]) ? in.readAllBytes() : Files.readAllBytes(new File(args[3]).toPath());
			var loadAddress = getOptional(args, 4);
			addBytes(args[1], args[2], data, loadAddress != null ? parseLoadAddress(loadAddress) : null);
			return new byte[0];
		case "remove":
			remove(args[1], args[2]);
			return new byte[0];
		case "rename":
			rename(args[1], args[2], args[3]);
			return new byte[0];
		default:
			throw new IllegalArgumentException("Unknown command " + args[0]);
		}
	}

	/**
	 * @return the argument, or null when there are fewer arguments
	 */
	private static String getOptional(String[] args, int index) {
		return index < args.length ? args[index] : null;
	}
}
