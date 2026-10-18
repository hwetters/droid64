package droid64.web;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.util.EnumSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import droid64.api.Comparison;
import droid64.api.Droid64Api;
import droid64.api.Listing;
import droid64.d64.DiskImageType;
import droid64.gui.Setting;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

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
 * The droiD64 API as web services. Nothing is stored on the server: the image or archive is part of each request,
 * as the multipart/form-data part <code>image</code>, and changed images are returned in the response.
 * <ul>
 * <li>POST /api/list   - image, [path], [password], [recursive]: the listing as JSON, with the disk name, size and disk ID,
 * and the files, and with recursive the files of each container in it</li>
 * <li>POST /api/compare - image1, image2, [path1], [path2], [password1], [password2]: the entries only in one of them,
 * and the entries in both which differ, as JSON</li>
 * <li>POST /api/get    - image, entry, [path], [password]: the contents of the file</li>
 * <li>POST /api/create - type, name, [diskName], [diskId], [partitions]: a new empty image, or an Amiga hard disk
 * with the partitions</li>
 * <li>POST /api/add    - image, file, [entry], [path], [loadaddress], [overwrite], [recordlength]: the image with the file added</li>
 * <li>POST /api/remove - image, entry, [path]: the image with the file removed</li>
 * <li>POST /api/rename - image, entry, newName, [path]: the image with the file renamed</li>
 * <li>GET  /api/types  - the image types which can be created, with what can be changed in them, as JSON. POST works too.</li>
 * </ul>
 * The file name of the image decides how it is read. It is taken from the uploaded part, or the parameter <code>name</code>.
 */
@WebServlet(urlPatterns = "/api/*")
@MultipartConfig(fileSizeThreshold = 1 << 20, maxFileSize = ApiServlet.MAX_FILE_SIZE, maxRequestSize = ApiServlet.MAX_REQUEST_SIZE)
public class ApiServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;
	/** Large enough for Amiga hard disk images. */
	static final long MAX_FILE_SIZE = 256L << 20;
	static final long MAX_REQUEST_SIZE = MAX_FILE_SIZE + (16L << 20);

	private static final String JSON = "application/json;charset=UTF-8";
	/** Types which the image code can't create. */
	private static final EnumSet<DiskImageType> NOT_CREATABLE = EnumSet.of(DiskImageType.UNDEFINED, DiskImageType.LNX);

	@Override
	public void init() throws ServletException {
		// The image code shares classes with the desktop application, which must not try to use a display
		System.setProperty("java.awt.headless", "true");
	}

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		if ("/types".equals(req.getPathInfo())) {
			sendJson(resp, getTypes());
		} else {
			sendError(resp, HttpServletResponse.SC_NOT_FOUND, "Unknown service. Services use POST, except GET /api/types.");
		}
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		var service = req.getPathInfo() != null ? req.getPathInfo() : "";
		try {
			switch (service) {
			case "/types":
				// Also with POST, like the other services
				sendJson(resp, getTypes());
				break;
			case "/list":
				sendJson(resp, Droid64Api.list(getImageName(req), getData(req, "image"), req.getParameter("path"), req.getParameter("password"),
						isTrue(req.getParameter("recursive"))));
				break;
			case "/compare":
				var left = Droid64Api.getListing(getImageName(req, "image1", "name1"), getData(req, "image1"), req.getParameter("path1"),
						req.getParameter("password1"), true);
				var right = Droid64Api.getListing(getImageName(req, "image2", "name2"), getData(req, "image2"), req.getParameter("path2"),
						req.getParameter("password2"), true);
				sendJson(resp, new Comparison(left, right).toJson());
				break;
			case "/get":
				var entry = getRequired(req, "entry");
				var format = req.getParameter("format");
				// A file in a container is named with its extension, like DESK TOP.cvt
				var fileName = format == null || format.isEmpty() || "raw".equalsIgnoreCase(format) ? entry : entry + '.' + format.toLowerCase();
				sendFile(resp, fileName, Droid64Api.getBytes(getImageName(req), getData(req, "image"), req.getParameter("path"), entry,
						req.getParameter("password"), format));
				break;
			case "/create":
				var name = getRequired(req, "name");
				var type = DiskImageType.get(getRequired(req, "type"));
				sendFile(resp, name, Droid64Api.createImage(type, name, req.getParameter("diskName"), req.getParameter("diskId"), req.getParameter("partitions")));
				break;
			case "/add":
				var imageName = getImageName(req);
				var file = getPart(req, "file");
				var addName = req.getParameter("entry") != null ? req.getParameter("entry") : file.getSubmittedFileName();
				var loadAddress = Droid64Api.parseLoadAddress(req.getParameter("loadaddress"));
				var recordLength = Droid64Api.parseRecordLength(req.getParameter("recordlength"));
				var options = new Droid64Api.AddOptions().loadAddress(loadAddress).overwrite(isTrue(req.getParameter("overwrite")))
						.recordLength(recordLength);
				sendFile(resp, imageName, Droid64Api.addBytes(imageName, getData(req, "image"), req.getParameter("path"), addName,
						file.getInputStream().readAllBytes(), options));
				break;
			case "/remove":
				var removeName = getImageName(req);
				sendFile(resp, removeName, Droid64Api.remove(removeName, getData(req, "image"), req.getParameter("path"), getRequired(req, "entry")));
				break;
			case "/rename":
				var renameName = getImageName(req);
				sendFile(resp, renameName, Droid64Api.rename(renameName, getData(req, "image"), req.getParameter("path"),
						getRequired(req, "entry"), getRequired(req, "newName")));
				break;
			default:
				sendError(resp, HttpServletResponse.SC_NOT_FOUND, "Unknown service " + service);
			}
		} catch (FileNotFoundException e) {
			sendError(resp, HttpServletResponse.SC_NOT_FOUND, "Not found: " + e.getMessage());
		} catch (FileAlreadyExistsException e) {
			sendError(resp, HttpServletResponse.SC_CONFLICT, "Already exists: " + e.getMessage());
		} catch (RequestTooLargeException e) {
			sendError(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, e.getMessage());
		} catch (IllegalArgumentException | IOException e) {
			sendError(resp, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
		} catch (RuntimeException e) {
			// Details are in the log, not for the client
			log("Failed to process " + service, e);
			sendErrorIfPossible(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The request could not be processed.");
		} catch (OutOfMemoryError e) { // NOSONAR
			// Large data, or too little memory for the server: what it was is in the log
			log("Out of memory while processing " + service, e);
			sendErrorIfPossible(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The server ran out of memory processing the request.");
		}
	}

	/** Send the error, unless a part of the response was sent already. */
	private static void sendErrorIfPossible(HttpServletResponse resp, int status, String message) throws IOException {
		if (!resp.isCommitted()) {
			sendError(resp, status, message);
		}
	}

	private static String getTypes() {
		return DiskImageType.stream().filter(t -> !NOT_CREATABLE.contains(t))
				.map(t -> "{\"type\":" + quote(t.name()) + ",\"name\":" + quote(t.longName)
					+ ",\"extension\":" + quote(Setting.checkFileNameExtension(t, false, "x").substring(1))
					+ ",\"capabilities\":" + Listing.Capabilities.of(t).toJson() + '}')
				.collect(Collectors.joining(",", "[", "]"));
	}

	/**
	 * @return the file name of the image, from the parameter name or the uploaded part
	 */
	private static String getImageName(HttpServletRequest req) throws IOException {
		return getImageName(req, "image", "name");
	}

	/**
	 * @param part the part with the image
	 * @param parameter the parameter which can give its name
	 * @return the file name of an image, from the parameter or the uploaded part
	 */
	private static String getImageName(HttpServletRequest req, String part, String parameter) throws IOException {
		var name = req.getParameter(parameter);
		if (name == null || name.isEmpty()) {
			name = getPart(req, part).getSubmittedFileName();
		}
		if (name == null || name.isEmpty()) {
			throw new IllegalArgumentException("No file name for the image. Upload it as a file, or give the parameter " + parameter + '.');
		}
		return name;
	}

	private static byte[] getData(HttpServletRequest req, String partName) throws IOException {
		try (var in = getPart(req, partName).getInputStream()) {
			return in.readAllBytes();
		}
	}

	private static Part getPart(HttpServletRequest req, String name) throws IOException {
		try {
			var part = req.getPart(name);
			if (part == null) {
				throw new IllegalArgumentException("Missing the multipart/form-data part " + name + '.');
			}
			return part;
		} catch (IllegalStateException e) {
			// Thrown when the upload is larger than the multipart configuration allows
			throw new RequestTooLargeException("The upload is too large. At most " + (MAX_FILE_SIZE >> 20) + " MB per file.");
		} catch (ServletException e) {
			throw new IllegalArgumentException("Expected a multipart/form-data request.", e);
		}
	}

	/** @return true for a parameter like true, yes, on or 1, as a checkbox sends */
	static boolean isTrue(String value) {
		return value != null && Stream.of("true", "yes", "on", "1").anyMatch(value.trim()::equalsIgnoreCase);
	}

	private static String getRequired(HttpServletRequest req, String name) {
		var value = req.getParameter(name);
		if (value == null || value.isEmpty()) {
			throw new IllegalArgumentException("Missing the parameter " + name + '.');
		}
		return value;
	}

	private static void sendJson(HttpServletResponse resp, String json) throws IOException {
		resp.setContentType(JSON);
		resp.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
	}

	private static void sendFile(HttpServletResponse resp, String name, byte[] data) throws IOException {
		resp.setContentType("application/octet-stream");
		resp.setContentLength(data.length);
		var ascii = name.replaceAll("[^\\x20-\\x7e]|[\"\\\\]", "_");
		resp.setHeader("Content-Disposition", "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''"
				+ URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
		resp.getOutputStream().write(data);
	}

	private static void sendError(HttpServletResponse resp, int status, String message) throws IOException {
		resp.setStatus(status);
		sendJson(resp, "{\"error\":" + quote(message) + '}');
	}

	private static String quote(String value) {
		if (value == null) {
			return "null";
		}
		var sb = new StringBuilder("\"");
		for (var c : value.toCharArray()) {
			if (c == '"' || c == '\\') {
				sb.append('\\').append(c);
			} else if (c < 0x20) {
				sb.append(String.format("\\u%04x", (int) c));
			} else {
				sb.append(c);
			}
		}
		return sb.append('"').toString();
	}

	/** An upload larger than allowed. */
	private static class RequestTooLargeException extends IOException {
		private static final long serialVersionUID = 1L;

		RequestTooLargeException(String message) {
			super(message);
		}
	}
}
