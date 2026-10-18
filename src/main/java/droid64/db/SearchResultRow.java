package droid64.db;

import java.io.Serializable;

import droid64.d64.DiskImageType;

/**
 * Class to keep one row returned from the search query.
 * @author Henrik
 */
public class SearchResultRow implements Serializable {

	private static final long serialVersionUID = 1L;
	private String path;
	private String disk;
	private String label;
	private String file;
	private String type;
	private Integer size;
	private String hostName;
	private DiskImageType imageType;

	/**
	 * @param disk the disk image
	 * @param file the file in it which was found
	 */
	public SearchResultRow(Disk disk, DiskFile file) {
		this.path = disk.getFilePath();
		this.disk = disk.getFileName();
		this.label = disk.getLabel();
		this.file = file.getName();
		this.type = file.getFileTypeString();
		this.size = Integer.valueOf(file.getSize());
		this.hostName = disk.getHostName();
		this.imageType = disk.getImageType();
	}

	public String getPath() {
		return path;
	}

	public void setPath(String path) {
		this.path = path;
	}

	public String getDisk() {
		return disk;
	}

	public void setDisk(String disk) {
		this.disk = disk;
	}

	public String getFile() {
		return file;
	}

	public void setFile(String file) {
		this.file = file;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public Integer getSize() {
		return size;
	}

	public void setSize(Integer size) {
		this.size = size;
	}

	public String getLabel() {
		return label;
	}

	public void setLabel(String label) {
		this.label = label;
	}

	public String getHostName() {
		return hostName;
	}

	public void setHostName(String hostName) {
		this.hostName = hostName;
	}

	public DiskImageType getImageType() {
		return imageType;
	}

	public void setImageType(DiskImageType imageType) {
		this.imageType = imageType;
	}

	@Override
	public String toString() {
		return new StringBuilder()
		.append("SearchResultRow[")
		.append(" .path=").append(path)
		.append(" .disk=").append(disk)
		.append(" .label=").append(label)
		.append(" .file=").append(file)
		.append(" .type=").append(type)
		.append(" .size=").append(size)
		.append(" .hostName=").append(hostName)
		.append(" .imageType=").append(imageType)
		.append(']').toString();
	}
}
