package droid64.db;

import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.sql.SQLException;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import droid64.d64.FileType;

public class DaoFactoryImplTest {

	private static final String CLASSNAME = "org.h2.Driver";
	private static final String SQL_FILE = "setup_h2.sql";
	private static final String SQL_URL = "jdbc:h2:mem:test;INIT=RUNSCRIPT FROM '%s'";
	private static final String USER = "unittest";
	private static final String PASSWORD = "secret";
	private static final int MAXROWS = 10;
	private String url = null;

	@Before
	public void setup() throws DatabaseException {
		String sqlFile = null;
		try {
			sqlFile = Paths.get(getClass().getResource(SQL_FILE).toURI()).toString();
		} catch (URISyntaxException e) {
			Assert.fail(e.getMessage());
		}
		Assert.assertNotNull("SQL file is null", sqlFile);		
		url = String.format(SQL_URL,  sqlFile);
		DaoFactoryImpl.initialize(CLASSNAME, url, USER, PASSWORD, MAXROWS, 0);
	}

	@Test
	public void testSetup() throws DatabaseException, SQLException {
		DaoFactoryImpl.testConnection(CLASSNAME, url, USER, PASSWORD);
		DaoFactoryImpl.getConnection().close();
		DaoFactoryImpl.getConnection().close();

		Assert.assertFalse(new Value().toString().isEmpty());
		Assert.assertFalse(new DatabaseException("test").toString().isEmpty());
		Assert.assertFalse(new NotFoundException("test").toString().isEmpty());
		var file = new DiskFile();
		file.setFileType(FileType.PRG);
		Assert.assertFalse(new SearchResultRow(new Disk(), file).toString().isEmpty());

		var stmt = DaoFactoryImpl.prepareStatement("SELECT COUNT(1) FROM disk");
		var rs = stmt.executeQuery();
		Assert.assertTrue(rs.next());
		Assert.assertTrue(rs.getInt(1) >= 0);
	}

}
