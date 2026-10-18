package droid64.api;

import java.util.List;
import java.util.stream.Collectors;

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
 * Minimal JSON writing, to avoid a dependency for the few types the API returns.
 */
final class Json {

	private Json() {
		super();
	}

	/**
	 * @param entries the entries
	 * @return the entries as a JSON array
	 */
	static String toJson(List<ListEntry> entries) {
		return entries.stream().map(ListEntry::toJson).collect(Collectors.joining(",", "[", "]"));
	}

	/**
	 * @param value the string
	 * @return the string as a quoted and escaped JSON string, or null
	 */
	static String quote(String value) {
		if (value == null) {
			return "null";
		}
		var sb = new StringBuilder(value.length() + 2).append('"');
		for (var c : value.toCharArray()) {
			switch (c) {
			case '"':  sb.append("\\\""); break;
			case '\\': sb.append("\\\\"); break;
			case '\n': sb.append("\\n"); break;
			case '\r': sb.append("\\r"); break;
			case '\t': sb.append("\\t"); break;
			default:
				if (c < 0x20) {
					sb.append(String.format("\\u%04x", (int) c));
				} else {
					sb.append(c);
				}
			}
		}
		return sb.append('"').toString();
	}
}
