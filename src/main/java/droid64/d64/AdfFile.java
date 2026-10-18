package droid64.d64;

import java.util.ArrayList;
import java.util.List;

import droid64.d64.ADF.EntryType;

/**<pre style='font-family:sans-serif;'>
 * Created on 21.12.2025
 *
 *   droiD64 - A graphical file manager for D64 files
 *   Copyright (C) 2025 Henrik Wetterstrom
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
 */
public class AdfFile extends CbmFile implements Comparable<CbmFile> {

	private static final long serialVersionUID = 1L;
	private AdfFile parent;
	private final List<AdfFile> childList = new ArrayList<>();
	private String path;
	private ADF.EntryType entryType;
	/** The protection bits of the header block, or -1 when the entry has none, like a partition */
	private int protection = -1;
	/** The file system of a partition, like DOS1 */
	private String fileSystem;
	/** The date of the last change, as AmigaDOS stores it: days since 1978, minutes and ticks, or null */
	private int[] date;
	/** The comment of a file or directory, or null */
	private String comment;
	
	/**
	 * Constructor
	 */
	public AdfFile() {
		super();
		this.parent = null;
		this.entryType = EntryType.UNKNOWN;
	}
	
	/**
	 * Constructor
	 * @param that the entry to clone
	 */
	public AdfFile(AdfFile that) {
		super(that);
		this.parent = that.parent;
		this.path = that.path;
		this.entryType = that.entryType;
		this.protection = that.protection;
		this.fileSystem = that.fileSystem;
		this.date = that.date != null ? that.date.clone() : null;
		this.comment = that.comment;
	}

	/** @return the date of the last change: days since 1 January 1978, minutes, and ticks of 1/50 s, or null */
	public int[] getDate() {
		return date != null ? date.clone() : null;
	}

	public void setDate(int[] date) {
		this.date = date != null ? date.clone() : null;
	}

	/** @return the comment, or null when the entry has none, like a partition */
	public String getComment() {
		return comment;
	}

	public void setComment(String comment) {
		this.comment = comment;
	}

	/**
	 * @return true for a file or directory of an Amiga disk, whose protection bits, date and comment are kept when it
	 * is copied to another one
	 */
	public boolean hasAttributes() {
		return protection >= 0 && date != null;
	}

	/** @return the protection bits, or -1 when the entry has none */
	public int getProtection() {
		return protection;
	}

	public void setProtection(int protection) {
		this.protection = protection;
	}

	/** @return the file system of a partition, like DOS1, or null */
	public String getFileSystem() {
		return fileSystem;
	}

	public void setFileSystem(String fileSystem) {
		this.fileSystem = fileSystem;
	}

	/**
	 * The protection bits like AmigaDOS lists them: hold, script, pure and archive when they are set, and read, write,
	 * execute and delete when they are allowed, which is when their bits are clear. Like ----rwed for a normal file
	 * and -s--rwed for a script.
	 * @param protection the protection bits of a header block
	 * @return the eight letters, with - for the ones which aren't
	 */
	public static String getProtectionString(int protection) {
		var letters = "hsparwed";
		var out = new StringBuilder();
		for (int i = 0; i < letters.length(); i++) {
			int bit = 7 - i;
			boolean set = (protection & (1 << bit)) != 0;
			// The upper four are set when they apply, the lower four are cleared when they are allowed
			boolean shown = bit >= 4 ? set : !set;
			out.append(shown ? letters.charAt(i) : '-');
		}
		return out.toString();
	}
	
	@Override
	public AdfFile getParent() {
		return parent;
	}

	/**
	 * Set parent
	 * @param parent the parent
	 */
	public void setParent(AdfFile parent) {
		this.parent = parent;		
	}
	
	/**
	 * Get the path
	 * @return the path
	 */
	public String getPath() {
		return path;
	}

	/**
	 * Set path
	 * @param path to path to set
	 */
	public void setPath(String path) {
		this.path = path;
	}
	
	/**
	 * Get the entry type
	 * @return the entry type
	 */
	public EntryType getEntryType() {
		return this.entryType;
	}

	/**
	 * Set file entry type
	 * @param entryType the entry type
	 */
	public void setEntryType(EntryType entryType) {
		this.entryType = entryType;
	}
	
	/**
	 * Add file to child list
	 * @param child the child to be added
	 */
	public void addChild(AdfFile child) {
		childList.add(child);
	}

	/**
	 * Get the list of child files
	 * @return the list
	 */
	public List<AdfFile> getChildList() {
		return childList;
	}
	
	/**
	 * Get the recursive number of child files
	 * @return the number
	 */
	public int getChildCount() {
		return childList.stream().map(AdfFile::getChildCount).reduce(0, (a, b) -> a + b);
	}

	@Override
	public int compareTo(CbmFile that) {
		if (that instanceof AdfFile) {
			int a = this.entryType.compareTo(((AdfFile)that).entryType);
			if (a != 0) {
				return a;
			}
		}
		return super.compareTo(that);
	}

	@Override
	public boolean equals(Object that) {
		if (this == that) {
			return true;
		}
		if (that == null || !getClass().equals(that.getClass())) {
			return false;
		}
		return compareTo((AdfFile) that) == 0;
	}

	@Override
	public int hashCode() {
		return entryType.hashCode() + super.hashCode();
	}
}
