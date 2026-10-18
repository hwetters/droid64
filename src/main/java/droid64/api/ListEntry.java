package droid64.api;

import java.util.List;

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
 * One entry in a listing returned by the API.
 */
public class ListEntry {

	private final String name;
	private final String type;
	private final Long size;
	private final Integer blocks;
	private final Integer loadAddress;
	private final boolean container;
	private final String md5sum;
	/** The container which keeps all of the file, like cvt for a GEOS file, or null */
	private String format;
	/** The record length of a REL file, or null */
	private Integer recordLength;
	/** In a recursive listing, the type of what a container is when it is listed, like D64 or ZIP, or null */
	private String contentType;
	/** In a recursive listing, the entries of a container, or null */
	private List<ListEntry> files;
	/** In a recursive listing, why a container couldn't be listed, or null */
	private String error;

	/**
	 * Constructor
	 * @param name the name, which is also the path segment used to reach the entry
	 * @param type the type, like DIR or FILE, or the file type within a disk image (PRG, SEQ, CBM etc)
	 * @param size the size in bytes, or null when not known
	 * @param blocks the size in blocks for files in disk images, otherwise null
	 * @param loadAddress the load address of a program file in a Commodore disk or tape image, otherwise null
	 * @param container true when the entry can be listed itself (folder, partition, archive or disk image)
	 * @param md5sum the MD5 checksum of the data of a file, as hex digits. Empty for folders, partitions and directories,
	 * and when the data could not be read.
	 */
	public ListEntry(String name, String type, Long size, Integer blocks, Integer loadAddress, boolean container, String md5sum) {
		this.name = name;
		this.type = type;
		this.size = size;
		this.blocks = blocks;
		this.loadAddress = loadAddress;
		this.container = container;
		this.md5sum = md5sum != null ? md5sum : "";
	}

	public String getName() {
		return name;
	}

	public String getType() {
		return type;
	}

	public Long getSize() {
		return size;
	}

	public Integer getBlocks() {
		return blocks;
	}

	/**
	 * @return the load address, or null when there is none
	 */
	public Integer getLoadAddress() {
		return loadAddress;
	}

	public boolean isContainer() {
		return container;
	}

	public String getMd5sum() {
		return md5sum;
	}

	/**
	 * Set what a file in a disk image has besides its data.
	 * @param format the container which keeps all of the file when it is read with it: cvt for a GEOS file, with its
	 * info block and VLIR records, or r00 for a REL file, with its record length. Null for other files.
	 * @param recordLength the record length of a REL file, otherwise null
	 * @return this entry
	 */
	public ListEntry setExport(String format, Integer recordLength) {
		this.format = format;
		this.recordLength = recordLength;
		return this;
	}

	/**
	 * @return the container which keeps all of the file, like cvt for a GEOS file or r00 for a REL file, or null
	 */
	public String getFormat() {
		return format;
	}

	/**
	 * @return the record length of a REL file, or null
	 */
	public Integer getRecordLength() {
		return recordLength;
	}

	/**
	 * Set what a container has, in a recursive listing.
	 * @param contentType the type of the container when it is listed, like D64, ZIP or DIR
	 * @param files its entries
	 * @return this entry
	 */
	public ListEntry setContents(String contentType, List<ListEntry> files) {
		this.contentType = contentType;
		this.files = files;
		return this;
	}

	/**
	 * @param error why a container couldn't be listed, in a recursive listing, like an encrypted archive without the
	 * password
	 * @return this entry
	 */
	public ListEntry setError(String error) {
		this.error = error;
		return this;
	}

	/** @return the type of a container when it is listed, like D64, in a recursive listing, or null */
	public String getContentType() {
		return contentType;
	}

	/** @return the entries of a container, in a recursive listing, or null */
	public List<ListEntry> getFiles() {
		return files;
	}

	/** @return why a container couldn't be listed, in a recursive listing, or null */
	public String getError() {
		return error;
	}

	/**
	 * @return the entry as a JSON object. Unknown sizes, and the format and record length of files without them, are
	 * left out.
	 */
	public String toJson() {
		var sb = new StringBuilder("{\"name\":").append(Json.quote(name)).append(",\"type\":").append(Json.quote(type));
		if (size != null) {
			sb.append(",\"size\":").append(size);
		}
		if (blocks != null) {
			sb.append(",\"blocks\":").append(blocks);
		}
		// Load addresses are written in hex, as on the C64. Empty when there is none.
		sb.append(",\"loadaddress\":").append(Json.quote(loadAddress != null ? String.format("%04x", loadAddress) : ""));
		if (recordLength != null) {
			sb.append(",\"recordlength\":").append(recordLength);
		}
		if (format != null) {
			sb.append(",\"format\":").append(Json.quote(format));
		}
		sb.append(",\"container\":").append(container).append(",\"md5sum\":").append(Json.quote(md5sum));
		if (contentType != null) {
			sb.append(",\"contenttype\":").append(Json.quote(contentType));
		}
		if (files != null) {
			sb.append(",\"files\":").append(Json.toJson(files));
		}
		if (error != null) {
			sb.append(",\"error\":").append(Json.quote(error));
		}
		return sb.append('}').toString();
	}
}
