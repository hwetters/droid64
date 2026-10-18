package droid64.api;

import java.util.List;

import droid64.d64.DiskImageType;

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
 * A listing returned by the API: details about what is listed, like the disk name of a disk image, and its files.
 */
public class Listing {

	private final String name;
	private final String path;
	private final String label;
	private final String type;
	private final Long size;
	private final String diskId;
	private final Capabilities capabilities;
	private final List<ListEntry> files;

	/** What can be changed in what is listed. Listing and reading files always works. */
	public enum Capabilities {
		/** Files can be added, renamed and removed. */
		FULL(true, true, true),
		/** Files can be added and renamed, but not removed, as in T64 images. */
		PARTIAL(true, true, false),
		/** Nothing can be changed: archives, directories, nested images and read only image formats. */
		READONLY(false, false, false);

		public final boolean add;
		public final boolean rename;
		public final boolean remove;

		Capabilities(boolean add, boolean rename, boolean remove) {
			this.add = add;
			this.rename = rename;
			this.remove = remove;
		}

		/**
		 * @param type an image type
		 * @return what can be changed in images of the type, when they aren't within an archive or another image
		 */
		public static Capabilities of(DiskImageType type) {
			if (type.isReadonly() && !type.isCpm() && !type.isAmiga() && !type.isFat()) {
				// Like LNX images. Files can be added to, renamed in and removed from CP/M, ADF and FAT12 disks.
				return READONLY;
			}
			return type == DiskImageType.T64 ? PARTIAL : FULL;
		}

		/**
		 * @return the capabilities as a JSON object
		 */
		public String toJson() {
			return "{\"support\":" + Json.quote(name().toLowerCase()) + ",\"add\":" + add + ",\"rename\":" + rename + ",\"remove\":" + remove + '}';
		}
	}

	/**
	 * Constructor
	 * @param name the name of the file which was listed, or which the path starts in: the uploaded file, or the file
	 * or directory on the file system. It is the same for a path which continues into archives, images or partitions.
	 * @param path the path within that file, with the names separated by /, or empty for the file itself
	 * @param label the disk name of a disk image or partition, otherwise the name of the archive, folder or directory
	 * @param type the type of disk image, as named by {@link droid64.d64.DiskImageType} (like D64 or D81), the type of archive
	 * (ZIP, RAR or LHA), or DIR for a folder or directory
	 * @param size the size in bytes of the disk image, partition or archive, or null for folders and directories
	 * @param diskId the disk ID of a disk image or partition, or null when there is none
	 * @param capabilities what can be changed
	 * @param files the entries
	 */
	public Listing(String name, String path, String label, String type, Long size, String diskId, Capabilities capabilities, List<ListEntry> files) { // NOSONAR one parameter for each property of the JSON listing
		this.name = name != null ? name : "";
		this.path = path != null ? path : "";
		this.label = label != null ? label : "";
		this.type = type;
		this.size = size;
		this.diskId = diskId != null ? diskId : "";
		this.capabilities = capabilities;
		this.files = files;
	}

	public String getName() {
		return name;
	}

	public String getPath() {
		return path;
	}

	public String getLabel() {
		return label;
	}

	public String getType() {
		return type;
	}

	public Long getSize() {
		return size;
	}

	public String getDiskId() {
		return diskId;
	}

	public Capabilities getCapabilities() {
		return capabilities;
	}

	public List<ListEntry> getFiles() {
		return files;
	}

	/**
	 * @return the listing as a JSON object. An unknown size is left out.
	 */
	public String toJson() {
		var sb = new StringBuilder("{\"name\":").append(Json.quote(name)).append(",\"path\":")
				.append(Json.quote(path)).append(",\"label\":").append(Json.quote(label))
				.append(",\"type\":").append(Json.quote(type));
		if (size != null) {
			sb.append(",\"size\":").append(size);
		}
		sb.append(",\"diskid\":").append(Json.quote(diskId)).append(",\"capabilities\":").append(capabilities.toJson()).append(",\"files\":");
		return sb.append(Json.toJson(files)).append('}').toString();
	}
}
