package droid64.gui;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * <pre style='font-family:Sans,Arial,Helvetica'>
 * Created on 10.11.2025
 *
 *   droiD64 - A graphical filemanager for D64 files
 *   Copyright (C) 2004 Wolfram Heyer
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
 *   eMail: wolfvoz@users.sourceforge.net
 *   http://droid64.sourceforge.net
 * </pre>
 *
 * @author wolf
 */
public class StringOutputStream extends OutputStream {

	private final StringBuilder buffer = new StringBuilder();

	/** Constructor */
	public StringOutputStream(){
		// nothing
	}

	@Override
	public void write(int b) throws IOException {
		append(String.valueOf((char) b));
	}

	@Override
	public void write(byte[] data, int off, int len) throws IOException {
		append(new String(data, off, len, StandardCharsets.ISO_8859_1));
	}

	/**
	 * Append to stream
	 * @param str string to be appended
	 * @return this instance
	 */
	public StringOutputStream append(String str) {
		buffer.append(str);
		return this;
	}

	/**
	 * Append object to stream
	 * @param obj the object
	 * @return this instance
	 */
	public StringOutputStream append(Object obj) {
		return append(String.valueOf(obj));
	}

	/**
	 * Clear stream
	 * @return this instance
	 */
	public StringOutputStream clear() {
		buffer.setLength(0);
		return this;
	}

	/**
	 *  Set stream contents
	 * @param str the string to set
	 * @return this instance
	 */
	public StringOutputStream set(String str) {
		return clear().append(str);
	}

	@Override
	public String toString() {
		return buffer.toString();
	}
}
