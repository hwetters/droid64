package droid64.db;

import org.junit.Assert;
import org.junit.Test;

/** The connection URL set in the database settings when the JDBC driver is changed. */
public class DriverDefaultsTest {

	@Test
	public void testKnownDrivers() {
		var mysql = DaoFactoryImpl.getDriverDefaults("com.mysql.cj.jdbc.Driver").orElseThrow();
		Assert.assertEquals("jdbc:mysql://localhost:3306/droid64", mysql.getUrl());
		Assert.assertEquals(0, mysql.getLimitType());
		Assert.assertTrue(mysql.fits("jdbc:mysql://dbhost:3307/other"));
		Assert.assertFalse(mysql.fits("jdbc:postgresql://localhost:5432/droid64"));
		Assert.assertFalse(mysql.fits(null));

		var firebird = DaoFactoryImpl.getDriverDefaults(" org.firebirdsql.jdbc.FBDriver ").orElseThrow();
		Assert.assertEquals(1, firebird.getLimitType());
		Assert.assertTrue(firebird.fits(firebird.getUrl()));

		var h2 = DaoFactoryImpl.getDriverDefaults(DaoFactoryImpl.H2_DRIVER).orElseThrow();
		Assert.assertTrue(h2.getUrl().startsWith("jdbc:h2:file:"));
		Assert.assertTrue(DaoFactoryImpl.getDriverDefaults("org.postgresql.Driver").orElseThrow()
				.fits("jdbc:postgresql://x/y"));
	}

	@Test
	public void testUnknownDriver() {
		Assert.assertTrue(DaoFactoryImpl.getDriverDefaults("com.example.Driver").isEmpty());
		Assert.assertTrue(DaoFactoryImpl.getDriverDefaults("").isEmpty());
		Assert.assertTrue(DaoFactoryImpl.getDriverDefaults(null).isEmpty());
	}
}
