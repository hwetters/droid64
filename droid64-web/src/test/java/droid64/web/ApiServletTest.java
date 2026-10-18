package droid64.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.catalina.startup.Tomcat;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import jakarta.servlet.MultipartConfigElement;

public class ApiServletTest {

	@ClassRule
	public static TemporaryFolder tmp = new TemporaryFolder();

	private static Tomcat tomcat;
	private static String base;
	private final HttpClient client = HttpClient.newHttpClient();

	@BeforeClass
	public static void start() throws Exception {
		tomcat = new Tomcat();
		tomcat.setBaseDir(tmp.newFolder("tomcat").getPath());
		tomcat.setPort(0);
		var context = tomcat.addContext("/droid64", tmp.newFolder("webapp").getPath());
		var wrapper = Tomcat.addServlet(context, "api", new ApiServlet());
		// Annotations are not scanned for a context added like this
		wrapper.setMultipartConfigElement(new MultipartConfigElement(null, ApiServlet.MAX_FILE_SIZE, ApiServlet.MAX_REQUEST_SIZE, 1 << 20));
		context.addServletMappingDecoded("/api/*", "api");
		tomcat.getConnector();
		tomcat.start();
		base = "http://localhost:" + tomcat.getConnector().getLocalPort() + "/droid64/api/";
	}

	@AfterClass
	public static void stop() throws Exception {
		tomcat.stop();
		tomcat.destroy();
	}

	@Test
	public void testRoundTrip() throws Exception {
		var created = post("create", new Form().field("type", "D64").field("name", "games.d64").field("diskName", "Games"));
		Assert.assertEquals("create", 200, created.statusCode());
		Assert.assertEquals("size", 174848, created.body().length);
		Assert.assertTrue("file name", created.headers().firstValue("Content-Disposition").orElse("").contains("games.d64"));

		var added = post("add", new Form().file("image", "games.d64", created.body()).file("file", "hello.prg", new byte[] { 1, 8, 0x60 }));
		Assert.assertEquals("add", 200, added.statusCode());

		var listed = post("list", new Form().file("image", "games.d64", added.body()));
		Assert.assertEquals("list", 200, listed.statusCode());
		Assert.assertEquals("json", "{\"name\":\"games.d64\",\"path\":\"\",\"label\":\"GAMES\",\"type\":\"D64\",\"size\":174848,\"diskid\":\"01 2A\",\"capabilities\":{\"support\":\"full\",\"add\":true,\"rename\":true,\"remove\":true},\"files\":[{\"name\":\"HELLO\",\"type\":\"PRG\",\"blocks\":1,\"loadaddress\":\"0801\",\"container\":false,\"md5sum\":\"fe3d55ddcd8364979101045a8b97a671\"}]}", text(listed));
		Assert.assertTrue("content type", listed.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));

		var got = post("get", new Form().file("image", "games.d64", added.body()).field("entry", "hello"));
		Assert.assertEquals("get", 200, got.statusCode());
		Assert.assertArrayEquals("data", new byte[] { 1, 8, 0x60 }, got.body());

		var renamed = post("rename", new Form().file("image", "games.d64", added.body()).field("entry", "HELLO").field("newName", "bye.seq"));
		Assert.assertEquals("rename", 200, renamed.statusCode());
		Assert.assertEquals("renamed", "{\"name\":\"games.d64\",\"path\":\"\",\"label\":\"GAMES\",\"type\":\"D64\",\"size\":174848,\"diskid\":\"01 2A\",\"capabilities\":{\"support\":\"full\",\"add\":true,\"rename\":true,\"remove\":true},\"files\":[{\"name\":\"BYE\",\"type\":\"SEQ\",\"blocks\":1,\"loadaddress\":\"\",\"container\":false,\"md5sum\":\"fe3d55ddcd8364979101045a8b97a671\"}]}",
				text(post("list", new Form().file("image", "games.d64", renamed.body()))));
		Assert.assertEquals("missing new name", 400, post("rename", new Form().file("image", "games.d64", added.body()).field("entry", "HELLO")).statusCode());

		var removed = post("remove", new Form().file("image", "games.d64", added.body()).field("entry", "HELLO"));
		Assert.assertEquals("remove", 200, removed.statusCode());
		Assert.assertTrue("empty", text(post("list", new Form().file("image", "games.d64", removed.body()))).endsWith("\"files\":[]}"));
	}

	@Test
	public void testListInNestedArchive() throws Exception {
		var image = post("create", new Form().field("type", "D64").field("name", "inner.d64")).body();
		image = post("add", new Form().file("image", "inner.d64", image).file("file", "x.seq", "text".getBytes())).body();
		var zip = new ByteArrayOutputStream();
		try (var out = new ZipOutputStream(zip)) {
			out.putNextEntry(new ZipEntry("disks/inner.d64"));
			out.write(image);
		}
		var listed = post("list", new Form().file("image", "outer.zip", zip.toByteArray()).field("path", "disks/inner.d64"));
		Assert.assertEquals("list", "{\"name\":\"outer.zip\",\"path\":\"disks/inner.d64\",\"label\":\"INNER\",\"type\":\"D64\",\"size\":174848,\"diskid\":\"01 2A\",\"capabilities\":{\"support\":\"readonly\",\"add\":false,\"rename\":false,\"remove\":false},\"files\":[{\"name\":\"X\",\"type\":\"SEQ\",\"blocks\":1,\"loadaddress\":\"\",\"container\":false,\"md5sum\":\"1cb251ec0d568de6a929b520c4aed8d1\"}]}", text(listed));
		var change = post("add", new Form().file("image", "outer.zip", zip.toByteArray()).field("path", "disks/inner.d64").file("file", "y.prg", new byte[] { 1 }));
		Assert.assertEquals("nested images can't be changed", 400, change.statusCode());
	}

	/** An Amiga hard disk is created with its partitions, which are listed. */
	@Test
	public void testCreateHardDisk() throws Exception {
		var created = post("create", new Form().field("type", "RDSK").field("name", "amiga.hdf").field("diskName", "System")
				.field("partitions", "DH0:2, DH1:3:OFS:Work"));
		Assert.assertEquals(200, created.statusCode());
		Assert.assertEquals("the RDB cylinder and the partitions", (1 + 4 * 5) * 256 * 1024, created.body().length);
		var listed = text(post("list", new Form().file("image", "amiga.hdf", created.body())));
		Assert.assertTrue(listed, listed.contains("\"type\":\"RDSK\""));
		Assert.assertTrue(listed, listed.contains("\"name\":\"DH0\"") && listed.contains("\"name\":\"DH1\""));
		var dh1 = text(post("list", new Form().file("image", "amiga.hdf", created.body()).field("path", "DH1")));
		Assert.assertTrue(dh1, dh1.contains("\"label\":\"Work\"") && dh1.contains("DOS0"));
		var bad = post("create", new Form().field("type", "RDSK").field("name", "bad.hdf").field("partitions", "DH0:lots"));
		Assert.assertEquals(400, bad.statusCode());
		Assert.assertTrue(text(bad), text(bad).contains("partition size"));
	}

	/** A recursive listing has the files of the images in an archive, and two images are compared. */
	@Test
	public void testRecursiveListAndCompare() throws Exception {
		var a = post("create", new Form().field("type", "D64").field("name", "a.d64")).body();
		a = post("add", new Form().file("image", "a.d64", a).file("file", "same.prg", new byte[] { 1, 8 })).body();
		var b = post("add", new Form().file("image", "b.d64", a).file("file", "extra.prg", new byte[] { 1, 8, 2 })).body();
		a = post("add", new Form().file("image", "a.d64", a).file("file", "only.prg", new byte[] { 1, 8, 3 })).body();
		var zip = new ByteArrayOutputStream();
		try (var out = new ZipOutputStream(zip)) {
			out.putNextEntry(new ZipEntry("disks/a.d64"));
			out.write(a);
		}
		var listed = text(post("list", new Form().file("image", "pack.zip", zip.toByteArray()).field("recursive", "true")));
		Assert.assertTrue(listed, listed.contains("\"contenttype\":\"D64\",\"files\":[{\"name\":\"SAME\""));
		Assert.assertFalse("not recursive", text(post("list", new Form().file("image", "pack.zip", zip.toByteArray()))).contains("contenttype"));

		var compared = post("compare", new Form().file("image1", "a.d64", a).file("image2", "b.d64", b));
		Assert.assertEquals(200, compared.statusCode());
		var json = text(compared);
		Assert.assertTrue(json, json.contains("\"sametype\":true,\"identical\":false"));
		Assert.assertTrue(json, json.contains("\"onlyleft\":[{\"path\":\"ONLY\""));
		Assert.assertTrue(json, json.contains("\"onlyright\":[{\"path\":\"EXTRA\""));
		Assert.assertEquals("a missing image", 400, post("compare", new Form().file("image1", "a.d64", a)).statusCode());
	}

	@Test
	public void testErrors() throws Exception {
		var image = post("create", new Form().field("type", "D64").field("name", "e.d64")).body();
		Assert.assertEquals("missing entry", 404, post("get", new Form().file("image", "e.d64", image).field("entry", "NONE")).statusCode());
		var added = post("add", new Form().file("image", "e.d64", image).file("file", "a.prg", new byte[] { 1 })).body();
		var duplicate = post("add", new Form().file("image", "e.d64", added).file("file", "a.prg", new byte[] { 1 }));
		Assert.assertEquals("duplicate", 409, duplicate.statusCode());
		Assert.assertTrue("error json", text(duplicate).startsWith("{\"error\":"));
		var replaced = post("add", new Form().file("image", "e.d64", added).file("file", "a.prg", new byte[] { 2 }).field("overwrite", "true"));
		Assert.assertEquals("overwrite", 200, replaced.statusCode());
		Assert.assertArrayEquals("the new data", new byte[] { 2 }, post("get", new Form().file("image", "e.d64", replaced.body()).field("entry", "A")).body());
		Assert.assertEquals("not overwritten with another value", 409,
				post("add", new Form().file("image", "e.d64", added).file("file", "a.prg", new byte[] { 2 }).field("overwrite", "false")).statusCode());
		Assert.assertEquals("unsupported type", 400, post("create", new Form().field("type", "LNX").field("name", "x.lnx")).statusCode());
		Assert.assertEquals("missing image", 400, post("list", new Form().field("path", "x")).statusCode());
		Assert.assertEquals("unknown service", 404, post("nothing", new Form().field("x", "y")).statusCode());
	}

	@Test
	public void testAddWithLoadAddress() throws Exception {
		var image = post("create", new Form().field("type", "D64").field("name", "l.d64")).body();
		var added = post("add", new Form().file("image", "l.d64", image).file("file", "code.prg", new byte[] { 0x60 }).field("loadaddress", "c000"));
		Assert.assertEquals("add", 200, added.statusCode());
		var got = post("get", new Form().file("image", "l.d64", added.body()).field("entry", "CODE"));
		Assert.assertArrayEquals("load address first", new byte[] { 0x00, (byte) 0xc0, 0x60 }, got.body());
		var bad = post("add", new Form().file("image", "l.d64", image).file("file", "x.prg", new byte[] { 0x60 }).field("loadaddress", "xyz"));
		Assert.assertEquals("not hex", 400, bad.statusCode());
	}

	@Test
	public void testAddRelFileWithRecordLength() throws Exception {
		var image = post("create", new Form().field("type", "D64").field("name", "r.d64")).body();
		var added = post("add", new Form().file("image", "r.d64", image).file("file", "names.rel", "JOHN SMITHJANE DOE  ".getBytes()).field("recordlength", "10"));
		Assert.assertEquals("add", 200, added.statusCode());
		Assert.assertTrue(text(post("list", new Form().file("image", "r.d64", added.body()))).contains("\"recordlength\":10"));
		Assert.assertEquals("can't be guessed", 400, post("add", new Form().file("image", "r.d64", image).file("file", "names.rel", "JOHN SMITHJANE DOE  ".getBytes())).statusCode());
		Assert.assertEquals("out of range", 400, post("add", new Form().file("image", "r.d64", image).file("file", "names.rel", new byte[] { 1 }).field("recordlength", "300")).statusCode());
	}

	/**
	 * A REL file is listed with its record length and the format r00, and read with format=r00 as a PC64 file, named
	 * with the extension. A format the file doesn't have is an error.
	 */
	@Test
	public void testGetWithFormat() throws Exception {
		var data = new byte[] { 1, 2, 3, 4 };
		var r00 = new byte[0x1a + data.length];
		System.arraycopy("C64File".getBytes(StandardCharsets.US_ASCII), 0, r00, 0, 7);
		System.arraycopy("RECORDS".getBytes(StandardCharsets.US_ASCII), 0, r00, 8, 7);
		r00[0x19] = 2;
		System.arraycopy(data, 0, r00, 0x1a, data.length);
		var image = post("create", new Form().field("type", "D64").field("name", "f.d64")).body();
		image = post("add", new Form().file("image", "f.d64", image).file("file", "records.r00", r00)).body();
		var listed = text(post("list", new Form().file("image", "f.d64", image)));
		Assert.assertTrue("listed " + listed, listed.contains("\"name\":\"RECORDS\",\"type\":\"REL\",\"blocks\":2,\"loadaddress\":\"\",\"recordlength\":2,\"format\":\"r00\""));
		var raw = post("get", new Form().file("image", "f.d64", image).field("entry", "RECORDS"));
		Assert.assertArrayEquals("raw", data, raw.body());
		var got = post("get", new Form().file("image", "f.d64", image).field("entry", "RECORDS").field("format", "r00"));
		Assert.assertEquals("status", 200, got.statusCode());
		Assert.assertArrayEquals("r00", r00, got.body());
		Assert.assertTrue("named with the extension", got.headers().firstValue("Content-Disposition").orElse("").contains("filename=\"RECORDS.r00\""));
		var wrong = post("get", new Form().file("image", "f.d64", image).field("entry", "RECORDS").field("format", "cvt"));
		Assert.assertEquals("not a GEOS file", 400, wrong.statusCode());
		Assert.assertTrue("error " + text(wrong), text(wrong).contains("doesn't have the format cvt"));
	}

	@Test
	public void testTypes() throws Exception {
		var response = client.send(HttpRequest.newBuilder(URI.create(base + "types")).build(), HttpResponse.BodyHandlers.ofString());
		Assert.assertEquals("status", 200, response.statusCode());
		Assert.assertTrue("d64", response.body().contains("{\"type\":\"D64\",\"name\":\"D64 (C1541)\",\"extension\":\".d64\","
				+ "\"capabilities\":{\"support\":\"full\",\"add\":true,\"rename\":true,\"remove\":true}}"));
		Assert.assertTrue("t64", response.body().contains("\"extension\":\".t64\",\"capabilities\":{\"support\":\"partial\""));
		Assert.assertTrue("adf can be created", response.body().contains("\"ADF\""));
		Assert.assertFalse("lnx can't be created", response.body().contains("\"LNX\""));
		var posted = post("types", new Form());
		Assert.assertEquals("post", 200, posted.statusCode());
		Assert.assertEquals("same as get", response.body(), text(posted));
	}

	private HttpResponse<byte[]> post(String service, Form form) throws IOException, InterruptedException {
		var request = HttpRequest.newBuilder(URI.create(base + service))
				.header("Content-Type", "multipart/form-data; boundary=" + form.boundary)
				.POST(HttpRequest.BodyPublishers.ofByteArray(form.build())).build();
		return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
	}

	private static String text(HttpResponse<byte[]> response) {
		return new String(response.body(), StandardCharsets.UTF_8);
	}

	/** A multipart/form-data body. */
	private static class Form {
		final String boundary = UUID.randomUUID().toString();
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();

		Form field(String name, String value) {
			write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
			return this;
		}

		Form file(String name, String fileName, byte[] data) {
			write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + fileName
					+ "\"\r\nContent-Type: application/octet-stream\r\n\r\n");
			out.writeBytes(data);
			write("\r\n");
			return this;
		}

		byte[] build() {
			write("--" + boundary + "--\r\n");
			return out.toByteArray();
		}

		private void write(String s) {
			out.writeBytes(s.getBytes(StandardCharsets.UTF_8));
		}
	}
}
