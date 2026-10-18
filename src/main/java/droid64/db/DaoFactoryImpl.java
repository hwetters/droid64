package droid64.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;

/**
 * MySQL implementation of the DaoFactory
 * @author Henrik
 */
public class DaoFactoryImpl extends DaoFactory {

	private static Connection connection = null;
	private static final int CONNECTION_TIMEOUT = 30;

	private static String jdbcDriver = null;
	private static String jdbcUrl = null;
	private static String jdbcUser = null;
	private static String jdbcPassword = null;
	private static long maxRows = 25L;
	private static boolean initialized = false;

	/** JDBC driver class of H2 */
	public static final String H2_DRIVER = "org.h2.Driver";
	/** Default name of an H2 database */
	public static final String H2_DATABASE_NAME = "droid64";
	/** Extension H2 adds to the name of a database file */
	public static final String H2_FILE_EXTENSION = ".mv.db";
	private static final String H2_FILE_URL_PREFIX = "jdbc:h2:file:";
	/** Script in the class path which makes the tables if they are missing */
	private static final String H2_SETUP_SCRIPT = "classpath:/droid64/db/setup_h2.sql";

	@Override
	public DiskDao getDiskDao() {
		return new DiskDaoImpl();
	}

	/** Initialize the connection
	 *
	 * @param className class to use
	 * @param url connection URL
	 * @param user user name
	 * @param password password
	 * @param maxRows maximum number of rows to return
	 * @param jdbcLimitType the type of syntax for limit the number of returned rows
	 * @throws DatabaseException when error
	 */
	public static void initialize(String className, String url, String user, String password, long maxRows, int jdbcLimitType) throws DatabaseException {

		switch (jdbcLimitType) {
		case 1:
			limitType = LimitType.FIRST;
			break;
		case 2:
			limitType = LimitType.FETCH;
			break;
		case 0:
		default:
			limitType = LimitType.LIMIT;
			break;
		}
		if (connection != null) {
			try {
				connection.close();
			} catch (SQLException e) {}	//NOSONAR
			connection = null;
		}
		try {
			initialized = false;
			if (className==null || className.trim().isEmpty()) {
				throw new DatabaseException("No driver class");
			}
			if (url==null || url.trim().isEmpty()) {
				throw new DatabaseException("No URL");
			}
			Class.forName (className);
			if (user!=null && !user.isEmpty()) {
				connection = DriverManager.getConnection(url, user, password);
			} else {
				connection = DriverManager.getConnection(url );
			}
			jdbcDriver = className;
			jdbcUrl = url;
			jdbcUser = user;
			jdbcPassword = password;
			DaoFactoryImpl.maxRows = maxRows;
			initialized = true;
		} catch (ClassNotFoundException | SQLException e) {
			throw new DatabaseException(e);
		}
	}

	/**
	 * Stand alone static method used to test a connection
	 * @param className name of JDBC driver class
	 * @param url of data source
	 * @param user name of user
	 * @param password the password to use
	 * @return true if connection was successful
	 */
	public static String testConnection(String className, String url, String user, String password) {
		if (className == null || className.isEmpty()) {
			return "No JDBC driver class name specified.";
		}
		if (url == null || url.isEmpty()) {
			return "No JDBC URL specified.";
		}
		try {
			Class.forName (className);
		} catch (Exception e) {	//NOSONAR
			return "Failed to load JDBC driver. " + e.getMessage();
		}
		try (var con = getConnection(url, user, password)) {
			if (con.isValid(10)) {
				return "OK";
			} else {
				return "Got connection, but validation of it failed.";
			}
		} catch (Exception e) {	//NOSONAR
			return "Failed to open connection. "+e.getMessage();
		}
	}

	private static Connection getConnection(String url, String user, String password) throws SQLException {
		if (user != null && !user.isEmpty()) {
			return DriverManager.getConnection(url, user, password);
		} else {
			return DriverManager.getConnection(url);
		}
	}

	/**
	 * Get a connection. If current connection is not valid a new connection will be made.<br>
	 * Requires that {@link #initialize(String, String, String, String, long, int)} has been called before.
	 * @return Connection
	 * @throws DatabaseException when error
	 */
	public static Connection getConnection() throws DatabaseException {
		if (!initialized) {
			throw new DatabaseException("Database factory not initilized");
		}
		try {
			if (connection == null || !connection.isValid(CONNECTION_TIMEOUT)) {
				connect();
			}
			connection.setTransactionIsolation(Connection.TRANSACTION_READ_UNCOMMITTED);
			connection.setAutoCommit(true);
			return connection;
		} catch (ClassNotFoundException | SQLException e) {
			throw new DatabaseException(e);
		}
	}

	private static void connect() throws DatabaseException, ClassNotFoundException, SQLException {
		if (connection != null) {
			try {
				connection.close();
			} catch (SQLException e) {}	//NOSONAR
		}
		connection = null;
		if (jdbcDriver == null || jdbcDriver.trim().isEmpty()) {
			throw new DatabaseException("No driver class");
		}
		if (jdbcUrl == null || jdbcUrl.trim().isEmpty()) {
			throw new DatabaseException("No URL");
		}
		Class.forName (jdbcDriver);
		if (jdbcUser != null && !jdbcUser.isEmpty()) {
			connection = DriverManager.getConnection(jdbcUrl, jdbcUser, jdbcPassword);
		} else {
			connection = DriverManager.getConnection(jdbcUrl);
		}
	}

	/**
	 * Get prepared statement.
	 * @param sql String with SQL statement
	 * @return PreparedStatement
	 * @throws DatabaseException when error
	 */
	public static PreparedStatement prepareStatement(String sql) throws DatabaseException {
		try {
			return getConnection().prepareStatement(sql);
		} catch (SQLException e) {
			throw new DatabaseException(e);
		}
	}

	/**
	 * Get prepared statement.
	 * @param sql String with SQL statement
	 * @param autoGeneratedKeys if true primary keys will be auto generated
	 * @return PreparedStatement
	 * @throws DatabaseException when error
	 */
	public static PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws DatabaseException {
		try {
			return getConnection().prepareStatement(sql, autoGeneratedKeys);
		} catch (SQLException e) {
			throw new DatabaseException(e);
		}
	}

	/**
	 * Get the H2 database of a database file, which is the path of the file without
	 * its {@value #H2_FILE_EXTENSION} extension, as H2 wants it in its URL.
	 * @param file the database file, with or without the extension
	 * @return the absolute path of the database, without the extension
	 */
	public static Path getH2Database(Path file) {
		var abs = file.toAbsolutePath();
		var name = abs.getFileName().toString();
		if (name.toLowerCase().endsWith(H2_FILE_EXTENSION) && name.length() > H2_FILE_EXTENSION.length()) {
			return abs.resolveSibling(name.substring(0, name.length() - H2_FILE_EXTENSION.length()));
		}
		return abs;
	}

	/**
	 * Get the URL of an H2 file database. The tables are made when the database is opened
	 * and they are missing.
	 * @param database the path of the database, without the {@value #H2_FILE_EXTENSION} extension
	 * @return JDBC URL
	 */
	public static String getH2FileUrl(Path database) {
		var path = database.toAbsolutePath().toString().replace('\\', '/');
		return H2_FILE_URL_PREFIX + path + ";INIT=RUNSCRIPT FROM '" + H2_SETUP_SCRIPT + "'";
	}

	/**
	 * Get the H2 database in a connection URL, if it is a URL of an H2 file database.
	 * @param url JDBC URL
	 * @return the path of the database, without the {@value #H2_FILE_EXTENSION} extension
	 */
	public static Optional<Path> getH2DatabaseOfUrl(String url) {
		if (url == null || !url.trim().startsWith(H2_FILE_URL_PREFIX)) {
			return Optional.empty();
		}
		var path = url.trim().substring(H2_FILE_URL_PREFIX.length());
		var semicolon = path.indexOf(';');
		path = semicolon >= 0 ? path.substring(0, semicolon) : path;
		if (path.isBlank()) {
			return Optional.empty();
		}
		if (path.startsWith("~")) {
			path = System.getProperty("user.home") + path.substring(1);
		}
		try {
			return Optional.of(Paths.get(path).toAbsolutePath());
		} catch (InvalidPathException e) {	//NOSONAR
			return Optional.empty();
		}
	}

	/**
	 * Get the file of an H2 database.
	 * @param database the path of the database, without the {@value #H2_FILE_EXTENSION} extension
	 * @return the database file
	 */
	public static Path getH2File(Path database) {
		var abs = database.toAbsolutePath();
		return abs.resolveSibling(abs.getFileName() + H2_FILE_EXTENSION);
	}

	/**
	 * Delete an H2 database, made by {@link #getH2FileUrl(Path)}.
	 * If DroiD64 is connected to it, the connection is closed first.
	 * @param database the path of the database, without the {@value #H2_FILE_EXTENSION} extension
	 * @throws IOException when the database file could not be deleted
	 */
	public static void deleteH2Database(Path database) throws IOException {
		var abs = database.toAbsolutePath();
		if (connection != null && getH2DatabaseOfUrl(jdbcUrl).filter(abs::equals).isPresent()) {
			try {
				connection.close();
			} catch (SQLException e) {}	//NOSONAR
			connection = null;
		}
		Files.deleteIfExists(getH2File(abs));
		Files.deleteIfExists(abs.resolveSibling(abs.getFileName() + ".trace.db"));
	}

	/** The connection URL and limit type which fit a JDBC driver. */
	public static final class DriverDefaults {
		private final String urlPrefix;
		private final String url;
		private final int limitType;

		private DriverDefaults(String urlPrefix, String url, int limitType) {
			this.urlPrefix = urlPrefix;
			this.url = url;
			this.limitType = limitType;
		}

		/** @return example connection URL for the driver */
		public String getUrl() {
			return url;
		}

		/** @return index of the limit type, in {@link DaoFactory#getLimitNames()} */
		public int getLimitType() {
			return limitType;
		}

		/**
		 * @param url a connection URL
		 * @return true if the URL is one for this driver
		 */
		public boolean fits(String url) {
			return url != null && url.trim().startsWith(urlPrefix);
		}
	}

	/**
	 * Get the connection settings which fit a known JDBC driver.
	 * The H2 URL is a database file in the current folder.
	 * @param driver JDBC driver class name
	 * @return the settings, or empty if the driver isn't known
	 */
	public static Optional<DriverDefaults> getDriverDefaults(String driver) {
		switch (driver == null ? "" : driver.trim()) {
		case "com.mysql.cj.jdbc.Driver":
			return Optional.of(new DriverDefaults("jdbc:mysql:", "jdbc:mysql://localhost:3306/droid64", 0));
		case "org.postgresql.Driver":
			return Optional.of(new DriverDefaults("jdbc:postgresql:", "jdbc:postgresql://localhost:5432/droid64", 0));
		case H2_DRIVER:
			return Optional.of(new DriverDefaults("jdbc:h2:", getH2FileUrl(Paths.get(H2_DATABASE_NAME)), 0));
		case "org.firebirdsql.jdbc.FBDriver":
			return Optional.of(new DriverDefaults("jdbc:firebirdsql:",
					"jdbc:firebirdsql://localhost:3050//var/lib/firebird/data/droid64?encoding=ISO8859_1", 1));
		default:
			return Optional.empty();
		}
	}

	/**
	 * @return the value of MaxRows
	 */
	public static long getMaxRows() {
		return maxRows;
	}
}
