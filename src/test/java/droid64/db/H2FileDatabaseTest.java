package droid64.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Comparator;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

/** The H2 file database set up by the button in the database settings. */
public class H2FileDatabaseTest {

	private Path folder;

	@After
	public void cleanup() throws IOException {
		if (folder != null) {
			try (var files = Files.walk(folder)) {
				files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
		}
	}

	@Test
	public void testTablesAreMadeAndKept() throws IOException, DatabaseException, SQLException {
		folder = Files.createTempDirectory("droid64h2");
		var database = DaoFactoryImpl.getH2Database(folder.resolve("mydisks.mv.db"));
		Assert.assertEquals(folder.resolve("mydisks").toAbsolutePath(), database);
		var url = DaoFactoryImpl.getH2FileUrl(database);
		Assert.assertEquals("OK", DaoFactoryImpl.testConnection(DaoFactoryImpl.H2_DRIVER, url, "droid64", ""));
		Assert.assertTrue(Files.exists(folder.resolve("mydisks.mv.db")));
		Assert.assertEquals(database, DaoFactoryImpl.getH2DatabaseOfUrl(url).orElseThrow());

		DaoFactoryImpl.initialize(DaoFactoryImpl.H2_DRIVER, url, "droid64", "", 10, 0);
		try (var stmt = DaoFactoryImpl.prepareStatement("INSERT INTO disk(label, filepath, filename, updated, imagetype) VALUES('X', '/a', 'b.d64', CURRENT_TIMESTAMP, 1)")) {
			Assert.assertEquals(1, stmt.executeUpdate());
		}
		DaoFactoryImpl.getConnection().close();

		// Opened again, the script runs again and the row is still there
		DaoFactoryImpl.initialize(DaoFactoryImpl.H2_DRIVER, url, "droid64", "", 10, 0);
		try (var stmt = DaoFactoryImpl.prepareStatement("SELECT COUNT(1) FROM disk"); var rs = stmt.executeQuery()) {
			Assert.assertTrue(rs.next());
			Assert.assertEquals(1, rs.getInt(1));
		}
		Assert.assertEquals(1, new DiskDaoImpl().getAllDisks(false).count());
		DaoFactoryImpl.getConnection().close();
	}

	@Test
	public void testOverwriteWhileConnected() throws IOException, DatabaseException, SQLException {
		folder = Files.createTempDirectory("droid64h2");
		var database = folder.resolve(DaoFactoryImpl.H2_DATABASE_NAME);
		var url = DaoFactoryImpl.getH2FileUrl(database);
		DaoFactoryImpl.initialize(DaoFactoryImpl.H2_DRIVER, url, "droid64", "", 10, 0);
		try (var stmt = DaoFactoryImpl.prepareStatement("INSERT INTO disk(label, filepath, filename, updated, imagetype) VALUES('X', '/a', 'b.d64', CURRENT_TIMESTAMP, 1)")) {
			Assert.assertEquals(1, stmt.executeUpdate());
		}
		Assert.assertTrue(Files.exists(DaoFactoryImpl.getH2File(database)));

		DaoFactoryImpl.deleteH2Database(database);
		Assert.assertFalse(Files.exists(DaoFactoryImpl.getH2File(database)));

		// A new, empty database is made when it is opened again
		Assert.assertEquals("OK", DaoFactoryImpl.testConnection(DaoFactoryImpl.H2_DRIVER, url, "droid64", ""));
		try (var stmt = DaoFactoryImpl.prepareStatement("SELECT COUNT(1) FROM disk"); var rs = stmt.executeQuery()) {
			Assert.assertTrue(rs.next());
			Assert.assertEquals(0, rs.getInt(1));
		}
		DaoFactoryImpl.getConnection().close();
	}

	@Test
	public void testDatabaseNames() {
		var dir = Path.of("some", "dir").toAbsolutePath();
		Assert.assertEquals(dir.resolve("disks"), DaoFactoryImpl.getH2Database(dir.resolve("disks.mv.db")));
		Assert.assertEquals(dir.resolve("disks"), DaoFactoryImpl.getH2Database(dir.resolve("disks.MV.DB")));
		Assert.assertEquals(dir.resolve("disks"), DaoFactoryImpl.getH2Database(dir.resolve("disks")));
		Assert.assertEquals(dir.resolve("disks.mv.db"), DaoFactoryImpl.getH2File(dir.resolve("disks")));

		Assert.assertEquals(Path.of("/data/c64").toAbsolutePath(),
				DaoFactoryImpl.getH2DatabaseOfUrl("jdbc:h2:file:/data/c64;MODE=MySQL").orElseThrow());
		Assert.assertEquals(Path.of(System.getProperty("user.home"), ".droid64.h2"),
				DaoFactoryImpl.getH2DatabaseOfUrl("jdbc:h2:file:~/.droid64.h2").orElseThrow());
		Assert.assertTrue(DaoFactoryImpl.getH2DatabaseOfUrl("jdbc:h2:mem:test").isEmpty());
		Assert.assertTrue(DaoFactoryImpl.getH2DatabaseOfUrl("jdbc:mysql://localhost/droid64").isEmpty());
		Assert.assertTrue(DaoFactoryImpl.getH2DatabaseOfUrl(null).isEmpty());
	}
}
