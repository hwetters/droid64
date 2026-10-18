package droid64.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

import droid64.d64.Utility;

/**<pre style='font-family:sans-serif;'>
 * Created on 17.10.2026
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
 * The differences between two recursive listings, like of two disk images: the entries which only one of them has,
 * and the entries which both have, by their path, but which differ. Entries differ in their MD5 checksum, their type
 * (like PRG and SEQ), whether they are a container, and what a container is when it is listed (like a D64 and a D71
 * image with the same name). Images of different types are different too.
 */
public final class Comparison {

	/** An entry with the path to it, from the top of its listing. */
	private static final class PathEntry {
		final String path;
		final ListEntry entry;

		PathEntry(String path, ListEntry entry) {
			this.path = path;
			this.entry = entry;
		}
	}

	private final Listing left;
	private final Listing right;
	private final List<PathEntry> onlyLeft = new ArrayList<>();
	private final List<PathEntry> onlyRight = new ArrayList<>();
	private final List<String> different = new ArrayList<>();
	private final Map<String, PathEntry> leftEntries;
	private final Map<String, PathEntry> rightEntries;

	/**
	 * @param left the recursive listing of the first image or archive
	 * @param right the recursive listing of the second one
	 */
	public Comparison(Listing left, Listing right) {
		this(left, right, flatten(left.getFiles()), flatten(right.getFiles()));
	}

	private Comparison(Listing left, Listing right, Map<String, PathEntry> leftEntries, Map<String, PathEntry> rightEntries) {
		this.left = left;
		this.right = right;
		this.leftEntries = leftEntries;
		this.rightEntries = rightEntries;
		var paths = new TreeSet<String>(leftEntries.keySet());
		paths.addAll(rightEntries.keySet());
		for (var path : paths) {
			var l = leftEntries.get(path);
			var r = rightEntries.get(path);
			if (r == null) {
				onlyLeft.add(l);
			} else if (l == null) {
				onlyRight.add(r);
			} else if (!getReasons(l.entry, r.entry).isEmpty()) {
				different.add(path);
			}
		}
	}

	/**
	 * Compare two entries, which aren't both containers, like two files: their types, sizes and checksums. They are
	 * compared with each other, also when their names differ.
	 * @param leftParent the listing which the first entry is in
	 * @param leftEntry the first entry
	 * @param rightParent the listing which the second entry is in
	 * @param rightEntry the second entry
	 * @return the comparison, which has the entries as its sides, and the path "" when they differ
	 */
	public static Comparison ofEntries(Listing leftParent, ListEntry leftEntry, Listing rightParent, ListEntry rightEntry) {
		var leftSide = new Listing(leftParent.getName(), join(leftParent.getPath(), leftEntry.getName()), leftEntry.getName(),
				leftEntry.getType(), leftEntry.getSize(), null, Listing.Capabilities.READONLY, List.of(leftEntry));
		var rightSide = new Listing(rightParent.getName(), join(rightParent.getPath(), rightEntry.getName()), rightEntry.getName(),
				rightEntry.getType(), rightEntry.getSize(), null, Listing.Capabilities.READONLY, List.of(rightEntry));
		var leftMap = new LinkedHashMap<String, PathEntry>();
		leftMap.put("", new PathEntry("", leftEntry));
		var rightMap = new LinkedHashMap<String, PathEntry>();
		rightMap.put("", new PathEntry("", rightEntry));
		return new Comparison(leftSide, rightSide, leftMap, rightMap);
	}

	private static String join(String path, String name) {
		return Utility.isEmpty(path) ? name : path + '/' + name;
	}

	/** @return the first listing, or the first entry, see {@link #ofEntries(Listing, ListEntry, Listing, ListEntry)} */
	public Listing getLeft() {
		return left;
	}

	/** @return the second listing, or the second entry */
	public Listing getRight() {
		return right;
	}

	/** @return the entry of the path in the first listing, or null when it has none */
	public ListEntry getLeftEntry(String path) {
		return Optional.ofNullable(leftEntries.get(path)).map(e -> e.entry).orElse(null);
	}

	/** @return the entry of the path in the second listing, or null when it has none */
	public ListEntry getRightEntry(String path) {
		return Optional.ofNullable(rightEntries.get(path)).map(e -> e.entry).orElse(null);
	}

	/** @return why the entries of a path which both listings have differ: type, container, md5sum or content type */
	public List<String> getReasons(String path) {
		var l = getLeftEntry(path);
		var r = getRightEntry(path);
		return l != null && r != null ? getReasons(l, r) : List.of();
	}

	/**
	 * @return the entries of a listing and of the containers in it, by their paths. The second entry with a name in a
	 * directory, which Commodore disks can have, is NAME#2, and so on.
	 */
	private static Map<String, PathEntry> flatten(List<ListEntry> files) {
		return addEntries(files, "", new LinkedHashMap<>());
	}

	private static Map<String, PathEntry> addEntries(List<ListEntry> files, String prefix, Map<String, PathEntry> map) {
		if (files != null) {
			for (var entry : files) {
				var path = getFreePath(map, prefix + entry.getName());
				map.put(path, new PathEntry(path, entry));
				addEntries(entry.getFiles(), path + '/', map);
			}
		}
		return map;
	}

	/** @return the path, or the path with #2, #3 and so on when the map already has it */
	private static String getFreePath(Map<String, PathEntry> map, String path) {
		var free = path;
		for (int n = 2; map.containsKey(free); n++) {
			free = path + '#' + n;
		}
		return free;
	}

	/** @return why two entries with the same path differ, or empty when they don't */
	static List<String> getReasons(ListEntry l, ListEntry r) {
		var reasons = new ArrayList<String>();
		if (!Objects.equals(l.getType(), r.getType())) {
			reasons.add("type");
		}
		if (l.isContainer() != r.isContainer()) {
			reasons.add("container");
		}
		if (!Objects.equals(l.getMd5sum(), r.getMd5sum())) {
			reasons.add("md5sum");
		}
		if (!Objects.equals(l.getContentType(), r.getContentType())) {
			reasons.add("contenttype");
		}
		return reasons;
	}

	/** @return true when the images are of the same type, like two D64 images */
	public boolean isSameType() {
		return Objects.equals(left.getType(), right.getType());
	}

	/** @return true when the images are of the same type and no entry differs */
	public boolean isIdentical() {
		return isSameType() && onlyLeft.isEmpty() && onlyRight.isEmpty() && different.isEmpty();
	}

	/** @return the paths of the entries which only the first listing has */
	public List<String> getOnlyLeft() {
		return onlyLeft.stream().map(e -> e.path).collect(java.util.stream.Collectors.toList());
	}

	/** @return the paths of the entries which only the second listing has */
	public List<String> getOnlyRight() {
		return onlyRight.stream().map(e -> e.path).collect(java.util.stream.Collectors.toList());
	}

	/** @return the paths of the entries which both listings have, but which differ */
	public List<String> getDifferent() {
		return new ArrayList<>(different);
	}

	/**
	 * @return the comparison as a JSON object: the two images, whether they are of the same type and identical, the
	 * entries only in the left or the right one, and the entries in both which differ, with why and both entries
	 */
	public String toJson() {
		var sb = new StringBuilder("{\"left\":").append(side(left)).append(",\"right\":").append(side(right))
				.append(",\"sametype\":").append(isSameType()).append(",\"identical\":").append(isIdentical())
				.append(",\"onlyleft\":").append(entries(onlyLeft)).append(",\"onlyright\":").append(entries(onlyRight))
				.append(",\"different\":[");
		for (int i = 0; i < different.size(); i++) {
			var path = different.get(i);
			var l = leftEntries.get(path).entry;
			var r = rightEntries.get(path).entry;
			sb.append(i > 0 ? "," : "").append("{\"path\":").append(Json.quote(path)).append(",\"reasons\":")
					.append(getReasons(l, r).stream().map(Json::quote).collect(java.util.stream.Collectors.joining(",", "[", "]")))
					.append(",\"left\":").append(entry(l)).append(",\"right\":").append(entry(r)).append('}');
		}
		return sb.append("]}").toString();
	}

	private static String side(Listing listing) {
		return "{\"name\":" + Json.quote(listing.getName()) + ",\"path\":" + Json.quote(listing.getPath()) + ",\"label\":"
				+ Json.quote(listing.getLabel()) + ",\"type\":" + Json.quote(listing.getType()) + '}';
	}

	private static String entries(List<PathEntry> entries) {
		var sb = new StringBuilder("[");
		for (int i = 0; i < entries.size(); i++) {
			var e = entries.get(i);
			sb.append(i > 0 ? "," : "").append("{\"path\":").append(Json.quote(e.path)).append(',').append(entry(e.entry).substring(1));
		}
		return sb.append(']').toString();
	}

	/** @return what is compared of an entry, as a JSON object, without the entries of a container */
	private static String entry(ListEntry e) {
		var sb = new StringBuilder("{\"type\":").append(Json.quote(e.getType()));
		if (e.getSize() != null) {
			sb.append(",\"size\":").append(e.getSize());
		}
		sb.append(",\"container\":").append(e.isContainer()).append(",\"md5sum\":").append(Json.quote(e.getMd5sum()));
		if (e.getContentType() != null) {
			sb.append(",\"contenttype\":").append(Json.quote(e.getContentType()));
		}
		return sb.append('}').toString();
	}
}
