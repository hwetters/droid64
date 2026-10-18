import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.util.XRLog;
import com.vladsch.flexmark.ast.Heading;
import com.vladsch.flexmark.ext.definition.DefinitionExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.data.MutableDataSet;

/**<pre style='font-family:sans-serif;'>
 * Created on 18.10.2026
 *
 *   (c) 2026 Henrik Wetterström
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
 * </pre>
 * Makes the HTML pages which DroiD64 shows of the markdown files in a folder, and PDF documents of some of them.
 * Maven runs it in the generate-resources phase, see pom.xml:
 * <pre>
 * java -classpath &lt;classpath&gt; DocGenerator.java &lt;markdown folder&gt; &lt;html folder&gt; &lt;pdf folder&gt; &lt;version&gt; [name...]
 * </pre>
 * Every file.md becomes file.html, and the named ones, like manual, also file.pdf. ${project.version} in the
 * markdown is replaced with the version.
 */
public final class DocGenerator {

	/** Swing only knows HTML 3.2 and some CSS, so this is kept simple */
	private static final String APP_CSS = String.join("\n",
			"body {font-size: 12pt;}",
			"dt {font-weight: bold;}",
			"dd {margin-bottom: 10px;}",
			"table {margin-left: 10px;}",
			"th {text-align: left; font-weight: bold; padding-right: 10px;}",
			"td {padding-right: 10px;}",
			"a {text-decoration: none;}",
			// For the manual of the web services: browsers wrap long command lines, which Swing ignores
			"pre {white-space: pre-wrap;}");

	private static final String PDF_CSS = String.join("\n",
			"@page {size: A4; margin: 2cm; @bottom-center {content: counter(page); font-family: 'DejaVu Sans'; font-size: 8pt;}}",
			"body {font-family: 'DejaVu Sans'; font-size: 9.5pt; line-height: 1.4;}",
			"h1 {font-size: 20pt;}",
			"h2 {font-size: 15pt; margin-top: 18pt; page-break-after: avoid;}",
			"h3 {font-size: 12pt; margin-top: 14pt; page-break-after: avoid;}",
			"a {color: #1a4f8b; text-decoration: none;}",
			"dt {font-weight: bold; margin-top: 6pt; page-break-after: avoid;}",
			"dd {margin-left: 1.5em;}",
			"table {border-collapse: collapse; width: 100%; margin: 6pt 0;}",
			"th, td {border: 0.5pt solid #999; padding: 3pt 5pt; text-align: left; vertical-align: top;}",
			"th {background-color: #eee;}",
			"code {font-family: 'DejaVu Sans Mono'; font-size: 8.5pt;}",
			"pre {background-color: #f4f4f4; padding: 5pt; white-space: pre-wrap; word-wrap: break-word;}");

	private static final Pattern ID = Pattern.compile(" id=\"([^\"]+)\"");
	private static final Pattern LOCAL_LINK = Pattern.compile(" href=\"#([^\"]+)\"");

	/** The fonts of the PDF documents, which have all the characters, like π. The standard PDF fonts only have Latin-1. */
	private static final String FONTS = "/net/sf/jasperreports/fonts/dejavu/";

	private DocGenerator() {
		super();
	}

	public static void main(String[] args) throws IOException {
		if (args.length < 4) {
			System.err.println("Usage: DocGenerator <markdown folder> <html folder> <pdf folder> <version> [name...]");
			System.exit(1);
		}
		var markdownDir = Path.of(args[0]);
		var htmlDir = Path.of(args[1]);
		var pdfDir = Path.of(args[2]);
		var version = args[3];
		var pdfNames = Arrays.asList(args).subList(4, args.length);
		// openhtmltopdf says what it does at the info level, and sets the levels of its loggers itself
		XRLog.listRegisteredLoggers().forEach(logger -> XRLog.setLevel(logger, Level.WARNING));

		var options = new MutableDataSet()
				.set(Parser.EXTENSIONS, List.of(TablesExtension.create(), DefinitionExtension.create()))
				.set(HtmlRenderer.GENERATE_HEADER_ID, true)
				.set(HtmlRenderer.RENDER_HEADER_ID, true);
		var parser = Parser.builder(options).build();
		var renderer = HtmlRenderer.builder(options).build();

		List<Path> files;
		try (var list = Files.list(markdownDir)) {
			files = list.filter(p -> p.toString().endsWith(".md")).sorted().collect(Collectors.toList());
		}
		Files.createDirectories(htmlDir);
		for (var file : files) {
			var fileName = file.getFileName().toString();
			var name = fileName.substring(0, fileName.length() - ".md".length());
			var document = parser.parse(Files.readString(file, StandardCharsets.UTF_8).replace("${project.version}", version));
			var body = renderer.render(document);
			checkLinks(body, fileName);
			var title = getTitle(document, name);
			Files.writeString(htmlDir.resolve(name + ".html"), page(title, APP_CSS, body), StandardCharsets.UTF_8);
			if (pdfNames.contains(name)) {
				Files.createDirectories(pdfDir);
				writePdf(page(title, PDF_CSS, body), pdfDir.resolve(name + ".pdf"), markdownDir);
			}
		}
		System.out.println("Made the documents of " + files.size() + " markdown files in " + markdownDir);
	}

	/** @throws IllegalStateException when a link within the page has no heading or other element to go to */
	private static void checkLinks(String body, String fileName) {
		var ids = ID.matcher(body).results().map(m -> m.group(1)).collect(Collectors.toSet());
		var broken = LOCAL_LINK.matcher(body).results().map(m -> m.group(1)).filter(id -> !ids.contains(id))
				.collect(Collectors.toCollection(TreeSet::new));
		if (!broken.isEmpty()) {
			throw new IllegalStateException(fileName + " has links to headings which it doesn't have: #"
					+ String.join(", #", broken) + ". The headings are " + new TreeSet<>(ids));
		}
	}

	/** @return the text of the first heading, or the name when there is none */
	private static String getTitle(Node document, String name) {
		for (var node : document.getDescendants()) {
			if (node instanceof Heading) {
				return ((Heading) node).getText().toString();
			}
		}
		return name;
	}

	/** @return the page as XHTML, which the PDF renderer needs */
	private static String page(String title, String css, String body) {
		return "<html xmlns=\"http://www.w3.org/1999/xhtml\">\n<head>\n<meta charset=\"UTF-8\" />\n<title>" + escape(title)
				+ "</title>\n<style type=\"text/css\">\n" + css + "\n</style>\n</head>\n<body>\n" + body + "</body>\n</html>\n";
	}

	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static void writePdf(String xhtml, Path pdf, Path baseDir) throws IOException {
		try (var out = new FileOutputStream(pdf.toFile())) {
			var builder = new PdfRendererBuilder();
			useFont(builder, "DejaVuSans.ttf", "DejaVu Sans", 400, FontStyle.NORMAL);
			useFont(builder, "DejaVuSans-Bold.ttf", "DejaVu Sans", 700, FontStyle.NORMAL);
			useFont(builder, "DejaVuSans-Oblique.ttf", "DejaVu Sans", 400, FontStyle.ITALIC);
			useFont(builder, "DejaVuSans-BoldOblique.ttf", "DejaVu Sans", 700, FontStyle.ITALIC);
			useFont(builder, "DejaVuSansMono.ttf", "DejaVu Sans Mono", 400, FontStyle.NORMAL);
			useFont(builder, "DejaVuSansMono-Bold.ttf", "DejaVu Sans Mono", 700, FontStyle.NORMAL);
			builder.withHtmlContent(xhtml, baseDir.toUri().toString())
					.toStream(out)
					.run();
		}
	}

	private static void useFont(PdfRendererBuilder builder, String file, String family, int weight, FontStyle style) {
		if (DocGenerator.class.getResource(FONTS + file) == null) {
			throw new IllegalStateException("The font " + FONTS + file + " is not on the class path.");
		}
		builder.useFont(() -> DocGenerator.class.getResourceAsStream(FONTS + file), family, weight, style, true);
	}
}
