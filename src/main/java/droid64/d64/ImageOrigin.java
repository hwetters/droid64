package droid64.d64;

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
 * A disk image in which an archive was opened, and where in the image it was.
 */
public class ImageOrigin {
	/** The disk image. */
	public final DiskImage image;
	/** The open partition or directory in the image, or null for the root directory. */
	public final CbmFile directory;
	/** The archive listing the image itself was opened from, or null when the image is on the file system. */
	public final ArchiveListing imageListing;
	/** Path of the image and directory. */
	public final String title;

	public ImageOrigin(DiskImage image, CbmFile directory, ArchiveListing imageListing, String title) {
		this.image = image;
		this.directory = directory;
		this.imageListing = imageListing;
		this.title = title;
	}
}
