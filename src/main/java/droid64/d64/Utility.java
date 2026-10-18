package droid64.d64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.MessageFormat;
import java.text.ParseException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Scanner;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import com.github.junrar.Archive;
import com.github.junrar.exception.RarException;
import com.github.junrar.exception.UnsupportedRarVersionException;
import com.github.junrar.exception.WrongPasswordException;

import droid64.gui.Setting;
import jp.gr.java_conf.dangan.util.lha.LhaFile;
import jp.gr.java_conf.dangan.util.lha.LhaHeader;

/**<pre style='font-family:sans-serif;'>
 * Created on 07.07.2017<br>
 *
 *   droiD64 - A graphical filemanager for D64 files<br>
 *   Copyright (C) 2004 Wolfram Heyer<br>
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
 * @author henrik
 * </pre>
 */
public class Utility {

	/** The name of droiD64 in file names, like its resource bundle and its folder for temporary files. */
	private static final String DROID64 = "droid64";
	private static final ResourceBundle RESOURCE_BUNDLE = ResourceBundle.getBundle(DROID64);

	public static final String EMPTY = "";
	public static final String SPACE = " ";
	/** PETSCII padding white space character */
	public static final byte BLANK = (byte) 0xa0;
	public static final String MIMETYPE_HTML = "text/html";
	public static final String MIMETYPE_TEXT = "text/plain";

	private static final String ERR_REQUIRED_DATA_MISSING = "Required data is missing. ";
	private static final String ERR_READ_ERROR = "Failed to read from file. ";
	private static final String ERR_WRITE_ERROR = "Failed to write to file. ";
	private static final String ERR_ZIP_READ_ERROR = "Failed to read zip file. ";
	/**
	 * The largest file read from an archive.
	 * Far larger than any disk image, but a zip bomb, a small archive with a huge file, is not read into memory.
	 */
	public static final long MAX_ARCHIVE_ENTRY_SIZE = 512L << 20;
	/** The largest array Java can have, and so the largest file which can be read into memory */
	static final long MAX_ARRAY_SIZE = Integer.MAX_VALUE - 8L;
	private static final String ERR_ZIP_WRITE_ERROR = "Failed to write zip file. ";
	private static final String ERR_RAR_READ_ERROR = "Failed to read rar file. ";
	private static final String ERR_LHA_READ_ERROR = "Failed to read lha file. ";
	private static final String ERR_UNSUPPORTED_FORMAT_ERROR = "Unsupported file format. ";

	/** Size of buffer reading compressed data */
	private static final int INPUT_BUFFER_SIZE = 65536;
	/** Size of buffer writing uncompressed data to byte[] */
	private static final int OUTPUT_BUFFER_SIZE = 1048576;
	private static String hostName = null;

	/** Used for quick translation from byte to string */
	private static final String[] HEX = IntStream.range(0, 256).boxed().map(i -> String.format("%02x", i)).toArray(String[]::new);
	private static final String[] HEX_UPPER = IntStream.range(0, 256).boxed().map(i -> String.format("%02X", i)).toArray(String[]::new);

	/**
	 * PETSCII to the characters of the C64 font, which has the PETSCII characters where ASCII has its characters:
	 * £ at \, ↑ at ^, ← at _, the graphic characters of the shifted letters at a-z, and π at ~. Control codes, which
	 * have no character, are spaces.
	 */
	protected static final int[] PETSCII_TABLE = {
			0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, // 00-0f
			0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20,	// 10-1f
			0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2a, 0x2b, 0x2c, 0x2d, 0x2e, 0x2f,	// 20-2f
			0x30, 0x31, 0x32, 0x33,	0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x3a, 0x3b, 0x3c, 0x3d, 0x3e, 0x3f, // 30-3f
			0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47,	0x48, 0x49, 0x4a, 0x4b, 0x4c, 0x4d, 0x4e, 0x4f, // 40-4f
			0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x5b,	0x5c, 0x5d, 0x5e, 0x5f, // 50-5f
			0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a, 0x6b, 0x6c, 0x6d, 0x6e, 0x6f,	// 60-6f
			0x70, 0x71, 0x72, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x7b, 0x7c, 0x7d, 0x7e, 0x7f,	// 70-7f
			0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20,	// 80-8f
			0x20, 0x20, 0x20, 0x20,	0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20, 0x20,	// 90-9f
			0x20, 0xa1, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xab, 0xac, 0xad, 0xae, 0xaf, // a0-af
			0xb0, 0xb1, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xbb, 0xbc, 0xbd, 0xbe, 0xbf,	// b0-bf
			0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a, 0x6b, 0x6c, 0x6d, 0x6e, 0x6f, // c0-cf
			0x70, 0x71, 0x72, 0x73,	0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x7b, 0x7c, 0x7d, 0x7e, 0x7f,	// d0-df
			0x20, 0xa1, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xab, 0xac, 0xad, 0xae, 0xaf,	// e0-ef
			0xb0, 0xb1, 0xb2, 0xb3,	0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xbb, 0xbc, 0xbd, 0xbe, 0x7e,	// f0-ff
	};
	/** Valid characters when mapping from PC to CBM file names */
	private static final String VALID_PC_CBM_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 []()/;:<>.-_+&%$@#!\u00a0";
	/** Valid characters when mapping from CBM to PC file names */
	private static final String VALID_CBM_PC_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789 !#$%&()-@_{}.";

	/** Passwords of RAR files on the file system, by path, so they are only asked for once. */
	private static final Map<String,String> archivePasswordMap = new java.util.concurrent.ConcurrentHashMap<>();

	
	/** Hidden constructor */
	private Utility() {
		super();
	}

	/**
	 * Copy data from sourceFile to targetFile.
	 *
	 * @param sourceFile
	 *            read from
	 * @param targetFile
	 *            write to
	 * @throws CbmException
	 *             when error
	 */
	public static void writeFile(File sourceFile, File targetFile) throws CbmException {
		if (targetFile == null || sourceFile == null) {
			throw new CbmException(ERR_REQUIRED_DATA_MISSING);
		}
		try (var input = new FileInputStream(sourceFile); var output = new FileOutputStream(targetFile)) {
			var buffer = new byte[256];
			int bytesRead;
			while ((bytesRead = input.read(buffer)) != -1) {
				output.write(buffer, 0, bytesRead);
			}
		} catch (Exception e) {
			throw new CbmException(ERR_WRITE_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Copy data from sourceFile to targetFile.
	 *
	 * @param sourceFile
	 *            the source
	 * @param targetFile
	 *            the target
	 * @return true if write was successful
	 */
	public static boolean writeFileSafe(File sourceFile, File targetFile) {
		if (targetFile == null || sourceFile == null) {
			return false;
		}
		try (var input = new FileInputStream(sourceFile); var output = new FileOutputStream(targetFile)) {
			input.transferTo(output);
			return true;
		} catch (Exception e) { // NOSONAR
			return false;
		}
	}

	/**
	 * Write data to file on local file system.
	 *
	 * @param targetFile
	 *            the name of the file (without path)
	 * @param data
	 *            the data to write
	 * @throws CbmException
	 *             when error
	 */
	public static void writeFile(File targetFile, byte[] data) throws CbmException {
		if (targetFile == null || data == null) {
			throw new CbmException(ERR_REQUIRED_DATA_MISSING);
		}
		try (var output = new FileOutputStream(targetFile)) {
			output.write(data, 0, data.length);
		} catch (Exception e) {
			throw new CbmException(ERR_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Write bytes to file.
	 *
	 * @param targetFile
	 *            the file
	 * @param data
	 *            the data to write
	 * @return true if write was successful
	 */
	public static boolean writeFileSafe(File targetFile, byte[] data) {
		if (targetFile == null || data == null) {
			return false;
		}
		try (var output = new FileOutputStream(targetFile)) {
			output.write(data, 0, data.length);
			return true;
		} catch (Exception e) { // NOSONAR
			return false;
		}
	}

	/**
	 * Write data to file on local file system.
	 *
	 * @param targetFile
	 *            the name of the file (without path)
	 * @param string
	 *            the string to write
	 * @throws CbmException
	 *             when error
	 */
	public static void writeFile(File targetFile, String string) throws CbmException {
		if (targetFile == null || string == null) {
			throw new CbmException(ERR_REQUIRED_DATA_MISSING);
		}
		try (var output = new PrintWriter(targetFile)) {
			output.println(string);
		} catch (Exception e) {
			throw new CbmException(ERR_WRITE_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Read file into byte array
	 *
	 * @param file
	 *            file to read from
	 * @return byte array
	 * @throws CbmException
	 *             when error
	 */
	public static byte[] readFile(File file) throws CbmException {
		try {
			// In an array of its size, without growing a buffer, as large images need it all in memory
			return java.nio.file.Files.readAllBytes(file.toPath());
		} catch (Exception e) {
			throw new CbmException(ERR_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Read gzipped file.
	 *
	 * @param file the zip file
	 * @return byte array with uncompressed data
	 * @throws CbmException when failure
	 */
	public static byte[] readGZippedFile(File file) throws CbmException {
		long size = getGZippedSize(file);
		try (var gis = new GZIPInputStream(new FileInputStream(file), INPUT_BUFFER_SIZE);
			 var bos = new ByteArrayOutputStream(OUTPUT_BUFFER_SIZE);) {
			if (size > 0 && size < Integer.MAX_VALUE - 8) {
				// In an array of the size which the file gives, unless it has more
				var data = new byte[(int) size];
				int n = gis.readNBytes(data, 0, data.length);
				int next = n == data.length ? gis.read() : -1;
				if (n == data.length && next < 0) {
					return data;
				}
				bos.write(data, 0, n);
				if (next >= 0) {
					// The byte after the size, which was read to know if there is more
					bos.write(next);
				}
			}
			gis.transferTo(bos);
			return bos.toByteArray();
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * @param file a GZIP compressed file
	 * @return the size of its uncompressed data, which the last 4 bytes of the file have, or -1 when it can't be read.
	 * It is modulo 4 GB, and of the last part of a file with several parts.
	 */
	public static long getGZippedSize(File file) {
		try (var raf = new java.io.RandomAccessFile(file, "r")) {
			if (raf.length() < 18) {
				return -1;
			}
			raf.seek(raf.length() - 4);
			var size = new byte[4];
			raf.readFully(size);
			return (size[0] & 0xffL) | (size[1] & 0xffL) << 8 | (size[2] & 0xffL) << 16 | (size[3] & 0xffL) << 24;
		} catch (IOException e) {
			return -1;
		}
	}

	/**
	 * @return the bytes of Java heap which can still be used: the largest heap, as set with -Xmx, less what is used
	 */
	public static long getAvailableHeap() {
		var runtime = Runtime.getRuntime();
		return runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory());
	}

	/**
	 * @param wanted the bytes which are wanted
	 * @return the bytes of Java heap which can still be used. When they are fewer than wanted, after the garbage is
	 * collected, as what is used can be garbage, like a large image which was closed.
	 */
	public static long getAvailableHeap(long wanted) {
		long available = getAvailableHeap();
		if (available < wanted) {
			// Only when it decides between opening something or not
			System.gc(); //NOSONAR
			available = getAvailableHeap();
		}
		return available;
	}

	/**
	 * Check that there is heap to read something into memory, with room for a copy of it, as when a disk image is
	 * saved.
	 * @param bytes the size of it
	 * @param name its name, for the message
	 * @throws CbmException when the heap is too small, which says how to start DroiD64 with a larger heap
	 */
	public static void checkHeapFor(long bytes, String name) throws CbmException {
		checkHeapFor(bytes, getAvailableHeap(bytes * 2), name);
	}

	/**
	 * @param available the bytes of heap which can be used
	 * @see #checkHeapFor(long, String)
	 */
	static void checkHeapFor(long bytes, long available, String name) throws CbmException {
		if (bytes > MAX_ARRAY_SIZE) {
			throw new CbmException(String.format("%s is %d MB, which is too large to read into memory. At most %d MB can be read.",
					name, (bytes + (1L << 20) - 1) >> 20, MAX_ARRAY_SIZE >> 20));
		} else if (bytes * 2 > available) {
			long mb = 1L << 20;
			// Room for the rest of DroiD64 too
			long suggestedGb = Math.max(2, (Runtime.getRuntime().maxMemory() + bytes * 3 + (1L << 30) - 1) >> 30);
			throw new CbmException(String.format("%s is %d MB, but only %d MB of the Java heap is free, which is too little to open it. "
					+ "Start DroiD64 with a larger heap, like DROID64_HEAP=%dg with droid64.sh or droid64.bat, or java -Xmx%dg.",
					name, (bytes + mb - 1) / mb, available / mb, suggestedGb, suggestedGb));
		}
	}

	/**
	 * Write data to a gzipped file
	 *
	 * @param file
	 *            the zip file to create
	 * @param data
	 *            the data
	 * @throws CbmException
	 *             when error
	 */
	public static void writeGZippedFile(File file, byte[] data) throws CbmException {
		if (data == null) {
			return;
		}
		try (var zipStream = new GZIPOutputStream(new FileOutputStream(file))) {
			zipStream.write(data);
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_WRITE_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Get entries from a zip file.
	 * @param zipFileEntry the DirEntry with the zip file
	 * @return the list of entries in the zip file.
	 * @throws CbmException in case of zip errors
	 */
	public static List<DirEntry> getZipFileEntries(DirEntry dirEntry) throws CbmException {
		dirEntry.getChildList().clear();
		try {
			if (dirEntry.getArchiveData() != null) {
				addZipDataEntries(dirEntry);
			} else {
				addZipFileEntries(dirEntry);
			}
			return dirEntry.getChildList();
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_READ_ERROR + e.getMessage(), e);
		}
	}

	/** Add the files and folders of zip data in memory to the child list of the archive, so empty folders show. */
	private static void addZipDataEntries(DirEntry dirEntry) throws IOException, CbmException {
		try {
			addZipDataEntries(dirEntry, StandardCharsets.UTF_8);
		} catch (ZipException | IllegalArgumentException e) {
			// A name that is not UTF-8, without the UTF-8 flag (ZipException, or IllegalArgumentException on older
			// Java): read the names as Latin-1 instead
			dirEntry.getChildList().clear();
			addZipDataEntries(dirEntry, StandardCharsets.ISO_8859_1);
		}
	}

	private static void addZipDataEntries(DirEntry dirEntry, Charset charset) throws IOException, CbmException {
		try (var zis = new ZipInputStream(new ByteArrayInputStream(dirEntry.getArchiveData()), charset)) {
			int fileNum = 2;
			java.util.zip.ZipEntry entry;
			while ((entry = zis.getNextEntry()) != null) {
				if (!entry.isDirectory() && entry.getSize() < 0) {
					// Not in the local header: when streaming, the size is only known after the data is read
					copyLimited(zis, entry.getName(), MAX_ARCHIVE_ENTRY_SIZE, OutputStream.nullOutputStream());
				}
				dirEntry.getChildList().add(new DirEntry(dirEntry.getFile(), entry, fileNum++, dirEntry));
			}
		}
	}

	/** Add the files and folders of a zip file to the child list of the archive, so empty folders show. */
	private static void addZipFileEntries(DirEntry dirEntry) throws IOException {
		try (var zipFile = openZipFile(dirEntry.getFile())) {
			int fileNum = 2;
			var entries = zipFile.entries();
			while (entries.hasMoreElements()) {
				dirEntry.getChildList().add(new DirEntry(dirEntry.getFile(), entries.nextElement(), fileNum++, dirEntry));
			}
		}
	}

	/**
	 * Get data from a file within a zip archive.
	 * @param zipFile the zip file
	 * @param entryName the name of the entry
	 * @return the bytes
	 * @throws CbmException in case of errors
	 */
	public static byte[] getDataFromZipFileEntry(File zipFile, String entryName) throws CbmException {
		try (var zf = openZipFile(zipFile)) {
			var entry = zf.getEntry(entryName);
			if (entry == null) {
				throw new CbmException(ERR_ZIP_READ_ERROR + " Failed to find " + entryName);
			}
			try (var is = zf.getInputStream(entry)) {
				return readLimited(is, entryName, MAX_ARCHIVE_ENTRY_SIZE);
			}
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Get data from a file within a zip archive.
	 * @param zipEntry the DirEntry of the zip file
	 * @param entryName the name of the entry within the zip
	 * @return the bytes
	 * @throws CbmException in case of zip errors
	 */
	public static byte[] getDataFromZipFileEntry(DirEntry zipEntry, String entryName) throws CbmException {
		if (zipEntry.getArchiveData() != null) {
			return getDataFromZipFileEntryFromByteArray(zipEntry.getArchiveData(), entryName);
		}
		return getDataFromZipFileEntry(zipEntry.getFile(), entryName);
	}

	/**
	 * Get data from a file within a zip archive from byte array.
	 * @param zipData the zip file data as byte array
	 * @param entryName the name of the entry
	 * @return the bytes
	 * @throws CbmException in case of zip errors
	 */
	/**
	 * Read decompressed data up to a limit, so a small compressed file with huge contents can't fill the memory.
	 * @param in the decompressed data
	 * @param name what is read, for the error
	 * @param limit the largest size allowed
	 * @return the data
	 * @throws IOException when it can't be read
	 * @throws CbmException when it is larger than the limit
	 */
	public static byte[] readLimited(InputStream in, String name, long limit) throws IOException, CbmException {
		var out = new ByteArrayOutputStream();
		copyLimited(in, name, limit, out);
		return out.toByteArray();
	}

	private static void copyLimited(InputStream in, String name, long limit, OutputStream out) throws IOException, CbmException {
		var buffer = new byte[65536];
		long total = 0;
		// Like transferTo, a read of no bytes is not the end
		for (int n; (n = in.read(buffer)) >= 0;) {
			total += n;
			if (total > limit) {
				throw new CbmException(name + " is larger than " + (limit >> 20) + " MB.");
			}
			out.write(buffer, 0, n);
		}
	}

	private static byte[] getDataFromZipFileEntryFromByteArray(byte[] zipData, String entryName) throws CbmException {
		try {
			return getDataFromZipData(zipData, entryName, StandardCharsets.UTF_8);
		} catch (ZipException | IllegalArgumentException e) {
			// A name before the wanted one is not UTF-8: read the names as Latin-1, as the listing did
			return getDataFromLatin1ZipData(zipData, entryName);
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_READ_ERROR + e.getMessage(), e);
		}
	}

	private static byte[] getDataFromLatin1ZipData(byte[] zipData, String entryName) throws CbmException {
		try {
			return getDataFromZipData(zipData, entryName, StandardCharsets.ISO_8859_1);
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_READ_ERROR + e.getMessage(), e);
		}
	}

	private static byte[] getDataFromZipData(byte[] zipData, String entryName, Charset charset) throws IOException, CbmException {
		try (var zis = new ZipInputStream(new ByteArrayInputStream(zipData), charset)) {
			ZipEntry entry;
			while ((entry = zis.getNextEntry()) != null) {
				if (entry.getName().equals(entryName)) {
					return readLimited(zis, entryName, MAX_ARCHIVE_ENTRY_SIZE);
				}
			}
			throw new CbmException(ERR_ZIP_READ_ERROR + " Failed to find " + entryName);
		}
	}

	/**
	 * Open a zip file. Names without the UTF-8 flag are read as UTF-8 by Java, which fails on zips made on
	 * Amiga or old Unix systems, where the names are Latin-1 bytes. Then the zip is opened with Latin-1 names,
	 * which can't fail; entries with the UTF-8 flag are still read as UTF-8.
	 * @param file the zip file
	 * @return the open zip file
	 * @throws IOException when it is not a zip file or can't be read
	 */
	static ZipFile openZipFile(File file) throws IOException {
		try {
			return new ZipFile(file);
		} catch (ZipException e) {
			try {
				return new ZipFile(file, StandardCharsets.ISO_8859_1);
			} catch (IOException e2) {
				e2.addSuppressed(e);
				throw e2;
			}
		}
	}

	/**
	 * Get entries from a rar file.
	 * @param file the rar file.
	 * @param parentEntry the parent dir entry
	 * @return the list of entries in the rar file.
	 * @throws CbmException in case of rar errors
	 */
	public static List<DirEntry> getRarFileEntries(DirEntry rarFileEntry, String password) throws CbmException {	
		// Check if we have byte array data
		if (rarFileEntry.getArchiveData() != null) {
			return getRarFileEntriesFromByteArray(rarFileEntry, password);
		}
		try (var archive = new Archive(rarFileEntry.getFile(), password)) {
			// Listing only proves the password when the headers are encrypted. Otherwise, reading a file does.
			if (!isEmpty(password) && archive.isEncrypted()) {
				archivePasswordMap.put(rarFileEntry.getFile().getAbsolutePath(), password);
			}
			rarFileEntry.getChildList().clear();
			int fileNum = 2;
			for (var fh : archive.getFileHeaders()) {
				rarFileEntry.getChildList().add(new DirEntry(rarFileEntry.getFile(), fh, fileNum++, rarFileEntry));
			}
			return rarFileEntry.getChildList();
		} catch (IOException | RarException e) {
			throw new CbmException(ERR_RAR_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Get entries from a rar file byte array.
	 * @param rarFileEntry the DirEntry with archiveData
	 * @param password the password
	 * @return the list of entries
	 * @throws CbmException on errors
	 */
	private static List<DirEntry> getRarFileEntriesFromByteArray(DirEntry rarFileEntry, String password) throws CbmException {
		rarFileEntry.getChildList().clear();
		try (var archive = new Archive(new ByteArrayInputStream(rarFileEntry.getArchiveData()), password)) {
			int fileNum = 2;
			for (var fh : archive.getFileHeaders()) {
				rarFileEntry.getChildList().add(new DirEntry(rarFileEntry.getFile(), fh, fileNum++, rarFileEntry));
			}
			return rarFileEntry.getChildList();
		} catch (IOException | RarException e) {
			throw new CbmException(ERR_RAR_READ_ERROR + e.getMessage(), e);
		}
	}

	public static String getArchivePassword(File file) {
		return archivePasswordMap.get(file.getAbsolutePath());
	}
	
	/**
	 * Get entries from a lha file.
	 * @param file the rar file.
	 * @param parentEntry the parent dir entry
	 * @return the list of entries in the rar file.
	 * @throws CbmException in case of rar errors
	 */
	/**
	 * Read the entries of an LZX archive, from its data or its file.
	 * @param lzxFileEntry the archive
	 * @param lzxData the data of the archive, or null to read its file
	 * @return the entries, also in the child list of the archive
	 * @throws CbmException when it is not an LZX archive, or could not be read
	 */
	public static List<DirEntry> getLzxFileEntries(DirEntry lzxFileEntry, byte[] lzxData) throws CbmException {
		lzxFileEntry.getChildList().clear();
		var lzx = readLzxArchive(lzxFileEntry, lzxData);
		int fileNum = 2;
		for (var entry : lzx.getEntries()) {
			lzxFileEntry.getChildList().add(new DirEntry(entry, fileNum++, lzxFileEntry));
		}
		return lzxFileEntry.getChildList();
	}

	/**
	 * Unpack a file from an LZX archive.
	 * @param lzxFileEntry the archive
	 * @param entryName the name of the file, with its folders
	 * @return the data
	 * @throws CbmException when the file is missing, or damaged
	 */
	public static byte[] getDataFromLzxFileEntry(DirEntry lzxFileEntry, String entryName) throws CbmException {
		var lzx = lzxFileEntry.getLzxArchive() != null ? lzxFileEntry.getLzxArchive() : readLzxArchive(lzxFileEntry, null);
		for (var entry : lzx.getEntries()) {
			if (entry.getName().equals(entryName)) {
				return lzx.getData(entry);
			}
		}
		throw new CbmException("No " + entryName + " in the LZX archive.");
	}

	private static LzxArchive readLzxArchive(DirEntry lzxFileEntry, byte[] lzxData) throws CbmException {
		byte[] data = lzxData != null ? lzxData : lzxFileEntry.getArchiveData();
		try {
			if (data == null) {
				data = java.nio.file.Files.readAllBytes(lzxFileEntry.getFile().toPath());
			}
		} catch (IOException e) {
			throw new CbmException("Failed to read the LZX archive " + lzxFileEntry.getName() + ": " + e.getMessage(), e);
		}
		var lzx = LzxArchive.read(data);
		// Kept, so the archive is only read once, and its entries are unpacked from what is already unpacked
		lzxFileEntry.setLzxArchive(lzx);
		return lzx;
	}

	public static List<DirEntry> getLhaFileEntries(DirEntry lhaFileEntry) throws CbmException {
		return getLhaFileEntries(lhaFileEntry, null);
	}

	public static List<DirEntry> getLhaFileEntries(DirEntry lhaFileEntry, byte[] lhaData) throws CbmException {
		lhaFileEntry.getChildList().clear();
		File tempFile = null;
		LhaFile lf = null;
		try {
			if (lhaData != null) {
				tempFile = writeTempLhaFile(lhaData);
				lf = new LhaFile(tempFile);
			} else {
				lf = new LhaFile(lhaFileEntry.getFile());
			}
			int fileNum = 2;
			for (LhaHeader hdr : lf.getEntries()) {
				lhaFileEntry.getChildList().add(new DirEntry(lhaFileEntry.getFile(), hdr, fileNum++, lhaFileEntry));
			}
			return lhaFileEntry.getChildList();
		} catch (Exception ex ) {
			throw new CbmException(ERR_LHA_READ_ERROR + ex.getMessage(), ex);
		} finally {
			try {
				if (lf != null) {
					lf.close();
				}
			} catch (IOException e) {	//NOSONAR
				// Only the headers were read
			}
			if (tempFile != null) {
				deleteTempFile(tempFile);
			}
		}
	}

	/**
	 * Get data from a file within a rar archive.
	 * @param rarFile the rar file
	 * @param rarEntryName the rar entry
	 * @return the bytes
	 * @throws CbmException
	 */
	public static byte[] getRarFileData(File rarFile, String rarEntryName, String password) throws CbmException {
		try (var out = new ByteArrayOutputStream()) {
			getRarFileData(rarFile, rarEntryName, password, out);
			return out.toByteArray();
		} catch (Exception ex ) {
			throw new CbmException(ERR_RAR_READ_ERROR + ex.getMessage(), ex);
		}
	}
	
	/**
	 * Get data from a file within a rar archive.
	 * @param rarFile the rar file
	 * @param rarEntryName the name of the rar entry
	 * @param password the rar password or null if no password
	 * @param bos the output stream to write the data to
	 * @throws CbmException
	 */
	public static void getRarFileData(File rarFile, String rarEntryName, String password, OutputStream bos) throws CbmException {
		try (var ris = new FileInputStream(rarFile)) {
			getRarFileData(ris, rarEntryName, password, bos);
			if (!isEmpty(password)) {
				archivePasswordMap.put(rarFile.getAbsolutePath(), password);
			}
		} catch (Exception e) {
			if (!isEmpty(password) && isPasswordFailure(e)) {
				// So the user is asked again the next time
				archivePasswordMap.remove(rarFile.getAbsolutePath(), password);
			}
			throw new CbmException(ERR_RAR_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * @return true when the exception, or what caused it, is from the check of the password. A CRC error is a damaged
	 * file, as a remembered password is one which worked.
	 */
	static boolean isPasswordFailure(Throwable error) {
		for (var e = error; e != null; e = e.getCause()) {
			if (e instanceof WrongPasswordException) {
				return true;
			}
		}
		return false;
	}

	public static byte[] getDataFromRarFileEntry(byte[] rarData, String rarEntryName, String password) throws CbmException {
		var baos = new ByteArrayOutputStream();
		getRarFileData(new ByteArrayInputStream(rarData), rarEntryName, password, baos);
		return baos.toByteArray();
	}

	public static void getRarFileData(InputStream rarStream, String rarEntryName, String password, OutputStream bos) throws CbmException {
		try (var rf = new Archive(rarStream, password)) {			
			var normalizedName = rarEntryName.replace('\\', '/');
			for (var fh : rf.getFileHeaders()) {
				var storedName = fh.getFileName().replace('\\', '/');
				if (storedName.equals(normalizedName)) {
					// Without the password, the data of an encrypted file can't be read correctly
					if (fh.isEncrypted() && isEmpty(password)) {
						throw new CbmException(ERR_RAR_READ_ERROR + "Password required for " + rarEntryName);
					}
					try (var is = rf.getInputStream(fh)) {
						copyLimited(is, rarEntryName, MAX_ARCHIVE_ENTRY_SIZE, bos);
						return;
					}
				}
			}
			throw new CbmException(ERR_RAR_READ_ERROR + " Failed to find " + rarEntryName);
		} catch (CbmException e) {
			throw e;
		} catch (Exception e) {
			throw new CbmException(ERR_RAR_READ_ERROR + e.getMessage(), e);
		}
	}
	
	public static boolean hasRarPassword(File rarFile) throws CbmException {
		try (var rf = new Archive(rarFile)) {
			return rf.isPasswordProtected();
		} catch (WrongPasswordException e) {
			// A RAR5 archive with encrypted headers can not even be listed without the password
			return true;
		} catch (UnsupportedRarVersionException e) {
			throw new CbmException(ERR_UNSUPPORTED_FORMAT_ERROR + "\n" + e.getClass().getName());
		} catch (Exception e) {
			throw new CbmException(ERR_RAR_READ_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Get file data from a RAR archive
	 * @param rarFile the RAR file
	 * @param entryName the name of the entry within the RAR
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromRarFileEntry(File rarFile, String entryName) throws CbmException {
		return getDataFromRarFileEntry(rarFile, entryName, null);
	}

	/**
	 * Get file data from a RAR archive with password
	 * @param rarFile the RAR file
	 * @param entryName the name of the entry within the RAR
	 * @param password the password (or null)
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromRarFileEntry(File rarFile, String entryName, String password) throws CbmException {
		var baos = new java.io.ByteArrayOutputStream();
		getRarFileData(rarFile, entryName, password, baos);
		return baos.toByteArray();
	}

	/**
	 * Get file data from a RAR archive from DirEntry (supports in-memory data)
	 * @param rarEntry the DirEntry of the RAR file
	 * @param entryName the name of the entry within the RAR
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromRarFileEntry(DirEntry rarEntry, String entryName) throws CbmException {
		return getDataFromRarFileEntry(rarEntry, entryName, null);
	}

	/**
	 * Get file data from a RAR archive from DirEntry (supports in-memory data)
	 * @param rarEntry the DirEntry of the RAR file
	 * @param entryName the name of the entry within the RAR
	 * @param password the password (or null)
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromRarFileEntry(DirEntry rarEntry, String entryName, String password) throws CbmException {
		if (rarEntry.getArchiveData() != null) {
			return getDataFromRarFileEntry(rarEntry.getArchiveData(), entryName, password);
		}
		return getDataFromRarFileEntry(rarEntry.getFile(), entryName, password);
	}
	
	/**
	 * Get file data from an LHA archive
	 * @param lhaFile the LHA file
	 * @param entryName the name of the entry within the LHA
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromLhaFileEntry(File lhaFile, String entryName) throws CbmException {
		return getLhaFileData(lhaFile, entryName);
	}

	/**
	 * Get file data from an LHA archive from DirEntry (supports in-memory data)
	 * @param lhaEntry the DirEntry of the LHA file
	 * @param entryName the name of the entry within the LHA
	 * @return the file data
	 * @throws CbmException on errors
	 */
	public static byte[] getDataFromLhaFileEntry(DirEntry lhaEntry, String entryName) throws CbmException {
		if (lhaEntry.getArchiveData() != null) {
			return getDataFromLhaFileEntryFromByteArray(lhaEntry.getArchiveData(), entryName);
		}
		return getDataFromLhaFileEntry(lhaEntry.getFile(), entryName);
	}

	/**
	 * Write LHA data to a temporary file, as the LHA reader only reads files. Each gets a file of its own, so that
	 * archives with the same name can be read at the same time.
	 * @param lhaData the LHA archive
	 * @return the file, which the caller deletes
	 * @throws IOException when the file could not be written
	 */
	private static File writeTempLhaFile(byte[] lhaData) throws IOException {
		var tempDir = new File(System.getProperty("java.io.tmpdir"), DROID64);
		tempDir.mkdirs();
		var tempFile = File.createTempFile(DROID64 + '_', ".lha", tempDir);
		java.nio.file.Files.write(tempFile.toPath(), lhaData);
		return tempFile;
	}

	/**
	 * Delete a temporary file. When it can't be deleted now, it is deleted at exit: the data, or the error from
	 * reading it, matters more.
	 */
	private static void deleteTempFile(File tempFile) {
		try {
			java.nio.file.Files.delete(tempFile.toPath());
		} catch (IOException e) {
			tempFile.deleteOnExit();
		}
	}

	/**
	 * Get file data from an LHA archive from byte array
	 * @param lhaData the LHA file data as byte array
	 * @param entryName the name of the entry within the LHA
	 * @return the file data
	 * @throws CbmException on errors
	 */
	private static byte[] getDataFromLhaFileEntryFromByteArray(byte[] lhaData, String entryName) throws CbmException {
		try {
			var tempFile = writeTempLhaFile(lhaData);
			try {
				return getDataFromLhaFileEntry(tempFile, entryName);
			} finally {
				deleteTempFile(tempFile);
			}
		} catch (CbmException e) {
			throw e;
		} catch (Exception ex) {
			throw new CbmException(ERR_LHA_READ_ERROR + ex.getMessage(), ex);
		}
	}

	public static byte[] getLhaFileData(File lhaFile, String lhaEntryName) throws CbmException {
		try (var out = new ByteArrayOutputStream()) {
			getLhaFileData(lhaFile, lhaEntryName, out);
			return out.toByteArray();
		} catch (Exception ex ) {
			throw new CbmException(ERR_LHA_READ_ERROR + ex.getMessage(), ex);
		}
	}
	
	public static void getLhaFileData(File lhaFile, String lhaEntryName, OutputStream out) throws CbmException {
		LhaFile lf = null;
		try {
			lf = new LhaFile(lhaFile);
			var lhaHeader = Arrays.stream(lf.getEntries())
					.filter(h -> h.getPath().equals(lhaEntryName))
					.findFirst();
			if (lhaHeader.isEmpty()) {
				throw new CbmException(ERR_LHA_READ_ERROR + " Failed to find " + lhaEntryName);
			}
			try (var is = lf.getInputStream(lhaHeader.get())) {
				copyLimited(is, lhaEntryName, MAX_ARCHIVE_ENTRY_SIZE, out);
			}
		} catch (CbmException ex) {
			throw ex;
		} catch (Exception ex ) {
			throw new CbmException(ERR_LHA_READ_ERROR + ex.getMessage(), ex);
		} finally {
			try {
				if (lf != null) {
					lf.close();
				}
			} catch (IOException e) {	//NOSONAR
				// The data was already read
			}
		}
	}

	public static byte[] getZipFileData(File zipFile, String entryName) throws CbmException {
		try (var out = new ByteArrayOutputStream()) {
			getZipFileData(zipFile, entryName, out);
			return out.toByteArray();
		} catch (Exception ex ) {
			throw new CbmException(ERR_LHA_READ_ERROR + ex.getMessage(), ex);
		}
	}

	public static void getZipFileData(File zipFile, String entryName, OutputStream bos) throws CbmException {
		try (var zf = openZipFile(zipFile)) {
			var entry = zf.getEntry(entryName);
			if (entry != null) {
				try (var zin = zf.getInputStream(entry)) {
					copyLimited(zin, entryName, MAX_ARCHIVE_ENTRY_SIZE, bos);
				}				
			} else {
				throw new CbmException(ERR_ZIP_READ_ERROR + " Failed to find " + entryName);
			}
		} catch (IOException ex) {
			throw new CbmException(ERR_ZIP_READ_ERROR + ex.getMessage(), ex);
		}		
	}
	
	/**
	 * Get the extension of a file name: from its last dot. A dot at the start, like in .bashrc, begins a hidden
	 * file's name, not an extension.
	 * @param str the string to check
	 * @param defaultValue the default value to return if no extension was found
	 * @return the file name extension, with its dot
	 */
	public static String getExtension(String str, String defaultValue) {
		if (str == null) {
			return defaultValue;
		}
		int dot = str.lastIndexOf('.');
		return dot > 0 ? str.substring(dot) : defaultValue;
	}
	
	/**
	 * Create a new zip file with one entry.
	 * @param file the zip file to be created
	 * @param entryName the name of the entry in the zip file
	 * @param data the bytes to be written for entryName into the zip file
	 * @throws CbmException in case of zip errors
	 */
	public static void createNewZipFile(File file, String entryName, byte[] data) throws CbmException {
		try (	var zos = new ZipOutputStream(new FileOutputStream(file));
				var in = new ByteArrayInputStream(data)) {
			var zipEntry = new ZipEntry(entryName);
			zos.putNextEntry(zipEntry);
			var buffer = new byte[1024];
			int len;
			while ((len = in.read(buffer)) > 0) {
				zos.write(buffer, 0, len);
			}
			zos.closeEntry();
		} catch (IOException e) {
			throw new CbmException(ERR_ZIP_WRITE_ERROR + e.getMessage(), e);
		}
	}

	/**
	 * Extract data from an entry in a Zip file.
	 *
	 * @param zipFile
	 *            the zip file
	 * @param dirEntry
	 *            zip file directory entry to extract
	 * @return file data in a byte[].
	 * @throws CbmException
	 *             when error
	 */
	public static byte[] getZipFileData(File zipFile, DirEntry dirEntry) throws CbmException {
		 return getZipFileData(zipFile, dirEntry.getName());
	}

	public static void getZipFileData(File zipFile, DirEntry dirEntry, OutputStream out) throws CbmException {
		 getZipFileData(zipFile, dirEntry.getName(), out);
	}
	
	/**
	 * Extract data from an entry in a Lha file.
	 *
	 * @param lhaFile
	 *            the lha file
	 * @param dirEntry
	 *            lha file directory entry to extract
	 * @return file data in a byte[].
	 * @throws CbmException
	 *             when error
	 */	
	public static byte[] getLhaFileData(File lhaFile, DirEntry entry) throws CbmException {
		 return getLhaFileData(lhaFile, entry.getLongName());
	}

	public static void getLhaFileData(File lhaFile, DirEntry entry, OutputStream out) throws CbmException {
		 getLhaFileData(lhaFile, entry.getLongName(), out);
	}
	
	/**
	 * Extract data from an entry in a Rar file.
	 *
	 * @param rarFile
	 *            the rar file
	 * @param dirEntry
	 *            rar file directory entry to extract
	 * @return file data in a byte[].
	 * @throws CbmException
	 *             when error
	 */	
	public static byte[] getRarFileData(File rarFile, DirEntry entry, String password) throws CbmException {
		return getRarFileData(rarFile, entry.getLongName(), password);
	}

	public static void getRarFileData(File rarFile, DirEntry entry, String password, OutputStream out) throws CbmException {
		 getRarFileData(rarFile, entry.getLongName(), password, out);
	}
	
	/**
	 * @param file
	 *            file to check
	 * @return true if file seems to be gzipped.
	 * @throws CbmException
	 *             if error
	 */
	public static boolean isGZipped(File file) throws CbmException {
		if (!file.isFile()) {
			return false;
		}
		try (var raf = new RandomAccessFile(file, "r")) {
			return GZIPInputStream.GZIP_MAGIC == (raf.read() & 0xff | ((raf.read() << 8) & 0xff00));
		} catch (IOException e) {
			throw new CbmException("Failed to open zip header. " + e.getMessage(), e);
		}
	}

	/**
	 * Calculate MD5 checksum on data.
	 *
	 * @param data
	 *            the bytes
	 * @return string with MD5 checksum
	 * @throws CbmException when failure
	 */
	public static String calcMd5Checksum(byte[] data) throws CbmException {
		try {
			var digest = MessageDigest.getInstance("MD5").digest(data);
			var buf = new StringBuilder();
			for (byte b : digest) {
				buf.append(HEX[(b) & 0xff]);
			}
			return buf.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new CbmException("Failed to get MD5", e);
		}
	}

	/**
	 * Convert an 32 bit int to a hexadecimal string with leading zeroes (unlike
	 * Integer.tohexString())
	 *
	 * @param i
	 *            the number
	 * @return String
	 * @see Integer#toHexString(int)
	 */
	public static String getIntHexString(int i) {
		return HEX[i >>> 24 & 0xff] + HEX[i >>> 16 & 0xff] + HEX[i >>> 8 & 0xff] + HEX[i & 0xff];
	}

	/**
	 * Convert the lowest byte in integer to a two character hex string.
	 *
	 * @param num
	 *            the integer
	 * @return string
	 */
	public static String getByteString(int num) {
		return HEX[num & 0xff];
	}

	public static String getByteStringUpperCase(int num) {
		return HEX_UPPER[num & 0xff];
	}

	/**
	 * Trim string from whitespace, check if it is null.
	 * @param string the string
	 * @return trimmed string or null if string was null or empty
	 */
	public static String safeTrim(String string) {
		if (string != null) {
			String s = string.trim();
			return s.isEmpty() ? null : s;
		}
		return null;
	}

	/**
	 * @param s the string
	 * @return true if string is null or empty
	 */
	public static boolean isEmpty(String s) {
		return s == null || s.isEmpty();
	}

	/**
	 * @param s the string
	 * @return true if string is null, empty or only whitespace
	 */
	public static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	/**
	 * Round integer to have a value between 0 and 255
	 * @param value to be trimmed
	 * @return the trimmed value
	 */
	public static int trimIntByte(int value) {
		return Math.max(0, Math.min(255, value));
	}

	public static String trimTrailing(String str) {
		if (str == null || str.isEmpty()) {
			return str;
		}
		return str.replaceAll("\\s+$", Utility.EMPTY);
	}

	public static String truncate(String str, int maxLength) {
		if (str == null || str.length() <= maxLength) {
			return str;
		}
		return str.substring(0, maxLength);
	}

	/**
	 * @param data the data
	 * @param pos the index to get value from
	 * @return Get signed byte as int from data[pos]
	 */
	public static int getInt8(byte[] data, int pos) {
		if (data == null || pos >= data.length) {
			return 0;
		} else {
			int n = data[pos] & 0xff;
			return (n & 0x80) != 0 ? n | ~0xff : n;
		}
	}

	/**
	 * Get 16 bit value, with LSB first.
	 * @param data the data
	 * @param pos the index to get value from
	 * @return Get two unsigned bytes as int from data[pos]
	 */
	public static int getInt16(byte[] data, int pos) {
		if (data == null || pos + 1 >= data.length) {
			return 0;
		} else {
			return data[pos] & 0xff | (data[pos + 1] & 0xff) << 8;
		}
	}

	/**
	 * Get 32 bit value with LSB first.
	 * @param data the data
	 * @param pos the index to get value from
	 * @return the 32 bit value
	 */
	public static int getInt32(byte[] data, int pos) {
		return (data[pos] & 0xff) | ((data[pos + 1] & 0xff) << 8) | ((data[pos + 2] & 0xff) << 16) | ((data[pos + 3] & 0xff) << 24);
	}
	
	public static void setInt16(byte[] data, int pos, int value) {
		data[pos] = (byte) (value & 0xff);
		data[pos + 1] = (byte) ((value >>> 8) & 0xff);
	}

	public static void setInt32(byte[] data, int pos, int value) {
		data[pos] = (byte) (value & 0xff);
		data[pos + 1] = (byte) ((value >>> 8) & 0xff);
		data[pos + 2] = (byte) ((value >>> 16) & 0xff);
		data[pos + 3] = (byte) ((value >>> 24) & 0xff);
	}

	/**
	 * Parse integer from string, and return default value if string can't be parsed.
	 * @param string to be parsed
	 * @param defaultValue the default value
	 * @return the parsed value or defaultValue
	 */
	public static int parseInteger(String string, int defaultValue) {
		try {
			return Integer.parseInt(string);
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	/**
	 * Parse integer from hexadecimal string, and return default value if string can't be parsed.
	 * @param string to be parsed
	 * @param defaultValue the default value
	 * @return the parsed value or defaultValue
	 */
	public static int parseHexInteger(String string, int defaultValue) {
		try {
			return Integer.parseInt(string, 16);
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	public static String getString(byte[] data, int pos, int length) {
		var chars = new char[length];
		for (int i=0; i< length; i++) {
			chars[i] = pos + i < data.length ? (char)( data[pos + i] & 0xff) : 0;
		}
		return new String(chars);
	}

	/**
	 * @param data the bytes
	 * @param pos the position of the first byte
	 * @param length the number of bytes
	 * @return the PETSCII bytes with the characters which show them in the C64 font, like the names of files, and
	 * shifted spaces as \u00a0, like the padding of a disk name
	 */
	public static String getCbmString(byte[] data, int pos, int length) {
		var chars = new char[length];
		for (int i = 0; i < length; i++) {
			chars[i] = pos + i < data.length ? getCbmChar(data[pos + i]) : ' ';
		}
		return new String(chars);
	}

	/** @return the character of {@link #getCbmString(byte[], int, int)} for a PETSCII byte */
	private static char getCbmChar(byte b) {
		int c = b & 0xff;
		return c == (BLANK & 0xff) ? '\u00a0' : (char) PETSCII_TABLE[c];
	}

	/**
	 * Write a string, with the characters of {@link #getCbmString(byte[], int, int)}, as PETSCII padded with shifted
	 * spaces. A byte which already shows its character is kept, like $FF for π, which would be written as $DE.
	 * @param data the bytes to write to
	 * @param pos the position of the first byte
	 * @param string the string
	 * @param length the number of bytes
	 */
	public static void setPetsciiPadded(byte[] data, int pos, String string, int length) {
		setPetsciiPadded(data, pos, string, length, BLANK);
	}

	/**
	 * @param padding the byte after the string, like a space in a T64 tape name
	 * @see #setPetsciiPadded(byte[], int, String, int)
	 */
	public static void setPetsciiPadded(byte[] data, int pos, String string, int length, byte padding) {
		var petscii = getPetsciiName(string);
		for (int i = 0; i < length; i++) {
			if (i >= petscii.length) {
				data[pos + i] = padding;
			} else if (getCbmChar(data[pos + i]) != string.charAt(i)) {
				data[pos + i] = petscii[i];
			}
		}
	}

	/**
	 * Set string into bytes, if string is shorter than length, then pad it with 0xA0 (blank)
	 * @param data the byes to insert string into
	 * @param pos the position to start writing at
	 * @param string the string
	 * @param length the length of the string
	 */
	public static void setPaddedString(byte[] data, int pos, String string, int length) {
		for (int i=0; i < length; i++) {
			data[pos + i] = i < string.length() ? (byte) string.charAt(i) : BLANK;
		}
	}

	/**
	 * Set string into bytes,
	 * @param data the byes to insert string into
	 * @param pos the position to start writing at
	 * @param string the string
	 */
	public static void setString(byte[] data, int pos, String string) {
		if (string == null) {
			return;
		}
		for (int i=0; i < string.length(); i++) {
			data[pos + i] = (byte) string.charAt(i);
		}
	}

	/**
	 * Copy bytes from short[] to byte[].
	 * @param fromData the short[] to copy from
	 * @param toData the byte[] to copy to
	 * @param fromPos start reading at this position in fromData
	 * @param toPos start writing to this position in toData
	 * @param length the number of bytes to copy
	 */
	public static void copyBytes(short[] fromData, byte[] toData, int fromPos, int toPos, int length) {
		for (int i = 0; i < length; i++) {
			toData[toPos + i] = (byte) (fromData[fromPos + i] & 0xff);
		}
	}

	/**
	 * Copy bytes from byte[] to byte[].
	 * @param fromData the byte[] to copy from
	 * @param toData the byte[] to copy to
	 * @param fromPos start reading at this position in fromData
	 * @param toPos start writing to this position in toData
	 * @param length the number of bytes to copy
	 */
	public static void copyBytes(byte[] fromData, byte[] toData, int fromPos, int toPos, int length) {
		for (int i = 0; i < length; i++) {
			toData[toPos + i] = fromData[fromPos + i];
		}
	}

	public static String getHostName() {
		if (hostName != null) {
			return hostName;
		}
		var env = System.getenv();
		if (env.containsKey("COMPUTERNAME")) {
			hostName = env.get("COMPUTERNAME");
		}
		if (hostName == null && env.containsKey("HOSTNAME")) {
			hostName = env.get("HOSTNAME");
		}
		if (hostName == null) {
			try {
				hostName = InetAddress.getLocalHost().getHostName();
			} catch (UnknownHostException e) {	//NOSONAR
				return null;
			}
		}
		return hostName;
	}

	public static String getTrimmedString(byte[] data, int pos, int length) {
		var tmp = new byte[length];
		for (int i = 0; i < length; i++) {
			byte b = data[pos+i];
			tmp[i] = b == -96 ? 32 : b;
		}
		return new String(tmp, StandardCharsets.ISO_8859_1).trim();
	}

	/**
	 * Get PC filename from a CbmFile.
	 * @param cbmFile the CBM file
	 * @return the PC filename
	 */
	public static String pcFilename(CbmFile cbmFile) {
		if (cbmFile instanceof CpmFile) {
			return ((CpmFile)cbmFile).getCpmNameAndExt();
		} else if (cbmFile instanceof AdfFile) {
			// Amiga files have no file type
			return getAmigaPcFilename(cbmFile.getName());
		} else {
			return pcFilename(cbmFile, cbmFile.getFileType().name().toLowerCase());
		}
	}

	/**
	 * @param name the name of a file on the Amiga
	 * @return the name with its case, with an underscore for each character which a file name can't have on
	 * Windows or Unix, like : or *
	 */
	static String getAmigaPcFilename(String name) {
		var fileName = name == null ? EMPTY : name.replaceAll("[<>:\"/\\|?*\\x00-\\x1f]", "_");
		return fileName.isEmpty() || ".".equals(fileName) || "..".equals(fileName) ? "_" + fileName : fileName;
	}

	/**
	 * @param cbmFile the file
	 * @param extension the file name extension, without the dot
	 * @return the name of the file in lower case, with an underscore for each character a PC file name can't have,
	 * and the extension
	 */
	public static String pcFilename(CbmFile cbmFile, String extension) {
		if (cbmFile instanceof AdfFile) {
			return getAmigaPcFilename(cbmFile.getName()) + '.' + extension;
		}
		var fileName = cbmFile.getName().toLowerCase();
		for (int i = 0; i < fileName.length(); i++) {
			if (VALID_CBM_PC_CHARS.indexOf(fileName.charAt(i)) == -1) {
				fileName = fileName.substring(0, i) + '_' + fileName.substring(i + 1, fileName.length());
			}
		}
		return fileName + '.' + extension;
	}

	/**
	 * Convert a PC filename to a proper CBM filename.<BR>
	 * @param orgName orgName
	 * @param maxLength max length
	 * @return the CBM filename
	 */
	public static String cbmFileName(String orgName, int maxLength) {
		var fileName = new char[maxLength];
		int out = 0;
		for (int i=0; orgName != null && i < maxLength && i < orgName.length(); i++) {
			char c = Character.toUpperCase(orgName.charAt(i));
			if (VALID_PC_CBM_CHARS.indexOf(c) >= 0) {
				fileName[out++] = c;
			}
		}
		return new String(Arrays.copyOfRange(fileName, 0, out));
	}

	/**
	 * Create string using 7-bit characters.
	 * @param data the data
	 * @param pos position of first byte
	 * @param len number of bytes
	 * @return String
	 */
	public static String getCpmString(byte[] data, int pos, int len) {
		var string = new char[len];
		for (int i=0; i<len; i++) {
			string[i] = (char) (data[pos + i] & 0x7f);
		}
		return new String(string);
	}

	/**
	 * Load a text file within the jar file into a string.
	 * @param resourceFile name of the resource file to load
	 * @return String
	 */
	public static String getResource(String resourceFile) {
		try (var in = Setting.class.getResourceAsStream(resourceFile); var scanner = new Scanner(in, StandardCharsets.UTF_8)) {
			return scanner.useDelimiter("\\Z").next();
		} catch (Exception e) {	//NOSONAR
			return "Failed to read " + resourceFile + " resource: \n"+e.getMessage();
		}
	}

	/**
	 * @param data the bytes
	 * @return string with traditional hexdump. 16 bytes per row. offset first and ASCII at end.
	 */
	public static String hexDump(byte[] data) {
		if (data == null) {
			return "null";
		}
		var buf = new StringBuilder();
		var asc = new char[16];
		for (int i = 0; i<data.length; i++) {
			if (i % 16 == 0) {
				if (i > 0) {
					buf.append("  ").append(asc).append('\n');
				}
				buf.append(getIntHexString(i)).append(": ");
			}
			int c = data[i]&0xff;
			buf.append(' ').append(HEX[c]);
			if (c >= 0x20 && c < 0x7f) {
				asc[i % 16] = (char) c;
			} else {
				asc[i % 16] = '.';
			}
		}
		if ((data.length - 1) % 16 > 0) {
			buf.append("  ").append(asc);
		}
		return buf.toString();
	}

	/**
	 * @param bytes the bytes
	 * @return string with the bytes as space separated hexdecimals on one single line
	 */
	public static String hexDumpData(byte[] bytes) {
		return bytes != null ? IntStream.range(0, bytes.length).mapToObj(a -> getByteString(bytes[a])).collect(Collectors.joining(" ")) : "";
	}

	/**
	 * @param bytes the bytes
	 * @return string with the bytes encoded as Base64
	 */
	public static String base64(byte[] bytes) {
		return Base64.getEncoder().encodeToString(bytes);
	}
	
	/**
	 * Sort array of files
	 * @param files the array of files
	 * @return returns the modified array of files
	 */
	public static File[] sortFiles(File[] files) {
		Arrays.sort(files, (a, b) -> {
			if (a.isDirectory() && !b.isDirectory()) {
				return -1;
			} else if (!a.isDirectory() && b.isDirectory()) {
				return 1;
			}
			return a.getName().compareToIgnoreCase(b.getName());
		});
		return files;
	}

	public static String rinseCtrlChars(String str) {
		if (str == null || str.isEmpty()) {
			return str;
		}
		return str.replaceAll("[^\\x20-\\x7F\\xA0-\\xFF]", "");
	}

	/**
	 * @param petscii a PETSCII code
	 * @return the character which shows it in the C64 font, or '.' for a control code, which has no character
	 */
	public static char getCbmFontChar(int petscii) {
		int c = petscii & 0xff;
		if (c < 0x20 || c >= 0x80 && c < 0xa0) {
			return '.';
		}
		return (char) PETSCII_TABLE[c];
	}

	/**
	 * Map a name, with the characters which {@link #PETSCII_TABLE} shows PETSCII with, back to PETSCII. The
	 * characters of the shifted letters and of $60-$7F, like π, are $C0-$DF, which the table maps to them too.
	 * @param name the name
	 * @return the PETSCII code of each character, or ? for a character which no PETSCII code shows
	 */
	public static byte[] getPetsciiName(String name) {
		var bytes = new byte[name.length()];
		for (int i = 0; i < bytes.length; i++) {
			char c = name.charAt(i);
			if (c >= 0x20 && c < 0x60 || c >= 0xa0 && c < 0xc0) {
				bytes[i] = (byte) c;
			} else if (c >= 0x60 && c < 0x80) {
				bytes[i] = (byte) (c + 0x60);
			} else {
				bytes[i] = '?';
			}
		}
		return bytes;
	}

	/**
	 * Map a typed character to PETSCII like the C64 keyboard in its upper case and graphics mode: a letter is the
	 * letter, and a shifted letter is the graphic character of the key. £, ^ (↑) and _ (←) are the keys of those
	 * characters.
	 * @param c the typed character
	 * @return the PETSCII code, or -1 when no key gives it
	 */
	public static int getPetsciiOfTyped(char c) {
		if (c >= 'a' && c <= 'z') {
			return c - 'a' + 0x41;
		} else if (c >= 'A' && c <= 'Z') {
			return c - 'A' + 0xc1;
		} else if (c >= 0x20 && c <= 0x40 || c == '[' || c == ']') {
			return c;
		}
		switch (c) {
		case '\u00a3':
			return 0x5c;
		case '^':
		case '\u2191':
			return 0x5e;
		case '_':
		case '\u2190':
			return 0x5f;
		case '\u03c0':
			return 0xff;
		default:
			return -1;
		}
	}

	/**
	 * Get String starting at <code>start</code> and ending at <code>end</code>.
	 * @param data the bytes
	 * @param start start index
	 * @param end end index
	 * @return String
	 * @throws ParseException if start or end not within data or if start &gt; end.
	 */
	public static String getPetsciiString(byte[] data, int start, int end) throws ParseException {
		if (start < 0 || end > data.length || start > end) {
			throw new ParseException("Failed to get string.\n", start);
		}
		var buf = new StringBuilder();
		for (int i = start; i < end; i++) {
			int c = data[i] & 0xff;
			if (c != (Utility.BLANK & 0xff)) {
				buf.append((char)(Utility.PETSCII_TABLE[c]));
			}
		}
		return buf.toString();
	}

	/**
	 * @param str test string
	 * @param starters strings to check
	 * @return true when str starts with one of the strings in starters
	 */
	public static boolean stringStartsWith(String str, String...starters) {
		if (isEmpty(str) || starters == null ||  starters.length < 1) {
			return false;
		}
		for (var s : starters) {
			if (!isEmpty(s) && str.startsWith(s)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * @param <T> the type of the list
	 * @param list the list
	 * @param index the index
	 * @return item at index from list if list is not null and list has the size, else return null
	 */
	public static <T> T getListItem(List<T> list, int index) {
		return index >= 0 && list != null && index < list.size() ? list.get(index) : null;
	}

	/**
	 * @param <T> the type of the list
	 * @param list the list
	 * @param index the index
	 * @param value the value of type T to set
	 * @return the list
	 */
	public static <T> List<T> setListItem(List<T> list, int index, T value) {
		if (index >= 0 && list != null) {
			for (int i = list.size(); i <= index; i++) {
				list.add(null);
			}
			list.set(index, value);
		}
		return list;
	}

	public static <T> List<T> joinLists(List<T> list1, List<T> list2) {
		var list = new ArrayList<T>();
		list.addAll(list1);
		list.addAll(list2);
		return list;
	}

	/**
	 * Get message property
	 * @param key name of property
	 * @return the message, or the key of the property could not be found.
	 */
	public static String getMessage(String key) {
		try {
			return RESOURCE_BUNDLE.getString(String.valueOf(key));
		} catch (MissingResourceException e) {
			return key;
		}
	}

	public static String getMessage(String key, Object...args) {
		try {
			return MessageFormat.format(RESOURCE_BUNDLE.getString(key), args);
		} catch (MissingResourceException e) {
			return key;
		}
	}

	@SafeVarargs
	public static <T> List<T> makeList(T...items) {
		var list = new ArrayList<T>();
		if (items != null) {
			return Arrays.asList(items);
		}
		return list;
	}

	public static <T> List<T> cloneList(Collection<T> collection) {
		var list = new ArrayList<T>();
		if (collection != null) {
			collection.forEach(list::add);
		}
		return list;
	}

	public static String repeat(String s, int count) {
		if (count == 1 || isEmpty(s)) {
			return s;
		}
		var b = new StringBuilder(s.length() * count);
		for (int i = 0; i < count; i++) {
			b.append(s);
		}
		return b.toString();
	}

	@SafeVarargs
	public static <T> boolean isOneOf(T straw, T... haystack) {
		if (haystack != null) {
			for (T s : haystack) {
				if (s == straw || s != null && s.equals(straw)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Format a Date and into a ISO string
	 * @param date
	 * @return the string
	 */
	public static String formatAsISO(Date date) {
		return date.toInstant().atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
	}

	/**
	 * Parse a string with an ISO date into a Date
	 * @param isoDate
	 * @return the Date
	 */
	public static Date parseISO(String isoDate) {
		return Date.from( OffsetDateTime.parse (isoDate).toInstant());
	}
	
	/**
	 * Get parent entries for the specified file
	 * @param <T> The type of list to return
	 * @param file the leave file to start recursing from to find the root folder.
	 * @param mapper the mapping function for converting File to something else or just pass {@link Function#identity()}.
	 * @return List of parent entries and the file itself last
	 */
	public static <T> List<T> getParents(File file, Function<File, T> mapper) {
		var parents = Optional.ofNullable(file.getParentFile())
				.map(a -> getParents(a, mapper))
				.orElse(new ArrayList<>());
		parents.add(mapper.apply(file));
		return parents;
	}	
}
